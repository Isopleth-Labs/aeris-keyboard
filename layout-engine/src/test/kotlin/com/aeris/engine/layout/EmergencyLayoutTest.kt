package com.aeris.engine.layout

import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.session.LayerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyLayoutTest {

    @Test
    fun testAllFourLayersExistAndHaveKeys() {
        for (layer in LayerType.values()) {
            val layout = EmergencyLayout.getLayoutFor(layer)
            assertNotNull("Layout for $layer must not be null", layout)
            assertEquals("Must have 4 rows", 4, layout.rows.size)
            assertTrue("Must have at least 25 keys", layout.allKeys.size >= 25)
            assertEquals(1000f, layout.bounds.width, 0.001f)
            assertEquals(EmergencyLayout.VIRTUAL_HEIGHT, layout.bounds.height, 0.001f)
        }
    }

    @Test
    fun testAlphaLowerHasExpectedKeys() {
        val lower = EmergencyLayout.alphaLowerLayout
        val qKey = lower.allKeys.firstOrNull { it.primaryLabel == "q" }
        assertNotNull("q key must exist", qKey)
        assertEquals("q", qKey?.commitText)

        val spaceKey = lower.allKeys.firstOrNull { it.type == KeyType.SPACE }
        assertNotNull("space key must exist", spaceKey)
        assertEquals(" ", spaceKey?.commitText)
    }

    @Test
    fun testAlphaUpperHasCapitalLetters() {
        val upper = EmergencyLayout.alphaUpperLayout
        val qKey = upper.allKeys.firstOrNull { it.primaryLabel == "Q" }
        assertNotNull("Q key must exist", qKey)
        assertEquals("Q", qKey?.commitText)
    }

    @Test
    fun testNumberRowOption() {
        // Default: 4 rows, no digit row
        val defaultLayout = EmergencyLayout.getLayoutFor(LayerType.ALPHA_LOWER, LayoutOptions(showNumberRow = false))
        assertEquals(4, defaultLayout.rows.size)

        // Number row enabled: 5 rows, first row contains digits
        val withNumRow = EmergencyLayout.getLayoutFor(LayerType.ALPHA_LOWER, LayoutOptions(showNumberRow = true))
        assertEquals(5, withNumRow.rows.size)
        val firstRow = withNumRow.rows[0]
        assertEquals(10, firstRow.keys.size)
        assertEquals("1", firstRow.keys[0].primaryLabel)
        assertEquals("0", firstRow.keys[9].primaryLabel)
    }

    @Test
    fun testBottomRowCombinationsAndReflow() {
        // 1. All bottom options enabled
        val allOnOptions = LayoutOptions(
            showLanguageSwitchKey = true,
            showCommaKey = true,
            showPeriodKey = true
        )
        val allOnLayout = EmergencyLayout.getLayoutFor(LayerType.ALPHA_LOWER, allOnOptions)
        val bottomRowAllOn = allOnLayout.rows.last()
        assertTrue("Language key must exist", bottomRowAllOn.keys.any { it.type == KeyType.LANGUAGE_SWITCH })
        assertTrue("Comma key must exist", bottomRowAllOn.keys.any { it.primaryLabel == "," })
        assertTrue("Period key must exist", bottomRowAllOn.keys.any { it.primaryLabel == "." })

        // Verify bounds continuous from 0 to 1000
        assertEquals(0f, bottomRowAllOn.keys.first().visualBounds.left, 0.01f)
        assertEquals(1000f, bottomRowAllOn.keys.last().visualBounds.right, 0.01f)

        // 2. All bottom options disabled
        val allOffOptions = LayoutOptions(
            showLanguageSwitchKey = false,
            showCommaKey = false,
            showPeriodKey = false
        )
        val allOffLayout = EmergencyLayout.getLayoutFor(LayerType.ALPHA_LOWER, allOffOptions)
        val bottomRowAllOff = allOffLayout.rows.last()
        assertFalse("Language key must not exist", bottomRowAllOff.keys.any { it.type == KeyType.LANGUAGE_SWITCH })
        assertFalse("Comma key must not exist", bottomRowAllOff.keys.any { it.primaryLabel == "," })
        assertFalse("Period key must not exist", bottomRowAllOff.keys.any { it.primaryLabel == "." })
        assertEquals("Only ?123, Space, Enter remain", 3, bottomRowAllOff.keys.size)

        // Spacebar must expand significantly when other keys are disabled
        val spaceAllOn = bottomRowAllOn.keys.first { it.type == KeyType.SPACE }
        val spaceAllOff = bottomRowAllOff.keys.first { it.type == KeyType.SPACE }
        assertTrue("Space width must be larger when optional keys are disabled", spaceAllOff.visualBounds.width > spaceAllOn.visualBounds.width)

        // Verify continuous tiling without gaps or overlaps
        var prevRight = 0f
        for (key in bottomRowAllOff.keys) {
            assertEquals("Key left must match previous key right", prevRight, key.visualBounds.left, 0.01f)
            prevRight = key.visualBounds.right
        }
        assertEquals(1000f, prevRight, 0.01f)
    }

    @Test
    fun testPasswordNumberRowOverride() {
        // When general number row is false but password field is active + password override is true
        val pwActiveOptions = LayoutOptions(
            showNumberRow = false,
            showNumberRowForPasswords = true,
            isPasswordContext = true
        )
        val pwLayout = EmergencyLayout.getLayoutFor(LayerType.ALPHA_LOWER, pwActiveOptions)
        assertEquals("Password field must force number row when enabled", 5, pwLayout.rows.size)
        assertEquals("1", pwLayout.rows[0].keys[0].primaryLabel)

        // Non-password field with same setting keeps 4 rows
        val normalOptions = LayoutOptions(
            showNumberRow = false,
            showNumberRowForPasswords = true,
            isPasswordContext = false
        )
        val normalLayout = EmergencyLayout.getLayoutFor(LayerType.ALPHA_LOWER, normalOptions)
        assertEquals("Normal field must stay 4 rows", 4, normalLayout.rows.size)
    }

    @Test
    fun testEmailContextKeyAdaptation() {
        val emailOptions = LayoutOptions(isEmailContext = true)
        val emailLayout = EmergencyLayout.getLayoutFor(LayerType.ALPHA_LOWER, emailOptions)
        val bottomRow = emailLayout.rows.last()

        val atKey = bottomRow.keys.firstOrNull { it.primaryLabel == "@" }
        assertNotNull("Email context layout must provide @ key on bottom row", atKey)
        assertEquals("@", atKey?.commitText)
    }

    @Test
    fun testUriContextKeyAdaptation() {
        val uriOptions = LayoutOptions(isUriContext = true)
        val uriLayout = EmergencyLayout.getLayoutFor(LayerType.ALPHA_LOWER, uriOptions)
        val bottomRow = uriLayout.rows.last()

        val slashKey = bottomRow.keys.firstOrNull { it.primaryLabel == "/" }
        assertNotNull("URI context layout must provide / key on bottom row", slashKey)
        assertEquals("/", slashKey?.commitText)
    }
}

