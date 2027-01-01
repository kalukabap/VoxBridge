package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.example.core.model.FloatingMicMode
import com.example.permissions.PermissionCenter
import com.example.ui.viewmodel.VoxBridgeUiState

@Composable
fun OverlayImeScreen(
    state: VoxBridgeUiState,
    onRequestMicPermission: () -> Unit,
    onRequestNotifPermission: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onToggleOverlay: () -> Unit,
    onSelectFloatingMode: (FloatingMicMode) -> Unit,
    onToggleAutoInsert: (Boolean) -> Unit,
    onToggleCompact: (Boolean) -> Unit,
    onPillOpacityChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var testEditorValue by remember { mutableStateOf("") }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text("Floating Pill & Voice Keyboard", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "Keep Gboard with Preview & Copy mode or switch to VoxBridge IME direct cursor insertion.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onRefreshPermissions,
                    modifier = Modifier.testTag("refresh_perms_btn")
                ) {
                    Text("Refresh")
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("System Permissions & IME Checklist", style = MaterialTheme.typography.titleMedium)

                    PermissionRow(
                        label = "Microphone (16 kHz Capture)",
                        granted = state.permissionState.microphoneGranted,
                        actionLabel = "Grant",
                        onAction = onRequestMicPermission,
                        tag = "perm_mic_btn"
                    )
                    PermissionRow(
                        label = "Notifications (Foreground Mic Service)",
                        granted = state.permissionState.notificationsGranted,
                        actionLabel = "Grant",
                        onAction = onRequestNotifPermission,
                        tag = "perm_notif_btn"
                    )
                    PermissionRow(
                        label = "Display Over Other Apps (Floating Pill)",
                        granted = state.permissionState.overlayGranted,
                        actionLabel = "Settings",
                        onAction = { context.startActivity(PermissionCenter.overlaySettingsIntent(context)) },
                        tag = "perm_overlay_btn"
                    )
                    PermissionRow(
                        label = "Enable VoxBridge Keyboard (optional for Direct IME)",
                        granted = state.permissionState.imeEnabled,
                        actionLabel = "IME Settings",
                        onAction = { context.startActivity(PermissionCenter.inputMethodSettingsIntent()) },
                        tag = "perm_enable_ime_btn"
                    )
                    PermissionRow(
                        label = "Select VoxBridge as Active Keyboard",
                        granted = state.permissionState.imeSelected,
                        actionLabel = "Switch KB",
                        onAction = { PermissionCenter.showInputMethodPicker(context) },
                        tag = "perm_select_ime_btn"
                    )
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Floating Microphone Pill Controls", style = MaterialTheme.typography.titleMedium)
                    Button(
                        onClick = onToggleOverlay,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("toggle_overlay_btn")
                    ) {
                        Icon(Icons.Filled.GraphicEq, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (state.isOverlayRunning) "Stop Floating Mic Pill" else "Launch Floating Mic Pill")
                    }

                    Text("Floating Output Mode", style = MaterialTheme.typography.labelLarge)
                    FloatingModeOptionCard(
                        title = "Preview & Copy (Keep Gboard)",
                        subtitle = "Keep your regular keyboard (Gboard). Floating pill previews recognized/translated text with Copy & Clear buttons.",
                        selected = state.settings.floatingMicMode == FloatingMicMode.PREVIEW_COPY,
                        onClick = { onSelectFloatingMode(FloatingMicMode.PREVIEW_COPY) },
                        tag = "mode_preview_copy_card"
                    )
                    FloatingModeOptionCard(
                        title = "Direct Cursor Insert (VoxBridge IME)",
                        subtitle = "Commit finalized text straight at the active cursor in WhatsApp/Telegram/browsers; never auto-sends.",
                        selected = state.settings.floatingMicMode == FloatingMicMode.DIRECT_IME,
                        onClick = { onSelectFloatingMode(FloatingMicMode.DIRECT_IME) },
                        tag = "mode_direct_ime_card"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Compact Floating Pill", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Uses a smaller footprint while keeping 48dp touch targets.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.settings.floatingPillCompact,
                            onCheckedChange = onToggleCompact,
                            modifier = Modifier.testTag("pill_compact_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-insert finalized text via IME", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Applies when VoxBridge IME is active; never auto-sends messages.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.settings.autoInsertViaIme,
                            onCheckedChange = onToggleAutoInsert,
                            modifier = Modifier.testTag("auto_insert_switch")
                        )
                    }

                    Text(
                        text = "Floating Pill Opacity: ${(state.settings.floatingPillOpacity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = state.settings.floatingPillOpacity,
                        onValueChange = onPillOpacityChange,
                        valueRange = 0.6f..1.0f
                    )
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Keyboard, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("IME InputConnection Sandbox", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = state.imeState.statusNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = testEditorValue,
                        onValueChange = { testEditorValue = it },
                        label = { Text("Tap here with VoxBridge Keyboard active to test cursor insertion") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ime_test_textfield")
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = if (granted) "Granted" else "Not granted",
                tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
        }
        FilledTonalButton(
            onClick = onAction,
            modifier = Modifier.testTag(tag)
        ) {
            Text(if (granted) "OK" else actionLabel)
        }
    }
}

@Composable
private fun FloatingModeOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(tag),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            }
        ),
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
