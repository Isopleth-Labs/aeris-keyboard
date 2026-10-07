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

/**
 * Phase 9 Part 1: Freeze Generation Baseline on N=4,924 Unknown Names Authority.
 *
 * Runs all 4,924 items through production Kotlin pipeline:
 * - PackedTransliterationLexicon (35.6 MB production AERX)
 * - CandidateLattice
 * - LearnedCandidateRanker V3 (weights frozen)
 *
 * Instruments candidate funnel, generator diagnostics, pruning, and exports
 * scratch/production_validation/step9_baseline_unknown_names_4924.json
 */
class Step9_FreezeUnknownNamesBaselineTest {

    companion object {
        lateinit var rootDir: File
        lateinit var packedLexicon: PackedTransliterationLexicon
        lateinit var ngramModel: HindiNgramModel
        lateinit var codeSwitchModel: CodeSwitchModel
        lateinit var properNames: ProperNameLexicon
        lateinit var phonoGen: RomanPhonologicalCandidateGenerator
        lateinit var rankerV3: LearnedCandidateRanker
        lateinit var contextualRankerV3: ContextualHindiRanker
        lateinit var v2LearnedV3: HindiTransliterationModel
        val neuralCache = mutableMapOf<String, List<NeuralCandidate>>()

        // Diagnostic generators for tracing pruning vs truncation
        val wideTruncGen = UnknownNamePhoneticGenerator(maxHypotheses = 100, beamWidth = 12)
        val unboundedGen = UnknownNamePhoneticGenerator(maxHypotheses = 100, beamWidth = 100)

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
            v2LearnedV3 = HindiTransliterationModel(
                customLexicon = packedLexicon,
                contextualRanker = contextualRankerV3,
                properNameLexicon = properNames,
                phonologicalGenerator = phonoGen,
                neuralCandidateProvider = { word -> neuralCache[word] ?: emptyList() }
            )
        }
    }

    @Test
    fun testExportStep9_BaselineUnknownNames4924() {
        val authorityFile = File(rootDir, "scratch/production_validation/step6_canonical_4924_unknown_names.json")
        require(authorityFile.exists()) { "Step 6 canonical 4,924 authority missing: ${authorityFile.absolutePath}" }

        val jsonArray = Json.parseToJsonElement(authorityFile.readText(Charsets.UTF_8)).jsonArray
        assertEquals("Total authority count must be 4,924", 4924, jsonArray.size)

        val outDir = File(rootDir, "scratch/production_validation")
        outDir.mkdirs()
        val outFile = File(outDir, "step9_baseline_unknown_names_4924.json")

        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"step\": \"PHASE9_PART1_FREEZE_GENERATION_BASELINE\",\n")
        sb.append("  \"total_items\": ${jsonArray.size},\n")
        sb.append("  \"items\": [\n")

        var oracleHits = 0
        var top10Hits = 0
        var top5Hits = 0
        var top3Hits = 0
        var top1Hits = 0

        var goldTruncatedByMaxHypo = 0
        var goldPrunedByBeamWidth = 0
        var goldExistedPrePrune = 0

        val categoryCounts = mutableMapOf<String, Int>()
        val categoryOracle = mutableMapOf<String, Int>()

        for ((idx, elem) in jsonArray.withIndex()) {
            val obj = elem.jsonObject
            val stableId = String.format("UNK_%04d", idx + 1)
            val rawRoman = obj["roman"]!!.jsonPrimitive.content.trim().lowercase()
            val canonical = Normalizer.normalize(obj["canonical"]!!.jsonPrimitive.content.trim(), Normalizer.Form.NFC)
            val acceptableVariants = obj["acceptable_variants"]?.jsonArray?.map {
                Normalizer.normalize(it.jsonPrimitive.content.trim(), Normalizer.Form.NFC)
            }?.toSet() ?: setOf(canonical)
            val category = obj["category"]?.jsonPrimitive?.content ?: "UNKNOWN"

            categoryCounts[category] = (categoryCounts[category] ?: 0) + 1

            // 1. Build CandidateLattice directly
            val lattice = v2LearnedV3.buildCandidateLattice(rawRoman, emptyList(), null)
            val ranked = contextualRankerV3.rank(
                lattice = lattice,
                rawLatinInput = rawRoman,
                precedingWords = emptyList(),
                language = TransliterationLanguage.HINDI,
                enforceSmartRawLatinVisible = false
            )

            val candTexts = ranked.map { it.commitText }
            val candCount = ranked.size

            val goldPresent = candTexts.any { it in acceptableVariants }
            val bestGoldRank = if (goldPresent) {
                candTexts.indexOfFirst { it in acceptableVariants } + 1
            } else {
                -1
            }

            if (goldPresent) oracleHits++
            if (bestGoldRank in 1..10) top10Hits++
            if (bestGoldRank in 1..5) top5Hits++
            if (bestGoldRank in 1..3) top3Hits++
            if (bestGoldRank == 1) top1Hits++

            if (goldPresent) {
                categoryOracle[category] = (categoryOracle[category] ?: 0) + 1
            }

            // Find matching gold candidate in lattice to extract exact generator sources & phonetic cost
            var matchingGoldText = ""
            var goldGenerators = emptyList<String>()
            var goldPhoneticCost = -1.0f

            if (goldPresent) {
                matchingGoldText = candTexts.first { it in acceptableVariants }
                val latCand = lattice.get(matchingGoldText)
                if (latCand != null) {
                    goldGenerators = latCand.sources.map { it.name }.sorted()
                    goldPhoneticCost = latCand.phoneticCost
                }
            }

            // Diagnostic funnel checks:
            // Check wideTruncGen (maxHypotheses = 100, beamWidth = 12)
            val wideTruncHypos = wideTruncGen.generateHypotheses(rawRoman).map { it.devanagariText }
            val inWideTrunc = acceptableVariants.any { it in wideTruncHypos }

            // Check unboundedGen (maxHypotheses = 100, beamWidth = 100)
            val unboundedHypos = unboundedGen.generateHypotheses(rawRoman).map { it.devanagariText }
            val inUnbounded = acceptableVariants.any { it in unboundedHypos }

            val prodPhoneticHypos = lattice.candidates()
                .filter { CandidateSource.UNKNOWN_NAME_PHONETIC in it.sources }
                .map { it.text }
            val inProdPhonetic = acceptableVariants.any { it in prodPhoneticHypos }

            // Did gold exist pre-prune (in unbounded beam)?
            val existedPrePrune = inUnbounded
            if (existedPrePrune) goldExistedPrePrune++

            // Did beam pruning remove it? (Existed in unbounded beam 100, but lost in beam 12)
            val wasBeamPruned = inUnbounded && !inWideTrunc
            if (wasBeamPruned) goldPrunedByBeamWidth++

            // Did maxHypotheses truncation remove it? (Survives beam 12, but cut by maxHypo 6)
            val wasMaxHypoTruncated = inWideTrunc && !inProdPhonetic
            if (wasMaxHypoTruncated) goldTruncatedByMaxHypo++

            // General pruning flag: either beam pruned or maxHypo truncated
            val wasPruned = wasBeamPruned || wasMaxHypoTruncated

            val acceptableVariantsJson = acceptableVariants.map { "\"${it.replace("\"", "\\\"")}\"" }.joinToString(", ")
            val candListJson = candTexts.map { "\"${it.replace("\"", "\\\"")}\"" }.joinToString(", ")
            val candSourcesJson = ranked.map { c ->
                val latCand = lattice.get(c.commitText)
                val srcs = latCand?.sources?.map { it.name }?.sorted() ?: listOf(c.source)
                "\"${c.commitText}\": [${srcs.joinToString(", ") { "\"$it\"" }}]"
            }.joinToString(",\n        ")
            val goldGensJson = goldGenerators.joinToString(", ") { "\"$it\"" }

            sb.append("    {\n")
            sb.append("      \"id\": \"$stableId\",\n")
            sb.append("      \"raw\": \"$rawRoman\",\n")
            sb.append("      \"category\": \"$category\",\n")
            sb.append("      \"canonical\": \"${canonical.replace("\"", "\\\"")}\",\n")
            sb.append("      \"acceptable_variants\": [$acceptableVariantsJson],\n")
            sb.append("      \"candidate_count\": $candCount,\n")
            sb.append("      \"gold_present\": $goldPresent,\n")
            sb.append("      \"best_gold_rank\": $bestGoldRank,\n")
            sb.append("      \"gold_text\": \"${matchingGoldText.replace("\"", "\\\"")}\",\n")
            sb.append("      \"gold_generators\": [$goldGensJson],\n")
            sb.append("      \"gold_phonetic_cost\": $goldPhoneticCost,\n")
            sb.append("      \"gold_existed_pre_prune\": $existedPrePrune,\n")
            sb.append("      \"gold_beam_pruned\": $wasBeamPruned,\n")
            sb.append("      \"gold_max_hypotheses_truncated\": $wasMaxHypoTruncated,\n")
            sb.append("      \"gold_pruned\": $wasPruned,\n")
            sb.append("      \"candidates\": [$candListJson]\n")
            sb.append("    }")
            if (idx < jsonArray.size - 1) sb.append(",")
            sb.append("\n")
        }

        val n = jsonArray.size.toDouble()
        val oraclePct = oracleHits * 100.0 / n
        val top10Pct = top10Hits * 100.0 / n
        val top5Pct = top5Hits * 100.0 / n
        val top3Pct = top3Hits * 100.0 / n
        val top1Pct = top1Hits * 100.0 / n

        sb.append("  ],\n")
        sb.append("  \"summary\": {\n")
        sb.append("    \"total_items\": ${jsonArray.size},\n")
        sb.append("    \"oracle_hits\": $oracleHits,\n")
        sb.append("    \"oracle_rate\": $oraclePct,\n")
        sb.append("    \"top10_hits\": $top10Hits,\n")
        sb.append("    \"top10_rate\": $top10Pct,\n")
        sb.append("    \"top5_hits\": $top5Hits,\n")
        sb.append("    \"top5_rate\": $top5Pct,\n")
        sb.append("    \"top3_hits\": $top3Hits,\n")
        sb.append("    \"top3_rate\": $top3Pct,\n")
        sb.append("    \"top1_hits\": $top1Hits,\n")
        sb.append("    \"top1_rate\": $top1Pct,\n")
        sb.append("    \"gold_existed_pre_prune\": $goldExistedPrePrune,\n")
        sb.append("    \"gold_beam_pruned\": $goldPrunedByBeamWidth,\n")
        sb.append("    \"gold_max_hypotheses_truncated\": $goldTruncatedByMaxHypo\n")
        sb.append("  }\n")
        sb.append("}\n")

        outFile.writeText(sb.toString(), Charsets.UTF_8)
        println("Production Kotlin N=4,924 baseline export complete -> ${outFile.absolutePath}")
        println(String.format("  Oracle Recall : %d / 4924 = %5.2f%%", oracleHits, oraclePct))
        println(String.format("  Top-10 Recall : %d / 4924 = %5.2f%%", top10Hits, top10Pct))
        println(String.format("  Top-5 Recall  : %d / 4924 = %5.2f%%", top5Hits, top5Pct))
        println(String.format("  Top-3 Recall  : %d / 4924 = %5.2f%%", top3Hits, top3Pct))
        println(String.format("  Top-1 Accuracy: %d / 4924 = %5.2f%%", top1Hits, top1Pct))
        println(String.format("  Gold Existed Pre-Prune (Unbounded Beam 100): %d / 4924 = %5.2f%%",
            goldExistedPrePrune, goldExistedPrePrune * 100.0 / n))
        println(String.format("  Gold Beam-Pruned (Lost from Beam 100 to 12): %d / 4924 = %5.2f%%",
            goldPrunedByBeamWidth, goldPrunedByBeamWidth * 100.0 / n))
        println(String.format("  Gold Max-Hypo Truncated (Survives Beam 12, cut by max 6): %d / 4924 = %5.2f%%",
            goldTruncatedByMaxHypo, goldTruncatedByMaxHypo * 100.0 / n))

        println("\nPer-Category Oracle Distribution:")
        for ((cat, total) in categoryCounts) {
            val hits = categoryOracle[cat] ?: 0
            println(String.format("  %-30s N=%4d | Oracle=%4d (%5.2f%%)",
                cat, total, hits, hits * 100.0 / total))
        }

        assertTrue("Oracle must be approximately 51.48%", Math.abs(oraclePct - 51.48) < 1.0)
    }
}
