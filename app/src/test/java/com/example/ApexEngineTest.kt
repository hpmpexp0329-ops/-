package com.example

import com.example.data.local.AgentBrainEntity
import com.example.data.local.ApexDatabase
import com.example.data.model.DetectedObject
import com.example.data.model.ObjectRole
import com.example.data.model.TrackedProjectile
import com.example.data.model.Vec2
import com.example.engine.prediction.ProjectileTrackerAndPredictor
import com.example.engine.vision.ScreenVisionAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ApexEngineTest {

    @Test
    fun collisionPredictorDetectsDirectThreatAndComputesSafeEvasion() {
        val predictor = ProjectileTrackerAndPredictor()
        val playerPos = Vec2(0.5f, 0.5f)
        val incoming = TrackedProjectile(
            trackId = 1,
            position = Vec2(0.35f, 0.5f),
            velocity = Vec2(0.30f, 0f),
            radius = 0.015f,
            ageFrames = 4
        )

        val predictions = predictor.predictCollisions(playerPos, 0.025f, listOf(incoming))
        assertTrue("Expected collision prediction for direct projectile", predictions.isNotEmpty())
        assertEquals(0.5f, predictions.first().timeToCollisionSec, 0.08f)

        val decision = predictor.decideTacticalMove(
            playerPos = playerPos,
            playerRadius = 0.025f,
            projectiles = listOf(incoming),
            enemies = emptyList(),
            loot = emptyList(),
            brain = AgentBrainEntity()
        )
        assertTrue("Expected non-zero evasion vector", decision.moveDirection.length() > 0.5f)
        assertTrue("Expected orthogonal or safe movement away from trajectory", abs(decision.moveDirection.y) > 0.3f)
    }

    @Test
    fun trackerComputesProjectileVelocityAcrossFrames() {
        val predictor = ProjectileTrackerAndPredictor()
        val det1 = DetectedObject(1, "Red", ObjectRole.PROJECTILE, Vec2(0.20f, 0.20f), 0.01f, 0.9f)
        val det2 = DetectedObject(2, "Red", ObjectRole.PROJECTILE, Vec2(0.22f, 0.20f), 0.01f, 0.9f)

        val t1 = predictor.updateTracks(listOf(det1), 1000L)
        assertEquals(1, t1.size)

        val t2 = predictor.updateTracks(listOf(det2), 1100L)
        assertEquals(1, t2.size)
        assertEquals(0.20f, t2.first().velocity.x, 0.03f)
        assertEquals(0.0f, t2.first().velocity.y, 0.03f)
    }

    @Test
    fun visionAnalyzerDetectsPlayerAndProjectileBlobsFromPixelGrid() {
        val w = 128
        val h = 128
        val pixels = IntArray(w * h) { 0xFF000000.toInt() }

        // Draw cyan player circle at (64, 70) radius 7
        for (y in 60..80) {
            for (x in 54..74) {
                val dx = x - 64
                val dy = y - 70
                if (dx * dx + dy * dy <= 49) {
                    pixels[y * w + x] = 0xFF00E5FF.toInt()
                }
            }
        }

        // Draw red projectile blob at (32, 44) radius 3
        for (y in 40..48) {
            for (x in 28..36) {
                val dx = x - 32
                val dy = y - 44
                if (dx * dx + dy * dy <= 9) {
                    pixels[y * w + x] = 0xFFFF3250.toInt()
                }
            }
        }

        val analyzer = ScreenVisionAnalyzer()
        val result = analyzer.analyzePixels(
            pixels = pixels,
            gridW = w,
            gridH = h,
            srcWidth = 512,
            profiles = ApexDatabase.defaultObjectProfiles
        )
        assertNotNull("Expected player detection from cyan sprite", result.player)
        assertTrue("Expected at least one red projectile detected", result.projectiles.isNotEmpty())
    }
}
