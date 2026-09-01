package com.aeris.core.model.session

import com.aeris.core.model.key.KeyId
import kotlinx.serialization.Serializable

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
    PREVIOUS
}

@Serializable
data class EditorContext(
    val inputClass: InputClass = InputClass.TEXT,
    val variation: InputVariation = InputVariation.NORMAL,
    val imeAction: ImeAction = ImeAction.NONE,
    val isSensitive: Boolean = false,
    val isMultiline: Boolean = false,
    val packageName: String? = null
)

@Serializable
data class KeyboardSessionState(
    val layer: LayerType = LayerType.ALPHA_LOWER,
    val shiftState: ShiftState = ShiftState.OFF,
    val pressedKeyId: KeyId? = null,
    val editorContext: EditorContext = EditorContext()
)
