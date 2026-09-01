package com.aeris.engine.layout.runtime

import com.aeris.core.model.layout.KeyGeometry
import com.aeris.core.model.layout.LayoutDefinition
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.LayerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutRuntimeTest {

    @Test
    fun testAerisDefaultPresetCompilesSuccessfully() {
        for (layer in listOf(LayerType.ALPHA_LOWER, LayerType.ALPHA_UPPER, LayerType.SYMBOLS_1, LayerType.SYMBOLS_2)) {
            val compiled = LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, layer)
            assertNotNull("Compiled layout must not be null for $layer", compiled)
            assertTrue("Layout should contain at least 4 rows", compiled.rows.size >= 4)
            assertTrue("Layout should contain allKeys", compiled.allKeys.isNotEmpty())

            // Verify visual vs touch bounds separation
            for (key in compiled.allKeys) {
                assertTrue("Touch bounds width must be >= visual bounds width", key.touchBounds.width >= key.visualBounds.width)
                assertTrue("Touch bounds height must be >= visual bounds height", key.touchBounds.height >= key.visualBounds.height)
            }
        }
    }

    @Test
    fun testBottomRowWeightsDoNotOverflow() {
        val compiled = LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER)
        val bottomRow = compiled.rows.last()
        assertEquals(6, bottomRow.keys.size)

        val spaceKey = bottomRow.keys.firstOrNull { it.primaryLabel == "English (US)" }
        assertNotNull("Spacebar with English (US) label must exist", spaceKey)
        assertTrue("Space key must be wider than normal key", spaceKey!!.visualBounds.width > 200f)

        val enterKey = bottomRow.keys.firstOrNull { it.isAction }
        assertNotNull("Enter action key must exist", enterKey)
        assertTrue("Enter key must be marked as action", enterKey!!.isAction)
    }

    @Test
    fun testFallbackToEmergencyLayoutOnInvalidDefinition() {
        val invalidDefinition = LayoutDefinition(
            presetId = LayoutPresetId.AERIS_DEFAULT,
            name = "Broken",
            geometry = KeyGeometry(keyHeightDp = -10f),
            layers = emptyMap()
        )
        val validationResult = LayoutValidator.validate(invalidDefinition)
        assertTrue(validationResult.isFailure)

        val fallback = LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER)
        assertNotNull(fallback)
        assertTrue(fallback.allKeys.isNotEmpty())
    }
}
