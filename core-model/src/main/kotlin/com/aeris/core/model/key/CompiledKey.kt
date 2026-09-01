package com.aeris.core.model.key

import com.aeris.core.model.geometry.AerisRect
import kotlinx.serialization.Serializable

@Serializable
data class CompiledKey(
    val id: KeyId,
    val type: KeyType = KeyType.CHARACTER,
    val code: Int = KeyCodes.CODE_UNSPECIFIED,
    val primaryLabel: String,
    val secondaryLabel: String? = null,
    val commitText: String? = primaryLabel,
    val visualBounds: AerisRect,
    val touchBounds: AerisRect = visualBounds,
    val isModifier: Boolean = false,
    val isAction: Boolean = false,
    val weight: Float = 1.0f,
    val longPressVariants: List<String> = emptyList(),
    val flickSymbol: String? = null
)
