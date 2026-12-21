package com.aeris.engine.layout.runtime

import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.LayerType
import com.aeris.engine.layout.presets.LayoutPresetRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic regression test suite for F2.16.1 Bottom-Row Alignment and Safe-Area Bounds.
 * Verifies that all keys in the bottom row maintain identical vertical boundaries,
 * Enter matches the row baseline discipline, and zero keycaps intrude into SYSTEM_SAFE_AREA.
 */
class BottomRowAlignmentAndSafeAreaTest {

    @Test
    fun BOTTOM_ROW_ALL_KEYS_SHARE_VERTICAL_BOUNDS() {
        val options = LayoutOptions(showNumberRow = false)
        val layout = LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER, "en_US", options)

        val bottomRow = layout.rows.lastOrNull()
        assertNotNull("Bottom row must exist", bottomRow)

        val keys = bottomRow!!.keys
        assertTrue("Bottom row must have at least 5 keys", keys.size >= 5)

        val firstKeyTop = keys.first().visualBounds.top
        val firstKeyBottom = keys.first().visualBounds.bottom
        val firstKeyHeight = keys.first().visualBounds.height

        for (key in keys) {
            assertEquals(
                "Key ${key.id.value} must share identical visualBounds.top with row",
                firstKeyTop,
                key.visualBounds.top,
                0.001f
            )
            assertEquals(
                "Key ${key.id.value} must share identical visualBounds.bottom with row",
                firstKeyBottom,
                key.visualBounds.bottom,
                0.001f
            )
            assertEquals(
                "Key ${key.id.value} must share identical visualBounds.height with row",
                firstKeyHeight,
                key.visualBounds.height,
                0.001f
            )
        }
    }

    @Test
    fun ENTER_DOES_NOT_INTRUDE_NAV_AREA() {
        val options = LayoutOptions(showNumberRow = false)
        val layout = LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER, "en_US", options)

        val bottomRow = layout.rows.last()
        val spaceKey = bottomRow.keys.firstOrNull { it.type == KeyType.SPACE }
        val enterKey = bottomRow.keys.firstOrNull { it.type == KeyType.ENTER }

        assertNotNull("Space key must exist in bottom row", spaceKey)
        assertNotNull("Enter key must exist in bottom row", enterKey)

        assertEquals(
            "Enter key visual bottom must strictly equal Spacebar visual bottom",
            spaceKey!!.visualBounds.bottom,
            enterKey!!.visualBounds.bottom,
            0.001f
        )
        assertEquals(
            "Enter key visual top must strictly equal Spacebar visual top",
            spaceKey.visualBounds.top,
            enterKey.visualBounds.top,
            0.001f
        )
    }

    @Test
    fun BOTTOM_ROW_NO_SYSTEM_SAFE_AREA_INTRUSION() {
        // Device metrics: A024 / Pixel standard (1260 x 2800 px, density = 3.0)
        // safeBottom = SYSTEM_REQUIRED_INSET (32dp = 96px) + AERIS_EXTRA_OPTICAL_CLEARANCE (16dp = 48px) = 48dp (144px)
        // Interactive content height must terminate strictly at systemSafeAreaTopPx = 2800 - 144 = 2656px
        val density = 3.0f
        val windowBottomPx = 2800f
        val bottomChinDp = 48f
        val systemSafeAreaTopPx = windowBottomPx - (bottomChinDp * density) // 2656px

        val options = LayoutOptions(showNumberRow = false)
        val layout = LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER, "en_US", options)
        val height = layout.keybedHeightDp * density
        val top = windowBottomPx - bottomChinDp * density - height
        val bottomKeys = layout.rows.last().keys
        val visibleBottom = top + bottomKeys.maxOf { it.visualBounds.bottom } * height / layout.bounds.height
        val touchBottom = top + bottomKeys.maxOf { it.touchBounds.bottom } * height / layout.bounds.height
        assertTrue("Key faces must stay above the chin", visibleBottom <= systemSafeAreaTopPx + 0.01f)
        assertEquals("Touch coverage ends at the safe area", systemSafeAreaTopPx, touchBottom, 0.01f)
    }

    @Test
    fun fixedHeightTracksProfileWithoutChangingKeypadTargets() {
        for (profile in com.aeris.core.model.layout.GeometryProfile.entries) {
            val options = LayoutOptions(showNumberRow = false, geometryProfile = profile)
            val expected = if (profile.name == "G0_CURRENT") 205.68f else 224.5f
            val phone = LayoutPresetRepository.createPhoneLayout(options)
            assertEquals(LayoutPresetRepository.createPhoneLayout().rows, phone.rows)
            assertEquals(expected, phone.keybedHeightDp, 0.01f)
            assertEquals(expected, LayoutPresetRepository.createNumberLayout(options).keybedHeightDp, 0.01f)
            val fallback = com.aeris.engine.layout.EmergencyLayout.getLayoutFor(LayerType.ALPHA_LOWER, options)
            assertEquals(expected, fallback.keybedHeightDp, 0.01f)
        }
    }

    @Test
    fun SPACEBAR_CENTERED_WITH_KEYBED() {
        val options = LayoutOptions(showNumberRow = false)
        val layout = LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER, "en_US", options)

        val bottomRow = layout.rows.last()
        val spaceKey = bottomRow.keys.firstOrNull { it.type == KeyType.SPACE }
        assertNotNull("Space key must exist", spaceKey)

        val keybedCenter = layout.bounds.width / 2f
        val spaceCenter = spaceKey!!.visualBounds.centerX

        // Spacebar center should be balanced near keybed center (within 5% of total width)
        val delta = kotlin.math.abs(spaceCenter - keybedCenter)
        val maxTolerance = layout.bounds.width * 0.05f
        assertTrue(
            "Spacebar center ($spaceCenter) should be aligned near keybed center ($keybedCenter) within $maxTolerance",
            delta <= maxTolerance
        )
    }
}
