package com.aeris.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.components.AerisSettingRow
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.components.AerisSubScreenScaffold
import com.aeris.app.ui.components.AerisToggleRow
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.transliteration.TransliterationLanguage

@Composable
fun EnglishSettingsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val config by RuntimeKeyboardConfigStore.config.collectAsState()

    AerisSubScreenScaffold(
        title = "English (US)",
        subtitle = "English, Hinglish and script conversion",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Suggestions",
            description = if (config.transliterationEnabled) {
                "Turn off Natural Transliteration to type Hindi in Roman letters."
            } else {
                "Write in English and Hindi on the same QWERTY layout."
            }
        ) {
            AerisToggleRow(
                title = "Hinglish suggestions",
                supportingText = "Suggest Roman spellings and next words, like mujhe and lag raha",
                checked = config.hinglishSuggestions,
                onCheckedChange = RuntimeKeyboardConfigStore::setHinglishSuggestions
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        AerisSettingsSection(
            title = "Natural Transliteration",
            description = "Type in English letters and automatically convert to Indic script."
        ) {
            AerisToggleRow(
                title = "Natural Transliteration",
                supportingText = "Convert Latin keystrokes to Indian script words",
                checked = config.transliterationEnabled,
                onCheckedChange = { enabled ->
                    RuntimeKeyboardConfigStore.setTransliterationEnabled(enabled)
                }
            )

            if (config.transliterationEnabled) {
                HorizontalDivider(
                    color = AerisTheme.colors.outlineSubtle,
                    thickness = 0.5.dp
                )

                AerisSettingRow(
                    title = "Transliterate to",
                    supportingText = "Hindi",
                    icon = Icons.Rounded.Check,
                    onClick = {
                        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
