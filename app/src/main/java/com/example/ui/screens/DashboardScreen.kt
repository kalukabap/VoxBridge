package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.KeyboardVoice
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SettingsInputComponent
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.EngineRuntimeState
import com.example.core.model.SupportedLanguages
import com.example.engine.tinyasr.TinyAsrNativeBridge
import com.example.ui.components.EngineStatusBanner
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.MidnightSlate
import com.example.ui.theme.SkyLight
import com.example.ui.theme.TealAccent
import com.example.ui.viewmodel.VoxBridgeUiState

@Composable
fun DashboardScreen(
    state: VoxBridgeUiState,
    onOpenTool: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onStartOverlay: () -> Unit,
    onStopOverlay: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenNativeGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val installedCount = state.modelCatalogItems.count { it.installed?.isValid == true }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("dashboard_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .background(
                        brush = Brush.linearGradient(listOf(DeepNavy, MidnightSlate)),
                        shape = MaterialTheme.shapes.large
                    )
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "VoxBridge Platform",
                                style = MaterialTheme.typography.headlineMedium,
                                color = SkyLight
                            )
                            Text(
                                text = "Modular Offline Voice & Translation Platform",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                        Surface(
                            color = if (state.isNativeLoaded) TealAccent.copy(alpha = 0.22f)
                            else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = if (state.isNativeLoaded) {
                                    "ARM64 v${TinyAsrNativeBridge.libraryVersion()}"
                                } else {
                                    "No JNI"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (state.isNativeLoaded) TealAccent else SkyLight,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Text(
                        text = "Route: ${
                            state.settings.selectedInputLanguages.joinToString(" + ") { it.uppercase() }
                        } → ${
                            if (state.settings.enableTranslation) {
                                SupportedLanguages.displayLabel(state.settings.fixedTargetLanguage)
                            } else {
                                "Original Dictation"
                            }
                        }",
                        style = MaterialTheme.typography.labelMedium,
                        color = SkyLight
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (state.isOverlayRunning) onStopOverlay() else onStartOverlay()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_overlay_btn")
                        ) {
                            Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.isOverlayRunning) "Stop Floating Mic" else "Floating Mic",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenModels,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_models_btn")
                        ) {
                            Text(
                                text = "Models ($installedCount)",
                                color = Color(0xFFE2E8F0),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    label = "Native JNI",
                    value = if (state.isNativeLoaded) "ARM64 Loaded" else "Missing",
                    ok = state.isNativeLoaded,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Speech Packs",
                    value = "${state.installedInputLanguageCodes.size} langs",
                    ok = state.installedInputLanguageCodes.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Runtime",
                    value = if (state.engineState is EngineRuntimeState.Ready) "Ready" else "Setup",
                    ok = state.engineState is EngineRuntimeState.Ready,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Text(
                text = "Utility Modules",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(state.tools, key = { it.id }) { tool ->
            val icon = when (tool.id) {
                "voice_workspace" -> Icons.Filled.KeyboardVoice
                "overlay_ime" -> Icons.Filled.SettingsInputComponent
                "audio_file" -> Icons.Filled.AudioFile
                else -> Icons.Filled.FolderZip
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenTool(tool.id) }
                    .testTag("tool_card_${tool.id}"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = tool.title,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = tool.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            AssistChip(
                                onClick = { onOpenTool(tool.id) },
                                label = { Text(tool.badge, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tool.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onToggleFavorite(tool.id) }) {
                        Icon(
                            imageVector = if (tool.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = "Favorite ${tool.title}",
                            tint = if (tool.isFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Open ${tool.title}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    ok: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = if (ok) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = if (ok) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
