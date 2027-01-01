package com.example.ime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference

data class ImeBridgeState(
    val imeServiceConnected: Boolean = false,
    val hasValidEditor: Boolean = false,
    val activePackageName: String = "",
    val lastInsertedText: String = "",
    val previewFallbackText: String = "",
    val statusNote: String = "Switch to VoxBridge Keyboard to insert directly into WhatsApp, Telegram, or browsers."
)

sealed interface InsertOutcome {
    data class InsertedAtCursor(val text: String, val targetPackage: String) : InsertOutcome
    data class PreviewOnly(val text: String, val reason: String) : InsertOutcome
}

/**
 * Coordinates safe InputConnection text insertion from either VoxBridgeImeService
 * or the FloatingMicOverlayService. Never triggers IME_ACTION_SEND automatically.
 */
class ImeTextBridge(private val context: Context) {

    private var connectionRef: WeakReference<InputConnection> = WeakReference(null)
    private var lastCommittedLength: Int = 0

    private val _state = MutableStateFlow(ImeBridgeState())
    val state: StateFlow<ImeBridgeState> = _state.asStateFlow()

    fun onEditorStarted(connection: InputConnection?, editorInfo: EditorInfo?) {
        val valid = connection != null &&
            editorInfo != null &&
            editorInfo.inputType != InputType.TYPE_NULL
        connectionRef = WeakReference(if (valid) connection else null)
        _state.update {
            it.copy(
                imeServiceConnected = true,
                hasValidEditor = valid,
                activePackageName = editorInfo?.packageName.orEmpty(),
                statusNote = if (valid) {
                    "Cursor active in ${editorInfo?.packageName ?: "app"} — ready to insert"
                } else {
                    "No editable field active — finalized text will appear in Preview/Copy"
                }
            )
        }
    }

    fun onEditorFinished() {
        connectionRef = WeakReference(null)
        _state.update {
            it.copy(
                hasValidEditor = false,
                activePackageName = "",
                statusNote = "Editor closed — Preview/Copy available when no field is focused"
            )
        }
    }

    fun onServiceDestroyed() {
        connectionRef = WeakReference(null)
        _state.update {
            it.copy(
                imeServiceConnected = false,
                hasValidEditor = false,
                activePackageName = ""
            )
        }
    }

    fun insertFinalText(rawText: String, appendTrailingSpace: Boolean = true): InsertOutcome {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            return InsertOutcome.PreviewOnly("", "Nothing to insert.")
        }
        val ic = connectionRef.get()
        if (ic == null || !_state.value.hasValidEditor) {
            _state.update {
                it.copy(
                    previewFallbackText = trimmed,
                    statusNote = "No active cursor — tap Copy in pill or keyboard preview"
                )
            }
            return InsertOutcome.PreviewOnly(
                text = trimmed,
                reason = "No active editable text field or VoxBridge Keyboard is not currently selected."
            )
        }

        val textToCommit = if (appendTrailingSpace) "$trimmed " else trimmed
        val committed = runCatching {
            ic.beginBatchEdit()
            val ok = ic.commitText(textToCommit, 1)
            ic.endBatchEdit()
            ok
        }.getOrDefault(false)

        return if (committed) {
            lastCommittedLength = textToCommit.length
            _state.update {
                it.copy(
                    lastInsertedText = trimmed,
                    previewFallbackText = "",
                    statusNote = "Inserted into ${it.activePackageName.ifBlank { "active field" }} (manual send)"
                )
            }
            InsertOutcome.InsertedAtCursor(trimmed, _state.value.activePackageName)
        } else {
            _state.update {
                it.copy(
                    previewFallbackText = trimmed,
                    statusNote = "Target app rejected insertion — saved to Preview/Copy"
                )
            }
            InsertOutcome.PreviewOnly(trimmed, "Target app InputConnection unavailable.")
        }
    }

    fun undoLastInsert(): Boolean {
        val ic = connectionRef.get() ?: return false
        if (lastCommittedLength <= 0) return false
        val ok = runCatching {
            ic.deleteSurroundingText(lastCommittedLength, 0)
        }.getOrDefault(false)
        if (ok) lastCommittedLength = 0
        return ok
    }

    fun sendBackspace(): Boolean {
        val ic = connectionRef.get() ?: return false
        return runCatching {
            val selected = ic.getSelectedText(0)
            if (!selected.isNullOrEmpty()) {
                ic.commitText("", 1)
            } else {
                ic.deleteSurroundingText(1, 0)
            }
        }.getOrDefault(false)
    }

    fun sendSpace(): Boolean {
        val ic = connectionRef.get() ?: return false
        return runCatching { ic.commitText(" ", 1) }.getOrDefault(false)
    }

    fun sendNewLine(): Boolean {
        val ic = connectionRef.get() ?: return false
        return runCatching {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }.getOrDefault(false)
    }

    fun publishPreviewOnly(rawText: String, note: String = "Preview ready — tap Copy (Gboard kept active)") {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return
        _state.update {
            it.copy(
                previewFallbackText = trimmed,
                statusNote = note
            )
        }
    }

    fun clearPreview() {
        _state.update {
            it.copy(
                previewFallbackText = "",
                statusNote = if (it.hasValidEditor) {
                    "Cursor active in ${it.activePackageName.ifBlank { "app" }} — ready to insert"
                } else {
                    "Ready for voice dictation"
                }
            )
        }
    }

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("VoxBridge Voice Text", text))
        _state.update { it.copy(statusNote = "Copied to clipboard") }
    }
}
