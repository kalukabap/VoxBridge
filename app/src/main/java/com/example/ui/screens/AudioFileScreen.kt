package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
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
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.TranscriptSegment
import com.example.ui.components.EngineStatusBanner
import com.example.ui.viewmodel.VoxBridgeUiState

@Composable
fun AudioFileScreen(
    state: VoxBridgeUiState,
    onTranscribeFile: (Uri, String) -> Unit,
    onEditSegment: (String, String, String) -> Unit,
    onCopyText: (String) -> Unit,
    onInsertIntoEditor: (String) -> Unit,
    onExportFileUri: (Uri, Boolean) -> Unit,
    onShareFile: (Boolean) -> Unit,
    onOpenModels: () -> Unit,
    onOpenNativeGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var editingSegment by remember { mutableStateOf<TranscriptSegment?>(null) }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                ?: uri.lastPathSegment
                ?: "audio_clip"
            onTranscribeFile(uri, name)
        }
    }

    val exportTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> uri?.let { onExportFileUri(it, false) } }

    val exportSrtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-subrip")
    ) { uri -> uri?.let { onExportFileUri(it, true) } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Audio File Transcriber", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "Decode WAV/MP3/M4A/OGG to 16 kHz mono PCM, transcribe with timestamps, edit & export TXT/SRT.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            EngineStatusBanner(
                state = state.engineState,
                onOpenModels = onOpenModels,
                onOpenNativeGuide = onOpenNativeGuide,
                installedPacksCount = state.modelCatalogItems.count { it.installed?.isValid == true },
                isNativeLoaded = state.isNativeLoaded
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
                    Button(
                        onClick = { audioPicker.launch(arrayOf("audio/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pick_audio_file_btn")
                    ) {
                        Icon(Icons.Filled.AudioFile, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (state.fileState.selectedFileName.isBlank()) "Select Audio File"
                            else "File: ${state.fileState.selectedFileName}"
                        )
                    }

                    if (state.fileState.isDecoding || state.fileState.isTranscribing) {
                        LinearProgressIndicator(
                            progress = { state.fileState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    state.fileState.statusMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (state.fileState.segments.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { exportTxtLauncher.launch("transcript.txt") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_txt_btn")
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Export TXT")
                            }
                            FilledTonalButton(
                                onClick = { exportSrtLauncher.launch("subtitles.srt") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_srt_btn")
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Export SRT")
                            }
                        }
                        OutlinedButton(
                            onClick = { onShareFile(true) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("share_srt_btn")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Share Subtitles (.srt)")
                        }
                    }
                }
            }
        }

        items(state.fileState.segments, key = { it.id }) { seg ->
            SegmentCard(
                segment = seg,
                onEdit = { editingSegment = seg },
                onCopy = { onCopyText(seg.translatedText.ifBlank { seg.originalText }) },
                onInsert = { onInsertIntoEditor(seg.translatedText.ifBlank { seg.originalText }) }
            )
        }
    }

    editingSegment?.let { seg ->
        SegmentEditDialog(
            segment = seg,
            candidateLanguages = state.settings.selectedInputLanguages,
            onDismiss = { editingSegment = null },
            onSave = { newText, newLang ->
                onEditSegment(seg.id, newText, newLang)
                editingSegment = null
            }
        )
    }
}
