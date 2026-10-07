package com.aeris.core.model.session

import kotlinx.serialization.Serializable

@Serializable
enum class TextEditAction {
    MOVE_LEFT,
    MOVE_RIGHT,
    MOVE_UP,
    MOVE_DOWN,
    MOVE_HOME,
    MOVE_END,
    SELECT_ALL,
    CUT,
    COPY,
    PASTE,
    DELETE_FORWARD,
    BACKSPACE
}
