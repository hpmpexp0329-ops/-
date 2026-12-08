package com.example.data.repository

import com.example.data.local.AgentBrainEntity
import com.example.data.local.ApexDao
import com.example.data.local.ApexDatabase
import com.example.data.local.CustomObjectProfileEntity
import com.example.data.local.TrainingEpisodeEntity
import com.example.data.local.WeaponStatEntity
import com.example.data.local.WeaponSynergyEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

class ApexRepository(private val dao: ApexDao) {
    private val seedMutex = Mutex()
    @Volatile
    private var seeded = false

    val brainFlow: Flow<AgentBrainEntity?> = dao.observeBrain()
    val recentEpisodesFlow: Flow<List<TrainingEpisodeEntity>> = dao.observeRecentEpisodes()
    val weaponsFlow: Flow<List<WeaponStatEntity>> = dao.observeWeapons()
    val synergiesFlow: Flow<List<WeaponSynergyEntity>> = dao.observeSynergies()
    val objectProfilesFlow: Flow<List<CustomObjectProfileEntity>> = dao.observeObjectProfiles()

    suspend fun ensureSeeded() {
        if (seeded) return
        seedMutex.withLock {
            if (seeded) return
            if (dao.getBrainOnce() == null) {
                dao.upsertBrain(AgentBrainEntity())
            }
            if (dao.getWeaponsOnce().isEmpty()) {
                dao.insertWeapons(ApexDatabase.defaultWeapons)
            }
            if (dao.getSynergiesOnce().isEmpty()) {
                dao.insertSynergies(ApexDatabase.defaultSynergies)
            }
            if (dao.getEnabledObjectProfilesOnce().isEmpty()) {
                dao.insertObjectProfiles(ApexDatabase.defaultObjectProfiles)
            }
            seeded = true
        }
    }

    suspend fun getBrainOrDefault(): AgentBrainEntity {
        ensureSeeded()
        return dao.getBrainOnce() ?: AgentBrainEntity()
    }

    suspend fun saveBrain(brain: AgentBrainEntity) {
        dao.upsertBrain(brain.copy(lastUpdatedMs = System.currentTimeMillis()))
    }

    suspend fun recordEpisode(episode: TrainingEpisodeEntity) {
        dao.insertEpisode(episode)
    }

    suspend fun getWeapons(): List<WeaponStatEntity> {
        ensureSeeded()
        return dao.getWeaponsOnce()
    }

    suspend fun getSynergies(): List<WeaponSynergyEntity> {
        ensureSeeded()
        return dao.getSynergiesOnce()
    }

    suspend fun addCustomWeapon(weapon: WeaponStatEntity) {
        dao.insertWeapon(weapon.copy(isCustom = true))
    }

    suspend fun updateWeapon(weapon: WeaponStatEntity) {
        dao.updateWeapon(weapon)
    }

    suspend fun deleteWeapon(id: Int) {
        dao.deleteWeaponById(id)
    }

    suspend fun addSynergy(synergy: WeaponSynergyEntity) {
        dao.insertSynergy(synergy)
    }

    suspend fun updateSynergy(synergy: WeaponSynergyEntity) {
        dao.updateSynergy(synergy)
    }

    suspend fun getEnabledProfiles(): List<CustomObjectProfileEntity> {
        ensureSeeded()
        return dao.getEnabledObjectProfilesOnce()
    }

    suspend fun saveObjectProfile(profile: CustomObjectProfileEntity) {
        dao.insertObjectProfile(profile)
    }

    suspend fun updateObjectProfile(profile: CustomObjectProfileEntity) {
        dao.updateObjectProfile(profile)
    }

    suspend fun deleteObjectProfile(id: Int) {
        dao.deleteObjectProfileById(id)
    }

    suspend fun resetBrainAndEpisodes() {
        dao.upsertBrain(AgentBrainEntity())
        dao.clearEpisodes()
    }

    suspend fun exportBrainToJson(): String {
        val brain = getBrainOrDefault()
        val weapons = getWeapons()
        val synergies = getSynergies()
        val profiles = dao.getEnabledObjectProfilesOnce()
        val episodes = dao.getAllEpisodesOnce().takeLast(50)

        val root = JSONObject()
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())

        val brainObj = JSONObject().apply {
            put("generation", brain.generation)
            put("totalEpisodes", brain.totalEpisodes)
            put("bestSurvivalSec", brain.bestSurvivalSec.toDouble())
            put("avgDodgeRate", brain.avgDodgeRate.toDouble())
            put("epsilon", brain.epsilon.toDouble())
            put("dodgeWeight", brain.dodgeWeight.toDouble())
            put("kiteWeight", brain.kiteWeight.toDouble())
            put("aggroWeight", brain.aggroWeight.toDouble())
            put("lootWeight", brain.lootWeight.toDouble())
            put("dashPanicTtc", brain.dashPanicTtc.toDouble())
        }
        root.put("brain", brainObj)

        val weaponsArr = JSONArray()
        weapons.forEach { w ->
            weaponsArr.put(JSONObject().apply {
                put("name", w.name)
                put("category", w.category)
                put("baseDamage", w.baseDamage.toDouble())
                put("fireRate", w.fireRate.toDouble())
                put("projectileSpeed", w.projectileSpeed.toDouble())
                put("spreadCount", w.spreadCount)
                put("pierce", w.pierce)
                put("synergyTag", w.synergyTag)
                put("pickCount", w.pickCount)
                put("winCount", w.winCount)
                put("avgDpsObserved", w.avgDpsObserved.toDouble())
                put("learnedQValue", w.learnedQValue.toDouble())
                put("isCustom", w.isCustom)
            })
        }
        root.put("weapons", weaponsArr)

        val synArr = JSONArray()
        synergies.forEach { s ->
            synArr.put(JSONObject().apply {
                put("weaponAName", s.weaponAName)
                put("weaponBName", s.weaponBName)
                put("comboName", s.comboName)
                put("bonusDescription", s.bonusDescription)
                put("bonusMultiplier", s.bonusMultiplier.toDouble())
                put("triggerCount", s.triggerCount)
                put("winCount", s.winCount)
            })
        }
        root.put("synergies", synArr)

        val profArr = JSONArray()
        profiles.forEach { p ->
            profArr.put(JSONObject().apply {
                put("name", p.name)
                put("roleName", p.roleName)
                put("hueMin", p.hueMin.toDouble())
                put("hueMax", p.hueMax.toDouble())
                put("satMin", p.satMin.toDouble())
                put("valMin", p.valMin.toDouble())
                put("valMax", p.valMax.toDouble())
                put("minRadiusPx", p.minRadiusPx)
                put("maxRadiusPx", p.maxRadiusPx)
                put("previewColorHex", p.previewColorHex)
                put("enabled", p.enabled)
                put("isPreset", p.isPreset)
            })
        }
        root.put("profiles", profArr)

        val epArr = JSONArray()
        episodes.forEach { e ->
            epArr.put(JSONObject().apply {
                put("mode", e.mode)
                put("survivalSec", e.survivalSec.toDouble())
                put("waveReached", e.waveReached)
                put("score", e.score)
                put("enemiesDefeated", e.enemiesDefeated)
                put("projectilesDodged", e.projectilesDodged)
                put("hitsTaken", e.hitsTaken)
                put("totalReward", e.totalReward.toDouble())
                put("chosenWeaponsCsv", e.chosenWeaponsCsv)
            })
        }
        root.put("episodes", epArr)

        return root.toString(2)
    }

    suspend fun importBrainFromJson(jsonText: String): Boolean {
        return runCatching {
            val root = JSONObject(jsonText)
            val brainObj = root.getJSONObject("brain")
            val current = getBrainOrDefault()
            saveBrain(
                current.copy(
                    generation = brainObj.optInt("generation", current.generation),
                    totalEpisodes = brainObj.optInt("totalEpisodes", current.totalEpisodes),
                    bestSurvivalSec = brainObj.optDouble("bestSurvivalSec", current.bestSurvivalSec.toDouble()).toFloat(),
                    avgDodgeRate = brainObj.optDouble("avgDodgeRate", current.avgDodgeRate.toDouble()).toFloat(),
                    epsilon = brainObj.optDouble("epsilon", current.epsilon.toDouble()).toFloat(),
                    dodgeWeight = brainObj.optDouble("dodgeWeight", current.dodgeWeight.toDouble()).toFloat(),
                    kiteWeight = brainObj.optDouble("kiteWeight", current.kiteWeight.toDouble()).toFloat(),
                    aggroWeight = brainObj.optDouble("aggroWeight", current.aggroWeight.toDouble()).toFloat(),
                    lootWeight = brainObj.optDouble("lootWeight", current.lootWeight.toDouble()).toFloat(),
                    dashPanicTtc = brainObj.optDouble("dashPanicTtc", current.dashPanicTtc.toDouble()).toFloat()
                )
            )
            true
        }.getOrDefault(false)
    }
}
