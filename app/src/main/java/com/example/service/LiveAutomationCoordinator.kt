package com.example.service

import android.graphics.Bitmap
import android.content.Context
import kotlin.math.abs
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
    private val scope: CoroutineScope,
    private val context: Context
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

    private val combatReplay = com.example.engine.learning.CombatReplay(context)
    private val replayBusy = java.util.concurrent.atomic.AtomicBoolean(false)
    private var lastReplayRequest = 0L
    private val imageDetector = com.example.engine.vision.ImagePrototypeDetector(context)
    private val frameLock = Any()
    private var registrationFrame: Bitmap? = null
    @Volatile private var registrationRequested = false
    fun requestRegistrationFrame() {
        pauseLiveAutomation()
        registrationRequested = true
    }
    fun takeRegistrationFrame(): Bitmap? = synchronized(frameLock) {
        val result=registrationFrame
        registrationFrame=null
        result
    }
    fun registerImage(bitmap: Bitmap, role: Int, x: Float, y: Float, size: Float): Boolean {
        val result=imageDetector.register(bitmap,role,x,y,size)
        appendLog(imageDetector.status())
        return result
    }

    private val visualPolicy = com.example.engine.learning.VisualReplayPolicy(context)
    private var lastVisual: ByteArray? = null
    private var lastVisualPos: Vec2? = null
    private var lastVisualTime = 0L
    @Volatile private var trainingVisual = false

    fun trainVisualPolicy() {
        if (trainingVisual) return
        if (observing || _telemetry.value.runState == AgentRunState.RUNNING_LIVE) {
            appendLog("관찰 및 자동 조작을 종료한 후 학습하세요")
            return
        }
        trainingVisual = true
        scope.launch(kotlinx.coroutines.Dispatchers.Default) {
            try { visualPolicy.saveReplay(); appendLog(visualPolicy.train()); appendLog(visualPolicy.status()) }
            catch(e: Exception) { appendLog("학습 오류: ${e.message}") }
            finally { trainingVisual = false }
        }
    }
    fun visualStatus() = visualPolicy.status()

    private val demoPrefs = context.getSharedPreferences("manual_demos_v2", Context.MODE_PRIVATE)
    @Volatile private var observing = false
    private var previousDemoPos: Vec2? = null
    private var previousDemoFeatures: FloatArray? = null
    private var previousDemoTime = 0L
    private var demoCount = demoPrefs.getInt("count", 0)
    private val demoVotes = FloatArray(153) { demoPrefs.getFloat("vote_$it", 0f) }

    @Volatile private var debugRequested = false
    fun requestDebugSnapshot() {
        if (!_telemetry.value.mediaProjectionActive) {
            appendLog("화면 캡처를 먼저 시작하세요")
            return
        }
        debugRequested = true
    }

    private fun saveDebugSnapshot(bitmap: Bitmap, frame: VisionFrameResult) {
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return
        val canvas = android.graphics.Canvas(copy)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 3f
        }
        val w = copy.width.toFloat()
        val h = copy.height.toFloat()
        fun mark(pos: Vec2, radius: Float, color: Int) {
            paint.color = color
            canvas.drawCircle(pos.x*w, pos.y*h, (radius*w).coerceAtLeast(5f), paint)
        }
        frame.enemies.forEach { mark(it.center,it.radius,android.graphics.Color.RED) }
        frame.projectiles.forEach {
            mark(it.position,it.radius,android.graphics.Color.YELLOW)
            paint.color=android.graphics.Color.YELLOW
            val end=it.predictedPositionAt(0.25f)
            canvas.drawLine(it.position.x*w,it.position.y*h,end.x*w,end.y*h,paint)
        }
        frame.playerPos?.let {
            mark(it,0.04f,android.graphics.Color.GREEN)
            paint.color=android.graphics.Color.CYAN
            val end=it+frame.decision.moveDirection*0.12f
            canvas.drawLine(it.x*w,it.y*h,end.x*w,end.y*h,paint)
        }
        paint.style=android.graphics.Paint.Style.FILL
        paint.textSize=18f
        paint.color=android.graphics.Color.WHITE
        canvas.drawText("P:${if(frame.playerPos!=null) 1 else 0} E:${frame.enemies.size} B:${frame.projectiles.size}",10f,h*0.12f,paint)
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val filename="ApexDebug_${System.currentTimeMillis()}.png"
                if(android.os.Build.VERSION.SDK_INT >= 29) {
                    val values=android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Images.Media.DISPLAY_NAME,filename)
                        put(android.provider.MediaStore.Images.Media.MIME_TYPE,"image/png")
                        put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,"Pictures/ApexPilot")
                    }
                    val uri=context.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values)
                        ?: error("image insert failed")
                    context.contentResolver.openOutputStream(uri)?.use { copy.compress(Bitmap.CompressFormat.PNG,100,it) }
                        ?: error("image stream failed")
                } else {
                    val dir=context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES) ?: context.filesDir
                    java.io.File(dir,filename).outputStream().use { copy.compress(Bitmap.CompressFormat.PNG,100,it) }
                }
                appendLog("디버그 이미지 저장 완료")
            } catch(e: Exception) { appendLog("디버그 이미지 저장 실패: ${e.message}") }
            finally { copy.recycle() }
        }
    }

    fun isObserving(): Boolean = observing

    fun toggleObservation(): Boolean {
        if (observing) {
            observing = false
            lastVisual = null
            lastVisualPos = null
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { visualPolicy.saveReplay() }.onFailure { appendLog("경험 저장 실패: ${it.message}") }
                appendLog(visualPolicy.status())
            }
            previousDemoPos = null
            previousDemoFeatures = null
            appendLog("모방 관찰 종료 · 누적 ${demoCount}개 이동 표본")
            return false
        }
        if (!_telemetry.value.mediaProjectionActive) {
            appendLog("화면 캡처를 먼저 시작하세요")
            return false
        }
        if (trainingVisual) { appendLog("학습 중에는 관찰할 수 없습니다"); return false }
        pauseLiveAutomation()
        visualPolicy.beginEpisode()
        lastVisual = null
        lastVisualPos = null
        previousDemoPos = null
        previousDemoFeatures = null
        lastPlayerPos = null
        observing = true
        appendLog("모방 관찰 시작 · 직접 게임을 조작하세요")
        return true
    }

    // Nine threat sectors, 16 movement directions and stationary action.
    private fun features(pos: Vec2, threats: List<Vec2>): FloatArray {
        val near = threats.minByOrNull { (it - pos).length() }
        val delta = near?.minus(pos)
        val sector = if (delta == null || delta.length() > 0.25f) 8 else {
            val a = kotlin.math.atan2(delta.y, delta.x)
            (((a + kotlin.math.PI) / (kotlin.math.PI / 4)).toInt()).coerceIn(0, 7)
        }
        return FloatArray(9) { if (it == sector) 1f else 0f }
    }

    private fun actionIndex(move: Vec2): Int {
        if (move.length() < 0.008f) return 0
        val angle = kotlin.math.atan2(move.y, move.x)
        return 1 + ((kotlin.math.round(angle / (kotlin.math.PI / 8)).toInt() + 16) % 16)
    }

    private fun observeMovement(pos: Vec2?, scene: FloatArray?, now: Long) {
        if (pos == null || scene == null) {
            previousDemoPos = null
            previousDemoFeatures = null
            return
        }
        val old = previousDemoPos
        val oldScene = previousDemoFeatures
        val dt = now - previousDemoTime
        if (old != null && oldScene != null && dt in 60L..350L) {
            val move = pos - old
            if (move.length() < 0.12f) {
                val action = actionIndex(move)
                val sector = oldScene.indexOfFirst { it > 0f }
                if (sector >= 0) {
                    val i = sector * 17 + action
                    demoVotes[i] += 1f
                    demoCount++
                    if (demoCount % 20 == 0) appendLog("모방 표본 ${demoCount}개")
                    demoPrefs.edit().putFloat("vote_$i", demoVotes[i]).putInt("count", demoCount).apply()
                }
            }
        }
        previousDemoPos = pos
        previousDemoFeatures = scene
        previousDemoTime = now
    }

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
        observing = false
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
        observing = false
        val state = _telemetry.value
        if (!state.accessibilityConnected || !state.mediaProjectionActive) {
            appendLog("시작 실패: 접근성 서비스와 화면 캡처 권한을 모두 허용하세요")
            _telemetry.update { it.copy(runState = AgentRunState.PERMISSION_REQUIRED) }
            return false
        }
        refreshEngineCaches()
        predictor.resetTracks()
        liveRunStartMs = System.currentTimeMillis()
        combatReplay.begin()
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
        observing = false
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

        // Unverified live metrics must not train the policy.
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

        val profiles = cachedProfiles.filter { it.roleName != "XP_LOOT" }
        if (registrationRequested) {
            registrationRequested=false
            synchronized(frameLock) {
                registrationFrame?.recycle()
                registrationFrame=bitmap.copy(Bitmap.Config.ARGB_8888,false)
            }
        }
        val raw = imageDetector.detect(bitmap,lastPlayerPos)
        val playerCenter = raw.player?.center ?: lastPlayerPos ?: Vec2(0.5f, 0.82f)
        if (raw.player != null) {
            lastPlayerPos = raw.player.center
        }

        val trackedProjectiles = predictor.updateTracks(raw.projectiles, now)
        val baseDecision = predictor.decideTacticalMove(
            playerPos = playerCenter,
            playerRadius = raw.player?.radius ?: 0.025f,
            projectiles = trackedProjectiles,
            enemies = raw.enemies.map { it.center },
            loot = emptyList(),
            brain = cachedBrain.copy(aggroWeight = 0f, lootWeight = 0f, dodgeWeight = 2.8f, kiteWeight = 2.0f),
            playerSpeedNorm = 0.34f,
            arenaLeft = raw.arenaLeft,
            arenaRight = raw.arenaRight,
            enemyRadii = raw.enemies.map { it.radius }
        )

        val active = _telemetry.value.runState == AgentRunState.RUNNING_LIVE
        val image = if (!trainingVisual && (observing || active)) visualPolicy.encode(bitmap) else null
        if (observing && image != null) {
            val p = raw.player?.takeIf { it.confidence >= 0.85f }?.center
            val old = lastVisualPos
            val oldImage = lastVisual
            if (p != null && old != null && oldImage != null && now-lastVisualTime in 45L..300L) {
                val move=p-old
                if(move.length()<0.12f) visualPolicy.add(oldImage,visualPolicy.actionIndex(move))
            }
            lastVisual = if(p!=null) image else null
            lastVisualPos=p
            lastVisualTime=now
        }
        val probabilities = if(active && image!=null && !baseDecision.panicDodgeActive) visualPolicy.probabilities(image) else null
        val best = baseDecision.candidateScores.maxByOrNull { it.second }
        val selected = if(probabilities!=null && best!=null && raw.player!=null) {
            baseDecision.candidateScores.filter{it.second>=best.second-1.5f}.maxByOrNull{
                it.second+2f*probabilities[visualPolicy.actionIndex(it.first)]
            }
        } else null
        val decision=if(selected!=null) baseDecision.copy(moveDirection=selected.first,safetyScore=selected.second,reason="시각 모방 정책 + 안전 제한") else baseDecision

        val frameResult = VisionFrameResult(
            timestampMs = now,
            frameWidth = bitmap.width,
            frameHeight = bitmap.height,
            analysisTimeMs = raw.analysisTimeMs,
            playerPos = raw.player?.center,
            enemies = raw.enemies,
            projectiles = trackedProjectiles,
            loot = emptyList(),
            levelUpDetected = raw.levelUpModalDetected,
            retryDetected = raw.retryButtonDetected,
            decision = decision
        )

        if (debugRequested) {
            debugRequested = false
            saveDebugSnapshot(bitmap, frameResult)
        }
        val currentState = _telemetry.value
        val activeSec = if (currentState.runState == AgentRunState.RUNNING_LIVE && liveRunStartMs > 0L) {
            (now - liveRunStartMs) / 1000f
        } else {
            currentState.activeEpisodeSec
        }

        var issuedAction: Vec2? = null
        var addDodge = 0
        var addLvl = 0
        var addRetry = 0

        if (!observing && !trainingVisual && currentState.runState == AgentRunState.RUNNING_LIVE) {
            val cfg = _config.value
            val svc = accessibilityService

            if (raw.levelUpModalDetected && raw.player == null && cfg.autoLevelUpEnabled && now - lastLevelUpTapMs > 2200L) {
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
            } else if (raw.retryButtonDetected && raw.player == null && cfg.autoRetryEnabled && now - lastRetryTapMs > 3000L) {
                lastRetryTapMs = now
                svc?.performTap(cfg.retryTapX, cfg.retryTapY)
                addRetry = 1
                appendLog("게임 오버 감지 -> 자동 재도전 실행")
                liveRunStartMs = now
            } else if (!raw.levelUpModalDetected && !raw.retryButtonDetected && raw.player != null && now - lastGestureSentMs >= 115L && decision.moveDirection.length() > 0.1f && _telemetry.value.runState == AgentRunState.RUNNING_LIVE) {
                lastGestureSentMs = now
                issuedAction = if (svc != null) decision.moveDirection else null
                svc?.performJoystickDrag(
                    anchorXRatio = playerCenter.x,
                    anchorYRatio = playerCenter.y,
                    direction = decision.moveDirection,
                    radiusRatio = cfg.joystickDragRadiusRatio.coerceAtMost(0.065f),
                    durationMs = 105L
                )
            }
        } else {
            addDodge = 0
        }

        if (active && now-lastReplayRequest>=250L && replayBusy.compareAndSet(false,true)) {
            lastReplayRequest=now
            val snapshot=bitmap.copy(Bitmap.Config.ARGB_8888,false)
            val action=issuedAction
            if(snapshot!=null) scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try { combatReplay.record(snapshot,now,raw.player?.center,action,raw.enemies.size,trackedProjectiles.size) }
                catch(e:Exception){appendLog("경험 저장 오류: ${e.message}")}
                finally{snapshot.recycle();replayBusy.set(false)}
            } else replayBusy.set(false)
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
