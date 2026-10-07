package com.aeris.ime.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import android.os.Build
import android.view.MotionEvent
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import com.aeris.core.model.config.HapticIntensity
import com.aeris.core.model.config.TouchDeliveryMode
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.IndicGlyphClassification
import com.aeris.core.model.key.IndicGlyphMetadata
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.render.GestureVisualState
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.render.PressBubbleStyle
import com.aeris.core.model.render.PressIntensity
import com.aeris.core.model.render.PressTonalProfile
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
    highlightedKeyId: KeyId? = null,
    isInteractive: Boolean = true,
    vibrateOnKeypress: Boolean = true,
    hapticIntensity: HapticIntensity = HapticIntensity.BALANCED,
    keyPopupOnPress: Boolean = false,
    gestureVisualState: GestureVisualState = GestureVisualState.Idle,
    layoutSessionId: Long = 0L,
    sessionController: InputSessionController? = null,
    activeLanguageTag: String = sessionController?.renderState?.value?.layoutOptions?.activeLanguageTag ?: compiledLayout.localeTag,
    pressTonalProfile: PressTonalProfile = sessionController?.renderState?.value?.pressTonalProfile ?: PressTonalProfile.VERY_SUBTLE,
    releaseDurationMs: Int = sessionController?.renderState?.value?.releaseDurationMs ?: 0,
    pressBubbleStyle: PressBubbleStyle = sessionController?.renderState?.value?.pressBubbleStyle ?: PressBubbleStyle.GLASS,
    pressIntensity: PressIntensity = sessionController?.renderState?.value?.pressIntensity ?: PressIntensity.BALANCED,
    bubbleFadeDurationMs: Int = sessionController?.renderState?.value?.bubbleFadeDurationMs ?: 16,
    activeTouchX: Float = sessionController?.renderState?.value?.activeTouchX ?: 0f,
    activeTouchY: Float = sessionController?.renderState?.value?.activeTouchY ?: 0f,
    isDark: Boolean = sessionController?.renderState?.value?.theme?.isDark ?: false,
    touchDeliveryMode: TouchDeliveryMode = sessionController?.renderState?.value?.touchDeliveryMode ?: TouchDeliveryMode.COMPOSE_POINTER_INPUT,
    coreVisualMode: com.aeris.core.model.config.CoreVisualMode = sessionController?.renderState?.value?.coreVisualMode ?: com.aeris.core.model.config.CoreVisualMode.VISUAL_OFF,
    onKeyTouchDown: (CompiledKey) -> Unit = {},
    onKeyTouchUp: (CompiledKey) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val view = LocalView.current

    val drawInvalidationTrigger = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val bitmapCache = remember { KeyboardBaseBitmapCache() }

    LaunchedEffect(view, sessionController) {
        sessionController?.attachHostView(view)
        sessionController?.onContactInvalidate = { dirtyRect ->
            drawInvalidationTrigger.intValue++
            if (dirtyRect != null) {
                ContactVisualHotState.dirtyRectInvalidationCount.incrementAndGet()
                view.invalidate(dirtyRect)
            }
        }
        sessionController?.onFullSurfaceInvalidate = { source ->
            ContactVisualHotState.recordFullSurfaceInvalidation(source)
            bitmapCache.invalidate()
            drawInvalidationTrigger.intValue++
            view.invalidate()
        }
    }

    // F2.9 Glass Touch Response: Instant DOWN tonal compression + configurable release return (0ms instant glass)
    var lastReleasedKeyId by remember { mutableStateOf<KeyId?>(null) }
    var releaseAlphaTarget by remember { mutableStateOf(0f) }

    LaunchedEffect(activePointerKey) {
        if (releaseDurationMs > 0) {
            if (activePointerKey != null) {
                lastReleasedKeyId = activePointerKey.id
                releaseAlphaTarget = 1f
            } else {
                releaseAlphaTarget = 0f
            }
        }
    }

    val releaseAlpha by animateFloatAsState(
        targetValue = releaseAlphaTarget,
        animationSpec = if (releaseDurationMs <= 0) {
            snap()
        } else {
            tween(
                durationMillis = releaseDurationMs,
                easing = FastOutSlowInEasing
            )
        },
        label = "KeyReleaseDecay"
    )

    // Reusable paint instances cached to avoid per-frame Paint allocations during canvas redraws
    val paintCache = remember { KeyboardPaintCache() }
    val screenLocation = remember { IntArray(2) }

    // F2.10 Glass Bubble Press Engine (experimental/internal option)
    val pressBubbleRenderer = remember { PressBubbleRenderer() }

    // Feed bubble down/up events only when bubble styles are active
    LaunchedEffect(activePointerKey, activeTouchX, activeTouchY) {
        if (pressBubbleStyle == PressBubbleStyle.GLASS || pressBubbleStyle == PressBubbleStyle.PRISM) {
            if (activePointerKey != null && activeTouchX > 0f && activeTouchY > 0f) {
                val keyIndex = compiledLayout.allKeys.indexOfFirst { it.id == activePointerKey.id }
                if (keyIndex >= 0) {
                    pressBubbleRenderer.onDown(
                        key = activePointerKey,
                        touchX = activeTouchX,
                        touchY = activeTouchY,
                        style = pressBubbleStyle,
                        keyIndex = keyIndex
                    )
                }
            }
        }
    }

    // Bubble release tracking only when bubble styles are active
    LaunchedEffect(activePointerKey) {
        if (pressBubbleStyle == PressBubbleStyle.GLASS || pressBubbleStyle == PressBubbleStyle.PRISM) {
            if (activePointerKey == null && lastReleasedKeyId != null) {
                val keyIndex = compiledLayout.allKeys.indexOfFirst { it.id == lastReleasedKeyId }
                if (keyIndex >= 0) {
                    pressBubbleRenderer.onUp(keyIndex)
                }
            }
        }
    }

    var surfaceWidthPx by remember { mutableStateOf(0f) }
    var surfaceHeightPx by remember { mutableStateOf(0f) }
    val longPressHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val longPressRunnables = remember { arrayOfNulls<Runnable>(10) }
    val touchSlopPx = remember(density) { 10f * density }

    val canvasModifier = if (isInteractive) {
        if (sessionController != null) {
            val baseMod = modifier
                .fillMaxSize()
                .background(Color(colors.keyboardBackground))
                .onSizeChanged { sz ->
                    surfaceWidthPx = sz.width.toFloat()
                    surfaceHeightPx = sz.height.toFloat()
                }

            if (touchDeliveryMode == TouchDeliveryMode.DIRECT_MOTION_EVENT) {
                @OptIn(ExperimentalComposeUiApi::class)
                baseMod.pointerInteropFilter { motionEvent ->
                    val cbTimeNs = System.nanoTime()
                    val evTimeNs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        try { motionEvent.eventTimeNanos } catch (_: Throwable) { motionEvent.eventTime * 1_000_000L }
                    } else {
                        motionEvent.eventTime * 1_000_000L
                    }

                    when (motionEvent.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            val pId = motionEvent.getPointerId(0)
                            if (pId in 0 until 10) {
                                longPressRunnables[pId]?.let { longPressHandler.removeCallbacks(it) }
                                val timeout = sessionController.gestureEngine.longPressTimeoutMs
                                val runnable = Runnable {
                                    longPressRunnables[pId] = null
                                    sessionController.onTimeTick(System.currentTimeMillis(), pId)
                                }
                                longPressRunnables[pId] = runnable
                                longPressHandler.postDelayed(runnable, timeout)
                            }

                            val surfW = if (surfaceWidthPx > 0f) surfaceWidthPx else compiledLayout.bounds.width
                            val surfH = if (surfaceHeightPx > 0f) surfaceHeightPx else compiledLayout.bounds.height
                            view.getLocationOnScreen(screenLocation)
                            val screenDownX = screenLocation[0] + motionEvent.x
                            val screenDownY = screenLocation[1] + motionEvent.y

                            sessionController.onTouchDown(
                                x = motionEvent.x,
                                y = motionEvent.y,
                                width = surfW,
                                height = surfH,
                                density = density,
                                pointerId = pId,
                                pressure = motionEvent.pressure,
                                screenX = screenDownX,
                                screenY = screenDownY,
                                motionEventDownTimeNs = evTimeNs,
                                callbackEntryNs = cbTimeNs,
                                deliveryMode = "DIRECT_MOTION_EVENT"
                            )

                            if (coreVisualMode == com.aeris.core.model.config.CoreVisualMode.ONE_FRAME_ACK || ContactVisualHotState.isContactAckMode(coreVisualMode)) {
                                val activeKeyId = sessionController.renderState.value.pressedKeyId
                                android.view.Choreographer.getInstance().postFrameCallback { frameTimeNanos ->
                                    val inputToPresentedNs = frameTimeNanos - cbTimeNs
                                    val latestObs = sessionController.latestTouchObservation
                                    val hapticSkewNs = if (latestObs != null) {
                                        kotlin.math.abs(frameTimeNanos - (cbTimeNs + latestObs.resolutionLatencyNs))
                                    } else 0L
                                    com.aeris.ime.observation.ContinuousTelemetryManager.recordFramePresentation(
                                        inputToPresentedNs = inputToPresentedNs.coerceAtLeast(0L),
                                        hapticPixelSkewNs = hapticSkewNs.coerceAtLeast(0L)
                                    )
                                    com.aeris.ime.observation.ContinuousTelemetryManager.recordVisualHapticPhase(
                                        eventToHapticNs = (sessionController.hapticRequestNs - evTimeNs).coerceAtLeast(0L),
                                        eventToRenderNs = (frameTimeNanos - evTimeNs).coerceAtLeast(0L),
                                        skewNs = kotlin.math.abs(frameTimeNanos - sessionController.hapticRequestNs)
                                    )
                                    val framePeriodNs = 8_333_333L
                                    val timeSinceVsync = (cbTimeNs - frameTimeNanos) % framePeriodNs
                                    val waitToNextFrame = (framePeriodNs - (timeSinceVsync % framePeriodNs)).coerceAtLeast(0L)
                                    com.aeris.ime.observation.ContinuousTelemetryManager.recordFrameWait(waitToNextFrame)

                                    if (coreVisualMode == com.aeris.core.model.config.CoreVisualMode.ONE_FRAME_ACK && activeKeyId != null) {
                                        sessionController.onFrameAcknowledged(activeKeyId)
                                    }
                                }
                            }
                            true
                        }
                        MotionEvent.ACTION_POINTER_DOWN -> {
                            val idx = motionEvent.actionIndex
                            val pId = motionEvent.getPointerId(idx)
                            val px = motionEvent.getX(idx)
                            val py = motionEvent.getY(idx)
                            if (pId in 0 until 10) {
                                longPressRunnables[pId]?.let { longPressHandler.removeCallbacks(it) }
                                val timeout = sessionController.gestureEngine.longPressTimeoutMs
                                val runnable = Runnable {
                                    longPressRunnables[pId] = null
                                    sessionController.onTimeTick(System.currentTimeMillis(), pId)
                                }
                                longPressRunnables[pId] = runnable
                                longPressHandler.postDelayed(runnable, timeout)
                            }
                            val surfW = if (surfaceWidthPx > 0f) surfaceWidthPx else compiledLayout.bounds.width
                            val surfH = if (surfaceHeightPx > 0f) surfaceHeightPx else compiledLayout.bounds.height
                            view.getLocationOnScreen(screenLocation)
                            sessionController.onTouchDown(
                                x = px,
                                y = py,
                                width = surfW,
                                height = surfH,
                                density = density,
                                pointerId = pId,
                                pressure = motionEvent.getPressure(idx),
                                screenX = screenLocation[0] + px,
                                screenY = screenLocation[1] + py,
                                motionEventDownTimeNs = evTimeNs,
                                callbackEntryNs = cbTimeNs,
                                deliveryMode = "DIRECT_MOTION_EVENT"
                            )
                            if (coreVisualMode == com.aeris.core.model.config.CoreVisualMode.ONE_FRAME_ACK || ContactVisualHotState.isContactAckMode(coreVisualMode)) {
                                val activeKeyId = sessionController.renderState.value.pressedKeyId
                                android.view.Choreographer.getInstance().postFrameCallback { frameTimeNanos ->
                                    com.aeris.ime.observation.ContinuousTelemetryManager.recordVisualHapticPhase(
                                        eventToHapticNs = (sessionController.hapticRequestNs - evTimeNs).coerceAtLeast(0L),
                                        eventToRenderNs = (frameTimeNanos - evTimeNs).coerceAtLeast(0L),
                                        skewNs = kotlin.math.abs(frameTimeNanos - sessionController.hapticRequestNs)
                                    )
                                    if (coreVisualMode == com.aeris.core.model.config.CoreVisualMode.ONE_FRAME_ACK && activeKeyId != null) {
                                        sessionController.onFrameAcknowledged(activeKeyId)
                                    }
                                }
                            }
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            for (i in 0 until motionEvent.pointerCount) {
                                val pId = motionEvent.getPointerId(i)
                                val px = motionEvent.getX(i)
                                val py = motionEvent.getY(i)
                                val track = sessionController.getPointerTrack(pId)
                                val dist = kotlin.math.hypot(px - track.downX, py - track.downY)
                                if (dist > touchSlopPx) {
                                    if (pId in 0 until 10) {
                                        longPressRunnables[pId]?.let {
                                            longPressHandler.removeCallbacks(it)
                                            longPressRunnables[pId] = null
                                        }
                                    }
                                }
                                sessionController.onTouchMove(
                                    x = px,
                                    y = py,
                                    density = density,
                                    pointerId = pId
                                )
                            }
                            true
                        }
                        MotionEvent.ACTION_POINTER_UP -> {
                            val idx = motionEvent.actionIndex
                            val pId = motionEvent.getPointerId(idx)
                            val px = motionEvent.getX(idx)
                            val py = motionEvent.getY(idx)
                            if (pId in 0 until 10) {
                                longPressRunnables[pId]?.let {
                                    longPressHandler.removeCallbacks(it)
                                    longPressRunnables[pId] = null
                                }
                            }
                            val upCbTimeNs = System.nanoTime()
                            sessionController.onTouchUp(
                                x = px,
                                y = py,
                                density = density,
                                motionEventUpTimeNs = evTimeNs,
                                callbackEntryNs = upCbTimeNs,
                                pointerId = pId
                            )
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            val idx = motionEvent.actionIndex
                            val pId = motionEvent.getPointerId(idx)
                            val px = motionEvent.getX(idx)
                            val py = motionEvent.getY(idx)
                            if (pId in 0 until 10) {
                                longPressRunnables[pId]?.let {
                                    longPressHandler.removeCallbacks(it)
                                    longPressRunnables[pId] = null
                                }
                            }
                            val upCbTimeNs = System.nanoTime()
                            sessionController.onTouchUp(
                                x = px,
                                y = py,
                                density = density,
                                motionEventUpTimeNs = evTimeNs,
                                callbackEntryNs = upCbTimeNs,
                                pointerId = pId
                            )
                            true
                        }
                        MotionEvent.ACTION_CANCEL -> {
                            for (i in 0 until 10) {
                                longPressRunnables[i]?.let {
                                    longPressHandler.removeCallbacks(it)
                                    longPressRunnables[i] = null
                                }
                            }
                            sessionController.onTouchCancel()
                            true
                        }
                        else -> false
                    }
                }
            } else {
                baseMod.pointerInput(compiledLayout, layoutSessionId) {
                    awaitEachGesture {
                        var gestureCompleted = false
                        try {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val surfWidth = size.width.toFloat()
                            val surfHeight = size.height.toFloat()
                            val actionDownNs = System.nanoTime()
                            val eventDownNs = down.uptimeMillis * 1_000_000L
                            val pId = down.id.value.toInt()

                            view.getLocationOnScreen(screenLocation)
                            val screenDownX = screenLocation[0] + down.position.x
                            val screenDownY = screenLocation[1] + down.position.y

                            sessionController.onTouchDown(
                                x = down.position.x,
                                y = down.position.y,
                                width = surfWidth,
                                height = surfHeight,
                                density = density,
                                pointerId = pId,
                                pressure = down.pressure,
                                screenX = screenDownX,
                                screenY = screenDownY,
                                motionEventDownTimeNs = eventDownNs,
                                callbackEntryNs = actionDownNs,
                                deliveryMode = "COMPOSE_POINTER_INPUT"
                            )

                            if (coreVisualMode == com.aeris.core.model.config.CoreVisualMode.ONE_FRAME_ACK || ContactVisualHotState.isContactAckMode(coreVisualMode)) {
                                val activeKeyId = sessionController.renderState.value.pressedKeyId
                                // F2.13 Tactile & Visual Synchronization Measurement
                                android.view.Choreographer.getInstance().postFrameCallback { frameTimeNanos ->
                                    val inputToPresentedNs = frameTimeNanos - actionDownNs
                                    val latestObs = sessionController.latestTouchObservation
                                    val hapticSkewNs = if (latestObs != null) {
                                        kotlin.math.abs(frameTimeNanos - (actionDownNs + latestObs.resolutionLatencyNs))
                                    } else 0L
                                    com.aeris.ime.observation.ContinuousTelemetryManager.recordFramePresentation(
                                        inputToPresentedNs = inputToPresentedNs.coerceAtLeast(0L),
                                        hapticPixelSkewNs = hapticSkewNs.coerceAtLeast(0L)
                                    )
                                    com.aeris.ime.observation.ContinuousTelemetryManager.recordVisualHapticPhase(
                                        eventToHapticNs = (sessionController.hapticRequestNs - eventDownNs).coerceAtLeast(0L),
                                        eventToRenderNs = (frameTimeNanos - eventDownNs).coerceAtLeast(0L),
                                        skewNs = kotlin.math.abs(frameTimeNanos - sessionController.hapticRequestNs)
                                    )
                                    val framePeriodNs = 8_333_333L
                                    val timeSinceVsync = (actionDownNs - frameTimeNanos) % framePeriodNs
                                    val waitToNextFrame = (framePeriodNs - (timeSinceVsync % framePeriodNs)).coerceAtLeast(0L)
                                    com.aeris.ime.observation.ContinuousTelemetryManager.recordFrameWait(waitToNextFrame)

                                    if (coreVisualMode == com.aeris.core.model.config.CoreVisualMode.ONE_FRAME_ACK && activeKeyId != null) {
                                        sessionController.onFrameAcknowledged(activeKeyId)
                                    }
                                }
                            }

                            var pointerUp = false
                            var lastChange = down

                            while (!pointerUp) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                // Multi-touch rollover: check other pointers
                                for (change in event.changes) {
                                    if (change.id != down.id && !change.previousPressed && change.pressed) {
                                        val otherPId = change.id.value.toInt()
                                        sessionController.onTouchDown(
                                            x = change.position.x,
                                            y = change.position.y,
                                            width = surfWidth,
                                            height = surfHeight,
                                            density = density,
                                            pointerId = otherPId,
                                            pressure = change.pressure,
                                            screenX = screenLocation[0] + change.position.x,
                                            screenY = screenLocation[1] + change.position.y,
                                            motionEventDownTimeNs = change.uptimeMillis * 1_000_000L,
                                            callbackEntryNs = System.nanoTime(),
                                            deliveryMode = "COMPOSE_POINTER_INPUT"
                                        )
                                    } else if (change.id != down.id && change.previousPressed && !change.pressed) {
                                        val otherPId = change.id.value.toInt()
                                        sessionController.onTouchUp(
                                            x = change.position.x,
                                            y = change.position.y,
                                            density = density,
                                            motionEventUpTimeNs = change.uptimeMillis * 1_000_000L,
                                            callbackEntryNs = System.nanoTime(),
                                            pointerId = otherPId
                                        )
                                    } else if (change.id != down.id && change.pressed) {
                                        val otherPId = change.id.value.toInt()
                                        sessionController.onTouchMove(
                                            x = change.position.x,
                                            y = change.position.y,
                                            density = density,
                                            pointerId = otherPId
                                        )
                                    }
                                }

                                val current = event.changes.firstOrNull { it.id == down.id }
                                if (current != null && current.pressed) {
                                    lastChange = current
                                    sessionController.onTouchMove(
                                        x = current.position.x,
                                        y = current.position.y,
                                        density = density,
                                        pointerId = pId
                                    )
                                } else {
                                    pointerUp = true
                                    if (current != null) {
                                        lastChange = current
                                    }
                                }
                            }

                            val upCallbackNs = System.nanoTime()
                            val upEventNs = lastChange.uptimeMillis * 1_000_000L
                            sessionController.onTouchUp(
                                x = lastChange.position.x,
                                y = lastChange.position.y,
                                density = density,
                                motionEventUpTimeNs = upEventNs,
                                callbackEntryNs = upCallbackNs,
                                pointerId = pId
                            )
                            gestureCompleted = true
                        } finally {
                            if (!gestureCompleted) {
                                sessionController.onTouchCancel()
                            }
                        }
                    }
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
            val _trigger = drawInvalidationTrigger.intValue // Zero-recomposition Draw phase dependency
            val canvas = composeCanvas.nativeCanvas

            // Tick bubble animations and request continued invalidation if needed (experimental only)
            val isBubbleActive = pressBubbleStyle == PressBubbleStyle.GLASS || pressBubbleStyle == PressBubbleStyle.PRISM
            val bubblesAnimating = if (isBubbleActive) pressBubbleRenderer.tick(bubbleFadeDurationMs) else false

            drawKeyboard(
                canvas = canvas,
                canvasSize = size,
                compiledLayout = compiledLayout,
                colors = colors,
                shiftState = shiftState,
                actionLabel = actionLabel,
                imeAction = imeAction,
                activePointerKey = activePointerKey,
                highlightedKeyId = highlightedKeyId,
                keyPopupOnPress = keyPopupOnPress,
                gestureVisualState = gestureVisualState,
                density = density,
                paintCache = paintCache,
                bitmapCache = bitmapCache,
                activeLanguageTag = activeLanguageTag,
                lastReleasedKeyId = lastReleasedKeyId,
                releaseAlpha = releaseAlpha,
                pressTonalProfile = pressTonalProfile,
                isDark = isDark,
                pressBubbleRenderer = pressBubbleRenderer,
                pressBubbleStyle = pressBubbleStyle,
                pressIntensity = pressIntensity,
                coreVisualMode = coreVisualMode
            )

            // Drive continued invalidation for bubble fade without Compose recomposition
            if (bubblesAnimating) {
                view.postInvalidateOnAnimation()
            }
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
    val matraMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    val mutedCirclePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    val rectF = RectF()
    val popupRect = RectF()
    val globeRect = RectF()
    val returnPath = Path()
    val backspacePath = Path()
    val shiftPath = Path()
    val sansMedium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val sansRegular: Typeface = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
        Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 450, false)
    } else {
        Typeface.create("sans-serif", Typeface.NORMAL)
    }
}

private class KeyboardBaseBitmapCache {
    private var baseBitmap: android.graphics.Bitmap? = null
    private var baseCanvas: Canvas? = null
    private var isDirty: Boolean = true
    private var lastWidth: Int = 0
    private var lastHeight: Int = 0
    private var lastLayoutHash: Int = 0
    private var lastColorsHash: Int = 0
    private var lastShiftState: ShiftState? = null
    private var lastActionLabel: String? = null
    private var lastImeAction: com.aeris.core.model.session.ImeAction? = null
    private var lastActiveLanguageTag: String? = null
    private var lastIsDark: Boolean = false

    fun invalidate() {
        isDirty = true
    }

    fun getOrCreateBitmap(width: Int, height: Int): Pair<android.graphics.Bitmap, Canvas>? {
        if (width <= 0 || height <= 0) return null
        val currentBitmap = baseBitmap
        if (currentBitmap == null || lastWidth != width || lastHeight != height || currentBitmap.isRecycled) {
            currentBitmap?.recycle()
            val newBitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
            baseBitmap = newBitmap
            baseCanvas = Canvas(newBitmap)
            lastWidth = width
            lastHeight = height
            isDirty = true
        }
        val bmp = baseBitmap ?: return null
        val cvs = baseCanvas ?: return null
        return Pair(bmp, cvs)
    }

    fun isUpToDate(
        width: Int,
        height: Int,
        compiledLayout: CompiledLayout,
        colors: KeyboardColors,
        shiftState: ShiftState,
        actionLabel: String?,
        imeAction: com.aeris.core.model.session.ImeAction,
        activeLanguageTag: String,
        isDark: Boolean
    ): Boolean {
        if (isDirty) return false
        if (baseBitmap == null || lastWidth != width || lastHeight != height) return false
        if (lastLayoutHash != compiledLayout.hashCode()) return false
        if (lastColorsHash != colors.hashCode()) return false
        if (lastShiftState != shiftState) return false
        if (lastActionLabel != actionLabel) return false
        if (lastImeAction != imeAction) return false
        if (lastActiveLanguageTag != activeLanguageTag) return false
        if (lastIsDark != isDark) return false
        return true
    }

    fun markUpdated(
        width: Int,
        height: Int,
        compiledLayout: CompiledLayout,
        colors: KeyboardColors,
        shiftState: ShiftState,
        actionLabel: String?,
        imeAction: com.aeris.core.model.session.ImeAction,
        activeLanguageTag: String,
        isDark: Boolean
    ) {
        isDirty = false
        lastWidth = width
        lastHeight = height
        lastLayoutHash = compiledLayout.hashCode()
        lastColorsHash = colors.hashCode()
        lastShiftState = shiftState
        lastActionLabel = actionLabel
        lastImeAction = imeAction
        lastActiveLanguageTag = activeLanguageTag
        lastIsDark = isDark
    }
}

internal fun blendColors(from: Int, to: Int, progress: Float): Int {
    val p = progress.coerceIn(0f, 1f)
    val a = ((from ushr 24) + (((to ushr 24) - (from ushr 24)) * p)).toInt().coerceIn(0, 255)
    val r = (((from ushr 16) and 0xFF) + ((((to ushr 16) and 0xFF) - ((from ushr 16) and 0xFF)) * p)).toInt().coerceIn(0, 255)
    val g = (((from ushr 8) and 0xFF) + ((((to ushr 8) and 0xFF) - ((from ushr 8) and 0xFF)) * p)).toInt().coerceIn(0, 255)
    val b = ((from and 0xFF) + (((to and 0xFF) - (from and 0xFF)) * p)).toInt().coerceIn(0, 255)
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

internal fun isDevanagariMatra(char: Char): Boolean {
    return (char in '\u093E'..'\u094C' && char != '\u094D') ||
           (char in '\u094E'..'\u094F') ||
           (char in '\u0955'..'\u0957')
}

internal fun extractDevanagariMatra(text: String?): Char? {
    if (text == null || text.isEmpty()) return null
    val stripped = if (text.startsWith(IndicGlyphMetadata.DOTTED_CIRCLE)) {
        text.removePrefix(IndicGlyphMetadata.DOTTED_CIRCLE)
    } else {
        text
    }
    if (stripped.length == 1 && isDevanagariMatra(stripped[0])) {
        return stripped[0]
    }
    return null
}

/**
 * Resolves a theme-aware muted anchor color from a base theme color (e.g. secondaryLabelColor or textAccent).
 * Preserves the actual base ARGB alpha scaled by [alphaRatio] (default ~35%), producing a subtle
 * typographic anchor that lets the primary matra glyph remain visually dominant across
 * Light, Dark, Dynamic, and Pressed states without altering color transparency semantics.
 */
internal fun resolveMutedAnchorColor(baseColor: Int, alphaRatio: Float = 0.35f): Int {
    val baseAlpha = (baseColor ushr 24) and 0xFF
    val resolvedAlpha = (baseAlpha * alphaRatio).toInt().coerceIn(0, 255)
    return (baseColor and 0x00FFFFFF) or (resolvedAlpha shl 24)
}

private fun drawKeyLabel(
    canvas: Canvas,
    key: CompiledKey,
    label: String,
    cx: Float,
    textY: Float,
    surfaceColor: Int,
    textPaint: Paint,
    paintCache: KeyboardPaintCache,
    colors: KeyboardColors,
    density: Float,
    scaleFactor: Float
) {
    val matraChar = extractDevanagariMatra(key.commitText) ?: extractDevanagariMatra(label)
    if (matraChar != null) {
        val clusterText = "${IndicGlyphMetadata.DOTTED_CIRCLE}$matraChar"
        canvas.drawText(clusterText, cx, textY, textPaint)

        val cAdv = textPaint.measureText(IndicGlyphMetadata.DOTTED_CIRCLE)
        val clusterAdv = textPaint.measureText(clusterText)
        val matraAdv = (clusterAdv - cAdv).coerceAtLeast(0f)

        val indicMeta = IndicGlyphMetadata.classify(matraChar.toString())
        val circleCx = when (indicMeta.classification) {
            IndicGlyphClassification.RIGHT_MATRA -> cx - (matraAdv / 2f)
            IndicGlyphClassification.LEFT_MATRA -> cx + (matraAdv / 2f)
            else -> cx
        }
        val circleCy = textY - (0.291f * textPaint.textSize)
        val circleRadius = 0.245f * textPaint.textSize

        // 1. Mask out font-generated dotted circle with key surface color
        // For BELOW_MARK (ु, ू, ृ), keep mask radius strictly at circleRadius so the bottom attachment loop is never clipped.
        val maskPaint = paintCache.matraMaskPaint
        maskPaint.color = surfaceColor
        val maskPadding = if (indicMeta.classification == IndicGlyphClassification.BELOW_MARK) 0f else (0.4f * density * scaleFactor)
        val maskRadius = circleRadius + maskPadding
        canvas.drawCircle(circleCx, circleCy, maskRadius, maskPaint)

        // 2. Render soft/muted low-contrast circle as an Aeris-owned Canvas vector decoration
        // Theme-aware: derived from resolved secondary label color with ~35% alpha
        val circlePaint = paintCache.mutedCirclePaint
        val mutedAnchorColor = resolveMutedAnchorColor(colors.secondaryLabelColor.toInt(), alphaRatio = 0.35f)
        circlePaint.color = mutedAnchorColor
        circlePaint.strokeWidth = (1.1f * density * scaleFactor).coerceAtLeast(1.0f)
        canvas.drawCircle(circleCx, circleCy, circleRadius, circlePaint)
    } else {
        canvas.drawText(label, cx, textY, textPaint)
    }
}


private fun drawSingleKey(
    canvas: Canvas,
    key: CompiledKey,
    keyIndex: Int,
    isContacted: Boolean,
    scaleX: Float,
    scaleY: Float,
    density: Float,
    scaleFactor: Float,
    colors: KeyboardColors,
    paintCache: KeyboardPaintCache,
    shiftState: ShiftState,
    actionLabel: String?,
    imeAction: com.aeris.core.model.session.ImeAction,
    activeLanguageTag: String,
    coreVisualMode: com.aeris.core.model.config.CoreVisualMode,
    isDark: Boolean,
    highlightedKeyId: KeyId? = null,
    pressTonalProfile: PressTonalProfile = PressTonalProfile.VERY_SUBTLE,
    keyPopupOnPress: Boolean = false
) {
    if (key.type == KeyType.SPACER) return
    val bounds = key.visualBounds
    val isAction = key.isAction || key.type == KeyType.ENTER
    val isShift = key.type == KeyType.SHIFT
    val isBackspace = key.type == KeyType.BACKSPACE
    val isLanguage = key.type == KeyType.LANGUAGE_SWITCH
    val isSpace = key.type == KeyType.SPACE

    val cx = bounds.centerX * scaleX
    val cy = bounds.centerY * scaleY
    val halfW = bounds.width * scaleX / 2f
    val halfH = bounds.height * scaleY / 2f

    val rect = paintCache.rectF
    rect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)

    val fillPaint = paintCache.fillPaint
    val strokePaint = paintCache.strokePaint
    val iconStrokePaint = paintCache.iconStrokePaint
    val textPaint = paintCache.textPaint
    val globeRect = paintCache.globeRect

    strokePaint.color = colors.keyBorderColor.toInt()
    strokePaint.strokeWidth = (0.5f * density * scaleFactor).coerceAtLeast(0.5f)
    val cornerRadius = com.aeris.ime.theme.AerisThemeTokens.KEY_CORNER_RADIUS_DP * density * scaleFactor

    val restingColor = when {
        isAction -> colors.actionKeySurface.toInt()
        isShift && shiftState.isShifted -> colors.resolveKeyPressedSurface(pressTonalProfile, isDark).toInt()
        key.isModifier -> colors.specialKeySurface.toInt()
        else -> colors.keySurface.toInt()
    }

    fillPaint.color = if (isContacted) {
        colors.resolveContactAckSurface(key, isDark, coreVisualMode).toInt()
    } else {
        restingColor
    }

    canvas.drawRoundRect(rect, cornerRadius, cornerRadius, fillPaint)
    if (!isAction) {
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, strokePaint)
    }
    if (key.id == highlightedKeyId) {
        val hlPaint = paintCache.overlayStrokePaint
        hlPaint.color = colors.textAccent.toInt()
        hlPaint.strokeWidth = 2.5f * density * scaleFactor
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, hlPaint)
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
                    cx + 2.4f * density * scaleFactor,
                    cy + 2.4f * density * scaleFactor,
                    cx + 6.8f * density * scaleFactor,
                    cy + 6.8f * density * scaleFactor,
                    iconStrokePaint
                )
            }
            com.aeris.core.model.session.ImeAction.SEND -> {
                val tipX = cx + 5.5f * density * scaleFactor
                val tipY = cy
                val backTopX = cx - 5.5f * density * scaleFactor
                val backTopY = cy - 5.5f * density * scaleFactor
                val backBottomX = cx - 5.5f * density * scaleFactor
                val backBottomY = cy + 5.5f * density * scaleFactor
                val indentX = cx - 2.0f * density * scaleFactor

                p.moveTo(tipX, tipY)
                p.lineTo(backTopX, backTopY)
                p.lineTo(indentX, cy)
                p.lineTo(backBottomX, backBottomY)
                p.close()
                canvas.drawPath(p, iconStrokePaint)
            }
            com.aeris.core.model.session.ImeAction.GO,
            com.aeris.core.model.session.ImeAction.NEXT -> {
                val arrowLength = 5.8f * density * scaleFactor
                val headSize = 4.2f * density * scaleFactor
                canvas.drawLine(cx - arrowLength, cy, cx + arrowLength, cy, iconStrokePaint)
                canvas.drawLine(cx + arrowLength - headSize, cy - headSize, cx + arrowLength, cy, iconStrokePaint)
                canvas.drawLine(cx + arrowLength - headSize, cy + headSize, cx + arrowLength, cy, iconStrokePaint)
            }
            com.aeris.core.model.session.ImeAction.PREVIOUS -> {
                val arrowLength = 5.8f * density * scaleFactor
                val headSize = 4.2f * density * scaleFactor
                canvas.drawLine(cx - arrowLength, cy, cx + arrowLength, cy, iconStrokePaint)
                canvas.drawLine(cx - arrowLength + headSize, cy - headSize, cx - arrowLength, cy, iconStrokePaint)
                canvas.drawLine(cx - arrowLength + headSize, cy + headSize, cx - arrowLength, cy, iconStrokePaint)
            }
            com.aeris.core.model.session.ImeAction.DONE -> {
                val checkStartX = cx - 5.2f * density * scaleFactor
                val checkStartY = cy + 0.2f * density * scaleFactor
                val checkMidX = cx - 1.2f * density * scaleFactor
                val checkMidY = cy + 4.2f * density * scaleFactor
                val checkEndX = cx + 5.5f * density * scaleFactor
                val checkEndY = cy - 3.8f * density * scaleFactor

                p.moveTo(checkStartX, checkStartY)
                p.lineTo(checkMidX, checkMidY)
                p.lineTo(checkEndX, checkEndY)
                canvas.drawPath(p, iconStrokePaint)
            }
            com.aeris.core.model.session.ImeAction.ENTER,
            com.aeris.core.model.session.ImeAction.NONE -> {
                val arrowTipX = cx - 5.8f * density * scaleFactor
                val arrowTipY = cy + 1.8f * density * scaleFactor
                val cornerX = cx + 4.2f * density * scaleFactor
                val cornerY = cy + 1.8f * density * scaleFactor
                val topY = cy - 4.2f * density * scaleFactor

                p.moveTo(cornerX, topY)
                p.lineTo(cornerX, cornerY)
                p.lineTo(arrowTipX, arrowTipY)

                val headSize = 3.2f * density * scaleFactor
                p.moveTo(arrowTipX + headSize, arrowTipY - headSize)
                p.lineTo(arrowTipX, arrowTipY)
                p.lineTo(arrowTipX + headSize, arrowTipY + headSize)
                canvas.drawPath(p, iconStrokePaint)
            }
        }
        return
    }

    // 4. Render Backspace Key Icon
    if (isBackspace) {
        iconStrokePaint.color = colors.secondaryLabelColor.toInt()
        iconStrokePaint.strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density * scaleFactor
        iconStrokePaint.strokeCap = Paint.Cap.ROUND
        iconStrokePaint.strokeJoin = Paint.Join.ROUND

        val p = paintCache.backspacePath
        p.reset()

        val noseX = cx - 8.0f * density * scaleFactor
        val shoulderX = cx - 2.8f * density * scaleFactor
        val backX = cx + 8.0f * density * scaleFactor
        val topY = cy - 5.8f * density * scaleFactor
        val bottomY = cy + 5.8f * density * scaleFactor
        val r = 2.0f * density * scaleFactor

        p.moveTo(noseX + 0.8f * density * scaleFactor, cy)
        p.lineTo(shoulderX, topY)
        p.lineTo(backX - r, topY)
        p.quadTo(backX, topY, backX, topY + r)
        p.lineTo(backX, bottomY - r)
        p.quadTo(backX, bottomY, backX - r, bottomY)
        p.lineTo(shoulderX, bottomY)
        p.close()
        canvas.drawPath(p, iconStrokePaint)

        val crossCenterX = (shoulderX + backX) / 2f
        val crossArm = 2.5f * density * scaleFactor
        canvas.drawLine(crossCenterX - crossArm, cy - crossArm, crossCenterX + crossArm, cy + crossArm, iconStrokePaint)
        canvas.drawLine(crossCenterX - crossArm, cy + crossArm, crossCenterX + crossArm, cy - crossArm, iconStrokePaint)
        return
    }

    // 5. Render Shift Key Icon
    if (isShift) {
        val isShiftActive = shiftState.isShifted
        val shiftColor = if (isShiftActive) colors.actionKeySurface.toInt() else colors.secondaryLabelColor.toInt()
        iconStrokePaint.color = shiftColor
        iconStrokePaint.strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density * scaleFactor
        iconStrokePaint.strokeCap = Paint.Cap.ROUND
        iconStrokePaint.strokeJoin = Paint.Join.ROUND

        val p = paintCache.shiftPath
        p.reset()

        val tipX = cx
        val tipY = cy - 6.8f * density * scaleFactor
        val wingW = 6.0f * density * scaleFactor
        val wingY = cy - 0.5f * density * scaleFactor
        val stemW = 2.8f * density * scaleFactor
        val stemBottomY = if (shiftState == ShiftState.CAPS_LOCKED) cy + 3.5f * density * scaleFactor else cy + 6.2f * density * scaleFactor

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
                cy + 5.2f * density * scaleFactor,
                cx + stemW,
                cy + 7.2f * density * scaleFactor,
                1f * density * scaleFactor,
                1f * density * scaleFactor,
                paintCache.iconFillPaint
            )
        } else if (shiftState == ShiftState.SHIFTED || shiftState == ShiftState.AUTO_CAP_CHARACTERS) {
            paintCache.iconFillPaint.color = shiftColor
            canvas.drawPath(p, paintCache.iconFillPaint)
        } else {
            canvas.drawPath(p, iconStrokePaint)
        }
        return
    }

    // 6. Render Language Switch Key Icon
    if (isLanguage) {
        iconStrokePaint.color = colors.secondaryLabelColor.toInt()
        iconStrokePaint.strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density * scaleFactor
        iconStrokePaint.strokeCap = Paint.Cap.ROUND
        iconStrokePaint.strokeJoin = Paint.Join.ROUND

        val globeRadius = 6.5f * density * scaleFactor
        val globeCenterY = cy - 3.2f * density * scaleFactor
        canvas.drawCircle(cx, globeCenterY, globeRadius, iconStrokePaint)
        canvas.drawLine(cx - globeRadius, globeCenterY, cx + globeRadius, globeCenterY, iconStrokePaint)
        canvas.drawLine(cx, globeCenterY - globeRadius, cx, globeCenterY + globeRadius, iconStrokePaint)
        globeRect.set(cx - globeRadius * 0.50f, globeCenterY - globeRadius, cx + globeRadius * 0.50f, globeCenterY + globeRadius)
        canvas.drawOval(globeRect, iconStrokePaint)

        val shortTag = com.aeris.core.model.language.LanguageDefinitions.getByTag(key.secondaryLabel ?: activeLanguageTag)?.shortLabel ?: "EN"
        textPaint.textSize = 8.5f * density * scaleFactor
        textPaint.typeface = paintCache.sansMedium
        textPaint.color = colors.secondaryLabelColor.toInt()
        val textY = cy + 9.0f * density * scaleFactor - ((textPaint.descent() + textPaint.ascent()) / 2f)
        canvas.drawText(shortTag, cx, textY, textPaint)
        return
    }

    // 6b. Render Emoji Key Icon
    if (key.type == KeyType.ACTION_EMOJI) {
        iconStrokePaint.color = colors.secondaryLabelColor.toInt()
        iconStrokePaint.strokeWidth = com.aeris.ime.theme.AerisIconTokens.STROKE_STANDARD_DP * density * scaleFactor
        iconStrokePaint.strokeCap = Paint.Cap.ROUND
        iconStrokePaint.strokeJoin = Paint.Join.ROUND

        val faceRadius = 6.8f * density * scaleFactor
        canvas.drawCircle(cx, cy, faceRadius, iconStrokePaint)

        val eyeOffsetX = 2.4f * density * scaleFactor
        val eyeOffsetY = 1.8f * density * scaleFactor
        val eyeRadius = 0.9f * density * scaleFactor
        paintCache.iconFillPaint.color = colors.secondaryLabelColor.toInt()
        canvas.drawCircle(cx - eyeOffsetX, cy - eyeOffsetY, eyeRadius, paintCache.iconFillPaint)
        canvas.drawCircle(cx + eyeOffsetX, cy - eyeOffsetY, eyeRadius, paintCache.iconFillPaint)

        val smileRect = paintCache.globeRect
        val smileRadius = 3.6f * density * scaleFactor
        smileRect.set(cx - smileRadius, cy - smileRadius + 0.6f * density * scaleFactor, cx + smileRadius, cy + smileRadius + 0.6f * density * scaleFactor)
        canvas.drawArc(smileRect, 25f, 130f, false, iconStrokePaint)
        return
    }

    // 7. Resolve Typography & Label
    val rawLabel = if (isAction && actionLabel != null) actionLabel else key.primaryLabel
    val label = if (isSpace && rawLabel == "English (US)") "English" else rawLabel

    textPaint.color = when {
        isAction -> colors.textAccent.toInt()
        key.type == KeyType.CHARACTER -> colors.labelColor.toInt()
        else -> colors.secondaryLabelColor.toInt()
    }

    val hasSecondary = key.secondaryLabel != null
    val isKeypadDigit = key.type == KeyType.CHARACTER && (label.length == 1 && (label[0].isDigit() || label == "*" || label == "#"))
    val isNumberRowDigit = key.id.value.contains("digit") || key.id.value.contains("_num_")

    val indicMeta = IndicGlyphMetadata.classify(key.commitText ?: label)
    val isIndic = label.any {
        it in '\u0900'..'\u097F' ||
        it in '\u0A80'..'\u0AFF' ||
        it in '\u0A00'..'\u0A7F'
    } || label.startsWith(IndicGlyphMetadata.DOTTED_CIRCLE)

    when {
        isIndic && key.type == KeyType.CHARACTER -> {
            when (indicMeta.classification) {
                IndicGlyphClassification.BASE -> {
                    textPaint.textSize = (if (label.length > 1) 18.0f else 21.0f) * density * scaleFactor
                    textPaint.typeface = paintCache.sansRegular
                }
                IndicGlyphClassification.LEFT_MATRA,
                IndicGlyphClassification.RIGHT_MATRA,
                IndicGlyphClassification.ABOVE_MARK,
                IndicGlyphClassification.BELOW_MARK -> {
                    textPaint.textSize = 19.0f * density * scaleFactor
                    textPaint.typeface = paintCache.sansRegular
                }
                IndicGlyphClassification.VIRAMA,
                IndicGlyphClassification.NUKTA -> {
                    textPaint.textSize = 19.5f * density * scaleFactor
                    textPaint.typeface = paintCache.sansRegular
                }
                IndicGlyphClassification.CONJUNCT -> {
                    textPaint.textSize = 18.5f * density * scaleFactor
                    textPaint.typeface = paintCache.sansRegular
                }
            }
        }
        key.type == KeyType.CHARACTER && label.length == 1 && label[0].isLetter() -> {
            textPaint.textSize = com.aeris.ime.theme.AerisThemeTokens.LETTER_TEXT_SIZE_SP * density * scaleFactor
            textPaint.typeface = paintCache.sansRegular
        }
        isNumberRowDigit -> {
            textPaint.textSize = 19.0f * density * scaleFactor
            textPaint.typeface = paintCache.sansRegular
        }
        isKeypadDigit -> {
            textPaint.textSize = (if (hasSecondary) 20.0f else 22.0f) * density * scaleFactor
            textPaint.typeface = paintCache.sansRegular
        }
        isSpace -> {
            textPaint.textSize = 13.0f * density * scaleFactor
            textPaint.typeface = paintCache.sansRegular
        }
        key.type == KeyType.SYMBOL_SWITCH || key.type == KeyType.ALT_SYMBOL_SWITCH -> {
            textPaint.textSize = 14.5f * density * scaleFactor
            textPaint.typeface = paintCache.sansMedium
        }
        isAction -> {
            textPaint.textSize = 16.0f * density * scaleFactor
            textPaint.typeface = paintCache.sansMedium
        }
        else -> {
            textPaint.textSize = 16.5f * density * scaleFactor
            textPaint.typeface = paintCache.sansRegular
        }
    }

    val currentKeySurfaceColor = fillPaint.color
    if (hasSecondary) {
        val isPhoneKeypad = key.id.value.startsWith("phone_")
        if (isPhoneKeypad) {
            val primaryY = cy - (3.5f * density * scaleFactor)
            val pTextY = primaryY - ((textPaint.descent() + textPaint.ascent()) / 2f)
            drawKeyLabel(
                canvas = canvas,
                key = key,
                label = label,
                cx = cx,
                textY = pTextY,
                surfaceColor = currentKeySurfaceColor,
                textPaint = textPaint,
                paintCache = paintCache,
                colors = colors,
                density = density,
                scaleFactor = scaleFactor
            )

            val secText = key.secondaryLabel ?: ""
            textPaint.textSize = (if (secText == "+") 12.0f else 8.5f) * density * scaleFactor
            textPaint.typeface = paintCache.sansMedium
            textPaint.color = colors.secondaryLabelColor.toInt()
            val secY = cy + (9.0f * density * scaleFactor)
            val sTextY = secY - ((textPaint.descent() + textPaint.ascent()) / 2f)
            canvas.drawText(secText, cx, sTextY, textPaint)
        } else {
            val primaryY = cy + (1.2f * density * scaleFactor)
            val pTextY = primaryY - ((textPaint.descent() + textPaint.ascent()) / 2f)
            drawKeyLabel(
                canvas = canvas,
                key = key,
                label = label,
                cx = cx,
                textY = pTextY,
                surfaceColor = currentKeySurfaceColor,
                textPaint = textPaint,
                paintCache = paintCache,
                colors = colors,
                density = density,
                scaleFactor = scaleFactor
            )

            val secText = key.secondaryLabel ?: ""
            textPaint.textSize = 8.5f * density * scaleFactor
            textPaint.typeface = paintCache.sansMedium
            textPaint.color = colors.secondaryLabelColor.toInt()
            val oldAlign = textPaint.textAlign
            textPaint.textAlign = Paint.Align.RIGHT
            val secRightX = (bounds.right * scaleX) - (4.0f * density * scaleFactor)
            val secY = (bounds.top * scaleY) + (7.0f * density * scaleFactor)
            canvas.drawText(secText, secRightX, secY, textPaint)
            textPaint.textAlign = oldAlign
        }
    } else {
        val isSingleLetter = key.type == KeyType.CHARACTER && label.length == 1 && label[0].isLetter()
        val opticalLift = if (isSingleLetter) 0.6f * density * scaleFactor else 0f
        val textY = (cy - opticalLift) - ((textPaint.descent() + textPaint.ascent()) / 2f)
        drawKeyLabel(
            canvas = canvas,
            key = key,
            label = label,
            cx = cx,
            textY = textY,
            surfaceColor = currentKeySurfaceColor,
            textPaint = textPaint,
            paintCache = paintCache,
            colors = colors,
            density = density,
            scaleFactor = scaleFactor
        )
    }

    if (keyPopupOnPress && isContacted && key.type == KeyType.CHARACTER && (label.length == 1 || isIndic)) {
        val matraChar = extractDevanagariMatra(key.commitText) ?: extractDevanagariMatra(label)
        if (label.length == 1 || matraChar != null) {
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

            if (matraChar != null) {
                val clusterText = "${IndicGlyphMetadata.DOTTED_CIRCLE}$matraChar"
                canvas.drawText(clusterText, cx, pTextY, popupText)

                val cAdv = popupText.measureText(IndicGlyphMetadata.DOTTED_CIRCLE)
                val clusterAdv = popupText.measureText(clusterText)
                val matraAdv = (clusterAdv - cAdv).coerceAtLeast(0f)

                val indicClass = IndicGlyphMetadata.classify(matraChar.toString())
                val circleCx = when (indicClass.classification) {
                    IndicGlyphClassification.RIGHT_MATRA -> cx - (matraAdv / 2f)
                    IndicGlyphClassification.LEFT_MATRA -> cx + (matraAdv / 2f)
                    else -> cx
                }
                val circleCy = pTextY - (0.291f * popupText.textSize)
                val circleRadius = 0.245f * popupText.textSize

                val maskPaint = paintCache.matraMaskPaint
                maskPaint.color = colors.keySurface.toInt()
                val maskPadding = if (indicClass.classification == IndicGlyphClassification.BELOW_MARK) 0f else (0.4f * density * scaleFactor)
                val maskRadius = circleRadius + maskPadding
                canvas.drawCircle(circleCx, circleCy, maskRadius, maskPaint)

                val circlePaint = paintCache.mutedCirclePaint
                val mutedAnchorColor = resolveMutedAnchorColor(colors.secondaryLabelColor.toInt(), alphaRatio = 0.35f)
                circlePaint.color = mutedAnchorColor
                circlePaint.strokeWidth = (1.1f * density * scaleFactor).coerceAtLeast(1.0f)
                canvas.drawCircle(circleCx, circleCy, circleRadius, circlePaint)
            } else {
                canvas.drawText(label, cx, pTextY, popupText)
            }
        }
    }
}

private fun drawBaseRestingKeyboard(
    canvas: Canvas,
    canvasSize: Size,
    compiledLayout: CompiledLayout,
    colors: KeyboardColors,
    shiftState: ShiftState,
    actionLabel: String?,
    imeAction: com.aeris.core.model.session.ImeAction,
    density: Float,
    paintCache: KeyboardPaintCache,
    activeLanguageTag: String,
    isDark: Boolean,
    highlightedKeyId: KeyId? = null,
    pressTonalProfile: PressTonalProfile = PressTonalProfile.VERY_SUBTLE
) {
    val layoutW = compiledLayout.bounds.width.coerceAtLeast(1f)
    val layoutH = compiledLayout.bounds.height.coerceAtLeast(1f)
    val scaleX = canvasSize.width / layoutW
    val scaleY = canvasSize.height / layoutH
    val scaleFactor = scaleY

    val rect = paintCache.rectF
    val fillPaint = paintCache.fillPaint
    val bedCornerRadius = com.aeris.ime.theme.AerisThemeTokens.BED_CORNER_RADIUS_DP * density * scaleFactor

    fillPaint.color = colors.keyBedSurface.toInt()
    val bedInsetH = com.aeris.ime.theme.AerisThemeTokens.SIDE_PADDING_DP * density * scaleFactor
    val bedInsetV = 2.0f * density * scaleFactor
    rect.set(bedInsetH, bedInsetV, canvasSize.width - bedInsetH, canvasSize.height - bedInsetV)
    canvas.drawRoundRect(rect, bedCornerRadius, bedCornerRadius, fillPaint)

    for ((keyIndex, key) in compiledLayout.allKeys.withIndex()) {
        drawSingleKey(
            canvas = canvas,
            key = key,
            keyIndex = keyIndex,
            isContacted = false,
            scaleX = scaleX,
            scaleY = scaleY,
            density = density,
            scaleFactor = scaleFactor,
            colors = colors,
            paintCache = paintCache,
            shiftState = shiftState,
            actionLabel = actionLabel,
            imeAction = imeAction,
            activeLanguageTag = activeLanguageTag,
            coreVisualMode = com.aeris.core.model.config.CoreVisualMode.VISUAL_OFF,
            isDark = isDark,
            highlightedKeyId = highlightedKeyId,
            pressTonalProfile = pressTonalProfile
        )
    }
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
    highlightedKeyId: KeyId? = null,
    keyPopupOnPress: Boolean,
    gestureVisualState: GestureVisualState,
    density: Float,
    paintCache: KeyboardPaintCache,
    bitmapCache: KeyboardBaseBitmapCache,
    activeLanguageTag: String = compiledLayout.localeTag,
    lastReleasedKeyId: KeyId? = null,
    releaseAlpha: Float = 0f,
    pressTonalProfile: PressTonalProfile = PressTonalProfile.VERY_SUBTLE,
    isDark: Boolean = false,
    pressBubbleRenderer: PressBubbleRenderer? = null,
    pressBubbleStyle: PressBubbleStyle = PressBubbleStyle.GLASS,
    pressIntensity: PressIntensity = PressIntensity.BALANCED,
    coreVisualMode: com.aeris.core.model.config.CoreVisualMode = com.aeris.core.model.config.CoreVisualMode.VISUAL_OFF
) {
    val drawStartNs = System.nanoTime()
    val widthInt = canvasSize.width.toInt()
    val heightInt = canvasSize.height.toInt()
    val layoutW = compiledLayout.bounds.width.coerceAtLeast(1f)
    val layoutH = compiledLayout.bounds.height.coerceAtLeast(1f)
    val scaleX = canvasSize.width / layoutW
    val scaleY = canvasSize.height / layoutH
    val scaleFactor = scaleY

    val isContactAck = ContactVisualHotState.isContactAckMode(coreVisualMode)
    val isVisualOff = coreVisualMode == com.aeris.core.model.config.CoreVisualMode.VISUAL_OFF
    val canUseBitmapCache = (isContactAck || isVisualOff) && widthInt > 0 && heightInt > 0

    if (canUseBitmapCache) {
        val isCached = bitmapCache.isUpToDate(
            width = widthInt,
            height = heightInt,
            compiledLayout = compiledLayout,
            colors = colors,
            shiftState = shiftState,
            actionLabel = actionLabel,
            imeAction = imeAction,
            activeLanguageTag = activeLanguageTag,
            isDark = isDark
        )
        val bitmapPair = bitmapCache.getOrCreateBitmap(widthInt, heightInt)
        if (bitmapPair != null) {
            val (baseBitmap, baseCanvas) = bitmapPair
            if (!isCached) {
                baseCanvas.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
                drawBaseRestingKeyboard(
                    canvas = baseCanvas,
                    canvasSize = canvasSize,
                    compiledLayout = compiledLayout,
                    colors = colors,
                    shiftState = shiftState,
                    actionLabel = actionLabel,
                    imeAction = imeAction,
                    density = density,
                    paintCache = paintCache,
                    activeLanguageTag = activeLanguageTag,
                    isDark = isDark,
                    highlightedKeyId = highlightedKeyId,
                    pressTonalProfile = pressTonalProfile
                )
                bitmapCache.markUpdated(
                    width = widthInt,
                    height = heightInt,
                    compiledLayout = compiledLayout,
                    colors = colors,
                    shiftState = shiftState,
                    actionLabel = actionLabel,
                    imeAction = imeAction,
                    activeLanguageTag = activeLanguageTag,
                    isDark = isDark
                )
            }

            // Blit cached resting keyboard
            canvas.drawBitmap(baseBitmap, 0f, 0f, null)

            // Redraw ONLY touched keys if in Contact Ack mode
            if (isContactAck && ContactVisualHotState.activePointerCount > 0) {
                for (slot in 0 until ContactVisualHotState.MAX_POINTERS) {
                    val keyIndex = ContactVisualHotState.pressedPointerSlots[slot]
                    if (keyIndex in compiledLayout.allKeys.indices) {
                        val key = compiledLayout.allKeys[keyIndex]
                        drawSingleKey(
                            canvas = canvas,
                            key = key,
                            keyIndex = keyIndex,
                            isContacted = true,
                            scaleX = scaleX,
                            scaleY = scaleY,
                            density = density,
                            scaleFactor = scaleFactor,
                            colors = colors,
                            paintCache = paintCache,
                            shiftState = shiftState,
                            actionLabel = actionLabel,
                            imeAction = imeAction,
                            activeLanguageTag = activeLanguageTag,
                            coreVisualMode = coreVisualMode,
                            isDark = isDark,
                            highlightedKeyId = highlightedKeyId,
                            pressTonalProfile = pressTonalProfile,
                            keyPopupOnPress = keyPopupOnPress && gestureVisualState is GestureVisualState.Idle
                        )
                    }
                }
            }
        }
    } else {
        // Fallback for legacy ONE_FRAME_ACK or uninitialized dimensions
        drawBaseRestingKeyboard(
            canvas = canvas,
            canvasSize = canvasSize,
            compiledLayout = compiledLayout,
            colors = colors,
            shiftState = shiftState,
            actionLabel = actionLabel,
            imeAction = imeAction,
            density = density,
            paintCache = paintCache,
            activeLanguageTag = activeLanguageTag,
            isDark = isDark,
            highlightedKeyId = highlightedKeyId,
            pressTonalProfile = pressTonalProfile
        )
        if (activePointerKey != null && coreVisualMode == com.aeris.core.model.config.CoreVisualMode.ONE_FRAME_ACK) {
            val keyIndex = compiledLayout.allKeys.indexOfFirst { it.id == activePointerKey.id }
            if (keyIndex >= 0) {
                drawSingleKey(
                    canvas = canvas,
                    key = activePointerKey,
                    keyIndex = keyIndex,
                    isContacted = true,
                    scaleX = scaleX,
                    scaleY = scaleY,
                    density = density,
                    scaleFactor = scaleFactor,
                    colors = colors,
                    paintCache = paintCache,
                    shiftState = shiftState,
                    actionLabel = actionLabel,
                    imeAction = imeAction,
                    activeLanguageTag = activeLanguageTag,
                    coreVisualMode = coreVisualMode,
                    isDark = isDark,
                    highlightedKeyId = highlightedKeyId,
                    pressTonalProfile = pressTonalProfile,
                    keyPopupOnPress = keyPopupOnPress && gestureVisualState is GestureVisualState.Idle
                )
            }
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
                val isSelected = i == selectedIdx
                val slotBgColor = if (isSelected) colors.actionKeySurface.toInt() else colors.keyPressedSurface.toInt()

                if (isSelected) {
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
                val variantMatra = extractDevanagariMatra(variants[i])
                if (variantMatra != null) {
                    val clusterText = "${IndicGlyphMetadata.DOTTED_CIRCLE}$variantMatra"
                    canvas.drawText(clusterText, slotCx, varTextY, paintCache.overlayTextPaint)

                    val cAdv = paintCache.overlayTextPaint.measureText(IndicGlyphMetadata.DOTTED_CIRCLE)
                    val clusterAdv = paintCache.overlayTextPaint.measureText(clusterText)
                    val matraAdv = (clusterAdv - cAdv).coerceAtLeast(0f)

                    val indicMeta = IndicGlyphMetadata.classify(variantMatra.toString())
                    val circleCx = when (indicMeta.classification) {
                        IndicGlyphClassification.RIGHT_MATRA -> slotCx - (matraAdv / 2f)
                        IndicGlyphClassification.LEFT_MATRA -> slotCx + (matraAdv / 2f)
                        else -> slotCx
                    }
                    val circleCy = varTextY - (0.291f * paintCache.overlayTextPaint.textSize)
                    val circleRadius = 0.245f * paintCache.overlayTextPaint.textSize

                    val maskPaint = paintCache.matraMaskPaint
                    maskPaint.color = slotBgColor
                    val maskPadding = if (indicMeta.classification == IndicGlyphClassification.BELOW_MARK) 0f else (0.4f * density * scaleFactor)
                    val maskRadius = circleRadius + maskPadding
                    canvas.drawCircle(circleCx, circleCy, maskRadius, maskPaint)

                    val circlePaint = paintCache.mutedCirclePaint
                    val baseColor = if (isSelected) colors.textAccent.toInt() else colors.secondaryLabelColor.toInt()
                    val mutedAnchorColor = resolveMutedAnchorColor(baseColor, alphaRatio = 0.35f)
                    circlePaint.color = mutedAnchorColor
                    circlePaint.strokeWidth = (1.1f * density * scaleFactor).coerceAtLeast(1.0f)
                    canvas.drawCircle(circleCx, circleCy, circleRadius, circlePaint)
                } else {
                    val isLanguagePicker = gestureVisualState.anchorKeyId.value.contains("lang_switch") ||
                        gestureVisualState.anchorKeyId.value.contains("globe")
                    if (isLanguagePicker) {
                        val supported = com.aeris.core.model.language.LanguageDefinitions.getByTag(variants[i])
                        val displayLabel = supported?.shortLabel ?: variants[i]
                        canvas.drawText(displayLabel, slotCx, varTextY, paintCache.overlayTextPaint)

                        // Draw current language indicator dot
                        if (variants[i] == activeLanguageTag) {
                            val dotRadius = 2.0f * density * scaleFactor
                            val dotY = slotCy + 13f * density * scaleFactor
                            val prevColor = paintCache.overlayFillPaint.color
                            paintCache.overlayFillPaint.color = if (isSelected) colors.textAccent.toInt() else colors.secondaryLabelColor.toInt()
                            canvas.drawCircle(slotCx, dotY, dotRadius, paintCache.overlayFillPaint)
                            paintCache.overlayFillPaint.color = prevColor
                        }
                    } else {
                        canvas.drawText(variants[i], slotCx, varTextY, paintCache.overlayTextPaint)
                    }
                }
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

    val drawDurationNs = System.nanoTime() - drawStartNs
    if (ContactVisualHotState.isContactAckMode(coreVisualMode)) {
        ContactVisualHotState.recordDrawCpu(drawDurationNs)
    }
}
