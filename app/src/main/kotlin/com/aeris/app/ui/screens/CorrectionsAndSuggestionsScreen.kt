package com.aeris.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.components.AerisSettingRow
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.components.AerisSubScreenScaffold
import com.aeris.app.ui.components.AerisToggleRow
import com.aeris.app.ui.theme.AerisTheme

@Composable
fun CorrectionsAndSuggestionsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AerisSubScreenScaffold(
        title = "Corrections & Suggestions",
        subtitle = "Typing assistance, spelling, and suggestion strip rules",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        // 1. Core Correction
        AerisSettingsSection(
            title = "Correction",
            description = "Automatic capitalization and typing corrections."
        ) {
            AerisToggleRow(
                title = "Auto-capitalization",
                supportingText = "Capitalize the first word of each sentence and after periods",
                checked = true,
                onCheckedChange = {}
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                thickness = 0.8.dp
            )

            AerisSettingRow(
                title = "Auto-correction",
                supportingText = "Planned in Milestone 2 · Local statistical ngram language model",
                enabled = false
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        // 2. Spelling & Grammar
        AerisSettingsSection(
            title = "Spelling & Grammar",
            description = "On-device spell checking and error detection."
        ) {
            AerisSettingRow(
                title = "Spell check",
                supportingText = "Planned in Milestone 2 · Underline misspelled words in calm terracotta",
                enabled = false
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                thickness = 0.8.dp
            )

            AerisSettingRow(
                title = "Grammar check",
                supportingText = "Planned in Milestone 2 · Local grammar review without cloud upload",
                enabled = false
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        // 3. Suggestions Rail
        AerisSettingsSection(
            title = "Suggestions Strip",
            description = "Candidate presentation in the 30dp header rail."
        ) {
            AerisToggleRow(
                title = "Suggestion rail",
                supportingText = "Show calm suggestion header above keyboard matrix",
                checked = true,
                onCheckedChange = {}
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                thickness = 0.8.dp
            )

            AerisSettingRow(
                title = "Next-word prediction",
                supportingText = "Planned in Milestone 2 · 100% on-device neural language model",
                enabled = false
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                thickness = 0.8.dp
            )

            AerisSettingRow(
                title = "Offensive word filter",
                supportingText = "Planned in Milestone 2 · Suppress explicit words from candidate strip",
                enabled = false
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
