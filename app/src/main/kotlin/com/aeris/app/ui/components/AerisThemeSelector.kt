package com.aeris.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.aeris.core.model.render.DynamicPalette
import com.aeris.core.model.render.ThemeMode

@Composable
fun AerisThemeSelector(
    selectedMode: ThemeMode,
    selectedPalette: DynamicPalette,
    onModeSelected: (ThemeMode) -> Unit,
    onPaletteSelected: (DynamicPalette) -> Unit,
    modifier: Modifier = Modifier
) {
    AerisThemePicker(
        selectedMode = selectedMode,
        selectedPalette = selectedPalette,
        onModeSelected = onModeSelected,
        onPaletteSelected = onPaletteSelected,
        modifier = modifier
    )
}
