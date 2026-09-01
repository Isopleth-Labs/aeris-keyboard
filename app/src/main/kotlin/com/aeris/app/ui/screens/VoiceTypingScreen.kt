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
fun VoiceTypingScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AerisSubScreenScaffold(
        title = "Voice Typing",
        subtitle = "On-device speech-to-text dictation",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Speech Engine",
            description = "Dictate text using on-device neural acoustic models."
        ) {
            AerisSettingRow(
                title = "On-device voice typing",
                supportingText = "Planned in Milestone 3 · Uses SpeechRecognizer.createOnDeviceSpeechRecognizer() when available",
                enabled = false
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                thickness = 0.8.dp
            )

            AerisSettingRow(
                title = "Zero audio transmission guarantee",
                supportingText = "Aeris never records, transmits, or donates voice audio snippets to remote servers",
                enabled = true
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
