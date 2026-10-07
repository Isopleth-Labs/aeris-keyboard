package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

@Serializable
data class RowComparisonOutput(
    val row_index: Int,
    val roman_input: String,
    val expected_devanagari: String,
    val greedy_prediction: String,
    val sec15_beam_rank_1: String,
    val sec15_beam_rank_2: String?,
    val sec15_beam_rank_3: String?,
    val sec15_exact_match_rank: Int?,
    val sec15_codepoint_CER: Double,
    val sec16_beam_rank_1: String,
    val sec16_beam_rank_2: String?,
    val sec16_beam_rank_3: String?,
    val sec16_exact_match_rank: Int?,
    val sec16_codepoint_CER: Double,
    val predictions_differ: Boolean
)

object AmdEvaluatorComparisonRunner {

    private val json = Json { prettyPrint = true; encodeDefaults = true }
    private const val BOS_TOKEN_ID = 1
    private const val EOS_TOKEN_ID = 2
    private const val PAD_TOKEN_ID = 0
    private const val MAX_DECODE_LEN = 32

    private fun getCodePoints(s: String): List<Int> {
        val cps = mutableListOf<Int>()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            cps.add(cp)
            i += Character.charCount(cp)
        }
        return cps
    }

    private fun computeCodePointEditDistance(s1: String, s2: String): Int {
        val cp1 = getCodePoints(s1)
        val cp2 = getCodePoints(s2)
        val m = cp1.size
        val n = cp2.size
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j
        for (i in 1..m) {
            for (j in 1..n) {
                if (cp1[i - 1] == cp2[j - 1]) {
                    dp[i][j] = dp[i - 1][j - 1]
                } else {
                    dp[i][j] = 1 + minOf(dp[i - 1][j], dp[i][j - 1], dp[i - 1][j - 1])
                }
            }
        }
        return dp[m][n]
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Section-16 Beam Hypothesis & Decoder (from AmdTransliterationQualityDiagnostician)
    // ──────────────────────────────────────────────────────────────────────────
    private data class Sec16BeamHypo(
        val tokens: List<Int>,
        val logProb: Double,
        val isFinished: Boolean
    ) {
        val score: Double
            get() {
                val effectiveLen = (tokens.size - 1).coerceAtLeast(1)
                return logProb / effectiveLen.toDouble()
            }
    }

    fun decodeSection16(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        beamWidth: Int = 3
    ): List<String> {
        val srcEncoded = CanonicalStudentTokenizer.encodeSource(latinInput, maxLen = 64)
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        var beams = listOf(
            Sec16BeamHypo(tokens = listOf(BOS_TOKEN_ID), logProb = 0.0, isFinished = false)
        )

        val maxDecodeLen = minOf(MAX_DECODE_LEN, latinInput.length + 6)
        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until maxDecodeLen) {
                if (beams.all { it.isFinished }) break

                val activeBeams = beams.filter { !it.isFinished }
                val k = activeBeams.size
                val curLen = activeBeams[0].tokens.size

                val nextCandidates = mutableListOf<Sec16BeamHypo>()
                for (b in beams) {
                    if (b.isFinished) nextCandidates.add(b)
                }

                val lastLogitsBatch = stepManager.newSubManager().use { batchManager ->
                    val srcBatchBuffer = IntArray(k * 64)
                    val srcMaskBatchBuffer = BooleanArray(k * 64)
                    for (b in 0 until k) {
                        System.arraycopy(srcIdsArr, 0, srcBatchBuffer, b * 64, 64)
                        System.arraycopy(srcMaskArr, 0, srcMaskBatchBuffer, b * 64, 64)
                    }
                    val srcND = batchManager.create(srcBatchBuffer, Shape(k.toLong(), 64))
                    val srcMaskND = batchManager.create(srcMaskBatchBuffer, Shape(k.toLong(), 64))

                    val tgtBatchBuffer = IntArray(k * curLen)
                    for (b in 0 until k) {
                        val tokens = activeBeams[b].tokens
                        for (j in 0 until curLen) {
                            tgtBatchBuffer[b * curLen + j] = tokens[j]
                        }
                    }
                    val tgtND = batchManager.create(tgtBatchBuffer, Shape(k.toLong(), curLen.toLong()))
                    val tgtMaskND = batchManager.create(BooleanArray(k * curLen) { false }, Shape(k.toLong(), curLen.toLong()))

                    val forwardInput = NDList(srcND, tgtND, srcMaskND, tgtMaskND)
                    val output = backend.evaluateRaw(forwardInput)
                    val logits = output.head()
                    Array(k) { b ->
                        logits.get(b.toLong(), (curLen - 1).toLong()).toFloatArray()
                    }
                }

                for (b in 0 until k) {
                    val beam = activeBeams[b]
                    val curTokens = beam.tokens
                    val lastLogits = lastLogitsBatch[b]

                    // SECTION 16 LOGIC: includes PAD and BOS in maxLogit and sumExp
                    val maxLogit = lastLogits.maxOrNull() ?: 0f
                    var sumExp = 0.0
                    for (v in lastLogits) {
                        sumExp += exp((v - maxLogit).toDouble())
                    }
                    val logSumExp = ln(sumExp)

                    for (vocabIdx in 0 until 128) {
                        if (vocabIdx == PAD_TOKEN_ID || vocabIdx == BOS_TOKEN_ID) continue

                        val tokLogProb = (lastLogits[vocabIdx] - maxLogit).toDouble() - logSumExp
                        val newLogProb = beam.logProb + tokLogProb
                        val isFinished = (vocabIdx == EOS_TOKEN_ID)

                        nextCandidates.add(
                            Sec16BeamHypo(
                                tokens = curTokens + listOf(vocabIdx),
                                logProb = newLogProb,
                                isFinished = isFinished
                            )
                        )
                    }
                }

                beams = nextCandidates.sortedWith(
                    compareByDescending<Sec16BeamHypo> { it.score }
                        .thenByDescending { it.tokens.size }
                        .thenBy { it.tokens.joinToString(",") }
                ).take(beamWidth)
            }
        }

        return beams.map { beam ->
            decodeTokensToString(beam.tokens)
        }
    }

    private fun decodeTokensToString(tokens: List<Int>): String {
        val targetVocab = CanonicalStudentTokenizer.targetVocab
        val sb = StringBuilder()
        for (i in 1 until tokens.size) {
            val id = tokens[i]
            if (id == EOS_TOKEN_ID) break
            if (id in 4 until targetVocab.size) {
                val tokStr = targetVocab[id]
                if (!tokStr.startsWith("<reserved_")) {
                    sb.append(tokStr)
                }
            }
        }
        return Normalizer.normalize(sb.toString().trim(), Normalizer.Form.NFC)
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = File(if (args.isNotEmpty()) args[0] else ".")
        println("=== AmdEvaluatorComparisonRunner ===")
        println("Root Dir: ${rootDir.absolutePath}")

        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val devExamples = AmdDevEvaluator.loadDevSet(devFile)
        println("Loaded DEV set: ${devExamples.size} examples from ${devFile.path}")

        val cpDir = File(rootDir, "training/checkpoints/b1_b2_continuation_4runs/R3_B1_REP_B/checkpoint_step_3000/step_3000_checkpoint")
        require(File("${cpDir.absolutePath}_model").exists() || File("${cpDir.absolutePath}_meta.json").exists()) {
            "Checkpoint not found at: ${cpDir.absolutePath}"
        }

        println("Initializing DJL PyTorch Backend on AMD GPU...")
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
        backend.loadResumeCheckpoint(cpDir)
        println("Checkpoint loaded successfully.")

        val rootManager = backend.rootManager

        // Metrics accumulators for Section 15
        var sec15Top1 = 0
        var sec15Top3 = 0
        var sec15MrrSum = 0.0
        var sec15TotalDist = 0

        // Metrics accumulators for Section 16
        var sec16Top1 = 0
        var sec16Top3 = 0
        var sec16MrrSum = 0.0
        var sec16TotalDist = 0

        var greedyTop1 = 0
        var greedyTotalDist = 0

        var totalGoldLen = 0

        val rowOutputs = mutableListOf<RowComparisonOutput>()
        var firstDiffRow: RowComparisonOutput? = null

        println("Evaluating 519 DEV examples with both decoders...")
        val startTime = System.currentTimeMillis()

        for (ex in devExamples) {
            val gold = Normalizer.normalize(ex.expectedUnicode, Normalizer.Form.NFC)
            val goldCP = getCodePoints(gold)
            totalGoldLen += goldCP.size

            // Greedy
            val greedy = AmdGeneralizationFailureAuditor.decodeGreedy(backend, ex.latinToken, rootManager)
            val distGreedy = computeCodePointEditDistance(gold, greedy)
            greedyTotalDist += distGreedy
            if (greedy == gold) greedyTop1++

            // Section 15 Beam (via AmdGeneralizationFailureAuditor.decodeBeam)
            val sec15Beams = AmdGeneralizationFailureAuditor.decodeBeam(backend, ex.latinToken, rootManager)
            val sec15Top1Str = sec15Beams.firstOrNull() ?: greedy
            val sec15Dist = computeCodePointEditDistance(gold, sec15Top1Str)
            sec15TotalDist += sec15Dist
            val sec15Cer = if (goldCP.isNotEmpty()) sec15Dist.toDouble() / goldCP.size else 0.0

            val sec15RankIdx = sec15Beams.indexOfFirst { it == gold }
            val sec15Rank = if (sec15RankIdx >= 0) sec15RankIdx + 1 else null
            if (sec15Top1Str == gold) sec15Top1++
            if (sec15RankIdx in 0..2) {
                sec15Top3++
                sec15MrrSum += 1.0 / (sec15RankIdx + 1)
            }

            // Section 16 Beam (via decodeSection16)
            val sec16Beams = decodeSection16(backend, ex.latinToken, rootManager, beamWidth = 3)
            val sec16Top1Str = sec16Beams.firstOrNull() ?: greedy
            val sec16Dist = computeCodePointEditDistance(gold, sec16Top1Str)
            sec16TotalDist += sec16Dist
            val sec16Cer = if (goldCP.isNotEmpty()) sec16Dist.toDouble() / goldCP.size else 0.0

            val sec16RankIdx = sec16Beams.indexOfFirst { it == gold }
            val sec16Rank = if (sec16RankIdx >= 0) sec16RankIdx + 1 else null
            if (sec16Top1Str == gold) sec16Top1++
            if (sec16RankIdx in 0..2) {
                sec16Top3++
                sec16MrrSum += 1.0 / (sec16RankIdx + 1)
            }

            val differ = (sec15Beams != sec16Beams)

            val rowOut = RowComparisonOutput(
                row_index = ex.index,
                roman_input = ex.latinToken,
                expected_devanagari = gold,
                greedy_prediction = greedy,
                sec15_beam_rank_1 = sec15Top1Str,
                sec15_beam_rank_2 = if (sec15Beams.size > 1) sec15Beams[1] else null,
                sec15_beam_rank_3 = if (sec15Beams.size > 2) sec15Beams[2] else null,
                sec15_exact_match_rank = sec15Rank,
                sec15_codepoint_CER = sec15Cer,
                sec16_beam_rank_1 = sec16Top1Str,
                sec16_beam_rank_2 = if (sec16Beams.size > 1) sec16Beams[1] else null,
                sec16_beam_rank_3 = if (sec16Beams.size > 2) sec16Beams[2] else null,
                sec16_exact_match_rank = sec16Rank,
                sec16_codepoint_CER = sec16Cer,
                predictions_differ = differ
            )
            rowOutputs.add(rowOut)

            if (differ && firstDiffRow == null) {
                firstDiffRow = rowOut
            }
        }

        backend.close()
        val elapsed = (System.currentTimeMillis() - startTime) / 1000.0
        println("Finished evaluation in ${elapsed}s.")

        val n = devExamples.size.toDouble()
        val sec15Mrr = sec15MrrSum / n
        val sec15Cer = sec15TotalDist.toDouble() / totalGoldLen
        val sec16Mrr = sec16MrrSum / n
        val sec16Cer = sec16TotalDist.toDouble() / totalGoldLen
        val greedyCer = greedyTotalDist.toDouble() / totalGoldLen

        println("\n================ RESULT COMPARISON ================")
        println("Greedy Top-1: $greedyTop1 / 519 | Greedy CER: ${"%.4f".format(greedyCer)}")
        println("SECTION 15:")
        println("  Beam MRR@3: ${"%.4f".format(sec15Mrr)} (raw: $sec15Mrr)")
        println("  Beam Top-1: $sec15Top1 / 519 (${"%.2f".format(sec15Top1 * 100.0 / n)}%)")
        println("  Beam Top-3: $sec15Top3 / 519 (${"%.2f".format(sec15Top3 * 100.0 / n)}%)")
        println("  Beam CER:   ${"%.4f".format(sec15Cer)}")
        println("SECTION 16:")
        println("  Beam MRR@3: ${"%.4f".format(sec16Mrr)} (raw: $sec16Mrr)")
        println("  Beam Top-1: $sec16Top1 / 519 (${"%.2f".format(sec16Top1 * 100.0 / n)}%)")
        println("  Beam Top-3: $sec16Top3 / 519 (${"%.2f".format(sec16Top3 * 100.0 / n)}%)")
        println("  Beam CER:   ${"%.4f".format(sec16Cer)}")

        println("\n================ FIRST DIFFERING ROW ================")
        if (firstDiffRow != null) {
            println("Row Index: ${firstDiffRow.row_index}")
            println("Roman Input: ${firstDiffRow.roman_input}")
            println("Expected Devanagari: ${firstDiffRow.expected_devanagari}")
            println("Greedy: ${firstDiffRow.greedy_prediction}")
            println("Section 15 Beam 1: ${firstDiffRow.sec15_beam_rank_1}")
            println("Section 15 Beam 2: ${firstDiffRow.sec15_beam_rank_2}")
            println("Section 15 Beam 3: ${firstDiffRow.sec15_beam_rank_3}")
            println("Section 15 Rank: ${firstDiffRow.sec15_exact_match_rank}")
            println("Section 16 Beam 1: ${firstDiffRow.sec16_beam_rank_1}")
            println("Section 16 Beam 2: ${firstDiffRow.sec16_beam_rank_2}")
            println("Section 16 Beam 3: ${firstDiffRow.sec16_beam_rank_3}")
            println("Section 16 Rank: ${firstDiffRow.sec16_exact_match_rank}")
        } else {
            println("NO DIFFERENCE FOUND!")
        }

        // Save detailed outputs
        val outFile = File(rootDir, "training/EVALUATOR_COMPARISON_ROW_OUTPUTS.json")
        outFile.writeText(json.encodeToString(rowOutputs))
        println("\nRow-level outputs written to: ${outFile.absolutePath}")
    }
}
