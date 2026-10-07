package com.aeris.engine.input.transliteration

import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.system.measureNanoTime

/**
 * Performance & Latency Benchmark for HINDI_DECODER_V2 (Component 11).
 *
 * Verifies that all components in the Decoder V2 pipeline meet the strict
 * performance budgets on CPU without disk I/O:
 * - RomanInputNormalizer: Sub-microsecond / low microsecond
 * - RomanErrorChannel: Low microsecond
 * - ProperNameLexicon: Sub-microsecond hash lookup
 * - ContextualHindiRanker: Sub-millisecond (< 1000 µs) budget
 * - End-to-End candidate generation: Low millisecond / sub-millisecond
 */
class DecoderV2PerformanceBenchmarkTest {

    private lateinit var model: HindiTransliterationModel
    private lateinit var ranker: ContextualHindiRanker
    private lateinit var properNames: ProperNameLexicon
    private lateinit var ngramModel: HindiNgramModel

    @Before
    fun setup() {
        ngramModel = HindiNgramModel.bootstrapConversational()
        ranker = ContextualHindiRanker(ngramModel = ngramModel)
        properNames = ProperNameLexicon.bootstrapHindi()
        model = HindiTransliterationModel(
            contextualRanker = ranker,
            properNameLexicon = properNames,
            phonologicalGenerator = RomanPhonologicalCandidateGenerator()
        )
    }

    private val benchmarkInputs = listOf(
        "kya", "kyaaa", "bahut", "bahuttt", "bharat", "bhatat", "namaste", "namsste",
        "kaise", "tumse", "delhi", "mumbai", "sharma", "main", "is", "bus", "to", "din",
        "achhaaa", "dhanyawad", "zindagiii", "sundarta", "safalta", "dekhkar", "padhkar"
    )

    private val contexts = listOf(
        emptyList(),
        listOf("aap"),
        listOf("ghar", "me"),
        listOf("on", "the"),
        listOf("school"),
        listOf("aaj", "ka")
    )

    data class LatencySummary(
        val name: String,
        val p50Us: Double,
        val p90Us: Double,
        val p95Us: Double,
        val p99Us: Double,
        val maxUs: Double
    )

    private fun measureLatencies(
        name: String,
        warmupIterations: Int = 1000,
        benchmarkIterations: Int = 10000,
        block: (input: String, ctx: List<String>) -> Unit
    ): LatencySummary {
        // 1. Warm up JIT
        for (i in 0 until warmupIterations) {
            val input = benchmarkInputs[i % benchmarkInputs.size]
            val ctx = contexts[i % contexts.size]
            block(input, ctx)
        }

        // 2. Measure timed iterations
        val timesUs = DoubleArray(benchmarkIterations)
        for (i in 0 until benchmarkIterations) {
            val input = benchmarkInputs[i % benchmarkInputs.size]
            val ctx = contexts[i % contexts.size]
            val nanos = measureNanoTime {
                block(input, ctx)
            }
            timesUs[i] = nanos / 1000.0
        }

        timesUs.sort()
        val p50 = timesUs[(benchmarkIterations * 0.50).toInt()]
        val p90 = timesUs[(benchmarkIterations * 0.90).toInt()]
        val p95 = timesUs[(benchmarkIterations * 0.95).toInt()]
        val p99 = timesUs[(benchmarkIterations * 0.99).toInt()]
        val max = timesUs.last()

        return LatencySummary(name, p50, p90, p95, p99, max)
    }

    @Test
    fun `benchmark all Decoder V2 pipeline components against latency budgets`() {
        println("═══════════════════════════════════════════════════════════════════════════")
        println("         HINDI_DECODER_V2 COMPONENT & PIPELINE LATENCY PROFILING")
        println("═══════════════════════════════════════════════════════════════════════════")

        val summaries = mutableListOf<LatencySummary>()

        // 1. RomanInputNormalizer
        summaries.add(measureLatencies("RomanInputNormalizer") { input, _ ->
            RomanInputNormalizer.normalize(input)
        })

        // 2. RomanErrorChannel
        summaries.add(measureLatencies("RomanErrorChannel") { input, _ ->
            RomanErrorChannel.generateCandidates(input)
        })

        // 3. ProperNameLexicon
        summaries.add(measureLatencies("ProperNameLexicon") { input, _ ->
            properNames.findNames(input)
        })

        // 4. ContextualHindiRanker (Synthetic lattice rerank)
        val testLattice = CandidateLattice().apply {
            addCandidate("भारत", CandidateSource.EXACT_LEXICON, lexicalConfidence = 100)
            addCandidate("भरत", CandidateSource.ERROR_CHANNEL, lexicalConfidence = 80, romanEditCost = 1.0f)
            addCandidate("भारता", CandidateSource.ROMAN_VARIANT, lexicalConfidence = 60)
            addCandidate("bharat", CandidateSource.RAW_LATIN)
        }
        summaries.add(measureLatencies("ContextualHindiRanker") { input, ctx ->
            ranker.rank(testLattice, input, ctx)
        })

        // 5. Total End-to-End Decoder V2 Transliteration Pipeline
        summaries.add(measureLatencies("Total Pipeline (V2)") { input, ctx ->
            model.transliterate(input, ctx)
        })

        // Print Report Table
        println(String.format("  %-25s | %-9s | %-9s | %-9s | %-9s | %-9s", "Component", "P50 (µs)", "P90 (µs)", "P95 (µs)", "P99 (µs)", "Max (µs)"))
        println("  " + "─".repeat(78))
        for (s in summaries) {
            println(String.format("  %-25s | %9.2f | %9.2f | %9.2f | %9.2f | %9.2f", s.name, s.p50Us, s.p90Us, s.p95Us, s.p99Us, s.maxUs))
        }
        println("═══════════════════════════════════════════════════════════════════════════")

        // Assert Budgets
        val normalizer = summaries.first { it.name == "RomanInputNormalizer" }
        assertTrue("Normalizer P95 must be < 50µs, got ${normalizer.p95Us}µs", normalizer.p95Us < 50.0)

        val errorChannel = summaries.first { it.name == "RomanErrorChannel" }
        assertTrue("Error channel P95 must be < 100µs, got ${errorChannel.p95Us}µs", errorChannel.p95Us < 100.0)

        val properName = summaries.first { it.name == "ProperNameLexicon" }
        assertTrue("Proper name P95 must be < 10µs, got ${properName.p95Us}µs", properName.p95Us < 10.0)

        val rankerSummary = summaries.first { it.name == "ContextualHindiRanker" }
        assertTrue("Contextual ranker P95 must be sub-millisecond (< 1000µs), got ${rankerSummary.p95Us}µs", rankerSummary.p95Us < 1000.0)

        val totalPipeline = summaries.first { it.name == "Total Pipeline (V2)" }
        assertTrue("Total V2 pipeline P95 must be < 2000µs (2ms), got ${totalPipeline.p95Us}µs", totalPipeline.p95Us < 2000.0)
    }
}
