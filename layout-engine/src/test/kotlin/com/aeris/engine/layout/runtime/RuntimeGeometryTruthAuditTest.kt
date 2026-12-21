package com.aeris.engine.layout.runtime

import com.aeris.core.model.layout.GeometryProfile
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.LayerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * FAST TRACK F2.18A.3 — RUNTIME GEOMETRY TRUTH AUDIT
 *
 * Exercises the exact production LayoutRuntime pipeline to export the live
 * CompiledLayout geometry as deployed on Nothing Phone 3 (A024: 1260x2800, density=3.0, width=420dp).
 * Produces G1_RUNTIME_KEY_GEOMETRY.csv and G2_RUNTIME_KEY_GEOMETRY.csv.
 */
class RuntimeGeometryTruthAuditTest {

    private val density = 3.0f
    private val physicalScreenWidthPx = 1260f
    private val physicalScreenHeightPx = 2800f
    private val screenWidthDp = physicalScreenWidthPx / density // 420.0 dp

    @Test
    fun auditRuntimeGeometryAndExportCsvs() {
        val profiles = listOf(
            GeometryProfile.G1_BALANCED_DENSE,
            GeometryProfile.G2_ERGO_DENSE
        )

        val reportsDir = File("../reports/keyboard_quality")
        reportsDir.mkdirs()
        val rootDir = File("..")

        for (profile in profiles) {
            val profileCode = if (profile == GeometryProfile.G1_BALANCED_DENSE) "G1" else "G2"

            // 1. Audit multilingual alpha lower layout (with language switch key)
            val multiOptions = LayoutOptions(
                showNumberRow = false,
                showLanguageSwitchKey = true,
                showCommaKey = true,
                showPeriodKey = true,
                geometryProfile = profile,
                enabledLanguageTags = listOf("en-US", "hi-IN"),
                activeLanguageTag = "en-US"
            )
            val multiLayout = LayoutRuntime.getLayout(
                LayoutPresetId.AERIS_DEFAULT,
                LayerType.ALPHA_LOWER,
                "en_US",
                multiOptions
            )
            assertEquals("aeris_default_alpha_lower_en-US", multiLayout.id)

            // 2. Audit standard English alpha lower layout (without language switch key)
            val standardOptions = LayoutOptions(
                showNumberRow = false,
                showLanguageSwitchKey = false,
                showCommaKey = true,
                showPeriodKey = true,
                geometryProfile = profile,
                enabledLanguageTags = listOf("en-US"),
                activeLanguageTag = "en-US"
            )
            val standardLayout = LayoutRuntime.getLayout(
                LayoutPresetId.AERIS_DEFAULT,
                LayerType.ALPHA_LOWER,
                "en_US",
                standardOptions
            )
            assertEquals("aeris_default_alpha_lower_en-US", standardLayout.id)

            // Let's generate the comprehensive CSV for the profile
            val csvContent = buildCsvForProfile(
                profile = profile,
                profileCode = profileCode,
                multiLayout = multiLayout,
                standardLayout = standardLayout
            )

            assertTrue(csvContent.contains(",key_comma,\",\","))
            // Write to both reports directory and workspace root
            val repCsv = File(reportsDir, "${profileCode}_RUNTIME_KEY_GEOMETRY.csv")
            repCsv.writeText(csvContent)
            println("Wrote ${repCsv.absolutePath} (${repCsv.length()} bytes)")

            val rootCsv = File(rootDir, "${profileCode}_RUNTIME_KEY_GEOMETRY.csv")
            rootCsv.writeText(csvContent)
            println("Wrote ${rootCsv.absolutePath} (${rootCsv.length()} bytes)")
        }
    }

    private fun buildCsvForProfile(
        profile: GeometryProfile,
        profileCode: String,
        multiLayout: com.aeris.core.model.layout.CompiledLayout,
        standardLayout: com.aeris.core.model.layout.CompiledLayout
    ): String {
        val sb = StringBuilder()
        // Header
        sb.append(
            "profile,layout_variant,row_index,key_id,primary_label,key_type,is_action,is_modifier," +
            "vis_left_dp,vis_top_dp,vis_right_dp,vis_bottom_dp,vis_width_dp,vis_height_dp,vis_center_x_dp,vis_center_y_dp," +
            "vis_left_px,vis_top_px,vis_right_px,vis_bottom_px,vis_width_px,vis_height_px,vis_center_x_px,vis_center_y_px," +
            "touch_left_dp,touch_top_dp,touch_right_dp,touch_bottom_dp,touch_width_dp,touch_height_dp,touch_center_x_dp,touch_center_y_dp," +
            "touch_left_px,touch_top_px,touch_right_px,touch_bottom_px,touch_width_px,touch_height_px,touch_center_x_px,touch_center_y_px," +
            "pitch_width_dp,pitch_height_dp,pitch_width_px,pitch_height_px,face_pitch_ratio_x,face_pitch_ratio_y,face_area_ratio," +
            "ime_top_padding_dp,ime_rail_height_dp,ime_keybed_height_dp,ime_chin_height_dp,ime_total_height_dp\n"
        )

        fun appendLayout(layout: com.aeris.core.model.layout.CompiledLayout, variantName: String) {
            val layoutW = layout.bounds.width // 1000f
            val layoutH = layout.bounds.height // virtual height, e.g. 638.88f (230dp)
            val keybedHeightDp = layout.keybedHeightDp
            val keybedHeightPx = keybedHeightDp * density // e.g. 690.0px

            val scaleXToPx = physicalScreenWidthPx / layoutW
            val scaleYToPx = keybedHeightPx / layoutH
            val scaleXToDp = screenWidthDp / layoutW
            val scaleYToDp = keybedHeightDp / layoutH

            val topPadDp = 2.0f
            val railHeightDp = 44.0f
            val chinHeightDp = 60f // A024 system area plus 12dp optical clearance
            val totalImeHeightDp = topPadDp + railHeightDp + keybedHeightDp + chinHeightDp

            val keybedOriginYDp = topPadDp + railHeightDp
            val keybedOriginYPx = keybedOriginYDp * density

            for ((rIdx, row) in layout.rows.withIndex()) {
                for (key in row.keys) {
                    val vb = key.visualBounds
                    val tb = key.touchBounds

                    // Visual in dp (within keybed)
                    val vLeftDp = vb.left * scaleXToDp
                    val vTopDp = vb.top * scaleYToDp
                    val vRightDp = vb.right * scaleXToDp
                    val vBottomDp = vb.bottom * scaleYToDp
                    val vWidthDp = vRightDp - vLeftDp
                    val vHeightDp = vBottomDp - vTopDp
                    val vCxDp = (vLeftDp + vRightDp) / 2f
                    val vCyDp = (vTopDp + vBottomDp) / 2f

                    // Visual in px (within keybed)
                    val vLeftPx = vb.left * scaleXToPx
                    val vTopPx = vb.top * scaleYToPx
                    val vRightPx = vb.right * scaleXToPx
                    val vBottomPx = vb.bottom * scaleYToPx
                    val vWidthPx = vRightPx - vLeftPx
                    val vHeightPx = vBottomPx - vTopPx
                    val vCxPx = (vLeftPx + vRightPx) / 2f
                    val vCyPx = (vTopPx + vBottomPx) / 2f

                    // Touch in dp
                    val tLeftDp = tb.left * scaleXToDp
                    val tTopDp = tb.top * scaleYToDp
                    val tRightDp = tb.right * scaleXToDp
                    val tBottomDp = tb.bottom * scaleYToDp
                    val tWidthDp = tRightDp - tLeftDp
                    val tHeightDp = tBottomDp - tTopDp
                    val tCxDp = (tLeftDp + tRightDp) / 2f
                    val tCyDp = (tTopDp + tBottomDp) / 2f

                    // Touch in px
                    val tLeftPx = tb.left * scaleXToPx
                    val tTopPx = tb.top * scaleYToPx
                    val tRightPx = tb.right * scaleXToPx
                    val tBottomPx = tb.bottom * scaleYToPx
                    val tWidthPx = tRightPx - tLeftPx
                    val tHeightPx = tBottomPx - tTopPx
                    val tCxPx = (tLeftPx + tRightPx) / 2f
                    val tCyPx = (tTopPx + tBottomPx) / 2f

                    // Pitch cell is the full touch slot
                    val pitchWidthDp = tWidthDp
                    val pitchHeightDp = tHeightDp
                    val pitchWidthPx = tWidthPx
                    val pitchHeightPx = tHeightPx

                    val ratioX = if (pitchWidthDp > 0f) (vWidthDp / pitchWidthDp) * 100f else 0f
                    val ratioY = if (pitchHeightDp > 0f) (vHeightDp / pitchHeightDp) * 100f else 0f
                    val ratioArea = if (pitchWidthDp > 0f && pitchHeightDp > 0f) ((vWidthDp * vHeightDp) / (pitchWidthDp * pitchHeightDp)) * 100f else 0f

                    val label = key.primaryLabel.orEmpty().replace("\"", "\"\"")

                    sb.append(String.format(
                        Locale.US,
                        "%s,%s,%d,%s,\"%s\",%s,%b,%b," +
                        "%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f," +
                        "%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f," +
                        "%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f," +
                        "%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f," +
                        "%.3f,%.3f,%.2f,%.2f,%.2f%%,%.2f%%,%.2f%%," +
                        "%.1f,%.1f,%.1f,%.1f,%.1f\n",
                        profileCode, variantName, rIdx, key.id.value, label, key.type.name, key.isAction, key.isModifier,
                        vLeftDp, vTopDp, vRightDp, vBottomDp, vWidthDp, vHeightDp, vCxDp, vCyDp,
                        vLeftPx, vTopPx, vRightPx, vBottomPx, vWidthPx, vHeightPx, vCxPx, vCyPx,
                        tLeftDp, tTopDp, tRightDp, tBottomDp, tWidthDp, tHeightDp, tCxDp, tCyDp,
                        tLeftPx, tTopPx, tRightPx, tBottomPx, tWidthPx, tHeightPx, tCxPx, tCyPx,
                        pitchWidthDp, pitchHeightDp, pitchWidthPx, pitchHeightPx, ratioX, ratioY, ratioArea,
                        topPadDp, railHeightDp, keybedHeightDp, chinHeightDp, totalImeHeightDp
                    ))
                }
            }
        }

        appendLayout(multiLayout, "MULTILINGUAL_EN_HI")
        appendLayout(standardLayout, "STANDARD_EN")

        return sb.toString()
    }
}
