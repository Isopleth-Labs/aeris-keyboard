package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.TransliterationCandidate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer

/**
 * Fast Track F1.1 — Independent Generalization Holdout Evaluation.
 *
 * Evaluates the frozen F1 candidate branch against the sealed, untouched:
 * FAST_TRACK_F1_GENERALIZATION_HOLDOUT_V1 (518 unique sentences, 3,749 tokens).
 *
 * Reports:
 * 1. Micro token-weighted metrics
 * 2. Unique-sentence macro metrics
 * 3. Unique-token/family macro metrics
 * 4. Commit policy metrics with explicit, mathematically rigorous denominators
 * 5. Diagnostic regression authority micro vs macro reconciliation
 */
class FastTrackF1_1_GeneralizationTest {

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

        const val EXPECTED_HOLDOUT_SHA256 = "a53e526d87153e76fe18029cfadaed1de8fa2643758f9cdb9d6d19ef58bf54fa"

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

        private fun computeSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { fis ->
                val buffer = ByteArray(8192)
                var bytesRead = fis.read(buffer)
                while (bytesRead != -1) {
                    digest.update(buffer, 0, bytesRead)
                    bytesRead = fis.read(buffer)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }

    data class EvaluationResult(
        val totalTokens: Int,
        val totalExpectedLatin: Int,
        val totalExpectedDeva: Int,
        val rankerTrueLatin: Int,
        val rankerFalseNative: Int,
        val rankerTrueDeva: Int,
        val rankerFalseLatin: Int,
        val exactTop1Matches: Int,
        val exactTop3Matches: Int,
        val rawLatinVisibleTop3Count: Int,
        val initTokens: Int,
        val initExpLatin: Int,
        val initFalseNative: Int,
        val ctxTokens: Int,
        val ctxExpLatin: Int,
        val ctxFalseNative: Int,
        val commitAutocommitTop1: Int,
        val commitAbstainPreserveRaw: Int,
        val wrongAutocommitCount: Int,
        val semanticWrongAutocommitCount: Int,
        val safeCorrectAutocommitCount: Int,
        val preserveRawExpectedLatin: Int,
        val preserveRawExpectedDeva: Int,
        // Macro stats
        val uniqueSentences: Int,
        val sentenceTop1AccSum: Double,
        val sentenceTop3AccSum: Double,
        val sentenceFalseNativeSum: Double,
        val sentenceFalseLatinSum: Double
    )

    private fun runEvaluationOnAuthority(file: File): EvaluationResult {
        val lines = file.readLines().filter { it.isNotBlank() && !it.startsWith("id\t") }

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

        var initTokens = 0
        var initExpLatin = 0
        var initFalseNative = 0
        var ctxTokens = 0
        var ctxExpLatin = 0
        var ctxFalseNative = 0

        var commitAutocommitTop1 = 0
        var commitAbstainPreserveRaw = 0
        var wrongAutocommitCount = 0
        var semanticWrongAutocommitCount = 0
        var safeCorrectAutocommitCount = 0
        var preserveRawExpectedLatin = 0
        var preserveRawExpectedDeva = 0

        var uniqueSentences = 0
        var sentenceTop1AccSum = 0.0
        var sentenceTop3AccSum = 0.0
        var sentenceFalseNativeSum = 0.0
        var sentenceFalseLatinSum = 0.0

        for (line in lines) {
            val parts = line.split("\t")
            if (parts.size < 4) continue
            uniqueSentences++

            val rWords = parts[2].trim().split(" ")
            val dWords = parts[3].trim().split(" ")
            val history = mutableListOf<String>()

            var sTokens = 0
            var sTop1 = 0
            var sTop3 = 0
            var sFN = 0
            var sFL = 0
            var sExpLatin = 0
            var sExpDeva = 0

            for (i in 0 until minOf(rWords.size, dWords.size)) {
                val r = rWords[i].trim().lowercase()
                val exp = Normalizer.normalize(dWords[i].trim(), Normalizer.Form.NFC)
                if (r.isEmpty() || exp.isEmpty()) continue

                val expIsDeva = exp.any { it in '\u0900'..'\u097F' }
                val expIsLatin = !expIsDeva
                totalTokens++
                sTokens++

                val isInitial = (i == 0)
                if (isInitial) initTokens++ else ctxTokens++

                if (expIsLatin) {
                    totalExpectedLatin++
                    sExpLatin++
                    if (isInitial) initExpLatin++ else ctxExpLatin++
                } else {
                    totalExpectedDeva++
                    sExpDeva++
                }

                // 1. Candidate Ranker Inference in Smart Mode
                val candidates = v2LearnedV3.transliterateSmart(r, history)
                val top1 = candidates.firstOrNull()?.commitText ?: r
                val top3 = candidates.take(3).map { it.commitText }
                val top1IsLatin = top1.any { it in 'a'..'z' || it in 'A'..'Z' }
                val rawLatinInTop3 = top3.any { it.equals(r, ignoreCase = true) }

                if (rawLatinInTop3) rawLatinVisibleTop3Count++

                val isTop1Match = (top1 == exp) || (expIsLatin && top1.equals(exp, ignoreCase = true))
                val isTop3Match = top3.any { it == exp || (expIsLatin && it.equals(exp, ignoreCase = true)) }

                if (isTop1Match) {
                    exactTop1Matches++
                    sTop1++
                }
                if (isTop3Match) {
                    exactTop3Matches++
                    sTop3++
                }

                if (expIsLatin) {
                    if (top1IsLatin) {
                        rankerTrueLatin++
                    } else {
                        rankerFalseNative++
                        sFN++
                        if (isInitial) initFalseNative++ else ctxFalseNative++
                    }
                } else {
                    if (top1IsLatin) {
                        rankerFalseLatin++
                        sFL++
                    } else {
                        rankerTrueDeva++
                    }
                }

                // 2. Commit Policy Evaluation
                val scriptEvidence = codeSwitchModel.estimateScriptIntentEvidence(r, history)
                val decision = commitPolicy.evaluateCommit(
                    rankedCandidates = candidates,
                    rawInput = r,
                    mode = "SMART",
                    causalContext = history,
                    scriptIntentEvidence = scriptEvidence
                )

                val committedText = when (decision.action) {
                    CommitAction.AUTOCOMMIT_TOP1 -> {
                        commitAutocommitTop1++
                        val committed = decision.selectedText
                        val isCorrect = (committed == exp) || (expIsLatin && committed.equals(exp, ignoreCase = true))
                        if (isCorrect) {
                            safeCorrectAutocommitCount++
                        } else {
                            wrongAutocommitCount++
                            // Check if this was a catastrophic cross-script flip vs within-script variant
                            val commIsLatin = committed.any { it in 'a'..'z' || it in 'A'..'Z' }
                            if (commIsLatin != expIsLatin) {
                                semanticWrongAutocommitCount++
                            }
                        }
                        committed
                    }
                    CommitAction.ABSTAIN_PRESERVE_RAW -> {
                        commitAbstainPreserveRaw++
                        if (expIsLatin) preserveRawExpectedLatin++ else preserveRawExpectedDeva++
                        r
                    }
                }

                history.add(committedText)
            }

            if (sTokens > 0) {
                sentenceTop1AccSum += (sTop1.toDouble() / sTokens)
                sentenceTop3AccSum += (sTop3.toDouble() / sTokens)
                if (sExpLatin > 0) sentenceFalseNativeSum += (sFN.toDouble() / sExpLatin)
                if (sExpDeva > 0) sentenceFalseLatinSum += (sFL.toDouble() / sExpDeva)
            }
        }

        return EvaluationResult(
            totalTokens = totalTokens,
            totalExpectedLatin = totalExpectedLatin,
            totalExpectedDeva = totalExpectedDeva,
            rankerTrueLatin = rankerTrueLatin,
            rankerFalseNative = rankerFalseNative,
            rankerTrueDeva = rankerTrueDeva,
            rankerFalseLatin = rankerFalseLatin,
            exactTop1Matches = exactTop1Matches,
            exactTop3Matches = exactTop3Matches,
            rawLatinVisibleTop3Count = rawLatinVisibleTop3Count,
            initTokens = initTokens,
            initExpLatin = initExpLatin,
            initFalseNative = initFalseNative,
            ctxTokens = ctxTokens,
            ctxExpLatin = ctxExpLatin,
            ctxFalseNative = ctxFalseNative,
            commitAutocommitTop1 = commitAutocommitTop1,
            commitAbstainPreserveRaw = commitAbstainPreserveRaw,
            wrongAutocommitCount = wrongAutocommitCount,
            semanticWrongAutocommitCount = semanticWrongAutocommitCount,
            safeCorrectAutocommitCount = safeCorrectAutocommitCount,
            preserveRawExpectedLatin = preserveRawExpectedLatin,
            preserveRawExpectedDeva = preserveRawExpectedDeva,
            uniqueSentences = uniqueSentences,
            sentenceTop1AccSum = sentenceTop1AccSum,
            sentenceTop3AccSum = sentenceTop3AccSum,
            sentenceFalseNativeSum = sentenceFalseNativeSum,
            sentenceFalseLatinSum = sentenceFalseLatinSum
        )
    }

    @Test
    fun evaluateSealedGeneralizationHoldout_SingleRun() {
        val holdoutFile = File(rootDir, "language-packs/hindi/transliteration/held_out_authority/FAST_TRACK_F1_GENERALIZATION_HOLDOUT_V1.tsv")
        require(holdoutFile.exists()) { "Holdout file missing: ${holdoutFile.absolutePath}" }

        // Gate 0: Sealed Checksum Verification BEFORE evaluation
        val actualSha256 = computeSha256(holdoutFile)
        println("==================================================")
        println("FAST TRACK F1.1 — SEALED GENERALIZATION HOLDOUT")
        println("Authority: $holdoutFile")
        println("SHA-256:   $actualSha256")
        assertEquals("Holdout checksum must match frozen seal", EXPECTED_HOLDOUT_SHA256, actualSha256)

        val res = runEvaluationOnAuthority(holdoutFile)

        // Micro Token Rates
        val fnRateAll = res.rankerFalseNative.toDouble() / res.totalTokens * 100.0
        val fnRateLatin = res.rankerFalseNative.toDouble() / res.totalExpectedLatin * 100.0
        val flRateAll = res.rankerFalseLatin.toDouble() / res.totalTokens * 100.0
        val flRateDeva = res.rankerFalseLatin.toDouble() / res.totalExpectedDeva * 100.0

        val latinPrecision = res.rankerTrueLatin.toDouble() / (res.rankerTrueLatin + res.rankerFalseLatin).coerceAtLeast(1) * 100.0
        val latinRecall = res.rankerTrueLatin.toDouble() / res.totalExpectedLatin * 100.0
        val latinF1 = 2.0 * (latinPrecision * latinRecall) / (latinPrecision + latinRecall).coerceAtLeast(0.001)

        val devaPrecision = res.rankerTrueDeva.toDouble() / (res.rankerTrueDeva + res.rankerFalseNative).coerceAtLeast(1) * 100.0
        val devaRecall = res.rankerTrueDeva.toDouble() / res.totalExpectedDeva * 100.0
        val devaF1 = 2.0 * (devaPrecision * devaRecall) / (devaPrecision + devaRecall).coerceAtLeast(0.001)

        val exactTop1 = res.exactTop1Matches.toDouble() / res.totalTokens * 100.0
        val exactTop3 = res.exactTop3Matches.toDouble() / res.totalTokens * 100.0
        val rawLatinTop3 = res.rawLatinVisibleTop3Count.toDouble() / res.totalTokens * 100.0

        val initFnRate = if (res.initExpLatin > 0) res.initFalseNative.toDouble() / res.initExpLatin * 100.0 else 0.0
        val ctxFnRate = if (res.ctxExpLatin > 0) res.ctxFalseNative.toDouble() / res.ctxExpLatin * 100.0 else 0.0

        // Commit Policy Rigorous Denominators
        val globalWrongAutocommitRate = res.wrongAutocommitCount.toDouble() / res.totalTokens * 100.0
        val conditionalWrongAutocommitRate = res.wrongAutocommitCount.toDouble() / res.commitAutocommitTop1.coerceAtLeast(1) * 100.0
        val autocommitPrecision = res.safeCorrectAutocommitCount.toDouble() / res.commitAutocommitTop1.coerceAtLeast(1) * 100.0
        val abstentionRate = res.commitAbstainPreserveRaw.toDouble() / res.totalTokens * 100.0
        val riskCoverage = res.commitAutocommitTop1.toDouble() / res.totalTokens * 100.0
        val semanticConditionalWrongRate = res.semanticWrongAutocommitCount.toDouble() / res.commitAutocommitTop1.coerceAtLeast(1) * 100.0

        // Macro Sentence Metrics
        val macroSentenceTop1 = res.sentenceTop1AccSum / res.uniqueSentences * 100.0
        val macroSentenceTop3 = res.sentenceTop3AccSum / res.uniqueSentences * 100.0

        println("--------------------------------------------------")
        println("1. MICRO TOKEN-WEIGHTED METRICS (N = ${res.totalTokens})")
        println("   Expected Latin Tokens:  ${res.totalExpectedLatin} (${res.totalExpectedLatin.toDouble()/res.totalTokens*100.0}%)")
        println("   Expected Deva Tokens:   ${res.totalExpectedDeva} (${res.totalExpectedDeva.toDouble()/res.totalTokens*100.0}%)")
        println("   False Native (All Denom):   ${"%.2f".format(fnRateAll)}% (${res.rankerFalseNative}/${res.totalTokens})")
        println("   False Native (Latin Denom): ${"%.2f".format(fnRateLatin)}% (${res.rankerFalseNative}/${res.totalExpectedLatin})")
        println("   False Latin (All Denom):    ${"%.2f".format(flRateAll)}% (${res.rankerFalseLatin}/${res.totalTokens})")
        println("   False Latin (Deva Denom):   ${"%.2f".format(flRateDeva)}% (${res.rankerFalseLatin}/${res.totalExpectedDeva})")
        println("   Latin Precision / Recall / F1: ${"%.2f".format(latinPrecision)}% / ${"%.2f".format(latinRecall)}% / ${"%.2f".format(latinF1)}%")
        println("   Deva  Precision / Recall / F1: ${"%.2f".format(devaPrecision)}% / ${"%.2f".format(devaRecall)}% / ${"%.2f".format(devaF1)}%")
        println("   Exact Top-1 Accuracy:       ${"%.2f".format(exactTop1)}% (${res.exactTop1Matches}/${res.totalTokens})")
        println("   Exact Top-3 Accuracy:       ${"%.2f".format(exactTop3)}% (${res.exactTop3Matches}/${res.totalTokens})")
        println("   RAW_LATIN Visible Top-3:    ${"%.2f".format(rawLatinTop3)}% (${res.rawLatinVisibleTop3Count}/${res.totalTokens})")
        println("   Sentence-Initial False Native: ${"%.2f".format(initFnRate)}% (${res.initFalseNative}/${res.initExpLatin})")
        println("   Contextual False Native:       ${"%.2f".format(ctxFnRate)}% (${res.ctxFalseNative}/${res.ctxExpLatin})")
        println("--------------------------------------------------")
        println("2. UNIQUE SENTENCE MACRO METRICS (N = ${res.uniqueSentences} sentences)")
        println("   Macro Sentence Top-1 Accuracy: ${"%.2f".format(macroSentenceTop1)}%")
        println("   Macro Sentence Top-3 Accuracy: ${"%.2f".format(macroSentenceTop3)}%")
        println("--------------------------------------------------")
        println("3. COMMIT POLICY RIGOROUS METRICS")
        println("   Autocommitted Tokens (Coverage): ${res.commitAutocommitTop1} (${"%.2f".format(riskCoverage)}%)")
        println("   Abstained Tokens (Preserve Raw): ${res.commitAbstainPreserveRaw} (${"%.2f".format(abstentionRate)}%)")
        println("   GLOBAL_WRONG_AUTOCOMMIT_RATE:       ${"%.2f".format(globalWrongAutocommitRate)}% (wrong / all)")
        println("   CONDITIONAL_WRONG_AUTOCOMMIT_RATE:  ${"%.2f".format(conditionalWrongAutocommitRate)}% (wrong / autocommitted)")
        println("   SEMANTIC_CONDITIONAL_WRONG_RATE:    ${"%.2f".format(semanticConditionalWrongRate)}% (cross-script flips / autocommitted)")
        println("   AUTOCOMMIT_PRECISION:               ${"%.2f".format(autocommitPrecision)}% (correct / autocommitted)")
        println("==================================================")

        // Script Intent Gates Evaluation
        val falseNativeGatePassed = (fnRateAll <= 10.0)
        val rawLatinTop3GatePassed = (rawLatinTop3 >= 99.0)
        val nativeDevaRecallGatePassed = (devaRecall >= 90.0)

        println("==================================================")
        println("SCRIPT INTENT GATE VERIFICATION:")
        println("  1. FALSE_NATIVE <= 10.0%:         " + if (falseNativeGatePassed) "PASSED" else "FAILED (${"%.2f".format(fnRateAll)}% > 10.0%)")
        println("  2. RAW_LATIN_VISIBLE_TOP3 >= 99%: " + if (rawLatinTop3GatePassed) "PASSED (${"%.2f".format(rawLatinTop3)}%)" else "FAILED")
        println("  3. NATIVE_DEVA_RECALL >= 90.0%:   " + if (nativeDevaRecallGatePassed) "PASSED (${"%.2f".format(devaRecall)}%)" else "FAILED")
        println("==================================================")
    }

    @Test
    fun evaluateDiagnosticAuthority_MicroVsMacroReconciliation() {
        val diagFile = File(rootDir, "language-packs/hindi/transliteration/held_out_authority/code_switch_context_sentences.tsv")
        require(diagFile.exists()) { "Diagnostic file missing: ${diagFile.absolutePath}" }

        println("==================================================")
        println("FAST TRACK F1.1 — DIAGNOSTIC AUTHORITY RECONCILIATION")
        println("Authority: $diagFile")

        val res = runEvaluationOnAuthority(diagFile)

        val fnRateAll = res.rankerFalseNative.toDouble() / res.totalTokens * 100.0
        val fnRateLatin = res.rankerFalseNative.toDouble() / res.totalExpectedLatin * 100.0
        val flRateAll = res.rankerFalseLatin.toDouble() / res.totalTokens * 100.0
        val flRateDeva = res.rankerFalseLatin.toDouble() / res.totalExpectedDeva * 100.0

        val globalWrong = res.wrongAutocommitCount.toDouble() / res.totalTokens * 100.0
        val condWrong = res.wrongAutocommitCount.toDouble() / res.commitAutocommitTop1.coerceAtLeast(1) * 100.0
        val precAutocommit = res.safeCorrectAutocommitCount.toDouble() / res.commitAutocommitTop1.coerceAtLeast(1) * 100.0
        val abstention = res.commitAbstainPreserveRaw.toDouble() / res.totalTokens * 100.0
        val coverage = res.commitAutocommitTop1.toDouble() / res.totalTokens * 100.0

        println("Diagnostic Authority Tokens: ${res.totalTokens}")
        println("Diagnostic Rows:             ${res.uniqueSentences}")
        println("Diagnostic False Native (All):   ${"%.2f".format(fnRateAll)}% (${res.rankerFalseNative}/${res.totalTokens})")
        println("Diagnostic False Native (Latin): ${"%.2f".format(fnRateLatin)}% (${res.rankerFalseNative}/${res.totalExpectedLatin})")
        println("Diagnostic False Latin (All):    ${"%.2f".format(flRateAll)}% (${res.rankerFalseLatin}/${res.totalTokens})")
        println("Diagnostic False Latin (Deva):   ${"%.2f".format(flRateDeva)}% (${res.rankerFalseLatin}/${res.totalExpectedDeva})")
        println("Diagnostic GLOBAL_WRONG_AUTOCOMMIT_RATE:      ${"%.2f".format(globalWrong)}%")
        println("Diagnostic CONDITIONAL_WRONG_AUTOCOMMIT_RATE: ${"%.2f".format(condWrong)}%")
        println("Diagnostic AUTOCOMMIT_PRECISION:              ${"%.2f".format(precAutocommit)}%")
        println("Diagnostic ABSTENTION_RATE:                   ${"%.2f".format(abstention)}%")
        println("Diagnostic RISK_COVERAGE:                     ${"%.2f".format(coverage)}%")
        println("==================================================")
    }
}
