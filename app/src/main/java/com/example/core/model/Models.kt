package com.example.core.model

import kotlinx.serialization.Serializable
import java.util.Locale

data class LanguageSpec(
    val code: String,
    val displayName: String,
    val nativeName: String,
    val mlKitTag: String,
    val defaultPackId: String,
    val isInitialCore: Boolean = false
)

object SupportedLanguages {
    val initialCoreCodes: Set<String> = setOf("en", "hi", "mr", "ur", "bn", "ja", "zh")

    val all: List<LanguageSpec> = listOf(
        LanguageSpec("en", "English", "English", "en", "en-ru-uk", isInitialCore = true),
        LanguageSpec("hi", "Hindi", "हिन्दी", "hi", "hi-mr-ur", isInitialCore = true),
        LanguageSpec("mr", "Marathi", "मराठी", "mr", "hi-mr-ur", isInitialCore = true),
        LanguageSpec("ur", "Urdu", "اردو", "ur", "hi-mr-ur", isInitialCore = true),
        LanguageSpec("bn", "Bengali", "বাংলা", "bn", "bn", isInitialCore = true),
        LanguageSpec("ja", "Japanese", "日本語", "ja", "ja", isInitialCore = true),
        LanguageSpec("zh", "Chinese", "中文", "zh", "zh", isInitialCore = true),
        LanguageSpec("es", "Spanish", "Español", "es", "en-es-it-pt"),
        LanguageSpec("fr", "French", "Français", "fr", "fr-de"),
        LanguageSpec("de", "German", "Deutsch", "de", "fr-de"),
        LanguageSpec("ar", "Arabic", "العربية", "ar", "ar"),
        LanguageSpec("ko", "Korean", "한국어", "ko", "ko"),
        LanguageSpec("ru", "Russian", "Русский", "ru", "en-ru-uk"),
        LanguageSpec("pt", "Portuguese", "Português", "pt", "en-es-it-pt"),
        LanguageSpec("ta", "Tamil", "தமிழ்", "ta", "ta-te-kn-ml"),
        LanguageSpec("te", "Telugu", "తెలుగు", "te", "ta-te-kn-ml"),
        LanguageSpec("kn", "Kannada", "ಕನ್ನಡ", "kn", "ta-te-kn-ml"),
        LanguageSpec("ml", "Malayalam", "മലയാളം", "ml", "ta-te-kn-ml"),
        LanguageSpec("it", "Italian", "Italiano", "it", "en-es-it-pt"),
        LanguageSpec("uk", "Ukrainian", "Українська", "uk", "en-ru-uk"),
        LanguageSpec("tr", "Turkish", "Türkçe", "tr", "tr-az"),
        LanguageSpec("az", "Azerbaijani", "Azərbaycan", "az", "tr-az"),
        LanguageSpec("vi", "Vietnamese", "Tiếng Việt", "vi", "vi"),
        LanguageSpec("id", "Indonesian", "Bahasa Indonesia", "id", "id-ms"),
        LanguageSpec("ms", "Malay", "Bahasa Melayu", "ms", "id-ms"),
        LanguageSpec("th", "Thai", "ไทย", "th", "th-lo"),
        LanguageSpec("lo", "Lao", "ລາວ", "lo", "th-lo"),
        LanguageSpec("my", "Burmese", "မြန်မာ", "my", "my"),
        LanguageSpec("km", "Khmer", "ខ្មែរ", "km", "en-km"),
        LanguageSpec("fa", "Persian", "فارسی", "fa", "fa"),
        LanguageSpec("am", "Amharic", "አማርኛ", "am", "am"),
        LanguageSpec("ku", "Kurdish", "Kurdî", "ku", "ku"),
        LanguageSpec("nl", "Dutch", "Nederlands", "nl", "nl-sv-no-da-is-af"),
        LanguageSpec("pl", "Polish", "Polski", "pl", "pl-cs-sk"),
        LanguageSpec("gu", "Gujarati", "ગુજરાતી", "gu", "gu-bn-pa-si-or-as"),
        LanguageSpec("pa", "Punjabi", "ਪੰਜਾਬੀ", "pa", "gu-bn-pa-si-or-as"),
        LanguageSpec("si", "Sinhala", "සිංහල", "si", "gu-bn-pa-si-or-as"),
        LanguageSpec("or", "Odia", "ଓଡ଼ିଆ", "or", "gu-bn-pa-si-or-as"),
        LanguageSpec("as", "Assamese", "অসমীয়া", "as", "gu-bn-pa-si-or-as"),
        LanguageSpec("yue", "Cantonese", "粵語", "zh", "yue"),
        LanguageSpec("tl", "Tagalog", "Tagalog", "tl", "tl"),
        LanguageSpec("sw", "Swahili", "Kiswahili", "sw", "sw"),
        LanguageSpec("ro", "Romanian", "Română", "ro", "ro-sq"),
        LanguageSpec("sv", "Swedish", "Svenska", "sv", "nl-sv-no-da-is-af"),
        LanguageSpec("cs", "Czech", "Čeština", "cs", "pl-cs-sk"),
        LanguageSpec("el", "Greek", "Ελληνικά", "el", "el"),
        LanguageSpec("he", "Hebrew", "עברית", "he", "he"),
        LanguageSpec("hu", "Hungarian", "Magyar", "hu", "hu-fi-et"),
        LanguageSpec("fi", "Finnish", "Suomi", "fi", "hu-fi-et"),
        LanguageSpec("da", "Danish", "Dansk", "da", "nl-sv-no-da-is-af"),
        LanguageSpec("no", "Norwegian", "Norsk", "no", "nl-sv-no-da-is-af"),
        LanguageSpec("bg", "Bulgarian", "Български", "bg", "bg-sr-hr-bs-sl-mk"),
        LanguageSpec("sr", "Serbian", "Српски", "sr", "bg-sr-hr-bs-sl-mk"),
        LanguageSpec("hr", "Croatian", "Hrvatski", "hr", "bg-sr-hr-bs-sl-mk"),
        LanguageSpec("bs", "Bosnian", "Bosanski", "bs", "bg-sr-hr-bs-sl-mk"),
        LanguageSpec("sk", "Slovak", "Slovenčina", "sk", "pl-cs-sk"),
        LanguageSpec("sl", "Slovenian", "Slovenščina", "sl", "bg-sr-hr-bs-sl-mk"),
        LanguageSpec("lt", "Lithuanian", "Lietuvių", "lt", "lt-lv"),
        LanguageSpec("lv", "Latvian", "Latviešu", "lv", "lt-lv"),
        LanguageSpec("et", "Estonian", "Eesti", "et", "hu-fi-et"),
        LanguageSpec("ca", "Catalan", "Català", "ca", "ca"),
        LanguageSpec("gl", "Galician", "Galego", "gl", "gl"),
        LanguageSpec("cy", "Welsh", "Cymraeg", "cy", "cy"),
        LanguageSpec("af", "Afrikaans", "Afrikaans", "af", "nl-sv-no-da-is-af"),
        LanguageSpec("be", "Belarusian", "Беларуская", "be", "be"),
        LanguageSpec("eo", "Esperanto", "Esperanto", "eo", "eo"),
        LanguageSpec("ga", "Irish", "Gaeilge", "ga", "ga"),
        LanguageSpec("ht", "Haitian Creole", "Kreyòl ayisyen", "ht", "ht"),
        LanguageSpec("is", "Icelandic", "Íslenska", "is", "nl-sv-no-da-is-af"),
        LanguageSpec("ka", "Georgian", "ქართული", "ka", "ka-hy"),
        LanguageSpec("hy", "Armenian", "Հայերեն", "hy", "ka-hy"),
        LanguageSpec("mk", "Macedonian", "Македонски", "mk", "bg-sr-hr-bs-sl-mk"),
        LanguageSpec("mt", "Maltese", "Malti", "mt", "mt"),
        LanguageSpec("sq", "Albanian", "Shqip", "sq", "ro-sq"),
        LanguageSpec("uz", "Uzbek", "Oʻzbek", "uz", "uz"),
        LanguageSpec("kk", "Kazakh", "Қазақша", "kk", "kk-ky"),
        LanguageSpec("ky", "Kyrgyz", "Кыргызча", "ky", "kk-ky"),
        LanguageSpec("tg", "Tajik", "Тоҷикӣ", "tg", "tg"),
        LanguageSpec("tk", "Turkmen", "Türkmençe", "tk", "tk"),
        LanguageSpec("mn", "Mongolian", "Монгол", "mn", "mn"),
        LanguageSpec("tt", "Tatar", "Татарча", "tt", "tt-ba"),
        LanguageSpec("ba", "Bashkir", "Башҡортса", "ba", "tt-ba")
    )

    val byCode: Map<String, LanguageSpec> = all.associateBy { it.code }

    fun specForCode(code: String, packIdHint: String = ""): LanguageSpec {
        val norm = normalizeCode(code)
        val curated = byCode[norm]
        if (curated != null) {
            return if (packIdHint.isNotBlank()) curated.copy(defaultPackId = packIdHint) else curated
        }
        val locale = Locale.forLanguageTag(norm)
        val display = locale.getDisplayLanguage(Locale.ENGLISH)
            .takeIf { it.isNotBlank() && !it.equals(norm, ignoreCase = true) }
            ?: norm.uppercase(Locale.US)
        val native = locale.getDisplayLanguage(locale)
            .takeIf { it.isNotBlank() }
            ?: display
        return LanguageSpec(
            code = norm,
            displayName = display,
            nativeName = native,
            mlKitTag = norm,
            defaultPackId = packIdHint.ifBlank { norm },
            isInitialCore = norm in initialCoreCodes
        )
    }

    fun displayLabel(code: String): String =
        specForCode(code).displayName

    fun nativeLabel(code: String): String =
        specForCode(code).nativeName

    fun baseLanguageCode(code: String): String =
        normalizeCode(code).substringBefore('-').lowercase(Locale.US)

    fun deriveInputLanguages(
        catalog: List<ModelManifestEntry>,
        installedPacks: List<InstalledModelPack>
    ): List<LanguageSpec> {
        val codeToPack = linkedMapOf<String, String>()
        val installedCodes = linkedSetOf<String>()

        installedPacks.filter { !it.isHelper }.forEach { pack ->
            pack.languages.map(::normalizeCode).filter { it.isNotEmpty() }.forEach { code ->
                installedCodes.add(code)
                codeToPack.putIfAbsent(code, pack.packId)
            }
        }
        catalog.filter { !it.isHelper }.forEach { entry ->
            entry.languages.map(::normalizeCode).filter { it.isNotEmpty() }.forEach { code ->
                codeToPack.putIfAbsent(code, entry.id)
            }
        }

        val specs = codeToPack.entries.map { (code, packId) ->
            specForCode(code, packIdHint = packId)
        }

        return specs.sortedWith(
            compareByDescending<LanguageSpec> { it.code in installedCodes }
                .thenByDescending { it.isInitialCore }
                .thenBy { it.displayName }
        )
    }

    fun deriveTargetLanguages(mlKitCodes: Collection<String>): List<LanguageSpec> {
        val normalized = mlKitCodes.map(::normalizeCode).filter { it.isNotEmpty() }.distinct()
        val source = if (normalized.isNotEmpty()) normalized else all.map { it.code }
        return source.map { specForCode(it) }.sortedWith(
            compareByDescending<LanguageSpec> { it.isInitialCore }
                .thenBy { it.displayName }
        )
    }

    fun normalizeCode(raw: String): String {
        val clean = raw.trim().lowercase(Locale.US)
        if (clean.isEmpty()) return ""
        val base = clean.substringBefore('-').substringBefore('_')
        return when (base) {
            "cmn", "zh" -> "zh"
            "jpn" -> "ja"
            "ben" -> "bn"
            "hin" -> "hi"
            "mar" -> "mr"
            "urd" -> "ur"
            "eng" -> "en"
            "iw" -> "he"
            "in" -> "id"
            "ji" -> "yi"
            else -> base
        }
    }
}

enum class FloatingMicMode(val label: String, val subtitle: String) {
    PREVIEW_COPY(
        label = "Preview & Copy (Keep Gboard)",
        subtitle = "Dictate anywhere with a compact preview/copy card while keeping Gboard active"
    ),
    DIRECT_IME(
        label = "Direct Cursor Insert (VoxBridge KB)",
        subtitle = "Inserts finalized text straight into active WhatsApp/Telegram/browser fields"
    )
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
    val fileName: String
        get() = downloadUrl.substringAfterLast('/').ifBlank { "$id.tzf.gz" }

    val unpackedFileName: String
        get() = fileName.removeSuffix(".gz")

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
