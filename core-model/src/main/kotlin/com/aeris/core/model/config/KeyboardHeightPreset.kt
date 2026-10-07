package com.aeris.core.model.config

import kotlinx.serialization.Serializable

@Serializable
enum class KeyboardHeightPreset(val displayName: String, val scaleFactor: Float) {
    COMPACT("Compact", 0.92f),
    STANDARD("Standard", 1.00f),
    TALL("Tall", 1.08f)
}
