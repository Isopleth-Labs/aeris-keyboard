package com.aeris.engine.layout

import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.LayerType
import com.aeris.engine.layout.presets.LayoutPresetRepository
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class KrutiDevMappingTraceabilityTest {

    private fun findProjectRoot(): File {
        var dir = File(System.getProperty("user.dir"))
        while (dir.parentFile != null && !File(dir, "language-packs").exists()) {
            dir = dir.parentFile
        }
        return dir
    }

    @Test
    fun testKrutiDevTraceabilityArtifactAndChecksum() {
        val root = findProjectRoot()
        val traceabilityFile = File(root, "language-packs/hindi/mapping/krutidev_traceability.json")
        assertTrue("Traceability file must exist at ${traceabilityFile.absolutePath}", traceabilityFile.exists())

        val bytes = traceabilityFile.readBytes()
        val digest = MessageDigest.getInstance("SHA-256")
        val sha256 = digest.digest(bytes).joinToString("") { "%02x".format(it) }

        assertEquals(
            "Checksum must match authoritative pinned value",
            "58a3a61e8b2a10bf0ec6c96ed39cbf8439b87f6209afa416fb4eb73c4f271cc2",
            sha256
        )

        val json = Json { ignoreUnknownKeys = true }
        val rootObj = json.parseToJsonElement(traceabilityFile.readText()).jsonObject

        assertEquals("hindi_krutidev_unicode", rootObj["presetId"]!!.jsonPrimitive.content)
        assertEquals("LEGACY_BEHAVIOR_RECONSTRUCTION", rootObj["mappingProvenance"]!!.jsonPrimitive.content)
        assertEquals("UNKNOWN_REQUIRES_REVIEW", rootObj["licenseStatus"]!!.jsonPrimitive.content)

        val mappings = rootObj["singleKeyMappings"]!!.jsonArray
        assertEquals(90, mappings.size)

        for (m in mappings) {
            val obj = m.jsonObject
            assertNotNull(obj["sourceKey"]?.jsonPrimitive?.content)
            assertNotNull(obj["observedKrutiGlyph"]?.jsonPrimitive?.content)
            assertNotNull(obj["referenceConverterOutput"]?.jsonPrimitive?.content)
            assertNotNull(obj["aerisCanonicalCommit"]?.jsonPrimitive?.content)
            assertEquals("VERIFIED", obj["confidence"]!!.jsonPrimitive.content)
            assertEquals("LEGACY_BEHAVIOR_RECONSTRUCTION", obj["provenance"]!!.jsonPrimitive.content)
        }

        val stateful = rootObj["statefulSequences"]!!.jsonArray
        assertEquals(12, stateful.size)
    }

    @Test
    fun testKrutiDevLayoutRepositoryLayers() {
        val preset = LayoutPresetRepository.getPreset(LayoutPresetId.HINDI_KRUTIDEV_UNICODE)
        assertEquals(LayoutPresetId.HINDI_KRUTIDEV_UNICODE, preset.presetId)

        val lowerLayer = preset.layers[LayerType.ALPHA_LOWER]
        assertNotNull(lowerLayer)
        assertEquals(4, lowerLayer!!.rows.size)

        // Lower Row 1: 11 keys (q..[)
        assertEquals(11, lowerLayer.rows[0].keys.size)
        assertEquals("◌ु", lowerLayer.rows[0].keys[0].label)
        assertEquals("ख्", lowerLayer.rows[0].keys[10].label)

        // Lower Row 2: 11 keys (a..')
        assertEquals(11, lowerLayer.rows[1].keys.size)
        assertEquals("◌ं", lowerLayer.rows[1].keys[0].label)
        assertEquals("क", lowerLayer.rows[1].keys[2].label)
        assertEquals("◌ि", lowerLayer.rows[1].keys[3].label)
        assertEquals("◌ा", lowerLayer.rows[1].keys[7].label)
        assertEquals("श्", lowerLayer.rows[1].keys[10].label)

        // Lower Row 3: Shift + 10 keys + Backspace
        assertEquals(12, lowerLayer.rows[2].keys.size)
        assertEquals("⇧", lowerLayer.rows[2].keys[0].label)
        assertEquals("◌्र", lowerLayer.rows[2].keys[1].label)
        assertEquals("⌫", lowerLayer.rows[2].keys[11].label)

        val upperLayer = preset.layers[LayerType.ALPHA_UPPER]
        assertNotNull(upperLayer)
        assertEquals(4, upperLayer!!.rows.size)

        // Upper Row 1: 11 keys (Q..{)
        assertEquals(11, upperLayer.rows[0].keys.size)
        assertEquals("फ", upperLayer.rows[0].keys[0].label)
        assertEquals("क्ष्", upperLayer.rows[0].keys[10].label)

        // Upper Row 2: 11 keys (A..")
        assertEquals(11, upperLayer.rows[1].keys.size)
        assertEquals("◌ँ", upperLayer.rows[1].keys[0].label)
        assertEquals("क्", upperLayer.rows[1].keys[2].label)
        assertEquals("भ", upperLayer.rows[1].keys[5].label)
        assertEquals("श्र", upperLayer.rows[1].keys[6].label)
        assertEquals("ज्ञ", upperLayer.rows[1].keys[7].label)

        // Upper Row 3: Shift + 10 keys + Backspace
        assertEquals(12, upperLayer.rows[2].keys.size)
        assertEquals("⇪", upperLayer.rows[2].keys[0].label)
        assertEquals("र्", upperLayer.rows[2].keys[1].label) // Z / reph
    }
}
