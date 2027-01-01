package com.example.engine.mlkit

import com.example.core.engine.TranslationEngine
import com.example.core.engine.TranslationModelInfo
import com.example.core.model.SupportedLanguages
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class MlKitTranslationEngine : TranslationEngine {
    override val engineId: String = "mlkit_on_device"
    override val displayName: String = "Google ML Kit On-Device Translation"

    private val modelManager: RemoteModelManager by lazy { RemoteModelManager.getInstance() }

    override val supportedLanguageCodes: List<String> by lazy {
        val raw = runCatching { TranslateLanguage.getAllLanguages().toList() }
            .getOrElse { SupportedLanguages.all.map { it.code } }
        raw.map(SupportedLanguages::normalizeCode)
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedWith(
                compareByDescending<String> { it in SupportedLanguages.initialCoreCodes }
                    .thenBy { SupportedLanguages.displayLabel(it) }
            )
    }

    private val _modelStates = MutableStateFlow(
        supportedLanguageCodes.associateWith { code ->
            val spec = SupportedLanguages.specForCode(code)
            TranslationModelInfo(
                languageCode = code,
                displayName = spec.displayName,
                nativeName = spec.nativeName,
                isDownloaded = false
            )
        }
    )
    override val modelStates: StateFlow<Map<String, TranslationModelInfo>> = _modelStates.asStateFlow()

    override suspend fun refreshDownloadedModels() {
        withContext(Dispatchers.IO) {
            runCatching {
                val downloaded = modelManager.getDownloadedModels(TranslateRemoteModel::class.java).awaitResult()
                val downloadedTags = downloaded.map { SupportedLanguages.normalizeCode(it.language) }.toSet()
                _modelStates.update { current ->
                    current.mapValues { (code, info) ->
                        info.copy(
                            isDownloaded = code in downloadedTags,
                            lastError = if (code in downloadedTags) null else info.lastError
                        )
                    }
                }
            }
        }
    }

    override suspend fun isModelDownloaded(languageCode: String): Boolean {
        val norm = SupportedLanguages.normalizeCode(languageCode)
        val tag = toMlKitLanguage(norm) ?: return false
        val downloaded = runCatching {
            val model = TranslateRemoteModel.Builder(tag).build()
            modelManager.isModelDownloaded(model).awaitResult()
        }.getOrDefault(false)
        _modelStates.update { current ->
            val existing = current[norm] ?: return@update current
            if (existing.isDownloaded == downloaded) current
            else current + (norm to existing.copy(isDownloaded = downloaded))
        }
        return downloaded
    }

    override suspend fun downloadModel(languageCode: String, requireWifi: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            val norm = SupportedLanguages.normalizeCode(languageCode)
            val tag = toMlKitLanguage(norm)
                ?: return@withContext Result.failure(IllegalArgumentException("Unsupported ML Kit language: $languageCode"))
            val spec = SupportedLanguages.specForCode(norm)

            _modelStates.update { current ->
                current + (norm to (current[norm] ?: TranslationModelInfo(
                    languageCode = norm,
                    displayName = spec.displayName,
                    nativeName = spec.nativeName,
                    isDownloaded = false
                )).copy(isDownloading = true, lastError = null))
            }

            var lastErr: Throwable? = null
            val delays = listOf(0L, 600L)
            for (waitMs in delays) {
                if (waitMs > 0L) delay(waitMs)
                val attemptResult = runCatching {
                    val model = TranslateRemoteModel.Builder(tag).build()
                    val conditions = DownloadConditions.Builder().apply {
                        if (requireWifi) requireWifi()
                    }.build()
                    modelManager.download(model, conditions).awaitResult()
                    Unit
                }
                if (attemptResult.isSuccess) {
                    _modelStates.update { current ->
                        val existing = current[norm] ?: TranslationModelInfo(norm, spec.displayName, false, nativeName = spec.nativeName)
                        current + (norm to existing.copy(isDownloading = false, isDownloaded = true, lastError = null))
                    }
                    return@withContext Result.success(Unit)
                }
                lastErr = attemptResult.exceptionOrNull()
            }

            val errMsg = lastErr?.message ?: "ML Kit model download failed for ${spec.displayName}"
            _modelStates.update { current ->
                val existing = current[norm] ?: TranslationModelInfo(norm, spec.displayName, false, nativeName = spec.nativeName)
                current + (norm to existing.copy(isDownloading = false, lastError = errMsg))
            }
            Result.failure(lastErr ?: IllegalStateException(errMsg))
        }

    override suspend fun deleteModel(languageCode: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val norm = SupportedLanguages.normalizeCode(languageCode)
            val tag = toMlKitLanguage(norm)
                ?: return@withContext Result.failure(IllegalArgumentException("Unsupported ML Kit language: $languageCode"))
            runCatching {
                val model = TranslateRemoteModel.Builder(tag).build()
                modelManager.deleteDownloadedModel(model).awaitResult()
                _modelStates.update { current ->
                    current.toMutableMap().apply {
                        this[norm]?.let { this[norm] = it.copy(isDownloaded = false, lastError = null) }
                    }
                }
            }
        }

    override suspend fun translate(
        text: String,
        sourceLanguageCode: String,
        targetLanguageCode: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return@withContext Result.success("")
        val normSrc = SupportedLanguages.normalizeCode(sourceLanguageCode)
        val normDst = SupportedLanguages.normalizeCode(targetLanguageCode)
        if (normSrc == normDst) return@withContext Result.success(cleanText)

        val srcTag = toMlKitLanguage(normSrc)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported ML Kit source language: $normSrc"))
        val dstTag = toMlKitLanguage(normDst)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported ML Kit target language: $normDst"))

        // Explicitly check & download missing source/target models with live status updates
        if (!isModelDownloaded(normSrc)) {
            val dlSrc = downloadModel(normSrc)
            if (dlSrc.isFailure) return@withContext Result.failure(dlSrc.exceptionOrNull()!!)
        }
        if (!isModelDownloaded(normDst)) {
            val dlDst = downloadModel(normDst)
            if (dlDst.isFailure) return@withContext Result.failure(dlDst.exceptionOrNull()!!)
        }

        runCatching {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(srcTag)
                .setTargetLanguage(dstTag)
                .build()
            val translator = Translation.getClient(options)
            try {
                translator.downloadModelIfNeeded().awaitResult()
                translator.translate(cleanText).awaitResult()
            } finally {
                translator.close()
            }
        }
    }

    private fun toMlKitLanguage(code: String): String? {
        val norm = SupportedLanguages.normalizeCode(code)
        return TranslateLanguage.fromLanguageTag(norm)
    }

    private suspend fun <T> Task<T>.awaitResult(): T =
        suspendCancellableCoroutine { cont ->
            addOnSuccessListener { res ->
                if (cont.isActive) cont.resume(res)
            }
            addOnFailureListener { exc ->
                if (cont.isActive) cont.resumeWithException(exc)
            }
        }
}
