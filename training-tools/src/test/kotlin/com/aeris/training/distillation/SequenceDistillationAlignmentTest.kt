package com.aeris.training.distillation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln

class SequenceDistillationAlignmentTest {

    @Test
    fun testMaskedKlDivergenceAndPaddingMask() {
        val seqLen = 4
        val vocabSize = 5

        // Uniform teacher distribution
        val teacherProbs = Array(seqLen) { FloatArray(vocabSize) { 0.2f } }
        // Uniform student distribution: log(0.2)
        val log02 = ln(0.2).toFloat()
        val studentLogProbs = Array(seqLen) { FloatArray(vocabSize) { log02 } }

        // Mask: 2 valid tokens, 2 pad tokens
        val paddingMask = byteArrayOf(0, 0, 1, 1)

        val result = SequenceDistillationAlignment.computeMaskedKlDivergence(
            teacherProbs = teacherProbs,
            studentLogProbs = studentLogProbs,
            paddingMask = paddingMask
        )

        assertEquals(4, result.sequenceLength)
        assertEquals(2, result.validTokensCount)
        assertEquals(2, result.padTokensCount)
        // KL of identical distributions should be ~0.0
        assertEquals(0.0f, result.averageKlDivergence, 1e-4f)

        // Non-identical distribution on token 0
        val skewedTeacherProbs = Array(seqLen) { FloatArray(vocabSize) { 0.2f } }
        skewedTeacherProbs[0] = floatArrayOf(0.6f, 0.1f, 0.1f, 0.1f, 0.1f)

        val skewedResult = SequenceDistillationAlignment.computeMaskedKlDivergence(
            teacherProbs = skewedTeacherProbs,
            studentLogProbs = studentLogProbs,
            paddingMask = paddingMask
        )

        assertTrue("KL must be strictly positive for different distributions", skewedResult.averageKlDivergence > 0.0f)
        assertTrue("Sequence length alignment passes", SequenceDistillationAlignment.verifyTeacherForcingAlignment(10, 12, 64))
    }
}
