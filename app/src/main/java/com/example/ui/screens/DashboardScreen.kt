package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.EngineRuntimeState
import com.example.core.model.SupportedLanguages
import com.example.ui.components.EngineStatusBanner
import com.example.ui.components.HeroPlatformBanner
import com.example.ui.components.ModularToolCard
import com.example.ui.viewmodel.VoxBridgeUiState

@Composable
fun DashboardScreen(
    state: VoxBridgeUiState,
    onNavigateTool: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenNativeGuide: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleFloatingPill: () -> Unit,
    onRequestMicAndDictate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val favorites = state.tools.filter { it.isFavorite }
    val inStr = state.settings.selectedInputLanguages.joinToString("+") { it.uppercase() }
    val outStr = if (state.settings.enableTranslation) {
        SupportedLanguages.normalizeCode(state.settings.fixedTargetLanguage).uppercase()
    } else "ORIG"

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "VoxBridge",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Modular Offline Voice & AI Platform",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("dashboard_settings_btn")
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = "Open settings")
                }
            }
        }

        item {
            HeroPlatformBanner(
                title = "Universal Voice Bridge",
                subtitle = "$inStr → $outStr · TinyASR INT4 + ML Kit Offline",
                statusLabel = if (state.engineState is EngineRuntimeState.Ready) {
                    "OFFLINE ENGINE READY"
                } else {
                    "MODULAR PLATFORM"
                },
                isReady = state.engineState is EngineRuntimeState.Ready
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRequestMicAndDictate,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_dictate_btn")
                ) {
                    Icon(
                        imageVector = if (state.isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = null
                    )
                    Spacer(Modifier.padding(4.dp))
                    Text(if (state.isListening) "Stop Mic" else "Voice Workspace")
                }
                FilledTonalButton(
                    onClick = onToggleFloatingPill,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_pill_btn")
                ) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null)
                    Spacer(Modifier.padding(4.dp))
                    Text(if (state.isOverlayRunning) "Stop Pill" else "Floating Pill")
                }
            }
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

        if (favorites.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Pinned Favorites",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        favorites.forEach { fav ->
                            OutlinedButton(
                                onClick = { onNavigateTool(fav.id) },
                                modifier = Modifier.testTag("fav_chip_${fav.id}")
                            ) {
                                Text(fav.title)
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Active Feature Modules",
                style = MaterialTheme.typography.titleMedium
            )
        }

        items(state.tools, key = { it.id }) { tool ->
            ModularToolCard(
                tool = tool,
                onOpen = { onNavigateTool(tool.id) },
                onToggleFavorite = { onToggleFavorite(tool.id) }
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
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Keyboard,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Extensible Engine Architecture",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = "SpeechRecognitionEngine: tinyasr_int4 · TranslationEngine: mlkit_on_device. Additional voice, summarization, or assistant plugins attach via shared AppContainer interfaces without modifying UI or IME core.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(2.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = "IME ${if (state.permissionState.imeSelected) "Selected" else if (state.permissionState.imeEnabled) "Enabled" else "Off"} · Overlay ${if (state.permissionState.overlayGranted) "Granted" else "Off"} · Mic ${if (state.permissionState.microphoneGranted) "Granted" else "Off"}",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
