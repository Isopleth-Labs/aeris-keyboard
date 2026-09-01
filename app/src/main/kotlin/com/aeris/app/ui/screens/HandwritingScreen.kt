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
fun HandwritingScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AerisSubScreenScaffold(
        title = "Handwriting",
        subtitle = "Stylus stroke input and direct handwriting conversion",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Stylus Input",
            description = "Direct text field stylus writing."
        ) {
            AerisSettingRow(
                title = "Direct handwriting recognition",
                supportingText = "Planned in Milestone 3 · On-device ML stroke recognition",
                enabled = false
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                thickness = 0.8.dp
            )

            AerisSettingRow(
                title = "Handwriting speed & stroke width",
                supportingText = "Planned in Milestone 3 · Calibrated stylus input profiles",
                enabled = false
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
