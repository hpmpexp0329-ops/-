package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "agent_brain")
data class AgentBrainEntity(
    @PrimaryKey val id: Int = 1,
    val generation: Int = 1,
    val totalEpisodes: Int = 0,
    val totalLiveRuns: Int = 0,
    val totalSimRuns: Int = 0,
    val bestSurvivalSec: Float = 0f,
    val avgDodgeRate: Float = 0.5f,
    val epsilon: Float = 0.30f,
    val dodgeWeight: Float = 1.60f,
    val kiteWeight: Float = 0.85f,
    val aggroWeight: Float = 0.55f,
    val lootWeight: Float = 0.70f,
    val dashPanicTtc: Float = 0.42f,
    val lastReward: Float = 0f,
    val lastUpdatedMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "training_episodes")
data class TrainingEpisodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mode: String, // "SIM" or "LIVE"
    val timestampMs: Long = System.currentTimeMillis(),
    val survivalSec: Float,
    val waveReached: Int,
    val score: Int,
    val enemiesDefeated: Int,
    val projectilesDodged: Int,
    val hitsTaken: Int,
    val totalReward: Float,
    val chosenWeaponsCsv: String
)

@Entity(tableName = "weapon_stats")
data class WeaponStatEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val category: String,
    val baseDamage: Float,
    val fireRate: Float,
    val projectileSpeed: Float,
    val spreadCount: Int,
    val pierce: Int,
    val synergyTag: String,
    val pickCount: Int = 0,
    val winCount: Int = 0,
    val avgDpsObserved: Float = 0f,
    val learnedQValue: Float = 1.0f,
    val isCustom: Boolean = false
)

@Entity(tableName = "weapon_synergies")
data class WeaponSynergyEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val weaponAName: String,
    val weaponBName: String,
    val comboName: String,
    val bonusDescription: String,
    val bonusMultiplier: Float,
    val triggerCount: Int = 0,
    val winCount: Int = 0
)

@Entity(tableName = "custom_object_profiles")
data class CustomObjectProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val roleName: String, // ObjectRole.name
    val hueMin: Float, // 0..360
    val hueMax: Float, // 0..360
    val satMin: Float, // 0..1
    val valMin: Float, // 0..1
    val valMax: Float, // 0..1
    val minRadiusPx: Int,
    val maxRadiusPx: Int,
    val previewColorHex: Long,
    val enabled: Boolean = true,
    val isPreset: Boolean = false
)
