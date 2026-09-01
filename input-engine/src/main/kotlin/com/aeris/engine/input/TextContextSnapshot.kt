package com.aeris.engine.input

data class TextContextSnapshot(
    val sessionGeneration: Long,
    val compositionRevision: Long,
    val textBeforeCursor: String,
    val textAfterCursor: String,
    val cursorPosition: Int,
    val isSelectionActive: Boolean,
    val isSensitiveContext: Boolean
)
