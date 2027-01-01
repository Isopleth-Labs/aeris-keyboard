package com.aeris.engine.prediction

import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.engine.prediction.lexicon.EnglishLexiconData
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureNanoTime
import kotlin.system.measureTimeMillis

class DefaultPredictionEngineTest {

    @Test
    fun testRequiredPrefixCompletions() = runBlocking {
        val engine = DefaultPredictionEngine()

        val prefixTestCases = listOf(
            "h",
            "he",
            "hel",
            "hell",
            "goo",
            "tha",
            "bec",
            "rec"
        )

        for (prefix in prefixTestCases) {
            val request = PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 1L,
                requestSequence = 1L,
                composingPrefix = prefix
            )
            val result = engine.predict(request)

            assertTrue("Result for prefix '$prefix' should have candidates", result.candidates.isNotEmpty())
            assertTrue("Result candidates should be <= 3", result.candidates.size <= 3)

            // Verify prefix matching & deduplication
            val seen = mutableSetOf<String>()
            for (candidate in result.candidates) {
                val matchesPrefix = candidate.displayText.lowercase().startsWith(prefix.lowercase()) ||
                        candidate.kind == CandidateKind.CORRECTION
                assertTrue(
                    "Candidate '${candidate.displayText}' should start with prefix '$prefix' or be a correction",
                    matchesPrefix
                )
                assertTrue(
                    "Duplicate candidate '${candidate.displayText}' found",
                    seen.add(candidate.displayText.lowercase())
                )
                assertEquals("en", candidate.languageTag)
                assertTrue("Score should be > 0", candidate.score > 0)
            }

            // Verify deterministic sorting descending by score
            for (i in 0 until result.candidates.size - 1) {
                val current = result.candidates[i]
                val next = result.candidates[i + 1]
                assertTrue(
                    "Ranking must be descending by score or alphabetical: ${current.displayText}(${current.score}) vs ${next.displayText}(${next.score})",
                    current.score >= next.score
                )
            }
        }
    }

    @Test
    fun testRequiredNextWordPredictions() = runBlocking {
        val engine = DefaultPredictionEngine()

        val nextWordCases = listOf(
            listOf("how", "are"),
            listOf("thank"),
            listOf("good"),
            listOf("I", "am"),
            listOf("see", "you"),
            listOf("would", "you")
        )

        for (words in nextWordCases) {
            val request = PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 1L,
                requestSequence = 1L,
                composingPrefix = "",
                precedingWords = words
            )
            val result = engine.predict(request)

            assertTrue("Result for next words '${words.joinToString(" ")}' should have candidates", result.candidates.isNotEmpty())
            assertTrue("Result candidates should be <= 3", result.candidates.size <= 3)

            val seen = mutableSetOf<String>()
            for (candidate in result.candidates) {
                assertTrue("Duplicate candidate '${candidate.displayText}' found", seen.add(candidate.displayText.lowercase()))
                assertEquals(CandidateKind.NEXT_WORD, candidate.kind)
                assertEquals("en", candidate.languageTag)
                assertTrue("Score should be > 0", candidate.score > 0)
            }
        }
    }

    @Test
    fun testAutocorrectEvaluation() {
        val engine = DefaultPredictionEngine()
        val policy = PredictionPolicy.Default

        val typoCases = mapOf(
            "teh" to "the",
            "recieve" to "receive",
            "wierd" to "weird",
            "dont" to "don't",
            "im" to "I'm",
            "cant" to "can't",
            "definately" to "definitely",
            "seperate" to "separate"
        )

        for ((typo, expected) in typoCases) {
            val candidate = engine.evaluateWordCommit(typo, policy)
            assertNotNull("Autocorrect should evaluate typo '$typo'", candidate)
            assertEquals("Typo '$typo' should correct to '$expected'", expected, candidate?.correction)
            assertTrue("Confidence should be high (>=80)", (candidate?.confidence ?: 0) >= 80)
        }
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
    fun testSuppressedPolicyReturnsZeroPredictions() = runBlocking {
        val engine = DefaultPredictionEngine()
        val request = PredictionRequest(
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L,
            composingPrefix = "hel",
            policy = PredictionPolicy.Suppressed
        )

        val result = engine.predict(request)
        assertTrue("Suppressed policy must yield 0 candidates", result.candidates.isEmpty())
    }

    @Test
    fun testLexiconProvenanceAndChecksum() {
        val prov = EnglishLexiconData.Provenance
        assertNotNull(prov)
        assertTrue("Word count should be >= 200", prov.wordCount >= 200)
        assertTrue("Checksum SHA-256 should not be empty", prov.checksumSha256.isNotEmpty())
        assertEquals(64, prov.checksumSha256.length)
        assertTrue("Version should be 2.x", prov.version.startsWith("2."))
    }

    @Test
    fun testBenchmarkLatencyAndMemory() = runBlocking {
        val engine = DefaultPredictionEngine()

        // 1. Warm-up
        repeat(50) {
            engine.predict(PredictionRequest(1L, 1L, 1L, composingPrefix = "hel"))
        }

        // 2. Measure prefix latency
        val prefixLatencies = mutableListOf<Double>()
        val testPrefixes = listOf("h", "he", "hel", "hell", "goo", "tha", "bec", "rec")

        for (p in testPrefixes) {
            repeat(100) {
                val elapsedNanos = measureNanoTime {
                    engine.predict(PredictionRequest(1L, 1L, 1L, composingPrefix = p))
                }
                prefixLatencies.add(elapsedNanos / 1_000_000.0)
            }
        }

        prefixLatencies.sort()
        val p50 = prefixLatencies[prefixLatencies.size / 2]
        val p95 = prefixLatencies[(prefixLatencies.size * 0.95).toInt()]
        val p99 = prefixLatencies[(prefixLatencies.size * 0.99).toInt()]

        println("=== LATENCY BENCHMARK ===")
        println("Prefix p50: %.3f ms | p95: %.3f ms | p99: %.3f ms".format(p50, p95, p99))

        assertTrue("p50 latency should be < 5ms", p50 < 5.0)
        assertTrue("p95 latency should be < 10ms", p95 < 10.0)
        assertTrue("p99 latency should be < 15ms", p99 < 15.0)
    }

    @Test
    fun explicitRomanAndCurrentHindiPreviewRemainSelectable() = runBlocking {
        val raw = PredictionCandidate(displayText = "ghar", commitText = "ghar", kind = CandidateKind.COMPLETION,
            source = "RAW_LATIN", score = 100, languageTag = "en")
        val native = listOf("घर", "घरों", "घरें").mapIndexed { i, text ->
            raw.copy(displayText = text, commitText = text, kind = CandidateKind.TRANSLITERATION,
                source = "NEURAL_HYBRID", score = 80 + i, languageTag = "hi-IN")
        }
        val req = PredictionRequest(sessionGeneration = 2L, compositionRevision = 3L, requestSequence = 4L,
            composingPrefix = "घर", explicitCandidates = listOf(raw) + native)
        val engine = DefaultPredictionEngine()
        assertEquals(listOf(raw, native[0], native[2]), engine.predict(req).candidates)
        assertEquals(native.reversed(), engine.predict(req.copy(explicitCandidates = native + raw)).candidates)
    }
}
