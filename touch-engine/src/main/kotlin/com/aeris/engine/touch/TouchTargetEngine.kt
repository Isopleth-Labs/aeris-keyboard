package com.aeris.engine.touch

import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.CompiledLayout
import kotlin.math.sqrt

class TouchTargetEngine {

    /**
     * Hit tests a physical touch coordinate against the active CompiledLayout.
     * Scales touch (x, y) from physical view surface bounds to virtual layout coordinates.
     *
     * Touch Resolution V2 Architecture:
     * - Zero heap allocations during hit testing (no iterators, no lambdas, no object wrappers).
     * - Preserves visualBounds != touchBounds invariant.
     * - Pass 1: Direct Visual Hit Test inside keycap visualBounds.
     * - Pass 2: Midpoint Voronoi & Normalized Elliptical Boundary Resolution for gaps, bezels, and boundaries.
     *   Eliminates arbitrary row-order / column-order precedence biases.
     * - Sub-millisecond execution time (< 0.05 ms).
     */
    /**
     * Ultra-fast, zero-allocation hit testing that returns the target CompiledKey directly
     * without creating a HitTestResult wrapper object or computing unnecessary telemetry margins.
     */
    fun hitTestKey(
        physicalX: Float,
        physicalY: Float,
        surfaceWidth: Float,
        surfaceHeight: Float,
        layout: CompiledLayout
    ): CompiledKey? {
        if (surfaceWidth <= 0f || surfaceHeight <= 0f || layout.rows.isEmpty()) return null

        val scaleX = layout.bounds.width / surfaceWidth
        val scaleY = layout.bounds.height / surfaceHeight

        val virtX = physicalX * scaleX
        val virtY = physicalY * scaleY

        val rowCount = layout.rows.size

        // Pass 1: Direct Visual Keycap Hit
        for (r in 0 until rowCount) {
            val row = layout.rows[r]
            val keyCount = row.keys.size
            for (c in 0 until keyCount) {
                val key = row.keys[c]
                if (key.type == KeyType.SPACER) continue

                val vb = key.visualBounds
                if (virtX >= vb.left && virtX <= vb.right && virtY >= vb.top && virtY <= vb.bottom) {
                    return key
                }
            }
        }

        // Pass 2: Midpoint Voronoi & Normalized Elliptical Distance Resolution
        var bestKey: CompiledKey? = null
        var minNormDistSq = Float.MAX_VALUE

        for (r in 0 until rowCount) {
            val row = layout.rows[r]
            val keyCount = row.keys.size
            for (c in 0 until keyCount) {
                val key = row.keys[c]
                if (key.type == KeyType.SPACER) continue

                val vb = key.visualBounds
                val halfW = (vb.width / 2f).coerceAtLeast(1f)
                val halfH = (vb.height / 2f).coerceAtLeast(1f)

                val dxNorm = (virtX - vb.centerX) / halfW
                val dyNorm = (virtY - vb.centerY) / halfH
                val normDistSq = dxNorm * dxNorm + dyNorm * dyNorm

                if (normDistSq < minNormDistSq) {
                    minNormDistSq = normDistSq
                    bestKey = key
                }
            }
        }

        return bestKey
    }

    fun hitTest(
        physicalX: Float,
        physicalY: Float,
        surfaceWidth: Float,
        surfaceHeight: Float,
        layout: CompiledLayout
    ): HitTestResult? {
        val startNs = System.nanoTime()
        if (surfaceWidth <= 0f || surfaceHeight <= 0f || layout.rows.isEmpty()) return null

        val scaleX = layout.bounds.width / surfaceWidth
        val scaleY = layout.bounds.height / surfaceHeight

        val virtX = physicalX * scaleX
        val virtY = physicalY * scaleY

        val rowCount = layout.rows.size

        // ── 1. Pass 1: Unambiguous Direct Visual Keycap Hit ──
        for (r in 0 until rowCount) {
            val row = layout.rows[r]
            val keyCount = row.keys.size
            for (c in 0 until keyCount) {
                val key = row.keys[c]
                if (key.type == KeyType.SPACER) continue

                val vb = key.visualBounds
                if (virtX >= vb.left && virtX <= vb.right && virtY >= vb.top && virtY <= vb.bottom) {
                    val cx = vb.centerX
                    val cy = vb.centerY
                    val isEdge = (c == 0 || c == keyCount - 1)
                    val slotId = "ROW_${r + 1}_COL_${c + 1}"

                    val nearestMargin = computeNearestNeighborMargin(virtX, virtY, r, c, layout)
                    val endNs = System.nanoTime()

                    return HitTestResult(
                        key = key,
                        distance = 0f,
                        confidence = 1.0f,
                        slotId = slotId,
                        rowIndex = r,
                        colIndex = c,
                        isEdgeKey = isEdge,
                        offsetX = virtX - cx,
                        offsetY = virtY - cy,
                        nearestNeighborMargin = nearestMargin,
                        resolutionLatencyNs = endNs - startNs
                    )
                }
            }
        }

        // ── 2. Pass 2: Midpoint Voronoi & Normalized Elliptical Distance Resolution ──
        // For inter-key visual gaps, bezel edges, and outer padding:
        // Evaluate continuous spatial proximity normalized by keycap dimensions.
        var bestKey: CompiledKey? = null
        var bestRow = 0
        var bestCol = 0
        var minNormDistSq = Float.MAX_VALUE
        var secondMinNormDistSq = Float.MAX_VALUE

        for (r in 0 until rowCount) {
            val row = layout.rows[r]
            val keyCount = row.keys.size
            for (c in 0 until keyCount) {
                val key = row.keys[c]
                if (key.type == KeyType.SPACER) continue

                val vb = key.visualBounds
                val halfW = (vb.width / 2f).coerceAtLeast(1f)
                val halfH = (vb.height / 2f).coerceAtLeast(1f)

                // Normalized elliptical distance components
                val dxNorm = (virtX - vb.centerX) / halfW
                val dyNorm = (virtY - vb.centerY) / halfH
                val normDistSq = dxNorm * dxNorm + dyNorm * dyNorm

                if (normDistSq < minNormDistSq) {
                    secondMinNormDistSq = minNormDistSq
                    minNormDistSq = normDistSq
                    bestKey = key
                    bestRow = r
                    bestCol = c
                } else if (normDistSq < secondMinNormDistSq) {
                    secondMinNormDistSq = normDistSq
                }
            }
        }

        if (bestKey == null) return null

        val minNormDist = sqrt(minNormDistSq)
        val secondMinNormDist = if (secondMinNormDistSq < Float.MAX_VALUE) sqrt(secondMinNormDistSq) else (minNormDist + 1.0f)
        val margin = (secondMinNormDist - minNormDist).coerceAtLeast(0f)

        // Physical Euclidean distance for telemetry
        val physDx = virtX - bestKey.visualBounds.centerX
        val physDy = virtY - bestKey.visualBounds.centerY
        val euclideanDist = sqrt(physDx * physDx + physDy * physDy)

        val confidence = (1.0f - (minNormDist / 2.5f)).coerceIn(0.15f, 0.95f)
        val isEdge = (bestCol == 0 || bestCol == layout.rows[bestRow].keys.size - 1)
        val slotId = "ROW_${bestRow + 1}_COL_${bestCol + 1}"
        val endNs = System.nanoTime()

        return HitTestResult(
            key = bestKey,
            distance = euclideanDist,
            confidence = confidence,
            slotId = slotId,
            rowIndex = bestRow,
            colIndex = bestCol,
            isEdgeKey = isEdge,
            offsetX = physDx,
            offsetY = physDy,
            nearestNeighborMargin = margin,
            resolutionLatencyNs = endNs - startNs
        )
    }

    private fun computeNearestNeighborMargin(
        virtX: Float,
        virtY: Float,
        hitRow: Int,
        hitCol: Int,
        layout: CompiledLayout
    ): Float {
        var secondMinDist = Float.MAX_VALUE
        val rowCount = layout.rows.size
        for (r in 0 until rowCount) {
            val row = layout.rows[r]
            val keyCount = row.keys.size
            for (c in 0 until keyCount) {
                if (r == hitRow && c == hitCol) continue
                val key = row.keys[c]
                if (key.type == KeyType.SPACER) continue

                val dx = virtX - key.visualBounds.centerX
                val dy = virtY - key.visualBounds.centerY
                val d = sqrt(dx * dx + dy * dy)
                if (d < secondMinDist) {
                    secondMinDist = d
                }
            }
        }
        val hitKey = layout.rows[hitRow].keys[hitCol]
        val hdx = virtX - hitKey.visualBounds.centerX
        val hdy = virtY - hitKey.visualBounds.centerY
        val hitDist = sqrt(hdx * hdx + hdy * hdy)
        return if (secondMinDist < Float.MAX_VALUE) (secondMinDist - hitDist).coerceAtLeast(0f) else 20f
    }
}
