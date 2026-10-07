package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.floatOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.text.Normalizer
import kotlin.system.measureTimeMillis

/**
 * Step 9 Ablation Test Suite for Unknown-Name Generator V2.
 * Evaluates rule families independently and in combination on:
 * 1. Frozen N=4,924 Unknown-Name Authority
 * 2. N=1,085 Name Negative Controls
 */
class Step9_UnknownNameAblationTest {

    companion object {
        lateinit var rootDir: File
        lateinit var packedLexicon: PackedTransliterationLexicon
        lateinit var ngramModel: HindiNgramModel
        lateinit var codeSwitchModel: CodeSwitchModel
        lateinit var properNames: ProperNameLexicon
        lateinit var phonoGen: RomanPhonologicalCandidateGenerator
        lateinit var rankerV3: LearnedCandidateRanker
        lateinit var contextualRankerV3: ContextualHindiRanker
        val neuralCache = mutableMapOf<String, List<NeuralCandidate>>()

        lateinit var unknownNameItems: List<UnknownItem>
        lateinit var negativeControlItems: List<String>

        data class UnknownItem(
            val id: String,
            val raw: String,
            val canonical: String,
            val acceptableVariants: Set<String>,
            val category: String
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

            val neuralCacheFile = File(rootDir, "scratch/held_out_gpu_neural_results_b64.json")
            if (neuralCacheFile.exists()) {
                val jsonElem = Json.parseToJsonElement(neuralCacheFile.readText(Charsets.UTF_8)).jsonObject
                val results = jsonElem["results"]?.jsonArray
                if (results != null) {
                    for (item in results) {
                        val obj = item.jsonObject
                        val word = obj["word"]?.jsonPrimitive?.content?.trim()?.lowercase() ?: continue
                        val top3 = obj["top3"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
                        val scores = obj["scores"]?.jsonArray?.mapNotNull { it.jsonPrimitive.floatOrNull } ?: emptyList()
                        val ncList = top3.mapIndexed { idx, itm ->
                            val sc = if (idx < scores.size) scores[idx] else -3.0f
                            val scaledScore = ((sc + 3.0f) * 30.0f).toInt().coerceIn(0, 255)
                            NeuralCandidate(itm, scaledScore)
                        }
                        neuralCache[word] = ncList
                    }
                }
            }

            rankerV3 = LearnedCandidateRanker(
                weights = LearnedCandidateRanker.V3_WEIGHTS,
                ngramModel = ngramModel,
                codeSwitchModel = codeSwitchModel,
                isHindiLexiconWord = { packedLexicon.findCandidates(it).isNotEmpty() },
                version = 3
            )
            contextualRankerV3 = ContextualHindiRanker(ngramModel, codeSwitchModel, rankerV3)

            // Load 4,924 unknown names
            val unkFile = File(rootDir, "scratch/production_validation/step6_canonical_4924_unknown_names.json")
            val unkArray = Json.parseToJsonElement(unkFile.readText(Charsets.UTF_8)).jsonArray
            val uList = mutableListOf<UnknownItem>()
            for ((idx, elem) in unkArray.withIndex()) {
                val obj = elem.jsonObject
                val stableId = String.format("UNK_%04d", idx + 1)
                val rawRoman = obj["roman"]!!.jsonPrimitive.content.trim().lowercase()
                val canonical = Normalizer.normalize(obj["canonical"]!!.jsonPrimitive.content.trim(), Normalizer.Form.NFC)
                val acceptableVariants = obj["acceptable_variants"]?.jsonArray?.map {
                    Normalizer.normalize(it.jsonPrimitive.content.trim(), Normalizer.Form.NFC)
                }?.toSet() ?: setOf(canonical)
                val category = obj["category"]?.jsonPrimitive?.content ?: "UNKNOWN"
                uList.add(UnknownItem(stableId, rawRoman, canonical, acceptableVariants, category))
            }
            unknownNameItems = uList

            // Load 1,085 negative controls
            val negFile = File(rootDir, "scratch/production_validation/name_negative_control_authority_v1.json")
            require(negFile.exists()) { "Negative control authority file missing: ${negFile.absolutePath}" }
            val negJson = Json.parseToJsonElement(negFile.readText(Charsets.UTF_8)).jsonObject
            val negArray = negJson["items"]!!.jsonArray
            val nList = mutableListOf<String>()
            for (elem in negArray) {
                val raw = elem.jsonObject["token"]!!.jsonPrimitive.content.trim().lowercase()
                nList.add(raw)
            }
            negativeControlItems = nList
        }
    }

    data class EvalResult(
        val name: String,
        val oracle: Int,
        val top10: Int,
        val top5: Int,
        val top3: Int,
        val top1: Int,
        val meanCands: Float,
        val p50Cands: Float,
        val p95Cands: Float,
        val p99Cands: Float,
        val maxCands: Int,
        val negPollutionPure: Int,
        val negPollutionAny: Int,
        val elapsedMs: Long
    )

    private fun evaluateConfiguration(
        name: String,
        generator: UnknownNamePhoneticGenerator
    ): EvalResult {
        // Construct pipeline with this specific generator
        val model = HindiTransliterationModel(
            customLexicon = packedLexicon,
            contextualRanker = contextualRankerV3,
            properNameLexicon = properNames,
            phonologicalGenerator = phonoGen,
            neuralCandidateProvider = { word -> neuralCache[word] ?: emptyList() },
            unknownNameGenerator = generator
        )

        var oracleHits = 0
        var top10Hits = 0
        var top5Hits = 0
        var top3Hits = 0
        var top1Hits = 0
        val candCounts = mutableListOf<Int>()

        val elapsed = measureTimeMillis {
            for (item in unknownNameItems) {
                val lattice = model.buildCandidateLattice(item.raw, emptyList(), null)
                val ranked = contextualRankerV3.rank(
                    lattice = lattice,
                    rawLatinInput = item.raw,
                    precedingWords = emptyList(),
                    language = TransliterationLanguage.HINDI,
                    enforceSmartRawLatinVisible = false
                )

                val texts = ranked.map { it.commitText }
                candCounts.add(texts.size)

                val goldPresent = texts.any { it in item.acceptableVariants }
                if (goldPresent) {
                    oracleHits++
                    val rank = texts.indexOfFirst { it in item.acceptableVariants } + 1
                    if (rank in 1..10) top10Hits++
                    if (rank in 1..5) top5Hits++
                    if (rank in 1..3) top3Hits++
                    if (rank == 1) top1Hits++
                }
            }
        }

        candCounts.sort()
        val n = candCounts.size
        val meanC = candCounts.average().toFloat()
        val p50 = candCounts[n / 2].toFloat()
        val p95 = candCounts[(n * 0.95).toInt()].toFloat()
        val p99 = candCounts[(n * 0.99).toInt()].toFloat()
        val maxC = candCounts.last()

        // Test Negative Control Pollution (1,085 items)
        var negPure = 0
        var negAny = 0
        for (raw in negativeControlItems) {
            val lattice = model.buildCandidateLattice(raw, emptyList(), null)
            val ranked = contextualRankerV3.rank(
                lattice = lattice,
                rawLatinInput = raw,
                precedingWords = emptyList(),
                language = TransliterationLanguage.HINDI,
                enforceSmartRawLatinVisible = true
            )
            if (ranked.isNotEmpty()) {
                val top1Text = ranked[0].commitText
                val latCand = lattice.get(top1Text)
                if (latCand != null && latCand.sources.contains(CandidateSource.UNKNOWN_NAME_PHONETIC)) {
                    if (latCand.sources.size == 1) {
                        negPure++
                    }
                    negAny++
                }
            }
        }

        return EvalResult(
            name = name,
            oracle = oracleHits,
            top10 = top10Hits,
            top5 = top5Hits,
            top3 = top3Hits,
            top1 = top1Hits,
            meanCands = meanC,
            p50Cands = p50,
            p95Cands = p95,
            p99Cands = p99,
            maxCands = maxC,
            negPollutionPure = negPure,
            negPollutionAny = negAny,
            elapsedMs = elapsed
        )
    }

    @Test
    fun testRunStep9AblationMatrix() {
        val configs = listOf(
            "BASELINE" to UnknownNamePhoneticGenerator(
                maxHypotheses = 6, beamWidth = 12,
                enableRetroflexFlapR = false, enableWordFinalY = false,
                enableRetroflexGeminates = false, enableStemSchwaBalance = false
            ),
            "ABL1_CAPACITY_8" to UnknownNamePhoneticGenerator(
                maxHypotheses = 8, beamWidth = 14,
                enableRetroflexFlapR = false, enableWordFinalY = false,
                enableRetroflexGeminates = false, enableStemSchwaBalance = false
            ),
            "ABL2_RULE_RETROFLEX_R" to UnknownNamePhoneticGenerator(
                maxHypotheses = 6, beamWidth = 12,
                enableRetroflexFlapR = true, enableWordFinalY = false,
                enableRetroflexGeminates = false, enableStemSchwaBalance = false
            ),
            "ABL3_RULE_FINAL_Y" to UnknownNamePhoneticGenerator(
                maxHypotheses = 6, beamWidth = 12,
                enableRetroflexFlapR = false, enableWordFinalY = true,
                enableRetroflexGeminates = false, enableStemSchwaBalance = false
            ),
            "ABL4_RULE_GEMINATES" to UnknownNamePhoneticGenerator(
                maxHypotheses = 6, beamWidth = 12,
                enableRetroflexFlapR = false, enableWordFinalY = false,
                enableRetroflexGeminates = true, enableStemSchwaBalance = false
            ),
            "ABL5_RULE_STEM_SCHWA" to UnknownNamePhoneticGenerator(
                maxHypotheses = 6, beamWidth = 12,
                enableRetroflexFlapR = false, enableWordFinalY = false,
                enableRetroflexGeminates = false, enableStemSchwaBalance = true
            ),
            "COMBINED_V2_BOUNDED_8" to UnknownNamePhoneticGenerator(
                maxHypotheses = 8, beamWidth = 14,
                enableRetroflexFlapR = true, enableWordFinalY = true,
                enableRetroflexGeminates = true, enableStemSchwaBalance = true
            ),
            "COMBINED_V2_BOUNDED_10" to UnknownNamePhoneticGenerator(
                maxHypotheses = 10, beamWidth = 16,
                enableRetroflexFlapR = true, enableWordFinalY = true,
                enableRetroflexGeminates = true, enableStemSchwaBalance = true
            ),
            "TARGETED_ACCEPTED_CAP6" to UnknownNamePhoneticGenerator(
                maxHypotheses = 6, beamWidth = 12,
                enableRetroflexFlapR = true, enableWordFinalY = true,
                enableRetroflexGeminates = true, enableStemSchwaBalance = false
            ),
            "TARGETED_ACCEPTED_CAP7" to UnknownNamePhoneticGenerator(
                maxHypotheses = 7, beamWidth = 13,
                enableRetroflexFlapR = true, enableWordFinalY = true,
                enableRetroflexGeminates = true, enableStemSchwaBalance = false
            ),
            "TARGETED_ACCEPTED_CAP8" to UnknownNamePhoneticGenerator(
                maxHypotheses = 8, beamWidth = 14,
                enableRetroflexFlapR = true, enableWordFinalY = true,
                enableRetroflexGeminates = true, enableStemSchwaBalance = false
            )
        )

        val results = mutableListOf<EvalResult>()
        for ((name, gen) in configs) {
            println("Evaluating ablation: $name ...")
            val r = evaluateConfiguration(name, gen)
            results.add(r)
            println("  Oracle: ${r.oracle}/4924 (${String.format("%.2f", r.oracle * 100.0 / 4924)}%), Top10: ${r.top10}, Top3: ${r.top3}, Top1: ${r.top1}, MeanCands: ${String.format("%.2f", r.meanCands)}, NegPure: ${r.negPollutionPure}, Time: ${r.elapsedMs}ms")
        }

        // Export ablation results to scratch
        val outDir = File(rootDir, "scratch/production_validation")
        outDir.mkdirs()
        val outFile = File(outDir, "step9_ablation_results.json")
        val sb = StringBuilder()
        sb.append("[\n")
        for ((idx, r) in results.withIndex()) {
            val comma = if (idx == results.size - 1) "" else ","
            sb.append("  {\n")
            sb.append("    \"name\": \"${r.name}\",\n")
            sb.append("    \"oracle\": ${r.oracle},\n")
            sb.append("    \"oracle_pct\": ${r.oracle * 100.0 / 4924},\n")
            sb.append("    \"top10\": ${r.top10},\n")
            sb.append("    \"top10_pct\": ${r.top10 * 100.0 / 4924},\n")
            sb.append("    \"top5\": ${r.top5},\n")
            sb.append("    \"top5_pct\": ${r.top5 * 100.0 / 4924},\n")
            sb.append("    \"top3\": ${r.top3},\n")
            sb.append("    \"top3_pct\": ${r.top3 * 100.0 / 4924},\n")
            sb.append("    \"top1\": ${r.top1},\n")
            sb.append("    \"top1_pct\": ${r.top1 * 100.0 / 4924},\n")
            sb.append("    \"mean_cands\": ${r.meanCands},\n")
            sb.append("    \"p50_cands\": ${r.p50Cands},\n")
            sb.append("    \"p95_cands\": ${r.p95Cands},\n")
            sb.append("    \"p99_cands\": ${r.p99Cands},\n")
            sb.append("    \"max_cands\": ${r.maxCands},\n")
            sb.append("    \"neg_pollution_pure\": ${r.negPollutionPure},\n")
            sb.append("    \"neg_pollution_any\": ${r.negPollutionAny},\n")
            sb.append("    \"elapsed_ms\": ${r.elapsedMs}\n")
            sb.append("  }$comma\n")
        }
        sb.append("]\n")
        outFile.writeText(sb.toString(), Charsets.UTF_8)
        println("Exported ablation matrix to ${outFile.absolutePath}")
    }
}
