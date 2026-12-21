package com.aeris.ime.debug

import android.content.Context
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.layout.GeometryProfile
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.LayerType
import com.aeris.engine.layout.runtime.LayoutRuntime
import com.aeris.engine.touch.TouchTargetEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * DEBUG-ONLY Runtime Geometry Exporter (FAST TRACK F2.18A.4).
 *
 * Reads the actual CompiledLayout currently consumed by AerisKeyboardSurface.
 * Exports comprehensive geometry metadata in local dp, local px, and screen px.
 *
 * Strict Privacy & Production Invariants:
 * - Debug-only utility; zero customer telemetry; 100% on-device local storage.
 * - Zero reflection or bytecode manipulation.
 * - Reads authoritative CompiledLayout data without heuristic reconstruction.
 */
object RuntimeGeometryExporter {

    private const val TAG = "AerisGeometryExporter"

    // Reference dimensions calibrated for Nothing Phone 3 (A024)
    const val DEFAULT_DISPLAY_WIDTH_PX = 1260
    const val DEFAULT_DISPLAY_HEIGHT_PX = 2800
    const val DEFAULT_DENSITY = 3.0f
    const val DEFAULT_FONT_SCALE = 1.0f

    // Standard Aeris IME vertical zone layout constants
    const val TOP_PAD_DP = 2.0f
    const val RAIL_HEIGHT_DP = 44.0f
    // Fixture default for A024. The service supplies the actual system + optical inset.
    const val DEFAULT_CHIN_DP = 60f

    data class WindowGeometry(
        val displayWidthPx: Int = DEFAULT_DISPLAY_WIDTH_PX,
        val displayHeightPx: Int = DEFAULT_DISPLAY_HEIGHT_PX,
        val density: Float = DEFAULT_DENSITY,
        val fontScale: Float = DEFAULT_FONT_SCALE,
        val screenOriginX: Float = 0f,
        val screenOriginY: Float? = null,
        val railDp: Float = RAIL_HEIGHT_DP,
        val chinDp: Float = DEFAULT_CHIN_DP
    )

    fun exportLayoutToJson(
        layout: CompiledLayout,
        profile: GeometryProfile,
        options: LayoutOptions,
        editorMode: EditorLayoutMode = EditorLayoutMode.TEXT,
        windowGeo: WindowGeometry = WindowGeometry()
    ): JSONObject {
        val root = JSONObject()

        val density = windowGeo.density
        val displayWidthDp = windowGeo.displayWidthPx / density
        val displayHeightDp = windowGeo.displayHeightPx / density

        // Zone measurements
        val railDp = if (editorMode.isKeypad) 0f else windowGeo.railDp
        val totalHeightDp = TOP_PAD_DP + railDp + layout.keybedHeightDp + windowGeo.chinDp
        val topPadPx = TOP_PAD_DP * density
        val railHeightPx = railDp * density
        val keybedHeightPx = layout.keybedHeightDp * density
        val chinHeightPx = windowGeo.chinDp * density
        val totalImeHeightPx = totalHeightDp * density

        val imeWindowTopScreenPx = windowGeo.screenOriginY ?: (windowGeo.displayHeightPx - totalImeHeightPx)
        val imeWindowLeftScreenPx = windowGeo.screenOriginX
        val imeWindowBottomScreenPx = imeWindowTopScreenPx + totalImeHeightPx
        val imeWindowRightScreenPx = imeWindowLeftScreenPx + windowGeo.displayWidthPx

        val keybedTopScreenPx = imeWindowTopScreenPx + topPadPx + railHeightPx
        val keybedBottomScreenPx = keybedTopScreenPx + keybedHeightPx
        val keybedLeftScreenPx = imeWindowLeftScreenPx
        val keybedRightScreenPx = imeWindowRightScreenPx

        val railTopScreenPx = imeWindowTopScreenPx + topPadPx
        val railBottomScreenPx = railTopScreenPx + railHeightPx
        val railLeftScreenPx = imeWindowLeftScreenPx
        val railRightScreenPx = imeWindowRightScreenPx

        val chinTopScreenPx = keybedBottomScreenPx
        val chinBottomScreenPx = chinTopScreenPx + chinHeightPx
        val chinLeftScreenPx = imeWindowLeftScreenPx
        val chinRightScreenPx = imeWindowRightScreenPx

        // Metadata
        root.put("active_geometry_profile", profile.name)
        root.put("active_language", options.activeLanguageTag)
        root.put("editor_mode", editorMode.name)
        root.put("resolved_layout_id", layout.id)
        root.put("display_width_px", windowGeo.displayWidthPx)
        root.put("display_height_px", windowGeo.displayHeightPx)
        root.put("display_width_dp", displayWidthDp)
        root.put("display_height_dp", displayHeightDp)
        root.put("density", density)
        root.put("font_scale", windowGeo.fontScale)

        // IME Window Bounds
        val imeBoundsObj = JSONObject().apply {
            put("local_dp", rectJson(0f, 0f, displayWidthDp, totalHeightDp))
            put("local_px", rectJson(0f, 0f, windowGeo.displayWidthPx.toFloat(), totalImeHeightPx))
            put("screen_px", rectJson(imeWindowLeftScreenPx, imeWindowTopScreenPx, imeWindowRightScreenPx, imeWindowBottomScreenPx))
        }
        root.put("actual_ime_window_bounds", imeBoundsObj)

        // Keybed Origin
        val keybedOriginObj = JSONObject().apply {
            put("local_dp", pointJson(0f, TOP_PAD_DP + railDp))
            put("local_px", pointJson(0f, topPadPx + railHeightPx))
            put("screen_px", pointJson(keybedLeftScreenPx, keybedTopScreenPx))
        }
        root.put("keybed_origin", keybedOriginObj)

        // Keybed Interactive Bounds
        val keybedBoundsObj = JSONObject().apply {
            put("local_dp", rectJson(0f, 0f, displayWidthDp, layout.keybedHeightDp))
            put("local_px", rectJson(0f, 0f, windowGeo.displayWidthPx.toFloat(), keybedHeightPx))
            put("screen_px", rectJson(keybedLeftScreenPx, keybedTopScreenPx, keybedRightScreenPx, keybedBottomScreenPx))
        }
        root.put("keybed_interactive_bounds", keybedBoundsObj)

        // Candidate Rail Bounds
        val railBoundsObj = JSONObject().apply {
            put("local_dp", rectJson(0f, TOP_PAD_DP, displayWidthDp, TOP_PAD_DP + railDp))
            put("local_px", rectJson(0f, topPadPx, windowGeo.displayWidthPx.toFloat(), topPadPx + railHeightPx))
            put("screen_px", rectJson(railLeftScreenPx, railTopScreenPx, railRightScreenPx, railBottomScreenPx))
        }
        root.put("candidate_rail_bounds", railBoundsObj)

        // System Safe Inset Bounds (Chin)
        val chinBoundsObj = JSONObject().apply {
            put("local_dp", rectJson(0f, TOP_PAD_DP + railDp + layout.keybedHeightDp, displayWidthDp, totalHeightDp))
            put("local_px", rectJson(0f, topPadPx + railHeightPx + keybedHeightPx, windowGeo.displayWidthPx.toFloat(), totalImeHeightPx))
            put("screen_px", rectJson(chinLeftScreenPx, chinTopScreenPx, chinRightScreenPx, chinBottomScreenPx))
        }
        root.put("system_safe_inset_bounds", chinBoundsObj)

        // Scale factors from virtual layout coordinates (1000 x 638.88) to local keybed px
        val layoutW = layout.bounds.width.coerceAtLeast(1f)
        val layoutH = layout.bounds.height.coerceAtLeast(1f)
        val scaleXToLocalPx = windowGeo.displayWidthPx / layoutW
        val scaleYToLocalPx = keybedHeightPx / layoutH
        val scaleXToLocalDp = displayWidthDp / layoutW
        val scaleYToLocalDp = layout.keybedHeightDp / layoutH

        // Enumerate every key
        val keysArray = JSONArray()
        var totalKeyCount = 0

        for (row in layout.rows) {
            for (key in row.keys) {
                totalKeyCount++
                val vb = key.visualBounds
                val tb = key.touchBounds

                // Local dp (within keybed)
                val vLeftDp = vb.left * scaleXToLocalDp
                val vTopDp = vb.top * scaleYToLocalDp
                val vRightDp = vb.right * scaleXToLocalDp
                val vBottomDp = vb.bottom * scaleYToLocalDp

                // Local px (within keybed)
                val vLeftPx = vb.left * scaleXToLocalPx
                val vTopPx = vb.top * scaleYToLocalPx
                val vRightPx = vb.right * scaleXToLocalPx
                val vBottomPx = vb.bottom * scaleYToLocalPx

                // Screen px
                val vLeftScreenPx = keybedLeftScreenPx + vLeftPx
                val vTopScreenPx = keybedTopScreenPx + vTopPx
                val vRightScreenPx = keybedLeftScreenPx + vRightPx
                val vBottomScreenPx = keybedTopScreenPx + vBottomPx

                // Touch Bounds in local dp
                val tLeftDp = tb.left * scaleXToLocalDp
                val tTopDp = tb.top * scaleYToLocalDp
                val tRightDp = tb.right * scaleXToLocalDp
                val tBottomDp = tb.bottom * scaleYToLocalDp

                // Touch Bounds in local px
                val tLeftPx = tb.left * scaleXToLocalPx
                val tTopPx = tb.top * scaleYToLocalPx
                val tRightPx = tb.right * scaleXToLocalPx
                val tBottomPx = tb.bottom * scaleYToLocalPx

                // Touch Bounds in screen px
                val tLeftScreenPx = keybedLeftScreenPx + tLeftPx
                val tTopScreenPx = keybedTopScreenPx + tTopPx
                val tRightScreenPx = keybedLeftScreenPx + tRightPx
                val tBottomScreenPx = keybedTopScreenPx + tBottomPx

                // Center coordinates
                val cXLocalDp = (tLeftDp + tRightDp) / 2f
                val cYLocalDp = (tTopDp + tBottomDp) / 2f
                val cXLocalPx = (tLeftPx + tRightPx) / 2f
                val cYLocalPx = (tTopPx + tBottomPx) / 2f
                val cXScreenPx = keybedLeftScreenPx + cXLocalPx
                val cYScreenPx = keybedTopScreenPx + cYLocalPx

                val pitchWidthDp = tRightDp - tLeftDp
                val pitchHeightDp = tBottomDp - tTopDp
                val pitchWidthPx = tRightPx - tLeftPx
                val pitchHeightPx = tBottomPx - tTopPx
                val visWidthDp = vRightDp - vLeftDp
                val visHeightDp = vBottomDp - vTopDp

                val widthRatio = if (pitchWidthDp > 0f) (visWidthDp / pitchWidthDp) * 100f else 0f
                val heightRatio = if (pitchHeightDp > 0f) (visHeightDp / pitchHeightDp) * 100f else 0f
                val areaRatio = if (pitchWidthDp > 0f && pitchHeightDp > 0f) ((visWidthDp * visHeightDp) / (pitchWidthDp * pitchHeightDp)) * 100f else 0f

                val keyObj = JSONObject().apply {
                    put("key_id", key.id.value)
                    put("primary_label", key.primaryLabel ?: "")
                    put("row_id", row.rowId)
                    put("key_type", key.type.name)
                    put("is_action", key.isAction)
                    put("is_modifier", key.isModifier)
                    put("weight", key.weight)

                    put("visual_bounds", JSONObject().apply {
                        put("local_dp", rectJson(vLeftDp, vTopDp, vRightDp, vBottomDp))
                        put("local_px", rectJson(vLeftPx, vTopPx, vRightPx, vBottomPx))
                        put("screen_px", rectJson(vLeftScreenPx, vTopScreenPx, vRightScreenPx, vBottomScreenPx))
                    })

                    put("touch_bounds", JSONObject().apply {
                        put("local_dp", rectJson(tLeftDp, tTopDp, tRightDp, tBottomDp))
                        put("local_px", rectJson(tLeftPx, tTopPx, tRightPx, tBottomPx))
                        put("screen_px", rectJson(tLeftScreenPx, tTopScreenPx, tRightScreenPx, tBottomScreenPx))
                    })

                    put("compiled_pitch_cell", JSONObject().apply {
                        put("width_dp", round3(pitchWidthDp))
                        put("height_dp", round3(pitchHeightDp))
                        put("width_px", round2(pitchWidthPx))
                        put("height_px", round2(pitchHeightPx))
                    })

                    put("effective_center", JSONObject().apply {
                        put("local_dp", pointJson(cXLocalDp, cYLocalDp))
                        put("local_px", pointJson(cXLocalPx, cYLocalPx))
                        put("screen_px", pointJson(cXScreenPx, cYScreenPx))
                    })

                    put("face_to_pitch_ratio_percent", JSONObject().apply {
                        put("width_ratio", round2(widthRatio))
                        put("height_ratio", round2(heightRatio))
                        put("area_ratio", round2(areaRatio))
                    })
                }
                keysArray.put(keyObj)
            }
        }

        root.put("total_key_count", totalKeyCount)
        root.put("keys", keysArray)

        return root
    }

    /**
     * Samples effective touch ownership across Z0, Z1, Z2, Z3 using the real TouchTargetEngine.
     */
    fun auditEffectiveTouchOwnership(
        layout: CompiledLayout,
        surfaceWidthPx: Float = DEFAULT_DISPLAY_WIDTH_PX.toFloat(),
        surfaceHeightPx: Float = (layout.keybedHeightDp * DEFAULT_DENSITY)
    ): JSONObject {
        val engine = TouchTargetEngine()
        val result = JSONObject()

        // 1. Z0 Top Envelope check (touches above keybed)
        val tapAboveKeybed = engine.hitTestKey(surfaceWidthPx / 2f, -10f, surfaceWidthPx, surfaceHeightPx, layout)
        result.put("z0_above_keybed_hit", tapAboveKeybed?.id?.value ?: "NO_HIT")

        // 2. Z0 Bottom Chin check (touches below keybed)
        val tapBelowKeybed = engine.hitTestKey(surfaceWidthPx / 2f, surfaceHeightPx + 15f, surfaceWidthPx, surfaceHeightPx, layout)
        result.put("z0_below_keybed_hit", tapBelowKeybed?.id?.value ?: "NO_HIT")

        // 3. Row 1 Exterior Margins check (Blank inset left of 'A' and right of 'L')
        val row1 = layout.rows.getOrNull(1)
        if (row1 != null && row1.keys.isNotEmpty()) {
            val scaleX = surfaceWidthPx / layout.bounds.width
            val scaleY = surfaceHeightPx / layout.bounds.height
            val firstKeyLeftPx = row1.keys.first().touchBounds.left * scaleX
            val lastKeyRightPx = row1.keys.last().touchBounds.right * scaleX
            val row1CenterYPx = ((row1.bounds.top + row1.bounds.bottom) / 2f) * scaleY

            // Tap into left blank inset (e.g. at 5px)
            val tapLeftInset = engine.hitTestKey(firstKeyLeftPx - 5f, row1CenterYPx, surfaceWidthPx, surfaceHeightPx, layout)
            result.put("z1_row1_left_margin_hit", tapLeftInset?.id?.value ?: "NO_HIT")

            // Tap into right blank inset
            val tapRightInset = engine.hitTestKey(lastKeyRightPx + 5f, row1CenterYPx, surfaceWidthPx, surfaceHeightPx, layout)
            result.put("z1_row1_right_margin_hit", tapRightInset?.id?.value ?: "NO_HIT")
        }

        // 4. Bottom row critical boundary scans
        val row3 = layout.rows.getOrNull(3)
        if (row3 != null && row3.keys.isNotEmpty()) {
            val scaleX = surfaceWidthPx / layout.bounds.width
            val scaleY = surfaceHeightPx / layout.bounds.height
            val row3CenterYPx = ((row3.bounds.top + row3.bounds.bottom) / 2f) * scaleY

            val commaKey = row3.keys.find { it.id.value == "key_comma" }
            val spaceKey = row3.keys.find { it.id.value == "key_space" }
            val periodKey = row3.keys.find { it.id.value == "key_period" }
            val enterKey = row3.keys.find { it.id.value == "key_enter" }
            val globeKey = row3.keys.find { it.id.value == "key_globe" }

            // Comma - Space boundary search
            if (commaKey != null && spaceKey != null) {
                val boundaryX = findTransitionBoundary(
                    engine, surfaceWidthPx, surfaceHeightPx, layout, row3CenterYPx,
                    commaKey.touchBounds.left * scaleX, spaceKey.touchBounds.right * scaleX
                )
                result.put("comma_space_boundary_px", round2(boundaryX))
                result.put("comma_space_boundary_dp", round3(boundaryX / DEFAULT_DENSITY))
            }

            // Space - Period boundary search
            if (spaceKey != null && periodKey != null) {
                val boundaryX = findTransitionBoundary(
                    engine, surfaceWidthPx, surfaceHeightPx, layout, row3CenterYPx,
                    spaceKey.touchBounds.left * scaleX, periodKey.touchBounds.right * scaleX
                )
                result.put("space_period_boundary_px", round2(boundaryX))
                result.put("space_period_boundary_dp", round3(boundaryX / DEFAULT_DENSITY))
            }

            // Globe - Comma boundary search
            if (globeKey != null && commaKey != null) {
                val boundaryX = findTransitionBoundary(
                    engine, surfaceWidthPx, surfaceHeightPx, layout, row3CenterYPx,
                    globeKey.touchBounds.left * scaleX, commaKey.touchBounds.right * scaleX
                )
                result.put("globe_comma_boundary_px", round2(boundaryX))
                result.put("globe_comma_boundary_dp", round3(boundaryX / DEFAULT_DENSITY))
            }

            // Period - Enter boundary search
            if (periodKey != null && enterKey != null) {
                val boundaryX = findTransitionBoundary(
                    engine, surfaceWidthPx, surfaceHeightPx, layout, row3CenterYPx,
                    periodKey.touchBounds.left * scaleX, enterKey.touchBounds.right * scaleX
                )
                result.put("period_enter_boundary_px", round2(boundaryX))
                result.put("period_enter_boundary_dp", round3(boundaryX / DEFAULT_DENSITY))
            }
        }

        return result
    }

    private fun findTransitionBoundary(
        engine: TouchTargetEngine,
        width: Float,
        height: Float,
        layout: CompiledLayout,
        y: Float,
        xMin: Float,
        xMax: Float
    ): Float {
        var low = xMin
        var high = xMax
        val initialKey = engine.hitTestKey(low, y, width, height, layout)?.id?.value ?: return low
        for (i in 0 until 20) { // binary search to < 0.05px precision
            val mid = (low + high) / 2f
            val hit = engine.hitTestKey(mid, y, width, height, layout)?.id?.value
            if (hit == initialKey) {
                low = mid
            } else {
                high = mid
            }
        }
        return (low + high) / 2f
    }

    private fun rectJson(l: Float, t: Float, r: Float, b: Float): JSONObject {
        return JSONObject().apply {
            put("left", round3(l))
            put("top", round3(t))
            put("right", round3(r))
            put("bottom", round3(b))
            put("width", round3(r - l))
            put("height", round3(b - t))
        }
    }

    private fun pointJson(x: Float, y: Float): JSONObject {
        return JSONObject().apply {
            put("x", round3(x))
            put("y", round3(y))
        }
    }

    private fun round2(v: Float): Double = String.format(Locale.US, "%.2f", v).toDouble()
    private fun round3(v: Float): Double = String.format(Locale.US, "%.3f", v).toDouble()
}
