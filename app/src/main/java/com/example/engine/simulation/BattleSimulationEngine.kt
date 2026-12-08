package com.example.engine.simulation

import com.example.data.local.AgentBrainEntity
import com.example.data.local.WeaponStatEntity
import com.example.data.local.WeaponSynergyEntity
import com.example.data.model.EnemyArchetype
import com.example.data.model.SimBullet
import com.example.data.model.SimEnemy
import com.example.data.model.SimLevelUpOffer
import com.example.data.model.SimSnapshot
import com.example.data.model.SimWeaponInstance
import com.example.data.model.SimXpGem
import com.example.data.model.TacticalDecision
import com.example.data.model.TrackedProjectile
import com.example.data.model.Vec2
import com.example.engine.learning.TacticalRLAgent
import com.example.engine.prediction.ProjectileTrackerAndPredictor
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Full 2D Bullet-Hell Shooting Roguelike Simulation Engine.
 * Drives both interactive visual simulation (1x/5x) and headless accelerated AI self-play.
 */
class BattleSimulationEngine(
    private val predictor: ProjectileTrackerAndPredictor,
    private val rlAgent: TacticalRLAgent
) {
    private var nextEntityId = 1
    private val playerRadius = 0.022f
    private val playerSpeed = 0.34f

    private var playerPos = Vec2(0.5f, 0.56f)
    private var manualInputDir = Vec2(0f, 0f)
    private var playerHp = 100f
    private var playerMaxHp = 100f
    private var playerLevel = 1
    private var xp = 0f
    private var xpToNext = 28f
    private var elapsedSec = 0f
    private var wave = 1
    private var score = 0
    private var kills = 0
    private var dodgedCount = 0
    private var hitsTaken = 0
    private var invulnTimer = 0f
    private var spawnTimer = 0.4f

    private val equippedWeapons = mutableListOf<SimWeaponInstance>()
    private val activeSynergies = mutableListOf<String>()
    private val enemies = mutableListOf<SimEnemy>()
    private val playerBullets = mutableListOf<SimBullet>()
    private val enemyBullets = mutableListOf<SimBullet>()
    private val xpGems = mutableListOf<SimXpGem>()
    private val pendingOffers = mutableListOf<SimLevelUpOffer>()
    private var lastDecision: TacticalDecision? = null

    private var cachedWeapons: List<WeaponStatEntity> = emptyList()
    private var cachedSynergies: List<WeaponSynergyEntity> = emptyList()
    private var currentBrain: AgentBrainEntity = AgentBrainEntity()

    var isRunning: Boolean = false
        private set
    var isPausedForLevelUp: Boolean = false
        private set
    var isGameOver: Boolean = false
        private set
    var aiAutopilot: Boolean = true
    var speedMultiplier: Int = 1
    var episodeNumber: Int = 1
        private set

    fun setContextData(
        brain: AgentBrainEntity,
        weapons: List<WeaponStatEntity>,
        synergies: List<WeaponSynergyEntity>
    ) {
        currentBrain = brain
        cachedWeapons = weapons
        cachedSynergies = synergies
    }

    fun setManualMove(dir: Vec2) {
        manualInputDir = dir
    }

    fun resetEpisode(
        episodeNum: Int = episodeNumber,
        autoStart: Boolean = true
    ) {
        episodeNumber = episodeNum
        playerPos = Vec2(0.5f, 0.56f)
        manualInputDir = Vec2(0f, 0f)
        playerHp = 100f
        playerMaxHp = 100f
        playerLevel = 1
        xp = 0f
        xpToNext = 28f
        elapsedSec = 0f
        wave = 1
        score = 0
        kills = 0
        dodgedCount = 0
        hitsTaken = 0
        invulnTimer = 0f
        spawnTimer = 0.3f

        enemies.clear()
        playerBullets.clear()
        enemyBullets.clear()
        xpGems.clear()
        pendingOffers.clear()
        activeSynergies.clear()
        equippedWeapons.clear()

        val starter = cachedWeapons.firstOrNull()
        if (starter != null) {
            equippedWeapons.add(
                SimWeaponInstance(
                    weaponId = starter.id,
                    name = starter.name,
                    category = starter.category,
                    level = 1,
                    baseDamage = starter.baseDamage,
                    fireRate = starter.fireRate,
                    projectileSpeed = starter.projectileSpeed,
                    spreadCount = starter.spreadCount,
                    pierce = starter.pierce,
                    synergyTag = starter.synergyTag
                )
            )
        } else {
            equippedWeapons.add(
                SimWeaponInstance(
                    weaponId = 1,
                    name = "플라즈마 캐논",
                    category = "에너지 직사",
                    level = 1,
                    baseDamage = 24f,
                    fireRate = 2.4f,
                    projectileSpeed = 0.85f,
                    spreadCount = 1,
                    pierce = 1,
                    synergyTag = "PLASMA"
                )
            )
        }

        spawnWaveBurst(count = 4)
        isPausedForLevelUp = false
        isGameOver = false
        isRunning = autoStart
        lastDecision = null
    }

    fun pauseOrResume(running: Boolean) {
        isRunning = running
    }

    fun chooseWeaponOffer(offer: SimLevelUpOffer) {
        val existingIdx = equippedWeapons.indexOfFirst { it.name == offer.name }
        if (existingIdx >= 0) {
            val cur = equippedWeapons[existingIdx]
            equippedWeapons[existingIdx] = cur.copy(
                level = cur.level + 1,
                baseDamage = cur.baseDamage * 1.18f,
                fireRate = cur.fireRate * 1.10f,
                spreadCount = if (cur.level % 2 == 1) cur.spreadCount + 1 else cur.spreadCount
            )
        } else {
            val template = cachedWeapons.find { it.name == offer.name }
            if (template != null) {
                equippedWeapons.add(
                    SimWeaponInstance(
                        weaponId = template.id,
                        name = template.name,
                        category = template.category,
                        level = 1,
                        baseDamage = template.baseDamage,
                        fireRate = template.fireRate,
                        projectileSpeed = template.projectileSpeed,
                        spreadCount = template.spreadCount,
                        pierce = template.pierce,
                        synergyTag = template.synergyTag
                    )
                )
            }
        }
        recomputeSynergies()
        pendingOffers.clear()
        isPausedForLevelUp = false
    }

    private fun recomputeSynergies() {
        val names = equippedWeapons.map { it.name }.toSet()
        for (syn in cachedSynergies) {
            if (names.contains(syn.weaponAName) && names.contains(syn.weaponBName)) {
                if (!activeSynergies.contains(syn.comboName)) {
                    activeSynergies.add(syn.comboName)
                }
            }
        }
    }

    /**
     * Advances simulation by dt seconds (returns true if Game Over occurred on this step).
     */
    fun step(dt: Float = 1f / 60f): Boolean {
        if (!isRunning || isPausedForLevelUp || isGameOver) return false

        elapsedSec += dt
        wave = 1 + (elapsedSec / 14f).toInt()
        if (invulnTimer > 0f) invulnTimer = (invulnTimer - dt).coerceAtLeast(0f)

        // Build tracked projectiles directly from enemy bullets
        val trackedProjectiles = enemyBullets.map { b ->
            TrackedProjectile(
                trackId = b.id,
                position = b.pos,
                velocity = b.vel,
                radius = b.radius,
                ageFrames = 5
            )
        }

        // Decide movement via AI predictor or manual touch
        val moveVec: Vec2 = if (aiAutopilot) {
            val decision = predictor.decideTacticalMove(
                playerPos = playerPos,
                playerRadius = playerRadius,
                projectiles = trackedProjectiles,
                enemies = enemies.map { it.pos },
                loot = xpGems.map { it.pos },
                brain = currentBrain,
                playerSpeedNorm = playerSpeed
            )
            lastDecision = decision
            decision.moveDirection
        } else {
            lastDecision = TacticalDecision(
                moveDirection = manualInputDir,
                safetyScore = 0f,
                minPredictedTtcSec = predictor.predictCollisions(playerPos, playerRadius, trackedProjectiles)
                    .minOfOrNull { it.timeToCollisionSec } ?: 9.9f,
                panicDodgeActive = false,
                triggerSkillTap = false,
                predictedCollisions = predictor.predictCollisions(playerPos, playerRadius, trackedProjectiles).take(8),
                reason = "수동 조작 모드"
            )
            manualInputDir
        }

        playerPos = Vec2(
            (playerPos.x + moveVec.x * playerSpeed * dt).coerceIn(0.05f, 0.95f),
            (playerPos.y + moveVec.y * playerSpeed * dt).coerceIn(0.10f, 0.89f)
        )

        // Spawn enemies periodically
        spawnTimer -= dt
        if (spawnTimer <= 0f) {
            val maxEnemies = min(22, 5 + wave * 2)
            if (enemies.size < maxEnemies) {
                spawnWaveBurst(count = 1 + (wave / 3).coerceAtMost(2))
            }
            spawnTimer = (1.6f - wave * 0.08f).coerceAtLeast(0.45f)
        }

        // Fire equipped weapons at nearest enemy
        val synergyBonusMult = 1f + activeSynergies.size * 0.22f
        val nearestEnemy = enemies.minByOrNull { (it.pos - playerPos).length() }
        for (i in equippedWeapons.indices) {
            val w = equippedWeapons[i]
            val nextCd = w.cooldownTimer - dt
            if (nextCd <= 0f && nearestEnemy != null) {
                fireWeapon(w, nearestEnemy.pos, synergyBonusMult)
                equippedWeapons[i] = w.copy(cooldownTimer = 1f / w.fireRate)
            } else {
                equippedWeapons[i] = w.copy(cooldownTimer = nextCd)
            }
        }

        // Update player bullets & check enemy hits
        val pBulletIter = playerBullets.iterator()
        while (pBulletIter.hasNext()) {
            val b = pBulletIter.next()
            val nextPos = b.pos + b.vel * dt
            if (nextPos.x !in -0.05f..1.05f || nextPos.y !in -0.05f..1.05f) {
                pBulletIter.remove()
                continue
            }
            var updatedBullet = b.copy(pos = nextPos)
            var removeBullet = false
            val eIter = enemies.listIterator()
            while (eIter.hasNext()) {
                val enemy = eIter.next()
                if ((enemy.pos - updatedBullet.pos).length() <= enemy.radius + updatedBullet.radius) {
                    val newHp = enemy.hp - updatedBullet.damage
                    if (newHp <= 0f) {
                        eIter.remove()
                        kills++
                        score += when (enemy.type) {
                            EnemyArchetype.ELITE -> 150
                            EnemyArchetype.SPRAYER -> 45
                            EnemyArchetype.SNIPER -> 50
                            EnemyArchetype.CHASER -> 25
                        }
                        xpGems.add(
                            SimXpGem(
                                id = nextEntityId++,
                                pos = enemy.pos,
                                value = if (enemy.type == EnemyArchetype.ELITE) 28f else 10f
                            )
                        )
                    } else {
                        eIter.set(enemy.copy(hp = newHp))
                    }
                    if (updatedBullet.pierceLeft <= 0) {
                        removeBullet = true
                        break
                    } else {
                        updatedBullet = updatedBullet.copy(pierceLeft = updatedBullet.pierceLeft - 1)
                    }
                }
            }
            if (removeBullet) {
                pBulletIter.remove()
            } else {
                val idx = playerBullets.indexOf(b)
                if (idx >= 0) playerBullets[idx] = updatedBullet
            }
        }

        // Update enemies & enemy firing
        for (i in enemies.indices) {
            val e = enemies[i]
            val toPlayer = (playerPos - e.pos).normalized()
            val moveSpeed = when (e.type) {
                EnemyArchetype.CHASER -> 0.12f + wave * 0.005f
                EnemyArchetype.SPRAYER -> 0.065f
                EnemyArchetype.SNIPER -> 0.05f
                EnemyArchetype.ELITE -> 0.075f
            }
            val nextPos = Vec2(
                (e.pos.x + toPlayer.x * moveSpeed * dt).coerceIn(0.03f, 0.97f),
                (e.pos.y + toPlayer.y * moveSpeed * dt).coerceIn(0.08f, 0.92f)
            )
            var nextFire = e.fireTimer - dt
            if (nextFire <= 0f) {
                fireEnemyPattern(e, toPlayer)
                nextFire = when (e.type) {
                    EnemyArchetype.CHASER -> 2.8f
                    EnemyArchetype.SPRAYER -> 2.1f
                    EnemyArchetype.SNIPER -> 1.85f
                    EnemyArchetype.ELITE -> 1.35f
                }
            }
            enemies[i] = e.copy(pos = nextPos, vel = toPlayer * moveSpeed, fireTimer = nextFire)

            // Melee collision check
            if ((nextPos - playerPos).length() < e.radius + playerRadius && invulnTimer <= 0f) {
                applyPlayerDamage(16f)
            }
        }

        // Update enemy bullets & dodge counting
        val eBulletIter = enemyBullets.iterator()
        while (eBulletIter.hasNext()) {
            val b = eBulletIter.next()
            val nextPos = b.pos + b.vel * dt
            if (nextPos.x !in -0.05f..1.05f || nextPos.y !in -0.05f..1.05f) {
                eBulletIter.remove()
                dodgedCount++
                continue
            }
            if ((nextPos - playerPos).length() <= playerRadius + b.radius) {
                eBulletIter.remove()
                if (invulnTimer <= 0f) {
                    applyPlayerDamage(b.damage)
                }
                continue
            }
            val idx = enemyBullets.indexOf(b)
            if (idx >= 0) enemyBullets[idx] = b.copy(pos = nextPos)
        }

        // Collect XP gems (magnet radius)
        val gemIter = xpGems.iterator()
        while (gemIter.hasNext()) {
            val g = gemIter.next()
            val dist = (playerPos - g.pos).length()
            if (dist < 0.045f) {
                gemIter.remove()
                xp += g.value
                score += 5
            } else if (dist < 0.16f) {
                val pull = (playerPos - g.pos).normalized() * 0.45f * dt
                val idx = xpGems.indexOf(g)
                if (idx >= 0) xpGems[idx] = g.copy(pos = g.pos + pull)
            }
        }

        // Level up trigger
        if (xp >= xpToNext) {
            xp -= xpToNext
            playerLevel++
            xpToNext = (xpToNext * 1.32f)
            playerHp = min(playerMaxHp, playerHp + 15f)
            generateLevelUpOffers()
            if (aiAutopilot) {
                // AI automatically picks optimal weapon using RL Q-values + Synergy check
                val best = pendingOffers.maxByOrNull { it.predictedQScore }
                if (best != null) {
                    chooseWeaponOffer(best)
                }
            } else {
                isPausedForLevelUp = true
            }
        }

        return isGameOver
    }

    private fun applyPlayerDamage(dmg: Float) {
        playerHp = (playerHp - dmg).coerceAtLeast(0f)
        hitsTaken++
        invulnTimer = 0.45f
        if (playerHp <= 0f) {
            isGameOver = true
            isRunning = false
        }
    }

    private fun fireWeapon(w: SimWeaponInstance, targetPos: Vec2, synergyMult: Float) {
        val baseDir = (targetPos - playerPos).normalized()
        val baseAngle = atan2(baseDir.y, baseDir.x)
        val count = w.spreadCount.coerceIn(1, 6)
        val spreadArc = 0.22f
        val colorHex = when (w.synergyTag) {
            "CRYO" -> 0xFF67E8F9
            "RAIL" -> 0xFFFDE047
            "MISSILE" -> 0xFF4ADE80
            "VOID" -> 0xFFC084FC
            else -> 0xFF00E5FF
        }

        for (k in 0 until count) {
            val offsetAngle = if (count == 1) 0f else (k - (count - 1) / 2f) * (spreadArc / count)
            val ang = baseAngle + offsetAngle
            val vel = Vec2(cos(ang), sin(ang)) * w.projectileSpeed
            playerBullets.add(
                SimBullet(
                    id = nextEntityId++,
                    isPlayerBullet = true,
                    pos = playerPos,
                    vel = vel,
                    radius = 0.011f,
                    damage = w.baseDamage * synergyMult,
                    pierceLeft = w.pierce,
                    colorHex = colorHex
                )
            )
        }
    }

    private fun fireEnemyPattern(e: SimEnemy, toPlayer: Vec2) {
        val baseAngle = atan2(toPlayer.y, toPlayer.x)
        when (e.type) {
            EnemyArchetype.CHASER -> {
                if (Random.nextFloat() < 0.45f) {
                    enemyBullets.add(
                        SimBullet(
                            id = nextEntityId++,
                            isPlayerBullet = false,
                            pos = e.pos,
                            vel = toPlayer * 0.26f,
                            radius = 0.012f,
                            damage = 12f,
                            pierceLeft = 0,
                            colorHex = 0xFFFF4D6D
                        )
                    )
                }
            }
            EnemyArchetype.SPRAYER -> {
                val petals = 6 + (wave / 3).coerceAtMost(4)
                for (p in 0 until petals) {
                    val ang = baseAngle + p * (2f * PI.toFloat() / petals)
                    enemyBullets.add(
                        SimBullet(
                            id = nextEntityId++,
                            isPlayerBullet = false,
                            pos = e.pos,
                            vel = Vec2(cos(ang), sin(ang)) * 0.22f,
                            radius = 0.011f,
                            damage = 11f,
                            pierceLeft = 0,
                            colorHex = 0xFFFF4D6D
                        )
                    )
                }
            }
            EnemyArchetype.SNIPER -> {
                enemyBullets.add(
                    SimBullet(
                        id = nextEntityId++,
                        isPlayerBullet = false,
                        pos = e.pos,
                        vel = toPlayer * (0.40f + wave * 0.015f),
                        radius = 0.011f,
                        damage = 17f,
                        pierceLeft = 0,
                        colorHex = 0xFFFF2E63
                    )
                )
            }
            EnemyArchetype.ELITE -> {
                val petals = 10
                for (p in 0 until petals) {
                    val ang = baseAngle + p * (2f * PI.toFloat() / petals)
                    enemyBullets.add(
                        SimBullet(
                            id = nextEntityId++,
                            isPlayerBullet = false,
                            pos = e.pos,
                            vel = Vec2(cos(ang), sin(ang)) * 0.25f,
                            radius = 0.014f,
                            damage = 18f,
                            pierceLeft = 0,
                            colorHex = 0xFFFF4D6D
                        )
                    )
                }
            }
        }
    }

    private fun spawnWaveBurst(count: Int) {
        for (i in 0 until count) {
            val edge = Random.nextInt(4)
            val pos = when (edge) {
                0 -> Vec2(Random.nextFloat().coerceIn(0.08f, 0.92f), 0.09f)
                1 -> Vec2(Random.nextFloat().coerceIn(0.08f, 0.92f), 0.90f)
                2 -> Vec2(0.05f, Random.nextFloat().coerceIn(0.12f, 0.88f))
                else -> Vec2(0.95f, Random.nextFloat().coerceIn(0.12f, 0.88f))
            }
            val roll = Random.nextFloat()
            val archetype = when {
                wave >= 3 && roll < 0.12f -> EnemyArchetype.ELITE
                roll < 0.35f -> EnemyArchetype.SPRAYER
                roll < 0.62f -> EnemyArchetype.SNIPER
                else -> EnemyArchetype.CHASER
            }
            val hpScale = 1f + (wave - 1) * 0.28f
            val baseHp = when (archetype) {
                EnemyArchetype.CHASER -> 32f
                EnemyArchetype.SPRAYER -> 52f
                EnemyArchetype.SNIPER -> 40f
                EnemyArchetype.ELITE -> 165f
            } * hpScale
            val radius = if (archetype == EnemyArchetype.ELITE) 0.036f else 0.023f
            enemies.add(
                SimEnemy(
                    id = nextEntityId++,
                    type = archetype,
                    pos = pos,
                    vel = Vec2(0f, 0f),
                    hp = baseHp,
                    maxHp = baseHp,
                    radius = radius,
                    fireTimer = 0.8f + Random.nextFloat() * 0.9f
                )
            )
        }
    }

    private fun generateLevelUpOffers() {
        val pool = if (cachedWeapons.isNotEmpty()) cachedWeapons else emptyList()
        val picked = pool.shuffled().take(3)
        val rawOffers = picked.map { w ->
            val existing = equippedWeapons.find { it.name == w.name }
            val nextLvl = (existing?.level ?: 0) + 1
            SimLevelUpOffer(
                weaponId = w.id,
                name = w.name,
                category = w.category,
                nextLevel = nextLvl,
                synergyComboName = null,
                predictedQScore = w.learnedQValue,
                description = "피해량 ${w.baseDamage.toInt()} · 연사 ${w.fireRate}/s · 탄수 ${w.spreadCount}"
            )
        }
        pendingOffers.clear()
        pendingOffers.addAll(
            rlAgent.rankWeaponOffers(
                offers = rawOffers,
                equipped = equippedWeapons,
                weaponStats = cachedWeapons,
                synergies = cachedSynergies,
                brain = currentBrain,
                allowExplore = aiAutopilot
            )
        )
    }

    /**
     * Runs N full headless self-play training episodes in background to rapidly
     * improve AI evasion weights and weapon Q-values, persisting every episode.
     */
    suspend fun runTurboTrainingEpisodes(
        episodeCount: Int,
        onProgress: (Int, AgentBrainEntity) -> Unit
    ) {
        val prevAi = aiAutopilot
        aiAutopilot = true
        for (ep in 1..episodeCount) {
            val weapons = cachedWeapons
            val synergies = cachedSynergies
            setContextData(currentBrain, weapons, synergies)
            resetEpisode(episodeNum = currentBrain.totalEpisodes + 1, autoStart = true)

            val maxSteps = 60 * 55 // cap at 55s simulated per turbo episode
            var steps = 0
            while (!isGameOver && steps < maxSteps) {
                step(1f / 60f)
                steps++
            }

            currentBrain = rlAgent.recordAndLearnEpisode(
                mode = "SIM",
                survivalSec = elapsedSec,
                waveReached = wave,
                score = score,
                enemiesDefeated = kills,
                projectilesDodged = dodgedCount,
                hitsTaken = hitsTaken,
                chosenWeaponNames = equippedWeapons.map { it.name },
                activeSynergyNames = activeSynergies.toList()
            )
            onProgress(ep, currentBrain)
        }
        aiAutopilot = prevAi
        resetEpisode(episodeNum = currentBrain.totalEpisodes + 1, autoStart = false)
    }

    fun snapshot(): SimSnapshot {
        val tracked = enemyBullets.map { b ->
            TrackedProjectile(b.id, b.pos, b.vel, b.radius, 5)
        }
        return SimSnapshot(
            isRunning = isRunning,
            isPausedForLevelUp = isPausedForLevelUp,
            isGameOver = isGameOver,
            aiAutopilot = aiAutopilot,
            speedMultiplier = speedMultiplier,
            episodeNumber = episodeNumber,
            elapsedSec = elapsedSec,
            wave = wave,
            score = score,
            playerPos = playerPos,
            playerHp = playerHp,
            playerMaxHp = playerMaxHp,
            playerLevel = playerLevel,
            xp = xp,
            xpToNext = xpToNext,
            kills = kills,
            dodgedCount = dodgedCount,
            hitsTaken = hitsTaken,
            equippedWeapons = equippedWeapons.toList(),
            activeSynergies = activeSynergies.toList(),
            enemies = enemies.toList(),
            playerBullets = playerBullets.toList(),
            enemyBullets = enemyBullets.toList(),
            xpGems = xpGems.toList(),
            levelUpOffers = pendingOffers.toList(),
            tacticalDecision = lastDecision,
            trackedProjectiles = tracked
        )
    }
}
