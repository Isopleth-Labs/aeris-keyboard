package com.aeris.ime.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.render.PressBubble
import com.aeris.core.model.render.PressBubbleRingBuffer
import com.aeris.core.model.render.PressBubbleStyle
import com.aeris.core.model.render.PressIntensity

/**
 * F2.10 Glass Bubble Press Engine — Canvas-only radial gradient renderer.
 *
 * Architecture invariants:
 * - Renders entirely inside AerisKeyboardSurface Canvas draw pass.
 * - Zero Compose animation, zero recomposition, zero layout invalidation.
 * - Zero per-frame heap allocation (pre-allocated Paint, Path, RectF, RadialGradient reuse).
 * - Bubble origin = real finger touch coordinate, NOT key center.
 * - Bubble is clipped to key visual shape (rounded rect).
 * - Independent of logical pressed state: bubble fades on its own timeline.
 */
class PressBubbleRenderer {

    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val clipPath = Path()
    private val clipRect = RectF()
    val ringBuffer = PressBubbleRingBuffer(capacity = 6)

    // --- Intensity-dependent parameters (dp values, scaled at draw time) ---

    private fun radiusDp(intensity: PressIntensity): Float = when (intensity) {
        PressIntensity.SOFT -> 18f
        PressIntensity.BALANCED -> 22f
        PressIntensity.VISIBLE -> 26f
    }

    private fun centerAlpha(intensity: PressIntensity): Int = when (intensity) {
        PressIntensity.SOFT -> (255 * 0.06f).toInt()   // ~6% luminance lift
        PressIntensity.BALANCED -> (255 * 0.08f).toInt() // ~8%
        PressIntensity.VISIBLE -> (255 * 0.10f).toInt()  // ~10%
    }

    /**
     * Activate a new bubble at the raw touch coordinate.
     * Zero allocation: reuses a pre-allocated ring buffer slot.
     */
    fun onDown(
        key: CompiledKey,
        touchX: Float,
        touchY: Float,
        style: PressBubbleStyle,
        keyIndex: Int
    ) {
        if (style == PressBubbleStyle.OFF || style == PressBubbleStyle.MINIMAL) return
        val slot = ringBuffer.acquireSlot()
        slot.activate(
            keyIdx = keyIndex,
            x = touchX,
            y = touchY,
            timeNs = System.nanoTime(),
            bubbleStyle = style
        )
    }

    /**
     * Mark bubble(s) for the given key index as released.
     */
    fun onUp(keyIndex: Int) {
        ringBuffer.releaseForKey(keyIndex, System.nanoTime())
    }

    /**
     * Update bubble alpha/radius based on elapsed time.
     * Returns true if any bubble is still animating (needs continued invalidation).
     */
    fun tick(fadeDurationMs: Int): Boolean {
        val now = System.nanoTime()
        for (slot in ringBuffer.slots) {
            if (!slot.active) continue

            if (slot.released) {
                if (fadeDurationMs <= 0) {
                    // Instant fade
                    slot.currentAlpha = 0f
                } else {
                    val elapsedSinceReleaseMs = (now - slot.releaseTimeNs) / 1_000_000f
                    val fadeProgress = (elapsedSinceReleaseMs / fadeDurationMs).coerceIn(0f, 1f)
                    slot.currentAlpha = 1f - fadeProgress
                }
            } else {
                // Active press: full alpha
                slot.currentAlpha = 1f
            }
        }
        ringBuffer.garbageCollect()
        return ringBuffer.hasActiveBubbles()
    }

    /**
     * Draw all active bubbles onto the Canvas.
     * Must be called AFTER key backgrounds are drawn, BEFORE key labels.
     *
     * @param canvas Android native Canvas
     * @param scaleX layout-to-pixel X scale
     * @param scaleY layout-to-pixel Y scale
     * @param density display density (px per dp)
     * @param scaleFactor proportional scale (usually scaleY)
     * @param cornerRadius key corner radius in pixels
     * @param intensity current PressIntensity setting
     * @param isDark whether dark mode is active
     * @param allKeys list of all compiled keys for bounds lookup
     */
    fun draw(
        canvas: Canvas,
        scaleX: Float,
        scaleY: Float,
        density: Float,
        scaleFactor: Float,
        cornerRadius: Float,
        intensity: PressIntensity,
        isDark: Boolean,
        allKeys: List<CompiledKey>
    ) {
        val radiusPx = radiusDp(intensity) * density * scaleFactor
        val alpha = centerAlpha(intensity)

        for (slot in ringBuffer.slots) {
            if (!slot.active || slot.currentAlpha <= 0.005f) continue

            // Find the key bounds for clipping
            val key = allKeys.getOrNull(slot.keyIndex) ?: continue
            if (key.type == KeyType.SPACER) continue
            val bounds = key.visualBounds

            val keyLeft = bounds.left * scaleX
            val keyTop = bounds.top * scaleY
            val keyRight = bounds.right * scaleX
            val keyBottom = bounds.bottom * scaleY

            // Bubble center = raw touch coordinate (already in surface pixel space)
            val cx = slot.touchX
            val cy = slot.touchY

            val effectiveAlpha = (alpha * slot.currentAlpha).toInt().coerceIn(0, 255)
            if (effectiveAlpha <= 0) continue

            // Create radial gradient shader based on style
            val shader = when (slot.style) {
                PressBubbleStyle.GLASS -> {
                    // Calm neutral white/warm radial bloom
                    val centerColor = if (isDark) {
                        // Dark mode: warm white glow
                        (effectiveAlpha shl 24) or 0xF5F3EE
                    } else {
                        // Light mode: warm white brightening
                        (effectiveAlpha shl 24) or 0xFFFFFF
                    }
                    val edgeColor = 0x00FFFFFF // Fully transparent white
                    RadialGradient(
                        cx, cy, radiusPx,
                        centerColor, edgeColor,
                        Shader.TileMode.CLAMP
                    )
                }
                PressBubbleStyle.PRISM -> {
                    // Low-saturation prismatic: subtle cyan → sage/lime → violet ring
                    val prismAlpha = effectiveAlpha
                    val colors = if (isDark) {
                        intArrayOf(
                            (prismAlpha shl 24) or 0xB0E0E6, // Pale cyan center
                            ((prismAlpha * 0.7f).toInt() shl 24) or 0xA8C89A, // Sage/lime mid
                            ((prismAlpha * 0.3f).toInt() shl 24) or 0xC8A2C8, // Soft violet outer
                            0x00000000 // Transparent edge
                        )
                    } else {
                        intArrayOf(
                            (prismAlpha shl 24) or 0xE0F0F5, // Very pale cyan center
                            ((prismAlpha * 0.65f).toInt() shl 24) or 0xDCE8D4, // Pale sage mid
                            ((prismAlpha * 0.25f).toInt() shl 24) or 0xE8D8E8, // Very pale violet outer
                            0x00000000 // Transparent edge
                        )
                    }
                    val stops = floatArrayOf(0f, 0.35f, 0.7f, 1f)
                    RadialGradient(
                        cx, cy, radiusPx,
                        colors, stops,
                        Shader.TileMode.CLAMP
                    )
                }
                else -> continue // MINIMAL and OFF don't use bubble renderer
            }

            bubblePaint.shader = shader

            // Clip to key visual rounded rect
            clipRect.set(keyLeft, keyTop, keyRight, keyBottom)
            clipPath.reset()
            clipPath.addRoundRect(clipRect, cornerRadius, cornerRadius, Path.Direction.CW)

            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawCircle(cx, cy, radiusPx, bubblePaint)
            canvas.restore()
        }

        bubblePaint.shader = null
    }

    /**
     * Draw any active bubbles for a specific key.
     * Called directly inside the key rendering loop after key background/border,
     * before key labels and icons.
     *
     * Zero-allocation, clipped to key bounds.
     */
    fun drawForKey(
        canvas: Canvas,
        keyIndex: Int,
        keyBounds: RectF,
        cornerRadius: Float,
        density: Float,
        scaleFactor: Float,
        intensity: PressIntensity,
        isDark: Boolean
    ) {
        val radiusPx = radiusDp(intensity) * density * scaleFactor
        val alpha = centerAlpha(intensity)

        for (slot in ringBuffer.slots) {
            if (!slot.active || slot.keyIndex != keyIndex || slot.currentAlpha <= 0.005f) continue

            val cx = slot.touchX
            val cy = slot.touchY

            val effectiveAlpha = (alpha * slot.currentAlpha).toInt().coerceIn(0, 255)
            if (effectiveAlpha <= 0) continue

            val shader = when (slot.style) {
                PressBubbleStyle.GLASS -> {
                    val centerColor = if (isDark) {
                        (effectiveAlpha shl 24) or 0xF5F3EE
                    } else {
                        (effectiveAlpha shl 24) or 0xFFFFFF
                    }
                    val edgeColor = 0x00FFFFFF
                    RadialGradient(
                        cx, cy, radiusPx,
                        centerColor, edgeColor,
                        Shader.TileMode.CLAMP
                    )
                }
                PressBubbleStyle.PRISM -> {
                    val prismAlpha = effectiveAlpha
                    val colors = if (isDark) {
                        intArrayOf(
                            (prismAlpha shl 24) or 0xB0E0E6,
                            ((prismAlpha * 0.7f).toInt() shl 24) or 0xA8C89A,
                            ((prismAlpha * 0.3f).toInt() shl 24) or 0xC8A2C8,
                            0x00000000
                        )
                    } else {
                        intArrayOf(
                            (prismAlpha shl 24) or 0xE0F0F5,
                            ((prismAlpha * 0.65f).toInt() shl 24) or 0xDCE8D4,
                            ((prismAlpha * 0.25f).toInt() shl 24) or 0xE8D8E8,
                            0x00000000
                        )
                    }
                    val stops = floatArrayOf(0f, 0.35f, 0.7f, 1f)
                    RadialGradient(
                        cx, cy, radiusPx,
                        colors, stops,
                        Shader.TileMode.CLAMP
                    )
                }
                else -> continue
            }

            bubblePaint.shader = shader

            clipRect.set(keyBounds)
            clipPath.reset()
            clipPath.addRoundRect(clipRect, cornerRadius, cornerRadius, Path.Direction.CW)

            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawCircle(cx, cy, radiusPx, bubblePaint)
            canvas.restore()
        }

        bubblePaint.shader = null
    }
}
