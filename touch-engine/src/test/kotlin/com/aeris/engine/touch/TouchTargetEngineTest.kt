package com.aeris.engine.touch

import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.layout.CompiledRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TouchTargetEngineTest {

    private val engine = TouchTargetEngine()

    // 4-row realistic test layout modeling QWERTY geometry with insets and gaps
    private val containmentLayout = CompiledLayout(
        id = "containment_test_layout",
        name = "Containment Test Layout",
        localeTag = "en-US",
        bounds = AerisRect(0f, 0f, 1000f, 400f),
        rows = listOf(
            // Row 0: Q (10..490), W (510..990) -> top=0, bottom=100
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
            // Row 1: A-L with 50px leading inset: A (55..495), S (505..945) -> top=100, bottom=200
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

    @Test
    fun testDirectHit() {
        val result = engine.hitTest(
            physicalX = 250f,
            physicalY = 50f,
            surfaceWidth = 1000f,
            surfaceHeight = 400f,
            layout = containmentLayout
        )

        assertNotNull(result)
        assertEquals("k_q", result?.key?.id?.value)
        assertEquals(1.0f, result?.confidence ?: 0f, 0.001f)
    }

    @Test
    fun testScalingAndNearestNeighborFallback() {
        val result = engine.hitTest(
            physicalX = 400f,
            physicalY = 25f,
            surfaceWidth = 500f, // 2x scale: virtX = 800, virtY = 50
            surfaceHeight = 200f,
            layout = containmentLayout
        )

        assertNotNull(result)
        assertEquals("k_w", result?.key?.id?.value)
    }

    // ── F2.18A MANDATORY CONTAINMENT TEST SUITE ──

    @Test
    fun TOUCH_IN_SUGGESTION_RAIL_RETURNS_NO_HIT() {
        // Coordinate above top row (e.g. Y = -30px on 400px surface)
        val result = engine.hitTestKey(500f, -30f, 1000f, 400f, containmentLayout)
        assertNull(result)
    }

    @Test
    fun TOUCH_IN_SYSTEM_CHIN_RETURNS_NO_HIT() {
        // Coordinate below bottom row (e.g. Y = 430px on 400px surface)
        val result = engine.hitTestKey(500f, 430f, 1000f, 400f, containmentLayout)
        assertNull(result)
    }

    @Test
    fun TOUCH_BELOW_BOTTOM_ROW_RETURNS_NO_HIT() {
        // Touch 20px below bottom key row
        val result = engine.hitTestKey(500f, 420f, 1000f, 400f, containmentLayout)
        assertNull(result)
    }

    @Test
    fun TOUCH_ABOVE_TOP_ROW_RETURNS_NO_HIT() {
        // Touch 20px above top key row
        val result = engine.hitTestKey(500f, -20f, 1000f, 400f, containmentLayout)
        assertNull(result)
    }

    @Test
    fun TOUCH_OUTSIDE_LEFT_KEYBED_RETURNS_NO_HIT() {
        // Row 1 has leading inset: key A starts at 55px. Touch at 20px (well outside max slop)
        val result = engine.hitTestKey(20f, 150f, 1000f, 400f, containmentLayout)
        assertNull(result)
    }

    @Test
    fun TOUCH_OUTSIDE_RIGHT_KEYBED_RETURNS_NO_HIT() {
        // Row 1 has trailing inset: key S ends at 945px. Touch at 980px (well outside max slop)
        val result = engine.hitTestKey(980f, 150f, 1000f, 400f, containmentLayout)
        assertNull(result)
    }

    @Test
    fun INTERNAL_HORIZONTAL_GUTTER_RESOLVES_ONLY_LOCAL_NEIGHBOR() {
        // In Row 0: Q ends at 495, W starts at 505. Midpoint = 500.
        // Touch at 498 -> must be Q
        val hitLeft = engine.hitTestKey(498f, 50f, 1000f, 400f, containmentLayout)
        assertNotNull(hitLeft)
        assertEquals("k_q", hitLeft?.id?.value)

        // Touch at 502 -> must be W
        val hitRight = engine.hitTestKey(502f, 50f, 1000f, 400f, containmentLayout)
        assertNotNull(hitRight)
        assertEquals("k_w", hitRight?.id?.value)
    }

    @Test
    fun INTERNAL_VERTICAL_GUTTER_RESOLVES_ONLY_LOCAL_ROW_NEIGHBOR() {
        // Midpoint between Row 0 bottom (100) and Row 1 top (100) is 100.
        // Touch at Y = 98 (above midpoint) -> Row 0 key
        val hitRow0 = engine.hitTestKey(250f, 98f, 1000f, 400f, containmentLayout)
        assertNotNull(hitRow0)
        assertEquals("k_q", hitRow0?.id?.value)

        // Touch at Y = 102 (below midpoint) -> Row 1 key (never Spacebar!)
        val hitRow1 = engine.hitTestKey(250f, 102f, 1000f, 400f, containmentLayout)
        assertNotNull(hitRow1)
        assertEquals("k_a", hitRow1?.id?.value)
    }

    @Test
    fun SPACEBAR_DOES_NOT_ABSORB_SYSTEM_CHIN() {
        // Spacebar is at X=500 in Row 3. Touch at Y=430 (in chin below spacebar)
        val result = engine.hitTestKey(500f, 430f, 1000f, 400f, containmentLayout)
        assertNull("Spacebar must never absorb touches in the system chin", result)
    }

    @Test
    fun ENTER_DOES_NOT_ABSORB_OUTSIDE_KEYBED() {
        // Enter is at bottom right. Touch below Enter at Y=430 or right of layout
        val resultBelow = engine.hitTestKey(950f, 430f, 1000f, 400f, containmentLayout)
        assertNull("Enter must not absorb touches below the keybed", resultBelow)

        val resultRight = engine.hitTestKey(1030f, 350f, 1000f, 400f, containmentLayout)
        assertNull("Enter must not absorb touches beyond the right boundary", resultRight)
    }
}
