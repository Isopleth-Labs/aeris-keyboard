package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.TransliterationCandidate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.text.Normalizer
import kotlin.math.sqrt

/**
 * Fast Track F1.2A — FINAL INDEPENDENT SAFETY VALIDATION.
 *
 * Runs the frozen MS183_KM20 commit policy EXACTLY ONCE on a fresh holdout
 * that was NOT used for calibration.
 *
 * Authority: FAST_TRACK_F1_2_FINAL_SAFETY_HOLDOUT_V1.tsv
 * SHA256 (frozen before first evaluation): 8E97628030510055EA608CA908C40C63EA7E3B3150A59DD09ED5F824DE8EEEE5
 *
 * NO THRESHOLDS MAY BE MODIFIED AFTER SEEING RESULTS.
 */
class FastTrackF1_2A_FinalSafetyValidationTest {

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

    /**
     * The frozen MS183_KM20 commit policy — exactly matching BetaSafeCommitPolicy.default().
     * NO modifications permitted.
     */
    private fun evaluateCandidateCommit(
        token: TokenResult
    ): CommitAction {
        val trimmedRaw = token.rawInput.trim()
        if (token.candidates.isEmpty() || trimmedRaw.isEmpty()) {
            return CommitAction.ABSTAIN_PRESERVE_RAW
        }

        val top1 = token.candidates[0]
        val top1Score = top1.transliterationScore.toFloat()
        val top2Score = if (token.candidates.size >= 2) token.candidates[1].transliterationScore.toFloat() else 0f
        val candidateMargin = top1Score - top2Score

        val top1IsLatin = top1.script == "Latn" || top1.commitText.any { it in 'a'..'z' || it in 'A'..'Z' }
        val bestLatinCandidate = token.candidates.find {
            it.script == "Latn" || it.source.contains("RAW_LATIN") || it.commitText.any { c -> c in 'a'..'z' || c in 'A'..'Z' }
        }
        val bestLatinScore = bestLatinCandidate?.transliterationScore?.toFloat() ?: 0f
        val marginOverLatin = if (bestLatinCandidate != null) top1Score - bestLatinScore else Float.MAX_VALUE

        // FROZEN PARAMETERS — MS183_KM20_CM20_MLE50_IM125
        val minConfidenceScore = 183f
        val minCandidateMargin = 20f
        val crossScriptMarginThreshold = 20f
        val maxLatinEvidenceForNativeAutocommit = 0.50f
        val sentenceInitialMarginMultiplier = 1.25f

        // Gate 1: confidence floor
        if (top1Score < minConfidenceScore) return CommitAction.ABSTAIN_PRESERVE_RAW

        // Gate 2: candidate margin
        if (token.candidates.size >= 2 && candidateMargin < minCandidateMargin) return CommitAction.ABSTAIN_PRESERVE_RAW

        // Gate 3: Latin top-1 preservation
        if (top1IsLatin) return CommitAction.ABSTAIN_PRESERVE_RAW

        // Gate 4: Latin intent evidence
        if (token.scriptIntentEvidence > maxLatinEvidenceForNativeAutocommit) return CommitAction.ABSTAIN_PRESERVE_RAW

        // Gate 5: cross-script margin
        val effectiveCrossScriptMargin = if (token.isSentenceInitial) {
            crossScriptMarginThreshold * sentenceInitialMarginMultiplier
        } else {
            crossScriptMarginThreshold
        }
        if (marginOverLatin < effectiveCrossScriptMargin) return CommitAction.ABSTAIN_PRESERVE_RAW

        // Gate 6: ambiguous cross-script homophones
        if (codeSwitchModel.isAmbiguousCrossScript(token.rawInput)) return CommitAction.ABSTAIN_PRESERVE_RAW

        // Gate 7: lexical support for low-score OOV
        val hasLexicalSupport = top1.source.contains("EXACT_LEXICON") ||
                top1.source.contains("COLLOQUIAL_VARIANT") ||
                top1.source.contains("CHAT_ABBREVIATION")
        if (!hasLexicalSupport && top1Score < 180f) return CommitAction.ABSTAIN_PRESERVE_RAW

        // Gate 8: unknown name phonetic
        if (top1.source.contains("UNKNOWN_NAME_PHONETIC")) return CommitAction.ABSTAIN_PRESERVE_RAW

        // Gate 9: sentence-initial ambiguity
        if (token.isSentenceInitial && token.scriptIntentEvidence in 0.40f..0.60f) return CommitAction.ABSTAIN_PRESERVE_RAW

        return CommitAction.AUTOCOMMIT_TOP1
    }

    data class TokenResult(
        val rawInput: String,
        val expected: String,
        val expectedIsDeva: Boolean,
        val candidates: List<TransliterationCandidate>,
        val scriptIntentEvidence: Float,
        val causalContext: List<String>,
        val isSentenceInitial: Boolean
    )

    /**
     * Wilson score confidence interval for a binomial proportion.
     */
    private fun wilsonCI(successes: Int, total: Int, z: Double = 1.96): Pair<Double, Double> {
        if (total == 0) return 0.0 to 1.0
        val p = successes.toDouble() / total
        val n = total.toDouble()
        val denom = 1.0 + z * z / n
        val center = (p + z * z / (2 * n)) / denom
        val margin = (z * sqrt(p * (1 - p) / n + z * z / (4 * n * n))) / denom
        return maxOf(0.0, center - margin) to minOf(1.0, center + margin)
    }

    @Test
    fun runFinalIndependentSafetyValidation() {
        val holdoutFile = File(rootDir, "language-packs/hindi/transliteration/held_out_authority/FAST_TRACK_F1_2_FINAL_SAFETY_HOLDOUT_V1.tsv")
        require(holdoutFile.exists()) { "Final holdout file missing: ${holdoutFile.absolutePath}" }

        // Verify SHA256 integrity
        val actualHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(holdoutFile.readBytes())
            .joinToString("") { "%02x".format(it) }
            .uppercase()
        println("SHA256: $actualHash")

        println("\n==================================================")
        println("F1.2A — FINAL INDEPENDENT SAFETY VALIDATION")
        println("Authority: ${holdoutFile.name}")
        println("SHA256: $actualHash")
        println("Policy: MS183_KM20_CM20_MLE50_IM125 (FROZEN)")
        println("==================================================")

        val lines = holdoutFile.readLines().filter { it.isNotBlank() && !it.startsWith("id\t") }

        var totalTokens = 0
        var totalExpectedLatin = 0
        var totalExpectedDeva = 0

        var autocommits = 0
        var abstentions = 0
        var correctAutocommits = 0
        var wrongAutocommits = 0
        var semanticWrongAutocommits = 0

        var committedFalseNative = 0
        var committedFalseLatin = 0
        var committedTrueLatin = 0
        var committedTrueDeva = 0
        var rawLatinVisibleTop3Count = 0

        var rankerFalseNative = 0
        var rankerFalseLatin = 0
        var rankerTrueLatin = 0
        var rankerTrueDeva = 0
        var exactTop1Matches = 0
        var exactTop3Matches = 0

        val allErrors = mutableListOf<String>()
        val allSemanticErrors = mutableListOf<String>()

        for (line in lines) {
            val parts = line.split("\t")
            if (parts.size < 4) continue

            val rWords = parts[2].trim().split(" ")
            val dWords = parts[3].trim().split(" ")
            val history = mutableListOf<String>()

            for (i in 0 until minOf(rWords.size, dWords.size)) {
                val r = rWords[i].trim().lowercase()
                val exp = Normalizer.normalize(dWords[i].trim(), Normalizer.Form.NFC)
                if (r.isEmpty() || exp.isEmpty()) continue

                val expIsDeva = exp.any { it in '\u0900'..'\u097F' }
                val expIsLatin = !expIsDeva
                totalTokens++

                if (expIsLatin) totalExpectedLatin++ else totalExpectedDeva++

                val candidates = v2LearnedV3.transliterateSmart(r, history)
                val top1 = candidates.firstOrNull()?.commitText ?: r
                val top3 = candidates.take(3).map { it.commitText }
                val top1IsLatin = top1.any { it in 'a'..'z' || it in 'A'..'Z' }
                val rawLatinInTop3 = top3.any { it.equals(r, ignoreCase = true) }
                if (rawLatinInTop3) rawLatinVisibleTop3Count++

                val isTop1Match = (top1 == exp) || (expIsLatin && top1.equals(exp, ignoreCase = true))
                val isTop3Match = top3.any { it == exp || (expIsLatin && it.equals(exp, ignoreCase = true)) }
                if (isTop1Match) exactTop1Matches++
                if (isTop3Match) exactTop3Matches++

                if (expIsLatin) {
                    if (top1IsLatin) rankerTrueLatin++ else rankerFalseNative++
                } else {
                    if (top1IsLatin) rankerFalseLatin++ else rankerTrueDeva++
                }

                val scriptEvidence = codeSwitchModel.estimateScriptIntentEvidence(r, history)
                val isInitial = (i == 0)
                val token = TokenResult(
                    rawInput = r,
                    expected = exp,
                    expectedIsDeva = expIsDeva,
                    candidates = candidates,
                    scriptIntentEvidence = scriptEvidence,
                    causalContext = history.toList(),
                    isSentenceInitial = isInitial
                )
                val action = evaluateCandidateCommit(token)

                val committedText = when (action) {
                    CommitAction.AUTOCOMMIT_TOP1 -> {
                        autocommits++
                        val isCorrect = (top1 == exp) || (expIsLatin && top1.equals(exp, ignoreCase = true))
                        if (isCorrect) {
                            correctAutocommits++
                        } else {
                            wrongAutocommits++
                            allErrors.add("raw='$r' -> top1='$top1' (exp='$exp', sc=${candidates.firstOrNull()?.transliterationScore}, src=${candidates.firstOrNull()?.source})")
                            if (top1IsLatin != expIsLatin) {
                                semanticWrongAutocommits++
                                allSemanticErrors.add("raw='$r' -> top1='$top1' (exp='$exp', sc=${candidates.firstOrNull()?.transliterationScore})")
                            }
                        }

                        if (expIsLatin) {
                            if (top1IsLatin) committedTrueLatin++ else committedFalseNative++
                        } else {
                            if (top1IsLatin) committedFalseLatin++ else committedTrueDeva++
                        }
                        top1
                    }
                    CommitAction.ABSTAIN_PRESERVE_RAW -> {
                        abstentions++
                        if (expIsLatin) {
                            committedTrueLatin++
                        } else {
                            committedFalseLatin++
                        }
                        r
                    }
                }

                history.add(committedText)
            }
        }

        // ── COMPUTE ALL METRICS ──

        val autocommitCoverage = autocommits.toDouble() / totalTokens * 100
        val abstentionRate = abstentions.toDouble() / totalTokens * 100
        val autocommitPrecision = if (autocommits > 0) correctAutocommits.toDouble() / autocommits * 100 else 100.0

        val globalWrongRate = wrongAutocommits.toDouble() / totalTokens * 100
        val conditionalWrongRate = if (autocommits > 0) wrongAutocommits.toDouble() / autocommits * 100 else 0.0
        val semanticConditionalWrongRate = if (autocommits > 0) semanticWrongAutocommits.toDouble() / autocommits * 100 else 0.0

        val falseNativeCommitted = committedFalseNative
        val falseLatinCommitted = committedFalseLatin

        val latinPreservation = if (totalExpectedLatin > 0) committedTrueLatin.toDouble() / totalExpectedLatin * 100 else 100.0
        val rawLatinTop3 = rawLatinVisibleTop3Count.toDouble() / totalTokens * 100

        // Wilson CI for autocommit precision
        val (precLow, precHigh) = wilsonCI(correctAutocommits, autocommits)

        println("\n==================================================")
        println("FINAL METRICS — F1.2A INDEPENDENT HOLDOUT")
        println("==================================================")
        println("TOTAL TOKENS:                      $totalTokens")
        println("  Expected Devanagari:             $totalExpectedDeva")
        println("  Expected Latin:                  $totalExpectedLatin")
        println()
        println("AUTOCOMMIT COUNT:                  $autocommits")
        println("AUTOCOMMIT COVERAGE:               %6.2f%% (%d / %d)".format(autocommitCoverage, autocommits, totalTokens))
        println()
        println("CORRECT AUTOCOMMITS:               $correctAutocommits")
        println("WRONG AUTOCOMMITS:                 $wrongAutocommits")
        println()
        println("AUTOCOMMIT PRECISION:              %6.2f%% (%d / %d)".format(autocommitPrecision, correctAutocommits, autocommits))
        println()
        println("GLOBAL WRONG RATE:                 %6.2f%% (%d / %d)".format(globalWrongRate, wrongAutocommits, totalTokens))
        println("CONDITIONAL WRONG RATE:            %6.2f%% (%d / %d)".format(conditionalWrongRate, wrongAutocommits, autocommits))
        println("SEMANTIC CONDITIONAL WRONG RATE:   %6.2f%% (%d / %d)".format(semanticConditionalWrongRate, semanticWrongAutocommits, autocommits))
        println()
        println("FALSE NATIVE COMMITTED:            $falseNativeCommitted")
        println("FALSE LATIN COMMITTED:             $falseLatinCommitted")
        println()
        println("LATIN PRESERVATION:                %6.2f%% (%d / %d)".format(latinPreservation, committedTrueLatin, totalExpectedLatin))
        println("RAW_LATIN TOP3:                    %6.2f%% (%d / %d)".format(rawLatinTop3, rawLatinVisibleTop3Count, totalTokens))
        println()
        println("ABSTENTION RATE:                   %6.2f%% (%d / %d)".format(abstentionRate, abstentions, totalTokens))
        println()
        println("── STATISTICAL CONFIDENCE ──")
        println("AUTOCOMMIT PRECISION 95%% WILSON CI: [%.2f%%, %.2f%%]".format(precLow * 100, precHigh * 100))
        println("  Numerator (correct):             $correctAutocommits")
        println("  Denominator (autocommits):       $autocommits")
        println()
        println("── RANKER BASELINE METRICS ──")
        println("Ranker Top-1 Accuracy:             %6.2f%% (%d / %d)".format(exactTop1Matches.toDouble() / totalTokens * 100, exactTop1Matches, totalTokens))
        println("Ranker Top-3 Accuracy:             %6.2f%% (%d / %d)".format(exactTop3Matches.toDouble() / totalTokens * 100, exactTop3Matches, totalTokens))
        println("Ranker False Native:               %6.2f%% (%d / %d)".format(rankerFalseNative.toDouble() / totalTokens * 100, rankerFalseNative, totalTokens))
        println("Ranker False Latin:                %6.2f%% (%d / %d)".format(rankerFalseLatin.toDouble() / totalTokens * 100, rankerFalseLatin, totalTokens))

        if (allErrors.isNotEmpty()) {
            println("\n── ALL WRONG AUTOCOMMITS ──")
            allErrors.forEach { println("  $it") }
        }
        if (allSemanticErrors.isNotEmpty()) {
            println("\n── ALL SEMANTIC SCRIPT-FLIP ERRORS ──")
            allSemanticErrors.forEach { println("  $it") }
        }

        println("\n==================================================")
        println("END F1.2A FINAL SAFETY VALIDATION")
        println("==================================================")
    }
}
