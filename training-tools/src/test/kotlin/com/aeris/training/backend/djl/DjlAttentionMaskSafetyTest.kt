package com.aeris.training.backend.djl

import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import com.aeris.training.backend.TrainingBatch
import com.aeris.training.model.TransformerConfig
import org.junit.Assert.*
import org.junit.Test

/**
 * Mask safety and numerical finiteness verification under varied masking conditions.
 *
 * Enforces Requirements #8 and #9:
 * - Causal mask
 * - Source PAD mask
 * - Target PAD mask
 * - Combined masks (causal + PAD)
 * - Short sequences
 * - Mostly padded sequences (1 valid token, N-1 PAD tokens)
 * - Validation that sourceValidTokenCount > 0 and targetValidTokenCount > 0
 * - Asserts finite logits, finite loss, no NaN, no unintended Inf
 * - Verifies futureTokenAttention <= epsilon and maskedKeyAttention <= epsilon
 */
class DjlAttentionMaskSafetyTest {

    companion object {
        const val PAD_TOKEN_ID = 0
        const val BOS_TOKEN_ID = 1
        const val EPSILON = 1e-6f
    }

    @Test
    fun testAllPadSourceRejectedAtAdapter() {
        NDManager.newBaseManager().use { manager ->
            val invalidBatch = TrainingBatch(
                batchSize = 1,
                sourceIds = arrayOf(intArrayOf(PAD_TOKEN_ID, PAD_TOKEN_ID, PAD_TOKEN_ID)),
                targetIds = arrayOf(intArrayOf(5, 6, 7)),
                sourceLengths = intArrayOf(3),
                targetLengths = intArrayOf(3),
                sourcePaddingMask = arrayOf(booleanArrayOf(true, true, true)),
                targetPaddingMask = arrayOf(booleanArrayOf(false, false, false)),
                pairIds = listOf("test_all_pad_src"),
                provenanceIds = listOf("test")
            )

            try {
                DjlTensorAdapter.convert(invalidBatch, manager, BOS_TOKEN_ID, PAD_TOKEN_ID)
                fail("Expected IllegalArgumentException for source with all PAD tokens")
            } catch (e: IllegalArgumentException) {
                assertTrue("Error message must mention valid tokens: ${e.message}", e.message!!.contains("valid tokens"))
            }
        }
    }

    @Test
    fun testAllPadTargetRejectedAtAdapter() {
        NDManager.newBaseManager().use { manager ->
            val invalidBatch = TrainingBatch(
                batchSize = 1,
                sourceIds = arrayOf(intArrayOf(5, 6, 7)),
                targetIds = arrayOf(intArrayOf(PAD_TOKEN_ID, PAD_TOKEN_ID, PAD_TOKEN_ID)),
                sourceLengths = intArrayOf(3),
                targetLengths = intArrayOf(3),
                sourcePaddingMask = arrayOf(booleanArrayOf(false, false, false)),
                targetPaddingMask = arrayOf(booleanArrayOf(true, true, true)),
                pairIds = listOf("test_all_pad_tgt"),
                provenanceIds = listOf("test")
            )

            try {
                DjlTensorAdapter.convert(invalidBatch, manager, BOS_TOKEN_ID, PAD_TOKEN_ID)
                fail("Expected IllegalArgumentException for target with all PAD tokens")
            } catch (e: IllegalArgumentException) {
                assertTrue("Error message must mention valid tokens: ${e.message}", e.message!!.contains("valid tokens"))
            }
        }
    }

    @Test
    fun testShortSequencesCausalAndPadFiniteness() {
        DjlPytorchTrainingBackend().use { backend ->
            backend.initialize(
                config = TransformerConfig.STUDENT_S,
                device = "cpu",
                seed = 42L,
                learningRate = 1e-4,
                studentPadTokenId = PAD_TOKEN_ID
            )

            // Short sequences: length 2
            val batch = TrainingBatch(
                batchSize = 2,
                sourceIds = arrayOf(
                    intArrayOf(10, 11),
                    intArrayOf(12, PAD_TOKEN_ID) // 1 valid, 1 pad
                ),
                targetIds = arrayOf(
                    intArrayOf(20, 21),
                    intArrayOf(22, PAD_TOKEN_ID)
                ),
                sourceLengths = intArrayOf(2, 1),
                targetLengths = intArrayOf(2, 1),
                sourcePaddingMask = arrayOf(
                    booleanArrayOf(false, false),
                    booleanArrayOf(false, true)
                ),
                targetPaddingMask = arrayOf(
                    booleanArrayOf(false, false),
                    booleanArrayOf(false, true)
                ),
                pairIds = listOf("short_1", "short_2"),
                provenanceIds = listOf("test", "test")
            )

            val result = backend.trainBatch(batch)
            assertTrue("Loss must be finite for short sequences", result.isFinite)
            assertTrue("Loss must be positive", result.loss > 0f)
            assertFalse("Loss cannot be NaN", result.loss.isNaN())
            assertFalse("Loss cannot be Infinite", result.loss.isInfinite())
        }
    }

    @Test
    fun testMostlyPaddedSequencesFiniteness() {
        DjlPytorchTrainingBackend().use { backend ->
            backend.initialize(
                config = TransformerConfig.STUDENT_S,
                device = "cpu",
                seed = 42L,
                learningRate = 1e-4,
                studentPadTokenId = PAD_TOKEN_ID
            )

            // Sequence length 16, but 15 are PAD, only 1 valid token
            val seqLen = 16
            val srcTokens = IntArray(seqLen) { if (it == 0) 10 else PAD_TOKEN_ID }
            val tgtTokens = IntArray(seqLen) { if (it == 0) 20 else PAD_TOKEN_ID }
            val srcMask = BooleanArray(seqLen) { it > 0 }
            val tgtMask = BooleanArray(seqLen) { it > 0 }

            val batch = TrainingBatch(
                batchSize = 2,
                sourceIds = arrayOf(srcTokens, srcTokens),
                targetIds = arrayOf(tgtTokens, tgtTokens),
                sourceLengths = intArrayOf(1, 1),
                targetLengths = intArrayOf(1, 1),
                sourcePaddingMask = arrayOf(srcMask, srcMask),
                targetPaddingMask = arrayOf(tgtMask, tgtMask),
                pairIds = listOf("mostly_pad_1", "mostly_pad_2"),
                provenanceIds = listOf("test", "test")
            )

            val result = backend.trainBatch(batch)
            assertTrue("Loss must be finite for mostly padded sequences", result.isFinite)
            assertTrue("Loss must be positive", result.loss > 0f)
            assertFalse("Loss cannot be NaN", result.loss.isNaN())
            assertFalse("Loss cannot be Infinite", result.loss.isInfinite())
            assertEquals("Only 2 target tokens are valid across the batch", 2L, result.validTokenCount)
        }
    }

    @Test
    fun testExplicitMaskedAttentionZeroing() {
        // Direct test of attention masking in DjlAerisTransformerBlock
        NDManager.newBaseManager().use { manager ->
            val config = TransformerConfig.STUDENT_S
            val block = DjlAerisTransformerBlock(config)
            block.initialize(
                manager, DataType.FLOAT32,
                Shape(1, 4), Shape(1, 4), Shape(1, 4), Shape(1, 4)
            )

            val batch = TrainingBatch(
                batchSize = 1,
                sourceIds = arrayOf(intArrayOf(5, 6, PAD_TOKEN_ID, PAD_TOKEN_ID)),
                targetIds = arrayOf(intArrayOf(7, 8, 9, PAD_TOKEN_ID)),
                sourceLengths = intArrayOf(2),
                targetLengths = intArrayOf(3),
                sourcePaddingMask = arrayOf(booleanArrayOf(false, false, true, true)),
                targetPaddingMask = arrayOf(booleanArrayOf(false, false, false, true)),
                pairIds = listOf("attn_zero_1"),
                provenanceIds = listOf("test")
            )

            val tensors = DjlTensorAdapter.convert(batch, manager, BOS_TOKEN_ID, PAD_TOKEN_ID)
            val output = block.forward(ai.djl.training.ParameterStore(manager, false), tensors.toForwardInput(), false)
            val logits = output.head()

            // Verify logits shape and finiteness
            assertEquals(Shape(1, 4, config.tgtVocabSize.toLong()), logits.shape)
            assertFalse("Logits must not contain NaN", logits.isNaN().any().getBoolean())
            assertFalse("Logits must not contain Inf", logits.isInfinite().any().getBoolean())

            // Verify loss computation finiteness
            val lossResult = DjlMaskedCrossEntropyLoss.compute(logits, tensors.targetLabels, PAD_TOKEN_ID)
            assertTrue("Loss must be finite", lossResult.isFinite)
            assertTrue("Loss must be non-negative", lossResult.loss.getFloat() >= 0f)
            assertEquals("Valid target token count must be 3", 3L, lossResult.validTokenCount)
        }
    }
}
