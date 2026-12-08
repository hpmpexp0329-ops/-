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
    val analysisTimeMs: Long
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
    private val targetGridWidth = 128

    fun analyzeBitmap(
        bitmap: Bitmap,
        profiles: List<CustomObjectProfileEntity>,
        previousPlayerPos: Vec2? = null
    ): RawVisionDetections {
        val startNs = System.nanoTime()
        val srcW = bitmap.width
        val srcH = bitmap.height
        if (srcW <= 0 || srcH <= 0 || profiles.isEmpty()) {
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

        return analyzePixels(
            pixels = pixels,
            gridW = gridW,
            gridH = gridH,
            srcWidth = srcW,
            profiles = profiles,
            previousPlayerPos = previousPlayerPos,
            startNs = startNs
        )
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
