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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.engine.TranslationModelInfo
import com.example.core.model.InstalledModelPack
import com.example.core.model.LanguageSpec
import com.example.core.model.ModelManifestEntry
import com.example.core.model.ModelPackStatus
import com.example.core.model.SupportedLanguages
import com.example.models.ModelCatalogItemUi
import com.example.ui.components.EngineStatusBanner
import com.example.ui.viewmodel.VoxBridgeUiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelManagerScreen(
    state: VoxBridgeUiState,
    onAutoSetup: () -> Unit,
    onSyncCatalog: () -> Unit,
    onImportPackUri: (Uri, ModelManifestEntry?) -> Unit,
    onDownloadPack: (ModelManifestEntry) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDismissPackError: (String) -> Unit,
    onDeletePack: (InstalledModelPack) -> Unit,
    onDownloadMlKit: (String) -> Unit,
    onDeleteMlKit: (String) -> Unit,
    onOpenNativeGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var pendingTargetEntry by remember { mutableStateOf<ModelManifestEntry?>(null) }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportPackUri(uri, pendingTargetEntry)
        }
        pendingTargetEntry = null
    }

    val helperItems = remember(state.modelCatalogItems) {
        state.modelCatalogItems.filter { it.manifest.isHelper }
    }
    val speechItems = remember(state.modelCatalogItems, searchQuery) {
        val all = state.modelCatalogItems.filterNot { it.manifest.isHelper }
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) all
        else all.filter { item ->
            item.manifest.name.lowercase().contains(q) ||
                item.manifest.fileName.lowercase().contains(q) ||
                item.manifest.languages.any { code ->
                    code.lowercase().contains(q) ||
                        SupportedLanguages.displayLabel(code).lowercase().contains(q)
                }
        }
    }
    val filteredTargets = remember(state.availableTargetLanguages, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) state.availableTargetLanguages
        else state.availableTargetLanguages.filter { spec ->
            spec.displayName.lowercase().contains(q) ||
                spec.nativeName.lowercase().contains(q) ||
                spec.code.lowercase().contains(q)
        }
    }
    val installedCount = remember(state.modelCatalogItems) {
        state.modelCatalogItems.count { it.installed?.isValid == true }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("model_manager_screen")
    ) {
        // Rendered inside Scaffold innerPadding (after status bar / display cutout insets)
        PrimaryTabRow(
            selectedTabIndex = selectedTab,
            modifier = Modifier.fillMaxWidth()
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                modifier = Modifier.testTag("tab_runtime_helpers"),
                text = { Text("Runtime", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                modifier = Modifier.testTag("tab_speech_packs"),
                text = { Text("Speech Packs", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                modifier = Modifier.testTag("tab_mlkit_models"),
                text = { Text("Translation", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("model_manager_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                EngineStatusBanner(
                    state = state.engineState,
                    onOpenModels = {},
                    onOpenNativeGuide = onOpenNativeGuide,
                    installedPacksCount = installedCount,
                    isNativeLoaded = state.isNativeLoaded
                )
            }

            item {
                CatalogActionsCard(
                    catalogStatus = state.catalogStatus,
                    isAutoSettingUp = state.isAutoSettingUpModels,
                    onAutoSetup = onAutoSetup,
                    onSyncCatalog = onSyncCatalog,
                    onImportFile = {
                        pendingTargetEntry = null
                        documentPicker.launch(arrayOf("*/*"))
                    }
                )
            }

            when (selectedTab) {
                0 -> {
                    item {
                        Text(
                            text = "Core TinyASR Helpers (${helperItems.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    items(helperItems, key = { it.manifest.id }) { item ->
                        ModelCatalogCard(
                            item = item,
                            onDownload = { onDownloadPack(item.manifest) },
                            onCancel = { onCancelDownload(item.manifest.id) },
                            onDismissError = { onDismissPackError(item.manifest.id) },
                            onImport = {
                                pendingTargetEntry = item.manifest
                                documentPicker.launch(arrayOf("*/*"))
                            },
                            onDelete = { item.installed?.let(onDeletePack) }
                        )
                    }
                }
                1 -> {
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("speech_pack_search"),
                            placeholder = { Text("Search English, Hindi, Bengali, en-ru-uk.tzf.gz...") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear")
                                    }
                                }
                            },
                            singleLine = true
                        )
                    }
                    item {
                        Text(
                            text = "Official TinyASR INT4 Packs (${speechItems.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    items(speechItems, key = { it.manifest.id }) { item ->
                        ModelCatalogCard(
                            item = item,
                            onDownload = { onDownloadPack(item.manifest) },
                            onCancel = { onCancelDownload(item.manifest.id) },
                            onDismissError = { onDismissPackError(item.manifest.id) },
                            onImport = {
                                pendingTargetEntry = item.manifest
                                documentPicker.launch(arrayOf("*/*"))
                            },
                            onDelete = { item.installed?.let(onDeletePack) }
                        )
                    }
                }
                else -> {
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("mlkit_pack_search"),
                            placeholder = { Text("Search Chinese, Hindi, English, Bengali...") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear")
                                    }
                                }
                            },
                            singleLine = true
                        )
                    }
                    item {
                        Text(
                            text = "ML Kit Offline Translation Models (${filteredTargets.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    items(filteredTargets, key = { it.code }) { spec ->
                        MlKitModelCard(
                            spec = spec,
                            info = state.mlKitModels[spec.code],
                            onDownload = { onDownloadMlKit(spec.code) },
                            onDelete = { onDeleteMlKit(spec.code) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogActionsCard(
    catalogStatus: String,
    isAutoSettingUp: Boolean,
    onAutoSetup: () -> Unit,
    onSyncCatalog: () -> Unit,
    onImportFile: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (catalogStatus.isNotBlank()) {
                Text(
                    text = catalogStatus,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onAutoSetup,
                enabled = !isAutoSettingUp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auto_setup_models_btn")
            ) {
                if (isAutoSettingUp) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isAutoSettingUp) "Installing Helpers & Selected..." else "Auto-Setup Core + Selected",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onSyncCatalog,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sync_catalog_btn")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sync Manifest", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onImportFile,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_tzf_btn")
                ) {
                    Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import File", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelCatalogCard(
    item: ModelCatalogItemUi,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDismissError: () -> Unit,
    onImport: () -> Unit,
    onDelete: () -> Unit
) {
    val entry = item.manifest
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("model_card_${entry.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${entry.fileName} • v${entry.version} • ${formatMb(entry.approxSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.installed?.isValid == true) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Installed",
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            if (entry.languages.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    entry.languages.forEach { code ->
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = "$code (${SupportedLanguages.displayLabel(code)})",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            when (item.status) {
                ModelPackStatus.DOWNLOADING -> {
                    LinearProgressIndicator(
                        progress = { item.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = item.stageLabel.ifBlank { "Downloading..." },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatMb(item.bytesTransferred)} / ${formatMb(item.totalBytes.coerceAtLeast(item.manifest.approxSizeBytes))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("cancel_pack_${entry.id}")
                        ) {
                            Text("Cancel")
                        }
                    }
                }

                ModelPackStatus.VERIFYING -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = item.stageLabel.ifBlank { "Unpacking & verifying..." },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        TextButton(onClick = onCancel) {
                            Text("Cancel")
                        }
                    }
                }

                ModelPackStatus.ERROR -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.WarningAmber,
                                contentDescription = "Error",
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = item.errorMessage ?: "Download or verification failed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                    ) {
                        TextButton(onClick = onDismissError) {
                            Text("Dismiss")
                        }
                        OutlinedButton(onClick = onImport) {
                            Text("Import")
                        }
                        Button(
                            onClick = onDownload,
                            modifier = Modifier.testTag("retry_pack_${entry.id}")
                        ) {
                            Text("Retry")
                        }
                    }
                }

                ModelPackStatus.INSTALLED, ModelPackStatus.UPDATE_AVAILABLE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val inst = item.installed
                        Text(
                            text = if (inst != null) {
                                "Installed (${formatMb(inst.sizeBytes)} unpacked)"
                            } else {
                                "Installed"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (item.status == ModelPackStatus.UPDATE_AVAILABLE && entry.downloadUrl.isNotBlank()) {
                                OutlinedButton(onClick = onDownload) {
                                    Text("Update")
                                }
                            }
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("delete_pack_${entry.id}")
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remove ${entry.name}")
                            }
                        }
                    }
                }

                ModelPackStatus.NOT_INSTALLED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                    ) {
                        OutlinedButton(onClick = onImport) {
                            Text("Import")
                        }
                        if (entry.downloadUrl.isNotBlank()) {
                            Button(
                                onClick = onDownload,
                                modifier = Modifier.testTag("download_pack_${entry.id}")
                            ) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Download")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MlKitModelCard(
    spec: LanguageSpec,
    info: TranslationModelInfo?,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mlkit_card_${spec.code}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "${spec.displayName} (${spec.nativeName})",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${spec.code.uppercase()} • ${
                        when {
                            info?.isDownloading == true -> "Downloading..."
                            info?.isDownloaded == true -> "Downloaded offline"
                            info?.lastError != null -> "Error: ${info.lastError}"
                            else -> "Not downloaded"
                        }
                    }",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            when {
                info?.isDownloading == true -> CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                info?.isDownloaded == true -> IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete ${spec.displayName}")
                }
                else -> OutlinedButton(onClick = onDownload) {
                    Text("Download")
                }
            }
        }
    }
}

private fun formatMb(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
