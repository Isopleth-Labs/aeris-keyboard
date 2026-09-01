package com.aeris.ime.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.SuggestionState
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.render.SuggestionStripMetrics

@Composable
fun AerisSuggestionStrip(
    colors: KeyboardColors,
    metrics: SuggestionStripMetrics = SuggestionStripMetrics(),
    suggestionState: SuggestionState = SuggestionState.Idle,
    onCandidateClick: ((PredictionCandidate) -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    onOpenTheme: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val heightDp = metrics.collapsedHeightDp.dp
    val candidates = suggestionState.candidates

    if (suggestionState.isVisible && candidates.isNotEmpty()) {
        // Active Suggestion Candidates View (Top 3 Candidates)
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(heightDp)
                .background(Color(colors.keyboardBackground))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            candidates.take(3).forEachIndexed { index, candidate ->
                val isCenter = index == 0 || (candidates.size == 3 && index == 1)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .background(
                            color = if (isCenter) Color(colors.suggestionPill) else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onCandidateClick?.invoke(candidate) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = candidate.displayText,
                        fontSize = 13.5.sp,
                        fontWeight = if (isCenter) FontWeight.Medium else FontWeight.Normal,
                        color = Color(colors.labelColor),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }

                if (index < candidates.take(3).size - 1) {
                    // Subtle Divider
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(14.dp)
                            .background(Color(colors.dividerColor).copy(alpha = 0.5f))
                    )
                }
            }
        }
    } else {
        // Calm Tools Rail View (Settings, Theme Shortcuts)
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(heightDp)
                .background(Color(colors.keyboardBackground))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            if (onOpenTheme != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp, heightDp)
                        .clickable(onClick = onOpenTheme),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(17.dp)) {
                        val strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val iconColor = Color(colors.secondaryLabelColor)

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
                        drawCircle(iconColor, radius = 1.1f * density, center = androidx.compose.ui.geometry.Offset(cx - 2.5f * density, cy - 1.8f * density))
                        drawCircle(iconColor, radius = 1.1f * density, center = androidx.compose.ui.geometry.Offset(cx + 2.0f * density, cy - 1.8f * density))
                        drawCircle(iconColor, radius = 1.1f * density, center = androidx.compose.ui.geometry.Offset(cx + 3.2f * density, cy + 1.8f * density))
                    }
                }
            }

            if (onOpenSettings != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp, heightDp)
                        .clickable(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(17.dp)) {
                        val strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val iconColor = Color(colors.secondaryLabelColor)

                        drawCircle(
                            color = iconColor,
                            radius = 2.5f * density,
                            center = androidx.compose.ui.geometry.Offset(cx, cy),
                            style = Stroke(width = strokeWidth)
                        )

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
    }
}
