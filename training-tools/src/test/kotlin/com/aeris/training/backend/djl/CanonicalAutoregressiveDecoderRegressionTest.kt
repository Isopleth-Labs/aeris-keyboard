package com.aeris.training.backend.djl

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.exp
import kotlin.random.Random

/**
 * Pure hardware-independent unit tests for CanonicalAutoregressiveDecoder.
 * Verifies mathematical invariants, PAD/BOS exclusion, EOS termination,
 * score invariance under PAD/BOS logit perturbation, and deterministic tie-breaking.
 * Does NOT require PyTorch, DJL native engines, or GPU hardware.
 */
class CanonicalAutoregressiveDecoderRegressionTest {

    private val PAD = CanonicalAutoregressiveDecoder.PAD_TOKEN_ID // 0
    private val BOS = CanonicalAutoregressiveDecoder.BOS_TOKEN_ID // 1
    private val EOS = CanonicalAutoregressiveDecoder.EOS_TOKEN_ID // 2
    private val VOCAB_SIZE = CanonicalAutoregressiveDecoder.VOCAB_SIZE // 128

    @Test
    fun testPadAndBosExcludedFromLogSoftmaxSupport() {
        val logits = FloatArray(VOCAB_SIZE) { v ->
            when (v) {
                PAD -> 10.0f
                BOS -> 8.0f
                else -> ((v % 10) - 5).toFloat()
            }
        }

        val logProbs = CanonicalAutoregressiveDecoder.computeMaskedLogSoftmax(logits)

        // PAD and BOS must receive -Infinity log probability
        assertEquals("PAD must have -Infinity log probability", Double.NEGATIVE_INFINITY, logProbs[PAD], 0.0)
        assertEquals("BOS must have -Infinity log probability", Double.NEGATIVE_INFINITY, logProbs[BOS], 0.0)

        // The sum of probabilities over valid generative tokens [2..127] must equal 1.0
        var probSum = 0.0
        for (v in 2 until VOCAB_SIZE) {
            assertTrue("Valid token $v must have finite log probability", logProbs[v].isFinite())
            probSum += exp(logProbs[v])
        }
        assertEquals("Sum of valid candidate probabilities must normalize to 1.0", 1.0, probSum, 1e-6)
    }

    @Test
    fun testScoreInvarianceWhenPadBosLogitsPerturbed() {
        // Deterministic pseudo-random logits for valid tokens
        val rng = Random(42)
        val baseLogits = FloatArray(VOCAB_SIZE) { rng.nextFloat() * 10f - 5f }
        baseLogits[PAD] = -10.0f
        baseLogits[BOS] = -5.0f

        val baseLogProbs = CanonicalAutoregressiveDecoder.computeMaskedLogSoftmax(baseLogits)

        // Now drastically alter PAD and BOS logits (e.g. simulate high logits or zero logits)
        val perturbedLogits = baseLogits.clone()
        perturbedLogits[PAD] = +1000.0f
        perturbedLogits[BOS] = +500.0f

        val perturbedLogProbs = CanonicalAutoregressiveDecoder.computeMaskedLogSoftmax(perturbedLogits)

        // Invariant: For all valid tokens, the candidate log probabilities must be BITWISE identical
        for (v in 2 until VOCAB_SIZE) {
            assertEquals(
                "Token $v log probability must be strictly invariant to PAD/BOS logit perturbation",
                baseLogProbs[v],
                perturbedLogProbs[v],
                1e-12
            )
        }
    }

    @Test
    fun testEosLegalityAndTermination() {
        // Initial beam with prefix [BOS, 10]
        val initialBeams = listOf(
            CanonicalAutoregressiveDecoder.BeamHypothesis(
                tokens = listOf(BOS, 10),
                logProb = -0.5,
                isFinished = false
            )
        )

        // Synthetic logits where EOS (token 2) has the highest logit
        val logits = FloatArray(VOCAB_SIZE) { 0f }
        logits[EOS] = 10.0f
        logits[15] = 5.0f

        val step1 = CanonicalAutoregressiveDecoder.expandStep(initialBeams, listOf(logits), beamWidth = 3)

        // Best candidate must end in EOS and have isFinished = true
        val topCand = step1.first()
        assertEquals("Top candidate must terminate with EOS", EOS, topCand.tokens.last())
        assertTrue("Top candidate ending in EOS must be marked finished", topCand.isFinished)
        assertEquals(listOf(BOS, 10, EOS), topCand.tokens)

        // Step 2 expansion: finished candidate must be retained unchanged, not expanded further
        val nextLogits = FloatArray(VOCAB_SIZE) { 1.0f }
        val activeCount = step1.count { !it.isFinished }
        val activeLogits = List(activeCount) { nextLogits }

        val step2 = CanonicalAutoregressiveDecoder.expandStep(step1, activeLogits, beamWidth = 3)
        val retainedFinished = step2.find { it.tokens == listOf(BOS, 10, EOS) }
        assertNotNull("Finished EOS hypothesis must be retained in subsequent steps", retainedFinished)
        assertTrue("Retained EOS hypothesis must remain finished", retainedFinished!!.isFinished)
        assertEquals("No tokens may be appended after EOS", 3, retainedFinished.tokens.size)
    }

    @Test
    fun testNoForbiddenTokensEverEmitted() {
        val initialBeams = listOf(
            CanonicalAutoregressiveDecoder.BeamHypothesis(
                tokens = listOf(BOS),
                logProb = 0.0,
                isFinished = false
            )
        )

        // Logits where PAD and BOS have astronomically high values (+100,000)
        val extremeLogits = FloatArray(VOCAB_SIZE) { 0f }
        extremeLogits[PAD] = 100000.0f
        extremeLogits[BOS] = 100000.0f
        extremeLogits[20] = 5.0f
        extremeLogits[25] = 4.0f
        extremeLogits[EOS] = 3.0f

        val expanded = CanonicalAutoregressiveDecoder.expandStep(initialBeams, listOf(extremeLogits), beamWidth = 5)

        for (beam in expanded) {
            // Index 0 is BOS by construction. Beyond index 0, neither PAD nor BOS may ever appear.
            for (i in 1 until beam.tokens.size) {
                val tok = beam.tokens[i]
                assertNotEquals("Generated tokens must NEVER contain PAD_TOKEN_ID", PAD, tok)
                assertNotEquals("Generated tokens must NEVER contain BOS_TOKEN_ID", BOS, tok)
            }
        }
    }

    @Test
    fun testDeterministicBeamOrderingAndTieBreaking() {
        val h1 = CanonicalAutoregressiveDecoder.BeamHypothesis(tokens = listOf(BOS, 10, 20), logProb = -2.0, isFinished = false, lengthPenaltyAlpha = 1.0) // len 2, score -1.0
        val h2 = CanonicalAutoregressiveDecoder.BeamHypothesis(tokens = listOf(BOS, 30), logProb = -1.0, isFinished = false, lengthPenaltyAlpha = 1.0) // len 1, score -1.0 (tied score, shorter)
        val h3 = CanonicalAutoregressiveDecoder.BeamHypothesis(tokens = listOf(BOS, 10, 25), logProb = -2.0, isFinished = false, lengthPenaltyAlpha = 1.0) // len 2, score -1.0 (tied score & len, tie-break by string)
        val h4 = CanonicalAutoregressiveDecoder.BeamHypothesis(tokens = listOf(BOS, 5), logProb = -0.5, isFinished = false, lengthPenaltyAlpha = 1.0) // len 1, score -0.5 (highest score)

        val list = listOf(h1, h2, h3, h4)
        val sorted = list.sortedWith(
            compareByDescending<CanonicalAutoregressiveDecoder.BeamHypothesis> { it.score }
                .thenByDescending { it.tokens.size }
                .thenBy { it.tokens.joinToString(",") }
        )

        // h4 has highest score (-0.5) -> #1
        assertEquals(h4, sorted[0])
        // h1 and h3 have score -1.0 and length 3, h2 has length 2 -> h1 and h3 come before h2
        // between h1 (tokens "1,10,20") and h3 (tokens "1,10,25"), "1,10,20" comes first alphabetically
        assertEquals(h1, sorted[1])
        assertEquals(h3, sorted[2])
        assertEquals(h2, sorted[3])
    }

    @Test
    fun testBosViramaMaskingAtFirstStepOnly() {
        val virama = CanonicalAutoregressiveDecoder.VIRAMA_TOKEN_ID // 77

        // Step 1: initial beam has size 1 [BOS]
        val initialBeams = listOf(
            CanonicalAutoregressiveDecoder.BeamHypothesis(tokens = listOf(BOS), logProb = 0.0, isFinished = false)
        )
        val highViramaLogits = FloatArray(VOCAB_SIZE) { 0.0f }
        highViramaLogits[virama] = 100.0f // Virama has huge logit
        highViramaLogits[15] = 5.0f

        // Expand with maskBosVirama = true (default)
        val expandedWithMask = CanonicalAutoregressiveDecoder.expandStep(initialBeams, listOf(highViramaLogits), beamWidth = 3, maskBosVirama = true)
        for (beam in expandedWithMask) {
            assertNotEquals("Virama (token 77) must NOT be emitted at step 1 after BOS", virama, beam.tokens[1])
        }

        // Expand with maskBosVirama = false
        val expandedWithoutMask = CanonicalAutoregressiveDecoder.expandStep(initialBeams, listOf(highViramaLogits), beamWidth = 3, maskBosVirama = false)
        assertEquals("Virama IS emitted when mask is disabled", virama, expandedWithoutMask.first().tokens[1])

        // Step 2: hypothesis already has [BOS, 15] (size 2). Virama MUST be allowed!
        val step2Beams = listOf(
            CanonicalAutoregressiveDecoder.BeamHypothesis(tokens = listOf(BOS, 15), logProb = -0.5, isFinished = false)
        )
        val step2Expanded = CanonicalAutoregressiveDecoder.expandStep(step2Beams, listOf(highViramaLogits), beamWidth = 3, maskBosVirama = true)
        assertEquals("Virama (token 77) MUST be allowed at step >= 2 for conjuncts", virama, step2Expanded.first().tokens[2])
    }

    @Test
    fun testLengthPenaltyAlphaFormulation() {
        val tokensLen4 = listOf(BOS, 10, 20, 30) // effectiveLen = 3
        val logProb = -6.0

        val hAlpha0 = CanonicalAutoregressiveDecoder.BeamHypothesis(tokensLen4, logProb, false, lengthPenaltyAlpha = 0.0)
        assertEquals(-6.0, hAlpha0.score, 1e-6)

        val hAlpha1 = CanonicalAutoregressiveDecoder.BeamHypothesis(tokensLen4, logProb, false, lengthPenaltyAlpha = 1.0)
        assertEquals(-2.0, hAlpha1.score, 1e-6) // -6.0 / 3

        val hAlpha05 = CanonicalAutoregressiveDecoder.BeamHypothesis(tokensLen4, logProb, false, lengthPenaltyAlpha = 0.5)
        assertEquals(-6.0 / Math.sqrt(3.0), hAlpha05.score, 1e-6)

        val hAlpha075 = CanonicalAutoregressiveDecoder.BeamHypothesis(tokensLen4, logProb, false, lengthPenaltyAlpha = 0.75)
        assertEquals(-6.0 / Math.pow(3.0, 0.75), hAlpha075.score, 1e-6)
    }
}
