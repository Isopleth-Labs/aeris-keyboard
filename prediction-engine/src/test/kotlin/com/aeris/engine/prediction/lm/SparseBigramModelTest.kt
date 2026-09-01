package com.aeris.engine.prediction.lm

import com.aeris.core.model.prediction.CandidateKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SparseBigramModelTest {

    @Test
    fun testDefaultBigramTransitions() {
        val model = SparseBigramModel.createDefaultEnglishModel()

        val results = model.predictNextWords("how", limit = 3)
        assertTrue(results.isNotEmpty())
        assertEquals("are", results[0].displayText)
        assertEquals(CandidateKind.NEXT_WORD, results[0].kind)
        assertEquals(250, results[0].score)
    }

    @Test
    fun testTwoWordContextTransitions() {
        val model = SparseBigramModel.createDefaultEnglishModel()

        val results = model.predictNextWords("how are", limit = 2)
        assertTrue(results.isNotEmpty())
        assertEquals("you", results[0].displayText)
    }

    @Test
    fun testUnknownWordReturnsEmpty() {
        val model = SparseBigramModel.createDefaultEnglishModel()
        val results = model.predictNextWords("pseudorandom", limit = 3)
        assertTrue(results.isEmpty())
    }
}
