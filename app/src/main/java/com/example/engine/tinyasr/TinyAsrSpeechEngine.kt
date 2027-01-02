package com.example.engine.tinyasr

import com.example.core.engine.LanguageDetectionResult
import com.example.core.engine.RecognitionOutcome
import com.example.core.engine.SpeechRecognitionEngine
import com.example.core.model.EngineRuntimeState
import com.example.core.model.HelperModelRole
import com.example.core.model.PerformanceProfile
import com.example.core.model.SupportedLanguages
import com.example.core.model.TranscriptSegment
import com.example.models.ModelPackManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

class TinyAsrSpeechEngine(
    private val packManager: ModelPackManager
) : SpeechRecognitionEngine {

    override val engineId: String = "tinyasr_int4"
    override val displayName: String = "Telegram TinyASR ARM64 INT4"

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    private val _runtimeState = MutableStateFlow<EngineRuntimeState>(
        if (TinyAsrNativeBridge.isNativeAvailable()) {
            EngineRuntimeState.HelperModelsMissing(listOf(HelperModelRole.SILERO_VAD))
        } else {
            EngineRuntimeState.NativeLibraryMissing(TinyAsrNativeBridge.loadFailureReason())
        }
    )
    override val runtimeState: StateFlow<EngineRuntimeState> = _runtimeState.asStateFlow()

    private var loadedAsrKey: String = ""
    private var loadedModelsHandle: Long = 0L
    private var loadedLidKey: String = ""
    private var loadedLidHandle: Long = 0L

    override suspend fun refreshStatus(requiredInputLanguages: List<String>) {
        if (!TinyAsrNativeBridge.isNativeAvailable()) {
            _runtimeState.value = EngineRuntimeState.NativeLibraryMissing(
                TinyAsrNativeBridge.loadFailureReason()
            )
            return
        }

        val vadFile = packManager.getHelperFile(HelperModelRole.SILERO_VAD)
        val lidFile = packManager.getHelperFile(HelperModelRole.TINYLID)
        val missingHelpers = buildList {
            if (vadFile == null) add(HelperModelRole.SILERO_VAD)
            if (requiredInputLanguages.size > 1 && lidFile == null) {
                add(HelperModelRole.TINYLID)
            }
        }
        if (missingHelpers.isNotEmpty() && vadFile == null) {
            _runtimeState.value = EngineRuntimeState.HelperModelsMissing(missingHelpers)
            return
        }

        val normalizedInputs = requiredInputLanguages
            .map(SupportedLanguages::normalizeCode)
            .filter { it.isNotEmpty() }
            .distinct()
        val missingLangs = mutableListOf<String>()
        for (lang in normalizedInputs) {
            if (packManager.findSpeechPackForLanguage(lang) == null) {
                missingLangs.add(lang)
            }
        }
        if (missingLangs.isNotEmpty()) {
            _runtimeState.value = EngineRuntimeState.SpeechPacksMissing(missingLangs)
            return
        }

        if (missingHelpers.isNotEmpty()) {
            _runtimeState.value = EngineRuntimeState.HelperModelsMissing(missingHelpers)
            return
        }

        _runtimeState.value = EngineRuntimeState.Ready
    }

    override suspend fun detectLanguage(
        pcm16k: FloatArray,
        candidateLanguages: List<String>
    ): LanguageDetectionResult? = withContext(Dispatchers.IO) {
        if (!TinyAsrNativeBridge.isNativeAvailable() || pcm16k.isEmpty()) return@withContext null
        val normalized = candidateLanguages.map(SupportedLanguages::normalizeCode).filter { it.isNotEmpty() }.distinct()
        if (normalized.isEmpty()) return@withContext null
        if (normalized.size == 1) {
            return@withContext LanguageDetectionResult(normalized.first(), 1.0f, false)
        }

        mutex.withLock {
            val lidFile = packManager.getHelperFile(HelperModelRole.TINYLID) ?: return@withLock null
            val vadFile = packManager.getHelperFile(HelperModelRole.SILERO_VAD)
            val key = "${lidFile.absolutePath}|${vadFile?.absolutePath.orEmpty()}"
            if (loadedLidHandle == 0L || loadedLidKey != key) {
                if (loadedLidHandle != 0L) TinyAsrNativeBridge.freeLid(loadedLidHandle)
                loadedLidHandle = TinyAsrNativeBridge.loadLid(lidFile.absolutePath, vadFile?.absolutePath, 2)
                loadedLidKey = if (loadedLidHandle != 0L) key else ""
            }
            if (loadedLidHandle == 0L) return@withLock null

            val raw = TinyAsrNativeBridge.detectLanguage(
                loadedLidHandle,
                pcm16k,
                normalized.joinToString(",")
            )
            if (raw.isBlank()) {
                return@withLock LanguageDetectionResult(normalized.first(), 0.25f, true)
            }
            runCatching {
                val obj = json.parseToJsonElement(raw).jsonObject
                val code = SupportedLanguages.normalizeCode(
                    obj["code"]?.jsonPrimitive?.contentOrNull?.ifBlank { normalized.first() } ?: normalized.first()
                )
                val conf = obj["confidence"]?.jsonPrimitive?.floatOrNull ?: 0.5f
                LanguageDetectionResult(
                    languageCode = code,
                    confidence = conf,
                    isUncertain = conf < 0.55f
                )
            }.getOrNull()
        }
    }

    override suspend fun transcribeUtterance(
        pcm16k: FloatArray,
        candidateLanguages: List<String>,
        forcedLanguageCode: String?,
        startMs: Long,
        endMs: Long,
        profile: PerformanceProfile
    ): RecognitionOutcome = withContext(Dispatchers.IO) {
        if (!TinyAsrNativeBridge.isNativeAvailable()) {
            val msg = TinyAsrNativeBridge.loadFailureReason()
            _runtimeState.value = EngineRuntimeState.NativeLibraryMissing(msg)
            return@withContext RecognitionOutcome.Unavailable(_runtimeState.value, msg)
        }
        if (pcm16k.isEmpty()) {
            return@withContext RecognitionOutcome.Failure("Empty audio chunk")
        }

        val normalizedCandidates = candidateLanguages
            .map(SupportedLanguages::normalizeCode)
            .filter { it.isNotEmpty() }
            .distinct()
            .ifEmpty { listOf("en") }

        val detection = if (!forcedLanguageCode.isNullOrBlank()) {
            LanguageDetectionResult(SupportedLanguages.normalizeCode(forcedLanguageCode), 1.0f, false)
        } else {
            detectLanguage(pcm16k, normalizedCandidates)
                ?: LanguageDetectionResult(
                    languageCode = normalizedCandidates.first(),
                    confidence = if (normalizedCandidates.size == 1) 1.0f else 0.4f,
                    isUncertain = normalizedCandidates.size > 1
                )
        }

        mutex.withLock {
            val handlePair = ensureModelsHandleLocked(
                langCode = detection.languageCode,
                threads = profile.inferenceThreads
            ).getOrElse { err ->
                refreshStatus(normalizedCandidates)
                return@withLock RecognitionOutcome.Unavailable(
                    _runtimeState.value,
                    err.message ?: "Required TinyASR model missing"
                )
            }

            val modelsHandle = handlePair.first
            val exactLang = handlePair.second
            val fileHandle = TinyAsrNativeBridge.fileNew(
                handle = modelsHandle,
                lang = exactLang,
                beam = if (profile == PerformanceProfile.BATTERY_SAVER) 1 else 4
            )
            if (fileHandle == 0L) {
                val err = TinyAsrNativeBridge.lastError().ifBlank { "tinyasr_file_new failed" }
                return@withLock RecognitionOutcome.Failure(err)
            }

            try {
                val sb = StringBuilder()
                val step = 16_000
                var offset = 0
                while (offset < pcm16k.size) {
                    val end = minOf(offset + step, pcm16k.size)
                    TinyAsrNativeBridge.filePush(fileHandle, pcm16k.copyOfRange(offset, end))
                    drainFileChunks(fileHandle) { piece ->
                        if (sb.isNotEmpty() && !sb.endsWith("\n") && !sb.endsWith(" ")) {
                            sb.append(' ')
                        }
                        sb.append(piece.text)
                    }
                    offset = end
                }
                TinyAsrNativeBridge.fileFinish(fileHandle)
                drainFileChunks(fileHandle) { piece ->
                    if (sb.isNotEmpty() && !sb.endsWith("\n") && !sb.endsWith(" ")) {
                        sb.append(' ')
                    }
                    sb.append(piece.text)
                }

                RecognitionOutcome.Success(
                    text = sb.toString().trim(),
                    detectedLanguageCode = exactLang,
                    confidence = detection.confidence,
                    isLanguageUncertain = detection.isUncertain,
                    startMs = startMs,
                    endMs = endMs
                )
            } finally {
                TinyAsrNativeBridge.fileFree(fileHandle)
            }
        }
    }

    override suspend fun transcribeFile(
        pcm16k: FloatArray,
        candidateLanguages: List<String>,
        profile: PerformanceProfile,
        onProgress: (Float) -> Unit
    ): Result<List<TranscriptSegment>> = withContext(Dispatchers.IO) {
        if (!TinyAsrNativeBridge.isNativeAvailable()) {
            return@withContext Result.failure(
                IllegalStateException(TinyAsrNativeBridge.loadFailureReason())
            )
        }
        if (pcm16k.isEmpty()) return@withContext Result.success(emptyList())

        val normalizedCandidates = candidateLanguages
            .map(SupportedLanguages::normalizeCode)
            .filter { it.isNotEmpty() }
            .distinct()
            .ifEmpty { listOf("en") }

        val detection = detectLanguage(pcm16k, normalizedCandidates)
            ?: LanguageDetectionResult(
                languageCode = normalizedCandidates.first(),
                confidence = if (normalizedCandidates.size == 1) 1.0f else 0.4f,
                isUncertain = normalizedCandidates.size > 1
            )

        mutex.withLock {
            val handlePair = ensureModelsHandleLocked(
                langCode = detection.languageCode,
                threads = profile.inferenceThreads
            ).getOrElse { return@withLock Result.failure(it) }

            val modelsHandle = handlePair.first
            val exactLang = handlePair.second
            val fileHandle = TinyAsrNativeBridge.fileNew(
                handle = modelsHandle,
                lang = exactLang,
                beam = if (profile == PerformanceProfile.BATTERY_SAVER) 1 else 4
            )
            if (fileHandle == 0L) {
                return@withLock Result.failure(
                    IllegalStateException(TinyAsrNativeBridge.lastError().ifBlank { "tinyasr_file_new failed" })
                )
            }

            try {
                val results = mutableListOf<TranscriptSegment>()
                val step = 16_000
                var offset = 0
                while (offset < pcm16k.size) {
                    val end = minOf(offset + step, pcm16k.size)
                    TinyAsrNativeBridge.filePush(fileHandle, pcm16k.copyOfRange(offset, end))
                    drainFileChunks(fileHandle) { piece ->
                        results.add(
                            TranscriptSegment(
                                id = UUID.randomUUID().toString(),
                                startMs = piece.startMs,
                                endMs = piece.endMs,
                                detectedLanguageCode = exactLang,
                                languageConfidence = detection.confidence,
                                isLanguageUncertain = detection.isUncertain,
                                originalText = piece.text
                            )
                        )
                    }
                    offset = end
                    onProgress(offset.toFloat() / pcm16k.size.toFloat())
                }
                TinyAsrNativeBridge.fileFinish(fileHandle)
                drainFileChunks(fileHandle) { piece ->
                    results.add(
                        TranscriptSegment(
                            id = UUID.randomUUID().toString(),
                            startMs = piece.startMs,
                            endMs = piece.endMs,
                            detectedLanguageCode = exactLang,
                            languageConfidence = detection.confidence,
                            isLanguageUncertain = detection.isUncertain,
                            originalText = piece.text
                        )
                    )
                }
                onProgress(1f)
                Result.success(results)
            } finally {
                TinyAsrNativeBridge.fileFree(fileHandle)
            }
        }
    }

    private suspend fun ensureModelsHandleLocked(
        langCode: String,
        threads: Int
    ): Result<Pair<Long, String>> {
        val vadFile = packManager.getHelperFile(HelperModelRole.SILERO_VAD)
            ?: return Result.failure(
                IllegalStateException("Silero VAD (silero_vad.onnx) is missing. Download it in Model Manager.")
            )
        val pack = packManager.findSpeechPackForLanguage(langCode)
            ?: return Result.failure(
                IllegalStateException("No installed TinyASR pack covers '$langCode'. Download it in Model Manager.")
            )
        val paraFile = packManager.getHelperFile(HelperModelRole.TINYPAR)
        val key = "${pack.localFilePath}|${vadFile.absolutePath}|${paraFile?.absolutePath.orEmpty()}|$threads"

        if (loadedModelsHandle != 0L && loadedAsrKey == key) {
            val exact = resolvePackLangCode(loadedModelsHandle, langCode)
            return Result.success(loadedModelsHandle to exact)
        }

        if (loadedModelsHandle != 0L) {
            TinyAsrNativeBridge.freeModels(loadedModelsHandle)
            loadedModelsHandle = 0L
            loadedAsrKey = ""
        }

        val handle = TinyAsrNativeBridge.loadModels(
            asrPath = pack.localFilePath,
            vadPath = vadFile.absolutePath,
            paraPath = paraFile?.absolutePath,
            threads = threads
        )
        if (handle == 0L) {
            val err = TinyAsrNativeBridge.lastError().ifBlank { "tinyasr_load_file returned NULL" }
            return Result.failure(IllegalStateException("Failed loading ${pack.name}: $err"))
        }
        loadedModelsHandle = handle
        loadedAsrKey = key
        return Result.success(handle to resolvePackLangCode(handle, langCode))
    }

    private fun resolvePackLangCode(modelsHandle: Long, requested: String): String {
        val modelLangs = TinyAsrNativeBridge.modelLanguages(modelsHandle)
        if (modelLangs.isEmpty()) return SupportedLanguages.normalizeCode(requested)
        val normReq = SupportedLanguages.normalizeCode(requested)
        modelLangs.firstOrNull { it.equals(normReq, ignoreCase = true) }?.let { return it }
        val baseReq = SupportedLanguages.baseLanguageCode(normReq)
        modelLangs.firstOrNull { SupportedLanguages.baseLanguageCode(it) == baseReq }?.let { return it }
        return modelLangs.first()
    }

    private data class FilePiece(val text: String, val startMs: Long, val endMs: Long)

    private inline fun drainFileChunks(fileHandle: Long, onPiece: (FilePiece) -> Unit) {
        while (true) {
            val nextJson = TinyAsrNativeBridge.fileNext(fileHandle) ?: break
            val arr = runCatching { json.parseToJsonElement(nextJson).jsonArray }.getOrNull() ?: continue
            for (el in arr) {
                val obj = runCatching { el.jsonObject }.getOrNull() ?: continue
                val text = obj["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (text.isEmpty()) continue
                val startSec = obj["start"]?.jsonPrimitive?.floatOrNull ?: 0f
                val endSec = obj["end"]?.jsonPrimitive?.floatOrNull ?: (startSec + 0.5f)
                onPiece(
                    FilePiece(
                        text = text,
                        startMs = (startSec * 1000f).toLong().coerceAtLeast(0L),
                        endMs = (endSec * 1000f).toLong().coerceAtLeast(500L)
                    )
                )
            }
        }
    }

    override fun release() {
        if (loadedModelsHandle != 0L) {
            TinyAsrNativeBridge.freeModels(loadedModelsHandle)
            loadedModelsHandle = 0L
            loadedAsrKey = ""
        }
        if (loadedLidHandle != 0L) {
            TinyAsrNativeBridge.freeLid(loadedLidHandle)
            loadedLidHandle = 0L
            loadedLidKey = ""
        }
    }
}
