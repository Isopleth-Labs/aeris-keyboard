package com.aeris.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.components.AerisSliderRow
import com.aeris.app.ui.components.AerisSubScreenScaffold
import com.aeris.app.ui.components.AerisToggleRow
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import kotlin.math.roundToInt

/**
 * FAST TRACK F2.17.1 — PRODUCTION SETTINGS: LAYOUT
 *
 * Implements real, active layout controls:
 * - Number row
 * - Number row for passwords
 * - Language switch key
 * - Comma key
 * - Emoji key
 * - Full stop key
 * - Touch-and-hold duration slider
 */
@Composable
fun LayoutScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentConfig by RuntimeKeyboardConfigStore.config.collectAsState()

    AerisSubScreenScaffold(
        title = "Layout",
        subtitle = "Key presence, bottom row shortcuts, and touch timing",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Keys",
            description = "Control key presence and bottom row layout."
        ) {
            AerisToggleRow(
                title = "Number row",
                supportingText = "Always show digits 0–9 above letter keys",
                checked = currentConfig.showNumberRow,
                onCheckedChange = { RuntimeKeyboardConfigStore.setShowNumberRow(it) }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Number row for passwords",
                supportingText = "Automatically show number row when entering passwords",
                checked = currentConfig.showNumberRowForPasswords,
                onCheckedChange = { RuntimeKeyboardConfigStore.setShowNumberRowForPasswords(it) }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Language switch key",
                supportingText = "Show globe key on bottom row",
                checked = currentConfig.showLanguageSwitchKey,
                onCheckedChange = { RuntimeKeyboardConfigStore.setShowLanguageSwitchKey(it) }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Comma key",
                supportingText = "Show dedicated comma key on bottom row",
                checked = currentConfig.showCommaKey,
                onCheckedChange = { RuntimeKeyboardConfigStore.setShowCommaKey(it) }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Emoji key",
                supportingText = "Show dedicated emoji key on bottom row",
                checked = currentConfig.showEmojiKey,
                onCheckedChange = { RuntimeKeyboardConfigStore.setShowEmojiKey(it) }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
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

        AerisSettingsSection(
            title = "Key Timing",
            description = "Hold duration for secondary symbols and long-press."
        ) {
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
