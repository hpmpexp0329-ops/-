package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ApexDao {
    // Agent Brain
    @Query("SELECT * FROM agent_brain WHERE id = 1")
    fun observeBrain(): Flow<AgentBrainEntity?>

    @Query("SELECT * FROM agent_brain WHERE id = 1")
    suspend fun getBrainOnce(): AgentBrainEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBrain(brain: AgentBrainEntity)

    // Training Episodes
    @Query("SELECT * FROM training_episodes ORDER BY timestampMs DESC LIMIT 100")
    fun observeRecentEpisodes(): Flow<List<TrainingEpisodeEntity>>

    @Query("SELECT * FROM training_episodes ORDER BY timestampMs ASC")
    suspend fun getAllEpisodesOnce(): List<TrainingEpisodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpisode(episode: TrainingEpisodeEntity)

    @Query("DELETE FROM training_episodes")
    suspend fun clearEpisodes()

    // Weapons
    @Query("SELECT * FROM weapon_stats ORDER BY learnedQValue DESC, pickCount DESC")
    fun observeWeapons(): Flow<List<WeaponStatEntity>>

    @Query("SELECT * FROM weapon_stats")
    suspend fun getWeaponsOnce(): List<WeaponStatEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWeapons(weapons: List<WeaponStatEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWeapon(weapon: WeaponStatEntity)

    @Update
    suspend fun updateWeapon(weapon: WeaponStatEntity)

    @Query("DELETE FROM weapon_stats WHERE id = :id")
    suspend fun deleteWeaponById(id: Int)

    // Synergies
    @Query("SELECT * FROM weapon_synergies ORDER BY bonusMultiplier DESC")
    fun observeSynergies(): Flow<List<WeaponSynergyEntity>>

    @Query("SELECT * FROM weapon_synergies")
    suspend fun getSynergiesOnce(): List<WeaponSynergyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSynergies(synergies: List<WeaponSynergyEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSynergy(synergy: WeaponSynergyEntity)

    @Update
    suspend fun updateSynergy(synergy: WeaponSynergyEntity)

    // Custom Object Profiles
    @Query("SELECT * FROM custom_object_profiles ORDER BY isPreset ASC, id ASC")
    fun observeObjectProfiles(): Flow<List<CustomObjectProfileEntity>>

    @Query("SELECT * FROM custom_object_profiles WHERE enabled = 1")
    suspend fun getEnabledObjectProfilesOnce(): List<CustomObjectProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertObjectProfiles(profiles: List<CustomObjectProfileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertObjectProfile(profile: CustomObjectProfileEntity)

    @Update
    suspend fun updateObjectProfile(profile: CustomObjectProfileEntity)

    @Query("DELETE FROM custom_object_profiles WHERE id = :id")
    suspend fun deleteObjectProfileById(id: Int)
}
