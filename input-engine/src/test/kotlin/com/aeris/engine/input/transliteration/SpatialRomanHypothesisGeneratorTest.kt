package com.aeris.engine.input.transliteration

import com.aeris.core.model.geometry.AerisPoint
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.engine.touch.KeySpatialLikelihood
import com.aeris.engine.touch.TouchEvidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialRomanHypothesisGeneratorTest {

    private val generator = SpatialRomanHypothesisGenerator(maxHypothesesPerToken = 6)

    private fun makeKey(char: String, x: Float = 0f, y: Float = 0f): CompiledKey {
        return CompiledKey(
            id = KeyId("k_$char"),
            primaryLabel = char,
            commitText = char,
            visualBounds = AerisRect(x, y, x + 100f, y + 100f),
            touchBounds = AerisRect(x, y, x + 100f, y + 100f)
        )
    }

    private fun makeCleanEvidence(char: String): TouchEvidence {
        val key = makeKey(char)
        val likelihood = KeySpatialLikelihood(key, 0.0f, 1.0f, 0.0f)
        return TouchEvidence(
            primaryKey = key,
            touchPoint = AerisPoint(50f, 50f),
            candidateKeys = listOf(likelihood)
        )
    }

    private fun makeAmbiguousEvidence(primaryChar: String, altChar: String, altCost: Float): TouchEvidence {
        val pKey = makeKey(primaryChar, 0f, 0f)
        val aKey = makeKey(altChar, 100f, 0f)
        val pLikelihood = KeySpatialLikelihood(pKey, 0.0f, 0.7f, 0.0f)
        val aLikelihood = KeySpatialLikelihood(aKey, -altCost, 0.3f, altCost)
        return TouchEvidence(
            primaryKey = pKey,
            touchPoint = AerisPoint(95f, 50f),
            candidateKeys = listOf(pLikelihood, aLikelihood)
        )
    }

    @Test
    fun testCleanTapsProduceOnlyPrimaryHypothesis() {
        val touchStream = listOf(
            makeCleanEvidence("k"),
            makeCleanEvidence("y"),
            makeCleanEvidence("a")
        )

        val hypotheses = generator.generateHypotheses(touchStream)
        assertEquals(1, hypotheses.size)
        val primary = hypotheses[0]
        assertEquals("kya", primary.rawResolvedRoman)
        assertEquals("kya", primary.hypothesisRoman)
        assertEquals(0.0f, primary.totalSpatialCost, 0.001f)
        assertTrue(primary.isPrimary)
    }

    @Test
    fun testSingleNearBoundaryTapProducesAlternativeHypothesis() {
        // User typed "bhatat" where 4th key was near 'r'
        val touchStream = listOf(
            makeCleanEvidence("b"),
            makeCleanEvidence("h"),
            makeCleanEvidence("a"),
            makeAmbiguousEvidence("t", "r", 0.6f),
            makeCleanEvidence("a"),
            makeCleanEvidence("t")
        )

        val hypotheses = generator.generateHypotheses(touchStream)
        assertTrue(hypotheses.size >= 2)
        assertEquals("bhatat", hypotheses[0].hypothesisRoman)
        assertEquals(0.0f, hypotheses[0].totalSpatialCost, 0.001f)

        val alt = hypotheses.firstOrNull { it.hypothesisRoman == "bharat" }
        assertNotNull("Hypothesis 'bharat' should be generated from near-boundary touch on 't'/'r'", alt)
        assertEquals(0.6f, alt!!.totalSpatialCost, 0.001f)
        assertEquals(listOf(3), alt.changedPositions)
    }

    @Test
    fun testStrictBoundingDoesNotExceedMaxHypotheses() {
        // All 5 touches are ambiguous
        val touchStream = listOf(
            makeAmbiguousEvidence("a", "s", 0.5f),
            makeAmbiguousEvidence("b", "v", 0.8f),
            makeAmbiguousEvidence("c", "x", 0.7f),
            makeAmbiguousEvidence("d", "e", 0.6f),
            makeAmbiguousEvidence("e", "r", 0.9f)
        )

        val hypotheses = generator.generateHypotheses(touchStream)
        assertTrue(hypotheses.size <= 6)
        assertEquals("abcde", hypotheses[0].hypothesisRoman)
    }
}
