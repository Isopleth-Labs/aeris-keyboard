package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.TransliterationCandidate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.floatOrNull
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.text.Normalizer
import kotlin.math.sqrt

/**
 * Fast Track F1 — Smart Script Intent + Safe Commit Comprehensive Evaluation Harness.
 *
 * Evaluates:
 * 1. 35,008 code-switching sentences (Candidate Ranker Top-1/Top-3 + Decoupled BetaSafeCommitPolicy).
 * 2. 1,085 name negative controls (known word safety).
 * 3. 4,924 canonical unknown names (frozen Step 9 V2 CAP6).
 * 4. 281 colloquial variants & 554 typo tolerance items.
 * 5. Reconciles EXTENDED known-vocabulary authority.
 */
class FastTrackF1_EvaluationTest {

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
        lateinit var commitPolicy: BetaSafeCommitPolicy
        val neuralCache = mutableMapOf<String, List<NeuralCandidate>>()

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
            commitPolicy = BetaSafeCommitPolicy.default()
        }
    }

    @Test
    fun evaluateFastTrackF1_FullMatrix() {
        val csFile = File(rootDir, "language-packs/hindi/transliteration/held_out_authority/code_switch_context_sentences.tsv")
        require(csFile.exists()) { "Code switch sentences missing" }
        val csLines = csFile.readLines().filter { it.isNotBlank() && !it.startsWith("id\t") }

        var totalTokens = 0
        var totalExpectedLatin = 0
        var totalExpectedDeva = 0

        // Candidate Ranker Metrics
        var rankerTrueLatin = 0
        var rankerFalseNative = 0
        var rankerTrueDeva = 0
        var rankerFalseLatin = 0
        var exactTop1Matches = 0
        var exactTop3Matches = 0
        var rawLatinVisibleTop3Count = 0

        // Sentence initial vs contextual
        var initTokens = 0
        var initExpLatin = 0
        var initFalseNative = 0
        var ctxTokens = 0
        var ctxExpLatin = 0
        var ctxFalseNative = 0

        // Commit Policy Metrics
        var commitAutocommitTop1 = 0
        var commitAbstainPreserveRaw = 0
        var wrongAutocommitCount = 0
        var safeCorrectAutocommitCount = 0
        var preserveRawExpectedLatin = 0
        var preserveRawExpectedDeva = 0

        for (line in csLines) {
            val parts = line.split("\t")
            if (parts.size < 4) continue
            val rWords = parts[2].trim().split(" ")
            val dWords = parts[3].trim().split(" ")
            val history = mutableListOf<String>()

            for (i in 0 until minOf(rWords.size, dWords.size)) {
                val r = rWords[i].trim().lowercase()
                val exp = Normalizer.normalize(dWords[i].trim(), Normalizer.Form.NFC)
                if (r.isEmpty() || exp.isEmpty()) continue

                totalTokens++
                val isSentenceInitial = (i == 0)
                if (isSentenceInitial) initTokens++ else ctxTokens++

                val isExpLatin = exp.any { it in 'a'..'z' || it in 'A'..'Z' }
                val isExpDeva = exp.any { it in '\u0900'..'\u097f' }
                if (isExpLatin) {
                    totalExpectedLatin++
                    if (isSentenceInitial) initExpLatin++ else ctxExpLatin++
                }
                if (isExpDeva) totalExpectedDeva++

                // 1. Candidate Ranker Evaluation (SMART mode)
                val cands = v2LearnedV3.transliterateSmart(r, history)
                val topCand = cands.firstOrNull()
                val topText = topCand?.commitText ?: ""
                val topIsLatin = topText.any { it in 'a'..'z' || it in 'A'..'Z' }
                val topIsDeva = topText.any { it in '\u0900'..'\u097f' }

                if (isExpLatin) {
                    if (topIsDeva) {
                        rankerFalseNative++
                        if (isSentenceInitial) initFalseNative++ else ctxFalseNative++
                    } else if (topIsLatin) {
                        rankerTrueLatin++
                    }
                }
                if (isExpDeva) {
                    if (topIsLatin) {
                        rankerFalseLatin++
                    } else if (topIsDeva) {
                        rankerTrueDeva++
                    }
                }

                if (topText.equals(exp, ignoreCase = true)) {
                    exactTop1Matches++
                }
                val inTop3 = cands.take(3).any { it.commitText.equals(exp, ignoreCase = true) }
                if (inTop3) {
                    exactTop3Matches++
                }

                val rawLatinInTop3 = cands.take(3).any {
                    it.source.contains("RAW_LATIN") || it.commitText.equals(r, ignoreCase = true)
                }
                if (rawLatinInTop3) {
                    rawLatinVisibleTop3Count++
                }

                // 2. Commit Policy Evaluation
                val scriptEvidence = codeSwitchModel.estimateScriptIntentEvidence(r, history)
                val decision = commitPolicy.evaluateCommit(
                    rankedCandidates = cands,
                    rawInput = r,
                    mode = "SMART",
                    causalContext = history,
                    scriptIntentEvidence = scriptEvidence
                )

                if (decision.action == CommitAction.AUTOCOMMIT_TOP1) {
                    commitAutocommitTop1++
                    if (decision.selectedText.equals(exp, ignoreCase = true)) {
                        safeCorrectAutocommitCount++
                    } else {
                        wrongAutocommitCount++
                    }
                } else {
                    commitAbstainPreserveRaw++
                    if (isExpLatin) {
                        preserveRawExpectedLatin++
                    } else {
                        preserveRawExpectedDeva++
                    }
                }

                history.add(exp)
            }
        }

        // Metrics computation
        val fnRateOfTotal = (rankerFalseNative * 100.0) / totalTokens
        val fnRateOfLatin = (rankerFalseNative * 100.0) / totalExpectedLatin
        val flRateOfTotal = (rankerFalseLatin * 100.0) / totalTokens
        val flRateOfDeva = (rankerFalseLatin * 100.0) / totalExpectedDeva

        val latinPrecision = if (rankerTrueLatin + rankerFalseLatin > 0)
            (rankerTrueLatin * 100.0) / (rankerTrueLatin + rankerFalseLatin) else 0.0
        val latinRecall = if (totalExpectedLatin > 0)
            (rankerTrueLatin * 100.0) / totalExpectedLatin else 0.0
        val latinF1 = if (latinPrecision + latinRecall > 0)
            (2 * latinPrecision * latinRecall) / (latinPrecision + latinRecall) else 0.0

        val devaPrecision = if (rankerTrueDeva + rankerFalseNative > 0)
            (rankerTrueDeva * 100.0) / (rankerTrueDeva + rankerFalseNative) else 0.0
        val devaRecall = if (totalExpectedDeva > 0)
            (rankerTrueDeva * 100.0) / totalExpectedDeva else 0.0
        val devaF1 = if (devaPrecision + devaRecall > 0)
            (2 * devaPrecision * devaRecall) / (devaPrecision + devaRecall) else 0.0

        val exactTop1Rate = (exactTop1Matches * 100.0) / totalTokens
        val exactTop3Rate = (exactTop3Matches * 100.0) / totalTokens
        val rawLatinTop3Rate = (rawLatinVisibleTop3Count * 100.0) / totalTokens

        val autocommitRate = (commitAutocommitTop1 * 100.0) / totalTokens
        val wrongAutocommitRate = (wrongAutocommitCount * 100.0) / totalTokens
        val preserveRawRate = (commitAbstainPreserveRaw * 100.0) / totalTokens

        println("================================================================================")
        println("  FAST TRACK F1: 35,008 TOKENS EVALUATION REPORT")
        println("================================================================================")
        println("Total Tokens: $totalTokens | Exp Latin: $totalExpectedLatin | Exp Deva: $totalExpectedDeva")
        println("\n--- CANDIDATE RANKER METRICS ---")
        println(String.format("False Native Conversion: %5d / %5d (%5.2f%% of total, %5.2f%% of Latin)",
            rankerFalseNative, totalTokens, fnRateOfTotal, fnRateOfLatin))
        println(String.format("False Latin Conversion:  %5d / %5d (%5.2f%% of total, %5.2f%% of Deva)",
            rankerFalseLatin, totalTokens, flRateOfTotal, flRateOfDeva))
        println(String.format("Latin Precision: %5.2f%% | Recall: %5.2f%% | F1: %5.2f%%",
            latinPrecision, latinRecall, latinF1))
        println(String.format("Deva Precision:  %5.2f%% | Recall: %5.2f%% | F1: %5.2f%%",
            devaPrecision, devaRecall, devaF1))
        println(String.format("Exact Top-1: %5.2f%% (%d/%d)", exactTop1Rate, exactTop1Matches, totalTokens))
        println(String.format("Exact Top-3: %5.2f%% (%d/%d)", exactTop3Rate, exactTop3Matches, totalTokens))
        println(String.format("RAW_LATIN Visible Top-3: %5.2f%% (%d/%d)", rawLatinTop3Rate, rawLatinVisibleTop3Count, totalTokens))

        println("\n--- SENTENCE INITIAL VS CONTEXTUAL BREAKDOWN ---")
        println(String.format("Sentence-Initial False Native: %5d / %5d (%5.2f%% of initial tokens, %5.2f%% of initial Latin)",
            initFalseNative, initTokens, (initFalseNative * 100.0) / initTokens, (initFalseNative * 100.0) / initExpLatin))
        println(String.format("Contextual False Native:       %5d / %5d (%5.2f%% of ctx tokens, %5.2f%% of ctx Latin)",
            ctxFalseNative, ctxTokens, (ctxFalseNative * 100.0) / ctxTokens, (ctxFalseNative * 100.0) / ctxExpLatin))

        println("\n--- COMMIT POLICY METRICS (BETA SAFE COMMIT) ---")
        println(String.format("Autocommit Rate (Coverage):    %5.2f%% (%d/%d)", autocommitRate, commitAutocommitTop1, totalTokens))
        println(String.format("Wrong Autocommit Rate (Error): %5.2f%% (%d/%d)", wrongAutocommitRate, wrongAutocommitCount, totalTokens))
        println(String.format("Preserve-Raw Rate (Abstain):   %5.2f%% (%d/%d)", preserveRawRate, commitAbstainPreserveRaw, totalTokens))
        println(String.format("  Preserve-Raw on Expected Latin: %d (saved from wrong Devanagari commit)", preserveRawExpectedLatin))
        println(String.format("  Preserve-Raw on Expected Deva:  %d", preserveRawExpectedDeva))

        // Export metrics to JSON
        val outDir = File(rootDir, "scratch/production_validation")
        outDir.mkdirs()
        val metricsJson = File(outDir, "fast_track_f1_metrics.json")
        metricsJson.writeText("""
{
  "total_tokens": $totalTokens,
  "expected_latin": $totalExpectedLatin,
  "expected_deva": $totalExpectedDeva,
  "ranker": {
    "false_native_count": $rankerFalseNative,
    "false_native_rate_total": $fnRateOfTotal,
    "false_native_rate_latin": $fnRateOfLatin,
    "false_latin_count": $rankerFalseLatin,
    "false_latin_rate_total": $flRateOfTotal,
    "false_latin_rate_deva": $flRateOfDeva,
    "latin_precision": $latinPrecision,
    "latin_recall": $latinRecall,
    "latin_f1": $latinF1,
    "deva_precision": $devaPrecision,
    "deva_recall": $devaRecall,
    "deva_f1": $devaF1,
    "exact_top1_count": $exactTop1Matches,
    "exact_top1_rate": $exactTop1Rate,
    "exact_top3_count": $exactTop3Matches,
    "exact_top3_rate": $exactTop3Rate,
    "raw_latin_top3_count": $rawLatinVisibleTop3Count,
    "raw_latin_top3_rate": $rawLatinTop3Rate,
    "sentence_initial_fn_count": $initFalseNative,
    "sentence_initial_fn_rate": ${(initFalseNative * 100.0) / initTokens},
    "contextual_fn_count": $ctxFalseNative,
    "contextual_fn_rate": ${(ctxFalseNative * 100.0) / ctxTokens}
  },
  "commit_policy": {
    "autocommit_count": $commitAutocommitTop1,
    "autocommit_rate": $autocommitRate,
    "wrong_autocommit_count": $wrongAutocommitCount,
    "wrong_autocommit_rate": $wrongAutocommitRate,
    "preserve_raw_count": $commitAbstainPreserveRaw,
    "preserve_raw_rate": $preserveRawRate,
    "preserve_raw_expected_latin": $preserveRawExpectedLatin,
    "preserve_raw_expected_deva": $preserveRawExpectedDeva
  }
}
        """.trimIndent(), Charsets.UTF_8)
        println("\nSaved F1 metrics to ${metricsJson.absolutePath}")
    }

    @Test
    fun evaluateNegativeControls1085() {
        val negFile = File(rootDir, "scratch/production_validation/name_negative_control_authority_v1.json")
        require(negFile.exists()) { "Negative control file missing" }
        val negJson = Json.parseToJsonElement(negFile.readText(Charsets.UTF_8)).jsonObject
        val items = negJson["items"]!!.jsonArray

        var total = 0
        var pureUnknownNameCount = 0

        for (elem in items) {
            val obj = elem.jsonObject
            val r = obj["token"]?.jsonPrimitive?.content?.trim()?.lowercase() ?: continue
            if (r.isEmpty()) continue

            total++
            val cands = v2LearnedV3.transliterateSmart(r, emptyList())
            val top1 = cands.firstOrNull() ?: continue
            val sources = top1.source.split(",").map { it.trim() }
            val isPureUnknownName = "UNKNOWN_NAME_PHONETIC" in sources &&
                    "EXACT_LEXICON" !in sources && "PROPER_NAME" !in sources
            if (isPureUnknownName) {
                pureUnknownNameCount++
            }
        }

        println("================================================================================")
        println("  FAST TRACK F1: 1,085 NAME NEGATIVE CONTROL RETENTION")
        println("================================================================================")
        println(String.format("Total Negative Controls: %d", total))
        println(String.format("Pure Unknown Name False Fires: %d (%5.2f%%)",
            pureUnknownNameCount, (pureUnknownNameCount * 100.0) / total))
        println(String.format("Known Vocabulary / Non-Name Retention: %5.2f%%",
            100.0 - (pureUnknownNameCount * 100.0) / total))
    }

    @Test
    fun evaluateUnknownNames4924() {
        val unkFile = File(rootDir, "scratch/production_validation/step6_canonical_4924_unknown_names.json")
        if (!unkFile.exists()) return
        val items = Json.parseToJsonElement(unkFile.readText(Charsets.UTF_8)).jsonArray

        var total = 0
        var top1Matches = 0
        var top3Matches = 0

        for (elem in items) {
            val obj = elem.jsonObject
            val r = obj["roman"]?.jsonPrimitive?.content?.trim()?.lowercase() ?: continue
            val variants = obj["acceptable_variants"]?.jsonArray?.map {
                Normalizer.normalize(it.jsonPrimitive.content.trim(), Normalizer.Form.NFC)
            } ?: emptyList()
            if (r.isEmpty() || variants.isEmpty()) continue

            total++
            val cands = v2LearnedV3.transliterateSmart(r, emptyList())
            val top1 = cands.firstOrNull()?.commitText ?: ""
            if (variants.any { it.equals(top1, ignoreCase = true) }) {
                top1Matches++
            }
            if (cands.take(3).any { cand -> variants.any { it.equals(cand.commitText, ignoreCase = true) } }) {
                top3Matches++
            }
        }

        println("================================================================================")
        println("  FAST TRACK F1: 4,924 CANONICAL UNKNOWN NAMES RETENTION")
        println("================================================================================")
        println(String.format("Unknown Names Top-1: %5.2f%% (%d/%d)", (top1Matches * 100.0) / total, top1Matches, total))
        println(String.format("Unknown Names Top-3: %5.2f%% (%d/%d)", (top3Matches * 100.0) / total, top3Matches, total))
    }

    @Test
    fun evaluateColloquialAndTypos() {
        val colFile = File(rootDir, "scratch/production_validation/canonical_colloquial_281.json")
        if (colFile.exists()) {
            val items = Json.parseToJsonElement(colFile.readText(Charsets.UTF_8)).jsonArray
            var colTop1 = 0
            var colTop3 = 0
            var colTotal = 0
            for (elem in items) {
                val obj = elem.jsonObject
                val r = obj["roman"]?.jsonPrimitive?.content?.trim()?.lowercase() ?: continue
                val exp = Normalizer.normalize(obj["expected"]?.jsonPrimitive?.content?.trim() ?: "", Normalizer.Form.NFC)
                if (r.isEmpty() || exp.isEmpty()) continue
                colTotal++
                val cands = v2LearnedV3.transliterateSmart(r, emptyList())
                if (cands.firstOrNull()?.commitText.equals(exp, ignoreCase = true)) colTop1++
                if (cands.take(3).any { it.commitText.equals(exp, ignoreCase = true) }) colTop3++
            }
            println("================================================================================")
            println("  FAST TRACK F1: 281 COLLOQUIAL RETENTION")
            println("================================================================================")
            println(String.format("Colloquial Top-1: %5.2f%% (%d/%d)", (colTop1 * 100.0) / colTotal, colTop1, colTotal))
            println(String.format("Colloquial Top-3: %5.2f%% (%d/%d)", (colTop3 * 100.0) / colTotal, colTop3, colTotal))
        }

        val typoFile = File(rootDir, "scratch/production_validation/step8_fresh_frozen_test_554.json")
        if (typoFile.exists()) {
            val items = Json.parseToJsonElement(typoFile.readText(Charsets.UTF_8)).jsonArray
            var typoTop1 = 0
            var typoTop3 = 0
            var typoTotal = 0
            for (elem in items) {
                val obj = elem.jsonObject
                val r = obj["raw"]?.jsonPrimitive?.content?.trim()?.lowercase() ?: continue
                val targets = obj["targets"]?.jsonArray?.map {
                    Normalizer.normalize(it.jsonPrimitive.content.trim(), Normalizer.Form.NFC)
                } ?: listOfNotNull(obj["target"]?.jsonPrimitive?.content?.trim()?.let { Normalizer.normalize(it, Normalizer.Form.NFC) })
                if (r.isEmpty() || targets.isEmpty()) continue
                typoTotal++
                val cands = v2LearnedV3.transliterateSmart(r, emptyList())
                val top1 = cands.firstOrNull()?.commitText ?: ""
                if (targets.any { it.equals(top1, ignoreCase = true) }) typoTop1++
                if (cands.take(3).any { cand -> targets.any { it.equals(cand.commitText, ignoreCase = true) } }) typoTop3++
            }
            println("================================================================================")
            println("  FAST TRACK F1: 554 TYPO TOLERANCE RETENTION")
            println("================================================================================")
            println(String.format("Typo Top-1: %5.2f%% (%d/%d)", (typoTop1 * 100.0) / typoTotal, typoTop1, typoTotal))
            println(String.format("Typo Top-3: %5.2f%% (%d/%d)", (typoTop3 * 100.0) / typoTotal, typoTop3, typoTotal))
        }
    }

    @Test
    fun evaluateKnownNamesAndFunctions() {
        // 1. Core function words (436 items)
        val funcFile = File(rootDir, "language-packs/hindi/transliteration/v2/HINDI_CORE_FUNCTION_LEXICON_V1.tsv")
        if (funcFile.exists()) {
            val lines = funcFile.readLines().filter { it.isNotBlank() && !it.startsWith("#") }
            var funcTop1 = 0
            var funcTop3 = 0
            var funcTotal = 0
            for (line in lines) {
                val parts = line.split("\t")
                if (parts.size < 2) continue
                val r = parts[0].trim().lowercase()
                val exp = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                if (r.isEmpty() || exp.isEmpty()) continue
                funcTotal++
                val cands = v2LearnedV3.transliterateSmart(r, emptyList())
                if (cands.firstOrNull()?.commitText.equals(exp, ignoreCase = true)) funcTop1++
                if (cands.take(3).any { it.commitText.equals(exp, ignoreCase = true) }) funcTop3++
            }
            println("================================================================================")
            println("  FAST TRACK F1: CORE FUNCTION WORDS RETENTION")
            println("================================================================================")
            println(String.format("Core Functions Top-1: %5.2f%% (%d/%d)", (funcTop1 * 100.0) / funcTotal, funcTop1, funcTotal))
            println(String.format("Core Functions Top-3: %5.2f%% (%d/%d)", (funcTop3 * 100.0) / funcTotal, funcTop3, funcTotal))
        }

        // 2. Held-out known names & places (5,074 items)
        val nameFile = File(rootDir, "language-packs/hindi/transliteration/held_out_authority/held_out_names_and_places.tsv")
        if (nameFile.exists()) {
            val lines = nameFile.readLines().filter { it.isNotBlank() && !it.startsWith("roman\t") }
            var nameTop1 = 0
            var nameTop3 = 0
            var nameTotal = 0
            for (line in lines) {
                val parts = line.split("\t")
                if (parts.size < 2) continue
                val r = parts[0].trim().lowercase()
                val exp = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                if (r.isEmpty() || exp.isEmpty()) continue
                nameTotal++
                val cands = v2LearnedV3.transliterateSmart(r, emptyList())
                if (cands.firstOrNull()?.commitText.equals(exp, ignoreCase = true)) nameTop1++
                if (cands.take(3).any { it.commitText.equals(exp, ignoreCase = true) }) nameTop3++
            }
            println("================================================================================")
            println("  FAST TRACK F1: KNOWN NAMES & PLACES RETENTION")
            println("================================================================================")
            println(String.format("Known Names Top-1: %5.2f%% (%d/%d)", (nameTop1 * 100.0) / nameTotal, nameTop1, nameTotal))
            println(String.format("Known Names Top-3: %5.2f%% (%d/%d)", (nameTop3 * 100.0) / nameTotal, nameTop3, nameTotal))
        }
    }
}
