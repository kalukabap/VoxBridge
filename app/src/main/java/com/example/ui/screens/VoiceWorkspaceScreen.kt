package com.example.ui.screens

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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.SupportedLanguages
import com.example.core.model.TranscriptSegment
import com.example.export.TranscriptExporter
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.components.EngineStatusBanner
import com.example.ui.components.LanguageRouteSelector
import com.example.ui.viewmodel.VoxBridgeUiState

@Composable
fun VoiceWorkspaceScreen(
    state: VoxBridgeUiState,
    onToggleMic: () -> Unit,
    onSetInputLangs: (List<String>) -> Unit,
    onSelectTargetLang: (String) -> Unit,
    onDownloadMlKitModel: (String) -> Unit,
    onToggleTranslation: (Boolean) -> Unit,
    onAddManualText: (String, String) -> Unit,
    onEditSegment: (String, String, String) -> Unit,
    onRetranslateAll: () -> Unit,
    onCopyText: (String) -> Unit,
    onInsertIntoEditor: (String) -> Unit,
    onClearWorkspace: () -> Unit,
    onExportTxtUri: (android.net.Uri) -> Unit,
    onShareTxt: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenNativeGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var draftText by remember { mutableStateOf("") }
    var draftSourceLang by remember(state.settings.selectedInputLanguages) {
        mutableStateOf(state.settings.selectedInputLanguages.firstOrNull() ?: "en")
    }
    var editingSegment by remember { mutableStateOf<TranscriptSegment?>(null) }

    val exportTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> uri?.let(onExportTxtUri) }

    val combinedOutput = remember(state.workspaceSegments, state.settings.enableTranslation) {
        state.workspaceSegments.joinToString(" ") { seg ->
            if (state.settings.enableTranslation && seg.translatedText.isNotBlank()) {
                seg.translatedText
            } else {
                seg.originalText
            }
        }.trim()
    }

    val installedCount = remember(state.modelCatalogItems) {
        state.modelCatalogItems.count { it.installed?.isValid == true }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Voice Workspace", style = MaterialTheme.typography.headlineMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Translate", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(6.dp))
                    Switch(
                        checked = state.settings.enableTranslation,
                        onCheckedChange = onToggleTranslation,
                        modifier = Modifier.testTag("workspace_translate_switch")
                    )
                }
            }
        }

        item {
            EngineStatusBanner(
                state = state.engineState,
                onOpenModels = onOpenModels,
                onOpenNativeGuide = onOpenNativeGuide,
                installedPacksCount = installedCount,
                isNativeLoaded = state.isNativeLoaded
            )
        }

        item {
            LanguageRouteSelector(
                selectedInputs = state.settings.selectedInputLanguages,
                fixedTarget = state.settings.fixedTargetLanguage,
                translationEnabled = state.settings.enableTranslation,
                availableInputLanguages = state.availableInputLanguages,
                installedInputCodes = state.installedInputLanguageCodes,
                availableTargetLanguages = state.availableTargetLanguages,
                mlKitStates = state.mlKitModels,
                onSetInputLanguages = onSetInputLangs,
                onSelectTarget = onSelectTargetLang,
                onDownloadTargetModel = onDownloadMlKitModel
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AudioWaveformVisualizer(
                        frame = state.audioLevel,
                        isListening = state.isListening
                    )
                    if (state.isProcessing) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    state.pipelineMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onToggleMic,
                            colors = if (state.isListening) {
                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("workspace_mic_btn")
                        ) {
                            Icon(
                                imageVector = if (state.isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.isListening) "Stop Recording" else "Start Dictation")
                        }
                        FilledTonalButton(
                            onClick = onRetranslateAll,
                            enabled = state.workspaceSegments.isNotEmpty() && state.settings.enableTranslation,
                            modifier = Modifier.testTag("workspace_retranslate_btn")
                        ) {
                            Icon(Icons.Filled.Translate, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Translate")
                        }
                    }
                }
            }
        }

        // Manual text / offline ML Kit verification composer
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
                        text = "Manual Input / Sequence Test (ML Kit Offline Translation)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        label = { Text("Enter or paste speech text in ${SupportedLanguages.displayLabel(draftSourceLang)}") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("workspace_manual_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        var langMenu by remember { mutableStateOf(false) }
                        OutlinedButton(onClick = { langMenu = true }) {
                            Text("Source: ${draftSourceLang.uppercase()}")
                        }
                        DropdownMenu(expanded = langMenu, onDismissRequest = { langMenu = false }) {
                            state.settings.selectedInputLanguages.forEach { code ->
                                DropdownMenuItem(
                                    text = { Text("${code.uppercase()} · ${SupportedLanguages.displayLabel(code)}") },
                                    onClick = {
                                        draftSourceLang = code
                                        langMenu = false
                                    }
                                )
                            }
                        }
                        Button(
                            onClick = {
                                onAddManualText(draftText, draftSourceLang)
                                draftText = ""
                            },
                            enabled = draftText.isNotBlank(),
                            modifier = Modifier.testTag("workspace_add_translate_btn")
                        ) {
                            Text(if (state.settings.enableTranslation) "Add & Translate" else "Add Segment")
                        }
                    }
                }
            }
        }

        if (state.workspaceSegments.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onCopyText(combinedOutput) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("workspace_copy_all_btn")
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Copy")
                    }
                    OutlinedButton(
                        onClick = { onInsertIntoEditor(combinedOutput) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("workspace_insert_btn")
                    ) {
                        Icon(Icons.Filled.Keyboard, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Insert")
                    }
                    IconButton(
                        onClick = { exportTxtLauncher.launch("voxbridge_transcript.txt") },
                        modifier = Modifier.testTag("workspace_export_btn")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = "Export TXT")
                    }
                    IconButton(
                        onClick = onClearWorkspace,
                        modifier = Modifier.testTag("workspace_clear_btn")
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear segments")
                    }
                }
            }
        }

        items(state.workspaceSegments, key = { it.id }) { seg ->
            SegmentCard(
                segment = seg,
                onEdit = { editingSegment = seg },
                onCopy = {
                    val out = seg.translatedText.ifBlank { seg.originalText }
                    onCopyText(out)
                },
                onInsert = {
                    val out = seg.translatedText.ifBlank { seg.originalText }
                    onInsertIntoEditor(out)
                }
            )
        }
    }

    editingSegment?.let { seg ->
        SegmentEditDialog(
            segment = seg,
            candidateLanguages = (state.settings.selectedInputLanguages + seg.detectedLanguageCode).distinct(),
            onDismiss = { editingSegment = null },
            onSave = { newText, newLang ->
                onEditSegment(seg.id, newText, newLang)
                editingSegment = null
            }
        )
    }
}

@Composable
fun SegmentCard(
    segment: TranscriptSegment,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onInsert: () -> Unit
) {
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(
                        onClick = onEdit,
                        label = {
                            Text(
                                "${segment.detectedLanguageCode.uppercase()} ${(segment.languageConfidence * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                    if (segment.isLanguageUncertain) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = "Low language confidence, tap to correct",
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    Text(
                        text = "${TranscriptExporter.formatDisplayTimestamp(segment.startMs)} - ${TranscriptExporter.formatDisplayTimestamp(segment.endMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit segment")
                    }
                    IconButton(onClick = onCopy) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy segment")
                    }
                    IconButton(onClick = onInsert) {
                        Icon(Icons.Filled.Keyboard, contentDescription = "Insert via IME")
                    }
                }
            }
            Text(text = segment.originalText, style = MaterialTheme.typography.bodyLarge)
            if (segment.translatedText.isNotBlank()) {
                Text(
                    text = "→ [${segment.targetLanguageCode.uppercase()}] ${segment.translatedText}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun SegmentEditDialog(
    segment: TranscriptSegment,
    candidateLanguages: List<String>,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var text by remember(segment.id) { mutableStateOf(segment.originalText) }
    var lang by remember(segment.id) { mutableStateOf(segment.detectedLanguageCode) }
    var showMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Correct Segment & Language") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Transcript Text") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = { showMenu = true }) {
                    Text("Spoken Language: ${SupportedLanguages.displayLabel(lang)} (${lang.uppercase()})")
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    SupportedLanguages.all.forEach { spec ->
                        DropdownMenuItem(
                            text = { Text("${spec.code.uppercase()} · ${spec.displayName}") },
                            onClick = {
                                lang = spec.code
                                showMenu = false
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(text, lang) }) {
                Text("Save & Retranslate")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
