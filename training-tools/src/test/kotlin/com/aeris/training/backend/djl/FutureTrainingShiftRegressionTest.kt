package com.aeris.training.backend.djl

import com.aeris.training.backend.TrainingRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test for future training teacher-forcing batch formatting.
 *
 * Verifies that:
 * - For encoded target [BOS, c0, c1, ..., EOS], teacher-forcing tensors are:
 *     decoderInput = [BOS, c0, c1, ...]
 *     labels       = [c0, c1, ..., EOS]
 * - Exact token IDs, EOS positions, and PAD tokens are preserved.
 * - Non-PAD loss count matches sum of (targetLength - 1).
 * - Target padding masks correctly mark active tokens as false and PAD as true.
 * - Handles short targets ([BOS, c0, EOS]), medium targets, and max-length targets.
 */
class FutureTrainingShiftRegressionTest {

    private fun createDummyRecord(
        id: String,
        targetTokens: IntArray
    ): TrainingRecord {
        val srcTokens = intArrayOf(1, 10, 11, 2)
        val sMask = BooleanArray(srcTokens.size) { false }
        val tMask = BooleanArray(targetTokens.size) { false }
        return TrainingRecord(
            pairId = id,
            provenanceId = "STANDARD",
            sourceTokenIds = srcTokens,
            targetTokenIds = targetTokens,
            sourceLength = srcTokens.size,
            targetLength = targetTokens.size,
            sourcePaddingMask = sMask,
            targetPaddingMask = tMask
        )
    }

    @Test
    fun testTeacherForcingTensorsExactAlignment() {
        val batchSize = AmdOptimizedExecutionPlumbing.BATCH_SIZE
        val records = Array(batchSize) { idx ->
            when (idx % 3) {
                0 -> {
                    // Short target: [BOS, 15, EOS] -> active length 2
                    createDummyRecord("short_$idx", intArrayOf(1, 15, 2))
                }
                1 -> {
                    // Medium target: [BOS, 20, 21, 22, EOS] -> active length 4
                    createDummyRecord("med_$idx", intArrayOf(1, 20, 21, 22, 2))
                }
                else -> {
                    // Max-length target: 64 tokens [BOS, 30..91, EOS] -> active length 63
                    val t = IntArray(64)
                    t[0] = 1 // BOS
                    for (k in 1..62) t[k] = 30 + k
                    t[63] = 2 // EOS
                    createDummyRecord("max_$idx", t)
                }
            }
        }

        val prepared = AmdOptimizedExecutionPlumbing.formatBatchDirect(
            bIdx = 0,
            resolvedRecords = records
        )

        // maxTgtLen should be 63 (64 - 1)
        assertEquals("Max target length should be max active length (64 - 1 = 63)", 63, prepared.maxTgtLen)

        var expectedValidTokens = 0L
        for (i in 0 until batchSize) {
            val r = records[i]
            val activeLen = r.targetLength - 1
            expectedValidTokens += activeLen

            val tRow = i * prepared.maxTgtLen

            // 1. Verify exact token IDs and shift
            when (i % 3) {
                0 -> {
                    // input: [1, 15], label: [15, 2]
                    assertEquals(1, prepared.tgtInputBuffer[tRow])
                    assertEquals(15, prepared.tgtInputBuffer[tRow + 1])
                    assertEquals(15, prepared.tgtLabelBuffer[tRow])
                    assertEquals(2, prepared.tgtLabelBuffer[tRow + 1]) // EOS

                    // EOS position in label buffer
                    val eosPos = activeLen - 1
                    assertEquals("EOS position in label buffer", 2, prepared.tgtLabelBuffer[tRow + eosPos])
                }
                1 -> {
                    // input: [1, 20, 21, 22], label: [20, 21, 22, 2]
                    assertEquals(1, prepared.tgtInputBuffer[tRow])
                    assertEquals(20, prepared.tgtInputBuffer[tRow + 1])
                    assertEquals(21, prepared.tgtInputBuffer[tRow + 2])
                    assertEquals(22, prepared.tgtInputBuffer[tRow + 3])

                    assertEquals(20, prepared.tgtLabelBuffer[tRow])
                    assertEquals(21, prepared.tgtLabelBuffer[tRow + 1])
                    assertEquals(22, prepared.tgtLabelBuffer[tRow + 2])
                    assertEquals(2, prepared.tgtLabelBuffer[tRow + 3]) // EOS

                    val eosPos = activeLen - 1
                    assertEquals("EOS position in label buffer", 2, prepared.tgtLabelBuffer[tRow + eosPos])
                }
                2 -> {
                    // First token is BOS
                    assertEquals(1, prepared.tgtInputBuffer[tRow])
                    // First label is first character
                    assertEquals(31, prepared.tgtLabelBuffer[tRow])
                    // Last active input is second-to-last char
                    assertEquals(92, prepared.tgtInputBuffer[tRow + 62])
                    // Last active label is EOS
                    assertEquals(2, prepared.tgtLabelBuffer[tRow + 62])
                }
            }

            // 2. Verify masks and padding
            for (j in 0 until activeLen) {
                assertFalse("Mask must be false for active token at pos $j", prepared.tgtPadMaskBuffer[tRow + j])
            }
            for (j in activeLen until prepared.maxTgtLen) {
                assertTrue("Mask must be true for PAD token at pos $j", prepared.tgtPadMaskBuffer[tRow + j])
                assertEquals("Input must be PAD at pos $j", 0, prepared.tgtInputBuffer[tRow + j])
                assertEquals("Label must be PAD at pos $j", 0, prepared.tgtLabelBuffer[tRow + j])
            }
        }

        // 3. Verify total non-PAD loss token count
        assertEquals("Total valid token count must match sum of active tokens", expectedValidTokens, prepared.validTokenCount)
    }
}
