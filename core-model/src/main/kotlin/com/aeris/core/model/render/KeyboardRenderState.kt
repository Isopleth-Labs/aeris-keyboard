package com.aeris.core.model.render

import com.aeris.core.model.config.CoreVisualMode
import com.aeris.core.model.config.HapticIntensity
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.layout.KeyGeometry
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.LayerType
import com.aeris.core.model.session.ShiftState
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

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
    val expandedHeightDp: Float = 44f,
    val collapsedHeightDp: Float = 44f
)

@Serializable
enum class PressTonalProfile {
    VERY_SUBTLE, // ~2% luminance delta: delicate optical touch confirmation on smooth glass
    SUBTLE,      // ~4% luminance delta: soft tonal compression
    CURRENT      // ~10.4% luminance delta: dark mechanical key depression
}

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
) {
    fun resolveKeyPressedSurface(profile: PressTonalProfile, isDark: Boolean = false): Long {
        return when (profile) {
            PressTonalProfile.CURRENT -> keyPressedSurface
            PressTonalProfile.SUBTLE -> if (isDark) 0xFF32332F else 0xFFF0EEE7
            PressTonalProfile.VERY_SUBTLE -> if (isDark) 0xFF2E2F2C else 0xFFF5F4EE
        }
    }

    fun resolveActionKeyPressed(profile: PressTonalProfile): Long {
        return when (profile) {
            PressTonalProfile.CURRENT -> actionKeyPressed
            PressTonalProfile.SUBTLE -> 0xFF8A9A76
            PressTonalProfile.VERY_SUBTLE -> 0xFF8E9E7A
        }
    }

    /**
     * F2.15R4 Contact Acknowledgement Profiles:
     * C2: Restrained dark tonal acknowledgement (~2.0% luminance lift: #323532 -> #383B38)
     * C3: Slightly stronger restrained dark tonal acknowledgement (~4.0% luminance lift: #323532 -> #404340)
     * Guaranteed zero white/cream flash (#E1E0D9), zero border flash, and zero geometry mutation.
     */
    fun resolveContactAckSurface(
        isAction: Boolean,
        isModifier: Boolean,
        isDark: Boolean = true,
        mode: CoreVisualMode = CoreVisualMode.CONTACT_ACK_V1
    ): Long {
        return when (mode) {
            CoreVisualMode.CONTACT_ACK_V2 -> when {
                isAction -> if (isDark) 0xFF586E54 else 0xFF8A9A76
                isModifier -> if (isDark) 0xFF2D302D else 0xFFDFDDD6
                else -> if (isDark) 0xFF383B38 else 0xFFEFECE5
            }
            CoreVisualMode.CONTACT_ACK_V3 -> when {
                isAction -> if (isDark) 0xFF60765C else 0xFF92A27E
                isModifier -> if (isDark) 0xFF333733 else 0xFFE5E3DC
                else -> if (isDark) 0xFF404340 else 0xFFF5F2EB
            }
            else -> when { // CONTACT_ACK_V1 default
                isAction -> if (isDark) 0xFF5C7258 else 0xFF8E9E7A
                isModifier -> if (isDark) 0xFF303330 else 0xFFE2E0D9
                else -> if (isDark) 0xFF3B3E3B else 0xFFF2EFE8
            }
        }
    }

    fun resolveContactAckSurface(key: CompiledKey, isDark: Boolean = true, mode: CoreVisualMode = CoreVisualMode.CONTACT_ACK_V1): Long {
        return resolveContactAckSurface(
            isAction = key.isAction || key.type == KeyType.ENTER,
            isModifier = key.isModifier,
            isDark = isDark,
            mode = mode
        )
    }
}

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
    val hapticIntensity: HapticIntensity = HapticIntensity.SYSTEM,
    val keyPopupOnPress: Boolean = false,
    val activeGestureVisualState: GestureVisualState = GestureVisualState.Idle,
    val suggestionState: com.aeris.core.model.prediction.SuggestionState = com.aeris.core.model.prediction.SuggestionState.Idle,
    val activeToolPanel: ActiveToolPanel = ActiveToolPanel.NONE,
    val heightPreset: com.aeris.core.model.config.KeyboardHeightPreset = com.aeris.core.model.config.KeyboardHeightPreset.STANDARD,
    val layoutSessionId: Long = 0L,
    val benchmarkActive: Boolean = false,
    val benchmarkTargetKeyId: KeyId? = null,
    val benchmarkTargetLabel: String = "",
    val benchmarkProgress: String = "",
    val pressTonalProfile: PressTonalProfile = PressTonalProfile.VERY_SUBTLE,
    val releaseDurationMs: Int = 0,
    val pressBubbleStyle: PressBubbleStyle = PressBubbleStyle.OFF,
    val pressIntensity: PressIntensity = PressIntensity.SOFT,
    val bubbleFadeDurationMs: Int = 0,
    val touchDeliveryMode: com.aeris.core.model.config.TouchDeliveryMode = com.aeris.core.model.config.TouchDeliveryMode.COMPOSE_POINTER_INPUT,
    val coreVisualMode: com.aeris.core.model.config.CoreVisualMode = com.aeris.core.model.config.CoreVisualMode.VISUAL_OFF,
    val hapticCandidateV3: com.aeris.core.model.config.HapticCandidateV3 = com.aeris.core.model.config.HapticCandidateV3.A,
    val hapticTimingPoint: com.aeris.core.model.config.HapticTimingPoint = com.aeris.core.model.config.HapticTimingPoint.AFTER_HIT_TEST,
    // Raw surface-pixel touch coordinate for glass bubble origin (not serialized)
    @Transient val activeTouchX: Float = 0f,
    @Transient val activeTouchY: Float = 0f,
    val showSuggestionStrip: Boolean = true
) {
    val railHeightDp: Float
        get() = when {
            editorContext.layoutMode.isKeypad -> 0f
            benchmarkActive -> suggestionMetrics.expandedHeightDp
            !showSuggestionStrip -> 0f
            suggestionState.isVisible -> suggestionMetrics.expandedHeightDp
            else -> suggestionMetrics.collapsedHeightDp
        }
}
