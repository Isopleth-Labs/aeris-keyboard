package com.aeris.ime.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.geometry.Size
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.layout.CompiledLayout

/**
 * Diagnostic debug configuration for internal hit map inspection (Requirement 8).
 * Guarded so that it cannot affect production release builds.
 */
object DebugHitMapConfig {
    @Volatile
    var isEnabled: Boolean = false
        private set

    fun refresh() {
        if (!com.aeris.ime.BuildConfig.DEBUG) return
        isEnabled = try {
            val clazz = Class.forName("android.os.SystemProperties")
            val method = clazz.getMethod("get", String::class.java, String::class.java)
            val prop = method.invoke(null, "debug.aeris.hitmap", "0") as String
            prop == "1" || prop.equals("true", ignoreCase = true)
        } catch (_: ReflectiveOperationException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}

/**
 * Renders an internal debug overlay showing:
 * - VISUAL_BOUNDS = outline (green)
 * - TOUCH_BOUNDS = translucent region (blue)
 * - NO_HIT = red hatched region (e.g. Row 1 blank margin insets, outer margins)
 * - KEYBED_RECT = border (amber/gold)
 * - Tap coordinates, resolved key slot, or explicit NO_HIT indicator.
 */
internal object DebugHitMapRenderer {

    private val visualOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFF00E676.toInt() // Bright Green outline
        strokeWidth = 2.0f
    }

    private val touchFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x282979FF.toInt() // Translucent Blue
    }

    private val touchStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x802979FF.toInt()
        strokeWidth = 1.0f
    }

    private val noHitFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x44FF1744.toInt() // Translucent Red
    }

    private val noHitHatchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x88FF1744.toInt()
        strokeWidth = 1.5f
    }

    private val keybedBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFFFFD600.toInt() // Amber/Gold border
        strokeWidth = 3.0f
    }

    private val hudBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xEE121212.toInt() // Dark HUD background
    }

    private val hudTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFFFFF.toInt()
        textSize = 28f
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    private val crosshairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFFFF4081.toInt() // Magenta crosshair
        strokeWidth = 2.5f
    }

    private val rectF = RectF()

    fun render(
        canvas: Canvas,
        canvasSize: Size,
        compiledLayout: CompiledLayout,
        scaleX: Float,
        scaleY: Float,
        density: Float,
        activeTouchX: Float,
        activeTouchY: Float,
        activePointerKey: CompiledKey?
    ) {
        if (!DebugHitMapConfig.isEnabled) return

        // 1. KEYBED_RECT Border
        val keybedLeft = compiledLayout.bounds.left * scaleX
        val keybedTop = compiledLayout.bounds.top * scaleY
        val keybedRight = compiledLayout.bounds.right * scaleX
        val keybedBottom = compiledLayout.bounds.bottom * scaleY
        rectF.set(keybedLeft, keybedTop, keybedRight, keybedBottom)
        canvas.drawRect(rectF, keybedBorderPaint)

        // 2. Individual Keys: TOUCH_BOUNDS (translucent) & VISUAL_BOUNDS (outline)
        for (key in compiledLayout.allKeys) {
            // Touch Bounds
            val tb = key.touchBounds
            rectF.set(tb.left * scaleX, tb.top * scaleY, tb.right * scaleX, tb.bottom * scaleY)
            canvas.drawRect(rectF, touchFillPaint)
            canvas.drawRect(rectF, touchStrokePaint)

            // Visual Bounds
            val vb = key.visualBounds
            rectF.set(vb.left * scaleX, vb.top * scaleY, vb.right * scaleX, vb.bottom * scaleY)
            canvas.drawRoundRect(rectF, compiledLayout.cornerRadiusDp * density, compiledLayout.cornerRadiusDp * density, visualOutlinePaint)
        }

        // 3. Mark Row 1 Blank Margins as NO_HIT (A-L row leading & trailing insets)
        if (compiledLayout.rows.size >= 2) {
            val row1 = compiledLayout.rows[1]
            val firstKey = row1.keys.firstOrNull()
            val lastKey = row1.keys.lastOrNull()
            if (firstKey != null && lastKey != null) {
                val rowTop = row1.bounds.top * scaleY
                val rowBottom = row1.bounds.bottom * scaleY
                val leftBlankRight = firstKey.touchBounds.left * scaleX
                val rightBlankLeft = lastKey.touchBounds.right * scaleX

                // Left blank inset
                if (leftBlankRight > 0f) {
                    rectF.set(0f, rowTop, leftBlankRight, rowBottom)
                    canvas.drawRect(rectF, noHitFillPaint)
                    drawHatchLines(canvas, rectF)
                }
                // Right blank inset
                if (rightBlankLeft < canvasSize.width) {
                    rectF.set(rightBlankLeft, rowTop, canvasSize.width, rowBottom)
                    canvas.drawRect(rectF, noHitFillPaint)
                    drawHatchLines(canvas, rectF)
                }
            }
        }

        // 4. Tap Marker and Status HUD
        if (activeTouchX > 0f && activeTouchY > 0f) {
            // Crosshair
            val crossSize = 16f * density
            canvas.drawLine(activeTouchX - crossSize, activeTouchY, activeTouchX + crossSize, activeTouchY, crosshairPaint)
            canvas.drawLine(activeTouchX, activeTouchY - crossSize, activeTouchX, activeTouchY + crossSize, crosshairPaint)

            // HUD Pill at top of keyboard
            val hudW = 440f * (density / 3.0f).coerceAtLeast(1.0f)
            val hudH = 52f * (density / 3.0f).coerceAtLeast(1.0f)
            val hudX = canvasSize.width / 2f
            val hudY = 28f * (density / 3.0f).coerceAtLeast(1.0f)
            rectF.set(hudX - (hudW / 2f), hudY, hudX + (hudW / 2f), hudY + hudH)
            canvas.drawRoundRect(rectF, 12f * density, 12f * density, hudBgPaint)

            val textY = rectF.centerY() - ((hudTextPaint.descent() + hudTextPaint.ascent()) / 2f)
            if (activePointerKey != null) {
                hudTextPaint.color = 0xFF00E676.toInt()
                val label = activePointerKey.primaryLabel ?: activePointerKey.id.value
                canvas.drawText("SLOT: [$label] (${activeTouchX.toInt()}, ${activeTouchY.toInt()})", hudX, textY, hudTextPaint)
            } else {
                hudTextPaint.color = 0xFFFF1744.toInt()
                canvas.drawText("NO_HIT (${activeTouchX.toInt()}, ${activeTouchY.toInt()})", hudX, textY, hudTextPaint)
            }
        }
    }

    private fun drawHatchLines(canvas: Canvas, rect: RectF) {
        val step = 16f
        var x = rect.left - rect.height()
        while (x < rect.right) {
            val x1 = x.coerceAtLeast(rect.left)
            val y1 = (rect.top + (x1 - x)).coerceIn(rect.top, rect.bottom)
            val x2 = (x + rect.height()).coerceIn(rect.left, rect.right)
            val y2 = (rect.bottom - ((x + rect.height()) - x2)).coerceIn(rect.top, rect.bottom)
            if (x1 < x2 && y1 < y2) {
                canvas.drawLine(x1, y1, x2, y2, noHitHatchPaint)
            }
            x += step
        }
    }
}
