package com.aeris.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.theme.AerisTheme

@Composable
fun AerisSliderRow(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    valueLabel: String? = null,
    supportingText: String? = null,
    steps: Int = 0,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val colors = AerisTheme.colors
    val titleColor = if (enabled) colors.textPrimary else colors.textDisabled
    val subtitleColor = if (enabled) colors.textSecondary else colors.textDisabled
    val iconTint = if (enabled) colors.textSecondary else colors.textDisabled
    val valueLabelColor = if (enabled) colors.sageAccent else colors.textDisabled

    // TalkBack: announce title + current value
    val sliderDescription = buildString {
        append(title)
        if (valueLabel != null) append(", $valueLabel")
        if (supportingText != null) append(". $supportingText")
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 0.dp)
            .semantics { contentDescription = sliderDescription }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(AerisTheme.spacing.md))
                }
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = titleColor
                    )
                    if (supportingText != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = supportingText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = subtitleColor
                        )
                    }
                }
            }

            if (valueLabel != null) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = valueLabelColor
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = colors.sageAccent,
                activeTrackColor = colors.sageAccent,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledThumbColor = colors.textDisabled,
                disabledActiveTrackColor = colors.textDisabled.copy(alpha = 0.38f)
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
