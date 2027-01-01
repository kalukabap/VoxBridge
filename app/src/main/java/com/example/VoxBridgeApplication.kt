package com.example

import android.app.Application
import com.example.core.engine.AndroidAudioRecordEngine
import com.example.core.engine.AudioCaptureEngine
import com.example.core.engine.RecognitionOutcome
import com.example.core.engine.SpeechRecognitionEngine
import com.example.core.engine.TranslationEngine
import com.example.core.model.TranscriptSegment
import com.example.data.local.HistoryEntity
import com.example.data.local.SettingsRepository
import com.example.data.local.VoxBridgeDatabase
import com.example.engine.mlkit.MlKitTranslationEngine
import com.example.engine.tinyasr.TinyAsrManifestRepository
import com.example.engine.tinyasr.TinyAsrSpeechEngine
import com.example.ime.ImeTextBridge
import com.example.models.ModelPackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class VoicePipelineState(
    val isListening: Boolean = false,
    val isProcessing: Boolean = false,
    val segments: List<TranscriptSegment> = emptyList(),
    val lastMessage: String? = null
)

class VoicePipelineCoordinator(
    private val audioCaptureEngine: AudioCaptureEngine,
    private val speechEngine: SpeechRecognitionEngine,
    private val translationEngine: TranslationEngine,
    private val settingsRepository: SettingsRepository,
    private val imeTextBridge: ImeTextBridge,
    private val database: VoxBridgeDatabase
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(VoicePipelineState())
    val state: StateFlow<VoicePipelineState> = _state.asStateFlow()

    private var activeInsertViaIme = false
    private var activeFromOverlay = false

    init {
        scope.launch {
            audioCaptureEngine.isCapturing.collect { capturing ->
                _state.update { it.copy(isListening = capturing) }
            }
        }
        scope.launch {
            audioCaptureEngine.utterances.collect { utterance ->
                processCapturedUtterance(
                    pcm16k = utterance.pcm16k,
                    startMs = utterance.startMs,
                    endMs = utterance.endMs
                )
            }
        }
    }

    fun toggleVoiceTyping(insertIntoIme: Boolean, fromOverlay: Boolean = false) {
        if (audioCaptureEngine.isCapturing.value) {
            audioCaptureEngine.stopCapture()
            return
        }
        startVoiceTyping(insertIntoIme, fromOverlay)
    }

    fun startVoiceTyping(insertIntoIme: Boolean, fromOverlay: Boolean = false) {
        activeInsertViaIme = insertIntoIme
        activeFromOverlay = fromOverlay
        scope.launch {
            val settings = settingsRepository.settings.first()
            speechEngine.refreshStatus(settings.selectedInputLanguages)
            val res = audioCaptureEngine.startCapture(
                scope = scope,
                vadSilenceMs = settings.performanceProfile.vadSilenceMs
            )
            res.onFailure { err ->
                _state.update {
                    it.copy(lastMessage = err.message ?: "Microphone capture could not start.")
                }
            }
        }
    }

    fun stopVoiceTyping() {
        audioCaptureEngine.stopCapture()
    }

    fun addManualOrEditedSegment(
        text: String,
        sourceLang: String,
        targetLang: String,
        translateNow: Boolean
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        scope.launch {
            val translated = if (translateNow) {
                translationEngine.translate(clean, sourceLang, targetLang).getOrElse { "" }
            } else ""
            val seg = TranscriptSegment(
                id = UUID.randomUUID().toString(),
                startMs = 0L,
                endMs = 1500L,
                detectedLanguageCode = sourceLang,
                languageConfidence = 1f,
                isLanguageUncertain = false,
                originalText = clean,
                translatedText = translated,
                targetLanguageCode = targetLang
            )
            _state.update { it.copy(segments = it.segments + seg, lastMessage = null) }
        }
    }

    fun updateSegmentTextAndRetranslate(
        segmentId: String,
        newOriginalText: String,
        newLanguageCode: String,
        targetLang: String,
        translateEnabled: Boolean
    ) {
        scope.launch {
            val translated = if (translateEnabled) {
                translationEngine.translate(newOriginalText, newLanguageCode, targetLang)
                    .getOrElse { "" }
            } else ""
            _state.update { current ->
                current.copy(
                    segments = current.segments.map { seg ->
                        if (seg.id == segmentId) {
                            seg.copy(
                                originalText = newOriginalText,
                                detectedLanguageCode = newLanguageCode,
                                isLanguageUncertain = false,
                                wasManuallyCorrected = true,
                                translatedText = translated,
                                targetLanguageCode = targetLang
                            )
                        } else seg
                    }
                )
            }
        }
    }

    fun translateAllSegments(targetLang: String) {
        scope.launch {
            val current = _state.value.segments
            if (current.isEmpty()) return@launch
            _state.update { it.copy(isProcessing = true) }
            val updated = current.map { seg ->
                val result = translationEngine.translate(
                    seg.originalText,
                    seg.detectedLanguageCode,
                    targetLang
                )
                seg.copy(
                    translatedText = result.getOrElse { seg.translatedText },
                    targetLanguageCode = targetLang
                )
            }
            _state.update { it.copy(isProcessing = false, segments = updated) }
        }
    }

    fun clearSegments() {
        _state.update { it.copy(segments = emptyList(), lastMessage = null) }
    }

    fun clearStatusMessage() {
        _state.update { it.copy(lastMessage = null) }
    }

    private suspend fun processCapturedUtterance(
        pcm16k: FloatArray,
        startMs: Long,
        endMs: Long
    ) {
        val settings = settingsRepository.settings.first()
        _state.update { it.copy(isProcessing = true) }
        when (
            val outcome = speechEngine.transcribeUtterance(
                pcm16k = pcm16k,
                candidateLanguages = settings.selectedInputLanguages,
                startMs = startMs,
                endMs = endMs,
                profile = settings.performanceProfile
            )
        ) {
            is RecognitionOutcome.Success -> {
                if (outcome.text.isBlank()) {
                    _state.update { it.copy(isProcessing = false) }
                    return
                }
                val translated = if (settings.enableTranslation) {
                    translationEngine.translate(
                        outcome.text,
                        outcome.detectedLanguageCode,
                        settings.fixedTargetLanguage
                    ).getOrElse { "" }
                } else ""

                val segment = TranscriptSegment(
                    id = UUID.randomUUID().toString(),
                    startMs = outcome.startMs,
                    endMs = outcome.endMs,
                    detectedLanguageCode = outcome.detectedLanguageCode,
                    languageConfidence = outcome.confidence,
                    isLanguageUncertain = outcome.isLanguageUncertain,
                    originalText = outcome.text,
                    translatedText = translated,
                    targetLanguageCode = settings.fixedTargetLanguage
                )
                _state.update {
                    it.copy(
                        isProcessing = false,
                        segments = it.segments + segment,
                        lastMessage = null
                    )
                }

                val textToOutput = if (settings.enableTranslation && translated.isNotBlank()) {
                    translated
                } else {
                    outcome.text
                }
                val shouldInsert = if (activeFromOverlay) {
                    settings.floatingMicMode == com.example.core.model.FloatingMicMode.DIRECT_IME &&
                        settings.autoInsertViaIme
                } else {
                    activeInsertViaIme && settings.autoInsertViaIme
                }

                if (shouldInsert) {
                    imeTextBridge.insertFinalText(textToOutput)
                } else if (activeFromOverlay || activeInsertViaIme) {
                    val outTag = if (settings.enableTranslation) {
                        settings.fixedTargetLanguage.uppercase()
                    } else "ORIG"
                    imeTextBridge.publishPreviewOnly(
                        rawText = textToOutput,
                        note = "${outcome.detectedLanguageCode.uppercase()}→$outTag ready · Copy to paste (Gboard active)"
                    )
                }

                if (settings.saveLocalHistory) {
                    database.historyDao().insert(
                        HistoryEntity(
                            createdAtMillis = System.currentTimeMillis(),
                            sourceType = "VOICE",
                            inputLanguagesCsv = outcome.detectedLanguageCode,
                            targetLanguageCode = settings.fixedTargetLanguage,
                            originalText = outcome.text,
                            translatedText = translated
                        )
                    )
                }
            }
            is RecognitionOutcome.Unavailable -> {
                _state.update {
                    it.copy(isProcessing = false, lastMessage = outcome.message)
                }
            }
            is RecognitionOutcome.Failure -> {
                _state.update {
                    it.copy(isProcessing = false, lastMessage = outcome.message)
                }
            }
        }
    }
}

class AppContainer(private val application: Application) {
    val database: VoxBridgeDatabase by lazy { VoxBridgeDatabase.build(application) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(application) }
    val manifestRepository: TinyAsrManifestRepository by lazy { TinyAsrManifestRepository() }
    val modelPackManager: ModelPackManager by lazy {
        ModelPackManager(application, database.installedPackDao(), manifestRepository)
    }
    val speechEngine: SpeechRecognitionEngine by lazy {
        TinyAsrSpeechEngine(database.installedPackDao())
    }
    val translationEngine: TranslationEngine by lazy {
        MlKitTranslationEngine()
    }
    val audioCaptureEngine: AudioCaptureEngine by lazy {
        AndroidAudioRecordEngine()
    }
    val imeTextBridge: ImeTextBridge by lazy {
        ImeTextBridge(application)
    }
    val voicePipeline: VoicePipelineCoordinator by lazy {
        VoicePipelineCoordinator(
            audioCaptureEngine = audioCaptureEngine,
            speechEngine = speechEngine,
            translationEngine = translationEngine,
            settingsRepository = settingsRepository,
            imeTextBridge = imeTextBridge,
            database = database
        )
    }
}

class VoxBridgeApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
