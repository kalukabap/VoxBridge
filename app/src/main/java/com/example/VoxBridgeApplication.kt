package com.example

import android.app.Application
import com.example.core.engine.AndroidAudioRecordEngine
import com.example.core.engine.AudioCaptureEngine
import com.example.core.engine.RecognitionOutcome
import com.example.core.engine.SpeechRecognitionEngine
import com.example.core.engine.TranslationEngine
import com.example.core.model.EngineRuntimeState
import com.example.core.model.FloatingMicMode
import com.example.core.model.TranscriptSegment
import com.example.data.local.HistoryEntity
import com.example.data.local.SettingsRepository
import com.example.data.local.UserSettings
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
    private val settingsRepository: SettingsRepository,
    private val audioCaptureEngine: AudioCaptureEngine,
    private val speechEngine: SpeechRecognitionEngine,
    private val translationEngine: TranslationEngine,
    private val imeTextBridge: ImeTextBridge,
    private val database: VoxBridgeDatabase
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var insertIntoImeOnFinalize = false

    private val _state = MutableStateFlow(VoicePipelineState())
    val state: StateFlow<VoicePipelineState> = _state.asStateFlow()

    init {
        scope.launch {
            audioCaptureEngine.utterances.collect { utterance ->
                processUtterance(
                    pcm16k = utterance.pcm16k,
                    startMs = utterance.startMs,
                    endMs = utterance.endMs
                )
            }
        }
    }

    fun toggleVoiceTyping(insertIntoIme: Boolean) {
        if (audioCaptureEngine.isCapturing.value) {
            stopVoiceTyping()
        } else {
            startVoiceTyping(insertIntoIme)
        }
    }

    fun startVoiceTyping(insertIntoIme: Boolean) {
        scope.launch {
            val settings = settingsRepository.settings.first()
            speechEngine.refreshStatus(settings.selectedInputLanguages)
            val rtState = speechEngine.runtimeState.value
            if (rtState !is EngineRuntimeState.Ready) {
                val msg = when (rtState) {
                    is EngineRuntimeState.NativeLibraryMissing ->
                        "Native TinyASR unavailable: ${rtState.reason}"
                    is EngineRuntimeState.HelperModelsMissing ->
                        "Missing helper model: ${rtState.missingHelpers.joinToString { it.displayName }}"
                    is EngineRuntimeState.SpeechPacksMissing ->
                        "Missing speech pack for: ${rtState.missingLanguages.joinToString { it.uppercase() }}"
                    is EngineRuntimeState.Error -> rtState.message
                    EngineRuntimeState.Ready -> ""
                }
                _state.update { it.copy(isListening = false, lastMessage = msg) }
                imeTextBridge.publishPreviewOnly("", msg)
                return@launch
            }

            insertIntoImeOnFinalize = insertIntoIme
            val captureRes = audioCaptureEngine.startCapture(
                scope = scope,
                vadSilenceMs = settings.performanceProfile.vadSilenceMs
            )
            if (captureRes.isFailure) {
                _state.update {
                    it.copy(
                        isListening = false,
                        lastMessage = captureRes.exceptionOrNull()?.message ?: "Microphone capture failed"
                    )
                }
            } else {
                _state.update { it.copy(isListening = true, lastMessage = null) }
            }
        }
    }

    fun stopVoiceTyping() {
        audioCaptureEngine.stopCapture()
        _state.update { it.copy(isListening = false) }
    }

    fun cancelVoiceTyping() {
        insertIntoImeOnFinalize = false
        audioCaptureEngine.stopCapture()
        _state.update { it.copy(isListening = false, isProcessing = false, lastMessage = "Cancelled") }
    }

    fun clearStatusMessage() {
        _state.update { it.copy(lastMessage = null) }
    }

    fun clearSegments() {
        _state.update { it.copy(segments = emptyList(), lastMessage = null) }
        imeTextBridge.clearPreview()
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
                languageConfidence = 1.0f,
                isLanguageUncertain = false,
                originalText = clean,
                translatedText = translated,
                targetLanguageCode = if (translateNow) targetLang else "",
                wasManuallyCorrected = true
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
                translationEngine.translate(newOriginalText, newLanguageCode, targetLang).getOrElse { "" }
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
                                targetLanguageCode = if (translateEnabled) targetLang else ""
                            )
                        } else seg
                    }
                )
            }
        }
    }

    fun translateAllSegments(targetLang: String) {
        scope.launch {
            _state.update { it.copy(isProcessing = true) }
            try {
                val updated = _state.value.segments.map { seg ->
                    val tr = translationEngine.translate(
                        seg.originalText,
                        seg.detectedLanguageCode,
                        targetLang
                    ).getOrElse { "" }
                    seg.copy(translatedText = tr, targetLanguageCode = targetLang)
                }
                _state.update { it.copy(segments = updated, lastMessage = null) }
            } finally {
                _state.update { it.copy(isProcessing = false) }
            }
        }
    }

    private suspend fun processUtterance(pcm16k: FloatArray, startMs: Long, endMs: Long) {
        val settings: UserSettings = settingsRepository.settings.first()
        _state.update { it.copy(isProcessing = true) }
        try {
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
                    val original = outcome.text.trim()
                    if (original.isEmpty()) return
                    val translated = if (settings.enableTranslation) {
                        translationEngine.translate(
                            original,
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
                        originalText = original,
                        translatedText = translated,
                        targetLanguageCode = if (settings.enableTranslation) settings.fixedTargetLanguage else ""
                    )
                    _state.update { it.copy(segments = it.segments + segment, lastMessage = null) }

                    if (settings.saveLocalHistory) {
                        database.historyDao().insert(
                            HistoryEntity(
                                createdAtMillis = System.currentTimeMillis(),
                                sourceType = "VOICE",
                                inputLanguagesCsv = outcome.detectedLanguageCode,
                                targetLanguageCode = settings.fixedTargetLanguage,
                                originalText = original,
                                translatedText = translated
                            )
                        )
                    }

                    val outputText = translated.ifBlank { original }
                    if (insertIntoImeOnFinalize &&
                        settings.autoInsertViaIme &&
                        settings.floatingMicMode == FloatingMicMode.DIRECT_IME
                    ) {
                        imeTextBridge.insertFinalText(outputText)
                    } else {
                        imeTextBridge.publishPreviewOnly(outputText)
                    }
                }
                is RecognitionOutcome.Unavailable -> {
                    _state.update { it.copy(lastMessage = outcome.message) }
                    imeTextBridge.publishPreviewOnly("", outcome.message)
                }
                is RecognitionOutcome.Failure -> {
                    _state.update { it.copy(lastMessage = outcome.message) }
                }
            }
        } finally {
            _state.update { it.copy(isProcessing = false) }
        }
    }
}

class AppContainer(application: Application) {
    val database: VoxBridgeDatabase = VoxBridgeDatabase.build(application)
    val settingsRepository: SettingsRepository = SettingsRepository(application)
    val manifestRepository: TinyAsrManifestRepository = TinyAsrManifestRepository()
    val modelPackManager: ModelPackManager = ModelPackManager(
        context = application,
        installedPackDao = database.installedPackDao(),
        manifestRepository = manifestRepository
    )
    val speechEngine: SpeechRecognitionEngine = TinyAsrSpeechEngine(modelPackManager)
    val translationEngine: TranslationEngine = MlKitTranslationEngine()
    val audioCaptureEngine: AudioCaptureEngine = AndroidAudioRecordEngine()
    val imeTextBridge: ImeTextBridge = ImeTextBridge(application)
    val voicePipeline: VoicePipelineCoordinator = VoicePipelineCoordinator(
        settingsRepository = settingsRepository,
        audioCaptureEngine = audioCaptureEngine,
        speechEngine = speechEngine,
        translationEngine = translationEngine,
        imeTextBridge = imeTextBridge,
        database = database
    )
}

class VoxBridgeApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
