package com.aeris.training.backend.djl

import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.backend.TrainingBatch
import kotlinx.serialization.Serializable
import java.io.File
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln

@Serializable
data class DevExample(
    val index: Int,
    val latinToken: String,
    val expectedUnicode: String,
    val category: String,
    val precedingContext: String
)

@Serializable
data class DevEvaluationResult(
    val devLoss: Float,
    val devTop1: Double,
    val devTop3: Double,
    val devMrrAt3: Double,
    val invalidUnicodeCount: Int,
    val latinLeakageCount: Int,
    val totalDevExamples: Int,
    val evaluationMs: Long,
    val evaluationPolicy: String = "BEAM_3_AUTOREGRESSIVE_NFC_NO_LEAK",
    val status: String = "PASS"
)

object AmdDevEvaluator {

    private const val BOS_TOKEN_ID = 1
    private const val EOS_TOKEN_ID = 2
    private const val PAD_TOKEN_ID = 0
    private const val MAX_DECODE_LEN = 32
    private const val BEAM_WIDTH = 3

    /**
     * Load DEV examples strictly from AERIS_DEV_ROMAN_HINDI.tsv.
     * Enforces evaluation firewall: fails immediately if any test/eval files are requested.
     */
    fun loadDevSet(devFile: File = File("language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")): List<DevExample> {
        // Evaluation Firewall enforcement (Correction #17)
        val canonicalName = devFile.name
        require(canonicalName == "AERIS_DEV_ROMAN_HINDI.tsv") {
            "EVALUATION FIREWALL VIOLATION: Access to non-DEV benchmark '$canonicalName' is strictly prohibited during MT-1Q4 pilot!"
        }
        require(devFile.exists()) { "DEV set file not found at: ${devFile.absolutePath}" }

        val examples = mutableListOf<DevExample>()
        var idx = 0
        devFile.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isNotEmpty() && !line.startsWith("#")) {
                val parts = line.split("\t")
                if (parts.size >= 2) {
                    val latin = parts[0].trim()
                    val expected = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                    val cat = if (parts.size >= 3) parts[2].trim() else "GENERAL"
                    val ctx = if (parts.size >= 4) parts[3].trim() else ""
                    examples.add(DevExample(idx++, latin, expected, cat, ctx))
                }
            }
        }
        require(examples.size >= 500) {
            "Expected >= 500 DEV examples in AERIS_DEV_ROMAN_HINDI.tsv, found ${examples.size}"
        }
        return examples
    }

    /**
     * Evaluate teacher-forced loss and autoregressive sequence metrics on DEV set.
     * Operates purely in inference mode (training = false, no dropout, no optimizer update).
     */
    fun evaluate(
        backend: DjlPytorchTrainingBackend,
        devExamples: List<DevExample>
    ): DevEvaluationResult {
        val t0 = System.currentTimeMillis()
        val manager = backend.rootManager

        // 1. Teacher-forced Loss (devLoss)
        val batches = buildDevBatches(devExamples, batchSize = 64)
        var totalLossTimesTokens = 0.0
        var totalValidTokens = 0L

        for (batch in batches) {
            val evalRes = backend.evaluateBatch(batch)
            if (evalRes.validTokenCount > 0) {
                totalLossTimesTokens += evalRes.loss.toDouble() * evalRes.validTokenCount
                totalValidTokens += evalRes.validTokenCount
            }
        }
        val devLoss = if (totalValidTokens > 0) (totalLossTimesTokens / totalValidTokens).toFloat() else Float.NaN

        // 2. Autoregressive Beam Search Decoding (Top-1, Top-3, devMrrAt3, Latin Leakage, Invalid Unicode)
        var top1Matches = 0
        var top3Matches = 0
        var reciprocalRankSum = 0.0
        var invalidUnicodeCount = 0
        var latinLeakageCount = 0

        for (example in devExamples) {
            val topCandidates = decodeAutoregressiveBeam(backend, example.latinToken, manager)

            val expectedNorm = Normalizer.normalize(example.expectedUnicode, Normalizer.Form.NFC)

            // Top-1 match
            val top1Cand = if (topCandidates.isNotEmpty()) topCandidates[0] else ""
            if (top1Cand == expectedNorm) {
                top1Matches++
            }

            // Top-3 match & MRR
            val top3Cands = topCandidates.take(BEAM_WIDTH)
            val matchRank = top3Cands.indexOfFirst { it == expectedNorm }
            if (matchRank >= 0) {
                top3Matches++
                reciprocalRankSum += 1.0 / (matchRank + 1)
            }

            // Inspect Top-1 output for Unicode validity and Latin leakage
            if (hasInvalidUnicode(top1Cand)) {
                invalidUnicodeCount++
            }
            if (hasLatinLeakage(top1Cand)) {
                latinLeakageCount++
            }
        }

        val total = devExamples.size
        val devTop1 = top1Matches.toDouble() / total
        val devTop3 = top3Matches.toDouble() / total
        val devMrrAt3 = reciprocalRankSum / total
        val evalMs = System.currentTimeMillis() - t0

        return DevEvaluationResult(
            devLoss = devLoss,
            devTop1 = devTop1,
            devTop3 = devTop3,
            devMrrAt3 = devMrrAt3,
            invalidUnicodeCount = invalidUnicodeCount,
            latinLeakageCount = latinLeakageCount,
            totalDevExamples = total,
            evaluationMs = evalMs
        )
    }

    private data class BeamHypo(
        val tokens: List<Int>,
        val logProb: Double,
        val isFinished: Boolean
    ) {
        val score: Double
            get() {
                val effectiveLen = (tokens.size - 1).coerceAtLeast(1) // exclude BOS
                return logProb / effectiveLen.toDouble()
            }
    }

    /**
     * Autoregressive beam search with beam width 3.
     * No teacher-forced target tokens may leak into this decoding.
     */
    private fun decodeAutoregressiveBeam(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager
    ): List<String> {
        val srcEncoded = CanonicalStudentTokenizer.encodeSource(latinInput, maxLen = 64)
        val srcLen = srcEncoded.length
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        var beams = listOf(
            BeamHypo(tokens = listOf(BOS_TOKEN_ID), logProb = 0.0, isFinished = false)
        )

        val maxDecodeLen = minOf(MAX_DECODE_LEN, latinInput.length + 6)
        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until maxDecodeLen) {
                if (beams.all { it.isFinished }) break

                val activeBeams = beams.filter { !it.isFinished }
                val k = activeBeams.size
                val curLen = activeBeams[0].tokens.size

                val nextCandidates = mutableListOf<BeamHypo>()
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
                    val logits = output.head() // [k, curLen, 128]
                    Array(k) { b ->
                        logits.get(b.toLong(), (curLen - 1).toLong()).toFloatArray()
                    }
                }

                for (b in 0 until k) {
                    val beam = activeBeams[b]
                    val curTokens = beam.tokens
                    val lastLogits = lastLogitsBatch[b]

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
                            BeamHypo(
                                tokens = curTokens + listOf(vocabIdx),
                                logProb = newLogProb,
                                isFinished = isFinished
                            )
                        )
                    }
                }

                beams = nextCandidates.sortedWith(
                    compareByDescending<BeamHypo> { it.score }
                        .thenByDescending { it.tokens.size }
                        .thenBy { it.tokens.joinToString(",") }
                ).take(BEAM_WIDTH)
            }
        }

        // Decode token IDs to NFC Hindi strings
        return beams.map { beam ->
            decodeTokensToString(beam.tokens)
        }
    }

    private fun decodeTokensToString(tokens: List<Int>): String {
        val targetVocab = CanonicalStudentTokenizer.targetVocab
        val sb = StringBuilder()
        // Skip BOS (tokens[0])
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

    private fun buildDevBatches(examples: List<DevExample>, batchSize: Int): List<TrainingBatch> {
        val batches = mutableListOf<TrainingBatch>()
        var idx = 0
        while (idx < examples.size) {
            val chunk = examples.subList(idx, minOf(idx + batchSize, examples.size))
            idx += batchSize

            val bSize = chunk.size
            val sIds = Array(bSize) { i ->
                CanonicalStudentTokenizer.encodeSource(chunk[i].latinToken, 64).tokenIds.toIntArray()
            }
            val tIds = Array(bSize) { i ->
                CanonicalStudentTokenizer.encodeTarget(chunk[i].expectedUnicode, 64).tokenIds.toIntArray()
            }
            val sLens = IntArray(bSize) { chunk[it].latinToken.length.coerceAtMost(62) + 2 }
            val tLens = IntArray(bSize) { chunk[it].expectedUnicode.length.coerceAtMost(62) + 2 }
            val sMasks = Array(bSize) { i ->
                CanonicalStudentTokenizer.encodeSource(chunk[i].latinToken, 64).paddingMask.map { it.toInt() != 0 }.toBooleanArray()
            }
            val tMasks = Array(bSize) { i ->
                CanonicalStudentTokenizer.encodeTarget(chunk[i].expectedUnicode, 64).paddingMask.map { it.toInt() != 0 }.toBooleanArray()
            }
            val pIds = chunk.map { "dev_${it.index}" }
            val provIds = chunk.map { "AERIS_DEV_ROMAN_HINDI" }

            batches.add(
                TrainingBatch(
                    batchSize = bSize,
                    sourceIds = sIds,
                    targetIds = tIds,
                    sourceLengths = sLens,
                    targetLengths = tLens,
                    sourcePaddingMask = sMasks,
                    targetPaddingMask = tMasks,
                    pairIds = pIds,
                    provenanceIds = provIds
                )
            )
        }
        return batches
    }

    /**
     * ASCII A-Z/a-z in a target expected to be native Hindi counts as Latin leakage.
     * Permitted punctuation, digits, and combining Devanagari marks are NOT Latin leakage.
     */
    fun hasLatinLeakage(text: String): Boolean {
        for (c in text) {
            if (c in 'a'..'z' || c in 'A'..'Z') {
                return true
            }
        }
        return false
    }

    /**
     * Checks for invalid Unicode: lone surrogates or replacement character \uFFFD.
     */
    fun hasInvalidUnicode(text: String): Boolean {
        if (text.contains('\uFFFD')) return true
        for (c in text) {
            if (c.isSurrogate()) return true
        }
        return false
    }
}
