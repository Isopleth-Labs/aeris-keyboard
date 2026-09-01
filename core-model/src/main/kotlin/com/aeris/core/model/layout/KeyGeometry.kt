package com.aeris.core.model.layout

import kotlinx.serialization.Serializable

@Serializable
enum class KeyShape {
    SOFT_RECT,
    ROUNDED_RECT,
    CIRCLE,
    PILL,
    BEVELED_RECT
}

@Serializable
enum class LayoutPresetId(val displayName: String, val description: String) {
    AERIS_DEFAULT("Aeris", "Warm calm surface, compact airy keys, restrained sage accent")
}

@Serializable
data class KeyGeometry(
    val keyHeightDp: Float = 37.0f,
    val horizontalGapDp: Float = 5.0f,
    val verticalGapDp: Float = 5.0f,
    val outerHorizontalPaddingDp: Float = 10.0f,
    val outerVerticalPaddingDp: Float = 6.0f,
    val cornerRadiusDp: Float = 6.0f,
    val keyShape: KeyShape = KeyShape.SOFT_RECT
)
