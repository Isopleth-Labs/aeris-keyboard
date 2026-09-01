package com.aeris.engine.gesture

import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Aeris Production Gesture Engine.
 *
 * Invariants:
 * - visualBounds != touchBounds (all detection operates on virtual coordinates/dp).
 * - Owns all gesture timing, thresholds, and state classification.
 * - Locked gesture precedence: Terminal gesture states (Cursor, Delete, LongPress, Flick)
 *   cannot transition to any other gesture before UP or CANCEL.
 * - Layout session generation validation: Any change in compiled layout aborts active gesture.
 * - Zero hot-path allocations where avoidable.
 */
class GestureEngine(
    private val doubleTapTimeoutMs: Long = 300L,
    var longPressTimeoutMs: Long = 300L,
    private val cursorThresholdDp: Float = 10f,
    private val cursorStepDp: Float = 9f,
    private val deleteThresholdDp: Float = 16f,
    private val deleteWordStepDp: Float = 24f,
    private val flickThresholdDp: Float = 14f,
    private val flickTimeLimitMs: Long = 220L,
    private val slopThresholdDp: Float = 12f,
    private val variantSlotWidthDp: Float = 36f
) {
    var currentState: GestureState = GestureState.IDLE
        private set

    private var currentSessionId: Long = 0L

    private var downKeyId: KeyId? = null
    private var downKeyType: KeyType? = null
    private var downCommitText: String? = null
    private var downVariants: List<String> = emptyList()
    private var downFlickSymbol: String? = null

    private var downXDp: Float = 0f
    private var downYDp: Float = 0f
    private var downTimeMs: Long = 0L

    private var currentXDp: Float = 0f
    private var currentYDp: Float = 0f

    private var lastTapKeyId: KeyId? = null
    private var lastTapTimeMs: Long = 0L

    private var cursorAccumulator: Float = 0f
    private var wordsToDelete: Int = 0
    private var selectedVariantIndex: Int = 0

    fun onTouchDown(
        keyId: KeyId,
        keyType: KeyType,
        commitText: String?,
        variants: List<String> = emptyList(),
        flickSymbol: String? = null,
        xDp: Float,
        yDp: Float,
        timestampMs: Long,
        layoutSessionId: Long
    ): GestureAction {
        currentSessionId = layoutSessionId
        downKeyId = keyId
        downKeyType = keyType
        downCommitText = commitText
        downVariants = variants
        downFlickSymbol = flickSymbol

        downXDp = xDp
        downYDp = yDp
        downTimeMs = timestampMs

        currentXDp = xDp
        currentYDp = yDp

        cursorAccumulator = 0f
        wordsToDelete = 0
        selectedVariantIndex = 0

        currentState = GestureState.PRESSED
        return GestureAction.None
    }

    fun onTimeTick(currentTimeMs: Long, layoutSessionId: Long): GestureAction {
        if (layoutSessionId != currentSessionId && currentState != GestureState.IDLE) {
            return cancelInternal()
        }

        if (currentState == GestureState.PRESSED) {
            val elapsed = currentTimeMs - downTimeMs
            if (elapsed >= longPressTimeoutMs) {
                val dist = hypot(currentXDp - downXDp, currentYDp - downYDp)
                if (dist < slopThresholdDp && downVariants.isNotEmpty() && downKeyId != null) {
                    currentState = GestureState.LONG_PRESS_ACTIVE // Locked terminal state
                    selectedVariantIndex = 0
                    return GestureAction.LongPressActivated(downKeyId!!, 0)
                }
            }
        }
        return GestureAction.None
    }

    fun onTouchMove(
        xDp: Float,
        yDp: Float,
        timestampMs: Long,
        layoutSessionId: Long
    ): GestureAction {
        if (layoutSessionId != currentSessionId && currentState != GestureState.IDLE) {
            return cancelInternal()
        }

        currentXDp = xDp
        currentYDp = yDp

        val deltaX = xDp - downXDp
        val deltaY = yDp - downYDp
        val elapsedMs = timestampMs - downTimeMs

        return when (currentState) {
            // ── 1. TERMINAL STATE: Cursor Glide Active ──
            GestureState.CURSOR_ACTIVE -> {
                val deltaFromLastStep = deltaX - cursorAccumulator
                if (abs(deltaFromLastStep) >= cursorStepDp) {
                    val steps = (abs(deltaFromLastStep) / cursorStepDp).toInt()
                    val isLeft = deltaFromLastStep < 0
                    cursorAccumulator += if (isLeft) -steps * cursorStepDp else steps * cursorStepDp
                    GestureAction.MoveCursor(steps = steps, isLeft = isLeft, deltaX = deltaX)
                } else {
                    GestureAction.MoveCursor(steps = 0, isLeft = deltaX < 0, deltaX = deltaX)
                }
            }

            // ── 2. TERMINAL STATE: Delete Swipe Active ──
            GestureState.DELETE_SWIPE_ACTIVE -> {
                if (deltaX <= -deleteThresholdDp) {
                    val leftDistance = -deltaX
                    val newWords = 1 + ((leftDistance - deleteThresholdDp) / deleteWordStepDp).toInt()
                    wordsToDelete = newWords
                    GestureAction.UpdateDeleteSwipe(deltaX = deltaX, wordsToDelete = newWords)
                } else {
                    // Reversing direction back right cancels pending deletion
                    wordsToDelete = 0
                    GestureAction.UpdateDeleteSwipe(deltaX = deltaX, wordsToDelete = 0)
                }
            }

            // ── 3. TERMINAL STATE: Long Press Active (Variant dragging) ──
            GestureState.LONG_PRESS_ACTIVE -> {
                if (downVariants.isNotEmpty() && downKeyId != null) {
                    val count = downVariants.size
                    val totalWidth = count * variantSlotWidthDp
                    val relativeX = deltaX + (totalWidth / 2f)
                    val newIndex = (relativeX / variantSlotWidthDp).toInt().coerceIn(0, count - 1)
                    if (newIndex != selectedVariantIndex) {
                        selectedVariantIndex = newIndex
                        GestureAction.VariantSelectionChanged(downKeyId!!, newIndex)
                    } else {
                        GestureAction.None
                    }
                } else {
                    GestureAction.None
                }
            }

            // ── 4. TERMINAL STATE: Flick Active (No further mutations) ──
            GestureState.FLICK_ACTIVE -> GestureAction.None

            // ── 5. EVALUATION STATE: Pressed ──
            GestureState.PRESSED -> {
                // Check Spacebar Cursor Glide activation
                if (downKeyType == KeyType.SPACE && abs(deltaX) >= cursorThresholdDp && downKeyId != null) {
                    currentState = GestureState.CURSOR_ACTIVE // Lock terminal state
                    cursorAccumulator = if (deltaX > 0) cursorThresholdDp else -cursorThresholdDp
                    val isLeft = deltaX < 0
                    return GestureAction.StartCursorGlide(downKeyId!!)
                }

                // Check Backspace Swipe Delete activation
                if (downKeyType == KeyType.BACKSPACE && deltaX <= -deleteThresholdDp && downKeyId != null) {
                    currentState = GestureState.DELETE_SWIPE_ACTIVE // Lock terminal state
                    wordsToDelete = 1
                    return GestureAction.StartDeleteSwipe(downKeyId!!)
                }

                // Check Flick Symbol activation (Fast downward or upward flick)
                if (elapsedMs <= flickTimeLimitMs && downFlickSymbol != null && downKeyId != null) {
                    if (abs(deltaY) >= flickThresholdDp && abs(deltaY) > abs(deltaX) * 1.2f) {
                        currentState = GestureState.FLICK_ACTIVE // Lock terminal state
                        return GestureAction.FlickSymbol(downKeyId!!, downFlickSymbol!!)
                    }
                }

                GestureAction.None
            }

            GestureState.CANCELLED,
            GestureState.IDLE -> GestureAction.None
        }
    }

    fun onTouchUp(
        xDp: Float,
        yDp: Float,
        timestampMs: Long,
        layoutSessionId: Long
    ): GestureAction {
        if (layoutSessionId != currentSessionId && currentState != GestureState.IDLE) {
            return cancelInternal()
        }

        val previousState = currentState
        currentState = GestureState.IDLE

        return when (previousState) {
            GestureState.CURSOR_ACTIVE -> {
                GestureAction.EndCursorGlide(downKeyId ?: KeyId(""))
            }

            GestureState.DELETE_SWIPE_ACTIVE -> {
                if (wordsToDelete > 0) {
                    val count = wordsToDelete
                    wordsToDelete = 0
                    GestureAction.CommitDeleteSwipe(count)
                } else {
                    GestureAction.CancelDeleteSwipe(downKeyId ?: KeyId(""))
                }
            }

            GestureState.LONG_PRESS_ACTIVE -> {
                if (downVariants.isNotEmpty() && downKeyId != null) {
                    val variant = downVariants.getOrElse(selectedVariantIndex) { downVariants.first() }
                    GestureAction.CommitVariant(downKeyId!!, variant)
                } else {
                    GestureAction.None
                }
            }

            GestureState.FLICK_ACTIVE -> {
                // Flick already committed on gesture activation
                GestureAction.None
            }

            GestureState.PRESSED -> {
                val keyId = downKeyId
                val keyType = downKeyType
                if (keyId != null && keyType != null) {
                    val isDoubleTap = keyId == lastTapKeyId && (timestampMs - lastTapTimeMs) <= doubleTapTimeoutMs
                    if (isDoubleTap) {
                        lastTapKeyId = null
                        lastTapTimeMs = 0L
                        GestureAction.DoubleTapKey(keyId, keyType, downCommitText)
                    } else {
                        lastTapKeyId = keyId
                        lastTapTimeMs = timestampMs
                        GestureAction.TapKey(keyId, keyType, downCommitText)
                    }
                } else {
                    GestureAction.None
                }
            }

            GestureState.CANCELLED,
            GestureState.IDLE -> GestureAction.CancelGesture
        }
    }

    fun onCancel(): GestureAction {
        return cancelInternal()
    }

    fun onLayoutChanged(newSessionId: Long): GestureAction {
        currentSessionId = newSessionId
        return if (currentState != GestureState.IDLE) {
            cancelInternal()
        } else {
            GestureAction.None
        }
    }

    private fun cancelInternal(): GestureAction {
        currentState = GestureState.IDLE
        downKeyId = null
        downKeyType = null
        downCommitText = null
        downVariants = emptyList()
        downFlickSymbol = null
        lastTapKeyId = null
        lastTapTimeMs = 0L
        wordsToDelete = 0
        cursorAccumulator = 0f
        selectedVariantIndex = 0
        return GestureAction.CancelGesture
    }
}
