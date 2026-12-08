package com.example.service

import android.graphics.Bitmap
import com.example.data.local.AgentBrainEntity
import com.example.data.local.CustomObjectProfileEntity
import com.example.data.local.WeaponStatEntity
import com.example.data.model.AgentRunState
import com.example.data.model.ControlConfig
import com.example.data.model.LiveTelemetryState
import com.example.data.model.Vec2
import com.example.data.model.VisionFrameResult
import com.example.data.repository.ApexRepository
import com.example.engine.learning.TacticalRLAgent
import com.example.engine.prediction.ProjectileTrackerAndPredictor
import com.example.engine.vision.ScreenVisionAnalyzer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LiveAutomationCoordinator(
    private val repository: ApexRepository,
    private val visionAnalyzer: ScreenVisionAnalyzer,
    private val predictor: ProjectileTrackerAndPredictor,
    private val rlAgent: TacticalRLAgent,
    private val scope: CoroutineScope
) {
    private val _telemetry = MutableStateFlow(LiveTelemetryState())
    val telemetry: StateFlow<LiveTelemetryState> = _telemetry.asStateFlow()

    private val _config = MutableStateFlow(ControlConfig())
    val config: StateFlow<ControlConfig> = _config.asStateFlow()

    @Volatile
    private var accessibilityService: ApexAccessibilityService? = null

    @Volatile
    private var stopCaptureServiceCallback: (() -> Unit)? = null

    private var cachedProfiles: List<CustomObjectProfileEntity> = emptyList()
    private var cachedBrain: AgentBrainEntity = AgentBrainEntity()
    private var cachedWeapons: List<WeaponStatEntity> = emptyList()
    private var lastCacheRefreshMs = 0L

    private var lastPlayerPos: Vec2? = null
    private var lastGestureSentMs = 0L
    private var lastLevelUpTapMs = 0L
    private var lastRetryTapMs = 0L
    private var liveRunStartMs = 0L
    private var lastFrameTickMs = 0L

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    fun updateConfig(transform: (ControlConfig) -> ControlConfig) {
        _config.update(transform)
    }

    fun attachAccessibilityService(service: ApexAccessibilityService?) {
        accessibilityService = service
        _telemetry.update { state ->
            val connected = service != null
            state.copy(
                accessibilityConnected = connected,
                runState = computeDerivedState(
                    current = state.runState,
                    accessibility = connected,
                    projection = state.mediaProjectionActive
                )
            )
        }
        if (service != null) {
            appendLog("접근성 제스처 서비스 연결됨")
        }
    }

    fun setNotificationPermission(granted: Boolean) {
        _telemetry.update { it.copy(notificationGranted = granted) }
    }

    fun onMediaProjectionStarted(stopCallback: () -> Unit) {
        stopCaptureServiceCallback = stopCallback
        predictor.resetTracks()
        _telemetry.update { state ->
            state.copy(
                mediaProjectionActive = true,
                runState = computeDerivedState(
                    current = state.runState,
                    accessibility = state.accessibilityConnected,
                    projection = true
                )
            )
        }
        appendLog("MediaProjection 실시간 화면 캡처 준비 완료")
        refreshEngineCaches()
    }

    fun onMediaProjectionStopped() {
        stopCaptureServiceCallback = null
        _telemetry.update { state ->
            val nextRun = if (state.runState == AgentRunState.EMERGENCY_STOPPED) {
                AgentRunState.EMERGENCY_STOPPED
            } else {
                computeDerivedState(
                    current = AgentRunState.IDLE,
                    accessibility = state.accessibilityConnected,
                    projection = false
                )
            }
            state.copy(mediaProjectionActive = false, runState = nextRun, currentFps = 0f)
        }
        appendLog("화면 캡처 세션 종료")
    }

    fun startLiveAutomation(): Boolean {
        val state = _telemetry.value
        if (!state.accessibilityConnected || !state.mediaProjectionActive) {
            appendLog("시작 실패: 접근성 서비스와 화면 캡처 권한을 모두 허용하세요")
            _telemetry.update { it.copy(runState = AgentRunState.PERMISSION_REQUIRED) }
            return false
        }
        refreshEngineCaches()
        predictor.resetTracks()
        liveRunStartMs = System.currentTimeMillis()
        _telemetry.update {
            it.copy(
                runState = AgentRunState.RUNNING_LIVE,
                activeEpisodeSec = 0f,
                liveDodges = 0,
                liveLevelUps = 0
            )
        }
        accessibilityService?.updateOverlayState(AgentRunState.RUNNING_LIVE)
        appendLog("AI 실시간 자동 전투 & 회피 시작")
        return true
    }

    fun pauseLiveAutomation() {
        accessibilityService?.cancelAllGestures()
        val state = _telemetry.value
        val next = if (state.accessibilityConnected && state.mediaProjectionActive) {
            AgentRunState.ARMED
        } else {
            AgentRunState.IDLE
        }
        _telemetry.update { it.copy(runState = next) }
        accessibilityService?.updateOverlayState(next)
        appendLog("AI 자동 조작 일시정지")
    }

    fun emergencyStop(reason: String = "사용자 긴급 중지 요청") {
        accessibilityService?.cancelAllGestures()
        val state = _telemetry.value
        val elapsedSec = if (liveRunStartMs > 0L) {
            ((System.currentTimeMillis() - liveRunStartMs) / 1000f).coerceAtLeast(0f)
        } else {
            state.activeEpisodeSec
        }
        val wasRunning = state.runState == AgentRunState.RUNNING_LIVE
        liveRunStartMs = 0L

        _telemetry.update {
            it.copy(
                runState = AgentRunState.EMERGENCY_STOPPED,
                currentFps = 0f
            )
        }
        accessibilityService?.updateOverlayState(AgentRunState.EMERGENCY_STOPPED)
        appendLog("긴급 중지 발동: $reason")

        // Persist live session learning if meaningful duration occurred
        if (wasRunning && elapsedSec >= 3f) {
            val dodges = state.liveDodges
            val lvls = state.liveLevelUps
            scope.launch {
                rlAgent.recordAndLearnEpisode(
                    mode = "LIVE",
                    survivalSec = elapsedSec,
                    waveReached = 1 + (elapsedSec / 20f).toInt(),
                    score = (elapsedSec * 25 + dodges * 12).toInt(),
                    enemiesDefeated = lvls * 6,
                    projectilesDodged = dodges,
                    hitsTaken = 1,
                    chosenWeaponNames = cachedWeapons.take(2).map { it.name },
                    activeSynergyNames = emptyList()
                )
            }
        }

        stopCaptureServiceCallback?.invoke()
    }

    fun clearEmergencyState() {
        _telemetry.update { state ->
            val next = computeDerivedState(
                current = AgentRunState.IDLE,
                accessibility = state.accessibilityConnected,
                projection = state.mediaProjectionActive
            )
            state.copy(runState = next)
        }
        accessibilityService?.updateOverlayState(_telemetry.value.runState)
    }

    fun processCapturedBitmap(bitmap: Bitmap) {
        val now = System.currentTimeMillis()
        if (now - lastCacheRefreshMs > 2500L) {
            refreshEngineCaches()
        }

        val dtMs = if (lastFrameTickMs > 0L) (now - lastFrameTickMs).coerceAtLeast(1L) else 80L
        lastFrameTickMs = now
        val instFps = (1000f / dtMs.toFloat()).coerceIn(1f, 60f)

        val profiles = cachedProfiles
        val raw = visionAnalyzer.analyzeBitmap(bitmap, profiles, lastPlayerPos)
        val playerCenter = raw.player?.center ?: lastPlayerPos ?: Vec2(0.5f, 0.56f)
        if (raw.player != null) {
            lastPlayerPos = raw.player.center
        }

        val trackedProjectiles = predictor.updateTracks(raw.projectiles, now)
        val decision = predictor.decideTacticalMove(
            playerPos = playerCenter,
            playerRadius = 0.025f,
            projectiles = trackedProjectiles,
            enemies = raw.enemies.map { it.center },
            loot = raw.loot.map { it.center },
            brain = cachedBrain
        )

        val frameResult = VisionFrameResult(
            timestampMs = now,
            frameWidth = bitmap.width,
            frameHeight = bitmap.height,
            analysisTimeMs = raw.analysisTimeMs,
            playerPos = raw.player?.center,
            enemies = raw.enemies,
            projectiles = trackedProjectiles,
            loot = raw.loot,
            levelUpDetected = raw.levelUpModalDetected,
            retryDetected = raw.retryButtonDetected,
            decision = decision
        )

        val currentState = _telemetry.value
        val activeSec = if (currentState.runState == AgentRunState.RUNNING_LIVE && liveRunStartMs > 0L) {
            (now - liveRunStartMs) / 1000f
        } else {
            currentState.activeEpisodeSec
        }

        var addDodge = if (decision.panicDodgeActive) 1 else 0
        var addLvl = 0
        var addRetry = 0

        if (currentState.runState == AgentRunState.RUNNING_LIVE) {
            val cfg = _config.value
            val svc = accessibilityService

            if (raw.levelUpModalDetected && cfg.autoLevelUpEnabled && now - lastLevelUpTapMs > 2200L) {
                lastLevelUpTapMs = now
                val slot = rlAgent.selectBestSlotIndexForLiveScreen(cachedWeapons, cachedBrain.epsilon)
                val tapX = when (slot) {
                    0 -> cfg.levelUpSlot1X
                    1 -> cfg.levelUpSlot2X
                    else -> cfg.levelUpSlot3X
                }
                svc?.performTap(tapX, cfg.levelUpSlotY)
                addLvl = 1
                appendLog("레벨업 감지 -> ${slot + 1}번 무기 슬롯 자동 선택")
            } else if (raw.retryButtonDetected && cfg.autoRetryEnabled && now - lastRetryTapMs > 3000L) {
                lastRetryTapMs = now
                svc?.performTap(cfg.retryTapX, cfg.retryTapY)
                addRetry = 1
                appendLog("게임 오버 감지 -> 자동 재도전 실행")
                val episodeDuration = activeSec.coerceAtLeast(1f)
                liveRunStartMs = now
                scope.launch {
                    rlAgent.recordAndLearnEpisode(
                        mode = "LIVE",
                        survivalSec = episodeDuration,
                        waveReached = 1 + (episodeDuration / 20f).toInt(),
                        score = (episodeDuration * 30).toInt(),
                        enemiesDefeated = currentState.liveLevelUps * 5,
                        projectilesDodged = currentState.liveDodges,
                        hitsTaken = 1,
                        chosenWeaponNames = cachedWeapons.take(2).map { it.name },
                        activeSynergyNames = emptyList()
                    )
                }
            } else if (now - lastGestureSentMs >= 115L && decision.moveDirection.length() > 0.1f) {
                lastGestureSentMs = now
                svc?.performJoystickDrag(
                    anchorXRatio = cfg.joystickCenterX,
                    anchorYRatio = cfg.joystickCenterY,
                    direction = decision.moveDirection,
                    radiusRatio = cfg.joystickDragRadiusRatio,
                    durationMs = 105L
                )
            }
        } else {
            addDodge = 0
        }

        _telemetry.update { state ->
            state.copy(
                currentFps = if (state.currentFps == 0f) instFps else state.currentFps * 0.7f + instFps * 0.3f,
                inferenceLatencyMs = raw.analysisTimeMs,
                activeEpisodeSec = activeSec,
                liveDodges = state.liveDodges + addDodge,
                liveLevelUps = state.liveLevelUps + addLvl,
                liveRetries = state.liveRetries + addRetry,
                lastVisionFrame = frameResult
            )
        }
    }

    private fun refreshEngineCaches() {
        lastCacheRefreshMs = System.currentTimeMillis()
        scope.launch {
            cachedProfiles = repository.getEnabledProfiles()
            cachedBrain = repository.getBrainOrDefault()
            cachedWeapons = repository.getWeapons()
        }
    }

    private fun computeDerivedState(
        current: AgentRunState,
        accessibility: Boolean,
        projection: Boolean
    ): AgentRunState {
        if (current == AgentRunState.RUNNING_LIVE && accessibility && projection) {
            return AgentRunState.RUNNING_LIVE
        }
        return if (accessibility && projection) {
            AgentRunState.ARMED
        } else if (accessibility || projection) {
            AgentRunState.PERMISSION_REQUIRED
        } else {
            AgentRunState.IDLE
        }
    }

    fun appendLog(msg: String) {
        val stamped = "[${timeFormat.format(Date())}] $msg"
        _telemetry.update { state ->
            state.copy(actionLogs = (listOf(stamped) + state.actionLogs).take(30))
        }
    }
}
