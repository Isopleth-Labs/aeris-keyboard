package com.aeris.core.model.render

import com.aeris.core.model.config.HapticIntensity
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.layout.KeyGeometry
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.LayerType
import com.aeris.core.model.session.ShiftState
import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    DYNAMIC
}

@Serializable
enum class DynamicPalette(val displayName: String) {
    SAGE("Sage"),
    PEACH("Peach"),
    MIST_BLUE("Mist"),
    LAVENDER("Lavender"),
    WALLPAPER("Wallpaper")
}

@Serializable
enum class KeyVisualState {
    NORMAL,
    PRESSED,
    SPECIAL,
    ACTION,
    SHIFT_ACTIVE,
    CAPS_LOCKED,
    DISABLED
}

@Serializable
data class SuggestionStripMetrics(
    val expandedHeightDp: Float = 30f,
    val collapsedHeightDp: Float = 28f
)

@Serializable
data class KeyboardColors(
    val keyboardBackground: Long = 0xFFF5F3EE, // #F5F3EE
    val keyBedSurface: Long = 0xFFF0EEE8,      // #F0EEE8
    val keySurface: Long = 0xFFFBFAF7,         // #FBFAF7
    val keyPressedSurface: Long = 0xFFE1E0D9,   // #E1E0D9
    val specialKeySurface: Long = 0xFFECEAE4,   // #ECEAE4
    val actionKeySurface: Long = 0xFF91A17D,   // #91A17D Muted Sage
    val actionKeyPressed: Long = 0xFF82916F,
    val labelColor: Long = 0xFF252622,
    val secondaryLabelColor: Long = 0xFF6C6D68,
    val textAccent: Long = 0xFFFFFFFF,
    val suggestionSurface: Long = 0xFFF5F3EE,
    val suggestionPill: Long = 0xFFECEAE4,
    val suggestionText: Long = 0xFF252622,
    val dividerColor: Long = 0xFFDEDDD7,
    val keyBorderColor: Long = 0x16000000      // Subtle 0.75dp tonal edge (~20% reduced outline contrast)
)

@Serializable
data class KeyboardTheme(
    val id: String = "aeris_sage",
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicPalette: DynamicPalette = DynamicPalette.SAGE,
    val isDark: Boolean = false,
    val colors: KeyboardColors = KeyboardColors()
)

@Serializable
sealed class GestureVisualState {
    @Serializable
    object Idle : GestureVisualState()

    @Serializable
    data class CursorGlide(val deltaX: Float) : GestureVisualState()

    @Serializable
    data class DeleteSwipe(val wordsCount: Int, val isArmed: Boolean) : GestureVisualState()

    @Serializable
    data class VariantPopup(
        val anchorKeyId: KeyId,
        val anchorVisualBounds: AerisRect,
        val variants: List<String>,
        val selectedIndex: Int
    ) : GestureVisualState()
}

@Serializable
data class KeyboardRenderState(
    val layout: CompiledLayout,
    val presetId: LayoutPresetId = LayoutPresetId.AERIS_DEFAULT,
    val geometry: KeyGeometry = KeyGeometry(),
    val layoutOptions: LayoutOptions = LayoutOptions(),
    val pressedKeyId: KeyId? = null,
    val shiftState: ShiftState = ShiftState.OFF,
    val layerType: LayerType = LayerType.ALPHA_LOWER,
    val editorContext: EditorContext = EditorContext(),
    val theme: KeyboardTheme = KeyboardTheme(),
    val suggestionMetrics: SuggestionStripMetrics = SuggestionStripMetrics(),
    val vibrateOnKeypress: Boolean = true,
    val hapticIntensity: HapticIntensity = HapticIntensity.BALANCED,
    val keyPopupOnPress: Boolean = false,
    val activeGestureVisualState: GestureVisualState = GestureVisualState.Idle,
    val suggestionState: com.aeris.core.model.prediction.SuggestionState = com.aeris.core.model.prediction.SuggestionState.Idle,
    val layoutSessionId: Long = 0L
)
