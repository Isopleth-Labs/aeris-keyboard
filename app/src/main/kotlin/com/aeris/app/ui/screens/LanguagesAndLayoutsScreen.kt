package com.aeris.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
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
fun LanguagesAndLayoutsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AerisSubScreenScaffold(
        title = "Languages & Layouts",
        subtitle = "Active keyboard layouts and input languages",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Active Keyboards",
            description = "Installed layouts and script engines."
        ) {
            AerisSettingRow(
                title = "English (US)",
                supportingText = "QWERTY · Active system layout",
                icon = Icons.Rounded.Check,
                onClick = {}
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        AerisSettingsSection(
            title = "Layout Options",
            description = "Physical keycap arrangement on the 1000-unit virtual matrix."
        ) {
            AerisSettingRow(
                title = "QWERTY",
                supportingText = "Default Latin layout with balanced 1.50w outer keys",
                icon = Icons.Rounded.Check,
                onClick = {}
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "QWERTZ / AZERTY / Dvorak",
                supportingText = "Planned in Milestone 2 · Multi-layout repository",
                enabled = false
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Add language",
                supportingText = "Planned in Milestone 2 · 500+ on-device locale dictionaries",
                enabled = false
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
