package com.aeris.engine.input.transliteration

import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.system.measureNanoTime

/**
 * Parity and Performance harness for HINDI_DECODER_V2 Phase 8 Step 4B.1.
 *
 * Runs representative parity fixtures and benchmarks generator execution time,
 * candidate count, dedup count, and ranker input size.
 */
class ParityAndPerformanceHarnessTest {

    private lateinit var v2Model: HindiTransliterationModel
    private lateinit var ranker: ContextualHindiRanker

    @Before
    fun setup() {
        val ngramModel = HindiNgramModel.bootstrapConversational()
        ranker = ContextualHindiRanker(ngramModel = ngramModel)
        val properNames = ProperNameLexicon.bootstrapHindi()
        val phonoGen = RomanPhonologicalCandidateGenerator()

        v2Model = HindiTransliterationModel(
            contextualRanker = ranker,
            properNameLexicon = properNames,
            phonologicalGenerator = phonoGen
        )
    }

    val PARITY_FIXTURE_INPUTS = listOf(
        // Exact Hindi
        "namaste", "bharat", "aapka", "dhanyawad", "pani",
        // Normalized / Elongated
        "achhaaa", "soooch", "kalll", "bahuttt",
        // Colloquial single-word shortenings
        "krna", "rha", "rhi", "rhe", "nhi", "nai", "pta", "mje", "muje", "tuje",
        "kyu", "smjh", "mtlb", "bht", "bhut", "thk", "chl", "chlo", "bta", "gya",
        // Multiword expansions
        "hogya", "hogyi", "horha", "krdo", "krde", "krdia", "kuchnhi", "kyahua", "aajao", "chaljao",
        // Chat abbreviations (English -> Latin)
        "pls", "plz", "msg", "pic", "bro", "lol", "brb", "tbh", "btw", "thx",
        // Chat abbreviations (Hindi -> Devanagari)
        "hn", "abi", "kse", "kb", "sb", "acha",
        // English borrowings
        "school", "office", "meeting", "party", "bus", "bank", "vibe", "scene",
        // Negative controls / Technical / URLs
        "the", "system", "json", "async", "google.com", "user@aeris.ai", "Pixel9", "GPU"
    )

    @Test
    fun runParityFixturesAndExportJson() {
        val results = mutableListOf<Map<String, Any>>()

        for (input in PARITY_FIXTURE_INPUTS) {
            val startNs = System.nanoTime()
            val candidates = v2Model.transliterate(input)
            val durationNs = System.nanoTime() - startNs

            // Also inspect raw generator hypotheses
            val colloquialHypos = ColloquialVariantGenerator.generate(input)
            val chatHypos = ChatAbbreviationGenerator.generate(input)

            val candList = candidates.map { c ->
                mapOf(
                    "commitText" to c.commitText,
                    "script" to c.script,
                    "score" to c.transliterationScore,
                    "source" to c.source
                )
            }

            results.add(
                mapOf(
                    "input" to input,
                    "candidates" to candList,
                    "durationNs" to durationNs,
                    "colloquialHypotheses" to colloquialHypos.map {
                        mapOf("variant" to it.variantRoman, "type" to it.transformationType, "cost" to it.cost)
                    },
                    "chatHypotheses" to chatHypos.map {
                        mapOf("variant" to it.variantRoman, "type" to it.abbreviationType, "cost" to it.cost, "scriptHint" to it.scriptHint)
                    }
                )
            )
        }

        // Write output json
        val rootDir = File(System.getProperty("user.dir")).let { if (it.name == "input-engine") it.parentFile else it }
        val outDir = File(rootDir, "scratch/production_validation")
        outDir.mkdirs()
        val outFile = File(outDir, "kotlin_parity_output.json")

        val jsonBuilder = StringBuilder()
        jsonBuilder.append("[\n")
        results.forEachIndexed { index, map ->
            jsonBuilder.append("  {\n")
            jsonBuilder.append("    \"input\": \"${map["input"]}\",\n")
            jsonBuilder.append("    \"durationNs\": ${map["durationNs"]},\n")
            jsonBuilder.append("    \"candidates\": [\n")
            @Suppress("UNCHECKED_CAST")
            val cands = map["candidates"] as List<Map<String, Any>>
            cands.forEachIndexed { cIdx, c ->
                val escapedText = (c["commitText"] as String).replace("\"", "\\\"")
                jsonBuilder.append("      {\"commitText\": \"$escapedText\", \"script\": \"${c["script"]}\", \"score\": ${c["score"]}, \"source\": \"${c["source"]}\"}")
                if (cIdx < cands.size - 1) jsonBuilder.append(",")
                jsonBuilder.append("\n")
            }
            jsonBuilder.append("    ]\n")
            jsonBuilder.append("  }")
            if (index < results.size - 1) jsonBuilder.append(",")
            jsonBuilder.append("\n")
        }
        jsonBuilder.append("]\n")

        outFile.writeText(jsonBuilder.toString(), Charsets.UTF_8)
        println("Exported parity results for ${results.size} inputs to ${outFile.absolutePath}")
    }

    @Test
    fun benchmarkProductionGeneratorsPerformance() {
        val testInputs = listOf(
            "krna", "hogya", "krdo", "nhi", "pls", "msg", "hn", "abi",
            "school", "meeting", "system", "namaste", "bharat", "achhaaa"
        )

        // Warm up JVM
        repeat(500) {
            for (inp in testInputs) {
                ColloquialVariantGenerator.generate(inp)
                ChatAbbreviationGenerator.generate(inp)
                v2Model.transliterate(inp)
            }
        }

        val cvgTimesNs = mutableListOf<Long>()
        val cagTimesNs = mutableListOf<Long>()
        val endToEndTimesNs = mutableListOf<Long>()
        val candCounts = mutableListOf<Int>()

        repeat(200) {
            for (inp in testInputs) {
                val t1 = System.nanoTime()
                val ch = ColloquialVariantGenerator.generate(inp)
                val t2 = System.nanoTime()
                cvgTimesNs.add(t2 - t1)

                val t3 = System.nanoTime()
                val ah = ChatAbbreviationGenerator.generate(inp)
                val t4 = System.nanoTime()
                cagTimesNs.add(t4 - t3)

                val t5 = System.nanoTime()
                val res = v2Model.transliterate(inp)
                val t6 = System.nanoTime()
                endToEndTimesNs.add(t6 - t5)
                candCounts.add(res.size)
            }
        }

        fun percentiles(times: List<Long>): Map<String, Double> {
            val sorted = times.sorted()
            val n = sorted.size
            return mapOf(
                "p50" to sorted[(n * 0.50).toInt()] / 1_000.0,
                "p95" to sorted[(n * 0.95).toInt()] / 1_000.0,
                "p99" to sorted[(n * 0.99).toInt()] / 1_000.0,
                "max" to sorted.last() / 1_000.0
            )
        }

        val cvgStats = percentiles(cvgTimesNs)
        val cagStats = percentiles(cagTimesNs)
        val e2eStats = percentiles(endToEndTimesNs)

        val statsSummary = """
            KOTLIN PRODUCTION PERFORMANCE BENCHMARK (N=${cvgTimesNs.size} calls):
            ColloquialVariantGenerator (μs):
              P50: ${cvgStats["p50"]} μs
              P95: ${cvgStats["p95"]} μs
              P99: ${cvgStats["p99"]} μs
              Max: ${cvgStats["max"]} μs
            ChatAbbreviationGenerator (μs):
              P50: ${cagStats["p50"]} μs
              P95: ${cagStats["p95"]} μs
              P99: ${cagStats["p99"]} μs
              Max: ${cagStats["max"]} μs
            End-to-End V2 Pipeline (μs):
              P50: ${e2eStats["p50"]} μs
              P95: ${e2eStats["p95"]} μs
              P99: ${e2eStats["p99"]} μs
              Max: ${e2eStats["max"]} μs
            Candidate Count per Token:
              Avg: ${candCounts.average()}
              Max: ${candCounts.maxOrNull() ?: 0}
        """.trimIndent()

        println(statsSummary)

        val rootDir = File(System.getProperty("user.dir")).let { if (it.name == "input-engine") it.parentFile else it }
        val outDir = File(rootDir, "scratch/production_validation")
        outDir.mkdirs()
        val benchFile = File(outDir, "kotlin_benchmark_stats.json")
        benchFile.writeText("""
            {
              "samples": ${cvgTimesNs.size},
              "colloquial_variant_generator_us": {
                "p50": ${cvgStats["p50"]},
                "p95": ${cvgStats["p95"]},
                "p99": ${cvgStats["p99"]},
                "max": ${cvgStats["max"]}
              },
              "chat_abbreviation_generator_us": {
                "p50": ${cagStats["p50"]},
                "p95": ${cagStats["p95"]},
                "p99": ${cagStats["p99"]},
                "max": ${cagStats["max"]}
              },
              "end_to_end_v2_us": {
                "p50": ${e2eStats["p50"]},
                "p95": ${e2eStats["p95"]},
                "p99": ${e2eStats["p99"]},
                "max": ${e2eStats["max"]}
              },
              "candidate_count": {
                "avg": ${candCounts.average()},
                "max": ${candCounts.maxOrNull() ?: 0}
              }
            }
        """.trimIndent())
    }
}
