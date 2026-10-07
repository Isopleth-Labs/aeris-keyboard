package com.aeris.core.model.key

import kotlinx.serialization.Serializable

@Serializable
enum class KeyType {
    CHARACTER,
    SHIFT,
    BACKSPACE,
    ENTER,
    SPACE,
    SYMBOL_SWITCH,    // Switch to Symbols 1 (?123) or back to Alpha (ABC)
    ALT_SYMBOL_SWITCH, // Switch between Symbols 1 and Symbols 2 (=< vs ?123)
    LANGUAGE_SWITCH,
    ACTION_EMOJI,
    ACTION_HIDE_KEYBOARD,
    SPACER
}

object KeyCodes {
    const val CODE_UNSPECIFIED = 0
    const val CODE_SHIFT = -1
    const val CODE_BACKSPACE = -2
    const val CODE_ENTER = -3
    const val CODE_SPACE = 32
    const val CODE_SYMBOL_SWITCH = -4
    const val CODE_ALT_SYMBOL_SWITCH = -5
    const val CODE_LANGUAGE_SWITCH = -6
}
