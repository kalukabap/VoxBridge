package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.engine.TranslationModelInfo
import com.example.core.model.HelperModelRole
import com.example.core.model.InstalledModelPack
import com.example.core.model.ModelManifestEntry
import com.example.core.model.ModelPackStatus
import com.example.models.ModelCatalogItemUi
import com.example.ui.viewmodel.VoxBridgeUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelManagerScreen(
    state: VoxBridgeUiState,
    onImportUri: (Uri, ModelManifestEntry?) -> Unit,
    onSyncCatalog: () -> Unit,
    onAutoSetupModels: () -> Unit,
    onDownloadCatalogPack: (ModelManifestEntry) -> Unit,
    onDismissPackError: (String) -> Unit,
    onDeleteInstalledPack: (InstalledModelPack) -> Unit,
    onDownloadMlKit: (String) -> Unit,
    onDeleteMlKit: (String) -> Unit,
    onOpenNativeGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var pendingTargetEntry by remember { mutableStateOf<ModelManifestEntry?>(null) }

    val packPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportUri(uri, pendingTargetEntry)
        }
        pendingTargetEntry = null
    }

    val query = searchQuery.trim().lowercase()
    val filteredPacks = remember(state.modelCatalogItems, query) {
        if (query.isBlank()) {
            state.modelCatalogItems
        } else {
            state.modelCatalogItems.filter { item ->
                item.manifest.name.lowercase().contains(query) ||
                    item.manifest.id.lowercase().contains(query) ||
                    item.manifest.languages.any { it.lowercase().contains(query) }
            }
        }
    }

    val mlKitList = remember(state.mlKitModels, query) {
        state.mlKitModels.values
            .sortedWith(compareByDescending<TranslationModelInfo> { it.isDownloaded }.thenBy { it.displayName })
            .filter { info ->
                query.isBlank() ||
                    info.displayName.lowercase().contains(query) ||
                    info.nativeName.lowercase().contains(query) ||
                    info.languageCode.lowercase().contains(query)
            }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("TinyASR Packs (.tzf.gz)") },
                modifier = Modifier.testTag("tab_tinyasr_packs")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("ML Kit (${state.mlKitModels.size})") },
                modifier = Modifier.testTag("tab_mlkit_models")
            )
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                    }
                }
            },
            placeholder = {
                Text(
                    if (selectedTab == 0) {
                        "Filter TinyASR packs (e.g., bn, hi, ja, zh, vad)…"
                    } else {
                        "Filter ML Kit languages (e.g., Chinese, Bengali, ja)…"
                    }
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("models_search_field")
        )

        if (selectedTab == 0) {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (state.isNativeLoaded) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            }
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (state.isNativeLoaded) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                                    contentDescription = null
                                )
                                Text(
                                    text = if (state.isNativeLoaded) {
                                        "Inference Runtime: ARM64 libtinyasr_jni.so Loaded"
                                    } else {
                                        "Inference Runtime: Native ARM64 TinyASR Not Bundled"
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Text(
                                text = if (state.isNativeLoaded) {
                                    "Offline speech inference is active on-device. Installed .tzf models below will run locally."
                                } else {
                                    "Downloaded or imported .tzf packs are stored and SHA-256 verified, but offline ASR inference needs libtinyasr_jni.so compiled via the included GitHub Actions workflow."
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (!state.isNativeLoaded) {
                                FilledTonalButton(
                                    onClick = onOpenNativeGuide,
                                    modifier = Modifier.testTag("models_native_guide_btn")
                                ) {
                                    Text("Build ARM64 Runtime via GitHub CI (No PC)")
                                }
                            }
                        }
                    }
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Installed Files vs Inference Readiness",
                                style = MaterialTheme.typography.titleMedium
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val vadReady = HelperModelRole.SILERO_VAD in state.installedHelperRoles
                                val lidReady = HelperModelRole.TINYLID in state.installedHelperRoles
                                val parReady = HelperModelRole.TINYPAR in state.installedHelperRoles
                                AssistChip(
                                    onClick = {},
                                    label = { Text("Speech Langs: ${state.installedInputLanguageCodes.size}") }
                                )
                                AssistChip(
                                    onClick = {},
                                    label = { Text("Silero VAD: ${if (vadReady) "OK" else "Missing"}") }
                                )
                                AssistChip(
                                    onClick = {},
                                    label = { Text("TinyLID: ${if (lidReady) "OK" else "Missing"}") }
                                )
                                AssistChip(
                                    onClick = {},
                                    label = { Text("TinyPAR: ${if (parReady) "OK" else "Optional"}") }
                                )
                            }

                            Button(
                                onClick = onAutoSetupModels,
                                enabled = !state.isAutoSettingUpModels,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auto_setup_models_btn")
                            ) {
                                if (state.isAutoSettingUpModels) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Setting up helpers & selected packs…")
                                } else {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Auto-Setup Helpers & Selected Packs")
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        pendingTargetEntry = null
                                        packPicker.launch(arrayOf("*/*"))
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("import_tzf_btn")
                                ) {
                                    Icon(Icons.Filled.FileOpen, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Import .tzf.gz")
                                }
                                OutlinedButton(
                                    onClick = onSyncCatalog,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("sync_manifest_btn")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Sync Catalog")
                                }
                            }
                        }
                    }
                }

                items(filteredPacks, key = { it.manifest.id }) { item ->
                    TinyAsrPackCard(
                        item = item,
                        onImportForSlot = {
                            pendingTargetEntry = item.manifest
                            packPicker.launch(arrayOf("*/*"))
                        },
                        onDownload = { onDownloadCatalogPack(item.manifest) },
                        onDismissError = { onDismissPackError(item.manifest.id) },
                        onDelete = { item.installed?.let(onDeleteInstalledPack) }
                    )
                }
            }
        } else {
            val downloadedCount = state.mlKitModels.values.count { it.isDownloaded }
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(
                        text = "$downloadedCount of ${state.mlKitModels.size} offline ML Kit translation models downloaded. Missing target models are also downloaded automatically when selected.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(mlKitList, key = { it.languageCode }) { info ->
                    MlKitLanguageCard(
                        info = info,
                        onDownload = { onDownloadMlKit(info.languageCode) },
                        onDelete = { onDeleteMlKit(info.languageCode) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TinyAsrPackCard(
    item: ModelCatalogItemUi,
    onImportForSlot: () -> Unit,
    onDownload: () -> Unit,
    onDismissError: () -> Unit,
    onDelete: () -> Unit
) {
    val sizeMb = (item.installed?.sizeBytes ?: item.manifest.approxSizeBytes) / (1024f * 1024f)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.manifest.name, style = MaterialTheme.typography.titleMedium)
                    val langDesc = if (item.manifest.isHelper) "Helper Runtime" else item.manifest.languages.joinToString(", ") { it.uppercase() }
                    Text(
                        text = "$langDesc · v${item.manifest.version} · ${"%.1f".format(sizeMb)} MiB · ${item.status.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (item.installed != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_pack_${item.manifest.id}")
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete pack")
                    }
                }
            }

            item.installed?.let { inst ->
                Text(
                    text = "Installed on disk · SHA-256: ${inst.sha256.take(16)}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (item.status == ModelPackStatus.DOWNLOADING || item.status == ModelPackStatus.VERIFYING) {
                val transferredMb = item.bytesTransferred / (1024f * 1024f)
                val totalMb = if (item.totalBytes > 0L) item.totalBytes / (1024f * 1024f) else null
                val progressText = buildString {
                    append(item.stageLabel.ifBlank { "Working…" })
                    if (item.bytesTransferred > 0L) {
                        append(" (${"%.1f".format(transferredMb)}")
                        if (totalMb != null) append(" / ${"%.1f".format(totalMb)}")
                        append(" MiB)")
                    }
                    append(" ${(item.progress * 100).toInt()}%")
                }
                Text(
                    text = progressText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                LinearProgressIndicator(
                    progress = { item.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                if (item.status == ModelPackStatus.ERROR && !item.errorMessage.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = item.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismissError) {
                            Text("Dismiss")
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onImportForSlot,
                        modifier = Modifier.testTag("import_slot_${item.manifest.id}")
                    ) {
                        Icon(Icons.Filled.FileOpen, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Import File")
                    }
                    if (item.manifest.downloadUrl.isNotBlank() &&
                        (item.status == ModelPackStatus.NOT_INSTALLED ||
                            item.status == ModelPackStatus.UPDATE_AVAILABLE ||
                            item.status == ModelPackStatus.ERROR)
                    ) {
                        FilledTonalButton(
                            onClick = onDownload,
                            modifier = Modifier.testTag("download_pack_${item.manifest.id}")
                        ) {
                            Icon(Icons.Filled.CloudDownload, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                when (item.status) {
                                    ModelPackStatus.UPDATE_AVAILABLE -> "Update"
                                    ModelPackStatus.ERROR -> "Retry"
                                    else -> "Download"
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MlKitLanguageCard(
    info: TranslationModelInfo,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val nativePart = if (info.nativeName.isNotBlank() && !info.nativeName.equals(info.displayName, true)) {
                    " · ${info.nativeName}"
                } else ""
                Text(
                    text = "${info.displayName}$nativePart (${info.languageCode.uppercase()})",
                    style = MaterialTheme.typography.titleMedium
                )
                val statusText = when {
                    info.isDownloading -> "Downloading offline model…"
                    !info.lastError.isNullOrBlank() -> "Failed: ${info.lastError}"
                    info.isDownloaded -> "Downloaded for offline translation"
                    else -> "Not downloaded yet"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        !info.lastError.isNullOrBlank() -> MaterialTheme.colorScheme.error
                        info.isDownloaded -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            if (info.isDownloaded) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("mlkit_delete_${info.languageCode}")
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete ML Kit model")
                }
            } else {
                FilledTonalButton(
                    onClick = onDownload,
                    enabled = !info.isDownloading,
                    modifier = Modifier.testTag("mlkit_download_${info.languageCode}")
                ) {
                    Text(
                        when {
                            info.isDownloading -> "Downloading…"
                            !info.lastError.isNullOrBlank() -> "Retry"
                            else -> "Download"
                        }
                    )
                }
            }
        }
    }
}
