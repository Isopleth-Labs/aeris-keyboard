package com.aeris.engine.touch

import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.layout.CompiledRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class TouchTargetEngineTest {

    private val engine = TouchTargetEngine()

    private val testLayout = CompiledLayout(
        id = "test_layout",
        name = "Test Layout",
        localeTag = "en-US",
        bounds = AerisRect(0f, 0f, 1000f, 400f),
        rows = listOf(
            CompiledRow(
                rowId = "r1",
                bounds = AerisRect(0f, 0f, 1000f, 200f),
                keys = listOf(
                    CompiledKey(
                        id = KeyId("k_a"),
                        primaryLabel = "A",
                        commitText = "A",
                        visualBounds = AerisRect(0f, 0f, 500f, 200f),
                        touchBounds = AerisRect(0f, 0f, 500f, 200f)
                    ),
                    CompiledKey(
                        id = KeyId("k_b"),
                        primaryLabel = "B",
                        commitText = "B",
                        visualBounds = AerisRect(500f, 0f, 1000f, 200f),
                        touchBounds = AerisRect(500f, 0f, 1000f, 200f)
                    )
                )
            )
        )
    )

    @Test
    fun testDirectHit() {
        val result = engine.hitTest(
            physicalX = 250f,
            physicalY = 100f,
            surfaceWidth = 1000f,
            surfaceHeight = 400f,
            layout = testLayout
        )

        assertNotNull(result)
        assertEquals("k_a", result?.key?.id?.value)
        assertEquals(1.0f, result?.confidence ?: 0f, 0.001f)
    }

    @Test
    fun testScalingAndNearestNeighborFallback() {
        // Physical touch is scaled by 0.5x
        val result = engine.hitTest(
            physicalX = 400f,
            physicalY = 100f,
            surfaceWidth = 500f, // Scale factor = 1000 / 500 = 2.0 -> virtX = 800
            surfaceHeight = 200f,
            layout = testLayout
        )

        assertNotNull(result)
        assertEquals("k_b", result?.key?.id?.value)
    }

    @Test
    fun testVoronoiBoundaryResolutionBetweenAdjacentKeys() {
        // Gap near boundary: x = 490 (slightly closer to A at 250 than B at 750)
        val resultA = engine.hitTest(
            physicalX = 490f,
            physicalY = 100f,
            surfaceWidth = 1000f,
            surfaceHeight = 400f,
            layout = testLayout
        )
        assertNotNull(resultA)
        assertEquals("k_a", resultA?.key?.id?.value)

        // Gap near boundary: x = 510 (slightly closer to B at 750 than A at 250)
        val resultB = engine.hitTest(
            physicalX = 510f,
            physicalY = 100f,
            surfaceWidth = 1000f,
            surfaceHeight = 400f,
            layout = testLayout
        )
        assertNotNull(resultB)
        assertEquals("k_b", resultB?.key?.id?.value)
    }
}
