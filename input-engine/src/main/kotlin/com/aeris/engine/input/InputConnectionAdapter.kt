package com.aeris.engine.input

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.ImeAction

class InputConnectionAdapter {

    private var inputConnectionProvider: (() -> InputConnection?)? = null

    private val inputConnection: InputConnection?
        get() = inputConnectionProvider?.invoke()

    fun setInputConnection(ic: InputConnection?) {
        this.inputConnectionProvider = { ic }
    }

    fun setInputConnectionProvider(provider: () -> InputConnection?) {
        this.inputConnectionProvider = provider
    }

    fun commitText(text: CharSequence) {
        val ic = inputConnection ?: return
        try {
            ic.beginBatchEdit()
            ic.commitText(text, 1)
            ic.endBatchEdit()
        } catch (_: Exception) {
            // Null-safe, failure-resilient execution
        }
    }

    // RemoteInputConnection acknowledges dispatch, not application by the editor.
    fun dispatchPreview(text: CharSequence): Boolean = try {
        inputConnection?.setComposingText(text, 1) == true
    } catch (_: Exception) {
        false
    }

    enum class BoundaryResult { CONFIRMED, DECLINED, UNKNOWN, DETACHED }

    // One attempt belongs to a single editor. Retain only IME-owned text and
    // position evidence, never a copy of surrounding editor text.
    class HindiBoundary(val word: String, val separator: String, val start: Int) {
        internal var connection: InputConnection? = null
        internal var awaitingRead = false
        internal var needsPosition = false
        var confirmOnly = false
        val end: Int get() = if (start < 0) -1 else start + word.length + separator.length
    }

    // In a long editor the zero-width API supplies the absolute offset without
    // retrieving the document. A saturated legacy window cannot prove position.
    private fun cursorOffset(ic: InputConnection, end: Int): Int? {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val context = runCatching { ic.getSurroundingText(0, 0, 0) }.getOrNull()
            if (context != null && context.offset >= 0 && context.selectionStart == context.selectionEnd) {
                return context.offset + context.selectionEnd
            }
        }
        val limit = end.coerceIn(0, 255) + 1
        return ic.getTextBeforeCursor(limit, 0)?.length?.takeIf { it < limit }
    }

    fun finishHindiPreview(boundary: HindiBoundary): BoundaryResult {
        val ic = inputConnection ?: return BoundaryResult.UNKNOWN
        if (boundary.connection != null && boundary.connection !== ic) return BoundaryResult.DETACHED
        boundary.connection = ic
        val expected = boundary.word + boundary.separator
        fun position(): BoundaryResult {
            if (boundary.start < 0) return BoundaryResult.UNKNOWN
            // Replacement may leave the cursor stationary. Compare to the
            // beginning of THIS composition, not to the pre-commit cursor.
            return when (cursorOffset(ic, boundary.end)) {
                boundary.end -> BoundaryResult.CONFIRMED
                boundary.start -> BoundaryResult.DECLINED
                null -> BoundaryResult.UNKNOWN
                else -> BoundaryResult.DETACHED
            }
        }
        fun applied(visible: CharSequence): BoundaryResult {
            if (!expected.contentEquals(visible)) {
                if (visible.isNotEmpty() && expected.endsWith(visible)) return BoundaryResult.UNKNOWN
                return if (boundary.confirmOnly) BoundaryResult.DETACHED else BoundaryResult.DECLINED
            }
            return if (boundary.needsPosition) position() else BoundaryResult.CONFIRMED
        }
        return try {
            val visible = ic.getTextBeforeCursor(expected.length, 0)
            if (boundary.awaitingRead || boundary.confirmOnly) {
                val status = applied(visible ?: return BoundaryResult.UNKNOWN)
                if (status != BoundaryResult.DECLINED) return status
                if (boundary.confirmOnly) return BoundaryResult.DETACHED
                boundary.awaitingRead = false
            }
            val matches = visible != null && expected.contentEquals(visible)
            if (matches && boundary.separator.isEmpty()) {
                when (val at = position()) {
                    BoundaryResult.CONFIRMED -> return if (ic.finishComposingText()) {
                        BoundaryResult.CONFIRMED
                    } else BoundaryResult.DECLINED
                    BoundaryResult.DECLINED -> Unit // An older identical word is still at the cursor.
                    else -> return at
                }
            }
            // With no baseline or an identical suffix, only the new endpoint
            // distinguishes this write from a refused repeat of an older word.
            boundary.needsPosition = visible == null || matches
            boundary.awaitingRead = true
            if (!ic.commitText(expected, 1)) {
                boundary.awaitingRead = false
                return BoundaryResult.DECLINED
            }
            val status = applied(ic.getTextBeforeCursor(expected.length, 0) ?: return BoundaryResult.UNKNOWN)
            boundary.awaitingRead = status == BoundaryResult.UNKNOWN
            status
        } catch (_: Exception) {
            BoundaryResult.UNKNOWN
        }
    }

    fun setComposingText(text: CharSequence) {
        val ic = inputConnection ?: return
        try {
            ic.setComposingText(text, 1)
        } catch (_: Exception) {
            commitText(text)
        }
    }

    fun finishComposingText() {
        val ic = inputConnection ?: return
        try {
            ic.finishComposingText()
        } catch (_: Exception) {}
    }

    /**
     * Accepts a candidate into the active composing region.
     * Uses setComposingText -> finishComposingText, falling back to delete+commit if needed.
     */
    fun acceptComposingCandidate(text: CharSequence, fallbackReplacementLength: Int = 0) {
        val ic = inputConnection ?: return
        try {
            ic.beginBatchEdit()
            if (fallbackReplacementLength > 0) {
                // Ensure active composing span or preceding chars are safely replaced
                ic.deleteSurroundingText(fallbackReplacementLength, 0)
                ic.commitText(text, 1)
            } else {
                val ok = ic.setComposingText(text, 1)
                if (ok) {
                    ic.finishComposingText()
                } else {
                    ic.commitText(text, 1)
                }
            }
            ic.endBatchEdit()
        } catch (_: Exception) {
            if (fallbackReplacementLength > 0) {
                deleteCharactersBeforeCursor(fallbackReplacementLength)
            }
            commitText(text)
        }
    }

    fun handleBackspace() {
        val ic = inputConnection ?: return
        try {
            ic.beginBatchEdit()

            // 1. Check for active selection
            val selectedText = ic.getSelectedText(0)
            if (!selectedText.isNullOrEmpty()) {
                ic.commitText("", 1)
                ic.endBatchEdit()
                return
            }

            // 2. Surrogate-Safe Deletion: Check previous 2 characters
            val beforeCursor = ic.getTextBeforeCursor(2, 0)
            if (!beforeCursor.isNullOrEmpty()) {
                val len = beforeCursor.length
                if (len >= 2 && Character.isSurrogatePair(beforeCursor[len - 2], beforeCursor[len - 1])) {
                    // Safe deletion of 32-bit surrogate pair / Emoji
                    ic.deleteSurroundingText(2, 0)
                } else {
                    ic.deleteSurroundingText(1, 0)
                }
                ic.endBatchEdit()
                return
            }

            // 3. Fallback: Standard Key Event deletion
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
            ic.endBatchEdit()
        } catch (_: Exception) {
            // Fallback key event
            try {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
            } catch (_: Exception) {}
        }
    }

    fun handleSpace() {
        commitText(" ")
    }

    fun moveCursorLeft(steps: Int = 1) {
        val ic = inputConnection ?: return
        try {
            ic.beginBatchEdit()
            val extracted = ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
            if (extracted != null && extracted.selectionStart >= 0) {
                val before = ic.getTextBeforeCursor(1000, 0) ?: ""
                var currentPos = before.length
                repeat(steps) {
                    currentPos = GraphemeClusterNavigator.findPreviousGraphemeOffset(before, currentPos)
                }
                val deltaChars = before.length - currentPos
                val targetPos = (extracted.selectionStart - deltaChars).coerceAtLeast(0)
                ic.setSelection(targetPos, targetPos)
            } else {
                repeat(steps) {
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT))
                }
            }
            ic.endBatchEdit()
        } catch (_: Exception) {}
    }

    fun moveCursorRight(steps: Int = 1) {
        val ic = inputConnection ?: return
        try {
            ic.beginBatchEdit()
            val extracted = ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
            if (extracted != null && extracted.selectionEnd >= 0) {
                val after = ic.getTextAfterCursor(1000, 0) ?: ""
                var currentPos = 0
                repeat(steps) {
                    currentPos = GraphemeClusterNavigator.findNextGraphemeOffset(after, currentPos)
                }
                val targetPos = (extracted.selectionEnd + currentPos).coerceAtMost(extracted.text?.length ?: Int.MAX_VALUE)
                ic.setSelection(targetPos, targetPos)
            } else {
                repeat(steps) {
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT))
                }
            }
            ic.endBatchEdit()
        } catch (_: Exception) {}
    }

    fun hasSelection(): Boolean {
        val ic = inputConnection ?: return false
        return try {
            val selected = ic.getSelectedText(0)
            !selected.isNullOrEmpty()
        } catch (_: Exception) {
            false
        }
    }

    fun getTextBeforeCursor(length: Int = 2000): String? {
        val ic = inputConnection ?: return null
        return try {
            ic.getTextBeforeCursor(length, 0)?.toString()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Queries the Android InputConnection for the current capitalization mode at the cursor position.
     * Maps directly to InputConnection.getCursorCapsMode(reqModes).
     */
    fun getCursorCapsMode(reqModes: Int): Int {
        if (reqModes == 0) return 0
        val ic = inputConnection ?: return 0
        return try {
            ic.getCursorCapsMode(reqModes)
        } catch (_: Exception) {
            0
        }
    }

    fun deleteCharactersBeforeCursor(count: Int) {
        if (count <= 0) return
        val ic = inputConnection ?: return
        try {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(count, 0)
            ic.endBatchEdit()
        } catch (_: Exception) {}
    }

    fun replaceTextBeforeCursor(charsToDelete: Int, newText: CharSequence) {
        val ic = inputConnection ?: return
        try {
            ic.beginBatchEdit()
            if (charsToDelete > 0) {
                ic.deleteSurroundingText(charsToDelete, 0)
            }
            ic.commitText(newText, 1)
            ic.endBatchEdit()
        } catch (_: Exception) {}
    }

    fun deleteWordsBeforeCursor(wordsToDelete: Int) {
        if (wordsToDelete <= 0) return
        val ic = inputConnection ?: return
        try {
            ic.beginBatchEdit()
            val before = ic.getTextBeforeCursor(2000, 0)
            if (!before.isNullOrEmpty()) {
                val pending = WordBoundaryNavigator.findDeletionRange(before, wordsToDelete)
                if (pending.charsToDelete > 0) {
                    ic.deleteSurroundingText(pending.charsToDelete, 0)
                }
            }
            ic.endBatchEdit()
        } catch (_: Exception) {}
    }

    fun sendKeyEvent(keyCode: Int) {
        val ic = inputConnection ?: return
        try {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        } catch (_: Exception) {}
    }

    fun performContextMenuAction(id: Int) {
        val ic = inputConnection ?: return
        try {
            ic.performContextMenuAction(id)
        } catch (_: Exception) {}
    }

    fun deleteSurroundingText(beforeLength: Int, afterLength: Int) {
        val ic = inputConnection ?: return
        try {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(beforeLength, afterLength)
            ic.endBatchEdit()
        } catch (_: Exception) {}
    }

    fun handleEnter(editorContext: EditorContext, customActionId: Int = EditorInfo.IME_ACTION_UNSPECIFIED) {
        val ic = inputConnection ?: return
        try {
            if (editorContext.isMultiline) {
                commitText("\n")
                return
            }

            val actionId = when (editorContext.imeAction) {
                ImeAction.GO -> EditorInfo.IME_ACTION_GO
                ImeAction.SEARCH -> EditorInfo.IME_ACTION_SEARCH
                ImeAction.SEND -> EditorInfo.IME_ACTION_SEND
                ImeAction.NEXT -> EditorInfo.IME_ACTION_NEXT
                ImeAction.DONE -> EditorInfo.IME_ACTION_DONE
                ImeAction.PREVIOUS -> EditorInfo.IME_ACTION_PREVIOUS
                else -> customActionId
            }

            if (actionId != EditorInfo.IME_ACTION_NONE && actionId != EditorInfo.IME_ACTION_UNSPECIFIED) {
                val performed = ic.performEditorAction(actionId)
                if (!performed) {
                    commitText("\n")
                }
            } else {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            }
        } catch (_: Exception) {
            commitText("\n")
        }
    }
}
