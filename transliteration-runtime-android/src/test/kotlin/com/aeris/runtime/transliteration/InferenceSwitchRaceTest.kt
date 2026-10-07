package com.aeris.runtime.transliteration

import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.TransliterationInferenceRequest
import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Race Regression Test verifying thread safety and native session lifetime
 * during concurrent language switches while neural inference is in-flight.
 *
 * Invariants Verified:
 * 1. USE_AFTER_CLOSE = ZERO: Sessions are never closed while operations are in-flight.
 * 2. STALE_RESULT_PUBLICATION = ZERO: In-flight operations from old language are discarded.
 * 3. INFERENCE_SWITCH_RACE_TEST = PASS: Clean termination and session release.
 */
class InferenceSwitchRaceTest {

    class InstrumentedMockBackend(
        val languageTag: String,
        val inferenceDelayMs: Long = 40L
    ) : NeuralInferenceBackend {
        val isClosed = AtomicBoolean(false)
        val useAfterCloseCount = AtomicInteger(0)
        val inferenceExecutionCount = AtomicInteger(0)

        override fun inferCandidates(
            language: TransliterationLanguage,
            rawLatin: String,
            topK: Int,
            precedingWords: List<String>
        ): List<NeuralCandidate> {
            if (isClosed.get()) {
                useAfterCloseCount.incrementAndGet()
                throw IllegalStateException("CRITICAL: USE AFTER CLOSE DETECTED on backend for $languageTag!")
            }
            inferenceExecutionCount.incrementAndGet()
            // Simulate neural compute delay
            Thread.sleep(inferenceDelayMs)

            if (isClosed.get()) {
                useAfterCloseCount.incrementAndGet()
                throw IllegalStateException("CRITICAL: CLOSED DURING EXECUTION on backend for $languageTag!")
            }

            return listOf(
                NeuralCandidate(
                    text = "${languageTag}_result",
                    confidenceScore = 200
                )
            )
        }

        override fun close() {
            isClosed.set(true)
        }
    }

    @Test
    fun testLanguageSwitchWhileInferenceInFlight() = runBlocking(Dispatchers.Default) {
        val backends = mutableMapOf<String, InstrumentedMockBackend>()
        val dummyBytes = ByteArray(10) { 1 }

        val mockLoader = object : RuntimeModelLoader() {
            override fun loadAndVerify(
                descriptor: TransliterationModelDescriptor,
                forceCold: Boolean
            ): Pair<ByteArray, ModelLoadResult> {
                return Pair(
                    dummyBytes,
                    ModelLoadResult(
                        languageTag = descriptor.languageTag,
                        bytesLoaded = dummyBytes.size,
                        verifiedSha256 = descriptor.modelSha256,
                        loadDurationMs = 1.0,
                        isColdLoad = true,
                        success = true
                    )
                )
            }
        }

        val engine = MultilingualTransliterationEngine(
            modelLoader = mockLoader,
            backendFactory = { desc, _ ->
                val b = InstrumentedMockBackend(desc.languageTag, inferenceDelayMs = 50L)
                backends[desc.languageTag] = b
                b
            },
            initialLanguageTag = TransliterationModelRegistry.HINDI_TAG
        )

        // Wait for Hindi model to become ready
        var waitCount = 0
        while (!engine.isReady && waitCount < 50) {
            delay(10)
            waitCount++
        }
        assertTrue("Engine must be ready with initial Hindi model", engine.isReady)
        val hindiBackend = backends[TransliterationModelRegistry.HINDI_TAG]
        assertTrue(hindiBackend != null)

        val staleResultCount = AtomicInteger(0)
        val completedRequests = AtomicInteger(0)

        // Launch 5 concurrent inference requests for Hindi
        val jobs = (1..5).map { reqId ->
            launch {
                val req = TransliterationInferenceRequest(
                    sessionGeneration = 1L,
                    compositionRevision = reqId.toLong(),
                    requestSequence = reqId.toLong(),
                    targetLanguage = TransliterationLanguage.HINDI,
                    rawLatinInput = "namaste",
                    topK = 3
                )
                val res = engine.generateCandidates(req)
                completedRequests.incrementAndGet()
                if (res.candidates.isNotEmpty()) {
                    // Check if candidate text is Hindi
                    if (res.candidates.any { it.text.contains("hi-IN") }) {
                        // Valid if it returned before switch, but if generation switched, it must be empty
                        if (res.sessionGeneration != 1L) {
                            staleResultCount.incrementAndGet()
                        }
                    }
                }
            }
        }

        // Delay 10ms so all 5 requests have started in-flight inference
        delay(10)

        val initialGen = engine.currentLanguageGeneration
        val newGen = engine.switchTargetLanguage(TransliterationModelRegistry.MARATHI_TAG)
        assertEquals(initialGen + 1L, newGen)

        // Wait for all in-flight jobs to complete
        jobs.forEach { it.join() }

        // Wait a brief moment for retiring backend cleanup coroutine to finish
        delay(100)

        // Assertions
        val useAfterClose = hindiBackend!!.useAfterCloseCount.get()
        val staleCount = staleResultCount.get()

        println("================================================================================")
        println("INFERENCE SWITCH RACE TEST RESULTS:")
        println("USE_AFTER_CLOSE           = $useAfterClose")
        println("STALE_RESULT_PUBLICATION  = $staleCount")
        println("HINDI_IN_FLIGHT_TOTAL     = ${hindiBackend.inferenceExecutionCount.get()}")
        println("HINDI_BACKEND_IS_CLOSED   = ${hindiBackend.isClosed.get()}")
        println("================================================================================")

        assertEquals("USE_AFTER_CLOSE must be ZERO", 0, useAfterClose)
        assertEquals("STALE_RESULT_PUBLICATION must be ZERO", 0, staleCount)
        assertTrue("Hindi backend must be closed after all in-flight operations completed", hindiBackend.isClosed.get())
        println("INFERENCE_SWITCH_RACE_TEST = PASS")
    }
}
