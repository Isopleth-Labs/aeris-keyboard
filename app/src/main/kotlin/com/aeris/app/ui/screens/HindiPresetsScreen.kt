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
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.layout.LayoutPresetId

@Composable
fun HindiPresetsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val config by RuntimeKeyboardConfigStore.config.collectAsState()
    val activePreset = config.activeHindiPresetId

    AerisSubScreenScaffold(
        title = "Hindi Layout Presets",
        subtitle = "Select your preferred Devanagari typing layout",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Available Layouts",
            description = "Audited Devanagari layouts emitting canonical Unicode output."
        ) {
            AerisSettingRow(
                title = "Hindi Transliteration",
                supportingText = "Type Hindi naturally using English letters",
                icon = if (activePreset == LayoutPresetId.HINDI_TRANSLITERATION) Icons.Rounded.Check else null,
                onClick = {
                    RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_TRANSLITERATION)
                    RuntimeKeyboardConfigStore.setCurrentLanguage("hi-IN")
                }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Enhanced InScript",
                supportingText = "Standard Indian layout",
                icon = if (activePreset == LayoutPresetId.HINDI_ENHANCED_INSCRIPT || activePreset == LayoutPresetId.HINDI_INSCRIPT || activePreset == LayoutPresetId.HINDI_DEFAULT) Icons.Rounded.Check else null,
                onClick = {
                    RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_ENHANCED_INSCRIPT)
                    RuntimeKeyboardConfigStore.setCurrentLanguage("hi-IN")
                }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "KrutiDev Familiar",
                supportingText = "Familiar legacy key positions, Unicode output",
                icon = if (activePreset == LayoutPresetId.HINDI_KRUTIDEV_UNICODE) Icons.Rounded.Check else null,
                onClick = {
                    RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_KRUTIDEV_UNICODE)
                    RuntimeKeyboardConfigStore.setCurrentLanguage("hi-IN")
                }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Remington GAIL",
                supportingText = "Remington GAIL layout, Unicode output",
                icon = if (activePreset == LayoutPresetId.HINDI_REMINGTON) Icons.Rounded.Check else null,
                onClick = {
                    RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_REMINGTON)
                    RuntimeKeyboardConfigStore.setCurrentLanguage("hi-IN")
                }
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Hindi Phonetic (ITRANS)",
                supportingText = "Advanced deterministic transliteration",
                icon = if (activePreset == LayoutPresetId.HINDI_PHONETIC_ITRANS || activePreset == LayoutPresetId.HINDI_PHONETIC) Icons.Rounded.Check else null,
                onClick = {
                    RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_PHONETIC_ITRANS)
                    RuntimeKeyboardConfigStore.setCurrentLanguage("hi-IN")
                }
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        AerisSettingsSection(
            title = "Upcoming Presets",
            description = "Additional presets scheduled in Phase 2B.1c."
        ) {
            AerisSettingRow(
                title = "Aeris Hindi",
                supportingText = "Optimized for touch · Phase 2B.1c-4",
                enabled = false
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Compact",
                supportingText = "Compact Hindi layout · Phase 2B.1c-5",
                enabled = false
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "12-Key",
                supportingText = "12-key Hindi input · Phase 2B.1c-6",
                enabled = false
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
