package com.chunsik.snowguide
import kotlin.math.cos
import kotlin.math.sin

data class ShotResult(val angleDeg: Int, val powerPercent: Int, val valid: Boolean)

object BallisticCalculator {
    var gravity = 980.0
    var windFactor = 65.0
    var maxSpeed = 1200.0
    var powerScale = 1.0

    fun solvePower(dx: Double, dy: Double, wind: Double, angleDeg: Int = 45): ShotResult {
        val dir = if (dx >= 0) 1.0 else -1.0
        val dist = kotlin.math.abs(dx)
        val effWind = wind * dir
        val rad = Math.toRadians(angleDeg.toDouble())
        val vxFactor = cos(rad)
        val vyFactor = sin(rad)
        var lo = 5.0
        var hi = 100.0
        var bestP = -1.0
        var minErr = Double.MAX_VALUE
        for (i in 0 until 24) {
            val mid = (lo + hi) / 2.0
            val speed = maxSpeed * (mid / 100.0) / powerScale
            val hitX = simulateHitX(speed * vxFactor, speed * vyFactor, dy, effWind * windFactor)
            val err = hitX - dist
            if (kotlin.math.abs(err) < minErr) { minErr = kotlin.math.abs(err); bestP = mid }
            if (err < 0) lo = mid else hi = mid
        }
        return if (bestP in 5.0..100.0) ShotResult(angleDeg, bestP.toInt().coerceIn(1, 100), true)
        else ShotResult(angleDeg, 0, false)
    }

    private fun simulateHitX(vx0: Double, vy0: Double, targetY: Double, ax: Double): Double {
        val dt = 0.016
        var x = 0.0; var y = 0.0; var vx = vx0; var vy = vy0
        var prevY = 0.0; var prevX = 0.0; var t = 0.0
        while (t < 8.0) {
            prevX = x; prevY = y
            vx += ax * dt; vy -= gravity * dt
            x += vx * dt; y += vy * dt; t += dt
            if (vy < 0 && y <= targetY && prevY >= targetY) {
                val ratio = (prevY - targetY) / (prevY - y).coerceAtLeast(1e-6)
                return prevX + (x - prevX) * ratio
            }
        }
        return x
    }
}
