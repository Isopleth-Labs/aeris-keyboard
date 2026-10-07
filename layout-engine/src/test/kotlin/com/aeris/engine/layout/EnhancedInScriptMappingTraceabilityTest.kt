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

class EnhancedInScriptMappingTraceabilityTest {

    private fun findProjectRoot(): File {
        var dir = File(System.getProperty("user.dir"))
        while (dir.parentFile != null && !File(dir, "language-packs").exists()) {
            dir = dir.parentFile
        }
        return dir
    }

    @Test
    fun testSourceMapAndMobileMapTraceability() {
        val root = findProjectRoot()
        val sourceMapFile = File(root, "language-packs/hindi/mapping/enhanced-inscript-source-map.json")
        val mobileMapFile = File(root, "language-packs/hindi/mapping/enhanced-inscript-aeris-mobile.json")

        assertTrue("Source map file must exist at ${sourceMapFile.absolutePath}", sourceMapFile.exists())
        assertTrue("Mobile map file must exist at ${mobileMapFile.absolutePath}", mobileMapFile.exists())

        val json = Json { ignoreUnknownKeys = true }
        val sourceObj = json.parseToJsonElement(sourceMapFile.readText()).jsonObject
        val mobileObj = json.parseToJsonElement(mobileMapFile.readText()).jsonObject

        val sourceKeysList = sourceObj["keys"]!!.jsonArray
        val sourceKeyMap = mutableMapOf<String, Pair<String?, String?>>() // standardKey -> Pair(baseOutput, shiftOutput)
        for (k in sourceKeysList) {
            val keyObj = k.jsonObject
            val stdKey = keyObj["standardKey"]!!.jsonPrimitive.content
            val base = keyObj["baseOutput"]?.jsonPrimitive?.content
            val shift = keyObj["shiftOutput"]?.jsonPrimitive?.content
            sourceKeyMap[stdKey] = Pair(base, shift)
        }

        val layers = mobileObj["layers"]!!.jsonObject
        val unshiftedKeys = layers["unshifted"]!!.jsonArray
        val shiftedKeys = layers["shifted"]!!.jsonArray

        // 1. Validate Unshifted Mobile Keys
        for (elem in unshiftedKeys) {
            val k = elem.jsonObject
            val output = k["output"]!!.jsonPrimitive.content
            val prov = k["provenance"]!!.jsonPrimitive.content
            val sourceKey = k["sourceStandardKey"]?.jsonPrimitive?.content

            when (prov) {
                "STANDARD" -> {
                    assertNotNull("STANDARD key '$output' must specify sourceStandardKey", sourceKey)
                    assertTrue("Standard key '$sourceKey' must exist in source map", sourceKeyMap.containsKey(sourceKey))
                    val (base, _) = sourceKeyMap[sourceKey]!!
                    assertEquals("Unshifted output '$output' must match base output of standard key $sourceKey", base, output)
                }
                "PLATFORM_ADAPTATION" -> {
                    assertNotNull("PLATFORM_ADAPTATION key '$output' must specify sourceStandardKey", sourceKey)
                    assertTrue("Standard key '$sourceKey' must exist in source map", sourceKeyMap.containsKey(sourceKey))
                    val reason = k["reason"]?.jsonPrimitive?.content
                    assertTrue("PLATFORM_ADAPTATION key '$output' must have non-blank relocation reason", !reason.isNullOrBlank())
                }
                "AERIS_EXTENSION" -> {
                    val reason = k["reason"]?.jsonPrimitive?.content
                    assertTrue("AERIS_EXTENSION key '$output' must have explicit rationale", !reason.isNullOrBlank())
                }
            }
        }

        // 2. Validate Shifted Mobile Keys
        for (elem in shiftedKeys) {
            val k = elem.jsonObject
            val output = k["output"]!!.jsonPrimitive.content
            val prov = k["provenance"]!!.jsonPrimitive.content
            val sourceKey = k["sourceStandardKey"]?.jsonPrimitive?.content

            when (prov) {
                "STANDARD" -> {
                    assertNotNull("STANDARD shifted key '$output' must specify sourceStandardKey", sourceKey)
                    assertTrue("Standard key '$sourceKey' must exist in source map", sourceKeyMap.containsKey(sourceKey))
                    val (_, shift) = sourceKeyMap[sourceKey]!!
                    assertEquals("Shifted output '$output' must match shift output of standard key $sourceKey", shift, output)
                }
                "PLATFORM_ADAPTATION" -> {
                    assertNotNull("PLATFORM_ADAPTATION shifted key '$output' must specify sourceStandardKey", sourceKey)
                    assertTrue("Standard key '$sourceKey' must exist in source map", sourceKeyMap.containsKey(sourceKey))
                    val reason = k["reason"]?.jsonPrimitive?.content
                    assertTrue("PLATFORM_ADAPTATION shifted key '$output' must have non-blank relocation reason", !reason.isNullOrBlank())
                }
                "AERIS_EXTENSION" -> {
                    val reason = k["reason"]?.jsonPrimitive?.content
                    assertTrue("AERIS_EXTENSION shifted key '$output' must have explicit rationale", !reason.isNullOrBlank())
                }
            }
        }
    }

    @Test
    fun testRuntimePresetMatchesMobileSpecification() {
        val preset = LayoutPresetRepository.getPreset(LayoutPresetId.HINDI_ENHANCED_INSCRIPT)
        val lowerLayer = preset.layers[LayerType.ALPHA_LOWER]
        assertNotNull("Hindi Enhanced InScript lower layer must exist", lowerLayer)

        val upperLayer = preset.layers[LayerType.ALPHA_UPPER]
        assertNotNull("Hindi Enhanced InScript upper layer must exist", upperLayer)

        // Verify Nukta on unshifted row 3
        val lowerRow3 = lowerLayer!!.rows[2]
        val nuktaKey = lowerRow3.keys.firstOrNull { it.commitText == "\u093C" }
        assertNotNull("Nukta key (\\u093C) must be directly accessible on unshifted Row 3", nuktaKey)

        // Verify Danda on utility row
        val bottomRow = lowerLayer.rows[3]
        val dandaKey = bottomRow.keys.firstOrNull { it.commitText == "\u0964" }
        assertNotNull("Danda key (\\u0964) must be directly accessible on utility row", dandaKey)

        // Verify shifted conjunct shortcuts on upper row 3
        val upperRow3 = upperLayer!!.rows[2]
        assertTrue("Upper row 3 must have ज्ञ (\\u091C\\u094D\\u091E)", upperRow3.keys.any { it.commitText == "\u091C\u094D\u091E" })
        assertTrue("Upper row 3 must have त्र (\\u0924\\u094D\\u0930)", upperRow3.keys.any { it.commitText == "\u0924\u094D\u0930" })
        assertTrue("Upper row 3 must have क्ष (\\u0915\\u094D\\u0937)", upperRow3.keys.any { it.commitText == "\u0915\u094D\u0937" })
        assertTrue("Upper row 3 must have श्र (\\u0936\\u094D\\u0930)", upperRow3.keys.any { it.commitText == "\u0936\u094D\u0930" })
    }
}
