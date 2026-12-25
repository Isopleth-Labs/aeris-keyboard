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
import com.aeris.app.ui.components.AerisSubScreenScaffold
import com.aeris.app.ui.components.AerisToggleRow
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore

/**
 * FAST TRACK F2.17.1 — PRODUCTION SETTINGS: TYPING
 *
 * Implements real, active typing controls:
 * - Auto-capitalization
 * - Double-space period
 * - Auto-space after punctuation
 * - Auto-switch after apostrophes
 * - Suggestion rail visibility
 */
@Composable
fun TypingScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentConfig by RuntimeKeyboardConfigStore.config.collectAsState()

    AerisSubScreenScaffold(
        title = "Typing",
        subtitle = "Text input assistance, capitalization, and punctuation rules",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Text Corrections",
            description = "Automatic adjustments while typing."
        ) {
            AerisToggleRow(
                title = "Auto-capitalization",
                supportingText = "Capitalize the first word of each sentence and after periods",
                checked = currentConfig.autoCapitalization,
                onCheckedChange = { RuntimeKeyboardConfigStore.setAutoCapitalization(it) }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Double-space period",
                supportingText = "Double tap on spacebar to insert a period and space",
                checked = currentConfig.doubleSpacePeriod,
                onCheckedChange = { RuntimeKeyboardConfigStore.setDoubleSpacePeriod(it) }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Auto-space after punctuation",
                supportingText = "Insert space automatically after comma, period, or colon",
                checked = currentConfig.autoSpaceAfterPunctuation,
                onCheckedChange = { RuntimeKeyboardConfigStore.setAutoSpaceAfterPunctuation(it) }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisToggleRow(
                title = "Auto-switch after apostrophes",
                supportingText = "Return to letter keyboard immediately after typing an apostrophe (')",
                checked = currentConfig.autoSwitchAfterApostrophes,
                onCheckedChange = { RuntimeKeyboardConfigStore.setAutoSwitchAfterApostrophes(it) }
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        AerisSettingsSection(
            title = "Suggestions Strip",
            description = "Candidate presentation in the header rail."
        ) {
            AerisToggleRow(
                title = "Suggestion rail",
                supportingText = "Show calm suggestion header above keyboard matrix",
                checked = currentConfig.showSuggestionStrip,
                onCheckedChange = { RuntimeKeyboardConfigStore.setShowSuggestionStrip(it) }
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
