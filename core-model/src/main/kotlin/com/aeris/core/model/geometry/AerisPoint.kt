package com.aeris.core.model.geometry

import kotlinx.serialization.Serializable

@Serializable
data class AerisPoint(
    val x: Float,
    val y: Float
) {
    fun distanceTo(other: AerisPoint): Float {
        val dx = x - other.x
        val dy = y - other.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }
}
