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
import com.aeris.app.ui.theme.AerisTheme

@Composable
fun DictionaryScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AerisSubScreenScaffold(
        title = "Dictionary",
        subtitle = "Session vocabulary & typing adaptation",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Session Learning",
            description = "Aeris can adapt suggestions while the keyboard is running. Learned words are kept strictly in memory and are not permanently stored on disk in this version."
        ) {
            AerisSettingRow(
                title = "In-memory adaptation",
                supportingText = "Active for normal text sessions · Resets automatically on process restart",
                enabled = true
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        AerisSettingsSection(
            title = "Persistent Vocabulary (Post-Launch)",
            description = "Custom user dictionaries and shortcut expansion are planned for a future release."
        ) {
            AerisSettingRow(
                title = "Personal words & abbreviations",
                supportingText = "Deferred post-launch · Local user dictionary",
                enabled = false
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                thickness = 0.8.dp
            )

            AerisSettingRow(
                title = "Shortcut expansion",
                supportingText = "Deferred post-launch · Text shortcut expansion",
                enabled = false
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
