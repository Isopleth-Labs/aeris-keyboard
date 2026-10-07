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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.config.HapticIntensity
import com.aeris.ime.theme.AerisThemeTokens

@Composable
fun AerisHapticPicker(
    selectedIntensity: HapticIntensity,
    onIntensitySelected: (HapticIntensity) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val sageAccent = Color(AerisThemeTokens.SAGE.actionKeySurface)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 2.dp)
    ) {
        Text(
            text = "Haptic intensity",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = if (enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Physical keyboard feedback profile",
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
            fontSize = 13.sp
        )

        Spacer(modifier = Modifier.height(10.dp))

        val displayedIntensities = listOf(HapticIntensity.OFF, HapticIntensity.LIGHT, HapticIntensity.MEDIUM)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            displayedIntensities.forEach { intensity ->
                val isSelected = intensity == selectedIntensity
                val chipShape = RoundedCornerShape(8.dp)
                val outlineColor = when {
                    !enabled -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)
                    isSelected -> sageAccent
                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(chipShape)
                        .border(
                            width = if (isSelected && enabled) 1.2.dp else 0.8.dp,
                            color = outlineColor,
                            shape = chipShape
                        )
                        .background(
                            if (isSelected && enabled) sageAccent.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface
                        )
                        .clickable(enabled = enabled) { onIntensitySelected(intensity) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = intensity.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected && enabled) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 11.5.sp,
                        color = when {
                            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            isSelected -> if (MaterialTheme.colorScheme.background == Color(0xFF1F211F)) Color(0xFFF1F2ED) else sageAccent
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}
