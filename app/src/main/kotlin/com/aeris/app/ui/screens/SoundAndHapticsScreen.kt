package com.aeris.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.components.AerisHapticPicker
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.components.AerisSubScreenScaffold
import com.aeris.app.ui.components.AerisToggleRow
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore

/**
 * FAST TRACK F2.17.1 — PRODUCTION SETTINGS: SOUND & HAPTICS
 *
 * Implements real, active sound & haptic controls:
 * - Keyboard vibration
 * - Haptic intensity picker (Off, Subtle, Crisp, Firm)
 * - Sound on keypress
 * - Key popup on press
 *
 * All developer/candidate toggles (F2.15R5, G0/G1/G2) have been segregated to the internal test harness.
 */
@Composable
fun SoundAndHapticsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentConfig by RuntimeKeyboardConfigStore.config.collectAsState()

    AerisSubScreenScaffold(
        title = "Sound & haptics",
        subtitle = "Vibration feedback, touch sound, and key popups",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Haptic Feedback",
            description = "Physical tactile response on keypress."
        ) {
            AerisToggleRow(
                title = "Keyboard vibration",
                supportingText = "Tactile vibration when tapping keys",
                checked = currentConfig.vibrateOnKeypress,
                onCheckedChange = { RuntimeKeyboardConfigStore.setVibrateOnKeypress(it) }
            )

            AerisHapticPicker(
                selectedIntensity = currentConfig.hapticIntensity,
                onIntensitySelected = { RuntimeKeyboardConfigStore.setHapticIntensity(it) },
                enabled = currentConfig.vibrateOnKeypress
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        AerisSettingsSection(
            title = "Audio & Visual Feedback",
            description = "Click sounds and character magnification."
        ) {
            AerisToggleRow(
                title = "Sound on keypress",
                supportingText = "Play system keyboard click when typing",
                checked = currentConfig.soundOnKeypress,
                onCheckedChange = { RuntimeKeyboardConfigStore.setSoundOnKeypress(it) }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Key popup on press",
                supportingText = "Show magnified character bubble on touch (suppressed in passwords)",
                checked = currentConfig.keyPopupOnPress,
                onCheckedChange = { RuntimeKeyboardConfigStore.setKeyPopupOnPress(it) }
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
