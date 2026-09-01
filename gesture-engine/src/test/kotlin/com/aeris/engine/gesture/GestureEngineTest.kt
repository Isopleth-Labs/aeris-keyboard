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
            deleteThresholdDp = 16f,
            deleteWordStepDp = 24f,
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

        // Drag left by 20dp (deltaX = -20dp <= -16dp threshold)
        val move1 = gestureEngine.onTouchMove(xDp = 280f, yDp = 150f, timestampMs = 1050L, layoutSessionId = 1L)
        assertTrue(move1 is GestureAction.StartDeleteSwipe)
        assertEquals(GestureState.DELETE_SWIPE_ACTIVE, gestureEngine.currentState)

        // Drag left further to 235dp (deltaX = -65dp -> leftDist = 65dp -> 1 + (65-16)/24 = 3 words)
        val move2 = gestureEngine.onTouchMove(xDp = 235f, yDp = 150f, timestampMs = 1100L, layoutSessionId = 1L)
        assertTrue(move2 is GestureAction.UpdateDeleteSwipe)
        assertEquals(3, (move2 as GestureAction.UpdateDeleteSwipe).wordsToDelete)

        // Single atomic deletion executed on UP
        val upAction = gestureEngine.onTouchUp(xDp = 235f, yDp = 150f, timestampMs = 1150L, layoutSessionId = 1L)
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
}
