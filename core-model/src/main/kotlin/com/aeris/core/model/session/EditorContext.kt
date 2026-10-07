package com.aeris.core.model.session

import com.aeris.core.model.key.KeyId
import kotlinx.serialization.Serializable

@Serializable
enum class EditorLayoutMode {
    TEXT,
    PASSWORD,
    EMAIL,
    URI,
    PHONE,
    NUMBER;

    val isKeypad: Boolean get() = this == PHONE || this == NUMBER
}

@Serializable
enum class InputClass {
    TEXT,
    NUMBER,
    PHONE,
    DATETIME,
    OTHER
}

@Serializable
enum class InputVariation {
    NORMAL,
    EMAIL,
    URI,
    PASSWORD,
    VISIBLE_PASSWORD,
    POSTAL_ADDRESS,
    FILTER
}

@Serializable
enum class ImeAction {
    NONE,
    GO,
    SEARCH,
    SEND,
    NEXT,
    DONE,
    PREVIOUS,
    ENTER
}

@Serializable
data class NumericConfig(
    val isDecimal: Boolean = false,
    val isSigned: Boolean = false,
    val decimalSeparator: String = "."
)

@Serializable
data class CapitalizationFlags(
    val capCharacters: Boolean = false,
    val capWords: Boolean = false,
    val capSentences: Boolean = false
) {
    val hasAny: Boolean get() = capCharacters || capWords || capSentences
}

@Serializable
data class EditorContext(
    val layoutMode: EditorLayoutMode = EditorLayoutMode.TEXT,
    val inputClass: InputClass = InputClass.TEXT,
    val variation: InputVariation = InputVariation.NORMAL,
    val imeAction: ImeAction = ImeAction.NONE,
    val isSensitive: Boolean = false,
    val isMultiline: Boolean = false,
    val numericConfig: NumericConfig = NumericConfig(),
    val packageName: String = "",
    val capitalizationFlags: CapitalizationFlags = CapitalizationFlags()
)

@Serializable
data class KeyboardSessionState(
    val layer: LayerType = LayerType.ALPHA_LOWER,
    val shiftState: ShiftState = ShiftState.OFF,
    val pressedKeyId: KeyId? = null,
    val editorContext: EditorContext = EditorContext()
)
