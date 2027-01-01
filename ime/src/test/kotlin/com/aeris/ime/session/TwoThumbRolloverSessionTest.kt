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
import org.junit.After
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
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

    private val dispatcher = StandardTestDispatcher()
    private val sessionScope = CoroutineScope(dispatcher)

    @After
    fun tearDown() {
        controller.finishSession()
        sessionScope.cancel()
    }

    private val committedBuffer = StringBuilder()
    private var composingText = ""
    private lateinit var controller: InputSessionController

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        com.aeris.ime.observation.TwoThumbRolloverTracer.reset()
        committedBuffer.clear()
        composingText = ""

        controller = InputSessionController(context = null, coroutineScope = sessionScope, mainDispatcher = dispatcher)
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
                // This editor appends at the end and has no selection range.
                // Return its actual caret independently of any capped text read.
                "getExtractedText" -> android.view.inputmethod.ExtractedText().apply {
                    partialStartOffset = -1
                    startOffset = 0
                    selectionStart = committedBuffer.length + composingText.length
                    selectionEnd = selectionStart
                    text = committedBuffer.toString() + composingText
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
        assertEquals("Second tap must wait for the first contact", "", textAfterB)
        assertFalse(controller.getPointerTrack(1).isActive)

        // P1 releases A SECOND
        controller.onTouchUp(
            x = keyA.touchBounds.centerX,
            y = keyA.touchBounds.centerY,
            density = 1.0f,
            pointerId = 0,
            motionEventUpTimeNs = (t0 + 100L) * 1_000_000L
        )

        val finalText = committedBuffer.toString() + composingText
        assertEquals("ab", finalText)
    }

    private fun down(label: String, slot: Int) {
        val layout = controller.renderState.value.layout
        val key = layout.allKeys.first { it.id.value == label || it.primaryLabel.equals(label, true) }
        controller.onTouchDown(
            key.touchBounds.centerX, key.touchBounds.centerY, layout.bounds.width, layout.bounds.height,
            pointerId = slot, motionEventDownTimeNs = 1_000_000L * (10 + slot)
        )
    }

    private fun up(slot: Int) {
        val track = controller.getPointerTrack(slot)
        controller.onTouchUp(track.downX, track.downY, pointerId = slot)
    }

    private fun releaseAt(slot: Int, ms: Long) {
        val track = controller.getPointerTrack(slot)
        controller.onTouchUp(track.downX, track.downY, motionEventUpTimeNs = ms * 1_000_000L, pointerId = slot)
    }

    @Test
    fun symbolSwitchCannotDiscardAnAcceptedLetter() {
        down("a", 0)
        down("b", 1); up(1)
        down("key_symbol_switch", 1); up(1)
        up(0)
        assertEquals("ab", output())
        assertTrue(controller.renderState.value.layerType.isSymbols)
    }

    @Test
    fun cancelEarlierThumbStillDeliversQueuedLetterBeforeSymbols() {
        down("a", 0)
        down("b", 1); up(1)
        down("key_symbol_switch", 1); up(1)
        controller.onTouchCancel(0)
        assertEquals("b", output())
        assertTrue(controller.renderState.value.layerType.isSymbols)
    }

    @Test
    fun letterAcceptedWhileSymbolSwitchWaitsKeepsItsOriginalKey() {
        down("a", 0)
        down("key_symbol_switch", 1); up(1)
        down("c", 1); up(1)
        up(0)
        assertEquals("ac", output())
    }

    @Test
    fun queuedSpacesUsePhysicalReleaseTimesAndPreserveEarlierLetter() {
        down("a", 0)
        down("key_space", 1)
        releaseAt(1, 1000)
        down("key_space", 1)
        releaseAt(1, 1100)
        assertEquals("", output())
        releaseAt(0, 1110)
        assertEquals("a. ", output())
    }

    @Test
    fun queuedSpacesOutsideShortcutWindowStaySeparate() {
        down("a", 0)
        down("key_space", 1)
        releaseAt(1, 1000)
        down("key_space", 1)
        releaseAt(1, 1451)
        releaseAt(0, 1470)
        assertEquals("a  ", output())
    }

    @Test
    fun toolInsertDisarmsPeriodAndBackspaceEditsInsertedText() {
        down("key_space", 0)
        releaseAt(0, 1000)
        controller.commitClipboardText("ok")
        down("key_space", 0)
        releaseAt(0, 1100)
        assertEquals(" ok ", output())
        controller.executeCanonicalBackspace()
        assertEquals(" ok", output())
    }

    @Test
    fun sameModeNewEditorClosesTools() {
        controller.openToolPanel(com.aeris.core.model.render.ActiveToolPanel.MORE)
        controller.startSession({ createTestInputConnection() }, EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        assertEquals(com.aeris.core.model.render.ActiveToolPanel.NONE, controller.renderState.value.activeToolPanel)
    }

    @Test
    fun queuedSwitchWaitsForLaterHeldLetter() {
        down("a", 0)
        down("key_symbol_switch", 1); up(1)
        down("c", 1)
        up(0)
        assertEquals("a", output())
        up(1)
        assertEquals("ac", output())
        assertTrue(controller.renderState.value.layerType.isSymbols)
    }

    @Test
    fun alternateSymbolsWaitForPressedDigit() {
        down("key_symbol_switch", 0); up(0)
        val symbols = controller.renderState.value.layout.allKeys.filter { it.type == KeyType.CHARACTER }
        val first = symbols.first()
        val second = symbols.last()
        down(first.id.value, 0)
        down("key_alt_symbol_switch", 1); up(1)
        down(second.id.value, 1)
        up(0)
        up(1)
        assertEquals((first.commitText ?: first.primaryLabel) + (second.commitText ?: second.primaryLabel), output())
        assertEquals(com.aeris.core.model.session.LayerType.SYMBOLS_2, controller.renderState.value.layerType)
    }

    @Test
    fun queuedSwitchDrainsOnLaterPointerCancel() {
        down("a", 0)
        down("key_symbol_switch", 1); up(1)
        down("c", 1)
        up(0)
        controller.onTouchCancel(1)
        assertEquals("a", output())
        assertTrue(controller.renderState.value.layerType.isSymbols)
    }

    @Test
    fun reversedReleaseConsumesOneShotShiftOnce() {
        down("key_shift", 0); up(0)
        down("a", 0)
        down("b", 1); up(1)
        up(0)
        assertEquals("Ab", output())
    }

    @Test
    fun restoredHoldTimeAppliesBeforeAnyFurtherSettingsChange() {
        RuntimeKeyboardConfigStore.setLongPressDuration(700f)
        val restored = InputSessionController(null, sessionScope, dispatcher)
        try {
            assertEquals(700L, restored.gestureEngine.longPressTimeoutMs)
        } finally {
            restored.stopObservingSettings()
            RuntimeKeyboardConfigStore.resetToDefaults()
        }
    }

    @Test
    fun toolInsertTracksActualEndOfFinalizedWord() {
        controller.switchToLanguage("hi-IN")
        controller.startSession({ createTestInputConnection() }, EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 0
            initialSelEnd = 0
        })
        down("k", 0); up(0)
        assertTrue(controller.rawLatinInput.isNotEmpty())
        controller.commitEmoji("🙂")
        assertEquals("", controller.rawLatinInput)
        assertTrue(output().endsWith("🙂"))
        val cursor = InputSessionController::class.java.getDeclaredField("expectedCursorPosition")
        cursor.isAccessible = true
        assertEquals(output().length, cursor.getInt(controller))
    }

    @Test
    fun movingCursorBetweenSpacesDisarmsPeriodReplacement() {
        controller.startSession({ createTestInputConnection() }, EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 0
            initialSelEnd = 0
        })
        down("x", 0); up(0)
        down("key_space", 0); releaseAt(0, 1000)
        controller.onUpdateSelection(2, 2, 1, 1)
        // The fake connection models just the text before the new caret.
        committedBuffer.setLength(1)
        down("key_space", 0); releaseAt(0, 1100)
        assertEquals("x ", output())
    }

    @Test
    fun externalSelectionDiscardsWaitingDeleteAndItsBlocker() {
        committedBuffer.append("xyz")
        controller.startSession({ createTestInputConnection() }, EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 3
            initialSelEnd = 3
        })
        down("a", 0)
        down("key_backspace", 1); up(1)
        controller.onUpdateSelection(3, 3, 0, 2)
        controller.onTouchCancel(0)
        assertEquals("xyz", output())
        down("k", 0); up(0)
        assertEquals("xyzk", output())
    }

    @Test
    fun externalCursorJumpCancelsQueuedLetters() {
        committedBuffer.append("xy")
        controller.startSession({ createTestInputConnection() }, EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 2
            initialSelEnd = 2
        })
        down("a", 0)
        down("b", 1); up(1)
        controller.onUpdateSelection(2, 2, 1, 1)
        up(0)
        assertEquals("xy", output())
    }

    @Test
    fun editorEchoPreservesWaitingLetters() {
        controller.startSession({ createTestInputConnection() }, EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 0
            initialSelEnd = 0
        })
        down("x", 0); up(0)
        down("a", 0)
        down("b", 1); up(1)
        controller.onUpdateSelection(0, 0, 1, 1)
        up(0)
        assertEquals("xab", output())
    }

    @Test
    fun queuedAlphabeticLetterKeepsTransliterationAfterSwitch() {
        controller.switchToLanguage("hi-IN")
        controller.startSession({ createTestInputConnection() }, EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
        })
        down("k", 0)
        down("key_symbol_switch", 1); up(1)
        down("a", 1); up(1)
        up(0)
        assertTrue(controller.renderState.value.layerType.isSymbols)
        assertEquals("ka", controller.rawLatinInput)
    }

    @Test
    fun delayedEditorEchoKeepsEarlierAndWaitingLetters() {
        controller.startSession({ createTestInputConnection() }, EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 0
            initialSelEnd = 0
        })
        down("x", 0); up(0)
        down("y", 0); up(0)
        down("a", 0)
        down("b", 1); up(1)
        controller.onUpdateSelection(0, 0, 1, 1)
        controller.onUpdateSelection(1, 1, 2, 2)
        up(0)
        assertEquals("xyab", output())
    }

    @Test
    fun coalescedEchoDoesNotMaskARealMoveToAnOldPosition() {
        controller.startSession({ createTestInputConnection() }, EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 0
            initialSelEnd = 0
        })
        down("x", 0); up(0)
        down("y", 0); up(0)
        controller.onUpdateSelection(0, 0, 2, 2)
        down("a", 0)
        down("b", 1); up(1)
        controller.onUpdateSelection(2, 2, 1, 1)
        up(0)
        assertEquals("xy", output())
    }

    @Test
    fun stoppingStudyBeforeReleaseDoesNotInsertThePromptedKey() {
        val directory = java.nio.file.Files.createTempDirectory("aeris-study-stop").toFile()
        try {
            controller.finishSession()
            controller.stopObservingSettings()
            val study = HumanTargetTapBenchmarkManager(
                directory, "fixture", com.aeris.engine.touch.TouchTargetEngine()
            )
            controller = InputSessionController(
                coroutineScope = sessionScope, mainDispatcher = dispatcher, studyManager = study
            )
            controller.startSession({ createTestInputConnection() }, EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT
            })
            assertTrue(controller.startExteriorEdgeBenchmark())
            down("q", 0)
            controller.stopHumanBenchmark()
            up(0)
            assertEquals("", output())
            down("a", 0); up(0)
            assertEquals("a", output())
        } finally {
            directory.delete()
        }
    }

    private fun output() = committedBuffer.toString() + composingText

    @Test
    fun projectedThumbPadsKeepDownOrderAcrossSizesAndRollAngles() {
        // Synthetic stress fixtures only. No user measurements or age inference.
        // Slice a tilted 3D ellipsoid at the screen. Distances in mm, then convert
        // to the fixture's virtual dp. Width is not the contact diameter.
        val layout = controller.renderState.value.layout
        val expected = StringBuilder()
        val dpPerMm = 160.0 / 25.4
        val sizes = List(24) { 16.0 + 9.0 * it / 23 } + List(8) { 12.0 + 5.0 * it / 7 }
        val pairs = listOf("qp", "wo", "al", "sk", "dj", "fn", "vm")
        sizes.forEachIndexed { index, width ->
            val pitch = Math.toRadians(20.0 + index % 6 * 5.0)
            val a = width * (0.64 + index % 4 * 0.025)
            val b = width / 2
            val c = width * 0.40
            val s = kotlin.math.sin(pitch)
            val t = kotlin.math.cos(pitch)
            val height = kotlin.math.sqrt(a * a * s * s + c * c * t * t)
            val depth = height - width * (0.035 + index % 3 * 0.012)
            val section = kotlin.math.sqrt(1 - depth * depth / (height * height))
            val along = 2 * a * c / height * section * dpPerMm
            val across = 2 * b * section * dpPerMm
            val pair = pairs[index % pairs.size]
            val start = 1000L + index * 180L
            for (slot in 0..1) {
                val key = layout.allKeys.first { it.primaryLabel.equals(pair[slot].toString(), true) }
                val yaw = Math.toRadians((if (slot == 0) 1 else -1) * (28.0 + index % 5 * 6))
                val offset = (a * a - c * c) * s * t * depth / (height * height)
                // The aim compensates for most of the projected pad displacement.
                val bias = 0.30 * offset * dpPerMm
                val x = key.touchBounds.centerX + (bias * kotlin.math.sin(yaw)).toFloat()
                val y = key.touchBounds.centerY - (bias * kotlin.math.cos(yaw)).toFloat()
                controller.onTouchDown(x, y, layout.bounds.width, layout.bounds.height,
                    pointerId = slot, touchMajorPx = along.toFloat(), touchMinorPx = across.toFloat(),
                    orientationRad = yaw.toFloat(), pressure = 0.45f + index % 3 * 0.1f,
                    motionEventDownTimeNs = (start + slot * 24L) * 1_000_000L)
                assertEquals(key.id, controller.getPointerTrack(slot).downKey?.id)
                controller.onTouchMove(x + (if (slot == 0) 1f else -1f), y + 0.8f, pointerId = slot)
            }
            releaseAt(1, start + 47 + index % 9)
            releaseAt(0, start + 70 + index % 12)
            expected.append(pair)
            assertEquals("Profile $index", expected.toString(), output())
        }
    }

    @Test
    fun shortWordBetweenSpacesIsNotADoubleSpace() {
        down("a", 0); up(0)
        down("key_space", 0); releaseAt(0, 1000)
        down("t", 0); up(0)
        down("o", 0); up(0)
        down("key_space", 0); releaseAt(0, 1100)
        assertEquals("a to ", output())
    }

    @Test
    fun spaceBeforeLetterKeepsItsPlaceWhenLetterLiftsFirst() {
        down("a", 0); up(0)
        down("key_space", 0)
        down("b", 1); up(1)
        up(0)
        assertEquals("a b", output())
    }

    @Test
    fun quickDeleteActsAtItsDownPositionInBothDirections() {
        down("q", 0); up(0)
        down("p", 0)
        down("key_backspace", 1); up(1)
        up(0)
        assertEquals("q", output())
        down("key_backspace", 0)
        down("z", 1); up(1)
        up(0)
        assertEquals("z", output())
    }

    @Test
    fun pendingSpaceStopsBlockingOnGlideOrCancel() {
        down("key_space", 0)
        down("a", 1); up(1)
        assertEquals("", output())
        val space = controller.getPointerTrack(0)
        controller.onTouchMove(space.downX + 50f, space.downY, pointerId = 0)
        assertEquals("a", output())
        up(0)
        down("key_space", 0)
        down("b", 1); up(1)
        controller.onTouchCancel(0)
        assertEquals("ab", output())
    }

    @Test
    fun repeatReleasesTheQueueWithoutAnExtraDeleteOnLift() {
        down("a", 0); up(0)
        down("key_backspace", 0)
        down("b", 1); up(1)
        assertEquals("a", output())
        dispatcher.scheduler.advanceTimeBy(BackspaceRepeatConstants.INITIAL_REPEAT_DELAY_MS + 1)
        assertEquals("b", output())
        up(0)
        assertEquals("b", output())
    }

    @Test
    fun adjacentLetterCanSuggestHelloWithoutMovingThePhysicalKey() {
        for (ch in "hell") {
            down(ch.toString(), 0)
            up(0)
        }
        val layout = controller.renderState.value.layout
        val p = layout.allKeys.first { it.primaryLabel.equals("p", true) }
        val o = layout.allKeys.first { it.primaryLabel.equals("o", true) }
        val x = p.visualBounds.centerX * 0.55f + o.visualBounds.centerX * 0.45f
        controller.onTouchDown(x, p.visualBounds.centerY, layout.bounds.width, layout.bounds.height)
        val track = controller.getPointerTrack(0)
        assertEquals(p.id, track.downKey?.id)
        val evidence = track.observation!!.evidence
        assertEquals(p.id, evidence.primaryKey.id)
        assertTrue(evidence.candidateKeys.any { it.key.id == o.id })
        up(0)
        assertEquals("hellp", output())
        val request = controller.compositionSession.getCurrentPredictionRequest()
        assertEquals(5, request.touchSequence.size)
        val result = kotlinx.coroutines.runBlocking { controller.predictionEngine.predict(request) }
        assertTrue(result.candidates.any { it.source == "spatial_touch" && it.commitText == "hello" })
        down("key_space", 0); up(0)
        assertEquals("hellp ", output())
    }

    @Test
    fun aNearTieRetainsTheOtherLetterAsAnAlternative() {
        for (ch in "tim") {
            down(ch.toString(), 0)
            up(0)
        }
        val layout = controller.renderState.value.layout
        val w = layout.allKeys.first { it.primaryLabel.equals("w", true) }
        val e = layout.allKeys.first { it.primaryLabel.equals("e", true) }
        val x = (w.visualBounds.centerX + e.visualBounds.centerX) / 2f - 0.005f
        controller.onTouchDown(x, w.visualBounds.centerY, layout.bounds.width, layout.bounds.height)
        val track = controller.getPointerTrack(0)
        assertEquals(w.id, track.downKey?.id)
        assertTrue(track.observation!!.evidence.candidateKeys.any { it.key.id == e.id && it.spatialCost < 0.01f })
        up(0)
        val request = controller.compositionSession.getCurrentPredictionRequest()
        val result = kotlinx.coroutines.runBlocking { controller.predictionEngine.predict(request) }
        assertTrue(result.candidates.any { it.commitText == "time" && it.source == "spatial_touch" })
        assertEquals("timw", output())
    }

    @Test
    fun missingRepeatedLetterIsAnOfferAndRequiresAcceptance() {
        for (ch in "helo") {
            down(ch.toString(), 0)
            up(0)
        }
        val request = controller.compositionSession.getCurrentPredictionRequest()
        val result = kotlinx.coroutines.runBlocking { controller.predictionEngine.predict(request) }
        assertEquals("helo", output())
        val suggestion = result.candidates.first { it.commitText == "hello" }
        controller.onSuggestionCandidateClicked(suggestion)
        assertEquals("hello ", output())
    }

    @Test
    fun repeatedLetterOffersStayBoundedToAlignedUnknownEnglishTokens() {
        val examples = mapOf(
            "helo" to "hello", "bok" to "book", "ned" to "need", "fel" to "feel",
            "slep" to "sleep", "wek" to "week", "realy" to "really", "swet" to "sweet"
        )
        for ((literal, target) in examples) {
            for (ch in literal) {
                down(ch.toString(), 0)
                up(0)
            }
            val request = controller.compositionSession.getCurrentPredictionRequest()
            fun offers(r: com.aeris.core.model.prediction.PredictionRequest) = kotlinx.coroutines.runBlocking {
                controller.predictionEngine.predict(r).candidates.filter { it.source == "repeated_letter" }
            }
            assertTrue(literal, offers(request).any { it.commitText == target })
            assertTrue(offers(request.copy(policy = request.policy.copy(correctionsAllowed = false))).isEmpty())
            assertTrue(offers(request.copy(policy = request.policy.copy(predictionsAllowed = false))).isEmpty())
            assertTrue(offers(request.copy(touchSequence = request.touchSequence.drop(1))).isEmpty())
            assertTrue(offers(request.copy(touchSequence = request.touchSequence.reversed())).isEmpty())
            down("key_space", 0)
            up(0)
        }
        assertEquals(examples.keys.joinToString(" ", postfix = " "), output())
    }

    @Test
    fun knownEnglishWordsDoNotTriggerRepeatedLetterRecovery() {
        // Each has a dictionary neighbour with a doubled letter (been, meet, Moore).
        for (word in listOf("ben", "met", "more")) {
            for (ch in word) {
                down(ch.toString(), 0)
                up(0)
            }
            val request = controller.compositionSession.getCurrentPredictionRequest()
            val result = kotlinx.coroutines.runBlocking { controller.predictionEngine.predict(request) }
            assertFalse(word, result.candidates.any { it.source == "repeated_letter" })
            down("key_space", 0)
            up(0)
        }
        assertEquals("ben met more ", output())
    }

    @Test
    fun evidenceAndTimingStayWithEachContact() {
        down("a", 0)
        down("b", 1)
        val first = controller.getPointerTrack(0)
        val second = controller.getPointerTrack(1)
        assertEquals(10_000_000L, first.downHardwareNs)
        assertEquals(0, first.observation!!.evidence.pointerId)
        assertEquals(1, second.observation!!.evidence.pointerId)
        assertEquals(0L, first.hapticNs) // no host view, hence no haptic request
        up(0)
        assertEquals(0, controller.latestTouchObservation!!.evidence.pointerId)
        assertEquals(11_000_000L, second.downHardwareNs)
        up(1)
        assertEquals(1, controller.latestTouchObservation!!.evidence.pointerId)
        assertEquals("ab", output())
    }

    @Test
    fun releasedSlotCanBeReusedBeforeFirstThumbLifts() {
        down("a", 0)
        repeat(2) { down("b", 1); up(1) }
        assertEquals("", output())
        up(0)
        assertEquals("abb", output())
    }

    @Test
    fun individualCancelUnblocksOnlyCompletedTaps() {
        down("a", 0)
        down("b", 1)
        up(1)
        controller.onTouchCancel(0)
        up(0)
        assertEquals("b", output())
    }

    @Test
    fun globalCancelAndSessionChangeDiscardWaitingTaps() {
        down("a", 0)
        down("b", 1)
        up(1)
        controller.onTouchCancel()
        up(0)
        down("c", 0)
        down("d", 1)
        up(1)
        controller.finishSession()
        controller.startSession({ createTestInputConnection() }, EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        up(0)
        down("e", 0)
        up(0)
        assertEquals("e", output())
    }

    @Test
    fun shiftAndTwoOverlappingLettersKeepTheSecondContact() {
        down("key_shift", 0)
        up(0)
        down("a", 0)
        down("b", 1)
        up(0)
        up(1)
        assertEquals("Ab", output())
    }

    @Test
    fun spaceGlideDoesNotInsertSpaceOrStealLetter() {
        down("key_space", 1)
        val track = controller.getPointerTrack(1)
        controller.onTouchMove(track.downX + 50f, track.downY, pointerId = 1)
        down("a", 0)
        up(0)
        up(1)
        assertEquals("a", output())
    }

    @Test
    fun longPressResolvesVariantBeforeWaitingTap() {
        down("a", 0)
        val first = controller.getPointerTrack(0)
        val variant = first.downKey!!.longPressVariants.first()
        down("b", 1)
        up(1)
        controller.onTimeTick(first.downTimeMs + 1500L, 0)
        up(0)
        assertEquals(variant + "b", output())
    }

    @Test
    fun secondThumbDoesNotStopADeleteHold() {
        down("key_backspace", 0)
        down("b", 1)
        up(1)
        dispatcher.scheduler.advanceTimeBy(650L)
        assertTrue(controller.hasRepeatedDuringCurrentHold)
        up(0)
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
