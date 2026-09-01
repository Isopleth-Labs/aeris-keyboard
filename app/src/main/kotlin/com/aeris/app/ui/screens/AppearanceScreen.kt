package com.aeris.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.components.AerisKeyboardPreview
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.components.AerisSubScreenScaffold
import com.aeris.app.ui.components.AerisThemePicker
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.render.ThemeMode

@Composable
fun AppearanceScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentConfig by RuntimeKeyboardConfigStore.config.collectAsState()

    AerisSubScreenScaffold(
        title = "Appearance",
        subtitle = "Themes, dark mode, and dynamic palette tokens",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        // 1. Live Interactive Preview (Using Real Renderer)
        AerisSettingsSection(
            title = "Preview",
            description = "Live rendering using active theme tokens."
        ) {
            Spacer(modifier = Modifier.height(AerisTheme.spacing.xs))
            AerisKeyboardPreview(modifier = Modifier.fillMaxWidth())
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        // 2. Theme Mode & Dynamic Color Picker
        AerisSettingsSection(
            title = "Theme & Palette",
            description = "Choose adaptive calm tones or wallpaper-coordinated colors."
        ) {
            Spacer(modifier = Modifier.height(AerisTheme.spacing.xs))
            AerisThemePicker(
                selectedMode = currentConfig.themeMode,
                selectedPalette = currentConfig.dynamicPalette,
                onModeSelected = { RuntimeKeyboardConfigStore.setThemeMode(it) },
                onPaletteSelected = {
                    RuntimeKeyboardConfigStore.setDynamicPalette(it)
                    RuntimeKeyboardConfigStore.setThemeMode(ThemeMode.DYNAMIC)
                }
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}
