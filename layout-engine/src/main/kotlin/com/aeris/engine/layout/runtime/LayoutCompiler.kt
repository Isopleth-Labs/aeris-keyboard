package com.aeris.engine.layout.runtime

import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.layout.CompiledRow
import com.aeris.core.model.layout.LayoutPresetId

object LayoutCompiler {

    private const val REFERENCE_WIDTH_DP = 360f

    fun compile(
        resolvedLayer: ResolvedLayer,
        presetId: LayoutPresetId,
        locale: String = "en_US"
    ): CompiledLayout {
        val geometry = resolvedLayer.geometry
        val scale = resolvedLayer.totalWidth / REFERENCE_WIDTH_DP
        val hGap = geometry.horizontalGapDp * scale
        val vGap = geometry.verticalGapDp * scale

        val compiledRows = mutableListOf<CompiledRow>()

        for (row in resolvedLayer.rows) {
            val compiledKeys = mutableListOf<CompiledKey>()

            for (key in row.keys) {
                val fullLeft = key.normalizedX
                val fullTop = key.normalizedY
                val fullRight = key.normalizedX + key.normalizedWidth
                val fullBottom = key.normalizedY + key.normalizedHeight

                // 1. Initial Tile Slot Bounds
                val touchSlotBounds = AerisRect(
                    left = fullLeft,
                    top = fullTop,
                    right = fullRight,
                    bottom = fullBottom
                )

                // 2. Exact Visual Bounds: inset by horizontal & vertical gaps (soft compact keycaps)
                val isFirstRow = row.rowIndex == 0
                val isLastRow = row.rowIndex == resolvedLayer.rows.size - 1

                val visLeft = fullLeft + (hGap / 2f)
                val visTop = if (isFirstRow) fullTop else fullTop + (vGap / 2f)
                val visRight = fullRight - (hGap / 2f)
                val visBottom = if (isLastRow) fullBottom else fullBottom - (vGap / 2f)

                val visualBounds = AerisRect(
                    left = visLeft,
                    top = visTop,
                    right = visRight,
                    bottom = visBottom
                )

                val def = key.definition

                compiledKeys.add(
                    CompiledKey(
                        id = def.id,
                        type = def.type,
                        primaryLabel = def.label,
                        secondaryLabel = def.secondaryLabel,
                        commitText = def.commitText,
                        visualBounds = visualBounds,
                        touchBounds = touchSlotBounds, // TouchTargetEngine expands dynamically
                        isModifier = def.isModifier,
                        isAction = def.isAction,
                        weight = def.weight,
                        longPressVariants = def.longPressVariants,
                        flickSymbol = def.flickSymbol
                    )
                )
            }

            compiledRows.add(
                CompiledRow(
                    rowId = "row_${row.rowIndex}",
                    bounds = AerisRect(
                        left = 0f,
                        top = row.normalizedY,
                        right = resolvedLayer.totalWidth,
                        bottom = row.normalizedY + row.normalizedHeight
                    ),
                    keys = compiledKeys
                )
            )
        }

        return CompiledLayout(
            id = "${presetId.name.lowercase()}_${resolvedLayer.layerType.name.lowercase()}_${locale}",
            name = "${presetId.displayName} ${resolvedLayer.layerType.name}",
            localeTag = locale,
            bounds = AerisRect(0f, 0f, resolvedLayer.totalWidth, resolvedLayer.totalHeight),
            rows = compiledRows,
            cornerRadiusDp = geometry.cornerRadiusDp,
            keybedHeightDp = resolvedLayer.totalHeight / scale
        )
    }
}
