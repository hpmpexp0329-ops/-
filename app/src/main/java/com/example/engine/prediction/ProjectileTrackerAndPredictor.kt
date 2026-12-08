package com.example.engine.prediction

import com.example.data.local.AgentBrainEntity
import com.example.data.model.CollisionPrediction
import com.example.data.model.DetectedObject
import com.example.data.model.TacticalDecision
import com.example.data.model.TrackedProjectile
import com.example.data.model.Vec2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Multi-frame velocity tracker + continuous-time Closest Point of Approach (CPA)
 * projectile collision predictor + 16-sector RL-weighted evasion solver.
 */
class ProjectileTrackerAndPredictor {

    private var nextTrackId = 1
    private var previousTracks: List<TrackedProjectile> = emptyList()
    private var previousTimestampMs: Long = 0L

    private val candidateDirections: List<Vec2> = buildList {
        add(Vec2(0f, 0f)) // Stationary hold option
        for (i in 0 until 16) {
            val angle = (i.toFloat() / 16f) * (2f * PI.toFloat())
            add(Vec2(cos(angle), sin(angle)))
        }
    }

    fun resetTracks() {
        previousTracks = emptyList()
        previousTimestampMs = 0L
    }

    fun updateTracks(
        detections: List<DetectedObject>,
        timestampMs: Long
    ): List<TrackedProjectile> {
        val dtSec = if (previousTimestampMs > 0L) {
            ((timestampMs - previousTimestampMs).coerceIn(16L, 250L)) / 1000f
        } else {
            0.05f
        }
        previousTimestampMs = timestampMs

        val unmatchedPrev = previousTracks.toMutableList()
        val updated = mutableListOf<TrackedProjectile>()
        val maxAssociationDist = 0.14f

        for (det in detections) {
            var bestIdx = -1
            var bestScore = Float.MAX_VALUE
            for (i in unmatchedPrev.indices) {
                val prev = unmatchedPrev[i]
                val expectedPos = prev.predictedPositionAt(dtSec)
                val distToExpected = (det.center - expectedPos).length()
                val distToRaw = (det.center - prev.position).length()
                val score = min(distToExpected, distToRaw * 1.15f)
                if (distToRaw <= maxAssociationDist && score < bestScore) {
                    bestScore = score
                    bestIdx = i
                }
            }

            if (bestIdx >= 0) {
                val prev = unmatchedPrev.removeAt(bestIdx)
                val instantVel = Vec2(
                    (det.center.x - prev.position.x) / dtSec,
                    (det.center.y - prev.position.y) / dtSec
                )
                // Exponential smoothing on velocity vector
                val smoothVel = if (prev.ageFrames <= 1) {
                    instantVel
                } else {
                    Vec2(
                        prev.velocity.x * 0.45f + instantVel.x * 0.55f,
                        prev.velocity.y * 0.45f + instantVel.y * 0.55f
                    )
                }
                updated.add(
                    TrackedProjectile(
                        trackId = prev.trackId,
                        position = det.center,
                        velocity = smoothVel,
                        radius = det.radius,
                        ageFrames = prev.ageFrames + 1,
                        sourceName = det.profileName
                    )
                )
            } else {
                updated.add(
                    TrackedProjectile(
                        trackId = nextTrackId++,
                        position = det.center,
                        velocity = Vec2(0f, 0f),
                        radius = det.radius,
                        ageFrames = 1,
                        sourceName = det.profileName
                    )
                )
            }
        }

        previousTracks = updated
        return updated
    }

    /**
     * Computes exact continuous-time Closest Point of Approach (CPA) between
     * player hitbox and moving projectiles within the prediction horizon.
     */
    fun predictCollisions(
        playerPos: Vec2,
        playerRadius: Float,
        projectiles: List<TrackedProjectile>,
        horizonSec: Float = 1.35f
    ): List<CollisionPrediction> {
        val predictions = mutableListOf<CollisionPrediction>()
        val dangerCorridorMargin = playerRadius + 0.032f

        for (proj in projectiles) {
            val relPos = proj.position - playerPos
            val velSq = proj.velocity.x * proj.velocity.x + proj.velocity.y * proj.velocity.y
            val combinedRadius = playerRadius + proj.radius

            val tClosest = if (velSq > 1e-5f) {
                (-(relPos.x * proj.velocity.x + relPos.y * proj.velocity.y) / velSq)
                    .coerceIn(0f, horizonSec)
            } else {
                0f
            }

            val futureProjPos = proj.predictedPositionAt(tClosest)
            val closestDist = (futureProjPos - playerPos).length()

            if (closestDist <= dangerCorridorMargin + proj.radius) {
                val clearanceRatio = (closestDist / (dangerCorridorMargin + proj.radius)).coerceIn(0f, 1f)
                val timeUrgency = (1f - (tClosest / horizonSec)).coerceIn(0.05f, 1f)
                val directHitBoost = if (closestDist <= combinedRadius) 0.35f else 0f
                val danger = ((1f - clearanceRatio) * 0.65f + timeUrgency * 0.35f + directHitBoost)
                    .coerceIn(0f, 1f)

                predictions.add(
                    CollisionPrediction(
                        projectileId = proj.trackId,
                        timeToCollisionSec = tClosest,
                        closestDistance = closestDist,
                        impactPoint = futureProjPos,
                        currentPos = proj.position,
                        velocity = proj.velocity,
                        dangerLevel = danger
                    )
                )
            }
        }

        return predictions.sortedByDescending { it.dangerLevel }
    }

    /**
     * Evaluates 17 candidate actions (hold + 16 compass angles) using the agent's
     * learned RL weights and returns the safest, highest-utility movement vector.
     */
    fun decideTacticalMove(
        playerPos: Vec2,
        playerRadius: Float,
        projectiles: List<TrackedProjectile>,
        enemies: List<Vec2>,
        loot: List<Vec2>,
        brain: AgentBrainEntity,
        playerSpeedNorm: Float = 0.34f,
        arenaLeft: Float = 0f,
        arenaRight: Float = 1f,
        enemyRadii: List<Float> = emptyList()
    ): TacticalDecision {
        val currentCollisions = predictCollisions(playerPos, playerRadius, projectiles, horizonSec = 1.35f)
        val minTtc = currentCollisions.minOfOrNull { it.timeToCollisionSec } ?: 9.9f
        val panicActive = minTtc <= brain.dashPanicTtc && currentCollisions.isNotEmpty()

        var bestDir = Vec2(0f, 0f)
        var bestScore = -Float.MAX_VALUE
        val candidateScores = ArrayList<Pair<Vec2, Float>>(candidateDirections.size)

        val lookaheadSteps = floatArrayOf(0.04f, 0.09f, 0.15f, 0.23f, 0.34f, 0.48f, 0.65f)
        val nearestEnemy = enemies.minByOrNull { (it - playerPos).length() }
        val nearestLoot = loot.minByOrNull { (it - playerPos).length() }

        for (dir in candidateDirections) {
            var score = 0f

            // 1. Arena boundary repulsion (avoid getting trapped in corners/status bars)
            val testEnd = playerPos + dir * (playerSpeedNorm * 0.45f)
            val marginX = min(testEnd.x - arenaLeft, arenaRight - testEnd.x)
            val marginY = min(testEnd.y - 0.08f, 0.90f - testEnd.y)
            if (marginX < 0.06f) score -= (0.06f - marginX) * 45f
            if (marginY < 0.06f) score -= (0.06f - marginY) * 45f
            if (testEnd.x !in (arenaLeft + 0.025f)..(arenaRight - 0.025f) || testEnd.y !in 0.09f..0.91f) {
                score -= 60f
            }

            // 2. Swept projectile collision avoidance over multiple time steps
            for (dt in lookaheadSteps) {
                val futurePlayer = Vec2(
                    (playerPos.x + dir.x * playerSpeedNorm * dt).coerceIn(arenaLeft + 0.025f, arenaRight - 0.025f),
                    (playerPos.y + dir.y * playerSpeedNorm * dt).coerceIn(0.10f, 0.90f)
                )
                for (proj in projectiles) {
                    val futureProj = proj.predictedPositionAt(dt)
                    val dist = (futureProj - futurePlayer).length()
                    val safeR = playerRadius + proj.radius + 0.035f
                    if (dist < safeR) {
                        val penetration = (safeR - dist) / safeR
                        val timeWeight = (1.1f - dt).coerceAtLeast(0.3f)
                        score -= penetration * penetration * 48f * brain.dodgeWeight * timeWeight
                    } else if (dist < safeR * 2.2f) {
                        score += (dist - safeR) * 4f * brain.dodgeWeight
                    }
                }
            }

            // 3. Enemy spacing / optimal kiting ring (ideal range ~ 0.25..0.34)
            for ((index, enemyPos) in enemies.withIndex()) {
                val enemyRadius = enemyRadii.getOrElse(index) { 0.045f }
                val safeR = playerRadius + enemyRadius + 0.045f
                val currentDist = (enemyPos - playerPos).length()
                for (dt in floatArrayOf(0.05f, 0.15f, 0.30f, 0.45f)) {
                    val futurePlayer = playerPos + dir * (playerSpeedNorm * dt)
                    val dist = (enemyPos - futurePlayer).length()
                    if (dist < safeR) {
                        score -= (1f - dist / safeR) * 125f * brain.kiteWeight
                        if (dist < currentDist) score -= 35f
                    }
                }
            }
            if (nearestEnemy != null && !panicActive) {
                val futureDist = (nearestEnemy - (playerPos + dir * (playerSpeedNorm * 0.25f))).length()
                val currentDist = (nearestEnemy - playerPos).length()
                if (currentDist > 0.42f && futureDist < currentDist) {
                    score += 2.8f * brain.aggroWeight
                }
            }

            // 4. XP / Loot attraction when threat is manageable
            if (nearestLoot != null && minTtc > 0.50f) {
                val futureDist = (nearestLoot - (playerPos + dir * (playerSpeedNorm * 0.28f))).length()
                val currentDist = (nearestLoot - playerPos).length()
                if (futureDist < currentDist) {
                    score += 3.2f * brain.lootWeight
                }
            }

            // 5. Mild center-bias to prevent hugging edges unnecessarily
            val centerDist = (testEnd - Vec2((arenaLeft + arenaRight) / 2f, 0.76f)).length()
            score -= centerDist * 0.65f

            // Slight stability bonus for holding if totally safe
            if (dir.x == 0f && dir.y == 0f && currentCollisions.isEmpty()) {
                score += 0.6f
            }

            candidateScores.add(dir to score)
            if (score > bestScore) {
                bestScore = score
                bestDir = dir
            }
        }

        val reason = when {
            panicActive -> "긴급 회피! 충돌 예상 ${String.format("%.2f", minTtc)}초 전"
            currentCollisions.isNotEmpty() -> "탄막 궤적 이탈 (${currentCollisions.size}개 위협)"
            nearestEnemy != null && (nearestEnemy - playerPos).length() < 0.18f -> "근접 적군 거리 유지 카이팅"
            nearestLoot != null -> "안전 구역 내 경험치 젬 수거"
            else -> "전술 중앙 포지션 유지"
        }

        return TacticalDecision(
            moveDirection = bestDir,
            safetyScore = bestScore,
            minPredictedTtcSec = minTtc,
            panicDodgeActive = panicActive,
            triggerSkillTap = panicActive || enemies.size >= 8,
            predictedCollisions = currentCollisions.take(12),
            candidateScores = candidateScores,
            reason = reason
        )
    }
}
