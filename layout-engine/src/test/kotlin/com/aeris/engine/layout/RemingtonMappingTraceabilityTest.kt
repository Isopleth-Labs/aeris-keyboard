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

class RemingtonMappingTraceabilityTest {

    @Test
    fun testRemingtonPresetLayersAndKeyCounts() {
        val preset = LayoutPresetRepository.getPreset(LayoutPresetId.HINDI_REMINGTON)
        assertEquals(LayoutPresetId.HINDI_REMINGTON, preset.presetId)

        val lowerLayer = preset.layers[LayerType.ALPHA_LOWER]
        assertNotNull(lowerLayer)
        // 4 rows (or 5 if number row enabled, default is 4)
        assertEquals(4, lowerLayer?.rows?.size)

        // Row 1: 11 keys
        assertEquals(11, lowerLayer?.rows?.get(0)?.keys?.size)
        // Row 2: 11 keys
        assertEquals(11, lowerLayer?.rows?.get(1)?.keys?.size)
        // Row 3: Shift + 10 keys + Backspace = 12 keys
        assertEquals(12, lowerLayer?.rows?.get(2)?.keys?.size)
        // Row 4: ?123, Globe, Comma, Space, Period, Enter = 6 keys
        assertEquals(6, lowerLayer?.rows?.get(3)?.keys?.size)

        // Spacebar label
        val spaceKey = lowerLayer?.rows?.get(3)?.keys?.find { it.id.value == "key_space" }
        assertNotNull(spaceKey)
        assertEquals("हिन्दी (Remington)", spaceKey?.label)

        // Upper Layer
        val upperLayer = preset.layers[LayerType.ALPHA_UPPER]
        assertNotNull(upperLayer)
        assertEquals(4, upperLayer?.rows?.size)
        assertEquals(11, upperLayer?.rows?.get(0)?.keys?.size)
        assertEquals(11, upperLayer?.rows?.get(1)?.keys?.size)
        assertEquals(12, upperLayer?.rows?.get(2)?.keys?.size)
    }

    @Test
    fun testRemingtonTraceabilityFileChecksumMatchesProvenance() {
        val possiblePaths = listOf(
            File("language-packs/hindi/mapping/remington_traceability.json"),
            File("../language-packs/hindi/mapping/remington_traceability.json")
        )
        val file = possiblePaths.firstOrNull { it.exists() }
        assertNotNull("remington_traceability.json must exist", file)

        val bytes = file!!.readBytes()
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        val hexString = digest.joinToString("") { "%02x".format(it) }

        val expectedHash = "b8e22079e93eb99acbe6abb05489456dde8fb6e414c971dbdec6350d6649a458"
        assertEquals(
            "Cryptographic checksum of remington_traceability.json must match pinned hash",
            expectedHash,
            hexString
        )
    }
}
