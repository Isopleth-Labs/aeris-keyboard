package com.aeris.core.model.layout

import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.session.LayerType
import kotlinx.serialization.Serializable

@Serializable
data class KeyDefinition(
    val id: KeyId,
    val type: KeyType = KeyType.CHARACTER,
    val label: String,
    val secondaryLabel: String? = null,
    val commitText: String? = null,
    val weight: Float = 1.0f,
    val isModifier: Boolean = false,
    val isAction: Boolean = false,
    val longPressVariants: List<String> = emptyList(),
    val flickSymbol: String? = null
)

@Serializable
data class RowDefinition(
    val keys: List<KeyDefinition>,
    val leadingInsetDp: Float = 0f,
    val trailingInsetDp: Float = 0f,
    val heightRatio: Float = 1.0f
)

@Serializable
data class LayerDefinition(
    val layerType: LayerType,
    val rows: List<RowDefinition>
)

@Serializable
data class LayoutDefinition(
    val presetId: LayoutPresetId = LayoutPresetId.AERIS_DEFAULT,
    val name: String = "Aeris",
    val geometry: KeyGeometry = KeyGeometry(),
    val layers: Map<LayerType, LayerDefinition>
)
