package com.example.engine.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.local.CustomObjectProfileEntity
import com.example.data.model.DetectedObject
import com.example.data.model.ObjectRole
import com.example.data.model.Vec2
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class RawVisionDetections(
    val player: DetectedObject?,
    val enemies: List<DetectedObject>,
    val projectiles: List<DetectedObject>,
    val loot: List<DetectedObject>,
    val levelUpModalDetected: Boolean,
    val retryButtonDetected: Boolean,
    val analysisTimeMs: Long,
    val arenaLeft: Float = 0f,
    val arenaRight: Float = 1f
)

data class SampledHsvColor(
    val hue: Float,
    val saturation: Float,
    val value: Float,
    val argb: Int
)

/**
 * Fast, zero-native-dependency real-time HSV connected-component detector
 * designed for 10-20 FPS MediaProjection frames on Android devices.
 */
class ScreenVisionAnalyzer {

    // Downsampled analysis grid dimensions (aspect-preserved around ~128px width)
    private val targetGridWidth = 384

    fun analyzeBitmap(
        bitmap: Bitmap,
        profiles: List<CustomObjectProfileEntity>,
        previousPlayerPos: Vec2? = null
    ): RawVisionDetections {
        val startNs = System.nanoTime()
        val srcW = bitmap.width
        val srcH = bitmap.height
        if (srcW <= 0 || srcH <= 0) {
            return RawVisionDetections(null, emptyList(), emptyList(), emptyList(), false, false, 0L)
        }

        val gridW = min(targetGridWidth, srcW)
        val gridH = max(32, (srcH * gridW) / srcW)
        val scaled = if (srcW == gridW && srcH == gridH) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, gridW, gridH, false)
        }

        val pixels = IntArray(gridW * gridH)
        scaled.getPixels(pixels, 0, gridW, 0, 0, gridW, gridH)
        if (scaled !== bitmap) {
            scaled.recycle()
        }

        return analyzeGamePixels(pixels, gridW, gridH, previousPlayerPos, startNs)
    }

    // Game-specific detector: player health bar + red/gold hull, enemy color
    // components and red/pink luminous bullets. Coordinates remain full-screen.
    private fun analyzeGamePixels(p: IntArray, w: Int, h: Int, previous: Vec2?, start: Long): RawVisionDetections {
        fun r(i: Int) = (p[i] ushr 16) and 255
        fun g(i: Int) = (p[i] ushr 8) and 255
        fun b(i: Int) = p[i] and 255
        fun greenBar(i: Int) = g(i) > 185 && r(i) < 85 && b(i) in 75..215 && g(i) > b(i) + 25
        fun gold(i: Int) = r(i) > 175 && g(i) > 105 && b(i) < 100 && r(i) > g(i) + 12
        fun hull(i: Int) = r(i) > 155 && r(i) > g(i) * 1.45f && r(i) > b(i) * 1.25f
        fun bullet(i: Int) = r(i) > 210 && r(i) > g(i) * 1.65f && (b(i) > 65 || g(i) < 85)
        fun enemy(i: Int) = (r(i) > 125 && b(i) > 125 && r(i) > g(i) * 1.7f && b(i) > g(i) * 1.6f) ||
            (g(i) > 105 && g(i) > r(i) * 1.18f && g(i) > b(i) * 1.45f && !greenBar(i)) ||
            (g(i) > 130 && r(i) > 95 && b(i) < 85 && g(i) > b(i) * 1.8f)

        // Find letterbox edges from dark vertical strips, excluding occasional UI.
        fun activeColumn(x: Int): Boolean {
            var n = 0
            for (y in h / 8 until h * 7 / 8 step 3) {
                val i = y * w + x
                if (max(r(i), max(g(i), b(i))) > 48) n++
            }
            return n > h / 14
        }
        var left = 0
        var right = w - 1
        while (left < w / 3 && !activeColumn(left)) left++
        while (right > w * 2 / 3 && !activeColumn(right)) right--
        // Ignore thin colored borders; detect a dark band immediately inside them.
        if (left < 4 && w > 40 && !activeColumn(w / 16)) {
            left = w / 16
            while (left < w / 3 && !activeColumn(left)) left++
        }
        if (right > w - 5 && w > 40 && !activeColumn(w * 15 / 16)) {
            right = w * 15 / 16
            while (right > w * 2 / 3 && !activeColumn(right)) right--
        }
        val aw = (right - left + 1).coerceAtLeast(1)
        val top = (h * 0.11f).toInt()
        val bottom = (h * 0.97f).toInt()
        data class Blob(val x: Float, val y: Float, val count: Int, val width: Int, val height: Int)
        fun blobs(mask: (Int) -> Boolean): List<Blob> {
            val labels = BooleanArray(p.size)
            for (y in top until bottom) for (x in left..right) {
                val i = y * w + x
                labels[i] = mask(i)
            }
            val q = IntArray(p.size)
            val result = ArrayList<Blob>()
            for (y in top until bottom) for (x in left..right) {
                val i = y * w + x
                if (!labels[i]) continue
                labels[i] = false
                q[0] = i
                var head = 0
                var tail = 1
                var sx = 0f
                var sy = 0f
                var x0 = x; var x1 = x; var y0 = y; var y1 = y
                while (head < tail) {
                    val k = q[head++]
                    val xx = k % w; val yy = k / w
                    sx += xx; sy += yy
                    x0 = min(x0, xx); x1 = max(x1, xx); y0 = min(y0, yy); y1 = max(y1, yy)
                    for (dy in -1..1) for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = xx + dx; val ny = yy + dy
                        if (nx !in left..right || ny !in top until bottom) continue
                        val j = ny * w + nx
                        if (labels[j]) { labels[j] = false; q[tail++] = j }
                    }
                }
                result.add(Blob(sx / tail, sy / tail, tail, x1-x0+1, y1-y0+1))
            }
            return result
        }
        var id = 1
        fun det(x: Float, y: Float, radius: Float, role: ObjectRole, confidence: Float, color: Long) =
            DetectedObject(id++, role.labelKo, role, Vec2(x / w, y / h), radius, confidence, color)

        // The player HP bar lies above-right of the red/gold ship in the supplied footage.
        // Search for the hull below-left; reject cyan attacks and green-only enemies.
        val candidates = mutableListOf<DetectedObject>()
        for (bar in blobs(::greenBar)) {
            if (bar.width < aw * 0.012f || bar.width > aw * 0.14f || bar.height > aw * 0.022f || bar.width < bar.height * 1.7f) continue
            val x0 = (bar.x - aw * 0.19f).toInt().coerceAtLeast(left)
            val x1 = (bar.x + aw * 0.015f).toInt().coerceAtMost(right)
            val y0 = (bar.y + aw * 0.006f).toInt().coerceAtLeast(top)
            val y1 = (bar.y + aw * 0.19f).toInt().coerceAtMost(bottom - 1)
            var ng = 0; var nr = 0; var sx = 0f; var sy = 0f
            for (yy in y0..y1) for (xx in x0..x1) {
                val i = yy * w + xx
                val a = gold(i); val z = hull(i)
                if (a) ng++
                if (z) nr++
                if (a || z) { sx += xx; sy += yy }
            }
            if (ng >= max(3, aw * aw / 18000) && nr >= max(4, aw * aw / 10000)) {
                val n = ng + nr
                candidates.add(det(sx/n, sy/n, aw * 0.065f / w, ObjectRole.PLAYER, 0.93f, 0xFF35FF86))
            }
        }
        val player = candidates.minByOrNull { (it.center - (previous ?: Vec2(0.5f,0.75f))).length() }
        fun overlapsPlayer(x: Float, y: Float): Boolean = player?.let {
            (Vec2(x/w,y/h) - it.center).length() < it.radius * 1.1f
        } ?: false
        val enemies = mutableListOf<DetectedObject>()
        for (e in blobs(::enemy)) {
            if (e.count < max(6, aw * aw / 9000) || e.width < aw * 0.015f || e.height < aw * 0.015f ||
                e.width > aw * 0.48f || e.height > aw * 0.40f || overlapsPlayer(e.x,e.y)) continue
            enemies.add(det(e.x,e.y,max(e.width.toFloat()/w,e.height.toFloat()/h)*0.65f,
                ObjectRole.ENEMY,0.72f,0xFFFF7043))
        }
        // Red enemy HP bars also locate red/pink enemies that the color mask misses.
        for (bar in blobs { i -> r(i) > 175 && g(i) < 90 && b(i) < 95 }) {
            if (bar.width < aw*0.018f || bar.width > aw*0.20f || bar.height > aw*0.023f || bar.width < bar.height*3f) continue
            val ey = bar.y + aw*0.075f
            if (ey >= bottom || overlapsPlayer(bar.x,ey)) continue
            if (enemies.none { (it.center-Vec2(bar.x/w,ey/h)).length()<0.055f })
                enemies.add(det(bar.x,ey,aw*0.065f/w,ObjectRole.ENEMY,0.65f,0xFFFF7043))
        }
        val bullets = mutableListOf<DetectedObject>()
        for (q in blobs(::bullet)) {
            if (q.count < 2 || q.width > aw*0.19f || q.height > aw*0.19f || q.width > q.height*2.6f ||
                q.height > q.width*2.6f || overlapsPlayer(q.x,q.y)) continue
            val cx=q.x.toInt().coerceIn(left,right); val cy=q.y.toInt().coerceIn(top,bottom-1)
            val rad=max(2,max(q.width,q.height)/2)
            var bright=0
            for (yy in max(top,cy-rad)..min(bottom-1,cy+rad)) for (xx in max(left,cx-rad)..min(right,cx+rad)) {
                val i=yy*w+xx
                if(r(i)>235 && g(i)>115 && (b(i)>100 || g(i)>185)) bright++
            }
            if (bright == 0) continue
            bullets.add(det(q.x,q.y,max(q.width.toFloat()/w,q.height.toFloat()/h)*0.55f,
                ObjectRole.PROJECTILE,0.78f,0xFFFF3366))
        }
        val anchor=player?.center ?: Vec2(0.5f,0.75f)
        return RawVisionDetections(player,enemies.sortedBy{(it.center-anchor).length()}.take(60),
            bullets.sortedBy{(it.center-anchor).length()}.take(120),emptyList(),
            false,false,(System.nanoTime()-start)/1_000_000L,left.toFloat()/w,(right+1f)/w)
    }

    fun analyzePixels(
        pixels: IntArray,
        gridW: Int,
        gridH: Int,
        srcWidth: Int = gridW,
        profiles: List<CustomObjectProfileEntity>,
        previousPlayerPos: Vec2? = null,
        startNs: Long = System.nanoTime()
    ): RawVisionDetections {
        val enabledProfiles = profiles.filter { it.enabled }
        val activeCount = enabledProfiles.size
        if (activeCount == 0 || pixels.size < gridW * gridH) {
            return RawVisionDetections(null, emptyList(), emptyList(), emptyList(), false, false, 0L)
        }

        // Per-pixel classification into matching profile index (-1 if none)
        val labelGrid = IntArray(gridW * gridH) { -1 }
        val scaleFactorToScreen = srcWidth.toFloat() / gridW.toFloat()

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF

            val rf = r / 255f
            val gf = g / 255f
            val bf = b / 255f
            val maxC = max(rf, max(gf, bf))
            val minC = min(rf, min(gf, bf))
            val delta = maxC - minC

            val sat = if (maxC > 1e-4f) delta / maxC else 0f
            val value = maxC
            val hue = when {
                delta < 1e-4f -> 0f
                maxC == rf -> 60f * (((gf - bf) / delta) % 6f)
                maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
                else -> 60f * (((rf - gf) / delta) + 4f)
            }.let { if (it < 0f) it + 360f else it }

            for (pIdx in 0 until activeCount) {
                val p = enabledProfiles[pIdx]
                if (value >= p.valMin && value <= p.valMax && sat >= p.satMin && hueMatches(hue, p.hueMin, p.hueMax)) {
                    labelGrid[i] = pIdx
                    break
                }
            }
        }

        // Connected-component clustering (4-neighbor BFS)
        val visited = BooleanArray(gridW * gridH)
        val queue = IntArray(gridW * gridH)
        val players = mutableListOf<DetectedObject>()
        val enemies = mutableListOf<DetectedObject>()
        val projectiles = mutableListOf<DetectedObject>()
        val loot = mutableListOf<DetectedObject>()
        var levelUpDetected = false
        var retryDetected = false
        var nextId = 1

        for (y in 2 until gridH - 2) { // ignore extreme 2-cell top/bottom status bar margins
            for (x in 0 until gridW) {
                val idx = y * gridW + x
                val pIdx = labelGrid[idx]
                if (pIdx < 0 || visited[idx]) continue

                var head = 0
                var tail = 0
                queue[tail++] = idx
                visited[idx] = true

                var sumX = 0f
                var sumY = 0f
                var count = 0
                var minX = x
                var maxX = x
                var minY = y
                var maxY = y

                while (head < tail) {
                    val cur = queue[head++]
                    val cx = cur % gridW
                    val cy = cur / gridW
                    sumX += cx
                    sumY += cy
                    count++
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    // 4-connected neighbors
                    if (cx + 1 < gridW) {
                        val n = cur + 1
                        if (!visited[n] && labelGrid[n] == pIdx) {
                            visited[n] = true; queue[tail++] = n
                        }
                    }
                    if (cx - 1 >= 0) {
                        val n = cur - 1
                        if (!visited[n] && labelGrid[n] == pIdx) {
                            visited[n] = true; queue[tail++] = n
                        }
                    }
                    if (cy + 1 < gridH - 2) {
                        val n = cur + gridW
                        if (!visited[n] && labelGrid[n] == pIdx) {
                            visited[n] = true; queue[tail++] = n
                        }
                    }
                    if (cy - 1 >= 2) {
                        val n = cur - gridW
                        if (!visited[n] && labelGrid[n] == pIdx) {
                            visited[n] = true; queue[tail++] = n
                        }
                    }
                }

                val profile = enabledProfiles[pIdx]
                val role = runCatching { ObjectRole.valueOf(profile.roleName) }.getOrDefault(ObjectRole.ENEMY)
                val blobRadiusGrid = max(1f, sqrt(count / 3.14159f))
                val estRadiusScreenPx = blobRadiusGrid * (scaleFactorToScreen / 3f) // normalized relative to ~384-1080px reference
                val minGridCells = max(1, (profile.minRadiusPx / 4).coerceAtLeast(1))
                val maxGridCells = max(minGridCells + 4, (profile.maxRadiusPx * profile.maxRadiusPx) / 4)

                if (count < minGridCells || count > maxGridCells) {
                    // Special check for large UI modal/button profiles
                    if (role == ObjectRole.LEVEL_UP_MODAL && count >= 12) {
                        levelUpDetected = true
                    } else if (role == ObjectRole.RETRY_BUTTON && count >= 8) {
                        retryDetected = true
                    }
                    continue
                }

                val normX = (sumX / count + 0.5f) / gridW.toFloat()
                val normY = (sumY / count + 0.5f) / gridH.toFloat()
                val normRadius = ((maxX - minX + maxY - minY) * 0.25f) / gridW.toFloat()
                val confidence = (count.toFloat() / (minGridCells + 6f)).coerceIn(0.45f, 0.99f)

                val det = DetectedObject(
                    id = nextId++,
                    profileName = profile.name,
                    role = role,
                    center = Vec2(normX, normY),
                    radius = normRadius.coerceIn(0.012f, 0.08f),
                    confidence = confidence,
                    colorArgb = profile.previewColorHex
                )

                when (role) {
                    ObjectRole.PLAYER -> players.add(det)
                    ObjectRole.ENEMY -> enemies.add(det)
                    ObjectRole.PROJECTILE -> projectiles.add(det)
                    ObjectRole.XP_LOOT -> loot.add(det)
                    ObjectRole.LEVEL_UP_MODAL -> levelUpDetected = true
                    ObjectRole.RETRY_BUTTON -> retryDetected = true
                }
                // Unused variable warning prevention
                @Suppress("UNUSED_VARIABLE")
                val unused = estRadiusScreenPx
            }
        }

        // Heuristic fallback for 3-card level-up modal if no explicit modal profile triggered:
        // checks if 3 horizontal slots around y ~ 0.45..0.60 have strong high-luminance borders
        if (!levelUpDetected) {
            levelUpDetected = detectThreeCardModalHeuristic(pixels, gridW, gridH)
        }

        // Pick best player candidate (closest to previous player pos, or nearest to screen center)
        val anchor = previousPlayerPos ?: Vec2(0.5f, 0.55f)
        val bestPlayer = players.minByOrNull { (it.center - anchor).length() }

        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        return RawVisionDetections(
            player = bestPlayer,
            enemies = enemies.sortedBy { bestPlayer?.let { p -> (it.center - p.center).length() } ?: 0f }.take(40),
            projectiles = projectiles.take(80),
            loot = loot.take(30),
            levelUpModalDetected = levelUpDetected,
            retryButtonDetected = retryDetected,
            analysisTimeMs = elapsedMs
        )
    }

    private fun detectThreeCardModalHeuristic(pixels: IntArray, gridW: Int, gridH: Int): Boolean {
        val bandY = (gridH * 0.52f).toInt().coerceIn(4, gridH - 5)
        val slotXs = intArrayOf(
            (gridW * 0.22f).toInt(),
            (gridW * 0.50f).toInt(),
            (gridW * 0.78f).toInt()
        )
        var goldenCardSlots = 0
        for (sx in slotXs) {
            var brightGoldPixels = 0
            for (dy in -3..3) {
                for (dx in -4..4) {
                    val x = (sx + dx).coerceIn(0, gridW - 1)
                    val y = (bandY + dy).coerceIn(0, gridH - 1)
                    val c = pixels[y * gridW + x]
                    val r = (c ushr 16) and 0xFF
                    val g = (c ushr 8) and 0xFF
                    val b = c and 0xFF
                    // Gold/yellow UI card border or bright cream card interior
                    if (r > 210 && g > 175 && b < 110) {
                        brightGoldPixels++
                    }
                }
            }
            if (brightGoldPixels >= 18) goldenCardSlots++
        }
        return goldenCardSlots == 3
    }

    private fun hueMatches(hue: Float, minH: Float, maxH: Float): Boolean {
        return if (minH <= maxH) {
            hue in minH..maxH
        } else {
            // Wrap-around red hue (e.g., 330..20)
            hue >= minH || hue <= maxH
        }
    }

    companion object {
        fun sampleHsvAtNormalizedPoint(bitmap: Bitmap, normX: Float, normY: Float): SampledHsvColor {
            val px = (normX.coerceIn(0f, 0.999f) * bitmap.width).toInt()
            val py = (normY.coerceIn(0f, 0.999f) * bitmap.height).toInt()
            // Average 3x3 patch to reduce compression noise
            var sumR = 0
            var sumG = 0
            var sumB = 0
            var n = 0
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val sx = (px + dx).coerceIn(0, bitmap.width - 1)
                    val sy = (py + dy).coerceIn(0, bitmap.height - 1)
                    val c = bitmap.getPixel(sx, sy)
                    sumR += Color.red(c)
                    sumG += Color.green(c)
                    sumB += Color.blue(c)
                    n++
                }
            }
            val avgColor = Color.rgb(sumR / n, sumG / n, sumB / n)
            val hsv = FloatArray(3)
            Color.colorToHSV(avgColor, hsv)
            return SampledHsvColor(
                hue = hsv[0],
                saturation = hsv[1],
                value = hsv[2],
                argb = avgColor
            )
        }
    }
}
