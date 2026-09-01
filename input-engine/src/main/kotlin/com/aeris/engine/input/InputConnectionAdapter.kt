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

    fun deleteCharactersBeforeCursor(count: Int) {
        if (count <= 0) return
        val ic = inputConnection ?: return
        try {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(count, 0)
            ic.endBatchEdit()
        } catch (_: Exception) {}
    }

    fun deleteWordsBeforeCursor(wordsToDelete: Int) {
        if (wordsToDelete <= 0) return
        val ic = inputConnection ?: return
        try {
            ic.beginBatchEdit()
            val before = ic.getTextBeforeCursor(1000, 0)
            if (!before.isNullOrEmpty()) {
                val charsToDelete = GraphemeClusterNavigator.calculateWordDeletionCharCount(before, wordsToDelete)
                if (charsToDelete > 0) {
                    ic.deleteSurroundingText(charsToDelete, 0)
                }
            }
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
