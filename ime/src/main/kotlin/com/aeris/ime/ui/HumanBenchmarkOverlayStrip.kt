package com.aeris.ime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.render.KeyboardColors

@Composable
fun HumanBenchmarkOverlayStrip(
    colors: KeyboardColors,
    targetLabel: String,
    progress: String,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(Color(colors.keyBedSurface))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Target Key Pill
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(colors.actionKeySurface)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "TAP: ",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(colors.textAccent).copy(alpha = 0.8f),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "[ $targetLabel ]",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(colors.textAccent),
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Progress text
            Text(
                text = progress,
                style = MaterialTheme.typography.bodySmall,
                color = Color(colors.labelColor),
                fontWeight = FontWeight.Medium
            )

            // Stop Button
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(Color(colors.keySurface), RoundedCornerShape(16.dp))
                    .clickable { onStop() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Stop Benchmark",
                    tint = Color(colors.secondaryLabelColor),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
