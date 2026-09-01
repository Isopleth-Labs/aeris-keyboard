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
fun ClipboardScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AerisSubScreenScaffold(
        title = "Clipboard",
        subtitle = "Local ephemeral clipboard history and privacy filters",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Local Ephemeral Clipboard",
            description = "100% in-memory clipboard history with zero cloud storage."
        ) {
            AerisSettingRow(
                title = "Local clipboard history",
                supportingText = "Planned in Milestone 3 · Ephemeral RAM-only buffer with 15-minute auto-purge",
                enabled = false
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                thickness = 0.8.dp
            )

            AerisSettingRow(
                title = "Password & sensitive field suppression",
                supportingText = "Passwords and secure text entries are strictly ignored and never stored",
                enabled = true
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
