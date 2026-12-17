package com.chunsik.snowguide
import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import android.widget.Button
import android.widget.TextView
import androidx.core.app.NotificationCompat

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: View
    private lateinit var tvGuide: TextView
    private lateinit var tvInfo: TextView
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var windValue = 0
    private var currentAngle = 45
    private val loopRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            captureAndAnalyze()
            handler.postDelayed(this, 250L)
        }
    }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        startForegroundNotif()
        setupOverlay()
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra("resultCode", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data = intent?.getParcelableExtra<Intent>("data")
        if (resultCode == Activity.RESULT_OK && data != null) {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = mpm.getMediaProjection(resultCode, data)
            startProjection()
        }
        return START_STICKY
    }
    private fun startForegroundNotif() {
        val chId = "snowguide_ch"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(chId, "SnowGuide", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        val notif = NotificationCompat.Builder(this, chId)
            .setContentTitle("눈싸움 각도 가이드 실행 중")
            .setSmallIcon(android.R.drawable.ic_menu_compass).build()
        startForeground(101, notif)
    }
    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun setupOverlay() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        overlayView = LayoutInflater.from(this).inflate(R.layout.overlay_panel, null)
        tvGuide = overlayView.findViewById(R.id.tvGuide)
        tvInfo = overlayView.findViewById(R.id.tvInfo)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = 16; y = 120 }
        overlayView.setOnTouchListener(object : View.OnTouchListener {
            private var initX = 0; private var initY = 0
            private var touchX = 0f; private var touchY = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { initX = params.x; initY = params.y; touchX = e.rawX; touchY = e.rawY; return true }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = initX - (e.rawX - touchX).toInt()
                        params.y = initY + (e.rawY - touchY).toInt()
                        windowManager.updateViewLayout(overlayView, params); return true
                    }
                }
                return false
            }
        })
        overlayView.findViewById<Button>(R.id.btnShort).setOnClickListener {
            BallisticCalculator.powerScale = (BallisticCalculator.powerScale - 0.05).coerceAtLeast(0.5)
        }
        overlayView.findViewById<Button>(R.id.btnLong).setOnClickListener {
            BallisticCalculator.powerScale = (BallisticCalculator.powerScale + 0.05).coerceAtMost(2.0)
        }
        val btnWind = overlayView.findViewById<Button>(R.id.btnWindDir)
        btnWind.setOnClickListener {
            windValue = if (windValue >= 3) -3 else windValue + 1
            btnWind.text = when {
                windValue > 0 -> "바람→$windValue"
                windValue < 0 -> "바람←${-windValue}"
                else -> "무풍"
            }
        }
        overlayView.findViewById<Button>(R.id.btnClose).setOnClickListener { stopSelf() }
        windowManager.addView(overlayView, params)
    }
    private fun startProjection() {
        val dm = resources.displayMetrics
        val w = dm.widthPixels / 2; val h = dm.heightPixels / 2
        imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "SnowGuideCap", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader?.surface, null, null
        )
        running = true
        handler.post(loopRunnable)
    }
    private fun captureAndAnalyze() {
        val img = imageReader?.acquireLatestImage() ?: return
        try {
            val plane = img.planes[0]; val buf = plane.buffer
            val pixelStride = plane.pixelStride; val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * img.width
            val bmp = Bitmap.createBitmap(img.width + rowPadding / pixelStride, img.height, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(buf)
            val frame = ScreenAnalyzer.analyze(bmp)
            bmp.recycle()
            if (frame.detected) {
                val res = BallisticCalculator.solvePower(frame.dx, frame.dy, windValue.toDouble(), currentAngle)
                tvGuide.text = "각도 ${res.angleDeg}° | 파워 ${res.powerPercent}%"
                tvInfo.text = "Δx:${frame.dx.toInt()} Δy:${frame.dy.toInt()} | 보정:${"%.2f".format(BallisticCalculator.powerScale)}"
            } else {
                tvGuide.text = "미니맵 탐지 대기..."
                tvInfo.text = "보정:${"%.2f".format(BallisticCalculator.powerScale)}"
            }
        } catch (_: Exception) {
        } finally { img.close() }
    }
    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()
        if (::overlayView.isInitialized) windowManager.removeView(overlayView)
        super.onDestroy()
    }
}
