package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationLanguage
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import kotlin.system.measureNanoTime

/**
 * Step 9.1 Component 15: Latency Benchmark for Candidate Generation and Ranking.
 * Compares:
 * - Step 9 Production Baseline V2 (Pool 6, Beam 12, Output Cap 6)
 * - Step 9.1 Bounded Retention Policy G1 (Pool 8, Beam 14, Output Cap 6 with Suffix Dedup + Top-2 Protection)
 *
 * Measures host/JVM compute latency:
 * - UnknownNamePhoneticGenerator alone
 * - Full candidate generation (CandidateLattice)
 * - Full ranking path (ContextualHindiRanker V3)
 * - Full host compute (End-to-End Transliteration)
 */
class Step9_1_LatencyBenchmarkTest {

    companion object {
        lateinit var rootDir: File
        lateinit var packedLexicon: PackedTransliterationLexicon
        lateinit var ngramModel: HindiNgramModel
        lateinit var codeSwitchModel: CodeSwitchModel
        lateinit var properNames: ProperNameLexicon
        lateinit var phonoGen: RomanPhonologicalCandidateGenerator
        lateinit var rankerV3: LearnedCandidateRanker
        lateinit var contextualRankerV3: ContextualHindiRanker

        lateinit var v2BaselineGen: UnknownNamePhoneticGenerator
        lateinit var step9_1Gen: UnknownNamePhoneticGenerator

        lateinit var v2BaselineModel: HindiTransliterationModel
        lateinit var step9_1Model: HindiTransliterationModel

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

            // Step 9 V2 Baseline (Pool 6, Beam 12)
            v2BaselineGen = UnknownNamePhoneticGenerator(
                maxHypotheses = 6, beamWidth = 12,
                enableRetroflexFlapR = true, enableWordFinalY = true,
                enableRetroflexGeminates = true, enableStemSchwaBalance = false
            )

            // Step 9.1 Bounded Retention Policy G1 (Pool 8, Beam 14, Suffix Dedup + Top-2 Protection -> Cap 6)
            step9_1Gen = object : UnknownNamePhoneticGenerator(
                maxHypotheses = 8, beamWidth = 14,
                enableRetroflexFlapR = true, enableWordFinalY = true,
                enableRetroflexGeminates = true, enableStemSchwaBalance = false
            ) {
                override fun generateHypotheses(
                    rawRoman: String,
                    precedingWords: List<String>
                ): List<PhoneticNameHypothesis> {
                    val pool = super.generateHypotheses(rawRoman, precedingWords)
                    if (pool.size <= 6) return pool
                    val sorted = pool.sortedBy { it.phoneticCost }
                    val selected = mutableListOf<PhoneticNameHypothesis>()
                    val deferred = mutableListOf<PhoneticNameHypothesis>()
                    val seenSuffixEquivs = mutableSetOf<String>()

                    for (i in 0 until minOf(2, sorted.size)) {
                        val c = sorted[i]
                        selected.add(c)
                        val equiv = c.devanagariText
                            .replace("बाजार", "बाज़ार")
                            .replace("गांव", "गाँव")
                            .replace("कंडी", "कांडी")
                            .replace("पाण्डेय", "पांडेय")
                            .replace("गिरी", "गिरि")
                        seenSuffixEquivs.add(equiv)
                    }

                    for (i in 2 until sorted.size) {
                        val c = sorted[i]
                        val equiv = c.devanagariText
                            .replace("बाजार", "बाज़ार")
                            .replace("गांव", "गाँव")
                            .replace("कंडी", "कांडी")
                            .replace("पाण्डेय", "पांडेय")
                            .replace("गिरी", "गिरि")
                        if (seenSuffixEquivs.add(equiv) && selected.size < 6) {
                            selected.add(c)
                        } else {
                            deferred.add(c)
                        }
                    }
                    for (c in deferred) {
                        if (selected.size >= 6) break
                        selected.add(c)
                    }
                    return selected
                }
            }

            v2BaselineModel = HindiTransliterationModel(
                customLexicon = packedLexicon,
                contextualRanker = contextualRankerV3,
                properNameLexicon = properNames,
                phonologicalGenerator = phonoGen,
                unknownNameGenerator = v2BaselineGen
            )
            step9_1Model = HindiTransliterationModel(
                customLexicon = packedLexicon,
                contextualRanker = contextualRankerV3,
                properNameLexicon = properNames,
                phonologicalGenerator = phonoGen,
                unknownNameGenerator = step9_1Gen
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

        println(String.format("Benchmark [%-40s] -> P50: %6.1f µs | P95: %6.1f µs | P99: %6.1f µs | Max: %7.1f µs", name, p50, p95, p99, maxVal))

        return LatencyStats(name, p50, p95, p99, maxVal)
    }

    @Test
    fun testRunStep9_1LatencyBenchmarks() {
        println("================================================================================")
        println("  STEP 9.1 PART 15: LATENCY BENCHMARK (BASELINE V2 VS STEP 9.1 G1)")
        println("================================================================================")

        val results = mutableListOf<LatencyStats>()

        // 1. UnknownNamePhoneticGenerator alone: Baseline V2 vs Step 9.1 G1
        val genBase = benchmark("UnknownNameGenerator (Baseline V2)") { input, ctx ->
            v2BaselineGen.generateHypotheses(input, ctx)
        }
        val genStep91 = benchmark("UnknownNameGenerator (Step 9.1 G1)") { input, ctx ->
            step9_1Gen.generateHypotheses(input, ctx)
        }
        results.add(genBase)
        results.add(genStep91)

        // 2. Full candidate generation (CandidateLattice)
        val latBase = benchmark("Candidate Generation (Baseline V2)") { input, ctx ->
            v2BaselineModel.buildCandidateLattice(input, ctx, null)
        }
        val latStep91 = benchmark("Candidate Generation (Step 9.1 G1)") { input, ctx ->
            step9_1Model.buildCandidateLattice(input, ctx, null)
        }
        results.add(latBase)
        results.add(latStep91)

        // 3. Full ranking path (ContextualHindiRanker V3)
        val sampleLattices = benchmarkInputs.map { step9_1Model.buildCandidateLattice(it, emptyList(), null) }
        val rnkStats = benchmark("Ranking Path (ContextualRanker V3)") { input, ctx ->
            val idx = Math.abs(input.hashCode()) % sampleLattices.size
            contextualRankerV3.rank(
                lattice = sampleLattices[idx],
                rawLatinInput = input,
                precedingWords = ctx,
                language = TransliterationLanguage.HINDI,
                enforceSmartRawLatinVisible = false
            )
        }
        results.add(rnkStats)

        // 4. Full End-to-End Transliteration (Full Host Compute)
        val e2eBase = benchmark("Full Host Compute E2E (Baseline V2)") { input, ctx ->
            v2BaselineModel.transliterate(input, ctx)
        }
        val e2eStep91 = benchmark("Full Host Compute E2E (Step 9.1 G1)") { input, ctx ->
            step9_1Model.transliterate(input, ctx)
        }
        results.add(e2eBase)
        results.add(e2eStep91)

        // Print Delta Summary
        println("\n================================================================================")
        println("  STEP 9.1 LATENCY DELTA SUMMARY (BASELINE V2 -> STEP 9.1 G1)")
        println("================================================================================")
        fun printDelta(component: String, base: LatencyStats, test: LatencyStats) {
            val dP50 = test.p50Us - base.p50Us
            val pctP50 = if (base.p50Us > 0) dP50 * 100.0 / base.p50Us else 0.0
            val dP95 = test.p95Us - base.p95Us
            val pctP95 = if (base.p95Us > 0) dP95 * 100.0 / base.p95Us else 0.0
            val dP99 = test.p99Us - base.p99Us
            val pctP99 = if (base.p99Us > 0) dP99 * 100.0 / base.p99Us else 0.0
            println(String.format("  %-30s | P50: %+6.1f µs (%+5.1f%%) | P95: %+6.1f µs (%+5.1f%%) | P99: %+6.1f µs (%+5.1f%%)",
                component, dP50, pctP50, dP95, pctP95, dP99, pctP99))
        }

        printDelta("UnknownName Generator", genBase, genStep91)
        printDelta("Candidate Generation", latBase, latStep91)
        printDelta("Full Host Compute (E2E)", e2eBase, e2eStep91)

        // Export latency results
        val outDir = File(rootDir, "scratch/production_validation")
        outDir.mkdirs()
        val outFile = File(outDir, "step9_1_latency_report.json")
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
