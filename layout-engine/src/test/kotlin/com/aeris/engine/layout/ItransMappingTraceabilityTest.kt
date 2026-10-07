package com.aeris.engine.layout

import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.LayerType
import com.aeris.engine.layout.presets.LayoutPresetRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class ItransMappingTraceabilityTest {

    @Test
    fun testItransPresetLayersAndKeyCounts() {
        val preset = LayoutPresetRepository.getPreset(LayoutPresetId.HINDI_PHONETIC_ITRANS)
        assertEquals(LayoutPresetId.HINDI_PHONETIC_ITRANS, preset.presetId)

        val lowerLayer = preset.layers[LayerType.ALPHA_LOWER]
        assertNotNull(lowerLayer)
        assertEquals(4, lowerLayer?.rows?.size)

        // Row 1: 10 keys (qwertyuiop)
        assertEquals(10, lowerLayer?.rows?.get(0)?.keys?.size)
        // Row 2: 9 keys (asdfghjkl)
        assertEquals(9, lowerLayer?.rows?.get(1)?.keys?.size)
        // Row 3: Shift + 7 keys + Backspace = 9 keys
        assertEquals(9, lowerLayer?.rows?.get(2)?.keys?.size)
        // Row 4: ?123, Globe, Comma, Space, Period, Enter = 6 keys
        assertEquals(6, lowerLayer?.rows?.get(3)?.keys?.size)

        // Spacebar label must be "हिन्दी (Phonetic)"
        val spaceKey = lowerLayer?.rows?.get(3)?.keys?.find { it.id.value == "key_space" }
        assertNotNull(spaceKey)
        assertEquals("हिन्दी (Phonetic)", spaceKey?.label)

        // Upper Layer
        val upperLayer = preset.layers[LayerType.ALPHA_UPPER]
        assertNotNull(upperLayer)
        assertEquals(4, upperLayer?.rows?.size)
        assertEquals(10, upperLayer?.rows?.get(0)?.keys?.size)
        assertEquals(9, upperLayer?.rows?.get(1)?.keys?.size)
        assertEquals(9, upperLayer?.rows?.get(2)?.keys?.size)
    }

    @Test
    fun testItransTraceabilityFileChecksumMatchesProvenance() {
        val possiblePaths = listOf(
            File("language-packs/hindi/mapping/phonetic_itrans_traceability.json"),
            File("../language-packs/hindi/mapping/phonetic_itrans_traceability.json")
        )
        val file = possiblePaths.firstOrNull { it.exists() }
        assertNotNull("phonetic_itrans_traceability.json must exist", file)

        val bytes = file!!.readBytes()
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        val hexString = digest.joinToString("") { "%02x".format(it) }

        // Pinned checksum lock
        val expectedSha = "0c9875d8cb696c9dd26620a4b986d0afad6e699414a880c8240b3c77f413c7b2"
        assertEquals("Traceability file SHA-256 must match pinned manifest checksum", expectedSha, hexString)
    }
}
