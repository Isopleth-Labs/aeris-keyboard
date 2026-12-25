package com.aeris.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.components.AerisSettingRow
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.components.AerisSubScreenScaffold
import com.aeris.app.ui.theme.AerisTheme

/**
 * F2.17.2 — PRODUCTION ABOUT SCREEN
 * Human product copy, factual release versioning, open-source licenses.
 */
@Composable
fun AboutScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AerisSubScreenScaffold(
        title = "About",
        subtitle = "Version, licenses, and product information",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Aeris Keyboard"
        ) {
            AerisSettingRow(
                title = "Version",
                supportingText = "Private multilingual typing for Android",
                icon = Icons.Rounded.Info,
                trailingContent = {
                    Text(
                        text = "0.1.0",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AerisTheme.colors.textSecondary
                    )
                }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Privacy policy",
                supportingText = "Processing stays on your device. Zero internet permissions requested.",
                icon = Icons.Rounded.Policy,
                enabled = true
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Open-source licenses",
                supportingText = "Open-source software, models, and third-party notices",
                enabled = true
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
