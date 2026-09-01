package com.aeris.engine.prediction

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionRequest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultPredictionEngineTest {

    @Test
    fun testPrefixCompletion() = runBlocking {
        val engine = DefaultPredictionEngine()
        val request = PredictionRequest(
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L,
            composingPrefix = "hel"
        )

        val result = engine.predict(request)
        assertEquals(3, result.candidates.size)
        assertEquals("hello", result.candidates[0].displayText)
        assertEquals(CandidateKind.COMPLETION, result.candidates[0].kind)
    }

    @Test
    fun testCasingAdaptation() = runBlocking {
        val engine = DefaultPredictionEngine()
        val requestTitle = PredictionRequest(
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L,
            composingPrefix = "Hel"
        )

        val resultTitle = engine.predict(requestTitle)
        assertEquals("Hello", resultTitle.candidates[0].displayText)

        val requestUpper = PredictionRequest(
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L,
            composingPrefix = "HEL"
        )

        val resultUpper = engine.predict(requestUpper)
        assertEquals("HELLO", resultUpper.candidates[0].displayText)
    }

    @Test
    fun testNextWordPrediction() = runBlocking {
        val engine = DefaultPredictionEngine()
        val request = PredictionRequest(
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L,
            composingPrefix = "",
            precedingWords = listOf("how")
        )

        val result = engine.predict(request)
        assertTrue(result.candidates.isNotEmpty())
        assertEquals("are", result.candidates[0].displayText)
        assertEquals(CandidateKind.NEXT_WORD, result.candidates[0].kind)
    }

    @Test
    fun testSensitiveContextReturnsZeroPredictions() = runBlocking {
        val engine = DefaultPredictionEngine()
        val request = PredictionRequest(
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L,
            composingPrefix = "hel",
            isSensitiveContext = true
        )

        val result = engine.predict(request)
        assertTrue(result.candidates.isEmpty())
    }
}
