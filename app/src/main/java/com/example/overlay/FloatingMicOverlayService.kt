package com.example.overlay

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.VoxBridgeApplication
import com.example.core.model.FloatingMicMode
import com.example.core.model.SupportedLanguages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingMicOverlayService : Service() {

    companion object {
        const val CHANNEL_ID = "voxbridge_overlay_channel"
        const val NOTIFICATION_ID = 4102
        const val ACTION_START = "com.example.overlay.ACTION_START"
        const val ACTION_STOP = "com.example.overlay.ACTION_STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, FloatingMicOverlayService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingMicOverlayService::class.java))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var overlayView: LinearLayout? = null
    private var observeJob: Job? = null

    private var micButton: Button? = null
    private var modeButton: Button? = null
    private var routeBadge: TextView? = null
    private var waveformView: MiniWaveformView? = null
    private var previewCard: LinearLayout? = null
    private var previewTextView: TextView? = null
    private var insertBtn: Button? = null

    private val container by lazy { (application as VoxBridgeApplication).container }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (overlayView == null) {
            attachFloatingPill()
        }
        _isRunning.value = true
        return START_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachFloatingPill() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(180)
        }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60F172A"))
                setStroke(dp(1), Color.parseColor("#38BDF8"))
                cornerRadius = dp(26).toFloat()
            }
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }

        val dragHandle = TextView(this).apply {
            text = "::"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 14f
            typeface = Typeface.MONOSPACE
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            gravity = Gravity.CENTER
            contentDescription = "Drag floating mic"
        }

        micButton = pillButton("Mic", "#14B8A6", "#042F2E").apply {
            setOnClickListener { toggleVoice() }
        }

        waveformView = MiniWaveformView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(24)).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
        }

        routeBadge = TextView(this).apply {
            text = "EN→ZH"
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(dp(4), 0, dp(6), 0)
        }

        modeButton = pillButton("Copy", "#1E293B", "#38BDF8").apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(48)
            ).apply { marginEnd = dp(6) }
            setOnClickListener {
                scope.launch {
                    val cur = container.settingsRepository.settings.first().floatingMicMode
                    val next = if (cur == FloatingMicMode.PREVIEW_COPY) {
                        FloatingMicMode.DIRECT_IME
                    } else {
                        FloatingMicMode.PREVIEW_COPY
                    }
                    container.settingsRepository.setFloatingMicMode(next)
                }
            }
        }

        val closeBtn = pillButton("X", "#1E293B", "#FCA5A5").apply {
            setOnClickListener {
                if (container.audioCaptureEngine.isCapturing.value) {
                    container.voicePipeline.cancelVoiceTyping()
                } else {
                    stopSelf()
                }
            }
        }

        pill.addView(dragHandle)
        pill.addView(micButton)
        pill.addView(waveformView)
        pill.addView(routeBadge)
        pill.addView(modeButton)
        pill.addView(closeBtn)

        previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F20F172A"))
                setStroke(dp(1), Color.parseColor("#334155"))
                cornerRadius = dp(18).toFloat()
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(dp(276), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
        }

        previewTextView = TextView(this).apply {
            setTextColor(Color.parseColor("#F8FAFC"))
            textSize = 13f
            maxLines = 4
        }

        val previewActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(8), 0, 0)
        }

        val copyBtn = pillButton("Copy", "#38BDF8", "#082F49").apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(48)
            ).apply { marginEnd = dp(6) }
            setOnClickListener {
                val txt = previewTextView?.text?.toString().orEmpty()
                if (txt.isNotBlank()) {
                    container.imeTextBridge.copyToClipboard(txt)
                    previewCard?.visibility = View.GONE
                }
            }
        }

        insertBtn = pillButton("Insert", "#14B8A6", "#042F2E").apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(48)
            ).apply { marginEnd = dp(6) }
            setOnClickListener {
                val txt = previewTextView?.text?.toString().orEmpty()
                if (txt.isNotBlank()) {
                    container.imeTextBridge.insertFinalText(txt)
                }
            }
        }

        val hideBtn = pillButton("Clear", "#1E293B", "#CBD5E1").apply {
            setOnClickListener {
                container.imeTextBridge.clearPreview()
                previewCard?.visibility = View.GONE
            }
        }

        previewActions.addView(copyBtn)
        previewActions.addView(insertBtn)
        previewActions.addView(hideBtn)
        previewCard?.addView(previewTextView)
        previewCard?.addView(previewActions)

        root.addView(pill)
        root.addView(previewCard)

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        dragHandle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 2 || abs(dy) > 2) {
                        params.x = startX + dx
                        params.y = startY + dy
                        windowManager?.updateViewLayout(root, params)
                    }
                    true
                }
                else -> false
            }
        }

        overlayView = root
        windowManager?.addView(root, params)
        observeState(root)
    }

    private fun toggleVoice() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            previewTextView?.text = "Grant Microphone permission in VoxBridge app first."
            previewCard?.visibility = View.VISIBLE
            return
        }
        container.voicePipeline.toggleVoiceTyping(insertIntoIme = true)
    }

    private fun observeState(root: LinearLayout) {
        observeJob?.cancel()
        observeJob = scope.launch {
            combine(
                container.settingsRepository.settings,
                container.voicePipeline.state,
                container.audioCaptureEngine.audioLevel,
                container.imeTextBridge.state
            ) { settings, pipeline, level, ime ->
                OverlaySnapshot(settings, pipeline, level, ime)
            }.collect { snap ->
                root.alpha = snap.settings.floatingPillOpacity
                val inCodes = snap.settings.selectedInputLanguages.joinToString("+") { it.uppercase() }
                val outCode = if (snap.settings.enableTranslation) {
                    SupportedLanguages.normalizeCode(snap.settings.fixedTargetLanguage).uppercase()
                } else "RAW"
                routeBadge?.visibility = if (snap.settings.floatingPillCompact) View.GONE else View.VISIBLE
                routeBadge?.text = "$inCodes→$outCode"
                modeButton?.text = if (snap.settings.floatingMicMode == FloatingMicMode.PREVIEW_COPY) "Copy" else "IME"
                micButton?.text = if (snap.pipeline.isListening) "Stop" else "Mic"
                waveformView?.setAmplitude(if (snap.pipeline.isListening) snap.level.rms * 5f else 0f)

                val latestSeg = snap.pipeline.segments.lastOrNull()
                val segText = latestSeg?.let { it.translatedText.ifBlank { it.originalText } }.orEmpty()
                val display = snap.pipeline.lastMessage
                    ?: snap.ime.previewFallbackText.ifBlank { segText }
                if (display.isNotBlank() && !snap.pipeline.isListening) {
                    previewTextView?.text = display
                    previewCard?.visibility = View.VISIBLE
                }
                insertBtn?.visibility = if (snap.ime.hasValidEditor) View.VISIBLE else View.GONE
            }
        }
    }

    private fun pillButton(label: String, bgHex: String, fgHex: String): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.parseColor(fgHex))
            textSize = 12f
            minHeight = dp(48)
            minWidth = dp(48)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(18).toFloat()
            }
            setPadding(dp(10), 0, dp(10), 0)
        }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingOpen = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, FloatingMicOverlayService::class.java).apply {
            action = ACTION_STOP
        }
        val pendingStop = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setContentIntent(pendingOpen)
            .addAction(0, "Stop", pendingStop)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.overlay_notification_channel),
            NotificationManager.IMPORTANCE_LOW
        )
        mgr.createNotificationChannel(channel)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        observeJob?.cancel()
        scope.cancel()
        overlayView?.let { runCatching { windowManager?.removeView(it) } }
        overlayView = null
        _isRunning.value = false
        super.onDestroy()
    }

    private data class OverlaySnapshot(
        val settings: com.example.data.local.UserSettings,
        val pipeline: com.example.VoicePipelineState,
        val level: com.example.core.model.AudioLevelFrame,
        val ime: com.example.ime.ImeBridgeState
    )

    private class MiniWaveformView(context: Context) : View(context) {
        private var amp = 0f
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
        }

        fun setAmplitude(value: Float) {
            amp = value.coerceIn(0f, 1f)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val bars = 5
            val midY = height / 2f
            val step = width / (bars + 1f)
            val weights = floatArrayOf(0.45f, 0.85f, 1.0f, 0.75f, 0.5f)
            for (i in 0 until bars) {
                val x = step * (i + 1)
                val halfH = (height * 0.12f) + (height * 0.36f * amp * weights[i])
                canvas.drawLine(x, midY - halfH, x, midY + halfH, barPaint)
            }
        }
    }
}
