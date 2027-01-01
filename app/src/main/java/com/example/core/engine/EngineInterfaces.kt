package com.example.core.engine

import com.example.core.model.EngineRuntimeState
import com.example.core.model.PerformanceProfile
import com.example.core.model.TranscriptSegment
import kotlinx.coroutines.flow.StateFlow

data class LanguageDetectionResult(
    val languageCode: String,
    val confidence: Float,
    val isUncertain: Boolean
)

sealed interface RecognitionOutcome {
    data class Success(
        val text: String,
        val detectedLanguageCode: String,
        val confidence: Float,
        val isLanguageUncertain: Boolean,
        val startMs: Long,
        val endMs: Long
    ) : RecognitionOutcome

    data class Unavailable(
        val state: EngineRuntimeState,
        val message: String
    ) : RecognitionOutcome

    data class Failure(val message: String) : RecognitionOutcome
}

interface SpeechRecognitionEngine {
    val engineId: String
    val displayName: String
    val runtimeState: StateFlow<EngineRuntimeState>

    suspend fun refreshStatus(requiredInputLanguages: List<String>)

    suspend fun detectLanguage(
        pcm16k: FloatArray,
        candidateLanguages: List<String>
    ): LanguageDetectionResult?

    suspend fun transcribeUtterance(
        pcm16k: FloatArray,
        candidateLanguages: List<String>,
        forcedLanguageCode: String? = null,
        startMs: Long = 0L,
        endMs: Long = 0L,
        profile: PerformanceProfile = PerformanceProfile.BALANCED
    ): RecognitionOutcome

    suspend fun transcribeFile(
        pcm16k: FloatArray,
        candidateLanguages: List<String>,
        profile: PerformanceProfile,
        onProgress: (Float) -> Unit
    ): Result<List<TranscriptSegment>>

    fun release()
}

data class TranslationModelInfo(
    val languageCode: String,
    val displayName: String,
    val isDownloaded: Boolean,
    val isDownloading: Boolean = false,
    val nativeName: String = displayName,
    val lastError: String? = null
)

interface TranslationEngine {
    val engineId: String
    val displayName: String
    val supportedLanguageCodes: List<String>
    val modelStates: StateFlow<Map<String, TranslationModelInfo>>

    suspend fun refreshDownloadedModels()
    suspend fun isModelDownloaded(languageCode: String): Boolean
    suspend fun downloadModel(languageCode: String, requireWifi: Boolean = false): Result<Unit>
    suspend fun deleteModel(languageCode: String): Result<Unit>
    suspend fun translate(
        text: String,
        sourceLanguageCode: String,
        targetLanguageCode: String
    ): Result<String>
}
