package com.aeris.ime.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.render.DynamicPalette
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.render.KeyboardTheme
import com.aeris.core.model.render.ThemeMode
import com.aeris.ime.theme.AerisThemeTokens

private data class ThemeOption(
    val id: String,
    val name: String,
    val themeMode: ThemeMode,
    val palette: DynamicPalette,
    val previewBg: Long,
    val previewKey: Long,
    val previewAction: Long,
    val previewLabel: Long
)

private val CURATED_THEMES = listOf(
    ThemeOption(
        id = "aeris_sage",
        name = "Sage (Light)",
        themeMode = ThemeMode.LIGHT,
        palette = DynamicPalette.SAGE,
        previewBg = AerisThemeTokens.SAGE.keyboardBackground,
        previewKey = AerisThemeTokens.SAGE.keySurface,
        previewAction = AerisThemeTokens.SAGE.actionKeySurface,
        previewLabel = AerisThemeTokens.SAGE.labelColor
    ),
    ThemeOption(
        id = "aeris_dark",
        name = "Charcoal (Dark)",
        themeMode = ThemeMode.DARK,
        palette = DynamicPalette.SAGE,
        previewBg = AerisThemeTokens.DARK.keyboardBackground,
        previewKey = AerisThemeTokens.DARK.keySurface,
        previewAction = AerisThemeTokens.DARK.actionKeySurface,
        previewLabel = AerisThemeTokens.DARK.labelColor
    ),
    ThemeOption(
        id = "aeris_peach",
        name = "Peach Warm",
        themeMode = ThemeMode.DYNAMIC,
        palette = DynamicPalette.PEACH,
        previewBg = AerisThemeTokens.PEACH.keyboardBackground,
        previewKey = AerisThemeTokens.PEACH.keySurface,
        previewAction = AerisThemeTokens.PEACH.actionKeySurface,
        previewLabel = AerisThemeTokens.PEACH.labelColor
    ),
    ThemeOption(
        id = "aeris_mist",
        name = "Mist Blue",
        themeMode = ThemeMode.DYNAMIC,
        palette = DynamicPalette.MIST_BLUE,
        previewBg = AerisThemeTokens.MIST_BLUE.keyboardBackground,
        previewKey = AerisThemeTokens.MIST_BLUE.keySurface,
        previewAction = AerisThemeTokens.MIST_BLUE.actionKeySurface,
        previewLabel = AerisThemeTokens.MIST_BLUE.labelColor
    ),
    ThemeOption(
        id = "aeris_lavender",
        name = "Lavender",
        themeMode = ThemeMode.DYNAMIC,
        palette = DynamicPalette.LAVENDER,
        previewBg = AerisThemeTokens.LAVENDER.keyboardBackground,
        previewKey = AerisThemeTokens.LAVENDER.keySurface,
        previewAction = AerisThemeTokens.LAVENDER.actionKeySurface,
        previewLabel = AerisThemeTokens.LAVENDER.labelColor
    )
)

@Composable
fun InKeyboardThemePanel(
    colors: KeyboardColors,
    currentTheme: KeyboardTheme,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(colors.keyboardBackground))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        // Header Row: ABC back button, title
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(32.dp)
                    .background(Color(colors.keySurface), shape = RoundedCornerShape(8.dp))
                    .clickable { onClose() }
                    .padding(horizontal = 12.dp)
            ) {
                Text(
                    text = "ABC",
                    color = Color(colors.labelColor),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "Themes",
                color = Color(colors.labelColor),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )

            Box(modifier = Modifier.size(32.dp))
        }

        // Curated Theme Cards
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            items(CURATED_THEMES, key = { it.id }) { themeOption ->
                val isSelected = when (themeOption.themeMode) {
                    ThemeMode.DARK -> currentTheme.mode == ThemeMode.DARK
                    ThemeMode.LIGHT -> currentTheme.mode == ThemeMode.LIGHT
                    ThemeMode.DYNAMIC -> currentTheme.mode == ThemeMode.DYNAMIC && currentTheme.dynamicPalette == themeOption.palette
                    else -> false
                }

                ThemeCard(
                    themeOption = themeOption,
                    isSelected = isSelected,
                    colors = colors,
                    onClick = {
                        if (themeOption.themeMode == ThemeMode.DARK) {
                            RuntimeKeyboardConfigStore.setThemeMode(ThemeMode.DARK)
                        } else if (themeOption.themeMode == ThemeMode.LIGHT) {
                            RuntimeKeyboardConfigStore.setThemeMode(ThemeMode.LIGHT)
                        } else {
                            RuntimeKeyboardConfigStore.setDynamicPalette(themeOption.palette)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ThemeCard(
    themeOption: ThemeOption,
    isSelected: Boolean,
    colors: KeyboardColors,
    onClick: () -> Unit
) {
    val borderColor = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyBorderColor)
    val borderWidth = if (isSelected) 2.dp else 1.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(84.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(themeOption.previewBg))
            .border(borderWidth, borderColor, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(10.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = themeOption.name,
                    color = Color(themeOption.previewLabel),
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                )

                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(Color(themeOption.previewAction), shape = CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✓",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Swatch keycaps preview
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp, 18.dp)
                        .background(Color(themeOption.previewKey), shape = RoundedCornerShape(4.dp))
                )
                Box(
                    modifier = Modifier
                        .size(24.dp, 18.dp)
                        .background(Color(themeOption.previewKey), shape = RoundedCornerShape(4.dp))
                )
                Box(
                    modifier = Modifier
                        .size(32.dp, 18.dp)
                        .background(Color(themeOption.previewAction), shape = RoundedCornerShape(4.dp))
                )
            }
        }
    }
}
