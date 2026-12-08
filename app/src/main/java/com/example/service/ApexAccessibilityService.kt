package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.example.ApexApplication
import com.example.data.model.AgentRunState
import com.example.data.model.Vec2
import java.util.concurrent.atomic.AtomicBoolean

class ApexAccessibilityService : AccessibilityService() {

    private var windowManager: WindowManager? = null
    private var overlayRoot: LinearLayout? = null
    private var statusTextView: TextView? = null
    private var toggleButton: Button? = null
    private val gestureInFlight = AtomicBoolean(false)

    private val coordinator: LiveAutomationCoordinator
        get() = (application as ApexApplication).liveCoordinator

    override fun onServiceConnected() {
        super.onServiceConnected()
        coordinator.attachAccessibilityService(this)
        attachFloatingEmergencyOverlay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally unused: we do not inspect private UI text/content;
        // recognition runs solely from user-consented MediaProjection game frames.
    }

    override fun onInterrupt() {
        coordinator.emergencyStop("시스템 접근성 인터럽트")
    }

    override fun onDestroy() {
        removeFloatingOverlay()
        coordinator.attachAccessibilityService(null)
        super.onDestroy()
    }

    fun cancelAllGestures() {
        gestureInFlight.set(false)
    }

    fun performJoystickDrag(
        anchorXRatio: Float,
        anchorYRatio: Float,
        direction: Vec2,
        radiusRatio: Float,
        durationMs: Long
    ) {
        if (!gestureInFlight.compareAndSet(false, true)) return

        val metrics = getDisplayMetricsCompat()
        val screenW = metrics.widthPixels.toFloat()
        val screenH = metrics.heightPixels.toFloat()

        val startX = (anchorXRatio * screenW).coerceIn(20f, screenW - 20f)
        val startY = (anchorYRatio * screenH).coerceIn(20f, screenH - 20f)
        val radiusPx = (minOf(screenW, screenH) * radiusRatio).coerceIn(40f, 260f)

        val normDir = direction.normalized()
        val endX = (startX + normDir.x * radiusPx).coerceIn(10f, screenW - 10f)
        val endY = (startY + normDir.y * radiusPx).coerceIn(10f, screenH - 10f)

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(40L, 450L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    gestureInFlight.set(false)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    gestureInFlight.set(false)
                }
            },
            null
        )
        if (!dispatched) {
            gestureInFlight.set(false)
        }
    }

    fun performTap(normX: Float, normY: Float) {
        val metrics = getDisplayMetricsCompat()
        val x = (normX.coerceIn(0.02f, 0.98f) * metrics.widthPixels)
        val y = (normY.coerceIn(0.02f, 0.98f) * metrics.heightPixels)

        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    fun updateOverlayState(runState: AgentRunState) {
        overlayRoot?.post {
            statusTextView?.text = when (runState) {
                AgentRunState.RUNNING_LIVE -> "AI 가동중"
                AgentRunState.ARMED -> "대기(준비)"
                AgentRunState.EMERGENCY_STOPPED -> "긴급중지"
                else -> "권한/대기"
            }
            statusTextView?.setTextColor(
                when (runState) {
                    AgentRunState.RUNNING_LIVE -> Color.parseColor("#4ADE80")
                    AgentRunState.EMERGENCY_STOPPED -> Color.parseColor("#FF4D6D")
                    else -> Color.parseColor("#00E5FF")
                }
            )
            toggleButton?.text = if (runState == AgentRunState.RUNNING_LIVE) "일시정지" else "시작"
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachFloatingEmergencyOverlay() {
        if (overlayRoot != null) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val density = resources.displayMetrics.density
        val padH = (10 * density).toInt()
        val padV = (6 * density).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                setColor(Color.argb(230, 14, 21, 34))
                cornerRadius = 24 * density
                setStroke((1.5f * density).toInt(), Color.parseColor("#00E5FF"))
            }
        }

        val statusTv = TextView(this).apply {
            text = "Apex AI"
            textSize = 11f
            setTextColor(Color.parseColor("#00E5FF"))
            setPadding(0, 0, (8 * density).toInt(), 0)
        }
        statusTextView = statusTv

        val startPauseBtn = Button(this).apply {
            text = "시작"
            textSize = 11f
            isAllCaps = false
            setTextColor(Color.parseColor("#042412"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#4ADE80"))
                cornerRadius = 16 * density
            }
            minWidth = (48 * density).toInt()
            minHeight = (36 * density).toInt()
            setPadding((10 * density).toInt(), 0, (10 * density).toInt(), 0)
            setOnClickListener {
                val cur = coordinator.telemetry.value.runState
                if (cur == AgentRunState.RUNNING_LIVE) {
                    coordinator.pauseLiveAutomation()
                } else {
                    coordinator.startLiveAutomation()
                }
            }
        }
        toggleButton = startPauseBtn

        val stopBtn = Button(this).apply {
            text = "긴급중지"
            textSize = 11f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF2E55"))
                cornerRadius = 16 * density
            }
            minWidth = (56 * density).toInt()
            minHeight = (36 * density).toInt()
            setPadding((10 * density).toInt(), 0, (10 * density).toInt(), 0)
            setOnClickListener {
                coordinator.emergencyStop("플로팅 긴급 중지 버튼 탭")
            }
        }

        val observeBtn = Button(this).apply {
            text = "내 플레이 학습"
            textSize = 10f
            isAllCaps = false
            setOnClickListener {
                text = if (coordinator.toggleObservation()) "학습 종료" else "내 플레이 학습"
            }
        }
        container.addView(observeBtn)
        val debugBtn = Button(this).apply {
            text = "인식 저장"
            textSize = 10f
            isAllCaps = false
            setOnClickListener { coordinator.requestDebugSnapshot() }
        }
        container.addView(debugBtn)
        val trainBtn = Button(this).apply {
            text = "반복 학습"
            textSize = 10f
            isAllCaps = false
            setOnClickListener {
                coordinator.appendLog(coordinator.visualStatus())
                coordinator.trainVisualPolicy()
            }
        }
        container.addView(trainBtn)
        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams((6 * density).toInt(), 1)
        }

        container.addView(statusTv)
        container.addView(startPauseBtn)
        container.addView(spacer)
        container.addView(stopBtn)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (16 * density).toInt()
            y = (96 * density).toInt()
        }

        // Allow user to drag the floating emergency bar anywhere on screen
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - touchX).toInt()
                    params.y = initialY + (event.rawY - touchY).toInt()
                    runCatching { wm.updateViewLayout(container, params) }
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(container, params)
            overlayRoot = container
            updateOverlayState(coordinator.telemetry.value.runState)
        }
    }

    private fun removeFloatingOverlay() {
        val view = overlayRoot ?: return
        runCatching { windowManager?.removeView(view) }
        overlayRoot = null
        statusTextView = null
        toggleButton = null
    }

    @Suppress("DEPRECATION")
    private fun getDisplayMetricsCompat(): DisplayMetrics {
        val metrics = DisplayMetrics()
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm.defaultDisplay?.getRealMetrics(metrics)
        return metrics
    }
}
