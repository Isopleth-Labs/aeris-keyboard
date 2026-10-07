package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationLanguage
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import kotlin.system.measureNanoTime

/**
 * Step 9 Component 15: Latency Benchmark for Candidate Generation and Ranking.
 * Measures host/JVM compute latency:
 * - UnknownNamePhoneticGenerator alone (Baseline vs V2)
 * - Full candidate generation (CandidateLattice)
 * - Full ranking path (ContextualHindiRanker)
 * - Full transliteration end-to-end
 */
class Step9_LatencyBenchmarkTest {

    companion object {
        lateinit var rootDir: File
        lateinit var packedLexicon: PackedTransliterationLexicon
        lateinit var ngramModel: HindiNgramModel
        lateinit var codeSwitchModel: CodeSwitchModel
        lateinit var properNames: ProperNameLexicon
        lateinit var phonoGen: RomanPhonologicalCandidateGenerator
        lateinit var rankerV3: LearnedCandidateRanker
        lateinit var contextualRankerV3: ContextualHindiRanker

        lateinit var baselineGen: UnknownNamePhoneticGenerator
        lateinit var v2Gen: UnknownNamePhoneticGenerator

        lateinit var baselineModel: HindiTransliterationModel
        lateinit var v2Model: HindiTransliterationModel

        val benchmarkInputs = listOf(
            "koriya", "jhalawar", "banerjee", "reddy", "ganguly", "chaudhary",
            "chitradurga", "purnia", "hassandurg", "bhattacharya", "namaste",
            "sharma", "delhi", "kumar", "singh", "gupta", "tripathi", "tiwari"
        )

        val contexts = listOf(
            emptyList(),
            listOf("dr"),
            listOf("shri"),
            listOf("aaj", "ka"),
            listOf("school", "me"),
            listOf("mr")
        )

        @BeforeClass
        @JvmStatic
        fun setupClass() {
            val userDir = File(System.getProperty("user.dir"))
            rootDir = if (userDir.name == "input-engine") userDir.parentFile else userDir

            val aerxFile = File(rootDir, "language-packs/hindi/generated/hi_translit_lexicon.aerx")
            require(aerxFile.exists()) { "AERX missing: ${aerxFile.absolutePath}" }
            packedLexicon = aerxFile.inputStream().use { PackedTransliterationLexicon.fromInputStream(it) }

            ngramModel = HindiNgramModel.bootstrapConversational()
            codeSwitchModel = CodeSwitchModel.default()
            properNames = ProperNameLexicon.bootstrapHindi()
            phonoGen = RomanPhonologicalCandidateGenerator()

            rankerV3 = LearnedCandidateRanker(
                weights = LearnedCandidateRanker.V3_WEIGHTS,
                ngramModel = ngramModel,
                codeSwitchModel = codeSwitchModel,
                isHindiLexiconWord = { packedLexicon.findCandidates(it).isNotEmpty() },
                version = 3
            )
            contextualRankerV3 = ContextualHindiRanker(ngramModel, codeSwitchModel, rankerV3)

            baselineGen = UnknownNamePhoneticGenerator(
                maxHypotheses = 6, beamWidth = 12,
                enableRetroflexFlapR = false, enableWordFinalY = false,
                enableRetroflexGeminates = false, enableStemSchwaBalance = false
            )
            v2Gen = UnknownNamePhoneticGenerator(
                maxHypotheses = 6, beamWidth = 12,
                enableRetroflexFlapR = true, enableWordFinalY = true,
                enableRetroflexGeminates = true, enableStemSchwaBalance = false
            )

            baselineModel = HindiTransliterationModel(
                customLexicon = packedLexicon,
                contextualRanker = contextualRankerV3,
                properNameLexicon = properNames,
                phonologicalGenerator = phonoGen,
                unknownNameGenerator = baselineGen
            )
            v2Model = HindiTransliterationModel(
                customLexicon = packedLexicon,
                contextualRanker = contextualRankerV3,
                properNameLexicon = properNames,
                phonologicalGenerator = phonoGen,
                unknownNameGenerator = v2Gen
            )
        }
    }

    data class LatencyStats(
        val name: String,
        val p50Us: Double,
        val p95Us: Double,
        val p99Us: Double,
        val maxUs: Double
    )

    private fun benchmark(
        name: String,
        warmupIterations: Int = 1000,
        benchmarkIterations: Int = 5000,
        block: (input: String, ctx: List<String>) -> Unit
    ): LatencyStats {
        // Warmup
        for (i in 0 until warmupIterations) {
            val input = benchmarkInputs[i % benchmarkInputs.size]
            val ctx = contexts[i % contexts.size]
            block(input, ctx)
        }

        val timesUs = DoubleArray(benchmarkIterations)
        for (i in 0 until benchmarkIterations) {
            val input = benchmarkInputs[i % benchmarkInputs.size]
            val ctx = contexts[i % contexts.size]
            val elapsedNs = measureNanoTime {
                block(input, ctx)
            }
            timesUs[i] = elapsedNs / 1000.0
        }

        timesUs.sort()
        val n = timesUs.size
        val p50 = timesUs[n / 2]
        val p95 = timesUs[(n * 0.95).toInt()]
        val p99 = timesUs[(n * 0.99).toInt()]
        val maxVal = timesUs.last()

        println(String.format("Benchmark [%-35s] -> P50: %6.1f µs | P95: %6.1f µs | P99: %6.1f µs | Max: %7.1f µs", name, p50, p95, p99, maxVal))

        return LatencyStats(name, p50, p95, p99, maxVal)
    }

    @Test
    fun testRunStep9LatencyBenchmarks() {
        println("================================================================================")
        println("  STEP 9 PART 15: LATENCY BENCHMARK (HOST / JVM COMPUTE)")
        println("================================================================================")

        val results = mutableListOf<LatencyStats>()

        // 1. UnknownNamePhoneticGenerator alone: Baseline vs V2
        results.add(benchmark("UnknownNameGenerator (Baseline)") { input, ctx ->
            baselineGen.generateHypotheses(input, ctx)
        })
        results.add(benchmark("UnknownNameGenerator (V2)") { input, ctx ->
            v2Gen.generateHypotheses(input, ctx)
        })

        // 2. Full transliteration candidate generation (buildCandidateLattice)
        results.add(benchmark("Candidate Generation (Baseline)") { input, ctx ->
            baselineModel.buildCandidateLattice(input, ctx, null)
        })
        results.add(benchmark("Candidate Generation (V2)") { input, ctx ->
            v2Model.buildCandidateLattice(input, ctx, null)
        })

        // 3. Full ranking path (ContextualHindiRanker)
        val sampleLattices = benchmarkInputs.map { v2Model.buildCandidateLattice(it, emptyList(), null) }
        results.add(benchmark("Ranking Path (ContextualRanker V3)") { input, ctx ->
            val idx = Math.abs(input.hashCode()) % sampleLattices.size
            contextualRankerV3.rank(
                lattice = sampleLattices[idx],
                rawLatinInput = input,
                precedingWords = ctx,
                language = TransliterationLanguage.HINDI,
                enforceSmartRawLatinVisible = false
            )
        })

        // 4. Full End-to-End Transliteration
        results.add(benchmark("End-to-End Transliteration (Baseline)") { input, ctx ->
            baselineModel.transliterate(input, ctx)
        })
        results.add(benchmark("End-to-End Transliteration (V2)") { input, ctx ->
            v2Model.transliterate(input, ctx)
        })

        // Export latency results
        val outDir = File(rootDir, "scratch/production_validation")
        outDir.mkdirs()
        val outFile = File(outDir, "step9_latency_report.json")
        val sb = StringBuilder()
        sb.append("[\n")
        for ((idx, r) in results.withIndex()) {
            val comma = if (idx == results.size - 1) "" else ","
            sb.append("  {\n")
            sb.append("    \"component\": \"${r.name}\",\n")
            sb.append("    \"p50_us\": ${r.p50Us},\n")
            sb.append("    \"p95_us\": ${r.p95Us},\n")
            sb.append("    \"p99_us\": ${r.p99Us},\n")
            sb.append("    \"max_us\": ${r.maxUs}\n")
            sb.append("  }$comma\n")
        }
        sb.append("]\n")
        outFile.writeText(sb.toString(), Charsets.UTF_8)
        println("Exported latency benchmark to ${outFile.absolutePath}")
    }
}
