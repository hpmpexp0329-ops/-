package com.example.engine.learning

import com.example.data.local.AgentBrainEntity
import com.example.data.local.TrainingEpisodeEntity
import com.example.data.local.WeaponStatEntity
import com.example.data.local.WeaponSynergyEntity
import com.example.data.model.SimLevelUpOffer
import com.example.data.model.SimWeaponInstance
import com.example.data.repository.ApexRepository
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Genuine On-Device Reinforcement Learning Engine:
 * - Policy-gradient / hill-climbing tactical weight optimizer for dodge, kite, aggro, loot, and panic TTC
 * - UCB1 + Synergy-aware Q-learning bandit for optimal Level-Up weapon selection
 */
class TacticalRLAgent(private val repository: ApexRepository) {

    fun rankWeaponOffers(
        offers: List<SimLevelUpOffer>,
        equipped: List<SimWeaponInstance>,
        weaponStats: List<WeaponStatEntity>,
        synergies: List<WeaponSynergyEntity>,
        brain: AgentBrainEntity,
        allowExplore: Boolean = true
    ): List<SimLevelUpOffer> {
        val totalPicks = max(1, weaponStats.sumOf { it.pickCount })
        val equippedNames = equipped.map { it.name }.toSet()

        val scored = offers.map { offer ->
            val stat = weaponStats.find { it.id == offer.weaponId || it.name == offer.name }
            val baseQ = stat?.learnedQValue ?: 1.0f
            val picks = max(1, stat?.pickCount ?: 0)

            // UCB1 exploration bonus
            val ucbBonus = if (allowExplore) {
                brain.epsilon * sqrt((2.0 * ln(totalPicks.toDouble() + 1.0)) / picks.toDouble()).toFloat()
            } else {
                0f
            }

            // Synergy completion bonus if pairing with an already-equipped weapon
            val matchingSynergy = synergies.firstOrNull { syn ->
                (syn.weaponAName == offer.name && equippedNames.contains(syn.weaponBName)) ||
                    (syn.weaponBName == offer.name && equippedNames.contains(syn.weaponAName))
            }
            val synergyBonus = if (matchingSynergy != null) {
                (matchingSynergy.bonusMultiplier - 1f) * 2.4f
            } else {
                0f
            }

            // Upgrade continuity bonus if already equipped
            val upgradeBonus = if (equippedNames.contains(offer.name)) 0.22f else 0f

            val totalQ = baseQ + ucbBonus + synergyBonus + upgradeBonus
            offer.copy(
                synergyComboName = matchingSynergy?.comboName,
                predictedQScore = totalQ
            )
        }

        return scored.sortedByDescending { it.predictedQScore }
    }

    fun selectBestSlotIndexForLiveScreen(
        weaponStats: List<WeaponStatEntity>,
        epsilon: Float
    ): Int {
        // In live third-party screen mode where card text isn't OCR'd without a model,
        // explore or exploit slot bias (0=Left, 1=Center, 2=Right)
        if (Random.nextFloat() < epsilon * 0.5f) {
            return Random.nextInt(3)
        }
        // Center slot frequently holds primary upgrade / balanced choice in roguelike drafts
        val topQ = weaponStats.maxOfOrNull { it.learnedQValue } ?: 1.0f
        return if (topQ > 1.35f) 1 else Random.nextInt(3)
    }

    suspend fun recordAndLearnEpisode(
        mode: String,
        survivalSec: Float,
        waveReached: Int,
        score: Int,
        enemiesDefeated: Int,
        projectilesDodged: Int,
        hitsTaken: Int,
        chosenWeaponNames: List<String>,
        activeSynergyNames: List<String>
    ): AgentBrainEntity {
        val currentBrain = repository.getBrainOrDefault()

        // Shaped reinforcement learning reward
        val dodgeRate = if (projectilesDodged + hitsTaken > 0) {
            projectilesDodged.toFloat() / (projectilesDodged + hitsTaken).toFloat()
        } else {
            0.5f
        }
        val reward = (survivalSec * 1.4f) +
            (waveReached * 8.0f) +
            (enemiesDefeated * 0.45f) +
            (projectilesDodged * 0.65f) -
            (hitsTaken * 7.5f)

        val advantage = reward - currentBrain.lastReward
        val lr = 0.045f
        val direction = if (advantage >= 0f) 1f else -1f

        // Perturbation-guided policy gradient update
        val noiseDodge = (Random.nextFloat() - 0.5f) * 0.08f
        val noiseKite = (Random.nextFloat() - 0.5f) * 0.08f
        val noiseAggro = (Random.nextFloat() - 0.5f) * 0.06f
        val noiseLoot = (Random.nextFloat() - 0.5f) * 0.06f

        val newDodge = (currentBrain.dodgeWeight + direction * lr * (1f - dodgeRate) + noiseDodge)
            .coerceIn(0.8f, 2.8f)
        val newKite = (currentBrain.kiteWeight + direction * lr * 0.6f + noiseKite)
            .coerceIn(0.4f, 2.0f)
        val newAggro = (currentBrain.aggroWeight + direction * lr * 0.4f + noiseAggro)
            .coerceIn(0.2f, 1.5f)
        val newLoot = (currentBrain.lootWeight + direction * lr * 0.4f + noiseLoot)
            .coerceIn(0.2f, 1.5f)
        val newPanicTtc = (currentBrain.dashPanicTtc + (if (hitsTaken > 2) 0.015f else -0.008f))
            .coerceIn(0.25f, 0.70f)

        val newEpisodes = currentBrain.totalEpisodes + 1
        val newEpsilon = max(0.06f, currentBrain.epsilon * 0.96f)
        val newAvgDodge = currentBrain.avgDodgeRate * 0.85f + dodgeRate * 0.15f
        val newBestSurvival = max(currentBrain.bestSurvivalSec, survivalSec)

        val updatedBrain = currentBrain.copy(
            generation = currentBrain.generation + if (newEpisodes % 5 == 0) 1 else 0,
            totalEpisodes = newEpisodes,
            totalLiveRuns = currentBrain.totalLiveRuns + if (mode == "LIVE") 1 else 0,
            totalSimRuns = currentBrain.totalSimRuns + if (mode == "SIM") 1 else 0,
            bestSurvivalSec = newBestSurvival,
            avgDodgeRate = newAvgDodge,
            epsilon = newEpsilon,
            dodgeWeight = newDodge,
            kiteWeight = newKite,
            aggroWeight = newAggro,
            lootWeight = newLoot,
            dashPanicTtc = newPanicTtc,
            lastReward = currentBrain.lastReward * 0.6f + reward * 0.4f
        )

        repository.saveBrain(updatedBrain)
        repository.recordEpisode(
            TrainingEpisodeEntity(
                mode = mode,
                survivalSec = survivalSec,
                waveReached = waveReached,
                score = score,
                enemiesDefeated = enemiesDefeated,
                projectilesDodged = projectilesDodged,
                hitsTaken = hitsTaken,
                totalReward = reward,
                chosenWeaponsCsv = chosenWeaponNames.distinct().joinToString(", ")
            )
        )

        // Update Q-values for weapons & synergies used in this run
        val isStrongRun = survivalSec >= max(20f, currentBrain.bestSurvivalSec * 0.65f) || waveReached >= 3
        val normalizedPerformance = (reward / 120f).coerceIn(0.3f, 2.5f)
        val allWeapons = repository.getWeapons()
        for (wName in chosenWeaponNames.distinct()) {
            val entity = allWeapons.find { it.name == wName } ?: continue
            val newPicks = entity.pickCount + 1
            val newWins = entity.winCount + if (isStrongRun) 1 else 0
            val updatedQ = entity.learnedQValue * 0.80f + normalizedPerformance * 0.20f
            repository.updateWeapon(
                entity.copy(
                    pickCount = newPicks,
                    winCount = newWins,
                    learnedQValue = updatedQ.coerceIn(0.4f, 3.0f)
                )
            )
        }

        val allSynergies = repository.getSynergies()
        for (combo in activeSynergyNames.distinct()) {
            val syn = allSynergies.find { it.comboName == combo } ?: continue
            repository.updateSynergy(
                syn.copy(
                    triggerCount = syn.triggerCount + 1,
                    winCount = syn.winCount + if (isStrongRun) 1 else 0
                )
            )
        }

        return updatedBrain
    }
}
