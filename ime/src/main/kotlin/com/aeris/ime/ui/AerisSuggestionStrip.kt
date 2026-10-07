package com.aeris.ime.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.aeris.ime.theme.AerisIconTokens
import com.aeris.ime.theme.AerisThemeTokens

@Composable
fun AerisSuggestionStrip(
    colors: KeyboardColors,
    metrics: SuggestionStripMetrics = SuggestionStripMetrics(),
    suggestionState: SuggestionState = SuggestionState.Idle,
    isTypingActive: Boolean = false,
    onCandidateClick: ((PredictionCandidate) -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    onOpenTheme: (() -> Unit)? = null,
    onOpenClipboard: (() -> Unit)? = null,
    onOpenEmoji: (() -> Unit)? = null,
    onOpenTextTools: (() -> Unit)? = null,
    onOpenVoice: (() -> Unit)? = null,
    onOpenMore: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val railHeightDp = AerisThemeTokens.SUGGESTION_RAIL_HEIGHT_DP.dp
    val candidates = suggestionState.candidates
    var showToolsOverride by remember { mutableStateOf(false) }

    val hasActiveTyping = isTypingActive || (suggestionState.isVisible && (candidates.isNotEmpty() || suggestionState.composingPrefix.isNotEmpty()))

    LaunchedEffect(candidates, suggestionState.composingPrefix, isTypingActive) {
        if (hasActiveTyping) {
            showToolsOverride = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(railHeightDp)
            .background(Color(colors.keyboardBackground))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        if (hasActiveTyping && !showToolsOverride) {
            // Typing-Focused Candidate Rail: Tools collapsed behind one control [::] + 3 Equal Candidate Zones
            val slots = when (candidates.size) {
                0 -> listOf(null, null, null)
                1 -> listOf(null, candidates[0], null)
                2 -> listOf(candidates[0], candidates[1], null)
                else -> listOf(candidates[0], candidates[1], candidates[2])
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Single Collapse/Expand Control: [::] to access tools
                ToolbarActionButton(
                    colors = colors,
                    onClick = { showToolsOverride = true }
                ) { strokeWidth, iconColor, cx, cy, density ->
                    val dotR = 1.3f * density
                    val offset = 3.2f * density
                    drawCircle(iconColor, radius = dotR, center = androidx.compose.ui.geometry.Offset(cx - offset, cy - offset))
                    drawCircle(iconColor, radius = dotR, center = androidx.compose.ui.geometry.Offset(cx + offset, cy - offset))
                    drawCircle(iconColor, radius = dotR, center = androidx.compose.ui.geometry.Offset(cx - offset, cy + offset))
                    drawCircle(iconColor, radius = dotR, center = androidx.compose.ui.geometry.Offset(cx + offset, cy + offset))
                }

                // 3 Equal Candidate Zones across entire remaining width
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    slots.forEachIndexed { index, candidate ->
                        val isCenter = index == 1 || (candidates.size == 1 && index == 1) || (candidates.size == 2 && index == 0)
                        CandidateZone(
                            candidate = candidate,
                            isCenter = isCenter,
                            colors = colors,
                            onCandidateClick = onCandidateClick,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        } else {
            // Full-Width Distributed Utility Rail: 7 Tools with zero blank void
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // 1. More Tools / Collapse button
                ToolbarActionButton(
                    colors = colors,
                    onClick = {
                        if (showToolsOverride) {
                            showToolsOverride = false
                        } else {
                            onOpenMore?.invoke()
                        }
                    }
                ) { strokeWidth, iconColor, cx, cy, density ->
                    if (showToolsOverride) {
                        // Chevron left to return to candidates
                        val p = Path().apply {
                            moveTo(cx + 2.4f * density, cy - 4.5f * density)
                            lineTo(cx - 2.4f * density, cy)
                            lineTo(cx + 2.4f * density, cy + 4.5f * density)
                        }
                        drawPath(p, iconColor, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    } else {
                        // 4 dots icon (::)
                        val dotR = 1.3f * density
                        val offset = 3.2f * density
                        drawCircle(iconColor, radius = dotR, center = androidx.compose.ui.geometry.Offset(cx - offset, cy - offset))
                        drawCircle(iconColor, radius = dotR, center = androidx.compose.ui.geometry.Offset(cx + offset, cy - offset))
                        drawCircle(iconColor, radius = dotR, center = androidx.compose.ui.geometry.Offset(cx - offset, cy + offset))
                        drawCircle(iconColor, radius = dotR, center = androidx.compose.ui.geometry.Offset(cx + offset, cy + offset))
                    }
                }

                // 2. Emoji (😊)
                ToolbarActionButton(
                    colors = colors,
                    onClick = { onOpenEmoji?.invoke() }
                ) { strokeWidth, iconColor, cx, cy, density ->
                    drawSmileyIcon(this, strokeWidth, iconColor, cx, cy, density)
                }

                // 3. Clipboard (📋)
                ToolbarActionButton(
                    colors = colors,
                    onClick = { onOpenClipboard?.invoke() }
                ) { strokeWidth, iconColor, cx, cy, density ->
                    drawClipboardIcon(this, strokeWidth, iconColor, cx, cy, density)
                }

                // 4. Text Editing (✏️)
                ToolbarActionButton(
                    colors = colors,
                    onClick = { onOpenTextTools?.invoke() }
                ) { strokeWidth, iconColor, cx, cy, density ->
                    drawTextEditingIcon(this, strokeWidth, iconColor, cx, cy, density)
                }

                // 5. Theme (🎨)
                ToolbarActionButton(
                    colors = colors,
                    onClick = { onOpenTheme?.invoke() }
                ) { strokeWidth, iconColor, cx, cy, density ->
                    drawPaletteIcon(this, strokeWidth, iconColor, cx, cy, density)
                }

                // 6. Settings (⚙️)
                ToolbarActionButton(
                    colors = colors,
                    onClick = { onOpenSettings?.invoke() }
                ) { strokeWidth, iconColor, cx, cy, density ->
                    drawSettingsGearIcon(this, strokeWidth, iconColor, cx, cy, density)
                }

                // 7. Voice / Mic (🎙️)
                ToolbarActionButton(
                    colors = colors,
                    onClick = { onOpenVoice?.invoke() }
                ) { strokeWidth, iconColor, cx, cy, density ->
                    drawMicrophoneIcon(this, strokeWidth, iconColor, cx, cy, density)
                }
            }
        }
    }
}

@Composable
private fun ToolbarActionButton(
    colors: KeyboardColors,
    onClick: () -> Unit,
    drawIcon: androidx.compose.ui.graphics.drawscope.DrawScope.(
        strokeWidth: Float,
        iconColor: Color,
        cx: Float,
        cy: Float,
        density: Float
    ) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val bg = if (isPressed) Color(colors.keyPressedSurface) else Color.Transparent

    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(18.dp)) {
            val strokeWidth = AerisIconTokens.STROKE_STANDARD_DP * density
            val cx = size.width / 2f
            val cy = size.height / 2f
            val iconColor = Color(colors.secondaryLabelColor)
            drawIcon(strokeWidth, iconColor, cx, cy, density)
        }
    }
}

@Composable
private fun CandidateZone(
    candidate: PredictionCandidate?,
    isCenter: Boolean,
    colors: KeyboardColors,
    onCandidateClick: ((PredictionCandidate) -> Unit)?,
    modifier: Modifier = Modifier
) {
    if (candidate == null) {
        Box(modifier = modifier.fillMaxHeight())
        return
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressedBackground = Color(colors.keyPressedSurface).copy(alpha = 0.55f)
    val idleBackground = Color.Transparent

    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .background(
                color = if (isPressed) pressedBackground else idleBackground,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onCandidateClick?.invoke(candidate) }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = candidate.displayText,
            fontSize = 15.5.sp,
            fontWeight = if (isCenter) FontWeight.Medium else FontWeight.Normal,
            color = if (isCenter) Color(colors.labelColor) else Color(colors.secondaryLabelColor),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

private fun drawSmileyIcon(
    drawScope: androidx.compose.ui.graphics.drawscope.DrawScope,
    strokeWidth: Float,
    iconColor: Color,
    cx: Float,
    cy: Float,
    density: Float
) {
    with(drawScope) {
        val faceRadius = 6.0f * density
        drawCircle(
            color = iconColor,
            radius = faceRadius,
            center = androidx.compose.ui.geometry.Offset(cx, cy),
            style = Stroke(width = strokeWidth)
        )
        val eyeR = 0.9f * density
        drawCircle(iconColor, radius = eyeR, center = androidx.compose.ui.geometry.Offset(cx - 2.2f * density, cy - 1.5f * density))
        drawCircle(iconColor, radius = eyeR, center = androidx.compose.ui.geometry.Offset(cx + 2.2f * density, cy - 1.5f * density))
        val smilePath = Path().apply {
            moveTo(cx - 3.2f * density, cy + 1.2f * density)
            quadraticTo(cx, cy + 4.0f * density, cx + 3.2f * density, cy + 1.2f * density)
        }
        drawPath(smilePath, iconColor, style = Stroke(width = strokeWidth, cap = StrokeCap.Round))
    }
}

private fun drawClipboardIcon(
    drawScope: androidx.compose.ui.graphics.drawscope.DrawScope,
    strokeWidth: Float,
    iconColor: Color,
    cx: Float,
    cy: Float,
    density: Float
) {
    with(drawScope) {
        val bw = 4.6f * density
        val bh = 5.8f * density
        val clipLeft = cx - bw
        val clipTop = cy - bh + 1.6f * density
        val clipRight = cx + bw
        val clipBottom = cy + bh
        val p = Path().apply {
            moveTo(cx - 2.0f * density, clipTop)
            lineTo(clipLeft + 1.4f * density, clipTop)
            quadraticTo(clipLeft, clipTop, clipLeft, clipTop + 1.4f * density)
            lineTo(clipLeft, clipBottom - 1.4f * density)
            quadraticTo(clipLeft, clipBottom, clipLeft + 1.4f * density, clipBottom)
            lineTo(clipRight - 1.4f * density, clipBottom)
            quadraticTo(clipRight, clipBottom, clipRight, clipBottom - 1.4f * density)
            lineTo(clipRight, clipTop + 1.4f * density)
            quadraticTo(clipRight, clipTop, clipRight - 1.4f * density, clipTop)
            lineTo(cx + 2.0f * density, clipTop)
        }
        drawPath(p, iconColor, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val tabPath = Path().apply {
            moveTo(cx - 1.8f * density, clipTop + 1.0f * density)
            lineTo(cx - 1.8f * density, clipTop - 1.5f * density)
            quadraticTo(cx - 1.8f * density, clipTop - 2.4f * density, cx - 0.9f * density, clipTop - 2.4f * density)
            lineTo(cx + 0.9f * density, clipTop - 2.4f * density)
            quadraticTo(cx + 1.8f * density, clipTop - 2.4f * density, cx + 1.8f * density, clipTop - 1.5f * density)
            lineTo(cx + 1.8f * density, clipTop + 1.0f * density)
            close()
        }
        drawPath(tabPath, iconColor, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun drawTextEditingIcon(
    drawScope: androidx.compose.ui.graphics.drawscope.DrawScope,
    strokeWidth: Float,
    iconColor: Color,
    cx: Float,
    cy: Float,
    density: Float
) {
    with(drawScope) {
        val barH = 5.2f * density
        drawLine(iconColor, androidx.compose.ui.geometry.Offset(cx, cy - barH), androidx.compose.ui.geometry.Offset(cx, cy + barH), strokeWidth = strokeWidth * 1.3f, cap = StrokeCap.Round)
        val serifW = 2.4f * density
        drawLine(iconColor, androidx.compose.ui.geometry.Offset(cx - serifW, cy - barH), androidx.compose.ui.geometry.Offset(cx + serifW, cy - barH), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        drawLine(iconColor, androidx.compose.ui.geometry.Offset(cx - serifW, cy + barH), androidx.compose.ui.geometry.Offset(cx + serifW, cy + barH), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        val arrowW = 3.8f * density
        drawLine(iconColor, androidx.compose.ui.geometry.Offset(cx - 2.2f * density, cy), androidx.compose.ui.geometry.Offset(cx - 2.2f * density - arrowW, cy), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        drawLine(iconColor, androidx.compose.ui.geometry.Offset(cx - 2.2f * density - arrowW + 1.8f * density, cy - 1.8f * density), androidx.compose.ui.geometry.Offset(cx - 2.2f * density - arrowW, cy), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        drawLine(iconColor, androidx.compose.ui.geometry.Offset(cx - 2.2f * density - arrowW + 1.8f * density, cy + 1.8f * density), androidx.compose.ui.geometry.Offset(cx - 2.2f * density - arrowW, cy), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        drawLine(iconColor, androidx.compose.ui.geometry.Offset(cx + 2.2f * density, cy), androidx.compose.ui.geometry.Offset(cx + 2.2f * density + arrowW, cy), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        drawLine(iconColor, androidx.compose.ui.geometry.Offset(cx + 2.2f * density + arrowW - 1.8f * density, cy - 1.8f * density), androidx.compose.ui.geometry.Offset(cx + 2.2f * density + arrowW, cy), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        drawLine(iconColor, androidx.compose.ui.geometry.Offset(cx + 2.2f * density + arrowW - 1.8f * density, cy + 1.8f * density), androidx.compose.ui.geometry.Offset(cx + 2.2f * density + arrowW, cy), strokeWidth = strokeWidth, cap = StrokeCap.Round)
    }
}

private fun drawPaletteIcon(
    drawScope: androidx.compose.ui.graphics.drawscope.DrawScope,
    strokeWidth: Float,
    iconColor: Color,
    cx: Float,
    cy: Float,
    density: Float
) {
    with(drawScope) {
        val p = Path().apply {
            moveTo(cx - 5.8f * density, cy + 1.6f * density)
            cubicTo(
                cx - 5.8f * density, cy - 4.8f * density,
                cx + 5.8f * density, cy - 4.8f * density,
                cx + 5.8f * density, cy + 1.0f * density
            )
            cubicTo(
                cx + 5.8f * density, cy + 4.8f * density,
                cx + 1.0f * density, cy + 5.8f * density,
                cx - 1.0f * density, cy + 3.8f * density
            )
            cubicTo(
                cx - 1.8f * density, cy + 2.6f * density,
                cx - 3.8f * density, cy + 2.6f * density,
                cx - 5.8f * density, cy + 1.6f * density
            )
            close()
        }
        drawPath(path = p, color = iconColor, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(iconColor, radius = 0.9f * density, center = androidx.compose.ui.geometry.Offset(cx - 2.4f * density, cy - 1.8f * density))
        drawCircle(iconColor, radius = 0.9f * density, center = androidx.compose.ui.geometry.Offset(cx + 1.8f * density, cy - 1.8f * density))
        drawCircle(iconColor, radius = 0.9f * density, center = androidx.compose.ui.geometry.Offset(cx + 3.0f * density, cy + 1.5f * density))
    }
}

private fun drawSettingsGearIcon(
    drawScope: androidx.compose.ui.graphics.drawscope.DrawScope,
    strokeWidth: Float,
    iconColor: Color,
    cx: Float,
    cy: Float,
    density: Float
) {
    with(drawScope) {
        drawCircle(
            color = iconColor,
            radius = 2.4f * density,
            center = androidx.compose.ui.geometry.Offset(cx, cy),
            style = Stroke(width = strokeWidth)
        )
        for (i in 0 until 6) {
            val angle = (i * 60.0 * Math.PI / 180.0).toFloat()
            val cosA = kotlin.math.cos(angle)
            val sinA = kotlin.math.sin(angle)
            val innerR = 3.8f * density
            val outerR = 6.0f * density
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

private fun drawMicrophoneIcon(
    drawScope: androidx.compose.ui.graphics.drawscope.DrawScope,
    strokeWidth: Float,
    iconColor: Color,
    cx: Float,
    cy: Float,
    density: Float
) {
    with(drawScope) {
        val micW = 2.4f * density
        val micH = 4.4f * density
        val micTopY = cy - 4.5f * density
        drawRoundRect(
            color = iconColor,
            topLeft = androidx.compose.ui.geometry.Offset(cx - micW, micTopY),
            size = androidx.compose.ui.geometry.Size(micW * 2f, micH + 2.8f * density),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(micW, micW),
            style = Stroke(width = strokeWidth)
        )
        val cradleR = 4.2f * density
        val cradlePath = Path().apply {
            moveTo(cx - cradleR, cy - 0.5f * density)
            lineTo(cx - cradleR, cy + 1.2f * density)
            quadraticTo(cx - cradleR, cy + cradleR + 1.2f * density, cx, cy + cradleR + 1.2f * density)
            quadraticTo(cx + cradleR, cy + cradleR + 1.2f * density, cx + cradleR, cy + 1.2f * density)
            lineTo(cx + cradleR, cy - 0.5f * density)
        }
        drawPath(cradlePath, iconColor, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val stemTopY = cy + cradleR + 1.2f * density
        drawLine(iconColor, androidx.compose.ui.geometry.Offset(cx, stemTopY), androidx.compose.ui.geometry.Offset(cx, stemTopY + 3.0f * density), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        drawLine(iconColor, androidx.compose.ui.geometry.Offset(cx - 3.0f * density, stemTopY + 3.0f * density), androidx.compose.ui.geometry.Offset(cx + 3.0f * density, stemTopY + 3.0f * density), strokeWidth = strokeWidth, cap = StrokeCap.Round)
    }
}
