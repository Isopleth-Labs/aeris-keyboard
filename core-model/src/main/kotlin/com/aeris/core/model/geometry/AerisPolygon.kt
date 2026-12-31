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
            if ((vi.y > point.y) != (vj.y > point.y)) {
                val offsetX = ((vj.x - vi.x) * (point.y - vi.y)) / (vj.y - vi.y)
                if (point.x < offsetX + vi.x) inside = !inside
            }
            j = i
        }
        return inside
    }
}
