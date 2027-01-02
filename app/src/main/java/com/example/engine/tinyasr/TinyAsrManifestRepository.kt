package com.example.engine.tinyasr

import com.example.core.model.HelperModelRole
import com.example.core.model.ModelManifestEntry
import com.example.core.model.SupportedLanguages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class TinyAsrManifestRepository(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        const val MODELS_JSON_URL =
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models.json"
        private const val HF_MODELS_BASE =
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models"
    }

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Fallback offline mirror of the official TelegramMessenger/TinyASR models.json
     * (all 40 v10 entries using exact `models/` URLs and exact file sizes).
     */
    fun defaultCatalog(maxSupportedVersion: Int = TinyAsrNativeBridge.libraryVersion()): List<ModelManifestEntry> {
        val raw = listOf(
            ModelManifestEntry(
                id = "silero_vad",
                name = "Silero VAD (Voice Activity)",
                languages = emptyList(),
                downloadUrl = "$HF_MODELS_BASE/silero_vad.onnx.gz",
                version = 10,
                approxSizeBytes = 1_936_861L,
                isHelper = true,
                helperRoleName = HelperModelRole.SILERO_VAD.name
            ),
            ModelManifestEntry(
                id = "tinylid",
                name = "TinyLID (Language Identifier)",
                languages = emptyList(),
                downloadUrl = "$HF_MODELS_BASE/tinylid.bin.gz",
                version = 10,
                approxSizeBytes = 3_877_996L,
                isHelper = true,
                helperRoleName = HelperModelRole.TINYLID.name
            ),
            ModelManifestEntry(
                id = "tinypar",
                name = "TinyPAR (Paragraph Formatter)",
                languages = emptyList(),
                downloadUrl = "$HF_MODELS_BASE/tinypar.tpar.gz",
                version = 10,
                approxSizeBytes = 714_826L,
                isHelper = true,
                helperRoleName = HelperModelRole.TINYPAR.name
            ),
            ModelManifestEntry("en-ru-uk", "English / Russian / Ukrainian INT4 Pack", listOf("en", "ru", "uk"), "$HF_MODELS_BASE/en-ru-uk.tzf.gz", 10, 33_400_935L),
            ModelManifestEntry("hi-mr-ur", "Hindi / Marathi / Urdu INT4 Pack", listOf("hi", "mr", "ur"), "$HF_MODELS_BASE/hi-mr-ur.tzf.gz", 10, 31_845_582L),
            ModelManifestEntry("bn", "Bengali INT4 Pack", listOf("bn"), "$HF_MODELS_BASE/bn.tzf.gz", 10, 35_834_382L),
            ModelManifestEntry("ja", "Japanese INT4 Pack", listOf("ja"), "$HF_MODELS_BASE/ja.tzf.gz", 10, 38_764_152L),
            ModelManifestEntry("zh", "Chinese INT4 Pack", listOf("zh"), "$HF_MODELS_BASE/zh.tzf.gz", 10, 37_248_428L),
            ModelManifestEntry("en-es-it-pt", "Spanish / Italian / Portuguese INT4 Pack", listOf("es", "it", "pt"), "$HF_MODELS_BASE/en-es-it-pt.tzf.gz", 10, 32_201_841L),
            ModelManifestEntry("fr-de", "French / German INT4 Pack", listOf("fr", "de"), "$HF_MODELS_BASE/fr-de.tzf.gz", 10, 32_274_593L),
            ModelManifestEntry("pl-cs-sk", "Polish / Czech / Slovak INT4 Pack", listOf("pl", "cs", "sk"), "$HF_MODELS_BASE/pl-cs-sk.tzf.gz", 10, 31_813_763L),
            ModelManifestEntry("nl-sv-no-da-is-af", "Dutch / Swedish / Norwegian / Danish / Icelandic / Afrikaans Pack", listOf("nl", "sv", "no", "da", "is", "af"), "$HF_MODELS_BASE/nl-sv-no-da-is-af.tzf.gz", 10, 38_278_216L),
            ModelManifestEntry("ro-sq", "Romanian / Albanian INT4 Pack", listOf("ro", "sq"), "$HF_MODELS_BASE/ro-sq.tzf.gz", 10, 36_809_390L),
            ModelManifestEntry("hu-fi-et", "Hungarian / Finnish / Estonian INT4 Pack", listOf("hu", "fi", "et"), "$HF_MODELS_BASE/hu-fi-et.tzf.gz", 10, 37_774_766L),
            ModelManifestEntry("el", "Greek INT4 Pack", listOf("el"), "$HF_MODELS_BASE/el.tzf.gz", 10, 35_845_004L),
            ModelManifestEntry("bg-sr-hr-bs-sl-mk", "Bulgarian / Serbian / Croatian / Bosnian / Slovenian / Macedonian Pack", listOf("bg", "sr", "hr", "bs", "sl", "mk"), "$HF_MODELS_BASE/bg-sr-hr-bs-sl-mk.tzf.gz", 10, 36_792_910L),
            ModelManifestEntry("be", "Belarusian INT4 Pack", listOf("be"), "$HF_MODELS_BASE/be.tzf.gz", 10, 36_771_925L),
            ModelManifestEntry("lt-lv", "Lithuanian / Latvian INT4 Pack", listOf("lt", "lv"), "$HF_MODELS_BASE/lt-lv.tzf.gz", 10, 36_807_639L),
            ModelManifestEntry("gu-bn-pa-si-or-as", "Gujarati / Punjabi / Sinhala / Odia / Assamese Pack", listOf("gu", "pa", "si", "or", "as"), "$HF_MODELS_BASE/gu-bn-pa-si-or-as.tzf.gz", 10, 38_290_793L),
            ModelManifestEntry("ta-te-kn-ml", "Tamil / Telugu / Kannada / Malayalam Pack", listOf("ta", "te", "kn", "ml"), "$HF_MODELS_BASE/ta-te-kn-ml.tzf.gz", 10, 38_749_394L),
            ModelManifestEntry("yue", "Cantonese INT4 Pack", listOf("yue"), "$HF_MODELS_BASE/yue.tzf.gz", 10, 39_728_127L),
            ModelManifestEntry("ko", "Korean INT4 Pack", listOf("ko"), "$HF_MODELS_BASE/ko.tzf.gz", 10, 37_771_646L),
            ModelManifestEntry("ar", "Arabic INT4 Pack", listOf("ar"), "$HF_MODELS_BASE/ar.tzf.gz", 10, 31_288_180L),
            ModelManifestEntry("fa", "Persian INT4 Pack", listOf("fa"), "$HF_MODELS_BASE/fa.tzf.gz", 10, 35_815_690L),
            ModelManifestEntry("am", "Amharic INT4 Pack", listOf("am"), "$HF_MODELS_BASE/am.tzf.gz", 10, 36_730_123L),
            ModelManifestEntry("ku", "Kurdish (Kurmanji / Sorani) Pack", listOf("ku"), "$HF_MODELS_BASE/ku.tzf.gz", 10, 36_787_158L),
            ModelManifestEntry("he", "Hebrew INT4 Pack", listOf("he"), "$HF_MODELS_BASE/he.tzf.gz", 10, 37_799_563L),
            ModelManifestEntry("id-ms", "Indonesian / Malay INT4 Pack", listOf("id", "ms"), "$HF_MODELS_BASE/id-ms.tzf.gz", 10, 31_307_736L),
            ModelManifestEntry("vi", "Vietnamese INT4 Pack", listOf("vi"), "$HF_MODELS_BASE/vi.tzf.gz", 10, 36_794_068L),
            ModelManifestEntry("th-lo", "Thai / Lao INT4 Pack", listOf("th", "lo"), "$HF_MODELS_BASE/th-lo.tzf.gz", 10, 36_804_870L),
            ModelManifestEntry("my", "Burmese INT4 Pack", listOf("my"), "$HF_MODELS_BASE/my.tzf.gz", 10, 35_838_550L),
            ModelManifestEntry("en-km", "Khmer INT4 Pack", listOf("km"), "$HF_MODELS_BASE/en-km.tzf.gz", 10, 30_127_841L),
            ModelManifestEntry("tr-az", "Turkish / Azerbaijani INT4 Pack", listOf("tr", "az"), "$HF_MODELS_BASE/tr-az.tzf.gz", 10, 31_313_496L),
            ModelManifestEntry("uz", "Uzbek INT4 Pack", listOf("uz"), "$HF_MODELS_BASE/uz.tzf.gz", 10, 34_192_838L),
            ModelManifestEntry("kk-ky", "Kazakh / Kyrgyz INT4 Pack", listOf("kk", "ky"), "$HF_MODELS_BASE/kk-ky.tzf.gz", 10, 37_766_858L),
            ModelManifestEntry("tg", "Tajik INT4 Pack", listOf("tg"), "$HF_MODELS_BASE/tg.tzf.gz", 10, 36_742_394L),
            ModelManifestEntry("tk", "Turkmen INT4 Pack", listOf("tk"), "$HF_MODELS_BASE/tk.tzf.gz", 10, 36_778_359L),
            ModelManifestEntry("mn", "Mongolian INT4 Pack", listOf("mn"), "$HF_MODELS_BASE/mn.tzf.gz", 10, 36_715_471L),
            ModelManifestEntry("tt-ba", "Tatar / Bashkir INT4 Pack", listOf("tt", "ba"), "$HF_MODELS_BASE/tt-ba.tzf.gz", 10, 37_754_681L),
            ModelManifestEntry("ka-hy", "Georgian / Armenian INT4 Pack", listOf("ka", "hy"), "$HF_MODELS_BASE/ka-hy.tzf.gz", 10, 36_813_389L)
        )
        return resolveCompatibleEntries(raw, maxSupportedVersion)
    }

    suspend fun fetchRemoteCatalog(
        maxSupportedVersion: Int = TinyAsrNativeBridge.libraryVersion()
    ): Result<List<ModelManifestEntry>> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        for (attempt in 1..3) {
            val res = runCatching {
                val request = Request.Builder().url(MODELS_JSON_URL).build()
                okHttpClient.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "HTTP ${response.code} fetching models.json" }
                    val body = response.body?.string().orEmpty()
                    parseModelsJson(body, maxSupportedVersion)
                }
            }
            if (res.isSuccess) return@withContext res
            lastError = res.exceptionOrNull()
        }
        Result.failure(lastError ?: IllegalStateException("Failed fetching models.json"))
    }

    fun parseModelsJson(
        jsonString: String,
        maxSupportedVersion: Int = TinyAsrNativeBridge.libraryVersion()
    ): List<ModelManifestEntry> {
        val trimmed = jsonString.trim()
        if (trimmed.isEmpty()) return defaultCatalog(maxSupportedVersion)

        val element = runCatching { json.parseToJsonElement(trimmed) }.getOrNull()
            ?: return defaultCatalog(maxSupportedVersion)

        val array: JsonArray = when (element) {
            is JsonArray -> element
            is JsonObject -> {
                (element["models"] ?: element["packs"])?.jsonArray ?: JsonArray(emptyList())
            }
            else -> JsonArray(emptyList())
        }

        val knownSizes = defaultCatalog(Int.MAX_VALUE).associate {
            it.downloadUrl.substringAfterLast('/') to it.approxSizeBytes
        }

        val entries = mutableListOf<ModelManifestEntry>()
        for (item in array) {
            val obj = runCatching { item.jsonObject }.getOrNull() ?: continue
            val version = obj["version"]?.jsonPrimitive?.intOrNull ?: 10
            if (version > maxSupportedVersion) continue

            val modelUrlRaw = obj["model"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (modelUrlRaw.isEmpty()) continue
            val modelUrl = if (modelUrlRaw.startsWith("http://") || modelUrlRaw.startsWith("https://")) {
                modelUrlRaw
            } else {
                "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/${modelUrlRaw.trimStart('/')}"
            }

            val rawTokens = obj["languages"]?.jsonArray
                ?.mapNotNull { el -> el.jsonPrimitive.contentOrNull?.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList()

            val fileName = modelUrl.substringAfterLast('/')
            val helperRole = detectHelperRole(rawTokens, fileName)
            val langs = if (helperRole != null) {
                emptyList()
            } else {
                rawTokens.map(SupportedLanguages::normalizeCode)
                    .filter { it.isNotEmpty() }
                    .distinct()
            }

            val id = fileName
                .removeSuffix(".gz")
                .removeSuffix(".tzf")
                .removeSuffix(".onnx")
                .removeSuffix(".bin")
                .removeSuffix(".tpar")
                .ifBlank { langs.joinToString("-") }

            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: when {
                    helperRole != null -> helperRole.displayName
                    langs.isEmpty() -> fileName
                    else -> langs.joinToString(" / ") { SupportedLanguages.displayLabel(it) } + " INT4 Pack"
                }

            val approxSize = obj["size"]?.jsonPrimitive?.longOrNull
                ?: knownSizes[fileName]
                ?: if (helperRole != null) 2_000_000L else 35_000_000L

            entries.add(
                ModelManifestEntry(
                    id = id,
                    name = name,
                    languages = langs,
                    downloadUrl = modelUrl,
                    version = version,
                    approxSizeBytes = approxSize,
                    sha256 = obj["sha256"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    isHelper = helperRole != null,
                    helperRoleName = helperRole?.name
                )
            )
        }

        val resolved = resolveCompatibleEntries(entries, maxSupportedVersion)
        return resolved.ifEmpty { defaultCatalog(maxSupportedVersion) }
    }

    private fun detectHelperRole(rawTokens: List<String>, fileName: String): HelperModelRole? {
        val lowerTokens = rawTokens.map { it.lowercase() }
        val lowerName = fileName.lowercase()
        return when {
            "silero-vad" in lowerTokens || "silero_vad" in lowerName || lowerName.endsWith(".onnx.gz") || lowerName.endsWith(".onnx") ->
                HelperModelRole.SILERO_VAD
            "tinylid" in lowerTokens || "tinylid" in lowerName || lowerName.endsWith(".bin.gz") || lowerName.endsWith(".bin") ->
                HelperModelRole.TINYLID
            "tinypar" in lowerTokens || "tinypar" in lowerName || lowerName.endsWith(".tpar.gz") || lowerName.endsWith(".tpar") ->
                HelperModelRole.TINYPAR
            else -> null
        }
    }

    fun resolveCompatibleEntries(
        entries: List<ModelManifestEntry>,
        maxSupportedVersion: Int
    ): List<ModelManifestEntry> {
        val compatible = entries.filter { it.version <= maxSupportedVersion }
        val byKey = linkedMapOf<String, ModelManifestEntry>()
        for (entry in compatible) {
            val key = if (entry.isHelper) {
                "helper:${entry.helperRoleName ?: entry.id}"
            } else {
                entry.languages.sorted().joinToString(",").ifBlank { entry.id }
            }
            val existing = byKey[key]
            if (existing == null || entry.version > existing.version) {
                byKey[key] = entry
            }
        }
        return byKey.values.sortedWith(
            compareByDescending<ModelManifestEntry> { it.isHelper }
                .thenByDescending { it.languages.any { l -> l in SupportedLanguages.initialCoreCodes } }
                .thenBy { it.name }
        )
    }
}
