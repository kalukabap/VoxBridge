package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.model.PerformanceProfile
import com.example.core.model.ThemeMode
import com.example.ui.components.LanguageRouteSelector
import com.example.ui.viewmodel.VoxBridgeUiState

@Composable
fun SettingsScreen(
    state: VoxBridgeUiState,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetPerformanceProfile: (PerformanceProfile) -> Unit,
    onSetInputLanguages: (List<String>) -> Unit,
    onSelectTargetLanguage: (String) -> Unit,
    onDownloadMlKitModel: (String) -> Unit,
    onSetTinyPar: (Boolean) -> Unit,
    onSetSaveHistory: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onOpenNativeGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Settings & Profiles", style = MaterialTheme.typography.headlineMedium)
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
                    Text("Appearance Theme", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.settings.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("theme_chip_${mode.name}")
                            )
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
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Performance & Battery Profile", style = MaterialTheme.typography.titleMedium)
                    PerformanceProfile.entries.forEach { profile ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = state.settings.performanceProfile == profile,
                                onClick = { onSetPerformanceProfile(profile) },
                                modifier = Modifier.testTag("profile_radio_${profile.name}")
                            )
                            Column {
                                Text(profile.label, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    profile.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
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
                onSetInputLanguages = onSetInputLanguages,
                onSelectTarget = onSelectTargetLanguage,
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
                    Text("Privacy & Formatting", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("TinyPAR Paragraph Formatting", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Auto-split long speech transcripts when tinypar.tpar is installed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.settings.enableTinyParFormatting,
                            onCheckedChange = onSetTinyPar
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Save Optional Local History", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Off by default. Stored strictly on-device in Room; no cloud telemetry.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.settings.saveLocalHistory,
                            onCheckedChange = onSetSaveHistory,
                            modifier = Modifier.testTag("save_history_switch")
                        )
                    }

                    if (state.history.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onClearHistory,
                            modifier = Modifier.testTag("clear_history_btn")
                        ) {
                            Text("Clear Saved History (${state.history.size})")
                        }
                    }
                }
            }
        }

        if (state.history.isNotEmpty()) {
            item {
                Text("Recent Local History", style = MaterialTheme.typography.titleMedium)
            }
            items(state.history.take(10), key = { it.id }) { h ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            "${h.inputLanguagesCsv.uppercase()} → ${h.targetLanguageCode.uppercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(h.originalText, style = MaterialTheme.typography.bodyMedium)
                        if (h.translatedText.isNotBlank()) {
                            Text(
                                h.translatedText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
                    Text("Native Runtime Diagnostics", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "CMake/NDK Build Enabled: ${BuildConfig.NATIVE_TINYASR_CONFIGURED}\nlibtinyasr_jni.so Loaded: ${state.isNativeLoaded}\nTarget ABI: arm64-v8a (Snapdragon 8s Gen 3 NEON INT4)",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Button(
                        onClick = onOpenNativeGuide,
                        modifier = Modifier.testTag("settings_native_guide_btn")
                    ) {
                        Text("Open ARM64 Native Build Guide")
                    }
                }
            }
        }
    }
}
