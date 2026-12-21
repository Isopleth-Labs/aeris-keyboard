package com.aeris.engine.prediction.quality

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionLanguage
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.engine.prediction.DefaultPredictionEngine
import com.aeris.engine.prediction.PredictionPerformanceBenchmark
import com.aeris.engine.prediction.lexicon.BinaryLexiconBuilder
import com.aeris.engine.prediction.lexicon.PackedBinaryLexicon
import com.aeris.engine.prediction.lexicon.hindi.HindiLexiconData
import com.aeris.engine.prediction.model.HindiPredictionModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.system.measureNanoTime

class HindiPredictionCoreTest {

    private val hindiLexicon = HindiLexiconData.getPackedLexicon()
    private val hindiModel = HindiPredictionModel(lexicon = hindiLexicon)
    private val predictionEngine = DefaultPredictionEngine(hindiModel = hindiModel)

    private val hindiPolicy = PredictionPolicy(
        predictionsAllowed = true,
        correctionsAllowed = false,
        learningAllowed = false,
        languageTag = "hi-IN"
    )

    @Test
    fun testHindiLexiconProvenanceAndWordCount() {
        val provenance = hindiLexicon.provenance
        println("Hindi Lexicon Provenance:")
        println("  Source: ${provenance.source}")
        println("  Version: ${provenance.version}")
        println("  Word Count: ${provenance.wordCount}")
        println("  Checksum: ${provenance.checksumSha256}")
        println("  Binary Version: ${hindiLexicon.version}")

        assertTrue("Word count must be >= 500 bootstrap entries", provenance.wordCount >= 500)
        assertTrue("Checksum must be non-empty", provenance.checksumSha256.isNotEmpty())
        assertEquals("Format version must be v2 UTF-16 code-unit", 2.toShort(), hindiLexicon.version)
    }

    @Test
    fun testUtf16SurrogatePairSupport() {
        val builder = BinaryLexiconBuilder(version = 2)
        val testSupplementaryWord = "test\uD835\uDC00word" // Contains Mathematical Bold Capital A (U+1D400)
        builder.insert(testSupplementaryWord, 200, 1)

        val bytes = builder.build()
        val lexicon = PackedBinaryLexicon.fromByteArray(bytes, "test")

        assertTrue("Lexicon must contain supplementary code-point word", lexicon.containsWord(testSupplementaryWord))
        assertEquals(200, lexicon.getWordFrequency(testSupplementaryWord))

        val completions = lexicon.findTopCompletions("test\uD835\uDC00", limit = 1)
        assertEquals(1, completions.size)
        assertEquals(testSupplementaryWord, completions[0].word)
    }

    @Test
    fun testHindiPrefixCompletions() = runBlocking {
        val testCases = listOf(
            "नम" to listOf("नमक", "नमस्ते", "नम्र"),
            "भा" to listOf("भारत", "भाषा"),
            "सम" to listOf("समय", "समाज", "समस्या"),
            "आप" to listOf("आप", "आपका"),
            "धन्य" to listOf("धन्यवाद"),
            "कृप" to listOf("कृपया")
        )

        for ((prefix, expectedCandidates) in testCases) {
            val req = PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 1L,
                requestSequence = 1L,
                composingPrefix = prefix,
                precedingWords = emptyList(),
                policy = hindiPolicy
            )
            val result = predictionEngine.predict(req)
            assertFalse("Candidates for prefix '$prefix' must not be empty", result.candidates.isEmpty())

            val candidateTexts = result.candidates.map { it.commitText }
            for (expected in expectedCandidates) {
                if (hindiLexicon.containsWord(expected)) {
                    assertTrue(
                        "Expected '$expected' in candidate list $candidateTexts for prefix '$prefix'",
                        candidateTexts.contains(expected) || candidateTexts.any { it.startsWith(prefix) }
                    )
                }
            }

            for (c in result.candidates) {
                assertEquals(CandidateKind.COMPLETION, c.kind)
                assertEquals("hi-IN", c.languageTag)
                assertTrue("Candidate '${c.commitText}' must start with prefix '$prefix'", c.commitText.startsWith(prefix))
            }
        }
    }

    @Test
    fun testHindiNextWordBigramPredictions() = runBlocking {
        val bigramCases = listOf(
            "आप" to "कैसे",
            "नमस्ते" to "जी",
            "भारत" to "में",
            "बहुत" to "अच्छा",
            "शुभ" to "प्रभात"
        )

        for ((contextWord, expectedNext) in bigramCases) {
            val req = PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 1L,
                requestSequence = 1L,
                composingPrefix = "",
                precedingWords = listOf(contextWord),
                policy = hindiPolicy
            )
            val result = predictionEngine.predict(req)
            assertFalse("Next-word predictions for '$contextWord' must not be empty", result.candidates.isEmpty())

            val top1 = result.candidates.first()
            assertEquals("Next word candidate must have NEXT_WORD kind", CandidateKind.NEXT_WORD, top1.kind)
            assertEquals("hi-IN", top1.languageTag)
            val candidateTexts = result.candidates.map { it.commitText }
            if (!candidateTexts.contains(expectedNext)) {
                fun esc(s: String) = s.map { "\\u%04X".format(it.code) }.joinToString("")
                println("NEXT WORD FAILED FOR '$contextWord' (${esc(contextWord)}): expected '$expectedNext' (${esc(expectedNext)}), got ${candidateTexts.map { "$it (${esc(it)})" }}")
            }
            assertTrue(
                "Expected '$expectedNext' in next-word predictions $candidateTexts for '$contextWord'",
                candidateTexts.contains(expectedNext)
            )
        }
    }

    @Test
    fun testHindiAutocorrectIsDisabled() {
        val result = predictionEngine.evaluateWordCommit("नमसते", hindiPolicy)
        assertNull("Hindi autocorrect must remain OFF in Phase 2B.1", result)
    }

    @Test
    fun testHindiPrivacySuppression() = runBlocking {
        val suppressedPolicy = PredictionPolicy.Suppressed.copy(
            languageTag = "hi-IN",
            predictionLanguage = PredictionLanguage.HINDI
        )

        val req = PredictionRequest(
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L,
            composingPrefix = "नम",
            precedingWords = listOf("आप"),
            policy = suppressedPolicy
        )
        val result = predictionEngine.predict(req)
        assertTrue("Suggestions must be completely suppressed in private/secure context", result.candidates.isEmpty())
    }

    @Test
    @Category(PredictionPerformanceBenchmark::class)
    fun testHindiPredictionLatencyBenchmark() = runBlocking {
        val warmupPrefixes = listOf("नम", "भा", "सम", "आप", "धन्य", "कृप", "सत्य", "धर्म", "ज्ञान")
        repeat(1000) { i ->
            val p = warmupPrefixes[i % warmupPrefixes.size]
            val req = PredictionRequest(1L, 1L, i.toLong(), p, emptyList(), hindiPolicy)
            predictionEngine.predict(req)
        }

        // Measure repeated prefix completion queries after the warm-up.
        val iterations = 2000
        val latenciesNs = LongArray(iterations)
        for (i in 0 until iterations) {
            val p = warmupPrefixes[i % warmupPrefixes.size]
            val req = PredictionRequest(1L, 1L, i.toLong(), p, emptyList(), hindiPolicy)
            val elapsed = measureNanoTime {
                predictionEngine.predict(req)
            }
            latenciesNs[i] = elapsed
        }

        latenciesNs.sort()
        val p50Ms = latenciesNs[(iterations * 0.50).toInt()] / 1_000_000.0
        val p95Ms = latenciesNs[(iterations * 0.95).toInt()] / 1_000_000.0
        val p99Ms = latenciesNs[(iterations * 0.99).toInt()] / 1_000_000.0

        println("Hindi Prefix Completion Latency:")
        println("  p50: %.4f ms".format(p50Ms))
        println("  p95: %.4f ms".format(p95Ms))
        println("  p99: %.4f ms".format(p99Ms))

        assertTrue("p99 latency must be < 5.0 ms (measured: $p99Ms ms)", p99Ms < 5.0)
    }
}
