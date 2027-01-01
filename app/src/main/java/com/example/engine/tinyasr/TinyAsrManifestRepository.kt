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
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        const val MODELS_JSON_URL =
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models.json"
        private const val HF_BASE =
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main"
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun defaultCatalog(maxSupportedVersion: Int = TinyAsrNativeBridge.libraryVersion()): List<ModelManifestEntry> {
        val raw = listOf(
            ModelManifestEntry(
                id = "helper_silero_vad",
                name = "Silero VAD (Voice Activity)",
                languages = emptyList(),
                downloadUrl = "$HF_BASE/silero_vad.onnx.gz",
                version = 10,
                approxSizeBytes = 2_100_000L,
                isHelper = true,
                helperRoleName = HelperModelRole.SILERO_VAD.name
            ),
            ModelManifestEntry(
                id = "helper_tinylid",
                name = "TinyLID (Language Identifier)",
                languages = emptyList(),
                downloadUrl = "$HF_BASE/tinylid.bin.gz",
                version = 10,
                approxSizeBytes = 4_200_000L,
                isHelper = true,
                helperRoleName = HelperModelRole.TINYLID.name
            ),
            ModelManifestEntry(
                id = "helper_tinypar",
                name = "TinyPAR (Paragraph Formatter)",
                languages = emptyList(),
                downloadUrl = "$HF_BASE/tinypar.tpar.gz",
                version = 10,
                approxSizeBytes = 720_000L,
                isHelper = true,
                helperRoleName = HelperModelRole.TINYPAR.name
            ),
            ModelManifestEntry(
                id = "en",
                name = "English INT4 Pack",
                languages = listOf("en"),
                downloadUrl = "$HF_BASE/models/en.tzf.gz",
                version = 10,
                approxSizeBytes = 34_000_000L
            ),
            ModelManifestEntry(
                id = "hi-mr-ur",
                name = "Hindi / Marathi / Urdu INT4 Pack",
                languages = listOf("hi", "mr", "ur"),
                downloadUrl = "$HF_BASE/models/hi-mr-ur.tzf.gz",
                version = 10,
                approxSizeBytes = 36_500_000L
            ),
            ModelManifestEntry(
                id = "bn",
                name = "Bengali INT4 Pack",
                languages = listOf("bn"),
                downloadUrl = "$HF_BASE/models/bn.tzf.gz",
                version = 10,
                approxSizeBytes = 33_500_000L
            ),
            ModelManifestEntry(
                id = "ja",
                name = "Japanese INT4 Pack",
                languages = listOf("ja"),
                downloadUrl = "$HF_BASE/models/ja.tzf.gz",
                version = 10,
                approxSizeBytes = 35_000_000L
            ),
            ModelManifestEntry(
                id = "zh",
                name = "Chinese INT4 Pack",
                languages = listOf("zh"),
                downloadUrl = "$HF_BASE/models/zh.tzf.gz",
                version = 10,
                approxSizeBytes = 36_000_000L
            ),
            ModelManifestEntry(
                id = "en-es-it-pt",
                name = "Spanish / Italian / Portuguese (+EN) Pack",
                languages = listOf("es", "it", "pt"),
                downloadUrl = "$HF_BASE/models/en-es-it-pt.tzf.gz",
                version = 10,
                approxSizeBytes = 37_000_000L
            ),
            ModelManifestEntry(
                id = "fr",
                name = "French INT4 Pack",
                languages = listOf("fr"),
                downloadUrl = "$HF_BASE/models/fr.tzf.gz",
                version = 10,
                approxSizeBytes = 33_000_000L
            ),
            ModelManifestEntry(
                id = "de",
                name = "German INT4 Pack",
                languages = listOf("de"),
                downloadUrl = "$HF_BASE/models/de.tzf.gz",
                version = 10,
                approxSizeBytes = 33_000_000L
            ),
            ModelManifestEntry(
                id = "ar",
                name = "Arabic INT4 Pack",
                languages = listOf("ar"),
                downloadUrl = "$HF_BASE/models/ar.tzf.gz",
                version = 10,
                approxSizeBytes = 34_000_000L
            ),
            ModelManifestEntry(
                id = "ko",
                name = "Korean INT4 Pack",
                languages = listOf("ko"),
                downloadUrl = "$HF_BASE/models/ko.tzf.gz",
                version = 10,
                approxSizeBytes = 34_000_000L
            ),
            ModelManifestEntry(
                id = "en-ru-uk",
                name = "Russian / Ukrainian (+EN) Pack",
                languages = listOf("ru", "uk"),
                downloadUrl = "$HF_BASE/models/en-ru-uk.tzf.gz",
                version = 10,
                approxSizeBytes = 36_000_000L
            ),
            ModelManifestEntry(
                id = "ta-te",
                name = "Tamil / Telugu INT4 Pack",
                languages = listOf("ta", "te"),
                downloadUrl = "$HF_BASE/models/ta-te.tzf.gz",
                version = 10,
                approxSizeBytes = 35_000_000L
            ),
            ModelManifestEntry("tr", "Turkish INT4 Pack", listOf("tr"), "$HF_BASE/models/tr.tzf.gz", 10, 34_000_000L),
            ModelManifestEntry("vi", "Vietnamese INT4 Pack", listOf("vi"), "$HF_BASE/models/vi.tzf.gz", 10, 34_000_000L),
            ModelManifestEntry("id-ms", "Indonesian / Malay INT4 Pack", listOf("id", "ms"), "$HF_BASE/models/id-ms.tzf.gz", 10, 35_000_000L),
            ModelManifestEntry("th", "Thai INT4 Pack", listOf("th"), "$HF_BASE/models/th.tzf.gz", 10, 34_000_000L),
            ModelManifestEntry("fa", "Persian INT4 Pack", listOf("fa"), "$HF_BASE/models/fa.tzf.gz", 10, 34_000_000L),
            ModelManifestEntry("nl", "Dutch INT4 Pack", listOf("nl"), "$HF_BASE/models/nl.tzf.gz", 10, 33_000_000L),
            ModelManifestEntry("pl", "Polish INT4 Pack", listOf("pl"), "$HF_BASE/models/pl.tzf.gz", 10, 33_000_000L),
            ModelManifestEntry("ro", "Romanian INT4 Pack", listOf("ro"), "$HF_BASE/models/ro.tzf.gz", 10, 33_000_000L),
            ModelManifestEntry("cs-sk", "Czech / Slovak INT4 Pack", listOf("cs", "sk"), "$HF_BASE/models/cs-sk.tzf.gz", 10, 35_000_000L),
            ModelManifestEntry("sv-da-no", "Swedish / Danish / Norwegian Pack", listOf("sv", "da", "no"), "$HF_BASE/models/sv-da-no.tzf.gz", 10, 36_000_000L),
            ModelManifestEntry("fi", "Finnish INT4 Pack", listOf("fi"), "$HF_BASE/models/fi.tzf.gz", 10, 33_000_000L),
            ModelManifestEntry("el", "Greek INT4 Pack", listOf("el"), "$HF_BASE/models/el.tzf.gz", 10, 33_000_000L),
            ModelManifestEntry("he", "Hebrew INT4 Pack", listOf("he"), "$HF_BASE/models/he.tzf.gz", 10, 33_000_000L),
            ModelManifestEntry("hu", "Hungarian INT4 Pack", listOf("hu"), "$HF_BASE/models/hu.tzf.gz", 10, 33_000_000L),
            ModelManifestEntry("gu-kn", "Gujarati / Kannada INT4 Pack", listOf("gu", "kn"), "$HF_BASE/models/gu-kn.tzf.gz", 10, 35_000_000L),
            ModelManifestEntry("sw", "Swahili INT4 Pack", listOf("sw"), "$HF_BASE/models/sw.tzf.gz", 10, 33_000_000L),
            ModelManifestEntry("tl", "Tagalog / Filipino INT4 Pack", listOf("tl"), "$HF_BASE/models/tl.tzf.gz", 10, 33_000_000L)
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

        val entries = mutableListOf<ModelManifestEntry>()
        for (item in array) {
            val obj = runCatching { item.jsonObject }.getOrNull() ?: continue
            val version = obj["version"]?.jsonPrimitive?.intOrNull ?: 10
            if (version > maxSupportedVersion) continue

            val modelUrlRaw = obj["model"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (modelUrlRaw.isEmpty()) continue
            val modelUrl = if (modelUrlRaw.startsWith("http")) {
                modelUrlRaw
            } else {
                "$HF_BASE/${modelUrlRaw.trimStart('/')}"
            }

            val langs = obj["languages"]?.jsonArray
                ?.mapNotNull { el ->
                    el.jsonPrimitive.contentOrNull?.let(SupportedLanguages::normalizeCode)
                }
                ?.filter { it.isNotEmpty() }
                ?.distinct()
                ?: emptyList()

            val fileName = modelUrl.substringAfterLast('/')
            val id = fileName
                .removeSuffix(".tzf.gz")
                .removeSuffix(".tzf")
                .removeSuffix(".gz")
                .ifBlank { langs.joinToString("-") }
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: if (langs.isEmpty()) fileName
                else langs.joinToString(" / ") { SupportedLanguages.displayLabel(it) } + " INT4 Pack"

            entries.add(
                ModelManifestEntry(
                    id = id,
                    name = name,
                    languages = langs,
                    downloadUrl = modelUrl,
                    version = version,
                    approxSizeBytes = obj["size"]?.jsonPrimitive?.longOrNull ?: 34_000_000L,
                    sha256 = obj["sha256"]?.jsonPrimitive?.contentOrNull.orEmpty()
                )
            )
        }

        val helpers = defaultCatalog(maxSupportedVersion).filter { it.isHelper }
        val resolvedModels = resolveCompatibleEntries(entries, maxSupportedVersion)
        return (helpers + resolvedModels).ifEmpty { defaultCatalog(maxSupportedVersion) }
    }

    fun resolveCompatibleEntries(
        entries: List<ModelManifestEntry>,
        maxSupportedVersion: Int
    ): List<ModelManifestEntry> {
        val compatible = entries.filter { it.version <= maxSupportedVersion }
        val byKey = linkedMapOf<String, ModelManifestEntry>()
        for (entry in compatible) {
            val key = if (entry.isHelper) entry.id else entry.languages.sorted().joinToString(",").ifBlank { entry.id }
            val existing = byKey[key]
            if (existing == null || entry.version > existing.version) {
                byKey[key] = entry
            }
        }
        return byKey.values.toList()
    }
}
