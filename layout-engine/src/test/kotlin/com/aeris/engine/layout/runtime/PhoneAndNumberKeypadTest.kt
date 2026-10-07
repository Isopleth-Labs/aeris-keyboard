package com.aeris.engine.layout.runtime

import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.ImeAction
import com.aeris.core.model.session.LayerType
import com.aeris.core.model.session.NumericConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneAndNumberKeypadTest {

    @Test
    fun testPhoneKeypadStructureAndInvariants() {
        val options = LayoutOptions(
            layoutMode = EditorLayoutMode.PHONE,
            imeAction = ImeAction.DONE
        )
        val compiled = LayoutRuntime.getLayout(
            presetId = LayoutPresetId.AERIS_DEFAULT,
            layerType = LayerType.ALPHA_LOWER,
            options = options
        )

        assertNotNull(compiled)
        assertEquals(4, compiled.rows.size)

        val keys = compiled.allKeys
        // Invariant: exactly 1 Backspace
        val backspaceKeys = keys.filter { it.type == KeyType.BACKSPACE }
        assertEquals(1, backspaceKeys.size)
        assertEquals("phone_backspace", backspaceKeys.first().id.value)

        // Invariant: exactly 1 Action key with DONE label
        val actionKeys = keys.filter { it.isAction }
        assertEquals(1, actionKeys.size)
        assertEquals("✓", actionKeys.first().primaryLabel)

        // Invariant: Digits 1-9 and 0 are present
        for (digit in 0..9) {
            val digitKey = keys.firstOrNull { it.primaryLabel == digit.toString() }
            assertNotNull("Digit $digit must be present in phone keypad", digitKey)
        }

        // Secondary labels: 2 has ABC, 3 has DEF, 0 has +
        assertEquals("ABC", keys.first { it.primaryLabel == "2" }.secondaryLabel)
        assertEquals("DEF", keys.first { it.primaryLabel == "3" }.secondaryLabel)
        assertEquals("+", keys.first { it.primaryLabel == "0" }.secondaryLabel)
        assertTrue(keys.first { it.primaryLabel == "0" }.longPressVariants.contains("+"))

        // Telephony keys * and #
        assertNotNull(keys.firstOrNull { it.primaryLabel == "*" })
        assertNotNull(keys.firstOrNull { it.primaryLabel == "#" })

        // Prohibitions: No Space key, No alphabet switch key
        assertNull(keys.firstOrNull { it.type == KeyType.SPACE })
        assertNull(keys.firstOrNull { it.type == KeyType.SYMBOL_SWITCH })

        // Invariant: visualBounds != touchBounds
        for (key in keys) {
            assertTrue("Touch bounds width must be >= visual bounds width", key.touchBounds.width >= key.visualBounds.width)
            assertTrue("Touch bounds height must be >= visual bounds height", key.touchBounds.height >= key.visualBounds.height)
        }
    }

    @Test
    fun testNumberKeypadIntegerMode() {
        val options = LayoutOptions(
            layoutMode = EditorLayoutMode.NUMBER,
            numericConfig = NumericConfig(isDecimal = false, isSigned = false),
            imeAction = ImeAction.NEXT
        )
        val compiled = LayoutRuntime.getLayout(
            presetId = LayoutPresetId.AERIS_DEFAULT,
            layerType = LayerType.ALPHA_LOWER,
            options = options
        )

        val keys = compiled.allKeys
        // No alphabet letters as secondary labels
        for (digit in 1..9) {
            val key = keys.first { it.primaryLabel == digit.toString() }
            assertNull("Digit $digit should have no secondary label in NUMBER mode", key.secondaryLabel)
        }

        // Integer mode: No minus or decimal active keys
        assertNull(keys.firstOrNull { it.primaryLabel == "-" && it.type != KeyType.SPACER })
        assertNull(keys.firstOrNull { it.primaryLabel == "." && it.type != KeyType.SPACER })

        // Action key has NEXT arrow
        val actionKey = keys.first { it.isAction }
        assertEquals("➔", actionKey.primaryLabel)
    }

    @Test
    fun testNumberKeypadDecimalMode() {
        val options = LayoutOptions(
            layoutMode = EditorLayoutMode.NUMBER,
            numericConfig = NumericConfig(isDecimal = true, isSigned = false, decimalSeparator = "."),
            imeAction = ImeAction.DONE
        )
        val compiled = LayoutRuntime.getLayout(
            presetId = LayoutPresetId.AERIS_DEFAULT,
            layerType = LayerType.ALPHA_LOWER,
            options = options
        )

        val keys = compiled.allKeys
        val decimalKey = keys.firstOrNull { it.primaryLabel == "." && it.type == KeyType.CHARACTER }
        assertNotNull("Decimal key must be present in decimal mode", decimalKey)
        assertNull(keys.firstOrNull { it.primaryLabel == "-" && it.type == KeyType.CHARACTER })
    }

    @Test
    fun testNumberKeypadSignedMode() {
        val options = LayoutOptions(
            layoutMode = EditorLayoutMode.NUMBER,
            numericConfig = NumericConfig(isDecimal = false, isSigned = true),
            imeAction = ImeAction.SEARCH
        )
        val compiled = LayoutRuntime.getLayout(
            presetId = LayoutPresetId.AERIS_DEFAULT,
            layerType = LayerType.ALPHA_LOWER,
            options = options
        )

        val keys = compiled.allKeys
        val minusKey = keys.firstOrNull { it.primaryLabel == "-" && it.type == KeyType.CHARACTER }
        assertNotNull("Minus key must be present in signed mode", minusKey)
        assertNull(keys.firstOrNull { it.primaryLabel == "." && it.type == KeyType.CHARACTER })

        val actionKey = keys.first { it.isAction }
        assertEquals("🔍", actionKey.primaryLabel)
    }

    @Test
    fun testNumberKeypadSignedAndDecimalMode() {
        val options = LayoutOptions(
            layoutMode = EditorLayoutMode.NUMBER,
            numericConfig = NumericConfig(isDecimal = true, isSigned = true, decimalSeparator = ","),
            imeAction = ImeAction.SEND
        )
        val compiled = LayoutRuntime.getLayout(
            presetId = LayoutPresetId.AERIS_DEFAULT,
            layerType = LayerType.ALPHA_LOWER,
            options = options
        )

        val keys = compiled.allKeys
        val minusKey = keys.firstOrNull { it.primaryLabel == "-" && it.type == KeyType.CHARACTER }
        val decimalKey = keys.firstOrNull { it.primaryLabel == "," && it.type == KeyType.CHARACTER }

        assertNotNull("Minus key must be present", minusKey)
        assertNotNull("Custom comma decimal separator must be present", decimalKey)

        val actionKey = keys.first { it.isAction }
        assertEquals("✈", actionKey.primaryLabel)
    }
}
