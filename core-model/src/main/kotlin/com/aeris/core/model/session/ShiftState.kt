package com.aeris.core.model.session

import kotlinx.serialization.Serializable

@Serializable
enum class ShiftState {
    OFF,
    SHIFTED,
    CAPS_LOCKED;

    val isShifted: Boolean get() = this != OFF
    val isCapsLocked: Boolean get() = this == CAPS_LOCKED
}

@Serializable
enum class LayerType {
    ALPHA_LOWER,
    ALPHA_UPPER,
    SYMBOLS_1,
    SYMBOLS_2;

    val isAlpha: Boolean get() = this == ALPHA_LOWER || this == ALPHA_UPPER
    val isSymbols: Boolean get() = this == SYMBOLS_1 || this == SYMBOLS_2
}
