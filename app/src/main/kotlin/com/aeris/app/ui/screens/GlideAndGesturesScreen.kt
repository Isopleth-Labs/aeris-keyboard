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
fun GlideAndGesturesScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AerisSubScreenScaffold(
        title = "Glide & Gestures",
        subtitle = "Continuous swipe typing and cursor manipulation",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Glide Typing",
            description = "Continuous swipe input across key centers."
        ) {
            AerisSettingRow(
                title = "Glide typing",
                supportingText = "Planned in Milestone 2 · Real-time spline curve gesture recognition",
                enabled = false
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                thickness = 0.8.dp
            )

            AerisSettingRow(
                title = "Gesture trail",
                supportingText = "Planned in Milestone 2 · Minimal sage ink trace during swipe",
                enabled = false
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        AerisSettingsSection(
            title = "Cursor & Editing Gestures",
            description = "Zero-latency gestural editor control."
        ) {
            AerisSettingRow(
                title = "Spacebar cursor control",
                supportingText = "Planned in Milestone 2 · Slide across spacebar to move cursor horizontally",
                enabled = false
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                thickness = 0.8.dp
            )

            AerisSettingRow(
                title = "Swipe delete",
                supportingText = "Planned in Milestone 2 · Slide left from Backspace to delete whole words",
                enabled = false
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                thickness = 0.8.dp
            )

            AerisSettingRow(
                title = "Character diacritics",
                supportingText = "Planned in Milestone 2 · Long-press character popover for accented glyphs",
                enabled = false
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
