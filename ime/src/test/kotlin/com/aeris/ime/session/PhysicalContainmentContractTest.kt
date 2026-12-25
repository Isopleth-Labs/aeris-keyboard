package com.aeris.ime.session

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.layout.CompiledRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

class PhysicalContainmentContractTest {

    private val committedBuffer = StringBuilder()
    private var composingText = ""
    private lateinit var controller: InputSessionController

    // 4-row realistic test layout modeling QWERTY geometry with insets and gutters
    private val testLayout = CompiledLayout(
        id = "containment_test_layout",
        name = "Containment Test Layout",
        localeTag = "en-US",
        bounds = AerisRect(0f, 0f, 1000f, 400f),
        rows = listOf(
            // Row 0: Q (10..495), W (505..990) -> top=0, bottom=100
            CompiledRow(
                rowId = "r0",
                bounds = AerisRect(0f, 0f, 1000f, 100f),
                keys = listOf(
                    CompiledKey(
                        id = KeyId("k_q"),
                        primaryLabel = "Q",
                        commitText = "q",
                        visualBounds = AerisRect(10f, 5f, 495f, 95f),
                        touchBounds = AerisRect(0f, 0f, 500f, 100f)
                    ),
                    CompiledKey(
                        id = KeyId("k_w"),
                        primaryLabel = "W",
                        commitText = "w",
                        visualBounds = AerisRect(505f, 5f, 990f, 95f),
                        touchBounds = AerisRect(500f, 0f, 1000f, 100f)
                    )
                )
            ),
            // Row 1: A (55..495), S (505..945) with 50px blank insets -> top=100, bottom=200
            CompiledRow(
                rowId = "r1",
                bounds = AerisRect(0f, 100f, 1000f, 200f),
                keys = listOf(
                    CompiledKey(
                        id = KeyId("k_a"),
                        primaryLabel = "A",
                        commitText = "a",
                        visualBounds = AerisRect(55f, 105f, 495f, 195f),
                        touchBounds = AerisRect(50f, 100f, 500f, 200f)
                    ),
                    CompiledKey(
                        id = KeyId("k_s"),
                        primaryLabel = "S",
                        commitText = "s",
                        visualBounds = AerisRect(505f, 105f, 945f, 195f),
                        touchBounds = AerisRect(500f, 100f, 950f, 200f)
                    )
                )
            ),
            // Row 2: Shift, Z, Backspace -> top=200, bottom=300
            CompiledRow(
                rowId = "r2",
                bounds = AerisRect(0f, 200f, 1000f, 300f),
                keys = listOf(
                    CompiledKey(
                        id = KeyId("k_shift"),
                        primaryLabel = "Shift",
                        visualBounds = AerisRect(10f, 205f, 190f, 295f),
                        touchBounds = AerisRect(0f, 200f, 200f, 300f),
                        isModifier = true
                    ),
                    CompiledKey(
                        id = KeyId("k_z"),
                        primaryLabel = "Z",
                        commitText = "z",
                        visualBounds = AerisRect(205f, 205f, 795f, 295f),
                        touchBounds = AerisRect(200f, 200f, 800f, 300f)
                    ),
                    CompiledKey(
                        id = KeyId("k_backspace"),
                        primaryLabel = "Backspace",
                        type = KeyType.BACKSPACE,
                        visualBounds = AerisRect(805f, 205f, 990f, 295f),
                        touchBounds = AerisRect(800f, 200f, 1000f, 300f),
                        isModifier = true
                    )
                )
            ),
            // Row 3: ?123, Comma, Space, Period, Enter -> top=300, bottom=400
            CompiledRow(
                rowId = "r3",
                bounds = AerisRect(0f, 300f, 1000f, 400f),
                keys = listOf(
                    CompiledKey(
                        id = KeyId("k_sym"),
                        primaryLabel = "?123",
                        visualBounds = AerisRect(10f, 305f, 140f, 395f),
                        touchBounds = AerisRect(0f, 300f, 150f, 400f),
                        isModifier = true
                    ),
                    CompiledKey(
                        id = KeyId("k_comma"),
                        primaryLabel = ",",
                        commitText = ",",
                        visualBounds = AerisRect(155f, 305f, 285f, 395f),
                        touchBounds = AerisRect(150f, 300f, 290f, 400f)
                    ),
                    CompiledKey(
                        id = KeyId("k_space"),
                        primaryLabel = "Space",
                        type = KeyType.SPACE,
                        commitText = " ",
                        visualBounds = AerisRect(295f, 305f, 705f, 395f),
                        touchBounds = AerisRect(290f, 300f, 710f, 400f)
                    ),
                    CompiledKey(
                        id = KeyId("k_period"),
                        primaryLabel = ".",
                        commitText = ".",
                        visualBounds = AerisRect(715f, 305f, 845f, 395f),
                        touchBounds = AerisRect(710f, 300f, 850f, 400f)
                    ),
                    CompiledKey(
                        id = KeyId("k_enter"),
                        primaryLabel = "Enter",
                        type = KeyType.ENTER,
                        commitText = "\n",
                        visualBounds = AerisRect(855f, 305f, 990f, 395f),
                        touchBounds = AerisRect(850f, 300f, 1000f, 400f),
                        isAction = true
                    )
                )
            )
        )
    )

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        committedBuffer.clear()
        composingText = ""

        controller = InputSessionController(context = null, keySoundPlayer = null)
        val testIc = createTestInputConnection()
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        controller.startSession({ testIc }, info)
        controller.updateLayoutForTesting(testLayout)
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
    fun DOWN_IN_NO_HIT_THEN_MOVE_INTO_KEY_THEN_UP_PRODUCES_NO_CHARACTER() {
        // DOWN at X=20, Y=150 (in Row 1 blank margin to the left of A -> NO_HIT)
        controller.onTouchDown(x = 20f, y = 150f, width = 1000f, height = 400f, pointerId = 0)
        assertFalse("Track 0 must NOT be active after DOWN in NO_HIT", controller.getPointerTrack(0).isActive)
        assertNull("downKey must be null", controller.getPointerTrack(0).downKey)

        // MOVE into visual center of key A (X=275, Y=150)
        controller.onTouchMove(x = 275f, y = 150f, density = 1.0f, pointerId = 0)
        assertNull("Late acquisition must NOT occur on MOVE", controller.getPointerTrack(0).downKey)

        // UP on key A
        controller.onTouchUp(x = 275f, y = 150f, density = 1.0f, pointerId = 0)

        // Verify zero text committed and zero active keys
        assertFalse("Track 0 must be inactive", controller.getPointerTrack(0).isActive)
        assertNull("PressedKeyId must remain null", controller.renderState.value.pressedKeyId)
        assertEquals("Zero text must be committed", "", committedBuffer.toString())
    }

    @Test
    fun DOWN_ON_VALID_KEY_THEN_DRIFT_INTO_GUTTER_RETAINS_ORIGINAL_KEY() {
        // DOWN on Q near its right edge (X=493, Y=50)
        controller.onTouchDown(x = 493f, y = 50f, width = 1000f, height = 400f, pointerId = 0)
        assertTrue("Track 0 must be active", controller.getPointerTrack(0).isActive)
        assertEquals("k_q", controller.getPointerTrack(0).downKey?.id?.value)

        // Small drift of 5px into gutter towards W (X=498, Y=50)
        controller.onTouchMove(x = 498f, y = 50f, density = 1.0f, pointerId = 0)
        assertEquals("k_q", controller.getPointerTrack(0).downKey?.id?.value)

        // UP
        controller.onTouchUp(x = 498f, y = 50f, density = 1.0f, pointerId = 0)
        assertFalse("Track 0 must be inactive after UP", controller.getPointerTrack(0).isActive)
        assertEquals("Key Q must be committed", "q", committedBuffer.toString())
    }

    @Test
    fun MULTI_POINTER_NO_HIT_ISOLATION() {
        // P1 valid key DOWN on Q (X=250, Y=50)
        controller.onTouchDown(x = 250f, y = 50f, width = 1000f, height = 400f, pointerId = 1)
        assertTrue("P1 must be active", controller.getPointerTrack(1).isActive)
        assertEquals("k_q", controller.getPointerTrack(1).downKey?.id?.value)

        // P2 NO_HIT DOWN above top row in suggestion rail (X=250, Y=-30)
        controller.onTouchDown(x = 250f, y = -30f, width = 1000f, height = 400f, pointerId = 2)
        assertFalse("P2 must NOT be active", controller.getPointerTrack(2).isActive)
        assertNull("P2 downKey must be null", controller.getPointerTrack(2).downKey)

        // P1 must remain 100% active and uncorrupted
        assertTrue("P1 must remain active", controller.getPointerTrack(1).isActive)
        assertEquals("k_q", controller.getPointerTrack(1).downKey?.id?.value)

        // P2 UP
        controller.onTouchUp(x = 250f, y = -30f, density = 1.0f, pointerId = 2)
        assertFalse("P2 must remain inactive", controller.getPointerTrack(2).isActive)

        // P1 must still be active
        assertTrue("P1 must still remain active after P2 UP", controller.getPointerTrack(1).isActive)
        assertEquals("k_q", controller.getPointerTrack(1).downKey?.id?.value)

        // P1 UP
        controller.onTouchUp(x = 250f, y = 50f, density = 1.0f, pointerId = 1)
        assertFalse("P1 must be inactive", controller.getPointerTrack(1).isActive)
        assertEquals("Key Q must be committed cleanly", "q", committedBuffer.toString())
    }

    @Test
    fun BOTTOM_ROW_NO_LEAK_CONTRACT() {
        // Tap in gutter between Comma (ends 285) and Space (starts 295): midpoint = 290
        // X = 288 (left of midpoint) -> Comma
        controller.onTouchDown(x = 288f, y = 350f, width = 1000f, height = 400f, pointerId = 0)
        assertEquals("k_comma", controller.getPointerTrack(0).downKey?.id?.value)
        controller.onTouchUp(x = 288f, y = 350f, density = 1.0f, pointerId = 0)
        assertEquals(",", committedBuffer.toString())
        committedBuffer.clear()

        // X = 292 (right of midpoint) -> Space
        controller.onTouchDown(x = 292f, y = 350f, width = 1000f, height = 400f, pointerId = 0)
        assertEquals("k_space", controller.getPointerTrack(0).downKey?.id?.value)
        controller.onTouchUp(x = 292f, y = 350f, density = 1.0f, pointerId = 0)
        assertEquals(" ", committedBuffer.toString())
        committedBuffer.clear()

        // Tap in chin below Spacebar: Y = 430 -> NO_HIT
        controller.onTouchDown(x = 500f, y = 430f, width = 1000f, height = 400f, pointerId = 0)
        assertFalse("Spacebar must NOT absorb chin touches", controller.getPointerTrack(0).isActive)
        assertNull(controller.getPointerTrack(0).downKey)
        controller.onTouchUp(x = 500f, y = 430f, density = 1.0f, pointerId = 0)
        assertEquals("Chin tap must produce 0 text", "", committedBuffer.toString())
    }
}
