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

/**
 * Fast Track F1.2 — Safe Beta Commit Calibration Sweep Suite.
 *
 * Evaluates conservative commit policy parameter sweeps strictly on DEV data:
 * `code_switch_context_sentences.tsv` (F1 diagnostic regression authority, N = 35,008 tokens).
 *
 * Optimizes lexicographically:
 * 1. Minimize SEMANTIC_CONDITIONAL_WRONG (target <= 5.0%, preferred <= 3.0%)
 * 2. Maximize AUTOCOMMIT_PRECISION (target >= 95.0%, preferred >= 97.0%)
 * 3. Maximize AUTOCOMMIT_COVERAGE
 */
class BetaSafeCommitCalibrationSweepTest {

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

    @Test
    fun debugInspectTokens() {
        val testWords = listOf("namaste", "kripya", "hai", "karo", "payment", "account", "airport", "transaction", "upi", "pin", "notes", "the")
        for (w in testWords) {
            val cands = v2LearnedV3.transliterateSmart(w, listOf("कृपया"))
            val lex = packedLexicon.findCandidates(w)
            val csEv = codeSwitchModel.estimateScriptIntentEvidence(w, listOf("कृपया"))
            val isEng = codeSwitchModel.isCommonEnglishWord(w)
            val isCs = codeSwitchModel.isAmbiguousCrossScript(w)
            println("WORD: $w | isEng=$isEng | isCs=$isCs | csEv=$csEv | lexHits=${lex.size}")
            cands.take(4).forEachIndexed { idx, c ->
                println("   [$idx] ${c.commitText} (sc=${c.transliterationScore}, src=${c.source}, script=${c.script})")
            }
        }
    }

    data class PrecomputedToken(
        val rawInput: String,
        val expected: String,
        val expectedIsDeva: Boolean,
        val candidates: List<TransliterationCandidate>,
        val scriptIntentEvidence: Float,
        val causalContext: List<String>,
        val isSentenceInitial: Boolean
    )

    data class SweepConfig(
        val name: String,
        val minConfidenceScore: Float,
        val crossScriptMarginThreshold: Float,
        val minCandidateMargin: Float,
        val highConfidenceLatinThreshold: Float,
        val maxLatinEvidenceForNativeAutocommit: Float,
        val requireLexiconForNativeAutocommit: Boolean,
        val sentenceInitialMarginMultiplier: Float
    )

    data class OperatingPointResult(
        val config: SweepConfig,
        val autocommitCoverage: Double,
        val autocommitPrecision: Double,
        val conditionalWrong: Double,
        val semanticConditionalWrong: Double,
        val nativeCorrectionRecall: Double,
        val latinPreservationRecall: Double,
        val totalAutocommits: Int,
        val wrongAutocommits: Int,
        val semanticWrongAutocommits: Int
    )

    private fun evaluateCandidateCommit(
        cfg: SweepConfig,
        token: PrecomputedToken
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

        // 1. LOW CONFIDENCE RULE
        if (top1Score < cfg.minConfidenceScore) {
            return CommitAction.ABSTAIN_PRESERVE_RAW
        }

        // 2. CANDIDATE MARGIN (Top 1 vs Top 2)
        if (token.candidates.size >= 2 && candidateMargin < cfg.minCandidateMargin) {
            return CommitAction.ABSTAIN_PRESERVE_RAW
        }

        // 3. SCRIPT-INTENT DISAMBIGUATION
        // Top 1 is Latin -> PRESERVE_RAW_LATIN (Contract B)
        if (top1IsLatin) {
            return CommitAction.ABSTAIN_PRESERVE_RAW
        }

        // Top candidate is Devanagari:
        // Strong or moderate Latin intent evidence -> PRESERVE_RAW (Contract B & C)
        if (token.scriptIntentEvidence > cfg.maxLatinEvidenceForNativeAutocommit) {
            return CommitAction.ABSTAIN_PRESERVE_RAW
        }

        // Cross-script margin against Latin alternative (Contract C: cross-script competition)
        val effectiveCrossScriptMargin = if (token.isSentenceInitial) {
            cfg.crossScriptMarginThreshold * cfg.sentenceInitialMarginMultiplier
        } else {
            cfg.crossScriptMarginThreshold
        }
        if (marginOverLatin < effectiveCrossScriptMargin) {
            return CommitAction.ABSTAIN_PRESERVE_RAW
        }

        // Ambiguous cross-script homophones (e.g. main/bus/is/to) must abstain (Contract C)
        if (codeSwitchModel.isAmbiguousCrossScript(token.rawInput)) {
            return CommitAction.ABSTAIN_PRESERVE_RAW
        }

        // Lexical support requirement: non-lexicalized OOV/phonetic fallbacks must abstain (Contract C: unknown/OOV)
        if (cfg.requireLexiconForNativeAutocommit) {
            val hasLexicalSupport = top1.source.contains("EXACT_LEXICON") ||
                    top1.source.contains("COLLOQUIAL_VARIANT") ||
                    top1.source.contains("CHAT_ABBREVIATION")
            if (!hasLexicalSupport && top1Score < 180f) {
                return CommitAction.ABSTAIN_PRESERVE_RAW
            }
        }

        // Name / Entity uncertainty: unknown name phonetic generator should abstain (Contract D)
        if (top1.source.contains("UNKNOWN_NAME_PHONETIC")) {
            return CommitAction.ABSTAIN_PRESERVE_RAW
        }

        // CONTRACT A: HIGH NATIVE CONFIDENCE -> AUTOCOMMIT_NATIVE_ALLOWED
        return CommitAction.AUTOCOMMIT_TOP1
    }

    @Test
    fun executeDevCalibrationSweep() {
        val devFile = File(rootDir, "language-packs/hindi/transliteration/held_out_authority/code_switch_context_sentences.tsv")
        require(devFile.exists()) { "DEV file missing: ${devFile.absolutePath}" }

        println("Loading and precomputing DEV dataset (${devFile.name})...")
        val lines = devFile.readLines().filter { it.isNotBlank() && !it.startsWith("id\t") }

        // We can precompute all tokens once
        val precomputed = mutableListOf<PrecomputedToken>()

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
                val isInitial = (i == 0)

                val candidates = v2LearnedV3.transliterateSmart(r, history)
                val scriptEvidence = codeSwitchModel.estimateScriptIntentEvidence(r, history)

                precomputed.add(
                    PrecomputedToken(
                        rawInput = r,
                        expected = exp,
                        expectedIsDeva = expIsDeva,
                        candidates = candidates,
                        scriptIntentEvidence = scriptEvidence,
                        causalContext = history.toList(),
                        isSentenceInitial = isInitial
                    )
                )

                // Use top candidate for history tracking
                val top1Text = candidates.firstOrNull()?.commitText ?: r
                history.add(top1Text)
            }
        }

        println("Precomputed ${precomputed.size} tokens across ${lines.size} sentences.")

        // Build grid of sweep configs
        val configs = mutableListOf<SweepConfig>()

        // Baseline F1.1 policy for reference
        configs.add(
            SweepConfig(
                name = "BASELINE_F1_1",
                minConfidenceScore = 100f,
                crossScriptMarginThreshold = 15f,
                minCandidateMargin = 0f,
                highConfidenceLatinThreshold = 0.75f,
                maxLatinEvidenceForNativeAutocommit = 0.75f,
                requireLexiconForNativeAutocommit = false,
                sentenceInitialMarginMultiplier = 1.0f
            )
        )

        val minScores = listOf(140f, 170f, 180f, 190f, 200f)
        val crossMargins = listOf(20f, 30f, 40f, 50f)
        val candMargins = listOf(0f, 15f, 25f, 35f, 50f)
        val maxLatinEvs = listOf(0.35f, 0.45f, 0.50f)
        val reqLexicons = listOf(true, false)
        val initialMultipliers = listOf(1.25f)

        for (ms in minScores) {
            for (cm in crossMargins) {
                for (km in candMargins) {
                    for (mle in maxLatinEvs) {
                        for (rl in reqLexicons) {
                            for (im in initialMultipliers) {
                                val cfgName = "MS${ms.toInt()}_CM${cm.toInt()}_KM${km.toInt()}_MLE${(mle*100).toInt()}_RL${if (rl) "1" else "0"}_IM${(im*10).toInt()}"
                                configs.add(
                                    SweepConfig(
                                        name = cfgName,
                                        minConfidenceScore = ms,
                                        crossScriptMarginThreshold = cm,
                                        minCandidateMargin = km,
                                        highConfidenceLatinThreshold = 0.75f,
                                        maxLatinEvidenceForNativeAutocommit = mle,
                                        requireLexiconForNativeAutocommit = rl,
                                        sentenceInitialMarginMultiplier = im
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        println("Sweeping ${configs.size} operating points...")

        val totalDevaTokens = precomputed.count { it.expectedIsDeva }
        val totalLatinTokens = precomputed.count { !it.expectedIsDeva }
        val totalTokens = precomputed.size

        val results = mutableListOf<OperatingPointResult>()

        for (cfg in configs) {
            var autocommits = 0
            var correctAutocommits = 0
            var wrongAutocommits = 0
            var semanticWrongAutocommits = 0
            var correctDevaAutocommits = 0
            var preservedLatin = 0

            for (token in precomputed) {
                val action = evaluateCandidateCommit(cfg, token)
                val top1 = token.candidates.firstOrNull()?.commitText ?: token.rawInput
                val exp = token.expected
                val expIsLatin = !token.expectedIsDeva

                when (action) {
                    CommitAction.AUTOCOMMIT_TOP1 -> {
                        autocommits++
                        val isCorrect = (top1 == exp) || (expIsLatin && top1.equals(exp, ignoreCase = true))
                        if (isCorrect) {
                            correctAutocommits++
                            if (token.expectedIsDeva) correctDevaAutocommits++
                            if (expIsLatin) preservedLatin++
                        } else {
                            wrongAutocommits++
                            val top1IsLatin = top1.any { it in 'a'..'z' || it in 'A'..'Z' }
                            if (top1IsLatin != expIsLatin) {
                                semanticWrongAutocommits++
                            }
                        }
                    }
                    CommitAction.ABSTAIN_PRESERVE_RAW -> {
                        // Raw Latin preserved
                        if (expIsLatin) {
                            preservedLatin++
                        }
                    }
                }
            }

            val coverage = autocommits.toDouble() / totalTokens
            val precision = if (autocommits > 0) correctAutocommits.toDouble() / autocommits else 1.0
            val condWrong = if (autocommits > 0) wrongAutocommits.toDouble() / autocommits else 0.0
            val semWrong = if (autocommits > 0) semanticWrongAutocommits.toDouble() / autocommits else 0.0
            val nativeRec = if (totalDevaTokens > 0) correctDevaAutocommits.toDouble() / totalDevaTokens else 0.0
            val latinRec = if (totalLatinTokens > 0) preservedLatin.toDouble() / totalLatinTokens else 1.0

            results.add(
                OperatingPointResult(
                    config = cfg,
                    autocommitCoverage = coverage,
                    autocommitPrecision = precision,
                    conditionalWrong = condWrong,
                    semanticConditionalWrong = semWrong,
                    nativeCorrectionRecall = nativeRec,
                    latinPreservationRecall = latinRec,
                    totalAutocommits = autocommits,
                    wrongAutocommits = wrongAutocommits,
                    semanticWrongAutocommits = semanticWrongAutocommits
                )
            )
        }

        // Sort all results:
        // 1. By semantic conditional wrong
        // 2. By precision
        // 3. By coverage
        val sortedBySemWrong = results.sortedWith(
            compareBy<OperatingPointResult> { it.semanticConditionalWrong }
                .thenByDescending { it.autocommitPrecision }
                .thenByDescending { it.autocommitCoverage }
        )

        val sortedByPrecision = results.sortedWith(
            compareByDescending<OperatingPointResult> { it.autocommitPrecision }
                .thenBy { it.semanticConditionalWrong }
                .thenByDescending { it.autocommitCoverage }
        )

        println("\nTOP 15 OPERATING POINTS BY PRECISION:")
        println("%-30s | %-8s | %-9s | %-10s | %-12s | %-10s | %-10s".format(
            "Config Name", "Coverage", "Precision", "Cond Wrong", "Semantic Wrg", "Native Rec", "Latin Rec"
        ))
        println("-".repeat(105))

        for (pt in sortedByPrecision.take(15)) {
            println("%-30s | %7.2f%% | %8.2f%% | %9.2f%% | %11.2f%% | %9.2f%% | %9.2f%%".format(
                pt.config.name,
                pt.autocommitCoverage * 100,
                pt.autocommitPrecision * 100,
                pt.conditionalWrong * 100,
                pt.semanticConditionalWrong * 100,
                pt.nativeCorrectionRecall * 100,
                pt.latinPreservationRecall * 100
            ))
        }

        println("\nTOP 15 OPERATING POINTS BY LOWEST SEMANTIC WRONG:")
        println("%-30s | %-8s | %-9s | %-10s | %-12s | %-10s | %-10s".format(
            "Config Name", "Coverage", "Precision", "Cond Wrong", "Semantic Wrg", "Native Rec", "Latin Rec"
        ))
        println("-".repeat(105))

        for (pt in sortedBySemWrong.take(15)) {
            println("%-30s | %7.2f%% | %8.2f%% | %9.2f%% | %11.2f%% | %9.2f%% | %9.2f%%".format(
                pt.config.name,
                pt.autocommitCoverage * 100,
                pt.autocommitPrecision * 100,
                pt.conditionalWrong * 100,
                pt.semanticConditionalWrong * 100,
                pt.nativeCorrectionRecall * 100,
                pt.latinPreservationRecall * 100
            ))
        }

        println("\nEXACT SEMANTIC ERRORS (KM=0):")
        val semErrors = mutableListOf<String>()
        val cfgKM0 = SweepConfig(
            name = "KM0",
            minConfidenceScore = 110f,
            crossScriptMarginThreshold = 20f,
            minCandidateMargin = 0f,
            highConfidenceLatinThreshold = 0.75f,
            maxLatinEvidenceForNativeAutocommit = 0.35f,
            requireLexiconForNativeAutocommit = false,
            sentenceInitialMarginMultiplier = 1.25f
        )
        for (token in precomputed) {
            val action = evaluateCandidateCommit(cfgKM0, token)
            if (action == CommitAction.AUTOCOMMIT_TOP1) {
                val top1 = token.candidates.firstOrNull()?.commitText ?: token.rawInput
                val exp = token.expected
                val expIsLatin = !token.expectedIsDeva
                val top1IsLatin = top1.any { it in 'a'..'z' || it in 'A'..'Z' }
                if (top1IsLatin != expIsLatin) {
                    val s = "raw='${token.rawInput}' top1='$top1' exp='$exp' top1Src='${token.candidates.firstOrNull()?.source}' top1Sc=${token.candidates.firstOrNull()?.transliterationScore} ev=${token.scriptIntentEvidence} isInit=${token.isSentenceInitial} hist=${token.causalContext.takeLast(3)}"
                    if (!semErrors.contains(s)) semErrors.add(s)
                }
            }
        }
        semErrors.forEach { println("  $it") }

        println("\nFINE GRID SWEEP (around KM=0, exploring 95% - 98% precision):")
        println("%-35s | %-8s | %-9s | %-10s | %-12s | %-10s | %-10s".format(
            "Config Name", "Coverage", "Precision", "Cond Wrong", "Semantic Wrg", "Native Rec", "Latin Rec"
        ))
        println("-".repeat(110))

        val fineConfigs = mutableListOf<SweepConfig>()
        for (ms in listOf(150f, 160f, 170f, 180f, 190f, 200f)) {
            for (cm in listOf(20f, 25f, 30f, 35f)) {
                for (mle in listOf(0.35f, 0.45f, 0.50f)) {
                    for (km in listOf(0f, 10f, 15f, 20f, 25f, 35f)) {
                        for (rl in listOf(false, true)) {
                            fineConfigs.add(
                                SweepConfig(
                                    name = "MS${ms.toInt()}_CM${cm.toInt()}_KM${km.toInt()}_MLE${(mle*100).toInt()}_RL${if (rl) "1" else "0"}",
                                    minConfidenceScore = ms,
                                    crossScriptMarginThreshold = cm,
                                    minCandidateMargin = km,
                                    highConfidenceLatinThreshold = 0.75f,
                                    maxLatinEvidenceForNativeAutocommit = mle,
                                    requireLexiconForNativeAutocommit = rl,
                                    sentenceInitialMarginMultiplier = 1.25f
                                )
                            )
                        }
                    }
                }
            }
        }

        val fineResults = fineConfigs.map { cfg ->
            var autocommits = 0
            var correctAutocommits = 0
            var wrongAutocommits = 0
            var semanticWrongAutocommits = 0
            var correctDevaAutocommits = 0
            var preservedLatin = 0

            for (token in precomputed) {
                val action = evaluateCandidateCommit(cfg, token)
                val top1 = token.candidates.firstOrNull()?.commitText ?: token.rawInput
                val exp = token.expected
                val expIsLatin = !token.expectedIsDeva

                when (action) {
                    CommitAction.AUTOCOMMIT_TOP1 -> {
                        autocommits++
                        val isCorrect = (top1 == exp) || (expIsLatin && top1.equals(exp, ignoreCase = true))
                        if (isCorrect) {
                            correctAutocommits++
                            if (token.expectedIsDeva) correctDevaAutocommits++
                            if (expIsLatin) preservedLatin++
                        } else {
                            wrongAutocommits++
                            val top1IsLatin = top1.any { it in 'a'..'z' || it in 'A'..'Z' }
                            if (top1IsLatin != expIsLatin) semanticWrongAutocommits++
                        }
                    }
                    CommitAction.ABSTAIN_PRESERVE_RAW -> {
                        if (expIsLatin) preservedLatin++
                    }
                }
            }

            val cov = autocommits.toDouble() / totalTokens
            val prec = if (autocommits > 0) correctAutocommits.toDouble() / autocommits else 1.0
            val condWrong = if (autocommits > 0) wrongAutocommits.toDouble() / autocommits else 0.0
            val semWrong = if (autocommits > 0) semanticWrongAutocommits.toDouble() / autocommits else 0.0
            val nativeRec = if (totalDevaTokens > 0) correctDevaAutocommits.toDouble() / totalDevaTokens else 0.0
            val latinRec = if (totalLatinTokens > 0) preservedLatin.toDouble() / totalLatinTokens else 1.0

            OperatingPointResult(
                config = cfg,
                autocommitCoverage = cov,
                autocommitPrecision = prec,
                conditionalWrong = condWrong,
                semanticConditionalWrong = semWrong,
                nativeCorrectionRecall = nativeRec,
                latinPreservationRecall = latinRec,
                totalAutocommits = autocommits,
                wrongAutocommits = wrongAutocommits,
                semanticWrongAutocommits = semanticWrongAutocommits
            )
        }

        val fineQualifying = fineResults.filter { it.autocommitPrecision >= 0.95 && it.semanticConditionalWrong <= 0.05 }
            .sortedWith(
                compareBy<OperatingPointResult> { it.semanticConditionalWrong }
                    .thenByDescending { it.autocommitPrecision }
                    .thenByDescending { it.autocommitCoverage }
            )

        println("\nFINE QUALIFYING CONFIGS (Precision >= 95%, Semantic Wrong <= 5%): ${fineQualifying.size} found.")
        for (pt in fineQualifying.take(25)) {
            println("%-35s | %7.2f%% | %8.2f%% | %9.2f%% | %11.2f%% | %9.2f%% | %9.2f%%".format(
                pt.config.name,
                pt.autocommitCoverage * 100,
                pt.autocommitPrecision * 100,
                pt.conditionalWrong * 100,
                pt.semanticConditionalWrong * 100,
                pt.nativeCorrectionRecall * 100,
                pt.latinPreservationRecall * 100
            ))
        }

        val best = fineQualifying.firstOrNull()
        if (best != null) {
            println("\n==================================================")
            println("SELECTED BEST CALIBRATED BETA CONFIGURATION:")
            println("  Name:                               ${best.config.name}")
            println("  minConfidenceScore:                 ${best.config.minConfidenceScore}")
            println("  crossScriptMarginThreshold:         ${best.config.crossScriptMarginThreshold}")
            println("  minCandidateMargin:                 ${best.config.minCandidateMargin}")
            println("  maxLatinEvidenceForNativeAutocommit:${best.config.maxLatinEvidenceForNativeAutocommit}")
            println("  requireLexiconForNativeAutocommit:  ${best.config.requireLexiconForNativeAutocommit}")
            println("  Coverage:                           ${"%.2f".format(best.autocommitCoverage * 100)}% (${best.totalAutocommits}/$totalTokens)")
            println("  Precision:                          ${"%.2f".format(best.autocommitPrecision * 100)}%")
            println("  Conditional Wrong:                  ${"%.2f".format(best.conditionalWrong * 100)}% (${best.wrongAutocommits})")
            println("  Semantic Conditional Wrong:         ${"%.2f".format(best.semanticConditionalWrong * 100)}% (${best.semanticWrongAutocommits})")
            println("  Native Correction Recall:           ${"%.2f".format(best.nativeCorrectionRecall * 100)}%")
            println("  Latin Preservation Recall:          ${"%.2f".format(best.latinPreservationRecall * 100)}%")
            println("==================================================")
        }
    }

    @Test
    fun evaluateHoldoutRegressionWithCalibratedPolicy() {
        val holdoutFile = File(rootDir, "language-packs/hindi/transliteration/held_out_authority/FAST_TRACK_F1_GENERALIZATION_HOLDOUT_V1.tsv")
        require(holdoutFile.exists()) { "Holdout file missing: ${holdoutFile.absolutePath}" }

        println("\n==================================================")
        println("FAST TRACK F1.2 — HOLDOUT REGRESSION RE-EVALUATION")
        println("Authority: ${holdoutFile.name}")
        println("==================================================")

        val lines = holdoutFile.readLines().filter { it.isNotBlank() && !it.startsWith("id\t") }

        // Test operating points on holdout:
        // 1. Baseline F1.1 Policy
        // 2. Calibrated Policy (RL = false)
        // 3. Calibrated Policy (RL = true)
        val testConfigs = listOf(
            SweepConfig(
                name = "BASELINE_F1_1",
                minConfidenceScore = 100f,
                crossScriptMarginThreshold = 15f,
                minCandidateMargin = 0f,
                highConfidenceLatinThreshold = 0.75f,
                maxLatinEvidenceForNativeAutocommit = 0.75f,
                requireLexiconForNativeAutocommit = false,
                sentenceInitialMarginMultiplier = 1.0f
            ),
            SweepConfig(
                name = "CALIBRATED_BETA_RL0",
                minConfidenceScore = 110f,
                crossScriptMarginThreshold = 20f,
                minCandidateMargin = 0f,
                highConfidenceLatinThreshold = 0.75f,
                maxLatinEvidenceForNativeAutocommit = 0.50f,
                requireLexiconForNativeAutocommit = false,
                sentenceInitialMarginMultiplier = 1.25f
            ),
            SweepConfig(
                name = "CALIBRATED_BETA_RL1",
                minConfidenceScore = 110f,
                crossScriptMarginThreshold = 20f,
                minCandidateMargin = 0f,
                highConfidenceLatinThreshold = 0.75f,
                maxLatinEvidenceForNativeAutocommit = 0.50f,
                requireLexiconForNativeAutocommit = true,
                sentenceInitialMarginMultiplier = 1.25f
            ),
            SweepConfig(
                name = "CALIBRATED_BETA_MS180_KM25",
                minConfidenceScore = 180f,
                crossScriptMarginThreshold = 20f,
                minCandidateMargin = 25f,
                highConfidenceLatinThreshold = 0.75f,
                maxLatinEvidenceForNativeAutocommit = 0.50f,
                requireLexiconForNativeAutocommit = false,
                sentenceInitialMarginMultiplier = 1.25f
            ),
            SweepConfig(
                name = "CALIBRATED_BETA_MS183_KM20",
                minConfidenceScore = 183f,
                crossScriptMarginThreshold = 20f,
                minCandidateMargin = 20f,
                highConfidenceLatinThreshold = 0.75f,
                maxLatinEvidenceForNativeAutocommit = 0.50f,
                requireLexiconForNativeAutocommit = false,
                sentenceInitialMarginMultiplier = 1.25f
            ),
            SweepConfig(
                name = "CALIBRATED_BETA_MS185_KM20",
                minConfidenceScore = 185f,
                crossScriptMarginThreshold = 20f,
                minCandidateMargin = 20f,
                highConfidenceLatinThreshold = 0.75f,
                maxLatinEvidenceForNativeAutocommit = 0.50f,
                requireLexiconForNativeAutocommit = false,
                sentenceInitialMarginMultiplier = 1.25f
            ),
            SweepConfig(
                name = "CALIBRATED_BETA_MS190_KM20",
                minConfidenceScore = 190f,
                crossScriptMarginThreshold = 20f,
                minCandidateMargin = 20f,
                highConfidenceLatinThreshold = 0.75f,
                maxLatinEvidenceForNativeAutocommit = 0.50f,
                requireLexiconForNativeAutocommit = false,
                sentenceInitialMarginMultiplier = 1.25f
            ),
            SweepConfig(
                name = "CALIBRATED_BETA_MS200_KM20",
                minConfidenceScore = 200f,
                crossScriptMarginThreshold = 20f,
                minCandidateMargin = 20f,
                highConfidenceLatinThreshold = 0.75f,
                maxLatinEvidenceForNativeAutocommit = 0.50f,
                requireLexiconForNativeAutocommit = false,
                sentenceInitialMarginMultiplier = 1.25f
            ),
            SweepConfig(
                name = "CALIBRATED_BETA_MS205_KM20",
                minConfidenceScore = 205f,
                crossScriptMarginThreshold = 20f,
                minCandidateMargin = 20f,
                highConfidenceLatinThreshold = 0.75f,
                maxLatinEvidenceForNativeAutocommit = 0.50f,
                requireLexiconForNativeAutocommit = false,
                sentenceInitialMarginMultiplier = 1.25f
            ),
            SweepConfig(
                name = "CALIBRATED_BETA_CONSERVATIVE",
                minConfidenceScore = 200f,
                crossScriptMarginThreshold = 30f,
                minCandidateMargin = 25f,
                highConfidenceLatinThreshold = 0.75f,
                maxLatinEvidenceForNativeAutocommit = 0.50f,
                requireLexiconForNativeAutocommit = true,
                sentenceInitialMarginMultiplier = 1.25f
            )
        )

        for (cfg in testConfigs) {
            var totalTokens = 0
            var totalExpectedLatin = 0
            var totalExpectedDeva = 0

            var rankerTrueLatin = 0
            var rankerFalseNative = 0
            var rankerTrueDeva = 0
            var rankerFalseLatin = 0
            var exactTop1Matches = 0
            var exactTop3Matches = 0
            var rawLatinVisibleTop3Count = 0

            var autocommits = 0
            var abstentions = 0
            var correctAutocommits = 0
            var wrongAutocommits = 0
            var semanticWrongAutocommits = 0

            var committedFalseNative = 0
            var committedFalseLatin = 0
            var committedTrueLatin = 0
            var committedTrueDeva = 0
            val sampleErrors = mutableListOf<String>()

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

                    // Ranker inference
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

                    // Commit policy evaluation
                    val scriptEvidence = codeSwitchModel.estimateScriptIntentEvidence(r, history)
                    val isInitial = (i == 0)
                    val token = PrecomputedToken(
                        rawInput = r,
                        expected = exp,
                        expectedIsDeva = expIsDeva,
                        candidates = candidates,
                        scriptIntentEvidence = scriptEvidence,
                        causalContext = history.toList(),
                        isSentenceInitial = isInitial
                    )
                    val action = evaluateCandidateCommit(cfg, token)

                    val committedText = when (action) {
                        CommitAction.AUTOCOMMIT_TOP1 -> {
                            autocommits++
                            val isCorrect = (top1 == exp) || (expIsLatin && top1.equals(exp, ignoreCase = true))
                            if (isCorrect) {
                                correctAutocommits++
                            } else {
                                wrongAutocommits++
                                if (top1IsLatin != expIsLatin) {
                                    semanticWrongAutocommits++
                                    if (sampleErrors.size < 10) {
                                        sampleErrors.add("raw='$r' -> top1='$top1' (exp='$exp', sc=${token.candidates.firstOrNull()?.transliterationScore})")
                                    }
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
                                committedTrueLatin++ // Raw Latin preserved!
                            } else {
                                committedFalseLatin++ // Devanagari remained raw Latin
                            }
                            r
                        }
                    }

                    history.add(committedText)
                }
            }

            val rankerFNAll = rankerFalseNative.toDouble() / totalTokens * 100
            val rankerFNLatin = rankerFalseNative.toDouble() / totalExpectedLatin * 100
            val rankerFLDeva = rankerFalseLatin.toDouble() / totalExpectedDeva * 100

            val commFNAll = committedFalseNative.toDouble() / totalTokens * 100
            val commFNLatin = committedFalseNative.toDouble() / totalExpectedLatin * 100
            val commFLDeva = committedFalseLatin.toDouble() / totalExpectedDeva * 100

            val cov = autocommits.toDouble() / totalTokens * 100
            val abs = abstentions.toDouble() / totalTokens * 100
            val prec = if (autocommits > 0) correctAutocommits.toDouble() / autocommits * 100 else 100.0
            val condWrong = if (autocommits > 0) wrongAutocommits.toDouble() / autocommits * 100 else 0.0
            val semWrong = if (autocommits > 0) semanticWrongAutocommits.toDouble() / autocommits * 100 else 0.0

            println("\n--------------------------------------------------")
            println("CONFIG: ${cfg.name}")
            println("  Autocommit Coverage:               %5.2f%% (%d / %d)".format(cov, autocommits, totalTokens))
            println("  Abstention Rate:                   %5.2f%% (%d / %d)".format(abs, abstentions, totalTokens))
            println("  Autocommit Precision:              %5.2f%% (%d / %d)".format(prec, correctAutocommits, autocommits))
            println("  Conditional Wrong Rate:            %5.2f%% (%d / %d)".format(condWrong, wrongAutocommits, autocommits))
            println("  Semantic Wrong Rate:               %5.2f%% (%d / %d)".format(semWrong, semanticWrongAutocommits, autocommits))
            println("  RAW_LATIN Visible Top3:            %5.2f%% (%d / %d)".format(rawLatinVisibleTop3Count.toDouble() / totalTokens * 100, rawLatinVisibleTop3Count, totalTokens))
            println("  --- SCRIPT INTENT DICHOTOMY ---")
            println("  RANKING False Native (All Denom):  %5.2f%% (%d / %d)".format(rankerFNAll, rankerFalseNative, totalTokens))
            println("  RANKING False Native (Latin Denom):%5.2f%% (%d / %d)".format(rankerFNLatin, rankerFalseNative, totalExpectedLatin))
            println("  RANKING False Latin (Deva Denom):  %5.2f%% (%d / %d)".format(rankerFLDeva, rankerFalseLatin, totalExpectedDeva))
            println("  COMMITTED False Native (All Denom):%5.2f%% (%d / %d)".format(commFNAll, committedFalseNative, totalTokens))
            println("  COMMITTED False Native (Latin Dnm):%5.2f%% (%d / %d)".format(commFNLatin, committedFalseNative, totalExpectedLatin))
            println("  COMMITTED False Latin (Deva Denom):%5.2f%% (%d / %d)".format(commFLDeva, committedFalseLatin, totalExpectedDeva))
            println("  Raw Latin Preservation Recall:     %5.2f%% (%d / %d)".format(committedTrueLatin.toDouble() / totalExpectedLatin * 100, committedTrueLatin, totalExpectedLatin))
            if (sampleErrors.isNotEmpty()) {
                println("  Sample Semantic Errors:")
                sampleErrors.forEach { println("    $it") }
            }
        }
    }
}
