package com.aeris.ime.debug

import com.aeris.core.model.layout.GeometryProfile
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.LayerType
import com.aeris.engine.layout.runtime.LayoutRuntime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RuntimeGeometryExporterTest {

    @Test
    fun profilesHaveIndependentFilesAndNumberRowDoesNotShiftAuditTargets() {
        assertEquals(listOf("G0", "G1", "G2").map { "${it}_LIVE_COMPILED_LAYOUT.json" },
            GeometryProfile.entries.map(RuntimeGeometryExporter::fileName))
        for (numbers in listOf(true, false)) {
            val options = LayoutOptions(showNumberRow = numbers, showLanguageSwitchKey = true,
                showEmojiKey = false, enabledLanguageTags = listOf("en-US", "hi-IN"))
            val layout = LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER, options = options)
            val report = RuntimeGeometryExporter.auditEffectiveTouchOwnership(layout, 1000f, layout.keybedHeightDp * 2.5f, 2.5f)
            assertEquals("NO_HIT", report.getString("z1_row1_left_margin_hit"))
            assertEquals("NO_HIT", report.getString("z1_row1_right_margin_hit"))
            for (pair in listOf("comma_space", "space_period", "globe_comma", "period_enter")) {
                val px = report.getDouble("${pair}_boundary_px")
                assertEquals(px / 2.5, report.getDouble("${pair}_boundary_dp"), 0.004)
                val key = layout.allKeys.first { it.id.value == "key_" + pair.substringBefore('_') }
                assertEquals(key.touchBounds.right * 1000.0 / layout.bounds.width, px, 0.05)
            }
        }
    }

    @Test
    fun testExportG1AndG2LiveCompiledLayouts() {
        val rootDir = File(".").canonicalFile

        // 1. G1 Profile
        val g1Options = LayoutOptions(
            activeLanguageTag = "en-US",
            enabledLanguageTags = listOf("en-US", "hi-IN"),
            geometryProfile = GeometryProfile.G1_BALANCED_DENSE
        )
        val g1Layout = LayoutRuntime.getLayout(
            presetId = LayoutPresetId.AERIS_DEFAULT,
            layerType = LayerType.ALPHA_LOWER,
            options = g1Options
        )
        assertNotNull("G1 layout must not be null", g1Layout)

        val g1Json = RuntimeGeometryExporter.exportLayoutToJson(
            layout = g1Layout,
            profile = GeometryProfile.G1_BALANCED_DENSE,
            options = g1Options,
            editorMode = EditorLayoutMode.TEXT
        )
        val g1Ownership = RuntimeGeometryExporter.auditEffectiveTouchOwnership(g1Layout)
        g1Json.put("effective_touch_ownership", g1Ownership)

        val g1File = File(rootDir, "G1_LIVE_COMPILED_LAYOUT.json")
        g1File.writeText(g1Json.toString(2))
        assertTrue("G1 json file must exist", g1File.exists())
        assertEquals("G1 key count must be 34", 34, g1Json.getInt("total_key_count"))

        // 2. G2 Profile
        val g2Options = LayoutOptions(
            activeLanguageTag = "en-US",
            enabledLanguageTags = listOf("en-US", "hi-IN"),
            geometryProfile = GeometryProfile.G2_ERGO_DENSE
        )
        val g2Layout = LayoutRuntime.getLayout(
            presetId = LayoutPresetId.AERIS_DEFAULT,
            layerType = LayerType.ALPHA_LOWER,
            options = g2Options
        )
        assertNotNull("G2 layout must not be null", g2Layout)

        val g2Json = RuntimeGeometryExporter.exportLayoutToJson(
            layout = g2Layout,
            profile = GeometryProfile.G2_ERGO_DENSE,
            options = g2Options,
            editorMode = EditorLayoutMode.TEXT
        )
        val g2Ownership = RuntimeGeometryExporter.auditEffectiveTouchOwnership(g2Layout)
        g2Json.put("effective_touch_ownership", g2Ownership)

        val g2File = File(rootDir, "G2_LIVE_COMPILED_LAYOUT.json")
        g2File.writeText(g2Json.toString(2))
        assertTrue("G2 json file must exist", g2File.exists())
        assertEquals("G2 key count must be 34", 34, g2Json.getInt("total_key_count"))

        // 3. Mathematical consistency assertions
        assertEquals("G1 profile tag", "G1_BALANCED_DENSE", g1Json.getString("active_geometry_profile"))
        assertEquals("G2 profile tag", "G2_ERGO_DENSE", g2Json.getString("active_geometry_profile"))
    }
}
