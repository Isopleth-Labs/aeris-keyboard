package com.aeris.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import com.aeris.app.ui.theme.AerisTheme as AerisThemeRef
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.components.AerisHapticPicker
import com.aeris.app.ui.components.AerisSettingRow
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.components.AerisSliderRow
import com.aeris.app.ui.components.AerisSubScreenScaffold
import com.aeris.app.ui.components.AerisToggleRow
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import kotlin.math.roundToInt

@Composable
fun KeyboardAndFeelScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentConfig by RuntimeKeyboardConfigStore.config.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current

    AerisSubScreenScaffold(
        title = "Keyboard & Feel",
        subtitle = "Keys, haptics, gestures, and shortcut rules",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        // 1. Keys Section
        AerisSettingsSection(
            title = "Keys",
            description = "Control key presence and layout density."
        ) {
            AerisToggleRow(
                title = "Number row",
                supportingText = "Always show digits 0–9 above letter keys",
                checked = currentConfig.showNumberRow,
                onCheckedChange = { RuntimeKeyboardConfigStore.setShowNumberRow(it) }
            )

            HorizontalDivider(
                color = AerisThemeRef.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Number row for passwords",
                supportingText = "Automatically show number row when entering passwords",
                checked = currentConfig.showNumberRowForPasswords,
                onCheckedChange = { RuntimeKeyboardConfigStore.setShowNumberRowForPasswords(it) }
            )

            HorizontalDivider(
                color = AerisThemeRef.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Language switch key",
                supportingText = "Show globe key on bottom row",
                checked = currentConfig.showLanguageSwitchKey,
                onCheckedChange = { RuntimeKeyboardConfigStore.setShowLanguageSwitchKey(it) }
            )

            HorizontalDivider(
                color = AerisThemeRef.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Comma key",
                supportingText = "Show dedicated comma key on bottom row",
                checked = currentConfig.showCommaKey,
                onCheckedChange = { RuntimeKeyboardConfigStore.setShowCommaKey(it) }
            )

            HorizontalDivider(
                color = AerisThemeRef.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Emoji key",
                supportingText = "Show dedicated emoji key on bottom row",
                checked = currentConfig.showEmojiKey,
                onCheckedChange = { RuntimeKeyboardConfigStore.setShowEmojiKey(it) }
            )

            HorizontalDivider(
                color = AerisThemeRef.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Full stop key",
                supportingText = "Show dedicated period key on bottom row",
                checked = currentConfig.showPeriodKey,
                onCheckedChange = { RuntimeKeyboardConfigStore.setShowPeriodKey(it) }
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        // 2. Shortcuts Section
        AerisSettingsSection(
            title = "Shortcuts & Gestures",
            description = "Typing accelerators and punctuation helpers."
        ) {
            AerisToggleRow(
                title = "Double-space period",
                supportingText = "Double tap on spacebar to insert a period and space",
                checked = currentConfig.doubleSpacePeriod,
                onCheckedChange = { RuntimeKeyboardConfigStore.setDoubleSpacePeriod(it) }
            )

            HorizontalDivider(
                color = AerisThemeRef.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Auto-space after punctuation",
                supportingText = "Insert space automatically after comma, period, or colon",
                checked = currentConfig.autoSpaceAfterPunctuation,
                onCheckedChange = { RuntimeKeyboardConfigStore.setAutoSpaceAfterPunctuation(it) }
            )

            HorizontalDivider(
                color = AerisThemeRef.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Auto-switch after apostrophes",
                supportingText = "Return to letter keyboard immediately after typing an apostrophe (')",
                checked = currentConfig.autoSwitchAfterApostrophes,
                onCheckedChange = { RuntimeKeyboardConfigStore.setAutoSwitchAfterApostrophes(it) }
            )

            HorizontalDivider(
                color = AerisThemeRef.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Touch & hold for symbols",
                supportingText = "Planned in Milestone 2 · Long-press keycaps for secondary symbols",
                enabled = false
            )

            HorizontalDivider(
                color = AerisThemeRef.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Flick keys for symbols",
                supportingText = "Planned in Milestone 2 · Downward drag on keys to enter symbols",
                enabled = false
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        // 3. Key Feedback Section
        AerisSettingsSection(
            title = "Key Feedback & Popups",
            description = "Haptics, touch duration, and visual responses."
        ) {
            AerisToggleRow(
                title = "Keyboard vibration",
                supportingText = "Physical haptic feedback on keypress",
                checked = currentConfig.vibrateOnKeypress,
                onCheckedChange = { RuntimeKeyboardConfigStore.setVibrateOnKeypress(it) }
            )

            AerisHapticPicker(
                selectedIntensity = currentConfig.hapticIntensity,
                onIntensitySelected = { RuntimeKeyboardConfigStore.setHapticIntensity(it) },
                enabled = currentConfig.vibrateOnKeypress
            )

            HorizontalDivider(
                color = AerisThemeRef.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Sound on keypress",
                supportingText = "Play the system keyboard click when typing",
                checked = currentConfig.soundOnKeypress,
                onCheckedChange = { RuntimeKeyboardConfigStore.setSoundOnKeypress(it) }
            )

            HorizontalDivider(
                color = AerisThemeRef.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Key popup on press",
                supportingText = "Show magnified character bubble on touch (suppressed in passwords)",
                checked = currentConfig.keyPopupOnPress,
                onCheckedChange = { RuntimeKeyboardConfigStore.setKeyPopupOnPress(it) }
            )

            HorizontalDivider(
                color = AerisThemeRef.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Contact Response (F2.15R5)",
                supportingText = when (currentConfig.coreVisualMode) {
                    com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V2 -> "Candidate 2"
                    com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V3 -> "Candidate 3"
                    else -> "Candidate 0"
                },
                onClick = {
                    val nextMode = when (currentConfig.coreVisualMode) {
                        com.aeris.core.model.config.CoreVisualMode.VISUAL_OFF -> com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V2
                        com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V2 -> com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V3
                        else -> com.aeris.core.model.config.CoreVisualMode.VISUAL_OFF
                    }
                    RuntimeKeyboardConfigStore.setCoreVisualMode(nextMode)
                    context.sendBroadcast(android.content.Intent("com.aeris.keyboard.action.SET_CORE_VISUAL_MODE").apply {
                        setPackage(context.packageName)
                        putExtra("mode", nextMode.name)
                    })
                }
            )

            AerisSliderRow(
                title = "Touch-and-hold duration",
                supportingText = "Delay for alternate symbols and long-press actions",
                value = currentConfig.longPressDurationMs,
                onValueChange = { RuntimeKeyboardConfigStore.setLongPressDuration(it) },
                valueRange = 100f..700f,
                steps = 11,
                valueLabel = "${currentConfig.longPressDurationMs.roundToInt()} ms"
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
