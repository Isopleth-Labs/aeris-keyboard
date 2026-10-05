package com.aeris.engine.gesture

import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Isolated tracking state for a single pointer.
 * Guarantees that concurrent/overlapping touches (two-thumb typing)
 * maintain strictly independent coordinate, key, and gesture state.
 */
class PointerGestureState {
    var currentState: GestureState = GestureState.IDLE
    var downKeyId: KeyId? = null
    var downKeyType: KeyType? = null
    var downCommitText: String? = null
    var downVariants: List<String> = emptyList()
    var downFlickSymbol: String? = null

    var downXDp: Float = 0f
    var downYDp: Float = 0f
    var downTimeMs: Long = 0L

    var currentXDp: Float = 0f
    var currentYDp: Float = 0f

    var cursorAccumulator: Float = 0f
    var wordsToDelete: Int = 0
    var selectedVariantIndex: Int = 0

    fun reset() {
        currentState = GestureState.IDLE
        downKeyId = null
        downKeyType = null
        downCommitText = null
        downVariants = emptyList()
        downFlickSymbol = null
        downXDp = 0f
        downYDp = 0f
        downTimeMs = 0L
        currentXDp = 0f
        currentYDp = 0f
        cursorAccumulator = 0f
        wordsToDelete = 0
        selectedVariantIndex = 0
    }
}

/**
 * Aeris Production Gesture Engine — F2.15 Pointer-Isolated Edition.
 *
 * Invariants:
 * - visualBounds != touchBounds (all detection operates on virtual coordinates/dp).
 * - Multi-pointer isolation: Each pointer maintains an independent state machine.
 * - Locked gesture precedence: Terminal gesture states (Cursor, Delete, LongPress, Flick)
 *   cannot transition to any other gesture before UP or CANCEL.
 * - Layout session generation validation: Any change in compiled layout aborts active gesture.
 * - Zero hot-path allocations: Pointer states are pre-allocated in a bounded array.
 */
class GestureEngine(
    private val doubleTapTimeoutMs: Long = 300L,
    var longPressTimeoutMs: Long = 300L,
    private val cursorThresholdDp: Float = 10f,
    private val cursorStepDp: Float = 9f,
    private val deleteThresholdDp: Float = 20f,
    private val deleteWordStepDp: Float = 34f,
    private val flickThresholdDp: Float = 14f,
    private val flickTimeLimitMs: Long = 220L,
    private val slopThresholdDp: Float = 12f,
    private val variantSlotWidthDp: Float = 36f
) {
    companion object {
        const val MAX_POINTERS = 10
    }

    private val pointerStates = Array(MAX_POINTERS) { PointerGestureState() }

    /** Backward-compatible getter for primary pointer (pointerId = 0). */
    val currentState: GestureState
        get() = pointerStates[0].currentState

    fun getPointerState(pointerId: Int): GestureState = getPointer(pointerId).currentState

    private var currentSessionId: Long = 0L

    private var lastTapKeyId: KeyId? = null
    private var lastTapTimeMs: Long = 0L

    private fun getPointer(pointerId: Int): PointerGestureState {
        val idx = pointerId.coerceIn(0, MAX_POINTERS - 1)
        return pointerStates[idx]
    }

    fun onTouchDown(
        keyId: KeyId,
        keyType: KeyType,
        commitText: String?,
        variants: List<String> = emptyList(),
        flickSymbol: String? = null,
        xDp: Float,
        yDp: Float,
        timestampMs: Long,
        layoutSessionId: Long,
        initialVariantIndex: Int = 0,
        pointerId: Int = 0
    ): GestureAction {
        currentSessionId = layoutSessionId
        val p = getPointer(pointerId)

        p.downKeyId = keyId
        p.downKeyType = keyType
        p.downCommitText = commitText
        p.downVariants = variants
        p.downFlickSymbol = flickSymbol

        p.downXDp = xDp
        p.downYDp = yDp
        p.downTimeMs = timestampMs

        p.currentXDp = xDp
        p.currentYDp = yDp

        p.cursorAccumulator = 0f
        p.wordsToDelete = 0
        p.selectedVariantIndex = initialVariantIndex.coerceIn(0, (variants.size - 1).coerceAtLeast(0))

        p.currentState = GestureState.PRESSED
        return GestureAction.None
    }

    fun onTimeTick(currentTimeMs: Long, layoutSessionId: Long, pointerId: Int = 0): GestureAction {
        val p = getPointer(pointerId)
        if (layoutSessionId != currentSessionId && p.currentState != GestureState.IDLE) {
            return cancelInternal(pointerId)
        }

        if (p.currentState == GestureState.PRESSED) {
            val elapsed = currentTimeMs - p.downTimeMs
            if (elapsed >= longPressTimeoutMs) {
                val dist = hypot(p.currentXDp - p.downXDp, p.currentYDp - p.downYDp)
                if (dist < slopThresholdDp && p.downVariants.isNotEmpty() && p.downKeyId != null && p.downKeyType != KeyType.BACKSPACE) {
                    p.currentState = GestureState.LONG_PRESS_ACTIVE // Locked terminal state
                    return GestureAction.LongPressActivated(p.downKeyId!!, p.selectedVariantIndex)
                }
            }
        }
        return GestureAction.None
    }

    fun onTouchMove(
        xDp: Float,
        yDp: Float,
        timestampMs: Long,
        layoutSessionId: Long,
        pointerId: Int = 0
    ): GestureAction {
        val p = getPointer(pointerId)
        if (layoutSessionId != currentSessionId && p.currentState != GestureState.IDLE) {
            return cancelInternal(pointerId)
        }

        p.currentXDp = xDp
        p.currentYDp = yDp

        val deltaX = xDp - p.downXDp
        val deltaY = yDp - p.downYDp
        val elapsedMs = timestampMs - p.downTimeMs

        return when (p.currentState) {
            // ── 1. TERMINAL STATE: Cursor Glide Active ──
            GestureState.CURSOR_ACTIVE -> {
                val deltaFromLastStep = deltaX - p.cursorAccumulator
                if (abs(deltaFromLastStep) >= cursorStepDp) {
                    val steps = (abs(deltaFromLastStep) / cursorStepDp).toInt()
                    val isLeft = deltaFromLastStep < 0
                    p.cursorAccumulator += if (isLeft) -steps * cursorStepDp else steps * cursorStepDp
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
                    p.wordsToDelete = newWords
                    GestureAction.UpdateDeleteSwipe(deltaX = deltaX, wordsToDelete = newWords)
                } else {
                    // Reversing direction back right cancels pending deletion
                    p.wordsToDelete = 0
                    GestureAction.UpdateDeleteSwipe(deltaX = deltaX, wordsToDelete = 0)
                }
            }

            // ── 3. TERMINAL STATE: Long Press Active (Variant dragging) ──
            GestureState.LONG_PRESS_ACTIVE -> {
                if (p.downVariants.isNotEmpty() && p.downKeyId != null) {
                    val count = p.downVariants.size
                    val totalWidth = count * variantSlotWidthDp
                    val relativeX = deltaX + (totalWidth / 2f)
                    val newIndex = (relativeX / variantSlotWidthDp).toInt().coerceIn(0, count - 1)
                    if (newIndex != p.selectedVariantIndex) {
                        p.selectedVariantIndex = newIndex
                        GestureAction.VariantSelectionChanged(p.downKeyId!!, newIndex)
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
                if (p.downKeyType == KeyType.SPACE && abs(deltaX) >= cursorThresholdDp && p.downKeyId != null) {
                    p.currentState = GestureState.CURSOR_ACTIVE // Lock terminal state
                    p.cursorAccumulator = if (deltaX > 0) cursorThresholdDp else -cursorThresholdDp
                    return GestureAction.StartCursorGlide(p.downKeyId!!)
                }

                // Check Backspace Swipe Delete activation
                if (p.downKeyType == KeyType.BACKSPACE && deltaX <= -deleteThresholdDp && p.downKeyId != null) {
                    p.currentState = GestureState.DELETE_SWIPE_ACTIVE // Lock terminal state
                    p.wordsToDelete = 1
                    return GestureAction.StartDeleteSwipe(p.downKeyId!!)
                }

                // Check Flick Symbol activation (Fast downward or upward flick)
                if (elapsedMs <= flickTimeLimitMs && p.downFlickSymbol != null && p.downKeyId != null) {
                    if (abs(deltaY) >= flickThresholdDp && abs(deltaY) > abs(deltaX) * 1.2f) {
                        p.currentState = GestureState.FLICK_ACTIVE // Lock terminal state
                        return GestureAction.FlickSymbol(p.downKeyId!!, p.downFlickSymbol!!)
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
        layoutSessionId: Long,
        pointerId: Int = 0
    ): GestureAction {
        val p = getPointer(pointerId)
        if (layoutSessionId != currentSessionId && p.currentState != GestureState.IDLE) {
            return cancelInternal(pointerId)
        }

        val previousState = p.currentState
        val savedDownKeyId = p.downKeyId
        val savedDownKeyType = p.downKeyType
        val savedDownCommitText = p.downCommitText
        val savedVariants = p.downVariants
        val savedVariantIndex = p.selectedVariantIndex
        val savedWordsToDelete = p.wordsToDelete

        p.reset()

        return when (previousState) {
            GestureState.CURSOR_ACTIVE -> {
                GestureAction.EndCursorGlide(savedDownKeyId ?: KeyId(""))
            }

            GestureState.DELETE_SWIPE_ACTIVE -> {
                if (savedWordsToDelete > 0) {
                    GestureAction.CommitDeleteSwipe(savedWordsToDelete)
                } else {
                    GestureAction.CancelDeleteSwipe(savedDownKeyId ?: KeyId(""))
                }
            }

            GestureState.LONG_PRESS_ACTIVE -> {
                if (savedVariants.isNotEmpty() && savedDownKeyId != null) {
                    val variant = savedVariants.getOrElse(savedVariantIndex) { savedVariants.first() }
                    GestureAction.CommitVariant(savedDownKeyId, variant)
                } else {
                    GestureAction.None
                }
            }

            GestureState.FLICK_ACTIVE -> {
                // Flick already committed on gesture activation
                GestureAction.None
            }

            GestureState.PRESSED -> {
                val keyId = savedDownKeyId
                val keyType = savedDownKeyType
                if (keyId != null && keyType != null) {
                    val isDoubleTap = keyId == lastTapKeyId && (timestampMs - lastTapTimeMs) <= doubleTapTimeoutMs
                    if (isDoubleTap) {
                        lastTapKeyId = null
                        lastTapTimeMs = 0L
                        GestureAction.DoubleTapKey(keyId, keyType, savedDownCommitText)
                    } else {
                        lastTapKeyId = keyId
                        lastTapTimeMs = timestampMs
                        GestureAction.TapKey(keyId, keyType, savedDownCommitText)
                    }
                } else {
                    GestureAction.None
                }
            }

            GestureState.CANCELLED,
            GestureState.IDLE -> GestureAction.CancelGesture
        }
    }

    fun onCancel(pointerId: Int = 0): GestureAction {
        return cancelInternal(pointerId)
    }

    fun onLayoutChanged(newSessionId: Long): GestureAction {
        currentSessionId = newSessionId
        var anyActive = false
        for (i in 0 until MAX_POINTERS) {
            if (pointerStates[i].currentState != GestureState.IDLE) {
                anyActive = true
                pointerStates[i].reset()
            }
        }
        lastTapKeyId = null
        lastTapTimeMs = 0L
        return if (anyActive) GestureAction.CancelGesture else GestureAction.None
    }

    private fun cancelInternal(pointerId: Int): GestureAction {
        getPointer(pointerId).reset()
        return GestureAction.CancelGesture
    }
}
