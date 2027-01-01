package com.example.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.example.VoxBridgeApplication
import com.example.core.model.SupportedLanguages
import com.example.permissions.PermissionCenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Real Android InputMethodService providing a compact voice keyboard with
 * InputConnection text insertion, language status, live audio meter, undo,
 * backspace, space, newline, and Preview/Copy fallback when no editor is valid.
 * Never auto-sends messages.
 */
class VoxBridgeImeService : InputMethodService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var uiObserverJob: Job? = null

    private var rootLayout: LinearLayout? = null
    private var statusText: TextView? = null
    private var langChipText: TextView? = null
    private var previewBanner: LinearLayout? = null
    private var previewText: TextView? = null
    private var micButton: Button? = null
    private var meterView: WaveformStripView? = null

    override fun onCreateInputView(): View {
        val container = (application as VoxBridgeApplication).container
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val bg = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0D1B24"))
            setPadding(dp(12), dp(10), dp(12), dp(14))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // Top bar: language route + status + switch keyboard
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }

        val langBadge = TextView(this).apply {
            text = "EN+HI+BN → ZH"
            textSize = 12f
            setTextColor(Color.parseColor("#5EEAD4"))
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#13303E"))
                cornerRadius = dp(12).toFloat()
            }
        }
        langChipText = langBadge

        val status = TextView(this).apply {
            text = "Voice Keyboard Ready"
            textSize = 12f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(dp(10), 0, dp(8), 0)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        statusText = status

        val switchImeBtn = makeKeyButton("KB", "#1E293B", "#E2E8F0") {
            PermissionCenter.showInputMethodPicker(this@VoxBridgeImeService)
        }

        topRow.addView(langBadge)
        topRow.addView(status)
        topRow.addView(switchImeBtn)
        bg.addView(topRow)

        // Preview / Copy fallback bar (visible when no editor active or preview text exists)
        val previewBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = dp(12).toFloat()
            }
        }
        val pText = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.WHITE)
            maxLines = 2
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        previewText = pText
        val copyBtn = makeKeyButton("Copy", "#0F766E", "#FFFFFF") {
            val txt = container.imeTextBridge.state.value.previewFallbackText
            if (txt.isNotBlank()) container.imeTextBridge.copyToClipboard(txt)
        }
        previewBox.addView(pText)
        previewBox.addView(copyBtn)
        previewBanner = previewBox
        bg.addView(previewBox)

        // Live waveform strip
        val meter = WaveformStripView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(28)
            ).apply {
                topMargin = dp(6)
                bottomMargin = dp(8)
            }
        }
        meterView = meter
        bg.addView(meter)

        // Primary controls row: Undo | Mic Start/Stop | Space | Newline | Backspace
        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val undoBtn = makeKeyButton("Undo", "#1E293B", "#E2E8F0") {
            container.imeTextBridge.undoLastInsert()
        }

        val micBtn = Button(this).apply {
            text = "Tap to Dictate"
            textSize = 14f
            isAllCaps = false
            setTextColor(Color.parseColor("#042F2E"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2DD4BF"))
                cornerRadius = dp(24).toFloat()
            }
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
            setOnClickListener {
                container.voicePipeline.toggleVoiceTyping(insertIntoIme = true)
            }
        }
        micButton = micBtn

        val spaceBtn = makeKeyButton("Space", "#1E293B", "#E2E8F0") {
            container.imeTextBridge.sendSpace()
        }
        val enterBtn = makeKeyButton("↵", "#1E293B", "#E2E8F0") {
            container.imeTextBridge.sendNewLine()
        }
        val delBtn = makeKeyButton("⌫", "#334155", "#F8FAFC") {
            container.imeTextBridge.sendBackspace()
        }

        controlsRow.addView(undoBtn)
        controlsRow.addView(micBtn)
        controlsRow.addView(spaceBtn)
        controlsRow.addView(enterBtn)
        controlsRow.addView(delBtn)
        bg.addView(controlsRow)

        rootLayout = bg
        observeBridgeAndAudio()
        return bg
    }

    private fun makeKeyButton(
        label: String,
        bgHex: String,
        fgHex: String,
        onClick: () -> Unit
    ): Button {
        val dp = resources.displayMetrics.density
        return Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.parseColor(fgHex))
            minimumWidth = (48 * dp).toInt()
            minimumHeight = (48 * dp).toInt()
            setPadding((10 * dp).toInt(), 0, (10 * dp).toInt(), 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = 12 * dp
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                (48 * dp).toInt()
            ).apply {
                marginStart = (3 * dp).toInt()
                marginEnd = (3 * dp).toInt()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun observeBridgeAndAudio() {
        val container = (application as VoxBridgeApplication).container
        uiObserverJob?.cancel()
        uiObserverJob = serviceScope.launch {
            launch {
                container.settingsRepository.settings.collectLatest { settings ->
                    val inStr = settings.selectedInputLanguages.joinToString("+") { it.uppercase() }
                    val outStr = if (settings.enableTranslation) {
                        SupportedLanguages.normalizeCode(settings.fixedTargetLanguage).uppercase()
                    } else "ORIG"
                    langChipText?.text = "$inStr → $outStr"
                }
            }
            launch {
                container.imeTextBridge.state.collectLatest { state ->
                    statusText?.text = state.statusNote
                    if (state.previewFallbackText.isNotBlank()) {
                        previewBanner?.visibility = View.VISIBLE
                        previewText?.text = state.previewFallbackText
                    } else {
                        previewBanner?.visibility = View.GONE
                    }
                }
            }
            launch {
                container.audioCaptureEngine.isCapturing.collectLatest { capturing ->
                    val dp = resources.displayMetrics.density
                    micButton?.text = if (capturing) "Stop Listening" else "Tap to Dictate"
                    micButton?.background = GradientDrawable().apply {
                        setColor(
                            Color.parseColor(if (capturing) "#F97316" else "#2DD4BF")
                        )
                        cornerRadius = 24 * dp
                    }
                }
            }
            launch {
                container.audioCaptureEngine.audioLevel.collectLatest { frame ->
                    meterView?.updateLevel(frame.rms, frame.isSpeechActive)
                }
            }
        }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        val container = (application as VoxBridgeApplication).container
        container.imeTextBridge.onEditorStarted(currentInputConnection, attribute)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val container = (application as VoxBridgeApplication).container
        container.imeTextBridge.onEditorStarted(currentInputConnection, info)
    }

    override fun onFinishInput() {
        super.onFinishInput()
        val container = (application as VoxBridgeApplication).container
        container.imeTextBridge.onEditorFinished()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiObserverJob?.cancel()
        serviceScope.cancel()
        runCatching {
            (application as VoxBridgeApplication).container.imeTextBridge.onServiceDestroyed()
        }
    }
}

class WaveformStripView(context: Context) : View(context) {
    private val bars = FloatArray(28) { 0.08f }
    private var active = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2DD4BF")
    }

    fun updateLevel(rms: Float, isSpeechActive: Boolean) {
        for (i in 0 until bars.lastIndex) {
            bars[i] = bars[i + 1]
        }
        bars[bars.lastIndex] = (rms * 5.5f).coerceIn(0.08f, 1.0f)
        active = isSpeechActive
        paint.color = Color.parseColor(if (active) "#2DD4BF" else "#334155")
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val step = w / bars.size
        val barW = step * 0.56f
        val centerY = h / 2f
        bars.forEachIndexed { idx, amp ->
            val barH = maxOf(4f, h * amp)
            val left = idx * step + (step - barW) / 2f
            canvas.drawRoundRect(
                left,
                centerY - barH / 2f,
                left + barW,
                centerY + barH / 2f,
                barW / 2f,
                barW / 2f,
                paint
            )
        }
    }
}
