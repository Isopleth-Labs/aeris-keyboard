package com.aeris.engine.touch

import com.aeris.core.model.key.CompiledKey

data class HitTestResult(
    val key: CompiledKey,
    val distance: Float,
    val confidence: Float,
    val slotId: String = "",
    val rowIndex: Int = 0,
    val colIndex: Int = 0,
    val isEdgeKey: Boolean = false,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val nearestNeighborMargin: Float = 0f,
    val resolutionLatencyNs: Long = 0L
)
