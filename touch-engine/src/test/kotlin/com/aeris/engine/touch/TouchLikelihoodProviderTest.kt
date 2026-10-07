package com.aeris.engine.touch

import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.layout.CompiledRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class TouchLikelihoodProviderTest {

    private val provider = TouchLikelihoodProvider()

    // 2-key test layout: Key A [0..100, 0..100], Key B [100..200, 0..100]
    private val testLayout = CompiledLayout(
        id = "test_spatial_layout",
        name = "Test Spatial Layout",
        localeTag = "en-US",
        bounds = AerisRect(0f, 0f, 200f, 100f),
        rows = listOf(
            CompiledRow(
                rowId = "r1",
                bounds = AerisRect(0f, 0f, 200f, 100f),
                keys = listOf(
                    CompiledKey(
                        id = KeyId("k_a"),
                        primaryLabel = "a",
                        commitText = "a",
                        visualBounds = AerisRect(0f, 0f, 100f, 100f),
                        touchBounds = AerisRect(0f, 0f, 100f, 100f)
                    ),
                    CompiledKey(
                        id = KeyId("k_b"),
                        primaryLabel = "b",
                        commitText = "b",
                        visualBounds = AerisRect(100f, 0f, 200f, 100f),
                        touchBounds = AerisRect(100f, 0f, 200f, 100f)
                    )
                )
            )
        )
    )

    // 4-key row layout: Keys A, B, C, D each 50px wide
    private val fourKeyLayout = CompiledLayout(
        id = "test_four_key",
        name = "Test Four Key Layout",
        localeTag = "en-US",
        bounds = AerisRect(0f, 0f, 200f, 50f),
        rows = listOf(
            CompiledRow(
                rowId = "r1",
                bounds = AerisRect(0f, 0f, 200f, 50f),
                keys = listOf(
                    CompiledKey(id = KeyId("k_a"), primaryLabel = "a", commitText = "a",
                        visualBounds = AerisRect(0f, 0f, 50f, 50f), touchBounds = AerisRect(0f, 0f, 50f, 50f)),
                    CompiledKey(id = KeyId("k_b"), primaryLabel = "b", commitText = "b",
                        visualBounds = AerisRect(50f, 0f, 100f, 50f), touchBounds = AerisRect(50f, 0f, 100f, 50f)),
                    CompiledKey(id = KeyId("k_c"), primaryLabel = "c", commitText = "c",
                        visualBounds = AerisRect(100f, 0f, 150f, 50f), touchBounds = AerisRect(100f, 0f, 150f, 50f)),
                    CompiledKey(id = KeyId("k_d"), primaryLabel = "d", commitText = "d",
                        visualBounds = AerisRect(150f, 0f, 200f, 50f), touchBounds = AerisRect(150f, 0f, 200f, 50f))
                )
            )
        )
    )

    @Test
    fun testCleanCenterTapProducesZeroCostAndHighConfidence() {
        val evidence = provider.computeTouchEvidence(
            physicalX = 50f,
            physicalY = 50f,
            surfaceWidth = 200f,
            surfaceHeight = 100f,
            layout = testLayout
        )

        assertNotNull(evidence)
        assertEquals("k_a", evidence?.primaryKey?.id?.value)
        assertEquals(0.0f, evidence?.candidateKeys?.first()?.spatialCost ?: -1f, 0.001f)
        assertTrue(evidence?.isCleanTap == true)
    }

    @Test
    fun testBoundaryTapProducesTwoCandidatesWithPlausibleCost() {
        // Tap right near boundary (x=98f, key A ends at 100f, key B starts at 100f)
        val evidence = provider.computeTouchEvidence(
            physicalX = 98f,
            physicalY = 50f,
            surfaceWidth = 200f,
            surfaceHeight = 100f,
            layout = testLayout
        )

        assertNotNull(evidence)
        assertEquals(2, evidence?.candidateKeys?.size)
        val primary = evidence!!.candidateKeys[0]
        val secondary = evidence.candidateKeys[1]

        assertEquals("k_a", primary.key.id.value)
        assertEquals(0.0f, primary.spatialCost, 0.001f)
        assertEquals("k_b", secondary.key.id.value)
        assertTrue(secondary.spatialCost > 0.0f)
        assertTrue(secondary.spatialCost < 2.0f)
    }

    @Test
    fun testCoordinateNormalizationAcrossDifferentSurfaceDimensions() {
        // Physical surface is 2x larger (400x200), physical tap at (100, 100) maps to virtual (50, 50)
        val evidence = provider.computeTouchEvidence(
            physicalX = 100f,
            physicalY = 100f,
            surfaceWidth = 400f,
            surfaceHeight = 200f,
            layout = testLayout
        )

        assertNotNull(evidence)
        assertEquals("k_a", evidence?.primaryKey?.id?.value)
        assertEquals(50f, evidence?.touchPoint?.x ?: 0f, 0.01f)
        assertEquals(50f, evidence?.touchPoint?.y ?: 0f, 0.01f)
    }

    // ── F2.7 V3 Upgrade Tests ──

    @Test
    fun testTop4CandidatesOnFourKeyLayout() {
        // Tap near boundary of B/C (x=99) — should produce up to 4 candidates
        val evidence = provider.computeTouchEvidence(
            physicalX = 99f,
            physicalY = 25f,
            surfaceWidth = 200f,
            surfaceHeight = 50f,
            layout = fourKeyLayout
        )

        assertNotNull(evidence)
        // With 4 close keys, we should get multiple candidates
        assertTrue("Expected 2+ candidates, got ${evidence!!.candidateKeys.size}",
            evidence.candidateKeys.size >= 2)
        assertTrue("Expected max 4 candidates, got ${evidence.candidateKeys.size}",
            evidence.candidateKeys.size <= 4)
        // Primary should be first with cost 0
        assertEquals(0.0f, evidence.candidateKeys[0].spatialCost, 0.001f)
    }

    @Test
    fun testProbabilityVectorSumsToOne() {
        val evidence = provider.computeTouchEvidence(
            physicalX = 99f,
            physicalY = 25f,
            surfaceWidth = 200f,
            surfaceHeight = 50f,
            layout = fourKeyLayout
        )

        assertNotNull(evidence)
        val probSum = evidence!!.probabilityVector.sum()
        assertEquals("Probability vector must sum to ~1.0", 1.0f, probSum, 0.01f)
    }

    @Test
    fun testIsAmbiguousNearBoundary() {
        // Tap right at boundary between B and C
        val evidence = provider.computeTouchEvidence(
            physicalX = 100f,
            physicalY = 25f,
            surfaceWidth = 200f,
            surfaceHeight = 50f,
            layout = fourKeyLayout
        )

        assertNotNull(evidence)
        assertTrue("Boundary tap should be ambiguous", evidence!!.isAmbiguous)
    }

    @Test
    fun testCleanCenterTapIsNotAmbiguous() {
        val evidence = provider.computeTouchEvidence(
            physicalX = 25f,
            physicalY = 25f,
            surfaceWidth = 200f,
            surfaceHeight = 50f,
            layout = fourKeyLayout
        )

        assertNotNull(evidence)
        assertEquals("k_a", evidence?.primaryKey?.id?.value)
        assertFalse("Clean center tap should not be ambiguous", evidence!!.isAmbiguous)
    }

    @Test
    fun testTouchObservationWrapperPreservesEvidence() {
        val evidence = provider.computeTouchEvidence(
            physicalX = 25f,
            physicalY = 25f,
            surfaceWidth = 200f,
            surfaceHeight = 50f,
            layout = fourKeyLayout
        )!!

        val observation = TouchObservation(
            evidence = evidence,
            downTimestampMs = System.currentTimeMillis(),
            resolutionLatencyNs = 42_000L,
            downX = 12.5f,
            downY = 12.5f,
            driftDp = 2.3f,
            surfaceWidthDp = 100f,
            surfaceHeightDp = 25f,
            hitConfidence = 1.0f
        )

        assertEquals("a", observation.primaryLabel)
        assertTrue(observation.isCleanTap)
        assertFalse(observation.isAmbiguous)
        assertEquals(42_000L, observation.resolutionLatencyNs)
    }

    @Test
    fun testPrimaryCandidateAlwaysHasHighestProbability() {
        // Tap near boundary
        val evidence = provider.computeTouchEvidence(
            physicalX = 98f,
            physicalY = 25f,
            surfaceWidth = 200f,
            surfaceHeight = 50f,
            layout = fourKeyLayout
        )

        assertNotNull(evidence)
        val probs = evidence!!.candidateKeys.map { it.normalizedProbability }
        for (i in 1 until probs.size) {
            assertTrue("Primary probability ${probs[0]} should be >= candidate[$i] probability ${probs[i]}",
                probs[0] >= probs[i])
        }
    }
}
