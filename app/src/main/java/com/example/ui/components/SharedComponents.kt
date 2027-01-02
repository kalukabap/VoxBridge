package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.engine.TranslationModelInfo
import com.example.core.model.AudioLevelFrame
import com.example.core.model.EngineRuntimeState
import com.example.core.model.LanguageSpec
import com.example.core.model.SupportedLanguages
import com.example.engine.tinyasr.TinyAsrNativeBridge
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun EngineStatusBanner(
    state: EngineRuntimeState,
    onOpenModels: () -> Unit,
    onOpenNativeGuide: () -> Unit,
    installedPacksCount: Int,
    isNativeLoaded: Boolean,
    modifier: Modifier = Modifier
) {
    val isReady = state is EngineRuntimeState.Ready
    val containerColor = if (isReady) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
    }

    val (title, subtitle) = when (state) {
        EngineRuntimeState.Ready ->
            "TinyASR ARM64 v${TinyAsrNativeBridge.libraryVersion()} Ready" to
                "$installedPacksCount verified models/helpers installed for offline inference."
        is EngineRuntimeState.NativeLibraryMissing ->
            "Native ARM64 TinyASR Missing" to state.reason.ifBlank {
                "libtinyasr_jni.so is not bundled in this build."
            }
        is EngineRuntimeState.HelperModelsMissing ->
            "Core Helper Models Needed" to
                "Missing ${state.missingHelpers.joinToString(", ") { it.displayName }}. Install in Model Manager."
        is EngineRuntimeState.SpeechPacksMissing ->
            "Speech Language Pack Needed" to
                "Install .tzf.gz packs for: ${state.missingLanguages.joinToString(", ") { SupportedLanguages.displayLabel(it) }}"
        is EngineRuntimeState.Error ->
            "Runtime Notice" to state.message
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isReady) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                    contentDescription = title,
                    tint = if (isReady) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!isReady) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isNativeLoaded) {
                        OutlinedButton(
                            onClick = onOpenNativeGuide,
                            modifier = Modifier.testTag("banner_native_guide_btn")
                        ) {
                            Text("Native Setup")
                        }
                    }
                    Button(
                        onClick = onOpenModels,
                        modifier = Modifier.testTag("banner_open_models_btn")
                    ) {
                        Text("Open Model Manager")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguageRouteSelector(
    selectedInputs: List<String>,
    fixedTarget: String,
    translationEnabled: Boolean,
    availableInputLanguages: List<LanguageSpec>,
    installedInputCodes: Set<String>,
    availableTargetLanguages: List<LanguageSpec>,
    mlKitStates: Map<String, TranslationModelInfo>,
    onSetInputLanguages: (List<String>) -> Unit,
    onSelectTarget: (String) -> Unit,
    onDownloadTargetModel: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showInputDialog by remember { mutableStateOf(false) }
    var showTargetDialog by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Spoken Input Languages (${selectedInputs.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${availableInputLanguages.size} TinyASR manifest & installed languages",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = { showInputDialog = true },
                    modifier = Modifier.testTag("open_input_languages_dialog")
                ) {
                    Text("Choose")
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                selectedInputs.forEach { code ->
                    val norm = SupportedLanguages.normalizeCode(code)
                    val installed = norm in installedInputCodes
                    FilterChip(
                        selected = true,
                        onClick = { showInputDialog = true },
                        label = {
                            Text(
                                text = "${SupportedLanguages.displayLabel(norm)}${if (installed) "" else " (Missing)"}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showTargetDialog = true }
                    .padding(vertical = 4.dp)
                    .testTag("open_target_language_dialog"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Translate,
                        contentDescription = "Target translation language",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (translationEnabled) "Fixed ML Kit Target Language" else "Dictation Only (Translation Off)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val normTarget = SupportedLanguages.normalizeCode(fixedTarget)
                        val targetInfo = mlKitStates[normTarget]
                        Text(
                            text = if (translationEnabled) {
                                "${SupportedLanguages.displayLabel(normTarget)} (${normTarget.uppercase()})${
                                    when {
                                        targetInfo?.isDownloading == true -> " • Downloading"
                                        targetInfo?.isDownloaded == true -> " • Ready"
                                        else -> " • Tap to download"
                                    }
                                }"
                            } else {
                                "Keep original spoken text"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                OutlinedButton(onClick = { showTargetDialog = true }) {
                    Text("Change")
                }
            }
        }
    }

    if (showInputDialog) {
        MultiInputLanguageDialog(
            options = availableInputLanguages,
            installedCodes = installedInputCodes,
            initiallySelected = selectedInputs,
            onDismiss = { showInputDialog = false },
            onConfirm = { picked ->
                onSetInputLanguages(picked)
                showInputDialog = false
            }
        )
    }

    if (showTargetDialog) {
        SingleTargetLanguageDialog(
            targets = availableTargetLanguages,
            mlKitStates = mlKitStates,
            currentTarget = fixedTarget,
            onDownloadTargetModel = onDownloadTargetModel,
            onDismiss = { showTargetDialog = false },
            onSelectTarget = { code ->
                onSelectTarget(code)
                showTargetDialog = false
            }
        )
    }
}

@Composable
fun MultiInputLanguageDialog(
    options: List<LanguageSpec>,
    installedCodes: Set<String>,
    initiallySelected: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selected by remember(initiallySelected) {
        mutableStateOf(initiallySelected.map(SupportedLanguages::normalizeCode).toSet())
    }

    val filtered = remember(options, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) options
        else options.filter {
            it.displayName.lowercase().contains(q) ||
                it.nativeName.lowercase().contains(q) ||
                it.code.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Select Input Languages", style = MaterialTheme.typography.titleLarge)
                Text(
                    "All ${options.size} TinyASR manifest & installed languages",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_language_search"),
                    placeholder = { Text("Search Bengali, Hindi, Urdu, English...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 380.dp)
                        .testTag("input_language_list")
                ) {
                    items(filtered, key = { it.code }) { spec ->
                        val isChecked = spec.code in selected
                        val isInstalled = spec.code in installedCodes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = if (isChecked) {
                                        (selected - spec.code).ifEmpty { setOf(spec.code) }
                                    } else {
                                        selected + spec.code
                                    }
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    selected = if (checked) {
                                        selected + spec.code
                                    } else {
                                        (selected - spec.code).ifEmpty { setOf(spec.code) }
                                    }
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${spec.displayName} (${spec.nativeName})",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isChecked) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${spec.code} • ${if (isInstalled) "Pack installed" else "Requires ${spec.defaultPackId}.tzf.gz"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isInstalled) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selected.toList()) },
                modifier = Modifier.testTag("confirm_input_languages")
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Apply (${selected.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun SingleTargetLanguageDialog(
    targets: List<LanguageSpec>,
    mlKitStates: Map<String, TranslationModelInfo>,
    currentTarget: String,
    onDownloadTargetModel: (String) -> Unit,
    onDismiss: () -> Unit,
    onSelectTarget: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(targets, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) targets
        else targets.filter {
            it.displayName.lowercase().contains(q) ||
                it.nativeName.lowercase().contains(q) ||
                it.code.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Fixed Output Language", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Google ML Kit On-Device Translation (${targets.size} languages)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("target_language_search"),
                    placeholder = { Text("Search Chinese, English, Hindi, Bengali...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 380.dp)
                        .testTag("target_language_list")
                ) {
                    items(filtered, key = { it.code }) { spec ->
                        val info = mlKitStates[spec.code]
                        val isSelected = SupportedLanguages.normalizeCode(currentTarget) == spec.code
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectTarget(spec.code) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { onSelectTarget(spec.code) }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${spec.displayName} (${spec.nativeName})",
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${spec.code.uppercase()} • ${
                                        when {
                                            info?.isDownloading == true -> "Downloading offline model..."
                                            info?.isDownloaded == true -> "Downloaded offline"
                                            info?.lastError != null -> "Error: ${info.lastError}"
                                            else -> "Downloads automatically when selected"
                                        }
                                    }",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (info?.isDownloaded == true) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            if (info?.isDownloading == true) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else if (info?.isDownloaded == true) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Downloaded",
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                            } else {
                                IconButton(onClick = { onDownloadTargetModel(spec.code) }) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudDownload,
                                        contentDescription = "Download ${spec.displayName} model"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
fun AudioWaveformVisualizer(
    frame: AudioLevelFrame,
    isListening: Boolean,
    modifier: Modifier = Modifier
) {
    val activeColor = if (isListening && frame.isSpeechActive) {
        MaterialTheme.colorScheme.secondary
    } else if (isListening) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
        ) {
            val bars = 28
            val spacing = size.width / bars
            val barWidth = (spacing * 0.54f).coerceAtLeast(3f)
            val midY = size.height / 2f
            val amp = if (isListening) (frame.rms * 5f).coerceIn(0.10f, 1f) else 0.06f
            for (i in 0 until bars) {
                val wave = sin((i * 0.65) + (amp * 6.0)).toFloat()
                val factor = (0.24f + 0.76f * abs(wave)) * amp
                val halfH = (size.height * 0.44f * factor).coerceAtLeast(3f)
                val x = i * spacing + (spacing - barWidth) / 2f
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(x, midY - halfH),
                    size = Size(barWidth, halfH * 2f),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = when {
                    isListening && frame.isSpeechActive -> "Speech detected (16 kHz PCM)"
                    isListening -> "Listening..."
                    else -> "Microphone idle"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isListening) {
                Text(
                    text = "${frame.elapsedMs / 1000L}s",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
