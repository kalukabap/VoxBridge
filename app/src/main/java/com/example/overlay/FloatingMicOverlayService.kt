package com.example.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.VoxBridgeApplication
import com.example.core.model.SupportedLanguages
import com.example.ime.WaveformStripView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingMicOverlayService : Service() {

    companion object {
        const val ACTION_START = "com.example.overlay.START"
        const val ACTION_STOP = "com.example.overlay.STOP"
        private const val CHANNEL_ID = "voxbridge_overlay_mic"
        private const val NOTIFICATION_ID = 4102

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, FloatingMicOverlayService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, FloatingMicOverlayService::class.java).setAction(ACTION_STOP)
            )
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var pillView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var micToggleBtn: Button? = null
    private var langLabel: TextView? = null
    private var previewRow: LinearLayout? = null
    private var previewLabel: TextView? = null
    private var waveformView: WaveformStripView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            (application as VoxBridgeApplication).container.audioCaptureEngine.stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification())
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (pillView == null) {
            attachFloatingPill()
        }
        _isRunning.value = true
        return START_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachFloatingPill() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val container = (application as VoxBridgeApplication).container
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE0B1D2C"))
                setStroke(dp(1), Color.parseColor("#2DD4BF"))
                cornerRadius = dp(24).toFloat()
            }
            elevation = dp(8).toFloat()
        }

        val mainRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val toggleBtn = Button(this).apply {
            text = "Mic"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.parseColor("#042F2E"))
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2DD4BF"))
                cornerRadius = dp(24).toFloat()
            }
            setOnClickListener {
                container.voicePipeline.toggleVoiceTyping(insertIntoIme = true)
            }
        }
        micToggleBtn = toggleBtn

        val centerCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(dp(150), ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        val langText = TextView(this).apply {
            text = "EN+HI+BN → ZH"
            textSize = 11f
            setTextColor(Color.parseColor("#5EEAD4"))
            maxLines = 1
        }
        langLabel = langText

        val wave = WaveformStripView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(20)
            ).apply { topMargin = dp(4) }
        }
        waveformView = wave

        centerCol.addView(langText)
        centerCol.addView(wave)

        val cancelBtn = Button(this).apply {
            text = "✕"
            textSize = 13f
            setTextColor(Color.parseColor("#F8FAFC"))
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#334155"))
                cornerRadius = dp(24).toFloat()
            }
            setOnClickListener {
                container.audioCaptureEngine.stopCapture()
                stopSelf()
            }
        }

        mainRow.addView(toggleBtn)
        mainRow.addView(centerCol)
        mainRow.addView(cancelBtn)
        root.addView(mainRow)

        val previewBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(8), dp(6), dp(8), dp(4))
        }
        val pLabel = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.WHITE)
            maxLines = 2
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        previewLabel = pLabel
        val copyBtn = Button(this).apply {
            text = "Copy"
            textSize = 11f
            isAllCaps = false
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F766E"))
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener {
                val txt = container.imeTextBridge.state.value.previewFallbackText
                if (txt.isNotBlank()) container.imeTextBridge.copyToClipboard(txt)
            }
        }
        previewBox.addView(pLabel)
        previewBox.addView(copyBtn)
        previewRow = previewBox
        root.addView(previewBox)

        val typeFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            typeFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(24)
            y = dp(140)
        }
        layoutParams = params

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0
        var startY = 0
        var downRawX = 0f
        var downRawY = 0f
        var dragging = false

        root.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        dragging = true
                        params.x = startX + dx
                        params.y = startY + dy
                        wm.updateViewLayout(root, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> dragging
                else -> false
            }
        }

        wm.addView(root, params)
        pillView = root
        observeState(root)
    }

    private fun observeState(root: View) {
        val container = (application as VoxBridgeApplication).container
        val density = resources.displayMetrics.density
        serviceScope.launch {
            launch {
                container.settingsRepository.settings.collectLatest { settings ->
                    val inStr = settings.selectedInputLanguages.joinToString("+") { it.uppercase() }
                    val outStr = if (settings.enableTranslation) {
                        SupportedLanguages.normalizeCode(settings.fixedTargetLanguage).uppercase()
                    } else "ORIG"
                    langLabel?.text = "$inStr → $outStr"
                    root.alpha = settings.floatingPillOpacity
                }
            }
            launch {
                container.audioCaptureEngine.isCapturing.collectLatest { capturing ->
                    micToggleBtn?.text = if (capturing) "Stop" else "Mic"
                    micToggleBtn?.background = GradientDrawable().apply {
                        setColor(Color.parseColor(if (capturing) "#F97316" else "#2DD4BF"))
                        cornerRadius = 24 * density
                    }
                }
            }
            launch {
                container.audioCaptureEngine.audioLevel.collectLatest { frame ->
                    waveformView?.updateLevel(frame.rms, frame.isSpeechActive)
                }
            }
            launch {
                container.imeTextBridge.state.collectLatest { ime ->
                    if (ime.previewFallbackText.isNotBlank()) {
                        previewRow?.visibility = View.VISIBLE
                        previewLabel?.text = ime.previewFallbackText
                    } else {
                        previewRow?.visibility = View.GONE
                    }
                }
            }
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingMicOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop Pill", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.overlay_notification_channel_desc)
            }
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        serviceScope.cancel()
        pillView?.let { v ->
            runCatching { windowManager?.removeView(v) }
        }
        pillView = null
    }
}
