package com.aeris.ime.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import com.aeris.core.model.config.HapticIntensity
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.render.GestureVisualState
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.session.ShiftState
import com.aeris.ime.session.InputSessionController

/**
 * Aeris Single Unified Canvas Keyboard Surface.
 *
 * Invariants:
 * - Single Canvas matrix (never individual Compose buttons).
 * - visualBounds != touchBounds.
 * - Handles Spacebar cursor glide, Backspace swipe delete, Long-press variants popup,
 *   and flick symbols directly via GestureEngine and InputSessionController.
 */
@Composable
fun AerisKeyboardSurface(
    compiledLayout: CompiledLayout,
    colors: KeyboardColors,
    shiftState: ShiftState = ShiftState.OFF,
    actionLabel: String? = null,
    imeAction: com.aeris.core.model.session.ImeAction = com.aeris.core.model.session.ImeAction.NONE,
    activePointerKey: CompiledKey? = null,
    highlightedKeyId: com.aeris.core.model.key.KeyId? = null,
    isInteractive: Boolean = true,
    vibrateOnKeypress: Boolean = true,
    hapticIntensity: HapticIntensity = HapticIntensity.BALANCED,
    keyPopupOnPress: Boolean = false,
    gestureVisualState: GestureVisualState = GestureVisualState.Idle,
    layoutSessionId: Long = 0L,
    sessionController: InputSessionController? = null,
    onKeyTouchDown: (CompiledKey) -> Unit = {},
    onKeyTouchUp: (CompiledKey) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val view = LocalView.current

    LaunchedEffect(view, sessionController) {
        sessionController?.attachHostView(view)
    }

    // Reusable paint instances to ensure zero runtime allocation during canvas redraws
    val paintCache = remember { KeyboardPaintCache() }

    // Pixel-style press animation: 70ms down, 100ms release
    val animatedPressScale by animateFloatAsState(
        targetValue = if (activePointerKey != null) 0.975f else 1.0f,
        animationSpec = tween(
            durationMillis = if (activePointerKey != null) 70 else 100,
            easing = FastOutSlowInEasing
        ),
        label = "keyPress"
    )

    val canvasModifier = if (isInteractive) {
        if (sessionController != null) {
            modifier
                .fillMaxSize()
                .background(Color(colors.keyboardBackground))
                .pointerInput(compiledLayout, layoutSessionId) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val surfWidth = size.width.toFloat()
                        val surfHeight = size.height.toFloat()

                        sessionController.onTouchDown(
                            x = down.position.x,
                            y = down.position.y,
                            width = surfWidth,
                            height = surfHeight,
                            density = density
                        )

                        var pointerUp = false
                        var lastChange = down
                        val timeout = sessionController.gestureEngine.longPressTimeoutMs

                        val change = withTimeoutOrNull(timeout) {
                            var finished = false
                            var result = down
                            while (!finished) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val current = event.changes.firstOrNull { it.id == down.id }
                                if (current == null || !current.pressed) {
                                    finished = true
                                    pointerUp = true
                                    result = current ?: down
                                } else if (current.position != down.position) {
                                    finished = true
                                    result = current
                                }
                            }
                            result
                        }

                        if (change == null && !pointerUp) {
                            sessionController.onTimeTick(System.currentTimeMillis())
                        } else if (change != null) {
                            lastChange = change
                            if (!pointerUp) {
                                sessionController.onTouchMove(
                                    x = change.position.x,
                                    y = change.position.y,
                                    density = density
                                )
                            }
                        }

                        while (!pointerUp) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val current = event.changes.firstOrNull { it.id == down.id }
                            if (current != null && current.pressed) {
                                lastChange = current
                                sessionController.onTouchMove(
                                    x = current.position.x,
                                    y = current.position.y,
                                    density = density
                                )
                            } else {
                                pointerUp = true
                                if (current != null) {
                                    lastChange = current
                                }
                            }
                        }

                        sessionController.onTouchUp(
                            x = lastChange.position.x,
                            y = lastChange.position.y,
                            density = density
                        )
                    }
                }
        } else {
            modifier
                .fillMaxSize()
                .background(Color(colors.keyboardBackground))
                .pointerInput(compiledLayout) {
                    detectTapGestures(
                        onPress = { offset ->
                            val layoutW = compiledLayout.bounds.width.coerceAtLeast(1f)
                            val layoutH = compiledLayout.bounds.height.coerceAtLeast(1f)
                            val scaleX = size.width / layoutW
                            val scaleY = size.height / layoutH

                            val normX = offset.x / scaleX
                            val normY = offset.y / scaleY

                            val hitKey = compiledLayout.allKeys.firstOrNull { it.touchBounds.contains(normX, normY) }
                            if (hitKey != null) {
                                onKeyTouchDown(hitKey)
                                val released = tryAwaitRelease()
                                if (released) {
                                    onKeyTouchUp(hitKey)
                                }
                            }
                        }
                    )
                }
        }
    } else {
        modifier
            .fillMaxSize()
            .background(Color(colors.keyboardBackground))
    }

    Canvas(modifier = canvasModifier) {
        drawIntoCanvas { composeCanvas ->
            val canvas = composeCanvas.nativeCanvas
            drawKeyboard(
                canvas = canvas,
                canvasSize = size,
                compiledLayout = compiledLayout,
                colors = colors,
                shiftState = shiftState,
                actionLabel = actionLabel,
                imeAction = imeAction,
                activePointerKey = activePointerKey,
                animatedPressScale = animatedPressScale,
                keyPopupOnPress = keyPopupOnPress,
                gestureVisualState = gestureVisualState,
                density = density,
                paintCache = paintCache
            )
        }
    }
}

private class KeyboardPaintCache {
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    val iconStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val iconFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    val popupFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    val popupStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    val popupTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    val overlayFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    val overlayStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    val overlayTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    val rectF = RectF()
    val popupRect = RectF()
    val globeRect = RectF()
    val returnPath = Path()
    val backspacePath = Path()
    val shiftPath = Path()
    val sansMedium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val sansRegular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
}

private fun drawKeyboard(
    canvas: Canvas,
    canvasSize: Size,
    compiledLayout: CompiledLayout,
    colors: KeyboardColors,
    shiftState: ShiftState,
    actionLabel: String?,
    imeAction: com.aeris.core.model.session.ImeAction,
    activePointerKey: CompiledKey?,
    animatedPressScale: Float,
    keyPopupOnPress: Boolean,
    gestureVisualState: GestureVisualState,
    density: Float,
    paintCache: KeyboardPaintCache
) {
    val layoutW = compiledLayout.bounds.width.coerceAtLeast(1f)
    val layoutH = compiledLayout.bounds.height.coerceAtLeast(1f)
    val scaleX = canvasSize.width / layoutW
    val scaleY = canvasSize.height / layoutH
    val scaleFactor = scaleY // Scales proportionally when rendered in mini preview

    val rect = paintCache.rectF
    val globeRect = paintCache.globeRect
    val fillPaint = paintCache.fillPaint
    val strokePaint = paintCache.strokePaint
    val iconStrokePaint = paintCache.iconStrokePaint
    val textPaint = paintCache.textPaint

    strokePaint.color = colors.keyBorderColor.toInt()
    strokePaint.strokeWidth = (0.75f * density * scaleFactor).coerceAtLeast(0.5f)
    val cornerRadius = 6.0f * density * scaleFactor
    val bedCornerRadius = 8.0f * density * scaleFactor

    // Key bed: subtle tonal layer between IME surface and keycaps
    fillPaint.color = colors.keyBedSurface.toInt()
    val bedInsetH = 6.0f * density * scaleFactor
    val bedInsetV = 2.0f * density * scaleFactor
    rect.set(bedInsetH, bedInsetV, canvasSize.width - bedInsetH, canvasSize.height - bedInsetV)
    canvas.drawRoundRect(rect, bedCornerRadius, bedCornerRadius, fillPaint)

    for (key in compiledLayout.allKeys) {
        val bounds = key.visualBounds
        val isPressed = false // VISUAL_OFF forced for regression bisection
        val isAction = key.isAction || key.type == KeyType.ENTER
        val isShift = key.type == KeyType.SHIFT
        val isBackspace = key.type == KeyType.BACKSPACE
        val isLanguage = key.type == KeyType.LANGUAGE_SWITCH
        val isSpace = key.type == KeyType.SPACE

        // 1. Pixel-style press animation (scale 1.00 → 0.975, 70ms/100ms)
        val pressScale = if (isPressed) animatedPressScale else 1.00f
        val cx = bounds.centerX * scaleX
        val cy = bounds.centerY * scaleY
        val halfW = (bounds.width * scaleX / 2f) * pressScale
        val halfH = (bounds.height * scaleY / 2f) * pressScale

        rect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)

        // 2. Resolve Surface Color
        fillPaint.color = when {
            isAction -> (if (isPressed) colors.actionKeyPressed else colors.actionKeySurface).toInt()
            isPressed -> colors.keyPressedSurface.toInt()
            isShift && (shiftState == ShiftState.SHIFTED || shiftState == ShiftState.CAPS_LOCKED) -> colors.keyPressedSurface.toInt()
            key.isModifier -> colors.specialKeySurface.toInt()
            else -> colors.keySurface.toInt()
        }

        // Draw soft rectangular keycap with subtle edge stroke (6dp corner radius)
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, fillPaint)
        if (!isAction) {
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, strokePaint)
        }

        // 3. Render Action Key Icon (Search, Send, Go, Done, Next, Return)
        if (isAction && actionLabel == null) {
            iconStrokePaint.color = colors.textAccent.toInt()
            iconStrokePaint.strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density * scaleFactor
            iconStrokePaint.strokeCap = Paint.Cap.ROUND
            iconStrokePaint.strokeJoin = Paint.Join.ROUND

            val p = paintCache.returnPath
            p.reset()

            when (imeAction) {
                com.aeris.core.model.session.ImeAction.SEARCH -> {
                    val r = 5.0f * density * scaleFactor
                    canvas.drawCircle(cx - 1.2f * density * scaleFactor, cy - 1.2f * density * scaleFactor, r, iconStrokePaint)
                    canvas.drawLine(
                        cx + 2.3f * density * scaleFactor,
                        cy + 2.3f * density * scaleFactor,
                        cx + 7.5f * density * scaleFactor,
                        cy + 7.5f * density * scaleFactor,
                        iconStrokePaint
                    )
                }
                com.aeris.core.model.session.ImeAction.SEND -> {
                    p.moveTo(cx - 7.0f * density * scaleFactor, cy - 6.0f * density * scaleFactor)
                    p.lineTo(cx + 7.5f * density * scaleFactor, cy)
                    p.lineTo(cx - 7.0f * density * scaleFactor, cy + 6.0f * density * scaleFactor)
                    p.lineTo(cx - 3.2f * density * scaleFactor, cy)
                    p.close()
                    canvas.drawPath(p, iconStrokePaint)
                }
                com.aeris.core.model.session.ImeAction.DONE -> {
                    p.moveTo(cx - 6.2f * density * scaleFactor, cy + 0.2f * density * scaleFactor)
                    p.lineTo(cx - 1.6f * density * scaleFactor, cy + 4.8f * density * scaleFactor)
                    p.lineTo(cx + 6.8f * density * scaleFactor, cy - 4.2f * density * scaleFactor)
                    canvas.drawPath(p, iconStrokePaint)
                }
                com.aeris.core.model.session.ImeAction.GO, com.aeris.core.model.session.ImeAction.NEXT -> {
                    p.moveTo(cx - 6.0f * density * scaleFactor, cy)
                    p.lineTo(cx + 6.0f * density * scaleFactor, cy)
                    p.moveTo(cx + 1.5f * density * scaleFactor, cy - 4.5f * density * scaleFactor)
                    p.lineTo(cx + 6.0f * density * scaleFactor, cy)
                    p.lineTo(cx + 1.5f * density * scaleFactor, cy + 4.5f * density * scaleFactor)
                    canvas.drawPath(p, iconStrokePaint)
                }
                else -> {
                    val startX = cx + 6.5f * density * scaleFactor
                    val startY = cy - 6.0f * density * scaleFactor
                    val cornerX = cx + 6.5f * density * scaleFactor
                    val cornerY = cy + 3.0f * density * scaleFactor
                    val arrowTipX = cx - 7.5f * density * scaleFactor
                    val arrowTipY = cy + 3.0f * density * scaleFactor
                    val bendR = 3.0f * density * scaleFactor

                    p.moveTo(startX, startY)
                    p.lineTo(cornerX, cornerY - bendR)
                    p.quadTo(cornerX, cornerY, cornerX - bendR, cornerY)
                    p.lineTo(arrowTipX, arrowTipY)

                    val headL = 4.5f * density * scaleFactor
                    p.moveTo(arrowTipX + headL, arrowTipY - headL)
                    p.lineTo(arrowTipX, arrowTipY)
                    p.lineTo(arrowTipX + headL, arrowTipY + headL)
                    canvas.drawPath(p, iconStrokePaint)
                }
            }
            continue
        }

        // 4. Render Backspace Key Icon
        if (isBackspace) {
            iconStrokePaint.color = colors.secondaryLabelColor.toInt()
            iconStrokePaint.strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density * scaleFactor
            iconStrokePaint.strokeCap = Paint.Cap.ROUND
            iconStrokePaint.strokeJoin = Paint.Join.ROUND

            val p = paintCache.backspacePath
            p.reset()

            val noseX = cx - 8.8f * density * scaleFactor
            val shoulderX = cx - 3.4f * density * scaleFactor
            val backX = cx + 8.8f * density * scaleFactor
            val topY = cy - 6.4f * density * scaleFactor
            val bottomY = cy + 6.4f * density * scaleFactor
            val r = 2.4f * density * scaleFactor

            p.moveTo(noseX + 1.0f * density * scaleFactor, cy)
            p.lineTo(shoulderX, topY)
            p.lineTo(backX - r, topY)
            p.quadTo(backX, topY, backX, topY + r)
            p.lineTo(backX, bottomY - r)
            p.quadTo(backX, bottomY, backX - r, bottomY)
            p.lineTo(shoulderX, bottomY)
            p.close()
            canvas.drawPath(p, iconStrokePaint)

            // Inner delete mark (X)
            val crossCenterX = cx + 3.0f * density * scaleFactor
            val crossArm = 3.2f * density * scaleFactor
            canvas.drawLine(crossCenterX - crossArm, cy - crossArm, crossCenterX + crossArm, cy + crossArm, iconStrokePaint)
            canvas.drawLine(crossCenterX - crossArm, cy + crossArm, crossCenterX + crossArm, cy - crossArm, iconStrokePaint)
            continue
        }

        // 5. Render Shift Key Icon
        if (isShift) {
            val isShiftActive = shiftState == ShiftState.SHIFTED || shiftState == ShiftState.CAPS_LOCKED
            val shiftColor = if (isShiftActive) colors.actionKeySurface.toInt() else colors.secondaryLabelColor.toInt()
            iconStrokePaint.color = shiftColor
            iconStrokePaint.strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density * scaleFactor
            iconStrokePaint.strokeCap = Paint.Cap.ROUND
            iconStrokePaint.strokeJoin = Paint.Join.ROUND

            val p = paintCache.shiftPath
            p.reset()

            val tipX = cx
            val tipY = cy - 7.5f * density * scaleFactor
            val wingW = 6.4f * density * scaleFactor
            val wingY = cy - 0.5f * density * scaleFactor
            val stemW = 3.0f * density * scaleFactor
            val stemBottomY = if (shiftState == ShiftState.CAPS_LOCKED) cy + 3.5f * density * scaleFactor else cy + 6.5f * density * scaleFactor

            p.moveTo(tipX, tipY)
            p.lineTo(cx + wingW, wingY)
            p.lineTo(cx + stemW, wingY)
            p.lineTo(cx + stemW, stemBottomY)
            p.lineTo(cx - stemW, stemBottomY)
            p.lineTo(cx - stemW, wingY)
            p.lineTo(cx - wingW, wingY)
            p.close()

            if (shiftState == ShiftState.CAPS_LOCKED) {
                paintCache.iconFillPaint.color = shiftColor
                canvas.drawPath(p, paintCache.iconFillPaint)
                canvas.drawRoundRect(
                    cx - stemW,
                    cy + 5.5f * density * scaleFactor,
                    cx + stemW,
                    cy + 7.5f * density * scaleFactor,
                    1f * density * scaleFactor,
                    1f * density * scaleFactor,
                    paintCache.iconFillPaint
                )
            } else if (shiftState == ShiftState.SHIFTED) {
                paintCache.iconFillPaint.color = shiftColor
                canvas.drawPath(p, paintCache.iconFillPaint)
            } else {
                canvas.drawPath(p, iconStrokePaint)
            }
            continue
        }

        // 6. Render Language Switch Key Icon
        if (isLanguage) {
            iconStrokePaint.color = colors.secondaryLabelColor.toInt()
            iconStrokePaint.strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density * scaleFactor
            iconStrokePaint.strokeCap = Paint.Cap.ROUND
            iconStrokePaint.strokeJoin = Paint.Join.ROUND

            val globeRadius = 8.2f * density * scaleFactor
            canvas.drawCircle(cx, cy, globeRadius, iconStrokePaint)
            canvas.drawLine(cx - globeRadius, cy, cx + globeRadius, cy, iconStrokePaint)
            canvas.drawLine(cx, cy - globeRadius, cx, cy + globeRadius, iconStrokePaint)
            globeRect.set(cx - globeRadius * 0.50f, cy - globeRadius, cx + globeRadius * 0.50f, cy + globeRadius)
            canvas.drawOval(globeRect, iconStrokePaint)
            continue
        }

        // 7. Resolve Typography & Label
        val label = if (isAction && actionLabel != null) actionLabel else key.primaryLabel

        textPaint.color = when {
            isAction -> colors.textAccent.toInt()
            key.type == KeyType.CHARACTER -> colors.labelColor.toInt()
            else -> colors.secondaryLabelColor.toInt()
        }

        when {
            key.type == KeyType.CHARACTER && label.length == 1 && label[0].isLetter() -> {
                textPaint.textSize = 18.5f * density * scaleFactor
                textPaint.typeface = paintCache.sansRegular
            }
            key.type == KeyType.CHARACTER && label.length == 1 && label[0].isDigit() -> {
                textPaint.textSize = 16.0f * density * scaleFactor
                textPaint.typeface = paintCache.sansRegular
            }
            isSpace -> {
                textPaint.textSize = 12.0f * density * scaleFactor
                textPaint.typeface = paintCache.sansMedium
            }
            key.type == KeyType.SYMBOL_SWITCH || key.type == KeyType.ALT_SYMBOL_SWITCH -> {
                textPaint.textSize = 13.5f * density * scaleFactor
                textPaint.typeface = paintCache.sansMedium
            }
            isAction -> {
                textPaint.textSize = 16.0f * density * scaleFactor
                textPaint.typeface = paintCache.sansMedium
            }
            else -> {
                textPaint.textSize = 15.0f * density * scaleFactor
                textPaint.typeface = paintCache.sansRegular
            }
        }

        val textY = cy - ((textPaint.descent() + textPaint.ascent()) / 2f)
        canvas.drawText(label, cx, textY, textPaint)

        // 8. Key Popup on Press
        if (keyPopupOnPress && isPressed && key.type == KeyType.CHARACTER && label.length == 1 && gestureVisualState is GestureVisualState.Idle) {
            val popupRect = paintCache.popupRect
            val popupW = bounds.width * scaleX * 1.15f
            val popupH = bounds.height * scaleY * 1.25f
            val popupY = (bounds.top * scaleY) - popupH - (4f * density * scaleFactor)
            popupRect.set(cx - popupW / 2f, popupY, cx + popupW / 2f, popupY + popupH)

            val popupFill = paintCache.popupFillPaint
            val popupStroke = paintCache.popupStrokePaint
            val popupText = paintCache.popupTextPaint

            popupFill.color = colors.keySurface.toInt()
            popupStroke.color = colors.keyBorderColor.toInt()
            popupStroke.strokeWidth = 1f * scaleFactor

            canvas.drawRoundRect(popupRect, cornerRadius * 1.2f, cornerRadius * 1.2f, popupFill)
            canvas.drawRoundRect(popupRect, cornerRadius * 1.2f, cornerRadius * 1.2f, popupStroke)

            popupText.textSize = 22f * density * scaleFactor
            popupText.color = colors.labelColor.toInt()
            val pTextY = popupRect.centerY() - ((popupText.descent() + popupText.ascent()) / 2f)
            canvas.drawText(label, cx, pTextY, popupText)
        }
    }

    // ── 9. GESTURE OVERLAY RENDERING ──
    when (gestureVisualState) {
        is GestureVisualState.VariantPopup -> {
            val anchorBounds = gestureVisualState.anchorVisualBounds
            val variants = gestureVisualState.variants
            val selectedIdx = gestureVisualState.selectedIndex.coerceIn(0, variants.size - 1)

            val anchorCx = anchorBounds.centerX * scaleX
            val anchorTopY = anchorBounds.top * scaleY

            val slotWidth = 38f * density * scaleFactor
            val popupHeight = 48f * density * scaleFactor
            val totalPopupWidth = slotWidth * variants.size
            val popupRadius = 12f * density * scaleFactor

            val popupLeft = (anchorCx - (totalPopupWidth / 2f)).coerceIn(8f * density * scaleFactor, canvasSize.width - totalPopupWidth - 8f * density * scaleFactor)
            val popupTop = anchorTopY - popupHeight - (10f * density * scaleFactor)
            val popupRight = popupLeft + totalPopupWidth
            val popupBottom = popupTop + popupHeight

            val overlayRect = paintCache.rectF
            overlayRect.set(popupLeft, popupTop, popupRight, popupBottom)

            // Popup background with shadow
            paintCache.overlayFillPaint.color = colors.keyPressedSurface.toInt()
            canvas.drawRoundRect(overlayRect, popupRadius, popupRadius, paintCache.overlayFillPaint)

            paintCache.overlayStrokePaint.color = colors.keyBorderColor.toInt()
            paintCache.overlayStrokePaint.strokeWidth = 1.2f * density * scaleFactor
            canvas.drawRoundRect(overlayRect, popupRadius, popupRadius, paintCache.overlayStrokePaint)

            // Draw each variant slot
            for (i in variants.indices) {
                val slotLeft = popupLeft + (i * slotWidth)
                val slotRight = slotLeft + slotWidth
                val slotCx = (slotLeft + slotRight) / 2f
                val slotCy = (popupTop + popupBottom) / 2f

                if (i == selectedIdx) {
                    // Selected slot capsule highlight
                    val hlRect = paintCache.popupRect
                    val pad = 4f * density * scaleFactor
                    hlRect.set(slotLeft + pad, popupTop + pad, slotRight - pad, popupBottom - pad)
                    paintCache.overlayFillPaint.color = colors.actionKeySurface.toInt()
                    canvas.drawRoundRect(hlRect, 8f * density * scaleFactor, 8f * density * scaleFactor, paintCache.overlayFillPaint)

                    paintCache.overlayTextPaint.color = colors.textAccent.toInt()
                } else {
                    paintCache.overlayTextPaint.color = colors.labelColor.toInt()
                }

                paintCache.overlayTextPaint.textSize = 20f * density * scaleFactor
                val varTextY = slotCy - ((paintCache.overlayTextPaint.descent() + paintCache.overlayTextPaint.ascent()) / 2f)
                canvas.drawText(variants[i], slotCx, varTextY, paintCache.overlayTextPaint)
            }
        }

        is GestureVisualState.CursorGlide -> {
            // Find Spacebar bounds to render cursor glide cue
            val spaceKey = compiledLayout.allKeys.firstOrNull { it.type == KeyType.SPACE }
            if (spaceKey != null) {
                val bounds = spaceKey.visualBounds
                val cx = bounds.centerX * scaleX
                val cy = bounds.centerY * scaleY
                val glideCueW = 60f * density * scaleFactor
                val glideCueH = 4f * density * scaleFactor

                val cueRect = paintCache.rectF
                cueRect.set(cx - glideCueW / 2f, cy - glideCueH / 2f, cx + glideCueW / 2f, cy + glideCueH / 2f)
                paintCache.overlayFillPaint.color = colors.actionKeySurface.toInt()
                canvas.drawRoundRect(cueRect, glideCueH / 2f, glideCueH / 2f, paintCache.overlayFillPaint)
            }
        }

        is GestureVisualState.DeleteSwipe -> {
            val backspaceKey = compiledLayout.allKeys.firstOrNull { it.type == KeyType.BACKSPACE }
            if (backspaceKey != null) {
                val bounds = backspaceKey.visualBounds
                val cx = bounds.centerX * scaleX
                val cy = bounds.top * scaleY - (28f * density * scaleFactor)

                val badgeW = 120f * density * scaleFactor
                val badgeH = 32f * density * scaleFactor
                val badgeRect = paintCache.rectF
                badgeRect.set(cx - badgeW / 2f, cy - badgeH / 2f, cx + badgeW / 2f, cy + badgeH / 2f)

                paintCache.overlayFillPaint.color = if (gestureVisualState.isArmed) colors.actionKeySurface.toInt() else colors.keyPressedSurface.toInt()
                canvas.drawRoundRect(badgeRect, 8f * density * scaleFactor, 8f * density * scaleFactor, paintCache.overlayFillPaint)

                paintCache.overlayTextPaint.textSize = 13f * density * scaleFactor
                paintCache.overlayTextPaint.color = if (gestureVisualState.isArmed) colors.textAccent.toInt() else colors.labelColor.toInt()
                val text = if (gestureVisualState.wordsCount > 0) "Delete ${gestureVisualState.wordsCount} word${if (gestureVisualState.wordsCount > 1) "s" else ""}" else "Slide left to delete"
                val textY = cy - ((paintCache.overlayTextPaint.descent() + paintCache.overlayTextPaint.ascent()) / 2f)
                canvas.drawText(text, cx, textY, paintCache.overlayTextPaint)
            }
        }

        GestureVisualState.Idle -> {}
    }
}
