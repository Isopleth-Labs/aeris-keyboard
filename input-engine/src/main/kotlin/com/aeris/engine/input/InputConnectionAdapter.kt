package com.aeris.engine.input

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.ImeAction

class InputConnectionAdapter {

    private var previewConnection: InputConnection? = null
    private var inputConnectionProvider: (() -> InputConnection?)? = null

    private val inputConnection: InputConnection?
        get() = inputConnectionProvider?.invoke()

    fun setInputConnection(ic: InputConnection?) {
        previewConnection = null
        this.inputConnectionProvider = { ic }
    }

    fun setInputConnectionProvider(provider: () -> InputConnection?) {
        previewConnection = null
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
        val ic = inputConnection
        (ic?.setComposingText(text, 1) == true).also { if (it) previewConnection = ic }
    } catch (_: Exception) {
        false
    }

    // A provider can already point to another editor during restart.
    fun finishRetainedPreview(current: InputConnection? = inputConnection) {
        if (current != null && current === previewConnection) {
            runCatching { current.finishComposingText() }
        }
    }

    // Reattach only the original, verified preview range after the editor
    // removes its composing span.
    fun reattachPreview(word: String, end: Int, sensitive: Boolean): Boolean =
        inputConnection?.let { reattachPreview(it, word, end, sensitive) } ?: false

    private fun reattachPreview(ic: InputConnection, word: String, end: Int, sensitive: Boolean): Boolean {
        if (ic !== previewConnection || word.isEmpty() || end < word.length) return false
        return runCatching {
            cursorOffset(ic, sensitive) == end &&
                word.contentEquals(ic.getTextBeforeCursor(word.length, 0)) &&
                ic.setComposingRegion(end - word.length, end)
        }.getOrDefault(false)
    }

    enum class BoundaryResult { CONFIRMED, DECLINED, UNKNOWN, AMBIGUOUS, DETACHED }

    // One attempt belongs to a single editor. Retain only IME-owned text and
    // position evidence, never a copy of surrounding editor text.
    class HindiBoundary(val word: String, val separator: String, val start: Int) {
        internal var connection: InputConnection? = null
        internal var awaitingRead = false
        internal var needsPosition = false
        internal var observedEnd = false
        internal var mayConfirmLate = false
        internal var separatorAlreadyPresent = false
        fun canResume(ic: InputConnection?, caret: Int): Boolean =
            ic != null && ic === connection && caret == end &&
                (observedEnd || (confirmOnly && awaitingRead && mayConfirmLate))

        var confirmOnly = false
        val end: Int get() = if (start < 0) -1 else start + word.length + separator.length
    }

    // A short read can be an editor-imposed cap, even with a large request.
    // Only explicit selection metadata supplies an absolute position. Never
    // retain editor text. Legacy extraction hints are advisory, so skip it in
    // private fields even when we only need a position.
    private fun cursorOffset(ic: InputConnection, sensitive: Boolean, suffix: String = ""): Int? {
        fun checked(offset: Int, start: Int, end: Int, text: CharSequence?): Int? {
            if (offset < 0 || start < 0 || start != end || offset > Int.MAX_VALUE - end) return null
            if (suffix.isNotEmpty() && (text == null || end > text.length || end < suffix.length ||
                    !text.regionMatches(end - suffix.length, suffix, 0, suffix.length))) return null
            return offset + end
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val context = runCatching { ic.getSurroundingText(suffix.length, 0, 0) }.getOrNull()
            if (context != null && context.offset >= 0) {
                return checked(context.offset, context.selectionStart, context.selectionEnd, context.text)
            }
        }
        if (sensitive) return null
        val request = ExtractedTextRequest().apply {
            hintMaxChars = suffix.length.coerceAtLeast(1)
            hintMaxLines = 1
        }
        val snapshot = runCatching { ic.getExtractedText(request, 0) }.getOrNull() ?: return null
        if (snapshot.partialStartOffset >= 0) return null
        return checked(snapshot.startOffset, snapshot.selectionStart, snapshot.selectionEnd, snapshot.text)
    }

    fun finishHindiPreview(
        boundary: HindiBoundary,
        sensitive: Boolean,
        finishedPreview: String? = null,
        onPreviewReattached: () -> Unit = {}
    ): BoundaryResult {
        val ic = inputConnection ?: return BoundaryResult.UNKNOWN
        if (boundary.connection != null && boundary.connection !== ic) return BoundaryResult.DETACHED
        boundary.connection = ic
        val expected = boundary.word + boundary.separator
        fun position(): BoundaryResult {
            if (boundary.start < 0) return BoundaryResult.UNKNOWN
            // Replacement may leave the cursor stationary. Compare to the
            // beginning of THIS composition, not to the pre-commit cursor.
            return when (cursorOffset(ic, sensitive)) {
                boundary.end -> BoundaryResult.CONFIRMED
                boundary.start -> BoundaryResult.DECLINED
                null -> BoundaryResult.UNKNOWN
                else -> BoundaryResult.DETACHED
            }
        }
        fun snapshotConfirms() = boundary.end >= 0 && cursorOffset(ic, sensitive, expected) == boundary.end
        fun applied(visible: CharSequence): BoundaryResult {
            if (!expected.contentEquals(visible)) {
                if (visible.isNotEmpty() && expected.endsWith(visible)) {
                    return if (snapshotConfirms()) BoundaryResult.CONFIRMED else BoundaryResult.UNKNOWN
                }
                return if (boundary.confirmOnly) BoundaryResult.DETACHED else BoundaryResult.DECLINED
            }
            return if (boundary.needsPosition) position() else BoundaryResult.CONFIRMED
        }
        // A callback alone cannot prove the write. If the original read had
        // no position, accept a later atomic text + position snapshot only
        // when the separator was known absent before successful dispatch.
        if (boundary.confirmOnly && !boundary.observedEnd) {
            if (!boundary.awaitingRead || !boundary.mayConfirmLate) return BoundaryResult.DETACHED
            if (snapshotConfirms()) return BoundaryResult.CONFIRMED
            val caret = cursorOffset(ic, sensitive)
            return if (caret != null && caret != boundary.end) BoundaryResult.DETACHED
            else BoundaryResult.AMBIGUOUS
        }
        return try {
            val visible = ic.getTextBeforeCursor(expected.length, 0)
            if (boundary.awaitingRead || boundary.confirmOnly) {
                // An earlier identical suffix is ambiguous even if the editor
                // has not delivered its selection callback yet.
                if (boundary.separatorAlreadyPresent) {
                    return if (visible == null) BoundaryResult.UNKNOWN else BoundaryResult.DETACHED
                }
                if (visible == null) {
                    // Some editors implement only the snapshot API. Require
                    // both text and position before releasing any queued edit.
                    return if (snapshotConfirms()) {
                        BoundaryResult.CONFIRMED
                    } else BoundaryResult.UNKNOWN
                }
                val status = applied(visible)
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
            // Enter can finish a verified word above without reattaching it.
            // A replacement write needs the original span back first.
            if (finishedPreview != null) {
                if (!reattachPreview(ic, finishedPreview, boundary.start + finishedPreview.length, sensitive)) {
                    return BoundaryResult.UNKNOWN
                }
                onPreviewReattached()
            }

            // With no baseline or an identical suffix, only the new endpoint
            // distinguishes this write from a refused repeat of an older word.
            boundary.needsPosition = visible == null || matches
            // A move may precede its callback AND our post-write cursor read.
            // If the next character already matches the proposed separator,
            // arriving there cannot establish that the write inserted it.
            val following = if (boundary.separator.isNotEmpty() && visible?.endsWith(boundary.word) == true) {
                runCatching { ic.getTextAfterCursor(1, 0) }.getOrNull()
            } else null
            boundary.separatorAlreadyPresent = following != null &&
                following.firstOrNull() == boundary.separator.first()
            val distinctEndpoint = following != null && !boundary.separatorAlreadyPresent
            boundary.observedEnd = false
            boundary.mayConfirmLate = false
            boundary.awaitingRead = true
            if (!ic.commitText(expected, 1)) {
                boundary.awaitingRead = false
                return BoundaryResult.DECLINED
            }
            val written = ic.getTextBeforeCursor(expected.length, 0)
            if (visible == null && written == null && snapshotConfirms()) {
                return BoundaryResult.CONFIRMED
            }
            val status = written?.let { applied(it) } ?: BoundaryResult.UNKNOWN
            if (status == BoundaryResult.UNKNOWN && boundary.end >= 0 && distinctEndpoint) {
                val endpoint = cursorOffset(ic, sensitive)
                boundary.observedEnd = endpoint == boundary.end
                boundary.mayConfirmLate = endpoint == null
            }
            boundary.awaitingRead = status == BoundaryResult.UNKNOWN
            status
        } catch (_: Exception) {
            BoundaryResult.UNKNOWN
        }
    }

    fun setComposingText(text: CharSequence) {
        val ic = inputConnection ?: return
        try {
            if (ic.setComposingText(text, 1)) previewConnection = ic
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
