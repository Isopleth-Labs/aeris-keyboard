package com.aeris.engine.gesture

import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GestureEngineTest {

    private lateinit var gestureEngine: GestureEngine

    @Before
    fun setUp() {
        gestureEngine = GestureEngine(
            doubleTapTimeoutMs = 300L,
            longPressTimeoutMs = 300L,
            cursorThresholdDp = 10f,
            cursorStepDp = 9f,
            deleteThresholdDp = 20f,
            deleteWordStepDp = 34f,
            flickThresholdDp = 14f,
            flickTimeLimitMs = 220L,
            slopThresholdDp = 12f,
            variantSlotWidthDp = 36f
        )
    }

    @Test
    fun testTapKey() {
        gestureEngine.onTouchDown(
            keyId = KeyId("key_a"),
            keyType = KeyType.CHARACTER,
            commitText = "a",
            xDp = 50f,
            yDp = 50f,
            timestampMs = 1000L,
            layoutSessionId = 1L
        )

        val upAction = gestureEngine.onTouchUp(
            xDp = 50f,
            yDp = 50f,
            timestampMs = 1050L,
            layoutSessionId = 1L
        )

        assertTrue(upAction is GestureAction.TapKey)
        val tap = upAction as GestureAction.TapKey
        assertEquals("key_a", tap.keyId.value)
        assertEquals("a", tap.commitText)
    }

    @Test
    fun testDoubleTap() {
        // First tap
        gestureEngine.onTouchDown(KeyId("key_shift"), KeyType.SHIFT, null, xDp = 20f, yDp = 50f, timestampMs = 1000L, layoutSessionId = 1L)
        gestureEngine.onTouchUp(xDp = 20f, yDp = 50f, timestampMs = 1060L, layoutSessionId = 1L)

        // Second tap within 300ms
        gestureEngine.onTouchDown(KeyId("key_shift"), KeyType.SHIFT, null, xDp = 20f, yDp = 50f, timestampMs = 1180L, layoutSessionId = 1L)
        val upAction = gestureEngine.onTouchUp(xDp = 20f, yDp = 50f, timestampMs = 1220L, layoutSessionId = 1L)

        assertTrue(upAction is GestureAction.DoubleTapKey)
        assertEquals("key_shift", (upAction as GestureAction.DoubleTapKey).keyId.value)
    }

    @Test
    fun testSpacebarCursorGlide() {
        gestureEngine.onTouchDown(
            keyId = KeyId("key_space"),
            keyType = KeyType.SPACE,
            commitText = " ",
            xDp = 150f,
            yDp = 200f,
            timestampMs = 1000L,
            layoutSessionId = 1L
        )

        // Drag right by 12dp (>= threshold 10dp) -> activates CURSOR_ACTIVE
        val move1 = gestureEngine.onTouchMove(xDp = 162f, yDp = 200f, timestampMs = 1040L, layoutSessionId = 1L)
        assertTrue("Move1 should activate cursor glide", move1 is GestureAction.StartCursorGlide)
        assertEquals(GestureState.CURSOR_ACTIVE, gestureEngine.currentState)

        // Drag right further by 18dp (delta = 30dp -> 2 steps from accumulator 10dp)
        val move2 = gestureEngine.onTouchMove(xDp = 180f, yDp = 200f, timestampMs = 1080L, layoutSessionId = 1L)
        assertTrue(move2 is GestureAction.MoveCursor)
        val cursorMove = move2 as GestureAction.MoveCursor
        assertEquals(2, cursorMove.steps)
        assertEquals(false, cursorMove.isLeft)

        // Release exits cursor glide cleanly
        val upAction = gestureEngine.onTouchUp(xDp = 180f, yDp = 200f, timestampMs = 1120L, layoutSessionId = 1L)
        assertTrue(upAction is GestureAction.EndCursorGlide)
        assertEquals(GestureState.IDLE, gestureEngine.currentState)
    }

    @Test
    fun testBackspaceSwipeDelete() {
        gestureEngine.onTouchDown(
            keyId = KeyId("key_backspace"),
            keyType = KeyType.BACKSPACE,
            commitText = null,
            xDp = 300f,
            yDp = 150f,
            timestampMs = 1000L,
            layoutSessionId = 1L
        )

        // Drag left by 20dp (deltaX = -20dp <= -20dp threshold)
        val move1 = gestureEngine.onTouchMove(xDp = 280f, yDp = 150f, timestampMs = 1050L, layoutSessionId = 1L)
        assertTrue(move1 is GestureAction.StartDeleteSwipe)
        assertEquals(GestureState.DELETE_SWIPE_ACTIVE, gestureEngine.currentState)

        // Drag left further to 210dp (deltaX = -90dp -> leftDist = 90dp -> 1 + (90-20)/34 = 3 words)
        val move2 = gestureEngine.onTouchMove(xDp = 210f, yDp = 150f, timestampMs = 1100L, layoutSessionId = 1L)
        assertTrue(move2 is GestureAction.UpdateDeleteSwipe)
        assertEquals(3, (move2 as GestureAction.UpdateDeleteSwipe).wordsToDelete)

        // Single atomic deletion executed on UP
        val upAction = gestureEngine.onTouchUp(xDp = 210f, yDp = 150f, timestampMs = 1150L, layoutSessionId = 1L)
        assertTrue(upAction is GestureAction.CommitDeleteSwipe)
        assertEquals(3, (upAction as GestureAction.CommitDeleteSwipe).wordsToDelete)
    }

    @Test
    fun testLongPressVariantsAndDragSelection() {
        val variants = listOf("é", "è", "ê", "ë")
        gestureEngine.onTouchDown(
            keyId = KeyId("key_e"),
            keyType = KeyType.CHARACTER,
            commitText = "e",
            variants = variants,
            xDp = 80f,
            yDp = 40f,
            timestampMs = 1000L,
            layoutSessionId = 1L
        )

        // Time tick after 320ms while holding still -> activates LongPress
        val tickAction = gestureEngine.onTimeTick(currentTimeMs = 1320L, layoutSessionId = 1L)
        assertTrue(tickAction is GestureAction.LongPressActivated)
        assertEquals(GestureState.LONG_PRESS_ACTIVE, gestureEngine.currentState)

        // Drag right to select 2nd variant
        val moveAction = gestureEngine.onTouchMove(xDp = 120f, yDp = 40f, timestampMs = 1400L, layoutSessionId = 1L)
        // Up commits selected variant
        val upAction = gestureEngine.onTouchUp(xDp = 120f, yDp = 40f, timestampMs = 1500L, layoutSessionId = 1L)
        assertTrue(upAction is GestureAction.CommitVariant)
        val commit = upAction as GestureAction.CommitVariant
        assertEquals("key_e", commit.keyId.value)
        assertTrue(variants.contains(commit.variant))
    }

    @Test
    fun testFlickSymbol() {
        gestureEngine.onTouchDown(
            keyId = KeyId("key_q"),
            keyType = KeyType.CHARACTER,
            commitText = "q",
            flickSymbol = "1",
            xDp = 20f,
            yDp = 40f,
            timestampMs = 1000L,
            layoutSessionId = 1L
        )

        // Fast downward flick (deltaY = +20dp >= 14dp within 80ms)
        val moveAction = gestureEngine.onTouchMove(xDp = 20f, yDp = 60f, timestampMs = 1080L, layoutSessionId = 1L)
        assertTrue(moveAction is GestureAction.FlickSymbol)
        assertEquals("1", (moveAction as GestureAction.FlickSymbol).symbol)
        assertEquals(GestureState.FLICK_ACTIVE, gestureEngine.currentState)
    }

    @Test
    fun testLayoutSessionInvalidationCancelsActiveGesture() {
        gestureEngine.onTouchDown(
            keyId = KeyId("key_space"),
            keyType = KeyType.SPACE,
            commitText = " ",
            xDp = 100f,
            yDp = 100f,
            timestampMs = 1000L,
            layoutSessionId = 1L
        )

        // Layout session changed mid-gesture
        val move = gestureEngine.onTouchMove(xDp = 125f, yDp = 100f, timestampMs = 1050L, layoutSessionId = 2L)
        assertTrue(move is GestureAction.CancelGesture)
        assertEquals(GestureState.IDLE, gestureEngine.currentState)
    }

    @Test
    fun testTwoThumbRolloverOverlappingPointers() {
        // Pointer 0: DOWN on 't' at t = 1000ms
        gestureEngine.onTouchDown(
            keyId = KeyId("key_t"),
            keyType = KeyType.CHARACTER,
            commitText = "t",
            xDp = 160f,
            yDp = 100f,
            timestampMs = 1000L,
            layoutSessionId = 1L,
            pointerId = 0
        )
        assertEquals(GestureState.PRESSED, gestureEngine.getPointerState(0))

        // Pointer 1: DOWN on 'h' at t = 1025ms (Thumb 1 is still on screen)
        gestureEngine.onTouchDown(
            keyId = KeyId("key_h"),
            keyType = KeyType.CHARACTER,
            commitText = "h",
            xDp = 220f,
            yDp = 100f,
            timestampMs = 1025L,
            layoutSessionId = 1L,
            pointerId = 1
        )
        assertEquals(GestureState.PRESSED, gestureEngine.getPointerState(0))
        assertEquals(GestureState.PRESSED, gestureEngine.getPointerState(1))

        // Pointer 0: UP from 't' at t = 1050ms
        val up0 = gestureEngine.onTouchUp(
            xDp = 162f,
            yDp = 101f,
            timestampMs = 1050L,
            layoutSessionId = 1L,
            pointerId = 0
        )
        assertTrue("Pointer 0 must commit TapKey for 't'", up0 is GestureAction.TapKey)
        val tap0 = up0 as GestureAction.TapKey
        assertEquals("key_t", tap0.keyId.value)
        assertEquals("t", tap0.commitText)
        assertEquals(GestureState.IDLE, gestureEngine.getPointerState(0))
        assertEquals(GestureState.PRESSED, gestureEngine.getPointerState(1))

        // Pointer 1: UP from 'h' at t = 1075ms
        val up1 = gestureEngine.onTouchUp(
            xDp = 221f,
            yDp = 100f,
            timestampMs = 1075L,
            layoutSessionId = 1L,
            pointerId = 1
        )
        assertTrue("Pointer 1 must commit TapKey for 'h'", up1 is GestureAction.TapKey)
        val tap1 = up1 as GestureAction.TapKey
        assertEquals("key_h", tap1.keyId.value)
        assertEquals("h", tap1.commitText)
        assertEquals(GestureState.IDLE, gestureEngine.getPointerState(1))
    }

    @Test
    fun testTwoThumbRolloverOutOfOrderRelease() {
        // Pointer 0: DOWN on 't' at t = 1000ms
        gestureEngine.onTouchDown(KeyId("key_t"), KeyType.CHARACTER, "t", xDp = 160f, yDp = 100f, timestampMs = 1000L, layoutSessionId = 1L, pointerId = 0)
        // Pointer 1: DOWN on 'h' at t = 1020ms
        gestureEngine.onTouchDown(KeyId("key_h"), KeyType.CHARACTER, "h", xDp = 220f, yDp = 100f, timestampMs = 1020L, layoutSessionId = 1L, pointerId = 1)

        // Pointer 1 lifts FIRST at t = 1040ms
        val up1 = gestureEngine.onTouchUp(xDp = 220f, yDp = 100f, timestampMs = 1040L, layoutSessionId = 1L, pointerId = 1)
        assertTrue(up1 is GestureAction.TapKey)
        assertEquals("key_h", (up1 as GestureAction.TapKey).keyId.value)

        // Pointer 0 lifts SECOND at t = 1060ms
        val up0 = gestureEngine.onTouchUp(xDp = 160f, yDp = 100f, timestampMs = 1060L, layoutSessionId = 1L, pointerId = 0)
        assertTrue(up0 is GestureAction.TapKey)
        assertEquals("key_t", (up0 as GestureAction.TapKey).keyId.value)
    }
}
