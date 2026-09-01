package com.aeris.engine.touch

import com.aeris.core.model.geometry.AerisPoint
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.layout.CompiledLayout

class TouchTargetEngine {

    /**
     * Hit tests a physical touch coordinate against the active CompiledLayout.
     * Scales touch (x, y) from physical view surface bounds to virtual layout coordinates.
     */
    fun hitTest(
        physicalX: Float,
        physicalY: Float,
        surfaceWidth: Float,
        surfaceHeight: Float,
        layout: CompiledLayout
    ): HitTestResult? {
        if (surfaceWidth <= 0f || surfaceHeight <= 0f) return null

        val scaleX = layout.bounds.width / surfaceWidth
        val scaleY = layout.bounds.height / surfaceHeight

        val virtX = physicalX * scaleX
        val virtY = physicalY * scaleY
        val virtPoint = AerisPoint(virtX, virtY)

        val allKeys = layout.allKeys
        if (allKeys.isEmpty()) return null

        // 1. Direct Hit Test on Touch Bounds
        for (key in allKeys) {
            if (key.touchBounds.contains(virtPoint)) {
                return HitTestResult(
                    key = key,
                    distance = 0f,
                    confidence = 1.0f
                )
            }
        }

        // 2. Zero-Dead-Zone Nearest Key Resolution
        var closestKey: CompiledKey = allKeys.first()
        var minDistance = Float.MAX_VALUE

        for (key in allKeys) {
            val center = AerisPoint(key.visualBounds.centerX, key.visualBounds.centerY)
            val dist = virtPoint.distanceTo(center)
            if (dist < minDistance) {
                minDistance = dist
                closestKey = key
            }
        }

        val maxAllowedDistance = layout.bounds.height / 2f
        val confidence = (1.0f - (minDistance / maxAllowedDistance)).coerceIn(0.1f, 0.99f)

        return HitTestResult(
            key = closestKey,
            distance = minDistance,
            confidence = confidence
        )
    }
}
