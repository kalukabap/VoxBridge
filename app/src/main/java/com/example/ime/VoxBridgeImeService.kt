package com.example.ime

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.VoxBridgeApplication
import com.example.core.model.SupportedLanguages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class VoxBridgeImeService : InputMethodService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null

    private var badgeView: TextView? = null
    private var statusView: TextView? = null
    private var previewView: TextView? = null
    private var micButton: Button? = null
    private var insertButton: Button? = null

    private val container by lazy { (application as VoxBridgeApplication).container }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        badgeView = TextView(this).apply {
            text = "VoxBridge Voice IME"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val kbSwitchBtn = pillButton("Switch KB", "#1E293B", "#E2E8F0").apply {
            setOnClickListener {
                getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
            }
        }
        headerRow.addView(badgeView)
        headerRow.addView(kbSwitchBtn)

        statusView = TextView(this).apply {
            text = "Tap Start Mic to dictate offline"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
            setPadding(0, dp(6), 0, dp(6))
        }

        previewView = TextView(this).apply {
            hint = "Recognized / translated text appears here (never auto-sends messages)..."
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.parseColor("#F8FAFC"))
            textSize = 14f
            minLines = 2
            maxLines = 4
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }

        micButton = pillButton("Start Mic", "#14B8A6", "#042F2E").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.3f).apply { marginEnd = dp(6) }
            setOnClickListener {
                if (ContextCompat.checkSelfPermission(this@VoxBridgeImeService, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    container.imeTextBridge.publishPreviewOnly("", "Grant Microphone permission in VoxBridge app first.")
                } else {
                    container.voicePipeline.toggleVoiceTyping(insertIntoIme = true)
                }
            }
        }

        val cancelBtn = pillButton("Cancel", "#334155", "#F8FAFC").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.9f).apply { marginEnd = dp(6) }
            setOnClickListener { container.voicePipeline.cancelVoiceTyping() }
        }

        insertButton = pillButton("Insert", "#38BDF8", "#082F49").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.9f).apply { marginEnd = dp(6) }
            setOnClickListener {
                val txt = latestOutputText()
                if (txt.isNotBlank()) container.imeTextBridge.insertFinalText(txt)
            }
        }

        val delBtn = pillButton("Del", "#1E293B", "#F8FAFC").apply {
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(48))
            setOnClickListener { container.imeTextBridge.sendBackspace() }
        }

        actionRow.addView(micButton)
        actionRow.addView(cancelBtn)
        actionRow.addView(insertButton)
        actionRow.addView(delBtn)

        val secondaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(8), 0, 0)
        }

        val spaceBtn = pillButton("Space", "#1E293B", "#CBD5E1").apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(48)).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { container.imeTextBridge.sendSpace() }
        }
        val copyBtn = pillButton("Copy", "#1E293B", "#CBD5E1").apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(48)).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                val txt = latestOutputText()
                if (txt.isNotBlank()) container.imeTextBridge.copyToClipboard(txt)
            }
        }
        val clearBtn = pillButton("Clear", "#1E293B", "#CBD5E1").apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(48))
            setOnClickListener { container.voicePipeline.clearSegments() }
        }

        secondaryRow.addView(spaceBtn)
        secondaryRow.addView(copyBtn)
        secondaryRow.addView(clearBtn)

        root.addView(headerRow)
        root.addView(statusView)
        root.addView(previewView)
        root.addView(actionRow)
        root.addView(secondaryRow)

        observeContainer()
        return root
    }

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        container.imeTextBridge.onEditorStarted(currentInputConnection, editorInfo)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        container.imeTextBridge.onEditorFinished()
        super.onFinishInputView(finishingInput)
    }

    private fun latestOutputText(): String {
        val seg = container.voicePipeline.state.value.segments.lastOrNull()
        val fromSeg = seg?.let { it.translatedText.ifBlank { it.originalText } }.orEmpty()
        return container.imeTextBridge.state.value.previewFallbackText.ifBlank { fromSeg }
    }

    private fun observeContainer() {
        collectJob?.cancel()
        collectJob = serviceScope.launch {
            combine(
                container.settingsRepository.settings,
                container.voicePipeline.state,
                container.imeTextBridge.state
            ) { settings, pipeline, ime ->
                Triple(settings, pipeline, ime)
            }.collect { (settings, pipeline, ime) ->
                val inputs = settings.selectedInputLanguages.joinToString("+") { it.uppercase() }
                val target = if (settings.enableTranslation) {
                    SupportedLanguages.normalizeCode(settings.fixedTargetLanguage).uppercase()
                } else "RAW"
                badgeView?.text = "VoxBridge  $inputs → $target"
                micButton?.text = if (pipeline.isListening) "Stop" else "Start Mic"
                statusView?.text = pipeline.lastMessage ?: ime.statusNote
                val txt = latestOutputText()
                previewView?.text = txt
                insertButton?.isEnabled = txt.isNotBlank() && ime.hasValidEditor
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
            setPadding(dp(12), 0, dp(12), 0)
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        collectJob?.cancel()
        serviceScope.cancel()
        container.imeTextBridge.onServiceDestroyed()
        super.onDestroy()
    }
}
