package com.aeris.ime.session

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.render.GestureVisualState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@OptIn(ExperimentalCoroutinesApi::class)
class BackspaceRepeatTest {

    private val committedBuffer = StringBuilder()
    private var composingText = ""
    private var deleteCount = 0

    private val fullText: String
        get() = committedBuffer.toString() + composingText

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        committedBuffer.clear()
        composingText = ""
        deleteCount = 0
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
                    composingText = ""
                    committedBuffer.append(text)
                    true
                }
                "deleteSurroundingText" -> {
                    val before = args[0] as Int
                    deleteCount++
                    val deleteLen = before.coerceAtMost(committedBuffer.length)
                    if (deleteLen > 0) {
                        committedBuffer.delete(committedBuffer.length - deleteLen, committedBuffer.length)
                    }
                    true
                }
                "getTextBeforeCursor" -> {
                    val n = args[0] as Int
                    val current = fullText
                    val start = (current.length - n).coerceAtLeast(0)
                    current.substring(start)
                }
                "beginBatchEdit", "endBatchEdit" -> true
                else -> null
            }
        } as InputConnection
    }

    private fun createEditorInfo(
        inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL
    ): EditorInfo {
        return EditorInfo().apply {
            this.inputType = inputType
            this.initialSelStart = fullText.length
            this.initialSelEnd = fullText.length
        }
    }

    private fun createTestController(testScope: TestScope, testDispatcher: CoroutineDispatcher): InputSessionController {
        val controller = InputSessionController(
            context = null,
            coroutineScope = testScope,
            mainDispatcher = testDispatcher
        )
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        return controller
    }

    @Test
    fun testShortTapDeletesExactlyOnce() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        committedBuffer.append("hello")
        assertEquals("hello", committedBuffer.toString())

        // Backspace key touch bounds in default layout:
        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        // Quick tap: DOWN at t=0, UP at t=80ms (< 400ms)
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)
        testScope.advanceTimeBy(80)

        // Before release, repeat has not triggered
        assertFalse(controller.hasRepeatedDuringCurrentHold)
        assertEquals(0, controller.completedRepeatCount)

        controller.onTouchUp(x = cx, y = cy, density = 1.0f)
        testScope.advanceTimeBy(10)

        // Exactly one deletion on release
        assertEquals("hell", committedBuffer.toString())
        assertEquals(1, deleteCount)
    }

    @Test
    fun testHoldBelowThresholdDoesNotRepeat() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("abcde")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)

        // Advance to 250ms (well below 400ms initial threshold)
        testScope.advanceTimeBy(250)
        assertFalse(controller.hasRepeatedDuringCurrentHold)
        assertEquals(0, controller.completedRepeatCount)
        assertEquals("abcde", committedBuffer.toString())

        // Release at 250ms
        controller.onTouchUp(x = cx, y = cy, density = 1.0f)
        testScope.advanceTimeBy(10)

        // Single tap delete occurs on release
        assertEquals("abcd", committedBuffer.toString())
        assertEquals(1, deleteCount)
    }

    @Test
    fun testHoldPastThresholdStartsRepeating() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("abcdefgh")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)

        // Advance past 400ms threshold (405ms -> 1st repeated tick executes)
        testScope.advanceTimeBy(405)
        assertTrue(controller.hasRepeatedDuringCurrentHold)
        assertEquals(1, controller.completedRepeatCount)
        assertEquals("abcdefg", committedBuffer.toString())

        // Advance 100ms (repeat 1 -> interval 100ms -> 2nd tick at ~505ms)
        testScope.advanceTimeBy(105)
        assertEquals(2, controller.completedRepeatCount)
        assertEquals("abcdef", committedBuffer.toString())

        // Release stops repeat
        controller.onTouchUp(x = cx, y = cy, density = 1.0f)
        testScope.advanceTimeBy(500)

        // No trailing extra deletion on release or after
        assertEquals("abcdef", committedBuffer.toString())
        assertEquals(2, deleteCount)
    }

    @Test
    fun testRepeatRateAcceleratesAndCapsAtMinimumInterval() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("0123456789ABCDEF")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)

        // Initial delay 400ms: repeat 1
        testScope.advanceTimeBy(401)
        assertEquals(1, controller.completedRepeatCount)

        // Repeats 2, 3, 4 (delay: 100ms each)
        testScope.advanceTimeBy(101)
        assertEquals(2, controller.completedRepeatCount)
        testScope.advanceTimeBy(101)
        assertEquals(3, controller.completedRepeatCount)
        testScope.advanceTimeBy(101)
        assertEquals(4, controller.completedRepeatCount)

        // Repeat 5 (delay after 4: 100ms -> repeat 5 executes)
        testScope.advanceTimeBy(101)
        assertEquals(5, controller.completedRepeatCount)

        // Repeats 6, 7, 8 (delay after 5..7: 75ms each)
        testScope.advanceTimeBy(76)
        assertEquals(6, controller.completedRepeatCount)
        testScope.advanceTimeBy(76)
        assertEquals(7, controller.completedRepeatCount)
        testScope.advanceTimeBy(76)
        assertEquals(8, controller.completedRepeatCount)

        // Repeat 9 (delay after 8: 75ms -> repeat 9 executes)
        testScope.advanceTimeBy(76)
        assertEquals(9, controller.completedRepeatCount)

        // Sustained hold: repeat 10+ (delay after 9+: 50ms each, capped at MIN_REPEAT_INTERVAL)
        testScope.advanceTimeBy(51)
        assertEquals(10, controller.completedRepeatCount)

        controller.onTouchUp(x = cx, y = cy, density = 1.0f)
    }

    @Test
    fun testRepeatBoundaryIntervalsAreExact() {
        assertEquals(100L, BackspaceRepeatConstants.intervalAfterRepeat(1))
        assertEquals(100L, BackspaceRepeatConstants.intervalAfterRepeat(4))
        assertEquals(75L, BackspaceRepeatConstants.intervalAfterRepeat(5))
        assertEquals(75L, BackspaceRepeatConstants.intervalAfterRepeat(8))
        assertEquals(50L, BackspaceRepeatConstants.intervalAfterRepeat(9))
        assertEquals(50L, BackspaceRepeatConstants.intervalAfterRepeat(10))
        assertEquals(50L, BackspaceRepeatConstants.intervalAfterRepeat(100))
    }

    @Test
    fun testReleaseImmediatelyStopsRepeat() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("testingrepeat")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)

        // Wait to trigger 2 repeats (400ms + 100ms = 500ms)
        testScope.advanceTimeBy(510)
        assertEquals(2, controller.completedRepeatCount)
        val textAtRelease = committedBuffer.toString()

        // Release immediately
        controller.onTouchUp(x = cx, y = cy, density = 1.0f)

        // Advance 2 full seconds
        testScope.advanceTimeBy(2000)

        // Buffer must not change at all after release
        assertEquals(textAtRelease, committedBuffer.toString())
        assertEquals(2, deleteCount)
    }

    @Test
    fun testACTION_CANCELStopsRepeat() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("canceltest")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)

        testScope.advanceTimeBy(410)
        assertEquals(1, controller.completedRepeatCount)

        // Cancel gesture
        controller.onTouchCancel()
        assertFalse(controller.hasRepeatedDuringCurrentHold)

        // Advance further
        testScope.advanceTimeBy(2000)
        assertEquals("canceltes", committedBuffer.toString())
        assertEquals(1, deleteCount)
    }

    @Test
    fun testNoDeletionAfterPointerRelease() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("xyz")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)
        testScope.advanceTimeBy(410) // 1 deletion
        assertEquals(1, deleteCount)

        controller.onTouchUp(x = cx, y = cy, density = 1.0f)
        // Zero additional deletion on UP
        assertEquals(1, deleteCount)

        // Zero additional deletion after UP
        testScope.advanceTimeBy(1000)
        assertEquals(1, deleteCount)
    }

    @Test
    fun testOnlyOneRepeatJobExists() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("multi")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)
        // Subsequent down without up must cancel previous and retain exactly one job
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)

        testScope.advanceTimeBy(410)
        assertEquals(1, controller.completedRepeatCount)
        assertEquals("mult", committedBuffer.toString())

        controller.onTouchUp(x = cx, y = cy, density = 1.0f)
    }

    @Test
    fun testSwipeDeleteCancelsRepeatAndOwnsGesture() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("word1 word2 ")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)

        // Drag left by 25dp (deltaX = -25dp <= -20dp threshold)
        controller.onTouchMove(x = cx - 25f, y = cy, density = 1.0f)

        assertTrue(controller.hasTransferredToSwipeDelete)
        assertEquals(GestureVisualState.DeleteSwipe(1, isArmed = true), controller.renderState.value.activeGestureVisualState)

        // Hold stationary after swipe gesture started past 400ms: repeat MUST NOT trigger
        testScope.advanceTimeBy(1000)
        assertEquals(0, controller.completedRepeatCount)
        assertFalse(controller.hasRepeatedDuringCurrentHold)

        // Release commits swipe word deletion
        controller.onTouchUp(x = cx - 25f, y = cy, density = 1.0f)
    }

    @Test
    fun testSwipeBefore400msDoesNotCauseTrailingTapDelete() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("apple banana ")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)
        testScope.advanceTimeBy(100)

        // Swipe left
        controller.onTouchMove(x = cx - 30f, y = cy, density = 1.0f)
        assertTrue(controller.hasTransferredToSwipeDelete)

        // Release at 200ms
        testScope.advanceTimeBy(100)
        controller.onTouchUp(x = cx - 30f, y = cy, density = 1.0f)

        // Normal tap delete is suppressed because swipe owned the gesture
        assertFalse(controller.hasRepeatedDuringCurrentHold)
    }

    @Test
    fun testSwipeAfterRepeatStartedDoesNotCauseTrailingTapDelete() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("first second ")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)

        // Repeat starts at 400ms (1 char deleted)
        testScope.advanceTimeBy(410)
        assertEquals(1, controller.completedRepeatCount)

        // User now slides left to swipe delete
        controller.onTouchMove(x = cx - 30f, y = cy, density = 1.0f)
        assertTrue(controller.hasTransferredToSwipeDelete)

        // Release commits swipe delete, zero additional tap deletion
        controller.onTouchUp(x = cx - 30f, y = cy, density = 1.0f)
        testScope.advanceTimeBy(500)
        assertEquals(1, controller.completedRepeatCount)
    }

    @Test
    fun testNormalUpThenFinallyCancelIsIdempotent() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("hello")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)
        testScope.advanceTimeBy(50)
        controller.onTouchUp(x = cx, y = cy, density = 1.0f)
        assertEquals("hell", committedBuffer.toString())

        // Finally block calls onTouchCancel() afterwards
        controller.onTouchCancel()
        assertEquals("hell", committedBuffer.toString())
        assertFalse(controller.hasRepeatedDuringCurrentHold)
    }

    @Test
    fun testNoConcurrentCanonicalBackspaceExecution() {
        val controller = InputSessionController(context = null)
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        committedBuffer.append("A".repeat(500))

        val latch = CountDownLatch(10)
        val errors = mutableListOf<Throwable>()

        for (i in 0 until 10) {
            thread {
                try {
                    repeat(20) {
                        controller.executeCanonicalBackspace()
                    }
                } catch (t: Throwable) {
                    synchronized(errors) { errors.add(t) }
                } finally {
                    latch.countDown()
                }
            }
        }

        assertTrue(latch.await(5, TimeUnit.SECONDS))
        assertTrue(errors.isEmpty())
        assertEquals(300, committedBuffer.length)
        assertEquals(200, deleteCount)
    }

    @Test
    fun testGraphemeClusterIsDeletedThroughCanonicalBackspacePath() {
        val controller = InputSessionController(context = null)
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // 1. Supplementary code point emoji 😀 (U+1F600, 2 UTF-16 code units: \uD83D\uDE00)
        committedBuffer.clear()
        committedBuffer.append("hi😀")
        assertEquals(4, committedBuffer.length) // 'h', 'i', \uD83D, \uDE00

        // Canonical backspace deletes entire surrogate pair atomically
        controller.executeCanonicalBackspace()
        assertEquals("hi", committedBuffer.toString())
        assertEquals(2, committedBuffer.length)

        // 2. Extended grapheme cluster with modifier: 👍🏽 (\uD83D\uDC4D\uD83C\uDFFD, 4 code units)
        committedBuffer.clear()
        committedBuffer.append("a👍🏽")
        assertEquals(5, committedBuffer.length)

        // InputConnectionAdapter checks 2-char surrogate pair:
        // First delete removes the skin tone modifier (\uD83C\uDFFD), leaving base thumbs-up 👍
        controller.executeCanonicalBackspace()
        assertEquals("a👍", committedBuffer.toString())

        // Second delete removes the base emoji 👍 (\uD83D\uDC4D), leaving "a"
        controller.executeCanonicalBackspace()
        assertEquals("a", committedBuffer.toString())
    }

    @Test
    fun testRomanCompositionBackspaceRemainsCorrect() {
        val controller = InputSessionController(context = null)
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        controller.switchToLanguage("hi-IN")

        // Simulate typing Roman transliteration: "nam"
        controller.transliterationEngine.onCharacterInput('n')
        controller.transliterationEngine.onCharacterInput('a')
        controller.transliterationEngine.onCharacterInput('m')
        assertTrue(controller.transliterationEngine.isComposing)
        assertEquals("nam", controller.rawLatinInput)

        // Backspace should pop last Roman char 'm' -> "na"
        controller.executeCanonicalBackspace()
        assertTrue(controller.transliterationEngine.isComposing)
        assertEquals("na", controller.rawLatinInput)

        // Another backspace -> "n"
        controller.executeCanonicalBackspace()
        assertTrue(controller.transliterationEngine.isComposing)
        assertEquals("n", controller.rawLatinInput)

        // Third backspace -> empty / not composing
        controller.executeCanonicalBackspace()
        assertFalse(controller.transliterationEngine.isComposing)
        assertEquals("", controller.rawLatinInput)
    }

    @Test
    fun testSecureEditorBehaviorUnchanged() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = InputSessionController(context = null, coroutineScope = testScope, mainDispatcher = testDispatcher)
        val secureInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        controller.startSession({ createTestInputConnection() }, secureInfo)

        val layout = controller.renderState.value.layout
        val bsKey = layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("secret123")
        controller.onTouchDown(x = cx, y = cy, width = layout.bounds.width, height = layout.bounds.height, density = 1.0f)
        testScope.advanceTimeBy(410) // repeat 1
        assertEquals("secret12", committedBuffer.toString())

        controller.onTouchUp(x = cx, y = cy, density = 1.0f)
        testScope.advanceTimeBy(50)
        assertEquals("secret12", committedBuffer.toString())
    }

    @Test
    fun testNumericEditorBehaviorUnchanged() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = InputSessionController(context = null, coroutineScope = testScope, mainDispatcher = testDispatcher)
        val numericInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        controller.startSession({ createTestInputConnection() }, numericInfo)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("987654")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)
        testScope.advanceTimeBy(410) // repeat 1
        assertEquals("98765", committedBuffer.toString())

        controller.onTouchUp(x = cx, y = cy, density = 1.0f)
        testScope.advanceTimeBy(50)
        assertEquals("98765", committedBuffer.toString())
    }

    @Test
    fun testEmptyEditorHoldIsSafe() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        // Buffer is empty
        committedBuffer.clear()
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)

        // Hold for 2 seconds on empty buffer: must not crash or throw
        testScope.advanceTimeBy(2000)
        assertTrue(controller.hasRepeatedDuringCurrentHold)
        assertTrue(controller.completedRepeatCount > 10)

        controller.onTouchUp(x = cx, y = cy, density = 1.0f)
        assertEquals("", committedBuffer.toString())
    }

    @Test
    fun testLanguageSwitchCancelsActiveRepeat() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val controller = createTestController(testScope, testDispatcher)

        val bsKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY

        committedBuffer.append("switching")
        controller.onTouchDown(x = cx, y = cy, width = controller.renderState.value.layout.bounds.width, height = controller.renderState.value.layout.bounds.height, density = 1.0f)
        testScope.advanceTimeBy(200)

        // Language switch occurs mid-hold
        controller.switchToLanguage("hi-IN")
        assertFalse(controller.hasRepeatedDuringCurrentHold)

        // Further time advancement produces zero deletions
        testScope.advanceTimeBy(2000)
        assertEquals(0, controller.completedRepeatCount)
    }
}
