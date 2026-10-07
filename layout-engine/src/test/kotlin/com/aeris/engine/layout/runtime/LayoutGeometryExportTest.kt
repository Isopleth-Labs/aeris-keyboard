package com.aeris.engine.layout.runtime

import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.KeyGeometry
import com.aeris.core.model.layout.KeyShape
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.LayerType
import com.aeris.engine.layout.EmergencyLayout
import com.aeris.engine.layout.presets.LayoutPresetRepository
import org.junit.Test
import java.io.File

class LayoutGeometryExportTest {

    @Test
    fun exportLayoutGeometries() {
        val options = LayoutOptions(showNumberRow = false)
        val baseDef = LayoutPresetRepository.getPreset(LayoutPresetId.AERIS_DEFAULT, options)

        val layoutsToExport = linkedMapOf(
            "EmergencyLayout" to EmergencyLayout.alphaLowerLayout,
            "Pixel Calm" to LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER, "en_US", options),
            "Xperia Compact" to compileCustom(
                baseDef.copy(
                    geometry = KeyGeometry(
                        keyHeightDp = 44.0f,
                        horizontalGapDp = 2.0f,
                        verticalGapDp = 3.0f,
                        outerHorizontalPaddingDp = 3.0f,
                        outerVerticalPaddingDp = 3.0f,
                        cornerRadiusDp = 6.0f,
                        keyShape = KeyShape.SOFT_RECT
                    )
                )
            ),
            "BlackBerry Dense" to compileCustom(
                baseDef.copy(
                    geometry = KeyGeometry(
                        keyHeightDp = 42.0f,
                        horizontalGapDp = 1.0f,
                        verticalGapDp = 1.5f,
                        outerHorizontalPaddingDp = 2.0f,
                        outerVerticalPaddingDp = 2.0f,
                        cornerRadiusDp = 4.0f,
                        keyShape = KeyShape.SOFT_RECT
                    )
                )
            ),
            "Precision QWERTY" to compileCustom(
                baseDef.copy(
                    geometry = KeyGeometry(
                        keyHeightDp = 50.0f,
                        horizontalGapDp = 4.0f,
                        verticalGapDp = 4.0f,
                        outerHorizontalPaddingDp = 4.0f,
                        outerVerticalPaddingDp = 4.0f,
                        cornerRadiusDp = 8.0f,
                        keyShape = KeyShape.SOFT_RECT
                    )
                )
            ),
            "Typewriter" to compileCustom(
                baseDef.copy(
                    geometry = KeyGeometry(
                        keyHeightDp = 52.0f,
                        horizontalGapDp = 4.0f,
                        verticalGapDp = 5.0f,
                        outerHorizontalPaddingDp = 6.0f,
                        outerVerticalPaddingDp = 6.0f,
                        cornerRadiusDp = 12.0f,
                        keyShape = KeyShape.CIRCLE
                    )
                )
            )
        )

        val sb = StringBuilder("{\n")
        val layoutEntries = mutableListOf<String>()

        for ((name, layout) in layoutsToExport) {
            val keyEntries = mutableListOf<String>()
            val charKeys = layout.allKeys.filter {
                it.type == KeyType.CHARACTER && !it.commitText.isNullOrEmpty() && it.commitText!!.length == 1 && it.commitText!![0].isLowerCase()
            }
            for (key in charKeys) {
                val ch = key.commitText!!
                val vb = key.visualBounds
                val tb = key.touchBounds
                keyEntries.add(
                    "    \"$ch\": {\n" +
                    "      \"cx\": ${vb.centerX},\n" +
                    "      \"cy\": ${vb.centerY},\n" +
                    "      \"w\": ${vb.width},\n" +
                    "      \"h\": ${vb.height},\n" +
                    "      \"left\": ${vb.left},\n" +
                    "      \"top\": ${vb.top},\n" +
                    "      \"right\": ${vb.right},\n" +
                    "      \"bottom\": ${vb.bottom},\n" +
                    "      \"touch_left\": ${tb.left},\n" +
                    "      \"touch_top\": ${tb.top},\n" +
                    "      \"touch_right\": ${tb.right},\n" +
                    "      \"touch_bottom\": ${tb.bottom}\n" +
                    "    }"
                )
            }
            layoutEntries.add(
                "  \"$name\": {\n" +
                "    \"total_width\": ${layout.bounds.width},\n" +
                "    \"total_height\": ${layout.bounds.height},\n" +
                "    \"keys\": {\n" +
                keyEntries.joinToString(",\n") + "\n" +
                "    }\n" +
                "  }"
            )
        }

        sb.append(layoutEntries.joinToString(",\n"))
        sb.append("\n}\n")

        val outFile = File("scratch/compiled_layout_geometries.json")
        outFile.parentFile.mkdirs()
        outFile.writeText(sb.toString())
        println("Exported ${layoutsToExport.size} compiled layout geometries to ${outFile.absolutePath}")
    }

    private fun compileCustom(def: com.aeris.core.model.layout.LayoutDefinition): com.aeris.core.model.layout.CompiledLayout {
        val validated = LayoutValidator.validate(def).getOrThrow()
        val resolved = LayoutResolver.resolve(validated)[LayerType.ALPHA_LOWER]!!
        val bound = LanguageBindingResolver.bind(resolved, "en_US")
        return LayoutCompiler.compile(bound, def.presetId, "en_US")
    }
}
