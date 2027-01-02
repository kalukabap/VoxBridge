package com.example.ui.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VoxBridgeApplication
import com.example.core.engine.AudioDecoder
import com.example.core.engine.TranslationModelInfo
import com.example.core.model.AppPermissionState
import com.example.core.model.AudioLevelFrame
import com.example.core.model.EngineRuntimeState
import com.example.core.model.FloatingMicMode
import com.example.core.model.HelperModelRole
import com.example.core.model.InstalledModelPack
import com.example.core.model.LanguageSpec
import com.example.core.model.ModelManifestEntry
import com.example.core.model.ModelPackStatus
import com.example.core.model.PerformanceProfile
import com.example.core.model.SupportedLanguages
import com.example.core.model.ThemeMode
import com.example.core.model.ToolModuleDescriptor
import com.example.core.model.TranscriptSegment
import com.example.data.local.HistoryEntity
import com.example.data.local.UserSettings
import com.example.engine.tinyasr.TinyAsrNativeBridge
import com.example.export.TranscriptExporter
import com.example.ime.ImeBridgeState
import com.example.ime.InsertOutcome
import com.example.models.ModelCatalogItemUi
import com.example.models.PackTransferState
import com.example.overlay.FloatingMicOverlayService
import com.example.permissions.PermissionCenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class FileTranscriptionState(
    val selectedFileName: String = "",
    val isDecoding: Boolean = false,
    val isTranscribing: Boolean = false,
    val progress: Float = 0f,
    val segments: List<TranscriptSegment> = emptyList(),
    val statusMessage: String? = null
)

data class VoxBridgeUiState(
    val settings: UserSettings = UserSettings(),
    val permissionState: AppPermissionState = AppPermissionState(false, false, false, false, false),
    val engineState: EngineRuntimeState = EngineRuntimeState.NativeLibraryMissing(""),
    val isNativeLoaded: Boolean = TinyAsrNativeBridge.isNativeAvailable(),
    val availableInputLanguages: List<LanguageSpec> = SupportedLanguages.all,
    val installedInputLanguageCodes: Set<String> = emptySet(),
    val installedHelperRoles: Set<HelperModelRole> = emptySet(),
    val availableTargetLanguages: List<LanguageSpec> = SupportedLanguages.all,
    val isAutoSettingUpModels: Boolean = false,
    val isListening: Boolean = false,
    val isProcessing: Boolean = false,
    val audioLevel: AudioLevelFrame = AudioLevelFrame(),
    val workspaceSegments: List<TranscriptSegment> = emptyList(),
    val pipelineMessage: String? = null,
    val imeState: ImeBridgeState = ImeBridgeState(),
    val isOverlayRunning: Boolean = false,
    val catalogStatus: String = "",
    val modelCatalogItems: List<ModelCatalogItemUi> = emptyList(),
    val mlKitModels: Map<String, TranslationModelInfo> = emptyMap(),
    val fileState: FileTranscriptionState = FileTranscriptionState(),
    val history: List<HistoryEntity> = emptyList(),
    val tools: List<ToolModuleDescriptor> = emptyList(),
    val snackbarMessage: String? = null
)

class VoxBridgeViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as VoxBridgeApplication).container

    private val _permissions = MutableStateFlow(PermissionCenter.inspect(application))
    private val _fileState = MutableStateFlow(FileTranscriptionState())
    private val _autoSetupRunning = MutableStateFlow(false)
    private val _snackbar = MutableStateFlow<String?>(null)

    private val baseTools = listOf(
        ToolModuleDescriptor(
            id = "voice_workspace",
            title = "Voice Workspace",
            subtitle = "Multi-language dictation, TinyLID segmentation & live translation",
            category = "Speech & Translation",
            badge = "Core"
        ),
        ToolModuleDescriptor(
            id = "overlay_ime",
            title = "Floating Pill & Voice Keyboard",
            subtitle = "Keep Gboard via Preview/Copy or use VoxBridge IME direct insertion",
            category = "System Input",
            badge = "IME"
        ),
        ToolModuleDescriptor(
            id = "audio_file",
            title = "Audio File Transcriber",
            subtitle = "Decode audio to timestamps, edit, translate & export TXT/SRT",
            category = "Batch Utility",
            badge = "SRT"
        ),
        ToolModuleDescriptor(
            id = "model_manager",
            title = "Model & Language Packs",
            subtitle = "Import .tzf.gz packs, manage TinyLID/VAD & ML Kit offline models",
            category = "Runtime",
            badge = "INT4"
        )
    )

    private val coreFlow = combine(
        container.settingsRepository.settings,
        _permissions,
        container.speechEngine.runtimeState,
        container.voicePipeline.state,
        container.audioCaptureEngine.audioLevel
    ) { settings, perms, engineState, pipeline, level ->
        CoreSlice(settings, perms, engineState, pipeline, level)
    }

    private val modelsFlow = combine(
        container.modelPackManager.catalog,
        container.modelPackManager.installedPacks,
        container.modelPackManager.activeStatuses,
        container.translationEngine.modelStates,
        _autoSetupRunning,
        container.modelPackManager.catalogStatus
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        ModelsSlice(
            catalog = values[0] as List<ModelManifestEntry>,
            installed = values[1] as List<InstalledModelPack>,
            active = values[2] as Map<String, PackTransferState>,
            mlkit = values[3] as Map<String, TranslationModelInfo>,
            autoSetup = values[4] as Boolean,
            catalogStatus = values[5] as String
        )
    }

    private val systemFlow = combine(
        container.imeTextBridge.state,
        FloatingMicOverlayService.isRunning,
        _fileState,
        container.database.historyDao().observeRecent(),
        _snackbar
    ) { ime, overlayRunning, fileState, history, snack ->
        SystemSlice(ime, overlayRunning, fileState, history, snack)
    }

    val uiState: StateFlow<VoxBridgeUiState> = combine(coreFlow, modelsFlow, systemFlow) { core, models, sys ->
        val installedById = models.installed.associateBy { it.packId }
        val catalogItems = models.catalog.map { entry ->
            val inst = installedById[entry.id]
            val active = models.active[entry.id]
            val status = when {
                active != null -> active.status
                inst != null && entry.version > inst.version -> ModelPackStatus.UPDATE_AVAILABLE
                inst != null && inst.isValid -> ModelPackStatus.INSTALLED
                inst != null -> ModelPackStatus.ERROR
                else -> ModelPackStatus.NOT_INSTALLED
            }
            ModelCatalogItemUi(
                manifest = entry,
                installed = inst,
                status = status,
                progress = active?.progress ?: 0f,
                errorMessage = active?.errorMessage,
                stageLabel = active?.stageLabel.orEmpty(),
                bytesTransferred = active?.bytesTransferred ?: 0L,
                totalBytes = active?.totalBytes ?: -1L
            )
        }
        // Append any custom-imported packs not in the manifest list
        val catalogIds = models.catalog.map { it.id }.toSet()
        val extraInstalled = models.installed
            .filter { it.packId !in catalogIds }
            .map { inst ->
                ModelCatalogItemUi(
                    manifest = ModelManifestEntry(
                        id = inst.packId,
                        name = inst.name,
                        languages = inst.languages,
                        downloadUrl = "",
                        version = inst.version,
                        approxSizeBytes = inst.sizeBytes,
                        sha256 = inst.sha256,
                        isHelper = inst.isHelper,
                        helperRoleName = inst.helperRole?.name
                    ),
                    installed = inst,
                    status = if (inst.isValid) ModelPackStatus.INSTALLED else ModelPackStatus.ERROR
                )
            }

        val validInstalled = models.installed.filter { it.isValid }
        val installedInputCodes = validInstalled
            .filter { !it.isHelper }
            .flatMap { it.languages }
            .map(SupportedLanguages::normalizeCode)
            .toSet()
        val installedHelpers = validInstalled.mapNotNull { it.helperRole }.toSet()
        val availableInputs = SupportedLanguages.deriveInputLanguages(models.catalog, validInstalled)
        val availableTargets = SupportedLanguages.deriveTargetLanguages(
            container.translationEngine.supportedLanguageCodes
        )

        val mappedTools = baseTools.map { t ->
            t.copy(isFavorite = t.id in core.settings.favoriteToolIds)
        }

        VoxBridgeUiState(
            settings = core.settings,
            permissionState = core.perms,
            engineState = core.engineState,
            isNativeLoaded = TinyAsrNativeBridge.isNativeAvailable(),
            availableInputLanguages = availableInputs,
            installedInputLanguageCodes = installedInputCodes,
            installedHelperRoles = installedHelpers,
            availableTargetLanguages = availableTargets,
            isAutoSettingUpModels = models.autoSetup,
            isListening = core.pipeline.isListening,
            isProcessing = core.pipeline.isProcessing,
            audioLevel = core.level,
            workspaceSegments = core.pipeline.segments,
            pipelineMessage = core.pipeline.lastMessage,
            imeState = sys.ime,
            isOverlayRunning = sys.overlayRunning,
            catalogStatus = models.catalogStatus,
            modelCatalogItems = catalogItems + extraInstalled,
            mlKitModels = models.mlkit,
            fileState = sys.fileState,
            history = sys.history,
            tools = mappedTools,
            snackbarMessage = sys.snack
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VoxBridgeUiState()
    )

    init {
        refreshPermissionsAndStatus()
        viewModelScope.launch {
            container.translationEngine.refreshDownloadedModels()
        }
    }

    fun refreshPermissionsAndStatus() {
        val ctx = getApplication<Application>()
        _permissions.value = PermissionCenter.inspect(ctx)
        viewModelScope.launch {
            val s = uiState.value.settings
            container.speechEngine.refreshStatus(s.selectedInputLanguages)
        }
    }

    fun consumeSnackbar() {
        _snackbar.value = null
    }

    fun clearPipelineMessage() {
        container.voicePipeline.clearStatusMessage()
    }

    fun toggleFavoriteTool(toolId: String) {
        viewModelScope.launch { container.settingsRepository.toggleFavoriteTool(toolId) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.settingsRepository.setThemeMode(mode) }
    }

    fun setPerformanceProfile(profile: PerformanceProfile) {
        viewModelScope.launch { container.settingsRepository.setPerformanceProfile(profile) }
    }

    fun toggleInputLanguage(code: String) {
        viewModelScope.launch {
            container.settingsRepository.toggleInputLanguage(code)
            val updated = uiState.value.settings.selectedInputLanguages
            container.speechEngine.refreshStatus(updated)
        }
    }

    fun setInputLanguages(codes: List<String>) {
        val cleaned = codes.map(SupportedLanguages::normalizeCode).filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            container.settingsRepository.setInputLanguages(cleaned)
            container.speechEngine.refreshStatus(cleaned)
        }
    }

    fun setFixedTargetLanguage(code: String) {
        val norm = SupportedLanguages.normalizeCode(code)
        viewModelScope.launch {
            container.settingsRepository.setFixedTargetLanguage(norm)
            if (!container.translationEngine.isModelDownloaded(norm)) {
                val res = container.translationEngine.downloadModel(norm)
                res.onSuccess {
                    _snackbar.value = "Downloaded offline ${SupportedLanguages.displayLabel(norm)} translation model"
                }.onFailure { err ->
                    _snackbar.value = "Selected ${SupportedLanguages.displayLabel(norm)}; offline download failed: ${err.message}"
                }
            }
        }
    }

    fun setEnableTranslation(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setEnableTranslation(enabled) }
    }

    fun setEnableTinyPar(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setEnableTinyPar(enabled) }
    }

    fun setSaveLocalHistory(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setSaveLocalHistory(enabled) }
    }

    fun setAutoInsertViaIme(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setAutoInsertViaIme(enabled) }
    }

    fun setFloatingMicMode(mode: FloatingMicMode) {
        viewModelScope.launch { container.settingsRepository.setFloatingMicMode(mode) }
    }

    fun setFloatingPillCompact(compact: Boolean) {
        viewModelScope.launch { container.settingsRepository.setFloatingPillCompact(compact) }
    }

    fun setFloatingPillOpacity(opacity: Float) {
        viewModelScope.launch { container.settingsRepository.setFloatingPillOpacity(opacity) }
    }

    fun setupCoreAndSelectedModels() {
        if (_autoSetupRunning.value) return
        viewModelScope.launch {
            _autoSetupRunning.value = true
            try {
                val s = uiState.value.settings
                val res = container.modelPackManager.setupCoreAndSelectedModels(s.selectedInputLanguages)
                res.onSuccess { count ->
                    container.speechEngine.refreshStatus(s.selectedInputLanguages)
                    val targetMissing = s.enableTranslation &&
                        !container.translationEngine.isModelDownloaded(s.fixedTargetLanguage)
                    if (targetMissing) {
                        container.translationEngine.downloadModel(s.fixedTargetLanguage)
                    }
                    _snackbar.value = if (count == 0 && !targetMissing) {
                        "All core helpers and selected language packs are already installed."
                    } else {
                        "Auto-setup finished ($count TinyASR packs/helpers verified)."
                    }
                }.onFailure { err ->
                    _snackbar.value = "Auto-setup incomplete: ${err.message}"
                }
            } finally {
                _autoSetupRunning.value = false
            }
        }
    }

    fun dismissPackError(packId: String) {
        container.modelPackManager.dismissError(packId)
    }

    fun toggleVoiceTyping(insertIntoIme: Boolean) {
        refreshPermissionsAndStatus()
        if (!PermissionCenter.inspect(getApplication()).microphoneGranted) {
            _snackbar.value = "Grant Microphone permission to record speech."
            return
        }
        container.voicePipeline.toggleVoiceTyping(insertIntoIme)
    }

    fun addManualTextToWorkspace(text: String, sourceLang: String) {
        val s = uiState.value.settings
        container.voicePipeline.addManualOrEditedSegment(
            text = text,
            sourceLang = sourceLang,
            targetLang = s.fixedTargetLanguage,
            translateNow = s.enableTranslation
        )
    }

    fun editWorkspaceSegment(segmentId: String, newText: String, newLang: String) {
        val s = uiState.value.settings
        container.voicePipeline.updateSegmentTextAndRetranslate(
            segmentId = segmentId,
            newOriginalText = newText,
            newLanguageCode = newLang,
            targetLang = s.fixedTargetLanguage,
            translateEnabled = s.enableTranslation
        )
    }

    fun retranslateAllWorkspace() {
        container.voicePipeline.translateAllSegments(uiState.value.settings.fixedTargetLanguage)
    }

    fun clearWorkspace() {
        container.voicePipeline.clearSegments()
    }

    fun insertTextIntoActiveEditor(text: String) {
        when (val outcome = container.imeTextBridge.insertFinalText(text)) {
            is InsertOutcome.InsertedAtCursor ->
                _snackbar.value = "Inserted into ${outcome.targetPackage.ifBlank { "editor" }}"
            is InsertOutcome.PreviewOnly -> {
                if (outcome.text.isNotBlank()) {
                    _snackbar.value = "No active cursor — preview ready to Copy"
                }
            }
        }
    }

    fun copyText(text: String) {
        val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("VoxBridge", text))
        _snackbar.value = "Copied to clipboard"
    }

    fun startFloatingOverlay() {
        val ctx = getApplication<Application>()
        val perms = PermissionCenter.inspect(ctx)
        if (!perms.microphoneGranted) {
            _snackbar.value = "Microphone permission required before launching floating pill."
            return
        }
        if (!perms.overlayGranted) {
            _snackbar.value = "Grant 'Display over other apps' first."
            return
        }
        FloatingMicOverlayService.start(ctx)
    }

    fun stopFloatingOverlay() {
        FloatingMicOverlayService.stop(getApplication())
    }

    fun importPackFromUri(uri: Uri, targetEntry: ModelManifestEntry? = null) {
        viewModelScope.launch {
            val res = container.modelPackManager.importFromDocumentUri(uri, targetEntry)
            res.onSuccess { pack ->
                _snackbar.value = "Imported ${pack.name} (${pack.sizeBytes / (1024 * 1024)} MiB)"
                container.speechEngine.refreshStatus(uiState.value.settings.selectedInputLanguages)
            }.onFailure { err ->
                _snackbar.value = err.message ?: "Failed importing model pack."
            }
        }
    }

    fun syncRemoteCatalog() {
        viewModelScope.launch {
            val res = container.modelPackManager.syncRemoteManifest()
            res.onSuccess { count ->
                _snackbar.value = "Synced $count compatible packs from TinyASR models.json"
            }.onFailure { err ->
                _snackbar.value = "Offline / sync failed: ${err.message}"
            }
        }
    }

    fun downloadCatalogPack(entry: ModelManifestEntry) {
        viewModelScope.launch {
            val res = container.modelPackManager.downloadFromCatalog(entry)
            res.onSuccess { pack ->
                _snackbar.value = "Installed ${pack.name}"
                container.speechEngine.refreshStatus(uiState.value.settings.selectedInputLanguages)
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    _snackbar.value = err.message ?: "Download failed"
                }
            }
        }
    }

    fun cancelPackDownload(packId: String) {
        container.modelPackManager.cancelDownload(packId)
        _snackbar.value = "Download cancelled"
    }

    fun deleteInstalledPack(pack: InstalledModelPack) {
        viewModelScope.launch {
            container.modelPackManager.deletePack(pack)
            container.speechEngine.refreshStatus(uiState.value.settings.selectedInputLanguages)
            _snackbar.value = "Removed ${pack.name}"
        }
    }

    fun downloadMlKitModel(langCode: String) {
        viewModelScope.launch {
            val res = container.translationEngine.downloadModel(langCode)
            res.onSuccess {
                _snackbar.value = "Downloaded offline ${SupportedLanguages.displayLabel(langCode)} translation model"
            }.onFailure { err ->
                _snackbar.value = err.message ?: "ML Kit download failed"
            }
        }
    }

    fun deleteMlKitModel(langCode: String) {
        viewModelScope.launch {
            container.translationEngine.deleteModel(langCode)
            _snackbar.value = "Deleted ${SupportedLanguages.displayLabel(langCode)} translation model"
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            container.database.historyDao().clearAll()
            _snackbar.value = "Cleared local transcript history"
        }
    }

    fun transcribeAudioFile(uri: Uri, fileName: String) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _fileState.update {
                it.copy(
                    selectedFileName = fileName,
                    isDecoding = true,
                    isTranscribing = false,
                    progress = 0.05f,
                    statusMessage = "Decoding audio to 16 kHz mono PCM..."
                )
            }
            val pcmRes = AudioDecoder.decodeTo16kMonoFloat(ctx, uri)
            if (pcmRes.isFailure) {
                _fileState.update {
                    it.copy(
                        isDecoding = false,
                        progress = 0f,
                        statusMessage = pcmRes.exceptionOrNull()?.message ?: "Could not decode audio file."
                    )
                }
                return@launch
            }
            val pcm = pcmRes.getOrThrow()
            val durationSec = pcm.size / 16_000f
            _fileState.update {
                it.copy(
                    isDecoding = false,
                    isTranscribing = true,
                    progress = 0.2f,
                    statusMessage = "Decoded ${"%.1f".format(durationSec)}s audio. Running TinyASR..."
                )
            }

            val s = uiState.value.settings
            val res = container.speechEngine.transcribeFile(
                pcm16k = pcm,
                candidateLanguages = s.selectedInputLanguages,
                profile = s.performanceProfile,
                onProgress = { p ->
                    _fileState.update { it.copy(progress = 0.2f + 0.7f * p) }
                }
            )
            res.onSuccess { segs ->
                val translatedSegs = if (s.enableTranslation) {
                    segs.map { seg ->
                        val tr = container.translationEngine.translate(
                            seg.originalText, seg.detectedLanguageCode, s.fixedTargetLanguage
                        ).getOrElse { "" }
                        seg.copy(translatedText = tr, targetLanguageCode = s.fixedTargetLanguage)
                    }
                } else segs

                _fileState.update {
                    it.copy(
                        isTranscribing = false,
                        progress = 1f,
                        segments = translatedSegs,
                        statusMessage = if (translatedSegs.isEmpty()) "No speech detected in audio." else "Completed ${translatedSegs.size} segments."
                    )
                }
            }.onFailure { err ->
                _fileState.update {
                    it.copy(
                        isTranscribing = false,
                        progress = 0f,
                        statusMessage = err.message ?: "File transcription unavailable."
                    )
                }
            }
        }
    }

    fun editFileSegment(segmentId: String, newOriginal: String, newLang: String) {
        val s = uiState.value.settings
        viewModelScope.launch {
            val translated = if (s.enableTranslation) {
                container.translationEngine.translate(newOriginal, newLang, s.fixedTargetLanguage).getOrElse { "" }
            } else ""
            _fileState.update { current ->
                current.copy(
                    segments = current.segments.map { seg ->
                        if (seg.id == segmentId) {
                            seg.copy(
                                originalText = newOriginal,
                                detectedLanguageCode = newLang,
                                isLanguageUncertain = false,
                                wasManuallyCorrected = true,
                                translatedText = translated,
                                targetLanguageCode = s.fixedTargetLanguage
                            )
                        } else seg
                    }
                )
            }
        }
    }

    fun writeExportToUri(uri: Uri, asSrt: Boolean, fromFileScreen: Boolean) {
        val segments = if (fromFileScreen) _fileState.value.segments else uiState.value.workspaceSegments
        if (segments.isEmpty()) {
            _snackbar.value = "Nothing to export yet."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val content = if (asSrt) {
                TranscriptExporter.toSrt(segments, includeTranslations = true)
            } else {
                TranscriptExporter.toPlainText(segments, includeTranslations = true, includeTimestamps = true)
            }
            val result = runCatching {
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                } ?: error("Cannot write to target document.")
            }
            withContext(Dispatchers.Main) {
                _snackbar.value = result.fold(
                    onSuccess = { if (asSrt) "Exported SRT subtitles" else "Exported TXT transcript" },
                    onFailure = { it.message ?: "Export failed" }
                )
            }
        }
    }

    fun shareExportIntent(asSrt: Boolean, fromFileScreen: Boolean): Intent? {
        val segments = if (fromFileScreen) _fileState.value.segments else uiState.value.workspaceSegments
        if (segments.isEmpty()) {
            _snackbar.value = "Nothing to share yet."
            return null
        }
        val ctx = getApplication<Application>()
        val content = if (asSrt) TranscriptExporter.toSrt(segments) else TranscriptExporter.toPlainText(segments)
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val ext = if (asSrt) "srt" else "txt"
        val file = File(dir, "voxbridge_export_${System.currentTimeMillis()}.$ext")
        file.writeText(content, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = if (asSrt) "application/x-subrip" else "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private data class CoreSlice(
        val settings: UserSettings,
        val perms: AppPermissionState,
        val engineState: EngineRuntimeState,
        val pipeline: com.example.VoicePipelineState,
        val level: AudioLevelFrame
    )

    private data class ModelsSlice(
        val catalog: List<ModelManifestEntry>,
        val installed: List<InstalledModelPack>,
        val active: Map<String, PackTransferState>,
        val mlkit: Map<String, TranslationModelInfo>,
        val autoSetup: Boolean,
        val catalogStatus: String
    )

    private data class SystemSlice(
        val ime: ImeBridgeState,
        val overlayRunning: Boolean,
        val fileState: FileTranscriptionState,
        val history: List<HistoryEntity>,
        val snack: String?
    )
}
