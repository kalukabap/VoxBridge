package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.engine.TranslationModelInfo
import com.example.core.model.AudioLevelFrame
import com.example.core.model.EngineRuntimeState
import com.example.core.model.LanguageSpec
import com.example.core.model.SupportedLanguages
import com.example.core.model.ToolModuleDescriptor

@Composable
fun HeroPlatformBanner(
    title: String,
    subtitle: String,
    statusLabel: String,
    isReady: Boolean,
    modifier: Modifier = Modifier
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_vox_hero_1798819444242)
    } else null

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
    ) {
        AsyncImage(
            model = R.drawable.img_vox_hero_1798819444242,
            contentDescription = "VoxBridge acoustic platform banner",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 7.5f)
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xE608141E),
                            Color(0xB30B1D2C),
                            Color(0x4D0B1D2C)
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                color = if (isReady) Color(0xCC0D9488) else Color(0xCCB45309),
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFCBD5E1),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AudioWaveformVisualizer(
    frame: AudioLevelFrame,
    isListening: Boolean,
    modifier: Modifier = Modifier
) {
    val history = remember { mutableStateListOf<Float>().apply { repeat(36) { add(0.08f) } } }
    val normalized = if (isListening) (frame.rms * 6.5f).coerceIn(0.10f, 1.0f) else 0.08f
    if (history.isNotEmpty()) {
        history.removeAt(0)
        history.add(normalized)
    }

    val activeColor = MaterialTheme.colorScheme.primary
    val idleColor = MaterialTheme.colorScheme.surfaceVariant
    val barColor by animateColorAsState(
        targetValue = if (isListening && frame.isSpeechActive) activeColor else activeColor.copy(alpha = 0.45f),
        label = "waveformColor"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
    ) {
        val count = history.size
        val slotWidth = size.width / count
        val barWidth = slotWidth * 0.56f
        val midY = size.height / 2f
        history.forEachIndexed { idx, amp ->
            val barH = maxOf(6f, size.height * amp)
            val left = idx * slotWidth + (slotWidth - barWidth) / 2f
            drawRoundRect(
                color = if (isListening) barColor else idleColor,
                topLeft = Offset(left, midY - barH / 2f),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun EngineStatusBanner(
    state: EngineRuntimeState,
    onOpenModels: () -> Unit,
    onOpenNativeGuide: () -> Unit,
    installedPacksCount: Int = 0,
    isNativeLoaded: Boolean = state !is EngineRuntimeState.NativeLibraryMissing,
    modifier: Modifier = Modifier
) {
    val isReady = state is EngineRuntimeState.Ready
    val containerColor = if (isReady) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = if (isReady) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isReady) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = if (isReady) "Engine ready" else "Setup required",
                    tint = contentColor
                )
                Text(
                    text = when (state) {
                        EngineRuntimeState.Ready -> "TinyASR INT4 + ML Kit Offline Ready"
                        is EngineRuntimeState.NativeLibraryMissing -> "Native ARM64 TinyASR Library Not Bundled"
                        is EngineRuntimeState.HelperModelsMissing -> "Helper Models Needed (${state.missingHelpers.joinToString { it.fileName }})"
                        is EngineRuntimeState.SpeechPacksMissing -> "Speech Packs Missing (${state.missingLanguages.joinToString { SupportedLanguages.displayLabel(it) }})"
                        is EngineRuntimeState.Error -> state.message
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor
                )
            }

            // Explicit separation of Native Runtime vs Installed Model Files
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (isNativeLoaded) "Inference: ARM64 JNI Ready" else "Inference: JNI Missing",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Installed Packs: $installedPacksCount",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (!isReady) {
                Text(
                    text = when (state) {
                        is EngineRuntimeState.NativeLibraryMissing ->
                            "libtinyasr_jni.so is not bundled in this build. Use the GitHub Actions workflow or native/build_tinyasr_android.sh to package ARM64 inference. ML Kit translation, .tzf.gz import, IME insertion, and audio decoding remain active."
                        is EngineRuntimeState.HelperModelsMissing ->
                            "Import or auto-download Silero VAD and TinyLID in Model Manager to enable multi-language detection."
                        is EngineRuntimeState.SpeechPacksMissing ->
                            "Import .tzf.gz packs via Document Picker or download them in Model Manager."
                        is EngineRuntimeState.Error -> state.message
                        EngineRuntimeState.Ready -> ""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.9f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenModels,
                        modifier = Modifier.testTag("status_open_models_btn")
                    ) {
                        Text("Model Manager")
                    }
                    if (state is EngineRuntimeState.NativeLibraryMissing) {
                        OutlinedButton(
                            onClick = onOpenNativeGuide,
                            modifier = Modifier.testTag("status_open_native_guide_btn")
                        ) {
                            Text("Build CI / NDK")
                        }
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
    availableInputLanguages: List<LanguageSpec> = SupportedLanguages.all,
    installedInputCodes: Set<String> = emptySet(),
    availableTargetLanguages: List<LanguageSpec> = SupportedLanguages.all,
    mlKitStates: Map<String, TranslationModelInfo> = emptyMap(),
    onSetInputLanguages: ((List<String>) -> Unit)? = null,
    onToggleInput: ((String) -> Unit)? = null,
    onSelectTarget: (String) -> Unit,
    onDownloadTargetModel: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showInputDialog by remember { mutableStateOf(false) }
    var showTargetDialog by remember { mutableStateOf(false) }

    val targetSpec = remember(fixedTarget, availableTargetLanguages) {
        availableTargetLanguages.firstOrNull { it.code == SupportedLanguages.normalizeCode(fixedTarget) }
            ?: SupportedLanguages.specForCode(fixedTarget)
    }
    val targetMlInfo = mlKitStates[SupportedLanguages.normalizeCode(fixedTarget)]

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Input Speech Languages (${selectedInputs.size} active · ${availableInputLanguages.size} TinyASR)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "Derived from TinyASR manifest & installed .tzf packs",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { showInputDialog = true },
                    modifier = Modifier.testTag("open_input_lang_dialog_btn")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Choose")
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                selectedInputs.forEach { code ->
                    val spec = availableInputLanguages.firstOrNull { it.code == code }
                        ?: SupportedLanguages.specForCode(code)
                    val isInstalled = spec.code in installedInputCodes
                    FilterChip(
                        selected = true,
                        onClick = { showInputDialog = true },
                        label = {
                            Text(
                                "${spec.code.uppercase()} · ${spec.displayName}" +
                                    if (isInstalled) " ✓" else ""
                            )
                        },
                        modifier = Modifier.testTag("selected_input_chip_${spec.code}")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowForward,
                        contentDescription = "Translates into",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = if (translationEnabled) {
                                "Target Output: ${targetSpec.displayName} (${targetSpec.nativeName})"
                            } else {
                                "Original-Language Dictation (Translation Off)"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (translationEnabled) {
                            val mlStatusText = when {
                                targetMlInfo == null -> "ML Kit (${availableTargetLanguages.size} languages)"
                                targetMlInfo.isDownloading -> "Downloading offline ML Kit model..."
                                targetMlInfo.isDownloaded -> "ML Kit offline model ready"
                                targetMlInfo.lastError != null -> "Download error: ${targetMlInfo.lastError}"
                                else -> "Offline model needed (${targetSpec.code.uppercase()})"
                            }
                            Text(
                                text = mlStatusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (targetMlInfo?.isDownloaded == true) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
                if (translationEnabled) {
                    OutlinedButton(
                        onClick = { showTargetDialog = true },
                        modifier = Modifier.testTag("open_target_lang_dialog_btn")
                    ) {
                        Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(targetSpec.code.uppercase())
                    }
                }
            }

            if (translationEnabled && targetMlInfo != null && !targetMlInfo.isDownloaded && onDownloadTargetModel != null) {
                OutlinedButton(
                    onClick = { onDownloadTargetModel(targetSpec.code) },
                    enabled = !targetMlInfo.isDownloading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("download_active_target_mlkit_btn")
                ) {
                    if (targetMlInfo.isDownloading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Downloading ${targetSpec.displayName} ML Kit Model...")
                    } else {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download Offline ${targetSpec.displayName} Model")
                    }
                }
            }
        }
    }

    if (showInputDialog) {
        InputLanguagePickerDialog(
            availableLanguages = availableInputLanguages,
            installedInputCodes = installedInputCodes,
            initialSelected = selectedInputs,
            onDismiss = { showInputDialog = false },
            onConfirm = { newSelection ->
                if (onSetInputLanguages != null) {
                    onSetInputLanguages(newSelection)
                } else if (onToggleInput != null) {
                    val toToggle = (selectedInputs - newSelection.toSet()) + (newSelection - selectedInputs.toSet())
                    toToggle.forEach(onToggleInput)
                }
                showInputDialog = false
            }
        )
    }

    if (showTargetDialog) {
        TargetLanguagePickerDialog(
            availableLanguages = availableTargetLanguages,
            selectedTarget = fixedTarget,
            mlKitStates = mlKitStates,
            onDismiss = { showTargetDialog = false },
            onSelectTarget = { code ->
                onSelectTarget(code)
                showTargetDialog = false
            },
            onDownloadModel = onDownloadTargetModel
        )
    }
}

@Composable
fun InputLanguagePickerDialog(
    availableLanguages: List<LanguageSpec>,
    installedInputCodes: Set<String>,
    initialSelected: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("ALL") } // ALL, INSTALLED, SELECTED
    var draftSelection by remember(initialSelected) { mutableStateOf(initialSelected.toList()) }

    val filtered = remember(availableLanguages, query, filterMode, draftSelection, installedInputCodes) {
        val q = query.trim().lowercase()
        availableLanguages.filter { spec ->
            val matchesFilter = when (filterMode) {
                "INSTALLED" -> spec.code in installedInputCodes
                "SELECTED" -> spec.code in draftSelection
                else -> true
            }
            val matchesQuery = q.isEmpty() ||
                spec.displayName.lowercase().contains(q) ||
                spec.nativeName.lowercase().contains(q) ||
                spec.code.lowercase().contains(q) ||
                spec.defaultPackId.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Input Speech Languages (${draftSelection.size} selected)")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search Bengali, Hindi, Chinese, code...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_lang_search_field")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = filterMode == "ALL",
                        onClick = { filterMode = "ALL" },
                        label = { Text("All (${availableLanguages.size})") }
                    )
                    FilterChip(
                        selected = filterMode == "INSTALLED",
                        onClick = { filterMode = "INSTALLED" },
                        label = { Text("Installed (${installedInputCodes.size})") }
                    )
                    FilterChip(
                        selected = filterMode == "SELECTED",
                        onClick = { filterMode = "SELECTED" },
                        label = { Text("Selected (${draftSelection.size})") }
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 360.dp)
                        .testTag("input_lang_dialog_list")
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                text = "No languages match '$query'. Sync TinyASR catalog or import a .tzf.gz pack.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        items(filtered, key = { it.code }) { spec ->
                            val checked = spec.code in draftSelection
                            val installed = spec.code in installedInputCodes
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable(role = Role.Checkbox) {
                                        draftSelection = if (checked) {
                                            if (draftSelection.size > 1) draftSelection - spec.code else draftSelection
                                        } else {
                                            draftSelection + spec.code
                                        }
                                    }
                                    .padding(horizontal = 4.dp, vertical = 6.dp)
                                    .testTag("input_lang_row_${spec.code}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = null
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${spec.displayName} · ${spec.nativeName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${spec.code.uppercase()} · Pack: ${spec.defaultPackId}" +
                                            if (installed) " · Installed" else " · Manifest",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(draftSelection) },
                modifier = Modifier.testTag("input_lang_done_btn")
            ) {
                Text("Apply (${draftSelection.size})")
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
fun TargetLanguagePickerDialog(
    availableLanguages: List<LanguageSpec>,
    selectedTarget: String,
    mlKitStates: Map<String, TranslationModelInfo>,
    onDismiss: () -> Unit,
    onSelectTarget: (String) -> Unit,
    onDownloadModel: ((String) -> Unit)?
) {
    var query by remember { mutableStateOf("") }
    var onlyDownloaded by remember { mutableStateOf(false) }
    val normalizedSelected = SupportedLanguages.normalizeCode(selectedTarget)

    val filtered = remember(availableLanguages, query, onlyDownloaded, mlKitStates) {
        val q = query.trim().lowercase()
        availableLanguages.filter { spec ->
            val dl = mlKitStates[spec.code]?.isDownloaded == true
            val matchesFilter = !onlyDownloaded || dl
            val matchesQuery = q.isEmpty() ||
                spec.displayName.lowercase().contains(q) ||
                spec.nativeName.lowercase().contains(q) ||
                spec.code.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Target Translation Language (${availableLanguages.size} ML Kit)")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search Chinese, Bengali, Japanese, Spanish...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("target_lang_search_field")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !onlyDownloaded,
                        onClick = { onlyDownloaded = false },
                        label = { Text("All (${availableLanguages.size})") }
                    )
                    FilterChip(
                        selected = onlyDownloaded,
                        onClick = { onlyDownloaded = true },
                        label = {
                            val count = availableLanguages.count { mlKitStates[it.code]?.isDownloaded == true }
                            Text("Offline Ready ($count)")
                        }
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 360.dp)
                        .testTag("target_lang_dialog_list")
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                text = "No ML Kit target languages match '$query'.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        items(filtered, key = { it.code }) { spec ->
                            val selected = spec.code == normalizedSelected
                            val info = mlKitStates[spec.code]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable(role = Role.RadioButton) { onSelectTarget(spec.code) }
                                    .padding(horizontal = 4.dp, vertical = 6.dp)
                                    .testTag("target_lang_row_${spec.code}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = null
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${spec.displayName} · ${spec.nativeName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when {
                                            info?.isDownloading == true -> "${spec.code.uppercase()} · Downloading..."
                                            info?.isDownloaded == true -> "${spec.code.uppercase()} · Offline Ready"
                                            info?.lastError != null -> "${spec.code.uppercase()} · Error: ${info.lastError}"
                                            else -> "${spec.code.uppercase()} · Tap Download for offline"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (info?.isDownloaded == true) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                if (onDownloadModel != null && info?.isDownloaded != true) {
                                    IconButton(
                                        onClick = { onDownloadModel(spec.code) },
                                        enabled = info?.isDownloading != true,
                                        modifier = Modifier.testTag("target_lang_download_${spec.code}")
                                    ) {
                                        if (info?.isDownloading == true) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.CloudDownload,
                                                contentDescription = "Download ${spec.displayName} offline model",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                } else if (info?.isDownloaded == true) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Offline ready",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .padding(end = 12.dp)
                                            .size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("target_lang_close_btn")
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
fun ModularToolCard(
    tool: ToolModuleDescriptor,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tool_card_${tool.id}")
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = onOpen,
                        label = { Text(tool.badge, style = MaterialTheme.typography.labelSmall) }
                    )
                    Text(
                        text = tool.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = tool.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = tool.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.testTag("favorite_btn_${tool.id}")
            ) {
                Icon(
                    imageVector = if (tool.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (tool.isFavorite) "Remove from favorites" else "Pin to favorites",
                    tint = if (tool.isFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
