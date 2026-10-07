package com.aeris.core.model.session

import kotlinx.serialization.Serializable

/**
 * Immutable snapshot captured when a Backspace delete swipe gesture activates.
 * All preview and word boundary calculations during MOVE events must use THIS SAME SNAPSHOT.
 */
@Serializable
data class DeleteGestureSnapshot(
    val textBeforeCursor: String,
    val cursorPosition: Int,
    val compositionRevision: Long,
    val sessionGeneration: Long,
    val hasSelection: Boolean = false
)

/**
 * Single source of truth for pending word-swipe deletion.
 *
 * Both the UI preview ("Delete ${wordCount} words") and InputConnectionAdapter deletion commit
 * must read from the exact same PendingDeletion object.
 */
@Serializable
data class PendingDeletion(
    val wordCount: Int,
    val startOffset: Int,
    val endOffset: Int,
    val charsToDelete: Int = (endOffset - startOffset).coerceAtLeast(0)
) {
    companion object {
        val IDLE = PendingDeletion(
            wordCount = 0,
            startOffset = 0,
            endOffset = 0,
            charsToDelete = 0
        )
    }
}
