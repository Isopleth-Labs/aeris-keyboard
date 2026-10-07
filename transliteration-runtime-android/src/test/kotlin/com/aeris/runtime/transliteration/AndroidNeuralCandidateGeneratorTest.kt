package com.aeris.runtime.transliteration

import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.TransliterationInferenceRequest
import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidNeuralCandidateGeneratorTest {

    private fun mockBackend(handler: (TransliterationLanguage, String, Int, List<String>) -> List<NeuralCandidate>): NeuralInferenceBackend {
        return object : NeuralInferenceBackend {
            override fun inferCandidates(
                language: TransliterationLanguage,
                rawLatin: String,
                topK: Int,
                precedingWords: List<String>
            ): List<NeuralCandidate> = handler(language, rawLatin, topK, precedingWords)

            override fun close() {}
        }
    }

    @Test
    fun testShortInputBelowThresholdBypassesInference() = runTest {
        var backendCalled = false
        val backend = mockBackend { _, _, _, _ ->
            backendCalled = true
            listOf(NeuralCandidate("ब", 100))
        }

        val generator = AndroidNeuralCandidateGenerator(
            inferenceBackend = backend,
            minInputLength = 3,
            dispatcher = StandardTestDispatcher(testScheduler)
        )

        val request = TransliterationInferenceRequest(
            sessionGeneration = 10L,
            compositionRevision = 20L,
            requestSequence = 30L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "bh"
        )

        val result = generator.generateCandidates(request)
        assertEquals(0, result.candidates.size)
        assertEquals(10L, result.sessionGeneration)
        assertEquals(20L, result.compositionRevision)
        assertEquals(30L, result.requestSequence)
        assertEquals("bh", result.rawLatinInput)
        assertEquals(false, backendCalled)
    }

    @Test
    fun testInputMeetingThresholdCallsBackendAndEchoesCoordinates() = runTest {
        val backend = mockBackend { _, raw, _, _ ->
            listOf(
                NeuralCandidate("भारत", 95),
                NeuralCandidate("भरत", 80)
            )
        }

        val generator = AndroidNeuralCandidateGenerator(
            inferenceBackend = backend,
            minInputLength = 3,
            dispatcher = StandardTestDispatcher(testScheduler)
        )

        val request = TransliterationInferenceRequest(
            sessionGeneration = 101L,
            compositionRevision = 202L,
            requestSequence = 303L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "bharat"
        )

        val result = generator.generateCandidates(request)
        assertEquals(2, result.candidates.size)
        assertEquals("भारत", result.candidates[0].text)
        assertEquals(95, result.candidates[0].confidenceScore)
        assertEquals(101L, result.sessionGeneration)
        assertEquals(202L, result.compositionRevision)
        assertEquals(303L, result.requestSequence)
    }

    @Test
    fun testCancellationDropsWithoutSideEffects() = runTest {
        val backend = mockBackend { _, _, _, _ ->
            Thread.sleep(100)
            listOf(NeuralCandidate("नमस्ते", 99))
        }

        val generator = AndroidNeuralCandidateGenerator(
            inferenceBackend = backend,
            minInputLength = 3,
            dispatcher = StandardTestDispatcher(testScheduler)
        )

        val request = TransliterationInferenceRequest(
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "namaste"
        )

        var completed = false
        val job = launch {
            generator.generateCandidates(request)
            completed = true
        }

        job.cancelAndJoin()
        assertTrue("Cancelled job should not complete normally", !completed)
    }

    @Test
    fun testCacheHitRewrapsWithFreshSessionCoordinates() = runTest {
        var backendCalls = 0
        val backend = mockBackend { _, raw, _, _ ->
            backendCalls++
            listOf(NeuralCandidate("घर", 190))
        }

        val cache = NeuralCandidateLruCache(maxEntries = 10)
        val generator = AndroidNeuralCandidateGenerator(
            inferenceBackend = backend,
            minInputLength = 3,
            cache = cache,
            dispatcher = StandardTestDispatcher(testScheduler)
        )

        // Session 1: initial request
        val req1 = TransliterationInferenceRequest(
            sessionGeneration = 10L,
            compositionRevision = 1L,
            requestSequence = 1L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "ghar"
        )
        val res1 = generator.generateCandidates(req1)
        assertEquals(1, backendCalls)
        assertEquals(10L, res1.sessionGeneration)
        assertEquals(1L, res1.compositionRevision)
        assertEquals(1L, res1.requestSequence)
        assertEquals(1, res1.candidates.size)
        assertEquals("घर", res1.candidates[0].text)

        // Session 2: different session and revision, same word -> CACHE HIT
        val req2 = TransliterationInferenceRequest(
            sessionGeneration = 25L,
            compositionRevision = 7L,
            requestSequence = 99L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "ghar"
        )
        val res2 = generator.generateCandidates(req2)
        // Backend must NOT be called again
        assertEquals("Backend must not be invoked on cache hit", 1, backendCalls)
        // MUST carry NEW caller coordinates, not old cached coordinates
        assertEquals(25L, res2.sessionGeneration)
        assertEquals(7L, res2.compositionRevision)
        assertEquals(99L, res2.requestSequence)
        assertEquals(1, res2.candidates.size)
        assertEquals("घर", res2.candidates[0].text)
        assertTrue("Estimated heap bytes must be tracked", cache.estimateHeapSizeBytes() > 0)
    }
}
