package com.example.data.model

import kotlin.math.hypot

enum class ObjectRole(val labelKo: String) {
    PLAYER("플레이어"),
    ENEMY("적군"),
    PROJECTILE("투사체"),
    XP_LOOT("경험치/아이템"),
    LEVEL_UP_MODAL("레벨업 선택창"),
    RETRY_BUTTON("재도전 버튼")
}

data class Vec2(val x: Float, val y: Float) {
    operator fun plus(other: Vec2) = Vec2(x + other.x, y + other.y)
    operator fun minus(other: Vec2) = Vec2(x - other.x, y - other.y)
    operator fun times(scalar: Float) = Vec2(x * scalar, y * scalar)
    fun length(): Float = hypot(x, y)
    fun normalized(): Vec2 {
        val len = length()
        return if (len > 1e-4f) Vec2(x / len, y / len) else Vec2(0f, 0f)
    }
}

data class DetectedObject(
    val id: Int,
    val profileName: String,
    val role: ObjectRole,
    val center: Vec2, // normalized 0f..1f in capture/arena coordinates
    val radius: Float, // normalized radius
    val confidence: Float,
    val colorArgb: Long = 0xFF00E5FF
)

data class TrackedProjectile(
    val trackId: Int,
    val position: Vec2,
    val velocity: Vec2, // normalized units per second
    val radius: Float,
    val ageFrames: Int,
    val sourceName: String = "Projectile"
) {
    fun predictedPositionAt(dtSeconds: Float): Vec2 =
        Vec2(position.x + velocity.x * dtSeconds, position.y + velocity.y * dtSeconds)
}

data class CollisionPrediction(
    val projectileId: Int,
    val timeToCollisionSec: Float,
    val closestDistance: Float,
    val impactPoint: Vec2,
    val currentPos: Vec2,
    val velocity: Vec2,
    val dangerLevel: Float // 0f..1f
)

data class TacticalDecision(
    val moveDirection: Vec2, // unit vector or zero
    val safetyScore: Float,
    val minPredictedTtcSec: Float,
    val panicDodgeActive: Boolean,
    val triggerSkillTap: Boolean,
    val predictedCollisions: List<CollisionPrediction>,
    val candidateScores: List<Pair<Vec2, Float>> = emptyList(),
    val reason: String
)

data class VisionFrameResult(
    val timestampMs: Long,
    val frameWidth: Int,
    val frameHeight: Int,
    val analysisTimeMs: Long,
    val playerPos: Vec2?,
    val enemies: List<DetectedObject>,
    val projectiles: List<TrackedProjectile>,
    val loot: List<DetectedObject>,
    val levelUpDetected: Boolean,
    val retryDetected: Boolean,
    val decision: TacticalDecision
)

enum class AgentRunState(val labelKo: String) {
    IDLE("대기 중"),
    PERMISSION_REQUIRED("권한 설정 필요"),
    ARMED("준비 완료 (일시정지)"),
    RUNNING_LIVE("실시간 AI 자동 조작 중"),
    EMERGENCY_STOPPED("긴급 중지됨")
}

data class ControlConfig(
    val joystickCenterX: Float = 0.50f,
    val joystickCenterY: Float = 0.78f,
    val joystickDragRadiusRatio: Float = 0.12f,
    val targetFps: Int = 12,
    val autoLevelUpEnabled: Boolean = true,
    val autoRetryEnabled: Boolean = true,
    val levelUpSlot1X: Float = 0.22f,
    val levelUpSlot2X: Float = 0.50f,
    val levelUpSlot3X: Float = 0.78f,
    val levelUpSlotY: Float = 0.54f,
    val retryTapX: Float = 0.50f,
    val retryTapY: Float = 0.72f,
    val showRadarOverlay: Boolean = true
)

data class LiveTelemetryState(
    val runState: AgentRunState = AgentRunState.IDLE,
    val accessibilityConnected: Boolean = false,
    val mediaProjectionActive: Boolean = false,
    val notificationGranted: Boolean = false,
    val currentFps: Float = 0f,
    val inferenceLatencyMs: Long = 0L,
    val activeEpisodeSec: Float = 0f,
    val liveDodges: Int = 0,
    val liveLevelUps: Int = 0,
    val liveRetries: Int = 0,
    val lastVisionFrame: VisionFrameResult? = null,
    val actionLogs: List<String> = emptyList()
)

// Simulation & Weapon Models
data class SimWeaponInstance(
    val weaponId: Int,
    val name: String,
    val category: String,
    val level: Int,
    val baseDamage: Float,
    val fireRate: Float,
    val projectileSpeed: Float,
    val spreadCount: Int,
    val pierce: Int,
    val synergyTag: String,
    val cooldownTimer: Float = 0f,
    val totalDamageDealt: Float = 0f
)

data class SimLevelUpOffer(
    val weaponId: Int,
    val name: String,
    val category: String,
    val nextLevel: Int,
    val synergyComboName: String?,
    val predictedQScore: Float,
    val description: String
)

data class SimEnemy(
    val id: Int,
    val type: EnemyArchetype,
    val pos: Vec2,
    val vel: Vec2,
    val hp: Float,
    val maxHp: Float,
    val radius: Float,
    val fireTimer: Float
)

enum class EnemyArchetype(val labelKo: String) {
    CHASER("돌격형"),
    SPRAYER("탄막형"),
    SNIPER("저격형"),
    ELITE("엘리트 보스")
}

data class SimBullet(
    val id: Int,
    val isPlayerBullet: Boolean,
    val pos: Vec2,
    val vel: Vec2,
    val radius: Float,
    val damage: Float,
    val pierceLeft: Int,
    val colorHex: Long
)

data class SimXpGem(
    val id: Int,
    val pos: Vec2,
    val value: Float
)

data class SimSnapshot(
    val isRunning: Boolean = false,
    val isPausedForLevelUp: Boolean = false,
    val isGameOver: Boolean = false,
    val aiAutopilot: Boolean = true,
    val speedMultiplier: Int = 1,
    val episodeNumber: Int = 1,
    val elapsedSec: Float = 0f,
    val wave: Int = 1,
    val score: Int = 0,
    val playerPos: Vec2 = Vec2(0.5f, 0.55f),
    val playerHp: Float = 100f,
    val playerMaxHp: Float = 100f,
    val playerLevel: Int = 1,
    val xp: Float = 0f,
    val xpToNext: Float = 30f,
    val kills: Int = 0,
    val dodgedCount: Int = 0,
    val hitsTaken: Int = 0,
    val equippedWeapons: List<SimWeaponInstance> = emptyList(),
    val activeSynergies: List<String> = emptyList(),
    val enemies: List<SimEnemy> = emptyList(),
    val playerBullets: List<SimBullet> = emptyList(),
    val enemyBullets: List<SimBullet> = emptyList(),
    val xpGems: List<SimXpGem> = emptyList(),
    val levelUpOffers: List<SimLevelUpOffer> = emptyList(),
    val tacticalDecision: TacticalDecision? = null,
    val trackedProjectiles: List<TrackedProjectile> = emptyList()
)
