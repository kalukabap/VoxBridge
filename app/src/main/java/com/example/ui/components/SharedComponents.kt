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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.model.AudioLevelFrame
import com.example.core.model.EngineRuntimeState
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

            if (!isReady) {
                Text(
                    text = when (state) {
                        is EngineRuntimeState.NativeLibraryMissing ->
                            "AI Studio builds the Android APK without NDK/Rust. Compile libtinyasr_jni.so locally via native/build_tinyasr_android.sh for on-device ASR. Offline ML Kit translation, .tzf.gz import, IME insertion, and audio decoding work right now."
                        is EngineRuntimeState.HelperModelsMissing ->
                            "Import or download Silero VAD and TinyLID in Model Manager to enable multi-language detection."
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
                            Text("Native Setup")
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
    onToggleInput: (String) -> Unit,
    onSelectTarget: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Input Speech Languages (Multi-Select → TinyLID per utterance)",
                style = MaterialTheme.typography.labelLarge
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SupportedLanguages.all.take(10).forEach { spec ->
                    val selected = spec.code in selectedInputs
                    FilterChip(
                        selected = selected,
                        onClick = { onToggleInput(spec.code) },
                        label = { Text("${spec.code.uppercase()} · ${spec.displayName}") },
                        modifier = Modifier.testTag("input_lang_chip_${spec.code}")
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.ArrowForward,
                    contentDescription = "Translates into",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (translationEnabled) {
                        "Fixed Target Output: ${SupportedLanguages.displayLabel(fixedTarget)} (${fixedTarget.uppercase()})"
                    } else {
                        "Original-Language Dictation (Translation Off)"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (translationEnabled) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SupportedLanguages.all.forEach { spec ->
                        val active = spec.code == fixedTarget
                        FilterChip(
                            selected = active,
                            onClick = { onSelectTarget(spec.code) },
                            label = { Text("${spec.code.uppercase()} ${spec.nativeName}") },
                            modifier = Modifier.testTag("target_lang_chip_${spec.code}")
                        )
                    }
                }
            }
        }
    }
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
