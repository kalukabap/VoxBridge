package com.example.engine.tinyasr

import com.example.core.engine.LanguageDetectionResult
import com.example.core.engine.RecognitionOutcome
import com.example.core.engine.SpeechRecognitionEngine
import com.example.core.model.EngineRuntimeState
import com.example.core.model.HelperModelRole
import com.example.core.model.InstalledModelPack
import com.example.core.model.PerformanceProfile
import com.example.core.model.SupportedLanguages
import com.example.core.model.TranscriptSegment
import com.example.data.local.InstalledPackDao
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * TinyASR offline speech recognition engine backed by native ARM64 JNI calls,
 * TinyLID language identification, Silero VAD, and sentence-level pause segmentation.
 *
 * Strictly honest: if libtinyasr_jni.so or required .tzf / helper models are missing,
 * returns EngineRuntimeState / RecognitionOutcome.Unavailable without fabricating transcripts.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TinyAsrSpeechEngine(
    private val installedPackDao: InstalledPackDao,
    private val inferenceDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)
) : SpeechRecognitionEngine {

    companion object {
        private const val UNCERTAINTY_THRESHOLD = 0.65f
        private const val SAMPLE_RATE = 16_000
    }

    override val engineId: String = "tinyasr_int4"
    override val displayName: String = "Telegram TinyASR INT4 (Offline)"

    private val _runtimeState = MutableStateFlow<EngineRuntimeState>(
        if (TinyAsrNativeBridge.isNativeLoaded) {
            EngineRuntimeState.HelperModelsMissing(listOf(HelperModelRole.SILERO_VAD, HelperModelRole.TINYLID))
        } else {
            EngineRuntimeState.NativeLibraryMissing(
                "libtinyasr_jni.so is not bundled yet. Build ARM64 TinyASR via native/build_tinyasr_android.sh."
            )
        }
    )
    override val runtimeState: StateFlow<EngineRuntimeState> = _runtimeState.asStateFlow()

    private val loadedPackHandles = ConcurrentHashMap<String, Long>()
    private var loadedLidHandle: Long = 0L

    override suspend fun refreshStatus(requiredInputLanguages: List<String>) {
        if (!TinyAsrNativeBridge.isNativeLoaded) {
            _runtimeState.value = EngineRuntimeState.NativeLibraryMissing(
                "ARM64 native library libtinyasr_jni.so not compiled into APK yet. See Native Setup Guide."
            )
            return
        }

        val packs = installedPackDao.getAllPacksOnce().map { it.toDomain() }.filter { it.isValid && File(it.localFilePath).exists() }
        val missingHelpers = buildList {
            if (packs.none { it.helperRole == HelperModelRole.SILERO_VAD }) add(HelperModelRole.SILERO_VAD)
            if (requiredInputLanguages.size > 1 && packs.none { it.helperRole == HelperModelRole.TINYLID }) {
                add(HelperModelRole.TINYLID)
            }
        }
        if (missingHelpers.isNotEmpty()) {
            _runtimeState.value = EngineRuntimeState.HelperModelsMissing(missingHelpers)
            return
        }

        val coveredLangs = packs.filter { !it.isHelper }.flatMap { it.languages }.toSet()
        val missingLangs = requiredInputLanguages
            .map { SupportedLanguages.normalizeCode(it) }
            .filter { it !in coveredLangs }

        _runtimeState.value = if (missingLangs.isNotEmpty()) {
            EngineRuntimeState.SpeechPacksMissing(missingLangs)
        } else {
            EngineRuntimeState.Ready
        }
    }

    override suspend fun detectLanguage(
        pcm16k: FloatArray,
        candidateLanguages: List<String>
    ): LanguageDetectionResult? = withContext(inferenceDispatcher) {
        val candidates = candidateLanguages.map { SupportedLanguages.normalizeCode(it) }.distinct()
        if (candidates.size == 1) {
            return@withContext LanguageDetectionResult(candidates.first(), 1.0f, isUncertain = false)
        }
        if (!TinyAsrNativeBridge.isNativeLoaded || pcm16k.isEmpty()) return@withContext null

        val packs = installedPackDao.getAllPacksOnce().map { it.toDomain() }.filter { it.isValid }
        val lidPack = packs.firstOrNull { it.helperRole == HelperModelRole.TINYLID } ?: return@withContext null

        if (loadedLidHandle == 0L) {
            loadedLidHandle = TinyAsrNativeBridge.nativeLoadLid(lidPack.localFilePath)
        }
        if (loadedLidHandle == 0L) return@withContext null

        val rawJson = TinyAsrNativeBridge.nativeDetectLanguage(
            loadedLidHandle,
            pcm16k,
            candidates.joinToString(",")
        ) ?: return@withContext null

        runCatching {
            val obj = Json.parseToJsonElement(rawJson).jsonObject
            val langRaw = obj["lang"]?.jsonPrimitive?.contentOrNull ?: candidates.first()
            val lang = SupportedLanguages.normalizeCode(langRaw)
            val conf = obj["confidence"]?.jsonPrimitive?.floatOrNull ?: 0f
            LanguageDetectionResult(
                languageCode = lang,
                confidence = conf,
                isUncertain = conf < UNCERTAINTY_THRESHOLD
            )
        }.getOrNull()
    }

    override suspend fun transcribeUtterance(
        pcm16k: FloatArray,
        candidateLanguages: List<String>,
        forcedLanguageCode: String?,
        startMs: Long,
        endMs: Long,
        profile: PerformanceProfile
    ): RecognitionOutcome = withContext(inferenceDispatcher) {
        if (!TinyAsrNativeBridge.isNativeLoaded) {
            val msg = "Native TinyASR runtime (libtinyasr_jni.so) is not bundled in this build."
            _runtimeState.value = EngineRuntimeState.NativeLibraryMissing(msg)
            return@withContext RecognitionOutcome.Unavailable(_runtimeState.value, msg)
        }

        val packs = installedPackDao.getAllPacksOnce()
            .map { it.toDomain() }
            .filter { it.isValid && File(it.localFilePath).exists() }

        val vadPack = packs.firstOrNull { it.helperRole == HelperModelRole.SILERO_VAD }
        if (vadPack == null) {
            val state = EngineRuntimeState.HelperModelsMissing(listOf(HelperModelRole.SILERO_VAD))
            _runtimeState.value = state
            return@withContext RecognitionOutcome.Unavailable(state, "Missing Silero VAD helper model.")
        }

        val parPack = packs.firstOrNull { it.helperRole == HelperModelRole.TINYPAR }

        val detection = if (forcedLanguageCode != null) {
            LanguageDetectionResult(SupportedLanguages.normalizeCode(forcedLanguageCode), 1.0f, false)
        } else {
            detectLanguage(pcm16k, candidateLanguages)
                ?: LanguageDetectionResult(
                    languageCode = SupportedLanguages.normalizeCode(candidateLanguages.firstOrNull() ?: "en"),
                    confidence = 0.4f,
                    isUncertain = true
                )
        }

        val speechPack = findPackForLanguage(packs, detection.languageCode)
        if (speechPack == null) {
            val state = EngineRuntimeState.SpeechPacksMissing(listOf(detection.languageCode))
            _runtimeState.value = state
            return@withContext RecognitionOutcome.Unavailable(
                state,
                "No installed .tzf pack covers '${SupportedLanguages.displayLabel(detection.languageCode)}'."
            )
        }

        val modelHandle = getOrLoadModelHandle(speechPack, vadPack, parPack)
        if (modelHandle == 0L) {
            return@withContext RecognitionOutcome.Failure("Failed loading ${speechPack.name} into native TinyASR.")
        }

        val sessionHandle = TinyAsrNativeBridge.nativeCreateSession(
            modelHandle,
            detection.languageCode,
            profile.inferenceThreads
        )
        if (sessionHandle == 0L) {
            return@withContext RecognitionOutcome.Failure(
                "Could not open TinyASR session for '${detection.languageCode}'."
            )
        }

        try {
            val chunkSize = SAMPLE_RATE / 2 // 500 ms chunks
            val transcriptParts = StringBuilder()
            var offset = 0
            while (offset < pcm16k.size) {
                val count = min(chunkSize, pcm16k.size - offset)
                val slice = pcm16k.copyOfRange(offset, offset + count)
                val json = TinyAsrNativeBridge.nativePushSessionPcm(sessionHandle, slice)
                extractTextFromTinyAsrEvents(json)?.let { if (it.isNotBlank()) transcriptParts.append(it).append(' ') }
                offset += count
            }
            val finalJson = TinyAsrNativeBridge.nativeFinishSession(sessionHandle)
            val finalText = extractTextFromTinyAsrEvents(finalJson)
                ?: transcriptParts.toString().trim()

            RecognitionOutcome.Success(
                text = finalText.trim(),
                detectedLanguageCode = detection.languageCode,
                confidence = detection.confidence,
                isLanguageUncertain = detection.isUncertain,
                startMs = startMs,
                endMs = endMs
            )
        } finally {
            TinyAsrNativeBridge.nativeFreeSession(sessionHandle)
        }
    }

    override suspend fun transcribeFile(
        pcm16k: FloatArray,
        candidateLanguages: List<String>,
        profile: PerformanceProfile,
        onProgress: (Float) -> Unit
    ): Result<List<TranscriptSegment>> = withContext(inferenceDispatcher) {
        if (!TinyAsrNativeBridge.isNativeLoaded) {
            return@withContext Result.failure(
                IllegalStateException("Native TinyASR runtime (libtinyasr_jni.so) is not bundled yet. Open Native Setup Guide to compile ARM64 JNI.")
            )
        }
        val packs = installedPackDao.getAllPacksOnce()
            .map { it.toDomain() }
            .filter { it.isValid && File(it.localFilePath).exists() }
        val vadPack = packs.firstOrNull { it.helperRole == HelperModelRole.SILERO_VAD }
            ?: return@withContext Result.failure(IllegalStateException("Missing silero_vad.onnx helper model."))

        // Sentence-level segmentation over energy pauses so multi-language files segment cleanly
        val windows = segmentAudioByPause(pcm16k, profile.vadSilenceMs)
        val results = mutableListOf<TranscriptSegment>()
        if (windows.isEmpty()) return@withContext Result.success(emptyList())

        windows.forEachIndexed { index, (startSample, endSample) ->
            val slice = pcm16k.copyOfRange(startSample, endSample)
            val startMs = (startSample * 1000L) / SAMPLE_RATE
            val endMs = (endSample * 1000L) / SAMPLE_RATE

            val detection = detectLanguage(slice, candidateLanguages)
                ?: LanguageDetectionResult(
                    SupportedLanguages.normalizeCode(candidateLanguages.firstOrNull() ?: "en"),
                    0.45f,
                    true
                )
            val pack = findPackForLanguage(packs, detection.languageCode)
                ?: return@withContext Result.failure(
                    IllegalStateException("Missing .tzf pack for ${SupportedLanguages.displayLabel(detection.languageCode)}")
                )
            val modelHandle = getOrLoadModelHandle(pack, vadPack, null)
            if (modelHandle == 0L) {
                return@withContext Result.failure(IllegalStateException("Failed loading ${pack.name}"))
            }

            val fileHandle = TinyAsrNativeBridge.nativeCreateFileSession(
                modelHandle,
                detection.languageCode,
                profile.inferenceThreads
            )
            if (fileHandle == 0L) {
                return@withContext Result.failure(IllegalStateException("Failed creating file session for ${detection.languageCode}"))
            }
            try {
                TinyAsrNativeBridge.nativePushFilePcm(fileHandle, slice)
                val segJson = TinyAsrNativeBridge.nativeNextFileSegment(fileHandle)
                val finJson = TinyAsrNativeBridge.nativeFinishFileSession(fileHandle)
                val text = extractTextFromTinyAsrEvents(finJson)
                    ?: extractTextFromTinyAsrEvents(segJson)
                    ?: ""
                if (text.isNotBlank()) {
                    results.add(
                        TranscriptSegment(
                            id = UUID.randomUUID().toString(),
                            startMs = startMs,
                            endMs = endMs,
                            detectedLanguageCode = detection.languageCode,
                            languageConfidence = detection.confidence,
                            isLanguageUncertain = detection.isUncertain,
                            originalText = text.trim()
                        )
                    )
                }
            } finally {
                TinyAsrNativeBridge.nativeFreeFileSession(fileHandle)
            }
            onProgress((index + 1).toFloat() / windows.size.toFloat())
        }
        Result.success(results)
    }

    private fun getOrLoadModelHandle(
        speechPack: InstalledModelPack,
        vadPack: InstalledModelPack,
        parPack: InstalledModelPack?
    ): Long {
        val existing = loadedPackHandles[speechPack.packId]
        if (existing != null && existing != 0L) return existing
        val handle = TinyAsrNativeBridge.nativeLoadModels(
            asrPath = speechPack.localFilePath,
            vadPath = vadPack.localFilePath,
            parPath = parPack?.localFilePath
        )
        if (handle != 0L) {
            loadedPackHandles[speechPack.packId] = handle
        }
        return handle
    }

    private fun findPackForLanguage(packs: List<InstalledModelPack>, langCode: String): InstalledModelPack? {
        val norm = SupportedLanguages.normalizeCode(langCode)
        return packs.firstOrNull { !it.isHelper && norm in it.languages }
    }

    private fun extractTextFromTinyAsrEvents(jsonStr: String?): String? {
        if (jsonStr.isNullOrBlank()) return null
        val trimmed = jsonStr.trim()
        return runCatching {
            val el = Json.parseToJsonElement(trimmed)
            when (el) {
                is JsonArray -> el.mapNotNull { item ->
                    (item as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                }.joinToString(" ").trim()
                is JsonObject -> el["text"]?.jsonPrimitive?.contentOrNull?.trim()
                else -> trimmed
            }
        }.getOrElse { trimmed }
    }

    private fun segmentAudioByPause(pcm: FloatArray, silenceMs: Long): List<Pair<Int, Int>> {
        if (pcm.isEmpty()) return emptyList()
        val windowSamples = SAMPLE_RATE / 10 // 100 ms
        val silenceWindowsNeeded = (silenceMs / 100L).toInt().coerceAtLeast(3)
        val segments = mutableListOf<Pair<Int, Int>>()
        var segStart = -1
        var silentCount = 0

        var i = 0
        while (i < pcm.size) {
            val end = min(pcm.size, i + windowSamples)
            var sum = 0.0
            for (k in i until end) {
                sum += pcm[k] * pcm[k]
            }
            val rms = kotlin.math.sqrt(sum / (end - i).coerceAtLeast(1))
            if (rms >= 0.015) {
                if (segStart < 0) segStart = i
                silentCount = 0
            } else if (segStart >= 0) {
                silentCount++
                if (silentCount >= silenceWindowsNeeded) {
                    if (i - segStart >= SAMPLE_RATE / 3) {
                        segments.add(segStart to i)
                    }
                    segStart = -1
                    silentCount = 0
                }
            }
            i += windowSamples
        }
        if (segStart >= 0 && pcm.size - segStart >= SAMPLE_RATE / 4) {
            segments.add(segStart to pcm.size)
        }
        if (segments.isEmpty() && pcm.size >= SAMPLE_RATE / 4) {
            segments.add(0 to pcm.size)
        }
        return segments
    }

    override fun release() {
        loadedPackHandles.values.forEach { handle ->
            if (handle != 0L && TinyAsrNativeBridge.isNativeLoaded) {
                TinyAsrNativeBridge.nativeFreeModels(handle)
            }
        }
        loadedPackHandles.clear()
        if (loadedLidHandle != 0L && TinyAsrNativeBridge.isNativeLoaded) {
            TinyAsrNativeBridge.nativeFreeLid(loadedLidHandle)
            loadedLidHandle = 0L
        }
    }
}
