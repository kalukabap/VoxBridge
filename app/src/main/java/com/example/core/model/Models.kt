package com.example.core.model

import kotlinx.serialization.Serializable

data class LanguageSpec(
    val code: String,
    val displayName: String,
    val nativeName: String,
    val mlKitTag: String,
    val defaultPackId: String,
    val isInitialCore: Boolean = false
)

object SupportedLanguages {
    val all: List<LanguageSpec> = listOf(
        LanguageSpec("en", "English", "English", "en", "en", isInitialCore = true),
        LanguageSpec("hi", "Hindi", "हिन्दी", "hi", "hi-mr-ur", isInitialCore = true),
        LanguageSpec("mr", "Marathi", "मराठी", "mr", "hi-mr-ur", isInitialCore = true),
        LanguageSpec("ur", "Urdu", "اردو", "ur", "hi-mr-ur", isInitialCore = true),
        LanguageSpec("bn", "Bengali", "বাংলা", "bn", "bn", isInitialCore = true),
        LanguageSpec("ja", "Japanese", "日本語", "ja", "ja", isInitialCore = true),
        LanguageSpec("zh", "Chinese", "中文", "zh", "zh", isInitialCore = true),
        LanguageSpec("es", "Spanish", "Español", "es", "en-es-it-pt"),
        LanguageSpec("fr", "French", "Français", "fr", "fr"),
        LanguageSpec("de", "German", "Deutsch", "de", "de"),
        LanguageSpec("ar", "Arabic", "العربية", "ar", "ar"),
        LanguageSpec("ko", "Korean", "한국어", "ko", "ko"),
        LanguageSpec("ru", "Russian", "Русский", "ru", "en-ru-uk"),
        LanguageSpec("pt", "Portuguese", "Português", "pt", "en-es-it-pt"),
        LanguageSpec("ta", "Tamil", "தமிழ்", "ta", "ta-te"),
        LanguageSpec("te", "Telugu", "తెలుగు", "te", "ta-te")
    )

    val byCode: Map<String, LanguageSpec> = all.associateBy { it.code }

    fun displayLabel(code: String): String =
        byCode[code]?.displayName ?: code.uppercase()

    fun normalizeCode(raw: String): String {
        val base = raw.trim().lowercase().substringBefore('-').substringBefore('_')
        return when (base) {
            "cmn", "yue", "zh" -> "zh"
            "jpn" -> "ja"
            "ben" -> "bn"
            "hin" -> "hi"
            "mar" -> "mr"
            "urd" -> "ur"
            "eng" -> "en"
            else -> base
        }
    }
}

enum class HelperModelRole(val fileName: String, val displayName: String) {
    SILERO_VAD("silero_vad.onnx", "Silero VAD (Voice Activity)"),
    TINYLID("tinylid.bin", "TinyLID (Language Detection)"),
    TINYPAR("tinypar.tpar", "TinyPAR (Paragraph Formatter)")
}

enum class ModelPackStatus {
    NOT_INSTALLED,
    DOWNLOADING,
    VERIFYING,
    INSTALLED,
    UPDATE_AVAILABLE,
    ERROR
}

@Serializable
data class ModelManifestEntry(
    val id: String,
    val name: String,
    val languages: List<String>,
    val downloadUrl: String,
    val version: Int,
    val approxSizeBytes: Long,
    val sha256: String = "",
    val isHelper: Boolean = false,
    val helperRoleName: String? = null
) {
    val helperRole: HelperModelRole?
        get() = helperRoleName?.let { role ->
            HelperModelRole.entries.firstOrNull { it.name == role }
        }
}

data class InstalledModelPack(
    val packId: String,
    val name: String,
    val languages: List<String>,
    val localFilePath: String,
    val sizeBytes: Long,
    val version: Int,
    val sha256: String,
    val installedAtMillis: Long,
    val isHelper: Boolean,
    val helperRole: HelperModelRole?,
    val isValid: Boolean
)

sealed interface EngineRuntimeState {
    data object Ready : EngineRuntimeState
    data class NativeLibraryMissing(val reason: String) : EngineRuntimeState
    data class HelperModelsMissing(val missingHelpers: List<HelperModelRole>) : EngineRuntimeState
    data class SpeechPacksMissing(val missingLanguages: List<String>) : EngineRuntimeState
    data class Error(val message: String) : EngineRuntimeState
}

data class TranscriptSegment(
    val id: String,
    val startMs: Long,
    val endMs: Long,
    val detectedLanguageCode: String,
    val languageConfidence: Float,
    val isLanguageUncertain: Boolean,
    val originalText: String,
    val translatedText: String = "",
    val targetLanguageCode: String = "",
    val isFinal: Boolean = true,
    val wasManuallyCorrected: Boolean = false
)

data class AudioLevelFrame(
    val rms: Float = 0f,
    val peak: Float = 0f,
    val isSpeechActive: Boolean = false,
    val elapsedMs: Long = 0L
)

enum class PerformanceProfile(
    val label: String,
    val description: String,
    val inferenceThreads: Int,
    val vadSilenceMs: Long
) {
    LOW_LATENCY(
        label = "Snapdragon 8s Gen 3 Low Latency",
        description = "4 ARM64 NEON threads, 450 ms pause split",
        inferenceThreads = 4,
        vadSilenceMs = 450L
    ),
    BALANCED(
        label = "Balanced",
        description = "2 threads, 650 ms pause split",
        inferenceThreads = 2,
        vadSilenceMs = 650L
    ),
    BATTERY_SAVER(
        label = "Battery Saver",
        description = "1 thread, 900 ms pause split",
        inferenceThreads = 1,
        vadSilenceMs = 900L
    )
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class ToolModuleDescriptor(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: String,
    val badge: String,
    val isFavorite: Boolean = false
)

data class AppPermissionState(
    val microphoneGranted: Boolean,
    val notificationsGranted: Boolean,
    val overlayGranted: Boolean,
    val imeEnabled: Boolean,
    val imeSelected: Boolean
) {
    val readyForFloatingVoiceTyping: Boolean
        get() = microphoneGranted && overlayGranted
}
