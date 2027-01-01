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

    private val _modelStates = MutableStateFlow<Map<String, TranslationModelInfo>>(
        SupportedLanguages.all.associate { spec ->
            spec.code to TranslationModelInfo(
                languageCode = spec.code,
                displayName = spec.displayName,
                isDownloaded = false
            )
        }
    )
    override val modelStates: StateFlow<Map<String, TranslationModelInfo>> = _modelStates.asStateFlow()

    override suspend fun refreshDownloadedModels() {
        withContext(Dispatchers.IO) {
            runCatching {
                val downloaded = modelManager.getDownloadedModels(TranslateRemoteModel::class.java).awaitResult()
                val downloadedTags = downloaded.map { it.language }.toSet()
                _modelStates.update { current ->
                    current.mapValues { (code, info) ->
                        val tag = toMlKitLanguage(code)
                        info.copy(isDownloaded = tag != null && tag in downloadedTags)
                    }
                }
            }
        }
    }

    override suspend fun isModelDownloaded(languageCode: String): Boolean {
        val tag = toMlKitLanguage(languageCode) ?: return false
        return runCatching {
            val model = TranslateRemoteModel.Builder(tag).build()
            modelManager.isModelDownloaded(model).awaitResult()
        }.getOrDefault(false)
    }

    override suspend fun downloadModel(languageCode: String, requireWifi: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            val tag = toMlKitLanguage(languageCode)
                ?: return@withContext Result.failure(IllegalArgumentException("Unsupported ML Kit language: $languageCode"))
            _modelStates.update { current ->
                current.toMutableMap().apply {
                    val existing = this[languageCode] ?: TranslationModelInfo(
                        languageCode, SupportedLanguages.displayLabel(languageCode), false
                    )
                    this[languageCode] = existing.copy(isDownloading = true)
                }
            }
            val result = runCatching {
                val model = TranslateRemoteModel.Builder(tag).build()
                val conditions = DownloadConditions.Builder().apply {
                    if (requireWifi) requireWifi()
                }.build()
                modelManager.download(model, conditions).awaitResult()
                Unit
            }
            _modelStates.update { current ->
                current.toMutableMap().apply {
                    val existing = this[languageCode] ?: TranslationModelInfo(
                        languageCode, SupportedLanguages.displayLabel(languageCode), false
                    )
                    this[languageCode] = existing.copy(
                        isDownloading = false,
                        isDownloaded = result.isSuccess || existing.isDownloaded
                    )
                }
            }
            result
        }

    override suspend fun deleteModel(languageCode: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val tag = toMlKitLanguage(languageCode)
                ?: return@withContext Result.failure(IllegalArgumentException("Unsupported ML Kit language: $languageCode"))
            runCatching {
                val model = TranslateRemoteModel.Builder(tag).build()
                modelManager.deleteDownloadedModel(model).awaitResult()
                _modelStates.update { current ->
                    current.toMutableMap().apply {
                        this[languageCode]?.let { this[languageCode] = it.copy(isDownloaded = false) }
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
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported source language: $normSrc"))
        val dstTag = toMlKitLanguage(normDst)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported target language: $normDst"))

        runCatching {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(srcTag)
                .setTargetLanguage(dstTag)
                .build()
            val translator = Translation.getClient(options)
            try {
                // Ensure both offline models are downloaded; if device is online and missing,
                // downloadModelIfNeeded fetches them; if offline and already downloaded, succeeds immediately.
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
