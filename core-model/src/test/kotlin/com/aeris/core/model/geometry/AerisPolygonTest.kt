package com.aeris.core.model.geometry

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AerisPolygonTest {
    @Test
    fun rectangleKeepsHalfOpenEdges() {
        val box = AerisPolygon(listOf(
            AerisPoint(0f, 0f), AerisPoint(4f, 0f),
            AerisPoint(4f, 2f), AerisPoint(0f, 2f)
        ))
        assertTrue(box.contains(AerisPoint(0f, 0f)))
        assertTrue(box.contains(AerisPoint(0f, 1f)))
        assertTrue(box.contains(AerisPoint(2f, 0f)))
        assertFalse(box.contains(AerisPoint(4f, 1f)))
        assertFalse(box.contains(AerisPoint(2f, 2f)))
        assertFalse(box.contains(AerisPoint(-0.01f, 1f)))
    }

    @Test
    fun slopingEdgeUsesStrictIntersectionInEitherDirection() {
        val vertices = listOf(AerisPoint(0f, 0f), AerisPoint(4f, 0f), AerisPoint(0f, 4f))
        for (order in listOf(vertices, vertices.reversed())) {
            val triangle = AerisPolygon(order)
            assertTrue(triangle.contains(AerisPoint(1.99f, 2f)))
            assertFalse(triangle.contains(AerisPoint(2f, 2f)))
            assertFalse(triangle.contains(AerisPoint(2.01f, 2f)))
        }
    }
}
