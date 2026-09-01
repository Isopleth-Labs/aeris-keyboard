package com.aeris.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.render.DynamicPalette
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.render.ThemeMode
import com.aeris.engine.layout.EmergencyLayout
import com.aeris.ime.theme.AerisThemeTokens
import com.aeris.ime.ui.AerisKeyboardSurface

@Composable
fun AerisThemePicker(
    selectedMode: ThemeMode,
    selectedPalette: DynamicPalette,
    onModeSelected: (ThemeMode) -> Unit,
    onPaletteSelected: (DynamicPalette) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Primary Mode Selector (System | Light | Dark | Dynamic)
        val modeItems = listOf(
            ModeItem(ThemeMode.SYSTEM, "System", AerisThemeTokens.SAGE),
            ModeItem(ThemeMode.LIGHT, "Light", AerisThemeTokens.SAGE),
            ModeItem(ThemeMode.DARK, "Dark", AerisThemeTokens.DARK),
            ModeItem(ThemeMode.DYNAMIC, "Dynamic", AerisThemeTokens.getPaletteColors(context, selectedPalette))
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            modeItems.forEach { item ->
                val isSelected = item.mode == selectedMode
                ModeCard(
                    item = item,
                    isSelected = isSelected,
                    onClick = { onModeSelected(item.mode) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 2. Dynamic Color Section with 4 Miniature Scaled Aeris Keyboards
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Dynamic Color",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 2x2 Grid of actual miniature Aeris keyboards matching approved reference
            val palettes = listOf(
                DynamicPalette.SAGE,
                DynamicPalette.PEACH,
                DynamicPalette.MIST_BLUE,
                DynamicPalette.LAVENDER
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PaletteMiniKeyboardCard(
                        palette = palettes[0],
                        colors = AerisThemeTokens.SAGE,
                        isSelected = selectedMode == ThemeMode.DYNAMIC && selectedPalette == palettes[0],
                        onClick = { onPaletteSelected(palettes[0]) },
                        modifier = Modifier.weight(1f)
                    )
                    PaletteMiniKeyboardCard(
                        palette = palettes[1],
                        colors = AerisThemeTokens.PEACH,
                        isSelected = selectedMode == ThemeMode.DYNAMIC && selectedPalette == palettes[1],
                        onClick = { onPaletteSelected(palettes[1]) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PaletteMiniKeyboardCard(
                        palette = palettes[2],
                        colors = AerisThemeTokens.MIST_BLUE,
                        isSelected = selectedMode == ThemeMode.DYNAMIC && selectedPalette == palettes[2],
                        onClick = { onPaletteSelected(palettes[2]) },
                        modifier = Modifier.weight(1f)
                    )
                    PaletteMiniKeyboardCard(
                        palette = palettes[3],
                        colors = AerisThemeTokens.LAVENDER,
                        isSelected = selectedMode == ThemeMode.DYNAMIC && selectedPalette == palettes[3],
                        onClick = { onPaletteSelected(palettes[3]) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private data class ModeItem(
    val mode: ThemeMode,
    val label: String,
    val colors: KeyboardColors
)

@Composable
private fun ModeCard(
    item: ModeItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sageAccent = Color(AerisThemeTokens.SAGE.actionKeySurface)
    val outlineColor = if (isSelected) sageAccent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val cardShape = RoundedCornerShape(10.dp)

    Column(
        modifier = modifier
            .clip(cardShape)
            .border(
                width = if (isSelected) 1.2.dp else 0.8.dp,
                color = outlineColor,
                shape = cardShape
            )
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Tonal Swatch preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(item.colors.keyboardBackground))
                .padding(3.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 10.dp, height = 16.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(Color(item.colors.keySurface))
                        .border(0.5.dp, Color(item.colors.keyBorderColor), RoundedCornerShape(2.5.dp))
                )
                Box(
                    modifier = Modifier
                        .size(width = 10.dp, height = 16.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(Color(item.colors.keySurface))
                        .border(0.5.dp, Color(item.colors.keyBorderColor), RoundedCornerShape(2.5.dp))
                )
                Box(
                    modifier = Modifier
                        .size(width = 14.dp, height = 16.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(Color(item.colors.actionKeySurface))
                )
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        // Label
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(sageAccent)
                )
                Spacer(modifier = Modifier.width(3.dp))
            }
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 11.sp,
                color = if (isSelected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PaletteMiniKeyboardCard(
    palette: DynamicPalette,
    colors: KeyboardColors,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewLayout = remember { EmergencyLayout.alphaLowerLayout }
    val sageAccent = Color(AerisThemeTokens.SAGE.actionKeySurface)
    val outlineColor = if (isSelected) sageAccent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val cardShape = RoundedCornerShape(10.dp)

    Column(
        modifier = modifier
            .clip(cardShape)
            .border(
                width = if (isSelected) 1.2.dp else 0.8.dp,
                color = outlineColor,
                shape = cardShape
            )
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(4.dp)
    ) {
        // Actual miniature scaled AerisKeyboardSurface
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(colors.keyboardBackground))
        ) {
            AerisKeyboardSurface(
                compiledLayout = previewLayout,
                colors = colors,
                isInteractive = false
            )
        }

        Spacer(modifier = Modifier.height(5.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(sageAccent)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = palette.displayName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 11.5.sp,
                color = if (isSelected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
