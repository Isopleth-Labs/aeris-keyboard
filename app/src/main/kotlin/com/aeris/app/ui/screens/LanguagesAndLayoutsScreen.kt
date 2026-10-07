package com.aeris.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.components.AerisSettingRow
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.components.AerisSubScreenScaffold
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.language.LanguageDefinitions

@Composable
fun LanguagesAndLayoutsScreen(
    onBackClick: () -> Unit,
    onNavigate: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val config by RuntimeKeyboardConfigStore.config.collectAsState()

    AerisSubScreenScaffold(
        title = "Languages & Layouts",
        subtitle = "Active keyboard layouts and input languages",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Languages & Scripts",
            description = "Manage active input languages. Globe key cycles through enabled languages."
        ) {
            LanguageDefinitions.ALL_SUPPORTED_LANGUAGES.forEachIndexed { index, lang ->
                if (index > 0) {
                    HorizontalDivider(
                        color = AerisTheme.colors.outlineSubtle,
                        thickness = 0.5.dp
                    )
                }

                val isEnabled = config.enabledLanguageTags.contains(lang.languageTag)
                val isCurrent = config.currentLanguageTag == lang.languageTag
                val isOnlyEnabled = isEnabled && config.enabledLanguageTags.size <= 1

                val statusLabel = when {
                    isCurrent -> "Active"
                    isEnabled -> "Enabled"
                    else -> "Disabled"
                }

                val details = when (lang.languageTag) {
                    "hi-IN" -> "${config.activeHindiPresetId.displayName} · Tap to choose layout"
                    "en-US" -> "QWERTY · Tap to configure"
                    else -> "Transliteration (${lang.scriptTag})"
                }

                val supportingText = "$statusLabel · ${lang.languageTag} · $details"

                AerisSettingRow(
                    title = "${lang.displayName} (${lang.nativeName})",
                    supportingText = supportingText,
                    icon = if (isCurrent) Icons.Rounded.Check else null,
                    trailingContent = {
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { checked ->
                                RuntimeKeyboardConfigStore.setLanguageEnabled(lang.languageTag, checked)
                            },
                            enabled = !isOnlyEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = AerisTheme.colors.sageAccent,
                                checkedTrackColor = AerisTheme.colors.sageAccent.copy(alpha = 0.5f),
                                uncheckedThumbColor = AerisTheme.colors.textDisabled,
                                uncheckedTrackColor = AerisTheme.colors.surfaceVariant
                            )
                        )
                    },
                    onClick = {
                        if (lang.languageTag == "hi-IN") {
                            RuntimeKeyboardConfigStore.setCurrentLanguage("hi-IN")
                            onNavigate("settings/languages/hindi-presets")
                        } else if (lang.languageTag == "en-US") {
                            RuntimeKeyboardConfigStore.setCurrentLanguage("en-US")
                            onNavigate("settings/languages/english-settings")
                        } else if (isEnabled) {
                            RuntimeKeyboardConfigStore.setCurrentLanguage(lang.languageTag)
                        }
                    }
                )
            }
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
