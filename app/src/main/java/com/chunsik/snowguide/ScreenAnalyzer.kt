package com.chunsik.snowguide
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF

data class FrameData(val detected: Boolean, val dx: Double, val dy: Double, val windStrength: Int)

object ScreenAnalyzer {
    val miniMapRect = RectF(0.02f, 0.08f, 0.30f, 0.24f)
    fun analyze(bitmap: Bitmap): FrameData {
        val w = bitmap.width; val h = bitmap.height
        val x0 = (w * miniMapRect.left).toInt().coerceIn(0, w - 1)
        val y0 = (h * miniMapRect.top).toInt().coerceIn(0, h - 1)
        val x1 = (w * miniMapRect.right).toInt().coerceIn(x0 + 1, w)
        val y1 = (h * miniMapRect.bottom).toInt().coerceIn(y0 + 1, h)
        var meSumX = 0.0; var meSumY = 0.0; var meCnt = 0
        var enemySumX = 0.0; var enemySumY = 0.0; var enemyCnt = 0
        for (y in y0 until y1 step 2) for (x in x0 until x1 step 2) {
            val px = bitmap.getPixel(x, y)
            val r = Color.red(px); val g = Color.green(px); val b = Color.blue(px)
            if (b > 180 && r < 100 && g in 100..220) {
                meSumX += x; meSumY += y; meCnt++
            } else if (r > 190 && g < 90 && b < 90) {
                enemySumX += x; enemySumY += y; enemyCnt++
            }
        }
        if (meCnt < 2 || enemyCnt < 2) return FrameData(false, 0.0, 0.0, 0)
        val mapW = (x1 - x0).toDouble()
        val meX = meSumX / meCnt; val meY = meSumY / meCnt
        val enX = enemySumX / enemyCnt; val enY = enemySumY / enemyCnt
        val normScale = 1000.0 / mapW
        return FrameData(true, (enX - meX) * normScale, (meY - enY) * normScale, 0)
    }
}
