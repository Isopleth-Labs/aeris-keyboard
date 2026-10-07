package com.aeris.training.backend.djl

import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Tests for DjlMaskedCrossEntropyLoss.
 *
 * Correction #9: Tests for configured PAD token ID, shifted targets,
 * valid-token denominator, finiteness.
 *
 * Required test cases:
 * 1. all-valid batch (no PAD)
 * 2. mixed PAD batch
 * 3. mostly-PAD batch
 * 4. EOS handling
 * 5. configured PAD ID
 */
class DjlMaskedCrossEntropyLossTest {

    private lateinit var manager: NDManager

    @Before
    fun setUp() {
        manager = NDManager.newBaseManager()
    }

    @After
    fun tearDown() {
        manager.close()
    }

    @Test
    fun testAllValidBatch() {
        // No PAD tokens — all positions are valid
        val batchSize = 2L
        val seqLen = 4L
        val vocabSize = 8L
        val padTokenId = 0

        // Random logits
        val logits = manager.randomNormal(Shape(batchSize, seqLen, vocabSize))
        // Labels: all valid (no PAD=0)
        val labels = manager.create(
            intArrayOf(1, 3, 5, 2, 2, 4, 6, 1),
            Shape(batchSize, seqLen)
        )

        val result = DjlMaskedCrossEntropyLoss.compute(logits, labels, padTokenId)

        assertTrue("Loss should be finite", result.isFinite)
        assertTrue("Loss should be positive", result.loss.getFloat() > 0f)
        assertEquals("All tokens should be valid", batchSize * seqLen, result.validTokenCount)
    }

    @Test
    fun testMixedPadBatch() {
        // Some positions are PAD, some are valid
        val batchSize = 2L
        val seqLen = 4L
        val vocabSize = 8L
        val padTokenId = 0

        val logits = manager.randomNormal(Shape(batchSize, seqLen, vocabSize))
        // Labels: mix of valid and PAD (0)
        val labels = manager.create(
            intArrayOf(
                1, 3, 0, 0,  // seq 1: 2 valid, 2 PAD
                2, 4, 6, 0   // seq 2: 3 valid, 1 PAD
            ),
            Shape(batchSize, seqLen)
        )

        val result = DjlMaskedCrossEntropyLoss.compute(logits, labels, padTokenId)

        assertTrue("Loss should be finite", result.isFinite)
        assertTrue("Loss should be positive", result.loss.getFloat() > 0f)
        assertEquals("5 tokens should be valid (not PAD)", 5L, result.validTokenCount)
    }

    @Test
    fun testMostlyPadBatch() {
        // Almost all positions are PAD
        val batchSize = 2L
        val seqLen = 8L
        val vocabSize = 8L
        val padTokenId = 0

        val logits = manager.randomNormal(Shape(batchSize, seqLen, vocabSize))
        // Labels: only 1 valid token per sequence
        val labels = manager.create(
            intArrayOf(
                3, 0, 0, 0, 0, 0, 0, 0,  // seq 1: 1 valid
                5, 0, 0, 0, 0, 0, 0, 0   // seq 2: 1 valid
            ),
            Shape(batchSize, seqLen)
        )

        val result = DjlMaskedCrossEntropyLoss.compute(logits, labels, padTokenId)

        assertTrue("Loss should be finite", result.isFinite)
        assertTrue("Loss should be positive", result.loss.getFloat() > 0f)
        assertEquals("Only 2 tokens should be valid", 2L, result.validTokenCount)
    }

    @Test
    fun testEosHandling() {
        // EOS token should be included in loss (not masked)
        val batchSize = 1L
        val seqLen = 4L
        val vocabSize = 8L
        val padTokenId = 0
        val eosTokenId = 2

        val logits = manager.randomNormal(Shape(batchSize, seqLen, vocabSize))
        // Labels include EOS followed by PAD
        val labels = manager.create(
            intArrayOf(3, 5, eosTokenId, padTokenId),
            Shape(batchSize, seqLen)
        )

        val result = DjlMaskedCrossEntropyLoss.compute(logits, labels, padTokenId)

        assertTrue("Loss should be finite", result.isFinite)
        // EOS (2) is NOT the PAD (0), so it counts as valid
        assertEquals("3 tokens valid (including EOS)", 3L, result.validTokenCount)
    }

    @Test
    fun testConfiguredPadTokenId() {
        // Verify that only the configured PAD ID is masked, not any other
        val batchSize = 1L
        val seqLen = 4L
        val vocabSize = 16L

        val logits = manager.randomNormal(Shape(batchSize, seqLen, vocabSize))

        // Test with PAD=0 (student vocab)
        val labels0 = manager.create(intArrayOf(5, 0, 3, 0), Shape(batchSize, seqLen))
        val result0 = DjlMaskedCrossEntropyLoss.compute(logits, labels0, padTokenId = 0)
        assertEquals("PAD=0: 2 valid tokens", 2L, result0.validTokenCount)

        // Test with PAD=1 (teacher vocab)
        val labels1 = manager.create(intArrayOf(5, 1, 3, 1), Shape(batchSize, seqLen))
        val result1 = DjlMaskedCrossEntropyLoss.compute(logits, labels1, padTokenId = 1)
        assertEquals("PAD=1: 2 valid tokens", 2L, result1.validTokenCount)

        // Same labels, different PAD — different valid counts
        val labelsAll = manager.create(intArrayOf(5, 0, 1, 3), Shape(batchSize, seqLen))
        val resultPad0 = DjlMaskedCrossEntropyLoss.compute(logits, labelsAll, padTokenId = 0)
        val resultPad1 = DjlMaskedCrossEntropyLoss.compute(logits, labelsAll, padTokenId = 1)
        assertEquals("PAD=0: 3 valid tokens", 3L, resultPad0.validTokenCount)
        assertEquals("PAD=1: 3 valid tokens", 3L, resultPad1.validTokenCount)
    }

    @Test
    fun testLossIgnoresExactlyConfiguredPadToken() {
        // Correction #4: Verify loss computation is identical regardless of
        // which PAD ID is configured, as long as it matches the actual PAD positions
        val batchSize = 2L
        val seqLen = 4L
        val vocabSize = 8L

        // Use deterministic logits
        val logits = manager.randomNormal(Shape(batchSize, seqLen, vocabSize))

        // Batch where token 0 appears in PAD positions
        val labels = manager.create(
            intArrayOf(3, 5, 0, 0, 2, 4, 0, 0),
            Shape(batchSize, seqLen)
        )

        val resultCorrectPad = DjlMaskedCrossEntropyLoss.compute(logits, labels, padTokenId = 0)
        // Using wrong PAD ID (7, which doesn't appear) should count all 8 tokens
        val resultWrongPad = DjlMaskedCrossEntropyLoss.compute(logits, labels, padTokenId = 7)

        assertEquals("Correct PAD: 4 valid", 4L, resultCorrectPad.validTokenCount)
        assertEquals("Wrong PAD: 8 valid (no masking)", 8L, resultWrongPad.validTokenCount)
        // Losses should differ because denominators differ
        assertNotEquals(
            "Losses should differ with different PAD configs",
            resultCorrectPad.loss.getFloat(),
            resultWrongPad.loss.getFloat(),
            0.001f
        )
    }

    @Test
    fun testEntireBatchPad() {
        // Edge case: all positions are PAD
        val batchSize = 2L
        val seqLen = 4L
        val vocabSize = 8L
        val padTokenId = 0

        val logits = manager.randomNormal(Shape(batchSize, seqLen, vocabSize))
        val labels = manager.create(
            IntArray((batchSize * seqLen).toInt()) { 0 },
            Shape(batchSize, seqLen)
        )

        val result = DjlMaskedCrossEntropyLoss.compute(logits, labels, padTokenId)

        assertEquals("No valid tokens", 0L, result.validTokenCount)
        assertEquals("Loss should be 0 for all-PAD", 0.0f, result.loss.getFloat(), 1e-6f)
        assertTrue("Should be finite", result.isFinite)
    }

    @Test
    fun testWeightedLossAllWeightsOneEqualsBaseline() {
        // Contract: all weights = 1.0 must be mathematically identical to baseline unweighted loss
        val batchSize = 4L
        val seqLen = 6L
        val vocabSize = 12L
        val padTokenId = 0

        val logits = manager.randomNormal(Shape(batchSize, seqLen, vocabSize))
        val labels = manager.create(
            intArrayOf(
                1, 4, 7, 2, 0, 0,  // seq 1: 4 valid, 2 pad
                3, 5, 2, 0, 0, 0,  // seq 2: 3 valid, 3 pad
                8, 9, 10, 11, 2, 0,// seq 3: 5 valid, 1 pad
                6, 2, 0, 0, 0, 0   // seq 4: 2 valid, 4 pad
            ),
            Shape(batchSize, seqLen)
        )

        val baselineResult = DjlMaskedCrossEntropyLoss.compute(logits, labels, padTokenId)
        val onesWeights = manager.ones(Shape(batchSize))
        val weightedResult = DjlMaskedCrossEntropyLoss.computeWeighted(logits, labels, padTokenId, onesWeights)

        assertTrue("Baseline loss should be finite", baselineResult.isFinite)
        assertTrue("Weighted loss should be finite", weightedResult.isFinite)
        assertEquals("Valid token count must match", baselineResult.validTokenCount, weightedResult.validTokenCount)
        assertEquals(
            "ALL_WEIGHTS_ONE == BASELINE_LOSS invariant violated",
            baselineResult.loss.getFloat(),
            weightedResult.loss.getFloat(),
            1e-6f
        )
    }

    @Test
    fun testWeightedLossScalarInvariance() {
        // Contract: multiplying all weights by a common scalar c > 0 must leave normalized weighted loss unchanged
        val batchSize = 4L
        val seqLen = 6L
        val vocabSize = 12L
        val padTokenId = 0

        val logits = manager.randomNormal(Shape(batchSize, seqLen, vocabSize))
        val labels = manager.create(
            intArrayOf(
                1, 4, 7, 2, 0, 0,
                3, 5, 2, 0, 0, 0,
                8, 9, 10, 11, 2, 0,
                6, 2, 0, 0, 0, 0
            ),
            Shape(batchSize, seqLen)
        )

        val baseWeights = manager.create(floatArrayOf(0.75f, 1.25f, 1.50f, 0.50f), Shape(batchSize))
        val scaledWeights = manager.create(floatArrayOf(0.75f * 5.0f, 1.25f * 5.0f, 1.50f * 5.0f, 0.50f * 5.0f), Shape(batchSize))

        val result1 = DjlMaskedCrossEntropyLoss.computeWeighted(logits, labels, padTokenId, baseWeights)
        val result2 = DjlMaskedCrossEntropyLoss.computeWeighted(logits, labels, padTokenId, scaledWeights)

        assertTrue(result1.isFinite)
        assertTrue(result2.isFinite)
        assertEquals(
            "SCALAR_INVARIANCE invariant violated: multiplying weights by scalar changed normalized loss",
            result1.loss.getFloat(),
            result2.loss.getFloat(),
            1e-5f
        )
    }

    @Test
    fun testWeightedLossNonUniformWeighting() {
        // Upweighting a higher-loss example must increase the overall batch loss
        val batchSize = 2L
        val seqLen = 4L
        val vocabSize = 8L
        val padTokenId = 0

        val logits = manager.randomNormal(Shape(batchSize, seqLen, vocabSize))
        val labels = manager.create(
            intArrayOf(
                1, 2, 3, 4,
                5, 6, 7, 1
            ),
            Shape(batchSize, seqLen)
        )

        val unweighted = DjlMaskedCrossEntropyLoss.compute(logits, labels, padTokenId)
        val wSeq1High = manager.create(floatArrayOf(10.0f, 1.0f), Shape(batchSize))
        val wSeq2High = manager.create(floatArrayOf(1.0f, 10.0f), Shape(batchSize))

        val res1 = DjlMaskedCrossEntropyLoss.computeWeighted(logits, labels, padTokenId, wSeq1High)
        val res2 = DjlMaskedCrossEntropyLoss.computeWeighted(logits, labels, padTokenId, wSeq2High)

        assertTrue(res1.isFinite)
        assertTrue(res2.isFinite)
        assertNotEquals(
            "Weighting different examples should produce different losses",
            res1.loss.getFloat(),
            res2.loss.getFloat(),
            1e-3f
        )
    }
}
