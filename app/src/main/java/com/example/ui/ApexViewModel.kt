package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ApexApplication
import com.example.data.local.AgentBrainEntity
import com.example.data.local.CustomObjectProfileEntity
import com.example.data.local.TrainingEpisodeEntity
import com.example.data.local.WeaponStatEntity
import com.example.data.local.WeaponSynergyEntity
import com.example.data.model.ControlConfig
import com.example.data.model.LiveTelemetryState
import com.example.data.model.ObjectRole
import com.example.data.model.SimLevelUpOffer
import com.example.data.model.SimSnapshot
import com.example.data.model.Vec2
import com.example.data.model.VisionFrameResult
import com.example.engine.vision.SampledHsvColor
import com.example.engine.vision.ScreenVisionAnalyzer
import com.example.service.ApexAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TurboTrainingUiState(
    val isRunning: Boolean = false,
    val completedEpisodes: Int = 0,
    val totalTargetEpisodes: Int = 0
)

data class ScreenshotStudioState(
    val bitmap: Bitmap? = null,
    val sampledPoint: Vec2? = null,
    val sampledColor: SampledHsvColor? = null,
    val visionResult: VisionFrameResult? = null
)

class ApexViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ApexApplication
    private val repository = app.repository
    private val rlAgent = app.rlAgent
    private val simEngine = app.simulationEngine
    private val coordinator = app.liveCoordinator
    private val visionAnalyzer = app.visionAnalyzer
    private val predictor = app.predictor

    val brain: StateFlow<AgentBrainEntity> = repository.brainFlow
        .combine(MutableStateFlow(Unit)) { b, _ -> b ?: AgentBrainEntity() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AgentBrainEntity())

    val recentEpisodes: StateFlow<List<TrainingEpisodeEntity>> = repository.recentEpisodesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val weapons: StateFlow<List<WeaponStatEntity>> = repository.weaponsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val synergies: StateFlow<List<WeaponSynergyEntity>> = repository.synergiesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val objectProfiles: StateFlow<List<CustomObjectProfileEntity>> = repository.objectProfilesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val liveTelemetry: StateFlow<LiveTelemetryState> = coordinator.telemetry
    val controlConfig: StateFlow<ControlConfig> = coordinator.config

    private val _simSnapshot = MutableStateFlow(simEngine.snapshot())
    val simSnapshot: StateFlow<SimSnapshot> = _simSnapshot.asStateFlow()

    private val _turboState = MutableStateFlow(TurboTrainingUiState())
    val turboState: StateFlow<TurboTrainingUiState> = _turboState.asStateFlow()

    private val _screenshotState = MutableStateFlow(ScreenshotStudioState())
    val screenshotState: StateFlow<ScreenshotStudioState> = _screenshotState.asStateFlow()

    private val _statusBannerMessage = MutableStateFlow<String?>(null)
    val statusBannerMessage: StateFlow<String?> = _statusBannerMessage.asStateFlow()

    private var simLoopJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            syncSimContext()
            simEngine.resetEpisode(episodeNum = brain.value.totalEpisodes + 1, autoStart = false)
            _simSnapshot.value = simEngine.snapshot()
        }
    }

    private suspend fun syncSimContext() {
        val b = repository.getBrainOrDefault()
        val w = repository.getWeapons()
        val s = repository.getSynergies()
        simEngine.setContextData(b, w, s)
    }

    fun refreshSystemPermissionStates(notificationGranted: Boolean) {
        coordinator.setNotificationPermission(notificationGranted)
        // Check Android Accessibility setting as a backup check
        val enabledInSettings = isAccessibilityServiceEnabledInSettings(app)
        if (!enabledInSettings && coordinator.telemetry.value.accessibilityConnected) {
            coordinator.attachAccessibilityService(null)
        }
    }

    fun isAccessibilityEnabled(): Boolean {
        return coordinator.telemetry.value.accessibilityConnected ||
            isAccessibilityServiceEnabledInSettings(app)
    }

    fun startLiveAutomation() {
        coordinator.startLiveAutomation()
    }

    fun pauseLiveAutomation() {
        coordinator.pauseLiveAutomation()
    }

    fun emergencyStop(reason: String = "사용자 긴급 중지") {
        coordinator.emergencyStop(reason)
        pauseSimulation()
    }

    fun clearEmergencyState() {
        coordinator.clearEmergencyState()
    }

    fun updateControlConfig(transform: (ControlConfig) -> ControlConfig) {
        coordinator.updateConfig(transform)
    }

    // Simulation Controls
    fun startOrResumeSimulation() {
        viewModelScope.launch {
            syncSimContext()
            if (simEngine.isGameOver) {
                simEngine.resetEpisode(episodeNum = brain.value.totalEpisodes + 1, autoStart = true)
            } else {
                simEngine.pauseOrResume(true)
            }
            _simSnapshot.value = simEngine.snapshot()
            launchSimLoopIfNeeded()
        }
    }

    fun pauseSimulation() {
        simEngine.pauseOrResume(false)
        simLoopJob?.cancel()
        simLoopJob = null
        _simSnapshot.value = simEngine.snapshot()
    }

    fun resetSimulation() {
        simLoopJob?.cancel()
        simLoopJob = null
        viewModelScope.launch {
            syncSimContext()
            simEngine.resetEpisode(episodeNum = brain.value.totalEpisodes + 1, autoStart = false)
            _simSnapshot.value = simEngine.snapshot()
        }
    }

    fun toggleSimAutopilot(enabled: Boolean) {
        simEngine.aiAutopilot = enabled
        _simSnapshot.value = simEngine.snapshot()
    }

    fun setSimSpeedMultiplier(speed: Int) {
        simEngine.speedMultiplier = speed.coerceIn(1, 4)
        _simSnapshot.value = simEngine.snapshot()
    }

    fun setManualMoveDirection(dir: Vec2) {
        simEngine.setManualMove(dir)
    }

    fun chooseSimLevelUpOffer(offer: SimLevelUpOffer) {
        simEngine.chooseWeaponOffer(offer)
        _simSnapshot.value = simEngine.snapshot()
    }

    private fun launchSimLoopIfNeeded() {
        if (simLoopJob?.isActive == true) return
        simLoopJob = viewModelScope.launch {
            while (isActive && simEngine.isRunning) {
                val steps = simEngine.speedMultiplier
                var gameOverHit = false
                for (s in 0 until steps) {
                    if (simEngine.step(1f / 60f)) {
                        gameOverHit = true
                        break
                    }
                }
                val snap = simEngine.snapshot()
                _simSnapshot.value = snap
                if (gameOverHit) {
                    onSimulationEpisodeFinished(snap)
                    break
                }
                delay(16L)
            }
        }
    }

    private suspend fun onSimulationEpisodeFinished(snap: SimSnapshot) {
        rlAgent.recordAndLearnEpisode(
            mode = "SIM",
            survivalSec = snap.elapsedSec,
            waveReached = snap.wave,
            score = snap.score,
            enemiesDefeated = snap.kills,
            projectilesDodged = snap.dodgedCount,
            hitsTaken = snap.hitsTaken,
            chosenWeaponNames = snap.equippedWeapons.map { it.name },
            activeSynergyNames = snap.activeSynergies
        )
        syncSimContext()
        _statusBannerMessage.value =
            "시뮬레이션 종료 · 생존 ${String.format("%.1f", snap.elapsedSec)}초 · 자가 학습 가중치 업데이트 완료"
    }

    fun runTurboTraining(episodeCount: Int) {
        if (_turboState.value.isRunning) return
        pauseSimulation()
        viewModelScope.launch {
            _turboState.value = TurboTrainingUiState(
                isRunning = true,
                completedEpisodes = 0,
                totalTargetEpisodes = episodeCount
            )
            withContext(Dispatchers.Default) {
                syncSimContext()
                simEngine.runTurboTrainingEpisodes(episodeCount) { done, _ ->
                    _turboState.value = TurboTrainingUiState(
                        isRunning = true,
                        completedEpisodes = done,
                        totalTargetEpisodes = episodeCount
                    )
                }
            }
            syncSimContext()
            _simSnapshot.value = simEngine.snapshot()
            _turboState.value = TurboTrainingUiState()
            _statusBannerMessage.value = "${episodeCount}회 고속 자가 학습 완료! AI 회피·무기 전략이 개선되었습니다."
        }
    }

    // Vision Studio & Custom Object Recognition
    fun loadScreenshotForCalibration(bitmap: Bitmap) {
        viewModelScope.launch(Dispatchers.Default) {
            val profiles = repository.getEnabledProfiles()
            val frame = analyzeStaticBitmap(bitmap, profiles)
            _screenshotState.value = ScreenshotStudioState(
                bitmap = bitmap,
                sampledPoint = null,
                sampledColor = null,
                visionResult = frame
            )
        }
    }

    fun sampleScreenshotColorAt(normX: Float, normY: Float) {
        val bmp = _screenshotState.value.bitmap ?: return
        viewModelScope.launch(Dispatchers.Default) {
            val sampled = ScreenVisionAnalyzer.sampleHsvAtNormalizedPoint(bmp, normX, normY)
            _screenshotState.value = _screenshotState.value.copy(
                sampledPoint = Vec2(normX, normY),
                sampledColor = sampled
            )
        }
    }

    fun reanalyzeLoadedScreenshot() {
        val bmp = _screenshotState.value.bitmap ?: return
        viewModelScope.launch(Dispatchers.Default) {
            val profiles = repository.getEnabledProfiles()
            val frame = analyzeStaticBitmap(bmp, profiles)
            _screenshotState.value = _screenshotState.value.copy(visionResult = frame)
        }
    }

    private fun analyzeStaticBitmap(
        bitmap: Bitmap,
        profiles: List<CustomObjectProfileEntity>
    ): VisionFrameResult {
        val raw = visionAnalyzer.analyzeBitmap(bitmap, profiles)
        val playerCenter = raw.player?.center ?: Vec2(0.5f, 0.56f)
        val tracked = predictor.updateTracks(raw.projectiles, System.currentTimeMillis())
        val decision = predictor.decideTacticalMove(
            playerPos = playerCenter,
            playerRadius = 0.025f,
            projectiles = tracked,
            enemies = raw.enemies.map { it.center },
            loot = raw.loot.map { it.center },
            brain = brain.value
        )
        return VisionFrameResult(
            timestampMs = System.currentTimeMillis(),
            frameWidth = bitmap.width,
            frameHeight = bitmap.height,
            analysisTimeMs = raw.analysisTimeMs,
            playerPos = raw.player?.center,
            enemies = raw.enemies,
            projectiles = tracked,
            loot = raw.loot,
            levelUpDetected = raw.levelUpModalDetected,
            retryDetected = raw.retryButtonDetected,
            decision = decision
        )
    }

    fun addCustomObjectProfile(
        name: String,
        role: ObjectRole,
        hueMin: Float,
        hueMax: Float,
        satMin: Float,
        valMin: Float,
        minRadiusPx: Int,
        maxRadiusPx: Int,
        previewColorHex: Long
    ) {
        viewModelScope.launch {
            repository.saveObjectProfile(
                CustomObjectProfileEntity(
                    name = name.ifBlank { "사용자 객체 (${role.labelKo})" },
                    roleName = role.name,
                    hueMin = hueMin.coerceIn(0f, 360f),
                    hueMax = hueMax.coerceIn(0f, 360f),
                    satMin = satMin.coerceIn(0f, 1f),
                    valMin = valMin.coerceIn(0f, 1f),
                    valMax = 1.0f,
                    minRadiusPx = minRadiusPx.coerceIn(1, 60),
                    maxRadiusPx = maxRadiusPx.coerceIn(4, 140),
                    previewColorHex = previewColorHex,
                    enabled = true,
                    isPreset = false
                )
            )
            reanalyzeLoadedScreenshot()
            _statusBannerMessage.value = "사용자 지정 인식 객체 '${name}' 저장 완료"
        }
    }

    fun toggleProfileEnabled(profile: CustomObjectProfileEntity) {
        viewModelScope.launch {
            repository.updateObjectProfile(profile.copy(enabled = !profile.enabled))
            reanalyzeLoadedScreenshot()
        }
    }

    fun deleteObjectProfile(id: Int) {
        viewModelScope.launch {
            repository.deleteObjectProfile(id)
            reanalyzeLoadedScreenshot()
        }
    }

    // Weapons & Synergies
    fun addCustomWeapon(
        name: String,
        category: String,
        baseDamage: Float,
        fireRate: Float,
        spreadCount: Int,
        pierce: Int,
        synergyTag: String
    ) {
        viewModelScope.launch {
            repository.addCustomWeapon(
                WeaponStatEntity(
                    name = name,
                    category = category.ifBlank { "사용자 무기" },
                    baseDamage = baseDamage,
                    fireRate = fireRate,
                    projectileSpeed = 0.85f,
                    spreadCount = spreadCount,
                    pierce = pierce,
                    synergyTag = synergyTag.uppercase().ifBlank { "CUSTOM" },
                    avgDpsObserved = baseDamage * fireRate * spreadCount,
                    learnedQValue = 1.15f,
                    isCustom = true
                )
            )
            syncSimContext()
            _statusBannerMessage.value = "무기 '${name}' 도감에 추가됨"
        }
    }

    fun addWeaponSynergy(
        weaponA: String,
        weaponB: String,
        comboName: String,
        description: String,
        multiplier: Float
    ) {
        viewModelScope.launch {
            repository.addSynergy(
                WeaponSynergyEntity(
                    weaponAName = weaponA,
                    weaponBName = weaponB,
                    comboName = comboName,
                    bonusDescription = description.ifBlank { "시너지 공격력 보너스" },
                    bonusMultiplier = multiplier.coerceIn(1.05f, 2.5f)
                )
            )
            syncSimContext()
            _statusBannerMessage.value = "무기 조합 '${comboName}' 저장 완료"
        }
    }

    fun updateBrainPolicyManually(
        dodgeWeight: Float,
        kiteWeight: Float,
        aggroWeight: Float,
        lootWeight: Float,
        dashPanicTtc: Float
    ) {
        viewModelScope.launch {
            val cur = repository.getBrainOrDefault()
            repository.saveBrain(
                cur.copy(
                    dodgeWeight = dodgeWeight,
                    kiteWeight = kiteWeight,
                    aggroWeight = aggroWeight,
                    lootWeight = lootWeight,
                    dashPanicTtc = dashPanicTtc
                )
            )
            syncSimContext()
        }
    }

    fun resetAllLearning() {
        viewModelScope.launch {
            repository.resetBrainAndEpisodes()
            syncSimContext()
            _statusBannerMessage.value = "AI 학습 가중치 및 기록이 초기화되었습니다."
        }
    }

    suspend fun exportBrainJson(): String = repository.exportBrainToJson()

    fun importBrainJson(jsonText: String) {
        viewModelScope.launch {
            val ok = repository.importBrainFromJson(jsonText)
            syncSimContext()
            _statusBannerMessage.value = if (ok) {
                "학습 데이터(AI 두뇌 가중치)를 복원했습니다."
            } else {
                "올바르지 않은 백업 JSON 형식입니다."
            }
        }
    }

    fun clearStatusBanner() {
        _statusBannerMessage.value = null
    }

    private fun isAccessibilityServiceEnabledInSettings(context: Context): Boolean {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return false
        if (!am.isEnabled) return false
        val expectedComponent = "${context.packageName}/${ApexAccessibilityService::class.java.name}"
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expectedComponent, ignoreCase = true)) {
                return true
            }
        }
        return false
    }
}
