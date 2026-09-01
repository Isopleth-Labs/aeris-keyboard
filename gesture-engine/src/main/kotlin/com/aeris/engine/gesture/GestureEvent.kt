package com.aeris.engine.gesture

import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType

enum class GestureState {
    IDLE,
    PRESSED,
    LONG_PRESS_ACTIVE,
    CURSOR_ACTIVE,
    DELETE_SWIPE_ACTIVE,
    FLICK_ACTIVE,
    CANCELLED
}

sealed class GestureAction {
    object None : GestureAction()
    object CancelGesture : GestureAction()

    data class TapKey(
        val keyId: KeyId,
        val keyType: KeyType,
        val commitText: String?
    ) : GestureAction()

    data class DoubleTapKey(
        val keyId: KeyId,
        val keyType: KeyType,
        val commitText: String?
    ) : GestureAction()

    data class LongPressActivated(
        val keyId: KeyId,
        val initialVariantIndex: Int
    ) : GestureAction()

    data class VariantSelectionChanged(
        val keyId: KeyId,
        val selectedIndex: Int
    ) : GestureAction()

    data class CommitVariant(
        val keyId: KeyId,
        val variant: String
    ) : GestureAction()

    data class StartCursorGlide(
        val keyId: KeyId
    ) : GestureAction()

    data class MoveCursor(
        val steps: Int,
        val isLeft: Boolean,
        val deltaX: Float
    ) : GestureAction()

    data class EndCursorGlide(
        val keyId: KeyId
    ) : GestureAction()

    data class StartDeleteSwipe(
        val keyId: KeyId
    ) : GestureAction()

    data class UpdateDeleteSwipe(
        val deltaX: Float,
        val wordsToDelete: Int
    ) : GestureAction()

    data class CommitDeleteSwipe(
        val wordsToDelete: Int
    ) : GestureAction()

    data class CancelDeleteSwipe(
        val keyId: KeyId
    ) : GestureAction()

    data class FlickSymbol(
        val keyId: KeyId,
        val symbol: String
    ) : GestureAction()
}
