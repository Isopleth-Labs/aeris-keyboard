package com.aeris.engine.layout.runtime

import com.aeris.core.model.layout.KeyDefinition
import com.aeris.core.model.layout.KeyGeometry
import com.aeris.core.model.layout.LayoutDefinition
import com.aeris.core.model.layout.RowDefinition
import com.aeris.core.model.session.LayerType

data class ResolvedKey(
    val definition: KeyDefinition,
    val normalizedX: Float,
    val normalizedY: Float,
    val normalizedWidth: Float,
    val normalizedHeight: Float
)

data class ResolvedRow(
    val rowIndex: Int,
    val keys: List<ResolvedKey>,
    val normalizedY: Float,
    val normalizedHeight: Float
)

data class ResolvedLayer(
    val layerType: LayerType,
    val rows: List<ResolvedRow>,
    val geometry: KeyGeometry,
    val totalWidth: Float = 1000f,
    val totalHeight: Float = 508f
)

object LayoutResolver {

    private const val VIRTUAL_WIDTH = 1000f
    private const val REFERENCE_WIDTH_DP = 360f

    fun resolve(definition: LayoutDefinition): Map<LayerType, ResolvedLayer> {
        val geometry = definition.geometry
        val resolvedLayers = mutableMapOf<LayerType, ResolvedLayer>()

        val outerH = geometry.outerHorizontalPaddingDp * (VIRTUAL_WIDTH / REFERENCE_WIDTH_DP)
        val usableWidth = VIRTUAL_WIDTH - (outerH * 2)

        for ((layerType, layerDef) in definition.layers) {
            val rows = layerDef.rows
            val hasNumberRow = rows.size > 4
            val topPaddingDp = if (hasNumberRow) (geometry.outerVerticalPaddingDp + 3.0f) else geometry.outerVerticalPaddingDp
            val bottomPaddingDp = geometry.outerVerticalPaddingDp

            // Derive virtual height proportionally from row heightRatios, keyHeightDp, gaps, and padding
            val totalKeysHeightDp = rows.sumOf { (geometry.keyHeightDp * it.heightRatio).toDouble() }.toFloat()
            val totalGapsHeightDp = geometry.verticalGapDp * (rows.size - 1).coerceAtLeast(0)
            val totalHeightDp = totalKeysHeightDp + totalGapsHeightDp + topPaddingDp + bottomPaddingDp
            val virtualHeight = (totalHeightDp / REFERENCE_WIDTH_DP) * VIRTUAL_WIDTH

            val outerVTop = topPaddingDp * (VIRTUAL_WIDTH / REFERENCE_WIDTH_DP)
            val outerVBottom = bottomPaddingDp * (VIRTUAL_WIDTH / REFERENCE_WIDTH_DP)
            val usableHeight = virtualHeight - outerVTop - outerVBottom
            val totalHeightRatio = rows.sumOf { it.heightRatio.toDouble() }.toFloat().coerceAtLeast(0.1f)

            val resolvedRows = mutableListOf<ResolvedRow>()
            var currentRowY = outerVTop

            for ((rowIndex, rowDef) in rows.withIndex()) {
                val rowHeight = (rowDef.heightRatio / totalHeightRatio) * usableHeight
                val keys = rowDef.keys
                val totalWeight = keys.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(0.1f)

                val leadInset = rowDef.leadingInsetDp * (VIRTUAL_WIDTH / REFERENCE_WIDTH_DP)
                val trailInset = rowDef.trailingInsetDp * (VIRTUAL_WIDTH / REFERENCE_WIDTH_DP)

                var currentX = outerH + leadInset
                val availableRowWidth = (usableWidth - leadInset - trailInset).coerceAtLeast(1f)
                val resolvedKeys = mutableListOf<ResolvedKey>()

                for (keyDef in keys) {
                    val keyWidth = (keyDef.weight / totalWeight) * availableRowWidth
                    resolvedKeys.add(
                        ResolvedKey(
                            definition = keyDef,
                            normalizedX = currentX,
                            normalizedY = currentRowY,
                            normalizedWidth = keyWidth,
                            normalizedHeight = rowHeight
                        )
                    )
                    currentX += keyWidth
                }

                resolvedRows.add(
                    ResolvedRow(
                        rowIndex = rowIndex,
                        keys = resolvedKeys,
                        normalizedY = currentRowY,
                        normalizedHeight = rowHeight
                    )
                )
                currentRowY += rowHeight
            }

            resolvedLayers[layerType] = ResolvedLayer(
                layerType = layerType,
                rows = resolvedRows,
                geometry = geometry,
                totalWidth = VIRTUAL_WIDTH,
                totalHeight = virtualHeight
            )
        }

        return resolvedLayers
    }
}
