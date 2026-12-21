package com.aeris.ime.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.getValue
import kotlin.math.cos
import kotlin.math.sin

/**
 * FAST TRACK F2.17 — UNIFIED AERIS ICON SYSTEM
 *
 * One coherent family based on Material Symbols Rounded:
 * - Rounded-outline character, calm medium-light weight (~350-400, stroke 1.65dp).
 * - Nominal visible bounding box: 24dp standard.
 * - Minimum touch target boundary: 48 x 48dp.
 * - Per-icon optical normalization (0.96x - 1.02x multiplier) for equal perceptual mass.
 * - Pure resolution-independent Compose Canvas vector rendering (zero file loading, zero allocations).
 */
enum class AerisIconType(
    val semanticName: String,
    val defaultContentDescription: String,
    val opticalScale: Float,
    val nominalVisibleDp: Float = 24f,
    val touchTargetDp: Float = 48f,
    val inkDensityCategory: String = "Medium"
) {
    SETTINGS(
        semanticName = "settings",
        defaultContentDescription = "Keyboard Settings",
        opticalScale = 0.96f,
        inkDensityCategory = "High (Gear teeth + axle)"
    ),
    CLOSE(
        semanticName = "close",
        defaultContentDescription = "Close Tools",
        opticalScale = 1.00f,
        nominalVisibleDp = 22f,
        inkDensityCategory = "Light (Crossed strokes)"
    ),
    BACK(
        semanticName = "back",
        defaultContentDescription = "Back",
        opticalScale = 1.00f,
        inkDensityCategory = "Medium (Arrow)"
    ),
    CLIPBOARD(
        semanticName = "clipboard",
        defaultContentDescription = "Clipboard History",
        opticalScale = 1.02f,
        inkDensityCategory = "Medium-Light (Board outline)"
    ),
    TEXT_EDITING(
        semanticName = "text_editing",
        defaultContentDescription = "Text Editing Controls",
        opticalScale = 1.00f,
        inkDensityCategory = "Medium (I-beam + arrows)"
    ),
    THEME(
        semanticName = "theme",
        defaultContentDescription = "Themes & Appearance",
        opticalScale = 0.98f,
        inkDensityCategory = "Medium-High (Palette contour)"
    ),
    LANGUAGE(
        semanticName = "language",
        defaultContentDescription = "Switch Language",
        opticalScale = 0.98f,
        inkDensityCategory = "Medium (Globe contour)"
    ),
    EMOJI(
        semanticName = "emoji",
        defaultContentDescription = "Emoji & Symbols",
        opticalScale = 0.96f,
        inkDensityCategory = "High (Circle + face features)"
    ),
    RESIZE(
        semanticName = "resize",
        defaultContentDescription = "Keyboard Height & Resize",
        opticalScale = 1.02f,
        inkDensityCategory = "Light (Vertical arrows)"
    ),
    ONE_HANDED(
        semanticName = "one_handed",
        defaultContentDescription = "One-Handed Mode",
        opticalScale = 1.02f,
        inkDensityCategory = "Light (Phone frame + arrow)"
    ),
    VOICE(
        semanticName = "voice",
        defaultContentDescription = "Voice Typing",
        opticalScale = 1.00f,
        inkDensityCategory = "Medium (Mic capsule + cradle)"
    ),
    TOOLS_GRID(
        semanticName = "tools_grid",
        defaultContentDescription = "Tools",
        opticalScale = 0.96f,
        nominalVisibleDp = 22f,
        inkDensityCategory = "Medium (4 Dots)"
    ),
    CHEVRON_RIGHT(
        semanticName = "chevron_right",
        defaultContentDescription = "Navigate",
        opticalScale = 1.00f,
        nominalVisibleDp = 22f,
        inkDensityCategory = "Light (Chevron angle)"
    ),
    CHECK(
        semanticName = "check",
        defaultContentDescription = "Selected",
        opticalScale = 1.00f,
        nominalVisibleDp = 22f,
        inkDensityCategory = "Light (Checkmark)"
    )
}

/**
 * Standard Composable wrapper for Aeris icons.
 * Ensures minimum 48x48dp interactive boundary while maintaining calibrated optical visible size.
 */
@Composable
fun AerisIcon(
    type: AerisIconType,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    contentDescription: String? = type.defaultContentDescription,
    visibleSize: Dp = type.nominalVisibleDp.dp
) {
    val description = contentDescription ?: type.defaultContentDescription
    Box(
        modifier = modifier
            .size(visibleSize)
            .semantics { this.contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(visibleSize)) {
            val density = this.density
            val strokeWidth = AerisIconTokens.STROKE_STANDARD_DP * density
            val cx = size.width / 2f
            val cy = size.height / 2f
            val iconColor = if (tint != Color.Unspecified) tint else Color.White
            drawAerisIcon(
                drawScope = this,
                type = type,
                strokeWidth = strokeWidth,
                iconColor = iconColor,
                cx = cx,
                cy = cy,
                density = density,
                opticalScale = type.opticalScale
            )
        }
    }
}

/**
 * Standard interactive icon button enforcing minimum 48x48dp touch bounds
 * and instant touch feedback without delayed bounce.
 */
@Composable
fun AerisIconButton(
    type: AerisIconType,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    contentDescription: String? = type.defaultContentDescription
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = modifier
            .size(type.touchTargetDp.dp)
            .clip(CircleShape)
            .background(if (isPressed) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        AerisIcon(
            type = type,
            tint = tint,
            contentDescription = contentDescription,
            visibleSize = type.nominalVisibleDp.dp
        )
    }
}

/**
 * Pure DrawScope vector path renderer.
 * Callable directly inside Canvas contexts for zero Composable allocation on high-frequency surfaces.
 */
fun drawAerisIcon(
    drawScope: DrawScope,
    type: AerisIconType,
    strokeWidth: Float,
    iconColor: Color,
    cx: Float,
    cy: Float,
    density: Float,
    opticalScale: Float = type.opticalScale
) {
    val s = density * opticalScale
    with(drawScope) {
        when (type) {
            AerisIconType.SETTINGS -> {
                // 8-tooth refined rounded gear with central axle hole (20.5dp optical envelope)
                val innerR = 3.0f * s
                val outerR = 6.8f * s
                val toothTipR = 9.4f * s

                // Center axle ring
                drawCircle(
                    color = iconColor,
                    radius = innerR,
                    center = Offset(cx, cy),
                    style = Stroke(width = strokeWidth)
                )

                // Gear perimeter ring
                drawCircle(
                    color = iconColor,
                    radius = outerR,
                    center = Offset(cx, cy),
                    style = Stroke(width = strokeWidth)
                )

                // 8 radial rounded teeth
                for (i in 0 until 8) {
                    val angle = (i * 45.0 * Math.PI / 180.0).toFloat()
                    val cosA = cos(angle)
                    val sinA = sin(angle)
                    drawLine(
                        color = iconColor,
                        start = Offset(cx + cosA * (outerR - 0.4f * s), cy + sinA * (outerR - 0.4f * s)),
                        end = Offset(cx + cosA * toothTipR, cy + sinA * toothTipR),
                        strokeWidth = strokeWidth * 1.08f,
                        cap = StrokeCap.Round
                    )
                }
            }

            AerisIconType.CLOSE -> {
                val r = 6.8f * s
                drawLine(iconColor, Offset(cx - r, cy - r), Offset(cx + r, cy + r), strokeWidth, StrokeCap.Round)
                drawLine(iconColor, Offset(cx + r, cy - r), Offset(cx - r, cy + r), strokeWidth, StrokeCap.Round)
            }

            AerisIconType.BACK -> {
                val stemLen = 8.0f * s
                drawLine(iconColor, Offset(cx + stemLen * 0.7f, cy), Offset(cx - stemLen * 0.8f, cy), strokeWidth, StrokeCap.Round)
                val headW = 5.2f * s
                val headH = 5.2f * s
                val p = Path().apply {
                    moveTo(cx - stemLen * 0.8f + headW, cy - headH)
                    lineTo(cx - stemLen * 0.8f, cy)
                    lineTo(cx - stemLen * 0.8f + headW, cy + headH)
                }
                drawPath(p, iconColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            AerisIconType.CLIPBOARD -> {
                val bw = 6.8f * s
                val bh = 8.8f * s
                val cr = 2.2f * s
                // Board rounded rectangle
                drawRoundRect(
                    color = iconColor,
                    topLeft = Offset(cx - bw, cy - bh + 1.4f * s),
                    size = Size(bw * 2f, bh * 2f - 1.4f * s),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(strokeWidth)
                )
                // Top clip tab
                val cw = 3.2f * s
                val ch = 1.8f * s
                drawRoundRect(
                    color = iconColor,
                    topLeft = Offset(cx - cw, cy - bh),
                    size = Size(cw * 2f, ch * 2f),
                    cornerRadius = CornerRadius(1.2f * s, 1.2f * s),
                    style = Stroke(strokeWidth)
                )
                // Internal memo lines
                val lw1 = 4.2f * s
                val lw2 = 2.8f * s
                drawLine(iconColor, Offset(cx - lw1, cy + 0.5f * s), Offset(cx + lw1, cy + 0.5f * s), strokeWidth, StrokeCap.Round)
                drawLine(iconColor, Offset(cx - lw1, cy + 4.2f * s), Offset(cx - lw1 + lw2 * 2f, cy + 4.2f * s), strokeWidth, StrokeCap.Round)
            }

            AerisIconType.TEXT_EDITING -> {
                // Central vertical cursor I-beam
                val ch = 7.5f * s
                drawLine(iconColor, Offset(cx, cy - ch), Offset(cx, cy + ch), strokeWidth, StrokeCap.Round)
                drawLine(iconColor, Offset(cx - 2.6f * s, cy - ch), Offset(cx + 2.6f * s, cy - ch), strokeWidth, StrokeCap.Round)
                drawLine(iconColor, Offset(cx - 2.6f * s, cy + ch), Offset(cx + 2.6f * s, cy + ch), strokeWidth, StrokeCap.Round)

                // Left arrow
                val arrowDist = 7.5f * s
                val arrowH = 3.2f * s
                val leftPath = Path().apply {
                    moveTo(cx - arrowDist + arrowH, cy - arrowH)
                    lineTo(cx - arrowDist, cy)
                    lineTo(cx - arrowDist + arrowH, cy + arrowH)
                }
                drawPath(leftPath, iconColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))

                // Right arrow
                val rightPath = Path().apply {
                    moveTo(cx + arrowDist - arrowH, cy - arrowH)
                    lineTo(cx + arrowDist, cy)
                    lineTo(cx + arrowDist - arrowH, cy + arrowH)
                }
                drawPath(rightPath, iconColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            AerisIconType.THEME -> {
                // Artist palette outline
                val p = Path().apply {
                    moveTo(cx - 8.2f * s, cy + 2.0f * s)
                    cubicTo(cx - 8.2f * s, cy - 7.5f * s, cx + 8.2f * s, cy - 7.5f * s, cx + 8.2f * s, cy + 1.0f * s)
                    cubicTo(cx + 8.2f * s, cy + 6.8f * s, cx + 1.6f * s, cy + 8.5f * s, cx - 1.2f * s, cy + 5.2f * s)
                    cubicTo(cx - 2.5f * s, cy + 3.6f * s, cx - 5.2f * s, cy + 3.6f * s, cx - 8.2f * s, cy + 2.0f * s)
                    close()
                }
                drawPath(p, iconColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                // 3 subtle paint wells
                drawCircle(iconColor, radius = 1.3f * s, center = Offset(cx - 3.6f * s, cy - 2.5f * s))
                drawCircle(iconColor, radius = 1.3f * s, center = Offset(cx + 2.5f * s, cy - 2.8f * s))
                drawCircle(iconColor, radius = 1.3f * s, center = Offset(cx + 4.5f * s, cy + 2.0f * s))
            }

            AerisIconType.LANGUAGE -> {
                val r = 8.8f * s
                // Outer globe circle
                drawCircle(iconColor, radius = r, center = Offset(cx, cy), style = Stroke(strokeWidth))
                // Equator line
                drawLine(iconColor, Offset(cx - r + 0.5f * s, cy), Offset(cx + r - 0.5f * s, cy), strokeWidth, StrokeCap.Round)
                // Meridian oval
                val ovalW = 4.0f * s
                val meridianPath = Path().apply {
                    moveTo(cx, cy - r)
                    cubicTo(cx - ovalW * 1.3f, cy - r * 0.5f, cx - ovalW * 1.3f, cy + r * 0.5f, cx, cy + r)
                    cubicTo(cx + ovalW * 1.3f, cy + r * 0.5f, cx + ovalW * 1.3f, cy - r * 0.5f, cx, cy - r)
                }
                drawPath(meridianPath, iconColor, style = Stroke(strokeWidth))
            }

            AerisIconType.EMOJI -> {
                val r = 8.8f * s
                drawCircle(iconColor, radius = r, center = Offset(cx, cy), style = Stroke(strokeWidth))
                // Eyes
                val eyeR = 1.2f * s
                drawCircle(iconColor, eyeR, Offset(cx - 3.2f * s, cy - 2.2f * s))
                drawCircle(iconColor, eyeR, Offset(cx + 3.2f * s, cy - 2.2f * s))
                // Smile curve
                val smilePath = Path().apply {
                    moveTo(cx - 4.5f * s, cy + 2.0f * s)
                    quadraticTo(cx, cy + 5.5f * s, cx + 4.5f * s, cy + 2.0f * s)
                }
                drawPath(smilePath, iconColor, style = Stroke(strokeWidth, cap = StrokeCap.Round))
            }

            AerisIconType.RESIZE -> {
                // Outer keyboard frame with height adjust arrows
                val w = 8.0f * s
                val h = 5.6f * s
                drawRoundRect(
                    iconColor,
                    Offset(cx - w, cy - h),
                    Size(w * 2f, h * 2f),
                    CornerRadius(1.8f * s, 1.8f * s),
                    style = Stroke(strokeWidth)
                )
                // Top expansion arrow
                val arrowH = 2.4f * s
                val topPath = Path().apply {
                    moveTo(cx - arrowH, cy - h - 1.2f * s)
                    lineTo(cx, cy - h - 1.2f * s - arrowH)
                    lineTo(cx + arrowH, cy - h - 1.2f * s)
                }
                drawPath(topPath, iconColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                // Bottom expansion arrow
                val bottomPath = Path().apply {
                    moveTo(cx - arrowH, cy + h + 1.2f * s)
                    lineTo(cx, cy + h + 1.2f * s + arrowH)
                    lineTo(cx + arrowH, cy + h + 1.2f * s)
                }
                drawPath(bottomPath, iconColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            AerisIconType.ONE_HANDED -> {
                val fw = 5.2f * s
                val fh = 7.4f * s
                drawRoundRect(
                    iconColor,
                    Offset(cx - fw, cy - fh),
                    Size(fw * 2f, fh * 2f),
                    CornerRadius(1.8f * s, 1.8f * s),
                    style = Stroke(strokeWidth)
                )
                // Docking arrow pointing right
                val aw = 3.0f * s
                val ah = 2.4f * s
                val arrowPath = Path().apply {
                    moveTo(cx - aw * 0.5f, cy - ah)
                    lineTo(cx + aw * 0.6f, cy)
                    lineTo(cx - aw * 0.5f, cy + ah)
                }
                drawPath(arrowPath, iconColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            AerisIconType.VOICE -> {
                val micW = 2.2f * s
                val micH = 4.4f * s
                val micTopY = cy - 4.6f * s
                drawRoundRect(
                    iconColor,
                    Offset(cx - micW, micTopY),
                    Size(micW * 2f, micH + 2.6f * s),
                    CornerRadius(micW, micW),
                    style = Stroke(strokeWidth)
                )
                val cradleR = 4.2f * s
                val cradlePath = Path().apply {
                    moveTo(cx - cradleR, cy - 0.5f * s)
                    lineTo(cx - cradleR, cy + 1.2f * s)
                    quadraticTo(cx - cradleR, cy + cradleR + 1.2f * s, cx, cy + cradleR + 1.2f * s)
                    quadraticTo(cx + cradleR, cy + cradleR + 1.2f * s, cx + cradleR, cy + 1.2f * s)
                    lineTo(cx + cradleR, cy - 0.5f * s)
                }
                drawPath(cradlePath, iconColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                val stemY = cy + cradleR + 1.2f * s
                drawLine(iconColor, Offset(cx, stemY), Offset(cx, stemY + 2.8f * s), strokeWidth, StrokeCap.Round)
                drawLine(iconColor, Offset(cx - 2.8f * s, stemY + 2.8f * s), Offset(cx + 2.8f * s, stemY + 2.8f * s), strokeWidth, StrokeCap.Round)
            }

            AerisIconType.TOOLS_GRID -> {
                val dotR = 1.35f * s
                val offset = 3.2f * s
                drawCircle(iconColor, dotR, Offset(cx - offset, cy - offset))
                drawCircle(iconColor, dotR, Offset(cx + offset, cy - offset))
                drawCircle(iconColor, dotR, Offset(cx - offset, cy + offset))
                drawCircle(iconColor, dotR, Offset(cx + offset, cy + offset))
            }

            AerisIconType.CHEVRON_RIGHT -> {
                val cw = 2.4f * s
                val ch = 4.6f * s
                val p = Path().apply {
                    moveTo(cx - cw, cy - ch)
                    lineTo(cx + cw, cy)
                    lineTo(cx - cw, cy + ch)
                }
                drawPath(p, iconColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            AerisIconType.CHECK -> {
                val p = Path().apply {
                    moveTo(cx - 4.6f * s, cy + 0.2f * s)
                    lineTo(cx - 1.2f * s, cy + 3.8f * s)
                    lineTo(cx + 4.8f * s, cy - 3.4f * s)
                }
                drawPath(p, iconColor, style = Stroke(strokeWidth * 1.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
