package com.aeris.core.model.config

import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.render.DynamicPalette
import com.aeris.core.model.render.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable

@Serializable
enum class HapticIntensity(val displayName: String) {
    LIGHT("Light"),
    BALANCED("Balanced"),
    PRECISE("Precise"),
    STRONG("Strong"),
    SYSTEM("System")
}

@Serializable
data class RuntimeKeyboardConfig(
    val presetId: LayoutPresetId = LayoutPresetId.AERIS_DEFAULT,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicPalette: DynamicPalette = DynamicPalette.SAGE,
    val showNumberRow: Boolean = false,
    val showNumberRowForPasswords: Boolean = true,
    val showLanguageSwitchKey: Boolean = true,
    val showCommaKey: Boolean = true,
    val showPeriodKey: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
    val autoSpaceAfterPunctuation: Boolean = false,
    val autoSwitchAfterApostrophes: Boolean = true,
    val vibrateOnKeypress: Boolean = true,
    val hapticIntensity: HapticIntensity = HapticIntensity.BALANCED,
    val keyPopupOnPress: Boolean = false,
    val longPressDurationMs: Float = 300f
) {
    fun toLayoutOptions(
        isPasswordContext: Boolean = false,
        isEmailContext: Boolean = false,
        isUriContext: Boolean = false
    ): LayoutOptions {
        return LayoutOptions(
            showNumberRow = showNumberRow,
            showNumberRowForPasswords = showNumberRowForPasswords,
            showLanguageSwitchKey = showLanguageSwitchKey,
            showCommaKey = showCommaKey,
            showPeriodKey = showPeriodKey,
            isPasswordContext = isPasswordContext,
            isEmailContext = isEmailContext,
            isUriContext = isUriContext
        )
    }
}

/**
 * Process-local observable in-memory configuration store for Stage 1.
 *
 * Lifecycle & Persistence Architecture:
 * - Stage 1: Runtime settings are process-local (RAM-only).
 * - Process recreation: Safe defaults restored.
 * - Persistence: Deferred to post-Stage 1.
 * - Real-time: Emits immediately to both Settings UI and active IME pipeline.
 */
object RuntimeKeyboardConfigStore {

    private val _config = MutableStateFlow(RuntimeKeyboardConfig())
    val config: StateFlow<RuntimeKeyboardConfig> = _config.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        _config.update { it.copy(themeMode = mode) }
    }

    fun setDynamicPalette(palette: DynamicPalette) {
        _config.update { it.copy(dynamicPalette = palette, themeMode = ThemeMode.DYNAMIC) }
    }

    fun setPreset(preset: LayoutPresetId) {
        _config.update { it.copy(presetId = preset) }
    }

    fun setShowNumberRow(show: Boolean) {
        _config.update { it.copy(showNumberRow = show) }
    }

    fun setShowNumberRowForPasswords(show: Boolean) {
        _config.update { it.copy(showNumberRowForPasswords = show) }
    }

    fun setShowLanguageSwitchKey(show: Boolean) {
        _config.update { it.copy(showLanguageSwitchKey = show) }
    }

    fun setShowCommaKey(show: Boolean) {
        _config.update { it.copy(showCommaKey = show) }
    }

    fun setShowPeriodKey(show: Boolean) {
        _config.update { it.copy(showPeriodKey = show) }
    }

    fun setDoubleSpacePeriod(enabled: Boolean) {
        _config.update { it.copy(doubleSpacePeriod = enabled) }
    }

    fun setAutoSpaceAfterPunctuation(enabled: Boolean) {
        _config.update { it.copy(autoSpaceAfterPunctuation = enabled) }
    }

    fun setAutoSwitchAfterApostrophes(enabled: Boolean) {
        _config.update { it.copy(autoSwitchAfterApostrophes = enabled) }
    }

    fun setVibrateOnKeypress(vibrate: Boolean) {
        _config.update { it.copy(vibrateOnKeypress = vibrate) }
    }

    fun setHapticIntensity(intensity: HapticIntensity) {
        _config.update { it.copy(hapticIntensity = intensity) }
    }

    fun setKeyPopupOnPress(popup: Boolean) {
        _config.update { it.copy(keyPopupOnPress = popup) }
    }

    fun setLongPressDuration(duration: Float) {
        _config.update { it.copy(longPressDurationMs = duration) }
    }
}
