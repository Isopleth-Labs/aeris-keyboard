package com.aeris.engine.touch

import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.CompiledLayout
import kotlin.math.sqrt

class TouchTargetEngine {

    /**
     * Ultra-fast, zero-allocation hit testing that returns the target CompiledKey directly,
     * or null (NO_HIT) for touches outside the keybed interactive envelope or non-key regions.
     *
     * Touch Containment V3.1 Architecture (FAST TRACK F2.18A.1):
     * - Zero heap allocations during hit testing (no iterators, no lambdas, no object wrappers).
     * - Zero arbitrary slop: containment envelopes derived strictly from compiled touch cells and row pitch.
     * - Row isolation via vertical midline boundaries: a touch in Row R resolves strictly to Row R.
     * - Generalized row edge containment: for every row, ROW_TOUCH_MIN_X and ROW_TOUCH_MAX_X are derived
     *   from the outermost non-spacer compiled key cells (firstKey.touchBounds.left, lastKey.touchBounds.right).
     * - Touches outside the compiled row bounds return strictly null (NO_HIT).
     * - Local horizontal midline gutters: the space between adjacent keys partitions locally between
     *   those two neighbors only; never leaks to other rows, Space, or Enter.
     * - Sub-microsecond execution time (< 0.005 ms).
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
        val firstRow = layout.rows[0]
        val lastRow = layout.rows[rowCount - 1]

        // ── 1. Global Keybed Vertical Envelope Check (Derived from compiled row pitch) ──
        val keybedTop = firstRow.bounds.top
        val keybedBottom = lastRow.bounds.bottom

        // Touches above top row (suggestion / tools rail) or below bottom row (system chin) -> NO_HIT
        if (virtY < keybedTop || virtY > keybedBottom) {
            return null
        }

        // ── 2. Identify Target Row by Local Vertical Midline Boundaries ──
        var targetRowIndex = -1
        for (r in 0 until rowCount) {
            val row = layout.rows[r]
            val rowTop = if (r == 0) {
                firstRow.bounds.top
            } else {
                (layout.rows[r - 1].bounds.bottom + row.bounds.top) / 2f
            }
            val rowBottom = if (r == rowCount - 1) {
                lastRow.bounds.bottom
            } else {
                (row.bounds.bottom + layout.rows[r + 1].bounds.top) / 2f
            }

            if (virtY >= rowTop && virtY <= rowBottom) {
                targetRowIndex = r
                break
            }
        }

        if (targetRowIndex < 0) return null

        val targetRow = layout.rows[targetRowIndex]
        val keys = targetRow.keys
        val keyCount = keys.size
        if (keyCount == 0) return null

        // ── 3. Generalized Row Horizontal Envelope Check (Derived from compiled key cells) ──
        var firstValidIdx = 0
        while (firstValidIdx < keyCount && keys[firstValidIdx].type == KeyType.SPACER) {
            firstValidIdx++
        }
        var lastValidIdx = keyCount - 1
        while (lastValidIdx >= 0 && keys[lastValidIdx].type == KeyType.SPACER) {
            lastValidIdx--
        }
        if (firstValidIdx > lastValidIdx) return null

        val firstKey = keys[firstValidIdx]
        val lastKey = keys[lastValidIdx]

        val rowTouchMinX = firstKey.touchBounds.left
        val rowTouchMaxX = lastKey.touchBounds.right

        // Touches outside the compiled row envelope -> strictly NO_HIT
        if (virtX < rowTouchMinX || virtX > rowTouchMaxX) {
            return null
        }

        // ── 4. Pass 1: Direct Visual Keycap Hit ──
        for (c in 0 until keyCount) {
            val key = keys[c]
            if (key.type == KeyType.SPACER) continue
            val vb = key.visualBounds
            if (virtX >= vb.left && virtX <= vb.right && virtY >= vb.top && virtY <= vb.bottom) {
                return key
            }
        }

        // ── 5. Pass 2: Local Gutter Midline Partition (Strictly Local) ──
        // A. Left outer gutter of first valid key (within its touchBounds):
        if (virtX < firstKey.visualBounds.left) {
            return firstKey
        }
        // B. Right outer gutter of last valid key (within its touchBounds):
        if (virtX > lastKey.visualBounds.right) {
            return lastKey
        }

        // C. Internal horizontal gutters between adjacent keys:
        for (c in 0 until keyCount - 1) {
            val keyA = keys[c]
            val keyB = keys[c + 1]
            if (keyA.type == KeyType.SPACER || keyB.type == KeyType.SPACER) continue

            if (virtX >= keyA.visualBounds.right && virtX <= keyB.visualBounds.left) {
                val midX = (keyA.visualBounds.right + keyB.visualBounds.left) / 2f
                return if (virtX <= midX) keyA else keyB
            }
        }

        // D. Vertical gap within key's horizontal column span:
        for (c in 0 until keyCount) {
            val key = keys[c]
            if (key.type == KeyType.SPACER) continue
            val vb = key.visualBounds
            if (virtX >= vb.left && virtX <= vb.right) {
                return key
            }
        }

        // Local fallback strictly within target row only
        var bestKey: CompiledKey? = null
        var minDistance = Float.MAX_VALUE
        for (c in 0 until keyCount) {
            val key = keys[c]
            if (key.type == KeyType.SPACER) continue
            val vb = key.visualBounds
            val dx = virtX - vb.centerX
            val dy = virtY - vb.centerY
            val dist = dx * dx + dy * dy
            if (dist < minDistance) {
                minDistance = dist
                bestKey = key
            }
        }

        return bestKey
    }

    /**
     * Hit tests a physical touch coordinate against the active CompiledLayout and returns
     * an extensive HitTestResult with distance, confidence, slotId, and margins, or null (NO_HIT)
     * if the touch falls outside the keybed interactive envelope.
     */
    fun hitTest(
        physicalX: Float,
        physicalY: Float,
        surfaceWidth: Float,
        surfaceHeight: Float,
        layout: CompiledLayout
    ): HitTestResult? {
        val startNs = System.nanoTime()
        val hitKey = hitTestKey(physicalX, physicalY, surfaceWidth, surfaceHeight, layout) ?: return null

        val scaleX = layout.bounds.width / surfaceWidth
        val scaleY = layout.bounds.height / surfaceHeight

        val virtX = physicalX * scaleX
        val virtY = physicalY * scaleY

        // Locate target row and col index for telemetry
        var hitRow = -1
        var hitCol = -1
        for (r in 0 until layout.rows.size) {
            val row = layout.rows[r]
            val idx = row.keys.indexOfFirst { it.id == hitKey.id }
            if (idx >= 0) {
                hitRow = r
                hitCol = idx
                break
            }
        }

        val vb = hitKey.visualBounds
        val physDx = virtX - vb.centerX
        val physDy = virtY - vb.centerY
        val euclideanDist = sqrt(physDx * physDx + physDy * physDy)

        val isDirectHit = virtX >= vb.left && virtX <= vb.right && virtY >= vb.top && virtY <= vb.bottom
        val confidence = if (isDirectHit) 1.0f else (1.0f - (euclideanDist / vb.width.coerceAtLeast(1f))).coerceIn(0.20f, 0.95f)

        val rowKeyCount = if (hitRow >= 0) layout.rows[hitRow].keys.size else 1
        val isEdge = (hitCol == 0 || hitCol == rowKeyCount - 1)
        val slotId = "ROW_${hitRow + 1}_COL_${hitCol + 1}"

        val nearestMargin = if (hitRow >= 0 && hitCol >= 0) {
            computeNearestNeighborMargin(virtX, virtY, hitRow, hitCol, layout)
        } else 0f

        val endNs = System.nanoTime()

        return HitTestResult(
            key = hitKey,
            distance = euclideanDist,
            confidence = confidence,
            slotId = slotId,
            rowIndex = hitRow,
            colIndex = hitCol,
            isEdgeKey = isEdge,
            offsetX = physDx,
            offsetY = physDy,
            nearestNeighborMargin = nearestMargin,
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
