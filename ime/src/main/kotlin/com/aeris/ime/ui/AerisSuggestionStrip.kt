package com.aeris.ime.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.render.SuggestionStripMetrics

@Composable
fun AerisSuggestionStrip(
    colors: KeyboardColors,
    metrics: SuggestionStripMetrics = SuggestionStripMetrics(),
    showPreview: Boolean = false,
    onOpenSettings: (() -> Unit)? = null,
    onOpenTheme: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (!showPreview) {
        // Live Aeris Toolbar: 28–30dp calm rail with real working tools only (Settings, Theme)
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(metrics.collapsedHeightDp.dp)
                .background(Color(colors.keyboardBackground))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            // 1. Theme Shortcut Button
            if (onOpenTheme != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp, metrics.collapsedHeightDp.dp)
                        .clickable(onClick = onOpenTheme),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(17.dp)) {
                        val strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val iconColor = Color(colors.secondaryLabelColor)

                        // Smooth rounded palette silhouette
                        val p = Path().apply {
                            moveTo(cx - 6.2f * density, cy + 1.8f * density)
                            cubicTo(
                                cx - 6.2f * density, cy - 5.2f * density,
                                cx + 6.2f * density, cy - 5.2f * density,
                                cx + 6.2f * density, cy + 1.0f * density
                            )
                            cubicTo(
                                cx + 6.2f * density, cy + 5.2f * density,
                                cx + 1.0f * density, cy + 6.2f * density,
                                cx - 1.0f * density, cy + 4.2f * density
                            )
                            cubicTo(
                                cx - 2.0f * density, cy + 3.0f * density,
                                cx - 4.2f * density, cy + 3.0f * density,
                                cx - 6.2f * density, cy + 1.8f * density
                            )
                            close()
                        }
                        drawPath(
                            path = p,
                            color = iconColor,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        // Swatch dots
                        drawCircle(iconColor, radius = 1.1f * density, center = androidx.compose.ui.geometry.Offset(cx - 2.5f * density, cy - 1.8f * density))
                        drawCircle(iconColor, radius = 1.1f * density, center = androidx.compose.ui.geometry.Offset(cx + 2.0f * density, cy - 1.8f * density))
                        drawCircle(iconColor, radius = 1.1f * density, center = androidx.compose.ui.geometry.Offset(cx + 3.2f * density, cy + 1.8f * density))
                    }
                }
            }

            // 2. Settings Shortcut Button
            if (onOpenSettings != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp, metrics.collapsedHeightDp.dp)
                        .clickable(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(17.dp)) {
                        val strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val iconColor = Color(colors.secondaryLabelColor)

                        // Center ring
                        drawCircle(
                            color = iconColor,
                            radius = 2.5f * density,
                            center = androidx.compose.ui.geometry.Offset(cx, cy),
                            style = Stroke(width = strokeWidth)
                        )

                        // 6 Rounded Cog teeth
                        for (i in 0 until 6) {
                            val angle = (i * 60.0 * Math.PI / 180.0).toFloat()
                            val cosA = kotlin.math.cos(angle)
                            val sinA = kotlin.math.sin(angle)
                            val innerR = 4.2f * density
                            val outerR = 6.4f * density
                            drawLine(
                                color = iconColor,
                                start = androidx.compose.ui.geometry.Offset(cx + cosA * innerR, cy + sinA * innerR),
                                end = androidx.compose.ui.geometry.Offset(cx + cosA * outerR, cy + sinA * outerR),
                                strokeWidth = strokeWidth,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
            }
        }
    } else {
        // Editorial Preview Mode:
        // Single continuous calm surface with text words: ease   easier   easily   easiness   ˅
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(metrics.expandedHeightDp.dp)
                .background(Color(colors.keyboardBackground))
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val suggestions = listOf("ease", "easier", "easily", "easiness")
            suggestions.forEach { word ->
                Text(
                    text = word,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Normal,
                    color = Color(colors.secondaryLabelColor)
                )
            }
            // 18dp rounded Chevron vector icon matching Material Symbols Rounded
            Canvas(modifier = Modifier.size(18.dp)) {
                val strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density
                val cx = size.width / 2f
                val cy = size.height / 2f
                val path = Path().apply {
                    moveTo(cx - 4.5f * density, cy - 2.0f * density)
                    lineTo(cx, cy + 2.5f * density)
                    lineTo(cx + 4.5f * density, cy - 2.0f * density)
                }
                drawPath(
                    path = path,
                    color = Color(colors.secondaryLabelColor),
                    style = Stroke(
                        width = strokeWidth,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

