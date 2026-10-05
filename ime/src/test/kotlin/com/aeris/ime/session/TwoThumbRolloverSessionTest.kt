package com.aeris.ime.session

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.key.KeyType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * F2.15 Multi-Pointer Forensic Proof & Two-Thumb Rollover Test.
 *
 * Validates:
 * 1. P1_DOWN -> P2_DOWN -> P1_UP -> P2_UP (Rollover order)
 * 2. P1_DOWN -> P2_DOWN -> P2_UP -> P1_UP (Out-of-order release)
 * 3. 200 overlapping two-thumb pairs without lost taps, duplicates, or cross-pointer coordinate corruption.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TwoThumbRolloverSessionTest {

    private val committedBuffer = StringBuilder()
    private var composingText = ""
    private lateinit var controller: InputSessionController

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        com.aeris.ime.observation.TwoThumbRolloverTracer.reset()
        committedBuffer.clear()
        composingText = ""

        controller = InputSessionController(context = null, keySoundPlayer = null)
        val testIc = createTestInputConnection()
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        controller.startSession({ testIc }, info)
    }

    private fun createTestInputConnection(): InputConnection {
        return Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "setComposingText" -> {
                    val text = args[0] as CharSequence
                    composingText = text.toString()
                    true
                }
                "finishComposingText" -> {
                    if (composingText.isNotEmpty()) {
                        committedBuffer.append(composingText)
                        composingText = ""
                    }
                    true
                }
                "commitText" -> {
                    val text = args[0] as CharSequence
                    committedBuffer.append(text)
                    composingText = ""
                    true
                }
                "deleteSurroundingText" -> {
                    val before = args[0] as Int
                    if (before > 0 && committedBuffer.isNotEmpty()) {
                        val start = (committedBuffer.length - before).coerceAtLeast(0)
                        committedBuffer.delete(start, committedBuffer.length)
                    }
                    true
                }
                "getTextBeforeCursor" -> {
                    val n = args[0] as Int
                    val text = committedBuffer.toString() + composingText
                    text.takeLast(n)
                }
                "beginBatchEdit" -> true
                "endBatchEdit" -> true
                else -> null
            }
        } as InputConnection
    }

    @Test
    fun testTwoThumbRolloverNormalReleaseOrder() {
        // Find key 'T' (left thumb) and key 'O' (right thumb)
        val layout = controller.renderState.value.layout
        val keyT = layout.allKeys.first { it.type == KeyType.CHARACTER && (it.commitText == "t" || it.primaryLabel.equals("t", ignoreCase = true)) }
        val keyO = layout.allKeys.first { it.type == KeyType.CHARACTER && (it.commitText == "o" || it.primaryLabel.equals("o", ignoreCase = true)) }

        val surfW = layout.bounds.width
        val surfH = layout.bounds.height
        val t0 = 1000L

        // Pointer 1 (Left Thumb) touches down on 'T'
        controller.onTouchDown(
            x = keyT.touchBounds.centerX,
            y = keyT.touchBounds.centerY,
            width = surfW,
            height = surfH,
            density = 1.0f,
            pointerId = 0,
            motionEventDownTimeNs = t0 * 1_000_000L
        )
        // Verify Pointer 1 track owns 'T'
        assertEquals(keyT.id, controller.getPointerTrack(0).downKey?.id)
        assertEquals(keyT.touchBounds.centerX, controller.getPointerTrack(0).downX, 0.001f)

        // 30ms later: Pointer 2 (Right Thumb) touches down on 'O' while Pointer 1 is still down
        val t1 = t0 + 30L
        controller.onTouchDown(
            x = keyO.touchBounds.centerX,
            y = keyO.touchBounds.centerY,
            width = surfW,
            height = surfH,
            density = 1.0f,
            pointerId = 1,
            motionEventDownTimeNs = t1 * 1_000_000L
        )

        // Forensic proof: Pointer 1 track MUST NOT be corrupted by Pointer 2's coordinates or key
        assertEquals(keyT.id, controller.getPointerTrack(0).downKey?.id)
        assertEquals(keyT.touchBounds.centerX, controller.getPointerTrack(0).downX, 0.001f)
        assertEquals(keyO.id, controller.getPointerTrack(1).downKey?.id)
        assertEquals(keyO.touchBounds.centerX, controller.getPointerTrack(1).downX, 0.001f)

        // 20ms later: Pointer 1 lifts from 'T'
        val t2 = t1 + 20L
        controller.onTouchUp(
            x = keyT.touchBounds.centerX,
            y = keyT.touchBounds.centerY,
            density = 1.0f,
            pointerId = 0,
            motionEventUpTimeNs = t2 * 1_000_000L
        )

        // 't' should be committed/composed
        val textAfterT = committedBuffer.toString() + composingText
        assertTrue("Expected text to contain 't', was '$textAfterT'", textAfterT.contains("t"))

        // Forensic proof: Pointer 2 track MUST STILL BE ACTIVE and own 'O'
        assertTrue("Pointer 2 must still be active", controller.getPointerTrack(1).isActive)
        assertEquals(keyO.id, controller.getPointerTrack(1).downKey?.id)

        // 30ms later: Pointer 2 lifts from 'O'
        val t3 = t2 + 30L
        controller.onTouchUp(
            x = keyO.touchBounds.centerX,
            y = keyO.touchBounds.centerY,
            density = 1.0f,
            pointerId = 1,
            motionEventUpTimeNs = t3 * 1_000_000L
        )

        // Both 't' and 'o' must be committed in order "to"
        val finalText = committedBuffer.toString() + composingText
        assertEquals("to", finalText)
        assertFalse("Pointer 0 must be inactive", controller.getPointerTrack(0).isActive)
        assertFalse("Pointer 1 must be inactive", controller.getPointerTrack(1).isActive)
    }

    @Test
    fun testTwoThumbRolloverOutOfOrderRelease() {
        // Thumb 1 presses 'A', Thumb 2 presses 'B'. Thumb 2 releases FIRST, then Thumb 1 releases.
        val layout = controller.renderState.value.layout
        val keyA = layout.allKeys.first { it.type == KeyType.CHARACTER && (it.commitText == "a" || it.primaryLabel.equals("a", ignoreCase = true)) }
        val keyB = layout.allKeys.first { it.type == KeyType.CHARACTER && (it.commitText == "b" || it.primaryLabel.equals("b", ignoreCase = true)) }

        val surfW = layout.bounds.width
        val surfH = layout.bounds.height
        val t0 = 2000L

        // P1 down on A
        controller.onTouchDown(
            x = keyA.touchBounds.centerX,
            y = keyA.touchBounds.centerY,
            width = surfW,
            height = surfH,
            density = 1.0f,
            pointerId = 0,
            motionEventDownTimeNs = t0 * 1_000_000L
        )

        // P2 down on B while P1 held
        controller.onTouchDown(
            x = keyB.touchBounds.centerX,
            y = keyB.touchBounds.centerY,
            width = surfW,
            height = surfH,
            density = 1.0f,
            pointerId = 1,
            motionEventDownTimeNs = (t0 + 40L) * 1_000_000L
        )

        // P2 releases B FIRST
        controller.onTouchUp(
            x = keyB.touchBounds.centerX,
            y = keyB.touchBounds.centerY,
            density = 1.0f,
            pointerId = 1,
            motionEventUpTimeNs = (t0 + 70L) * 1_000_000L
        )

        val textAfterB = committedBuffer.toString() + composingText
        assertEquals("b", textAfterB)

        // P1 releases A SECOND
        controller.onTouchUp(
            x = keyA.touchBounds.centerX,
            y = keyA.touchBounds.centerY,
            density = 1.0f,
            pointerId = 0,
            motionEventUpTimeNs = (t0 + 100L) * 1_000_000L
        )

        val finalText = committedBuffer.toString() + composingText
        assertEquals("ba", finalText)
    }

    @Test
    fun testTwoHundredOverlappingTwoThumbPairs() {
        val layout = controller.renderState.value.layout
        val keyT = layout.allKeys.first { it.type == KeyType.CHARACTER && (it.commitText == "t" || it.primaryLabel.equals("t", ignoreCase = true)) }
        val keyO = layout.allKeys.first { it.type == KeyType.CHARACTER && (it.commitText == "o" || it.primaryLabel.equals("o", ignoreCase = true)) }

        val surfW = layout.bounds.width
        val surfH = layout.bounds.height
        var simTime = 10000L

        // Repeat 200 overlapping pairs of "to"
        for (i in 0 until 200) {
            // P1 down
            controller.onTouchDown(
                x = keyT.touchBounds.centerX,
                y = keyT.touchBounds.centerY,
                width = surfW,
                height = surfH,
                density = 1.0f,
                pointerId = 0,
                motionEventDownTimeNs = simTime * 1_000_000L
            )
            simTime += 25L

            // P2 down (overlapping)
            controller.onTouchDown(
                x = keyO.touchBounds.centerX,
                y = keyO.touchBounds.centerY,
                width = surfW,
                height = surfH,
                density = 1.0f,
                pointerId = 1,
                motionEventDownTimeNs = simTime * 1_000_000L
            )
            simTime += 20L

            // P1 up
            controller.onTouchUp(
                x = keyT.touchBounds.centerX,
                y = keyT.touchBounds.centerY,
                density = 1.0f,
                pointerId = 0,
                motionEventUpTimeNs = simTime * 1_000_000L
            )
            simTime += 25L

            // P2 up
            controller.onTouchUp(
                x = keyO.touchBounds.centerX,
                y = keyO.touchBounds.centerY,
                density = 1.0f,
                pointerId = 1,
                motionEventUpTimeNs = simTime * 1_000_000L
            )
            simTime += 40L
        }

        val totalText = committedBuffer.toString() + composingText
        // Each pair produces "to" (2 characters), so 200 pairs MUST produce exactly 400 characters!
        assertEquals("Total length must be exactly 400 characters (200 pairs with 0 lost taps)", 400, totalText.length)
        val expected = "to".repeat(200)
        assertEquals("Output must be exactly 200 repetitions of 'to'", expected, totalText)

        // Forensic Zero-Defect Assertions
        assertEquals("Lost taps count must be 0", 0L, com.aeris.ime.observation.TwoThumbRolloverTracer.lostTapsCount.get())
        assertEquals("Duplicate commits count must be 0", 0L, com.aeris.ime.observation.TwoThumbRolloverTracer.duplicateCommitsCount.get())
        assertEquals("Cross pointer collisions count must be 0", 0L, com.aeris.ime.observation.TwoThumbRolloverTracer.crossPointerCollisionsCount.get())
        assertEquals("Stuck pointers count must be 0", 0L, com.aeris.ime.observation.TwoThumbRolloverTracer.stuckPointersCount.get())
        assertEquals("False swipe count must be 0", 0L, com.aeris.ime.observation.TwoThumbRolloverTracer.falseSwipeCount.get())
        assertEquals("Normal rollover pair count must be 200", 200L, com.aeris.ime.observation.TwoThumbRolloverTracer.normalRolloverCount.get())
    }
}
