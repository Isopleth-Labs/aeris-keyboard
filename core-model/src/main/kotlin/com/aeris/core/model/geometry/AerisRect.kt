package com.aeris.core.model.geometry

import kotlinx.serialization.Serializable

@Serializable
data class AerisRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    fun contains(point: AerisPoint): Boolean {
        return point.x in left..right && point.y in top..bottom
    }

    fun contains(x: Float, y: Float): Boolean {
        return x in left..right && y in top..bottom
    }

    fun expanded(dx: Float, dy: Float): AerisRect {
        return AerisRect(
            left = left - dx,
            top = top - dy,
            right = right + dx,
            bottom = bottom + dy
        )
    }
}
