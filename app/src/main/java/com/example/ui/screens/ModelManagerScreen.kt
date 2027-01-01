package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.engine.TranslationModelInfo
import com.example.core.model.InstalledModelPack
import com.example.core.model.ModelManifestEntry
import com.example.core.model.ModelPackStatus
import com.example.models.ModelCatalogItemUi
import com.example.ui.viewmodel.VoxBridgeUiState

@Composable
fun ModelManagerScreen(
    state: VoxBridgeUiState,
    onImportUri: (Uri, ModelManifestEntry?) -> Unit,
    onSyncCatalog: () -> Unit,
    onDownloadCatalogPack: (ModelManifestEntry) -> Unit,
    onDeleteInstalledPack: (InstalledModelPack) -> Unit,
    onDownloadMlKit: (String) -> Unit,
    onDeleteMlKit: (String) -> Unit,
    onOpenNativeGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var pendingTargetEntry by remember { mutableStateOf<ModelManifestEntry?>(null) }

    val packPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportUri(uri, pendingTargetEntry)
        }
        pendingTargetEntry = null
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
                text = { Text("ML Kit Translation") },
                modifier = Modifier.testTag("tab_mlkit_models")
            )
        }

        if (selectedTab == 0) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (state.isNativeLoaded) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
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
                                        "ARM64 TinyASR JNI Loaded"
                                    } else {
                                        "ARM64 TinyASR JNI Not Yet Bundled"
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Text(
                                text = "Import .tzf.gz packs via Document Picker or sync upstream TelegramMessenger/TinyASR models.json. Files are gunzipped, SHA-256 verified, and stored offline.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        pendingTargetEntry = null
                                        packPicker.launch(arrayOf("*/*"))
                                    },
                                    modifier = Modifier.testTag("import_tzf_btn")
                                ) {
                                    Icon(Icons.Filled.FileOpen, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Import .tzf.gz")
                                }
                                OutlinedButton(
                                    onClick = onSyncCatalog,
                                    modifier = Modifier.testTag("sync_manifest_btn")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Sync Catalog")
                                }
                            }
                            if (!state.isNativeLoaded) {
                                FilledTonalButton(
                                    onClick = onOpenNativeGuide,
                                    modifier = Modifier.testTag("models_native_guide_btn")
                                ) {
                                    Text("View ARM64 Native Build Guide")
                                }
                            }
                        }
                    }
                }

                items(state.modelCatalogItems, key = { it.manifest.id }) { item ->
                    TinyAsrPackCard(
                        item = item,
                        onImportForSlot = {
                            pendingTargetEntry = item.manifest
                            packPicker.launch(arrayOf("*/*"))
                        },
                        onDownload = { onDownloadCatalogPack(item.manifest) },
                        onDelete = { item.installed?.let(onDeleteInstalledPack) }
                    )
                }
            }
        } else {
            val mlKitList = state.mlKitModels.values.toList()
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(
                        text = "Download offline Google ML Kit translation models once; translations run completely offline afterward (including Airplane Mode).",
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
                    text = "SHA-256: ${inst.sha256.take(16)}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (item.status == ModelPackStatus.DOWNLOADING || item.status == ModelPackStatus.VERIFYING) {
                LinearProgressIndicator(
                    progress = { item.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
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
                        (item.status == ModelPackStatus.NOT_INSTALLED || item.status == ModelPackStatus.UPDATE_AVAILABLE)
                    ) {
                        FilledTonalButton(
                            onClick = onDownload,
                            modifier = Modifier.testTag("download_pack_${item.manifest.id}")
                        ) {
                            Icon(Icons.Filled.CloudDownload, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(if (item.status == ModelPackStatus.UPDATE_AVAILABLE) "Update" else "Download")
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
                Text(
                    text = "${info.displayName} (${info.languageCode.uppercase()})",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = when {
                        info.isDownloading -> "Downloading offline model…"
                        info.isDownloaded -> "Downloaded for offline translation"
                        else -> "Not downloaded yet"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (info.isDownloaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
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
                    Text(if (info.isDownloading) "Downloading…" else "Download")
                }
            }
        }
    }
}
