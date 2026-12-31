package com.aeris.core.model.geometry

import kotlinx.serialization.Serializable

@Serializable
data class AerisPolygon(
    val vertices: List<AerisPoint>
) {
    /**
     * Standard Ray Casting algorithm for point-in-polygon hit-testing.
     */
    fun contains(point: AerisPoint): Boolean {
        if (vertices.size < 3) return false
        var inside = false
        var j = vertices.size - 1
        for (i in vertices.indices) {
            val vi = vertices[i]
            val vj = vertices[j]
            val startAbove = vi.y > point.y
            val endAbove = vj.y > point.y
            if (startAbove != endAbove) {
                val deltaX = vj.x - vi.x
                val offsetY = point.y - vi.y
                val height = vj.y - vi.y
                val offsetX = (deltaX * offsetY) / height
                val intersectionX = offsetX + vi.x
                if (point.x < intersectionX) inside = !inside
            }
            j = i
        }
        return inside
    }
}
