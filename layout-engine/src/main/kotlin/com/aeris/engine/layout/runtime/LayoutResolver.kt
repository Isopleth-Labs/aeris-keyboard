package com.aeris.engine.layout.runtime

import com.aeris.core.model.layout.GeometryProfile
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

    fun resolve(
        definition: LayoutDefinition,
        heightPreset: com.aeris.core.model.config.KeyboardHeightPreset =
            com.aeris.core.model.config.KeyboardHeightPreset.STANDARD
    ): Map<LayerType, ResolvedLayer> {
        val geometry = definition.geometry
        val resolvedLayers = mutableMapOf<LayerType, ResolvedLayer>()

        for ((layerType, layerDef) in definition.layers) {
            val rows = layerDef.rows
            val hasNumberRow = rows.size > 4
            val modeGeometry = when {
                // G1 and G2 differ in bottom-row weights. Give both the same face treatment.
                geometry.profile == GeometryProfile.G1_BALANCED_DENSE ||
                    geometry.profile == GeometryProfile.G2_ERGO_DENSE -> geometry.copy(
                    keyHeightDp = when {
                        !hasNumberRow -> 52f
                        geometry.profile == GeometryProfile.G1_BALANCED_DENSE -> 46f
                        else -> 48f
                    },
                    horizontalGapDp = 5f,
                    verticalGapDp = if (hasNumberRow) 8f else 9f,
                    outerHorizontalPaddingDp = 1.35f,
                    outerVerticalPaddingDp = 0f,
                    cornerRadiusDp = 10f
                )
                geometry.horizontalGapDp != 6.0f -> geometry
                else -> {
                    if (hasNumberRow) {
                        geometry.copy(
                            keyHeightDp = 44.67f,
                            verticalGapDp = 9.0f,
                            horizontalGapDp = 6.0f,
                            outerHorizontalPaddingDp = 1.35f,
                            outerVerticalPaddingDp = 0.0f,
                            cornerRadiusDp = 10.0f
                        )
                    } else {
                        geometry.copy(
                            keyHeightDp = 47.0f,
                            verticalGapDp = 12.0f,
                            horizontalGapDp = 6.0f,
                            outerHorizontalPaddingDp = 1.35f,
                            outerVerticalPaddingDp = 0.0f,
                            cornerRadiusDp = 10.0f
                        )
                    }
                }
            }

            val outerH = modeGeometry.outerHorizontalPaddingDp * (VIRTUAL_WIDTH / REFERENCE_WIDTH_DP)
            val usableWidth = VIRTUAL_WIDTH - (outerH * 2)

            val topPaddingDp = modeGeometry.outerVerticalPaddingDp
            val bottomPaddingDp = modeGeometry.outerVerticalPaddingDp

            // A024 trial: ~54dp alphabet pitch, with a shorter digit row when present.
            val totalHeightDp = (if (hasNumberRow) 264f else 216f) * heightPreset.scaleFactor
            val virtualHeight = (totalHeightDp / REFERENCE_WIDTH_DP) * VIRTUAL_WIDTH

            val outerVTop = topPaddingDp * (VIRTUAL_WIDTH / REFERENCE_WIDTH_DP)
            val outerVBottom = bottomPaddingDp * (VIRTUAL_WIDTH / REFERENCE_WIDTH_DP)
            val usableHeight = virtualHeight - outerVTop - outerVBottom
            val totalHeightRatio = rows.sumOf { it.heightRatio.toDouble() }.toFloat().coerceAtLeast(0.1f)

            val resolvedRows = mutableListOf<ResolvedRow>()
            var currentRowY = outerVTop

            for ((rowIndex, rowDef) in rows.withIndex()) {
                val effectiveRatio = when {
                    hasNumberRow && rows.size == 5 -> when (rowIndex) {
                        0 -> 0.8665f
                        4 -> 0.9410f
                        else -> 1.0f
                    }
                    !hasNumberRow && rows.size == 4 -> when (rowIndex) {
                        0 -> 0.8983f
                        3 -> 0.8983f
                        else -> 1.0f
                    }
                    else -> rowDef.heightRatio
                }
                val effectiveTotalRatio = when {
                    hasNumberRow && rows.size == 5 -> 4.8075f
                    !hasNumberRow && rows.size == 4 -> 3.7966f
                    else -> totalHeightRatio
                }
                val rowHeight = (effectiveRatio / effectiveTotalRatio) * usableHeight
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
                geometry = modeGeometry,
                totalWidth = VIRTUAL_WIDTH,
                totalHeight = virtualHeight
            )
        }

        return resolvedLayers
    }
}
