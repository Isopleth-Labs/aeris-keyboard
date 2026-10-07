package com.aeris.training.distillation

import com.aeris.training.vocab.VocabularyCompatibilityGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TeacherVocabularyProjectionTest {

    @Test
    fun testProjectionAndRenormalization() {
        val studentVocab = VocabularyCompatibilityGate.STUDENT_TARGET_VOCAB
        val teacherVocab = VocabularyCompatibilityGate.loadTeacherTargetVocab(null)

        val projection = TeacherVocabularyProjection(teacherVocab, studentVocab)
        assertEquals(128, projection.studentToTeacherIndices.size)

        // Mock teacher logits
        val mockTeacherLogits = FloatArray(806) { i -> (i % 10).toFloat() }
        val projectedLogits = projection.projectLogits(mockTeacherLogits)
        assertEquals(128, projectedLogits.size)

        // Renormalize distribution
        val probs = projection.renormalizeDistribution(projectedLogits, temperature = 2.0f)
        assertEquals(128, probs.size)

        // Verify valid probability distribution: all in [0, 1] and sum == 1.0
        var sum = 0.0
        for (p in probs) {
            assertTrue("Prob must be non-negative: $p", p >= 0.0f)
            assertTrue("Prob must be <= 1: $p", p <= 1.0f)
            assertTrue("Prob must not be NaN or Infinite", !p.isNaN() && !p.isInfinite())
            sum += p
        }

        assertEquals("Sum of probabilities must equal 1.0", 1.0, sum, 1e-5)
    }
}
