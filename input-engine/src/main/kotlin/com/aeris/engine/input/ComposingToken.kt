package com.aeris.engine.input

data class ComposingToken(
    val text: String,
    val replacementLength: Int,
    val isComposingActive: Boolean
) {
    companion object {
        val Empty = ComposingToken(text = "", replacementLength = 0, isComposingActive = false)
    }
}
