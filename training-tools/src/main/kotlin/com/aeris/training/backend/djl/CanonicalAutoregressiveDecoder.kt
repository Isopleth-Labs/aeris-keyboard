package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.tools.storage.CanonicalStudentTokenizer
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln

/**
 * Authoritative canonical autoregressive sequence decoder for Aeris Hindi Transformer Student models.
 * 
 * Invariants:
 * 1. PAD_TOKEN_ID (0) and BOS_TOKEN_ID (1) are strictly excluded from next-token probability mass
 *    and log-softmax normalization.
 * 2. EOS_TOKEN_ID (2) is a valid sequence-terminating token.
 * 3. Candidate scoring uses length-normalized log-probability: score = logProb / max(1, tokens.size - 1).
 * 4. Candidate tie-breaking is deterministic: score DESC -> length DESC -> token IDs CSV ASC.
 * 5. Output strings are NFC normalized with reserved tokens stripped.
 */
object CanonicalAutoregressiveDecoder {

    const val PAD_TOKEN_ID = 0
    const val BOS_TOKEN_ID = 1
    const val EOS_TOKEN_ID = 2
    const val UNK_TOKEN_ID = 3
    const val VIRAMA_TOKEN_ID = 77
    const val VOCAB_SIZE = 128
    const val MAX_DECODE_LEN = 32
    const val DEFAULT_BEAM_WIDTH = 3

    data class BeamHypothesis(
        val tokens: List<Int>,
        val logProb: Double,
        val isFinished: Boolean,
        val lengthPenaltyAlpha: Double = 0.0
    ) {
        val score: Double
            get() {
                val effectiveLen = (tokens.size - 1).coerceAtLeast(1).toDouble()
                return if (lengthPenaltyAlpha == 0.0) {
                    logProb
                } else if (lengthPenaltyAlpha == 1.0) {
                    logProb / effectiveLen
                } else {
                    logProb / Math.pow(effectiveLen, lengthPenaltyAlpha)
                }
            }
    }

    /**
     * Computes log-softmax strictly over the valid generative vocabulary.
     * Tokens PAD_TOKEN_ID (0) and BOS_TOKEN_ID (1) are masked out with -Infinity.
     * If maskVirama is true, VIRAMA_TOKEN_ID (77) is also masked out.
     */
    fun computeMaskedLogSoftmax(logits: FloatArray, maskVirama: Boolean = false): DoubleArray {
        require(logits.size >= VOCAB_SIZE) {
            "Expected at least $VOCAB_SIZE logits, got ${logits.size}"
        }

        var maxLogit = Float.NEGATIVE_INFINITY
        for (v in 0 until VOCAB_SIZE) {
            if (v == PAD_TOKEN_ID || v == BOS_TOKEN_ID) continue
            if (maskVirama && v == VIRAMA_TOKEN_ID) continue
            if (logits[v] > maxLogit) {
                maxLogit = logits[v]
            }
        }

        var sumExp = 0.0
        for (v in 0 until VOCAB_SIZE) {
            if (v == PAD_TOKEN_ID || v == BOS_TOKEN_ID) continue
            if (maskVirama && v == VIRAMA_TOKEN_ID) continue
            sumExp += exp((logits[v] - maxLogit).toDouble())
        }
        val logSumExp = ln(sumExp)

        val logProbs = DoubleArray(VOCAB_SIZE) { Double.NEGATIVE_INFINITY }
        for (v in 0 until VOCAB_SIZE) {
            if (v == PAD_TOKEN_ID || v == BOS_TOKEN_ID) continue
            if (maskVirama && v == VIRAMA_TOKEN_ID) continue
            logProbs[v] = (logits[v] - maxLogit).toDouble() - logSumExp
        }
        return logProbs
    }

    /**
     * Expands beam hypotheses by one decoding step given logits for all active beams.
     * Pure function: does not depend on DJL, GPU, or PyTorch runtime.
     */
    fun expandStep(
        beams: List<BeamHypothesis>,
        activeLogits: List<FloatArray>,
        beamWidth: Int = DEFAULT_BEAM_WIDTH,
        maskBosVirama: Boolean = true
    ): List<BeamHypothesis> {
        val activeBeams = beams.filter { !it.isFinished }
        require(activeBeams.size == activeLogits.size) {
            "Mismatch between active beams (${activeBeams.size}) and logits (${activeLogits.size})"
        }

        val nextCandidates = mutableListOf<BeamHypothesis>()
        // Retain finished beams without further token additions
        for (b in beams) {
            if (b.isFinished) nextCandidates.add(b)
        }

        for (b in activeBeams.indices) {
            val beam = activeBeams[b]
            val curTokens = beam.tokens
            val shouldMaskVirama = maskBosVirama && curTokens.size == 1
            val logProbs = computeMaskedLogSoftmax(activeLogits[b], maskVirama = shouldMaskVirama)

            for (vocabIdx in 0 until VOCAB_SIZE) {
                if (vocabIdx == PAD_TOKEN_ID || vocabIdx == BOS_TOKEN_ID) continue
                if (shouldMaskVirama && vocabIdx == VIRAMA_TOKEN_ID) continue

                val tokLogProb = logProbs[vocabIdx]
                val newLogProb = beam.logProb + tokLogProb
                val isFinished = (vocabIdx == EOS_TOKEN_ID)

                nextCandidates.add(
                    BeamHypothesis(
                        tokens = curTokens + listOf(vocabIdx),
                        logProb = newLogProb,
                        isFinished = isFinished,
                        lengthPenaltyAlpha = beam.lengthPenaltyAlpha
                    )
                )
            }
        }

        return nextCandidates.sortedWith(
            compareByDescending<BeamHypothesis> { it.score }
                .thenByDescending { it.tokens.size }
                .thenBy { it.tokens.joinToString(",") }
        ).take(beamWidth)
    }

    /**
     * Decodes a Latin string using autoregressive beam search with canonical masked normalization.
     */
    fun decodeBeam(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        beamWidth: Int = DEFAULT_BEAM_WIDTH,
        lengthPenaltyAlpha: Double = 0.0,
        maskBosVirama: Boolean = true
    ): List<String> {
        val srcEncoded = CanonicalStudentTokenizer.encodeSource(latinInput, maxLen = 64)
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        var beams = listOf(
            BeamHypothesis(
                tokens = listOf(BOS_TOKEN_ID),
                logProb = 0.0,
                isFinished = false,
                lengthPenaltyAlpha = lengthPenaltyAlpha
            )
        )

        val maxDecodeLen = minOf(MAX_DECODE_LEN, latinInput.length + 6)
        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until maxDecodeLen) {
                if (beams.all { it.isFinished }) break

                val activeBeams = beams.filter { !it.isFinished }
                val k = activeBeams.size
                val curLen = activeBeams[0].tokens.size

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
                        val tokList = activeBeams[b].tokens
                        for (j in 0 until curLen) {
                            tgtBatchBuffer[b * curLen + j] = tokList[j]
                        }
                    }
                    val tgtND = batchManager.create(tgtBatchBuffer, Shape(k.toLong(), curLen.toLong()))
                    val tgtMaskND = batchManager.create(BooleanArray(k * curLen) { false }, Shape(k.toLong(), curLen.toLong()))

                    val output = backend.evaluateRaw(NDList(srcND, tgtND, srcMaskND, tgtMaskND))
                    val logitsND = output.head()
                    List(k) { b ->
                        logitsND.get(b.toLong(), (curLen - 1).toLong()).toFloatArray()
                    }
                }

                beams = expandStep(beams, lastLogitsBatch, beamWidth, maskBosVirama)
            }
        }

        return beams.map { beam ->
            decodeTokensToString(beam.tokens)
        }
    }

    /**
     * Decodes a Latin string using greedy argmax with canonical PAD/BOS exclusion,
     * returning the raw generated token IDs (including BOS and EOS).
     *
     * Optionally resumes decoding from a given initialPrefix (default: [BOS_TOKEN_ID]).
     */
    fun decodeGreedyTokens(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        initialPrefix: List<Int> = listOf(BOS_TOKEN_ID),
        maskBosVirama: Boolean = true
    ): List<Int> {
        require(initialPrefix.isNotEmpty() && initialPrefix.first() == BOS_TOKEN_ID && initialPrefix.count { it == BOS_TOKEN_ID } == 1) {
            "Initial prefix must contain exactly one leading BOS"
        }
        val maxDecodeLen = minOf(MAX_DECODE_LEN, latinInput.length + 6)
        val maxTotalTokens = maxDecodeLen + 1
        if (initialPrefix.last() == EOS_TOKEN_ID) {
            return initialPrefix
        }
        if (initialPrefix.size >= maxTotalTokens) {
            return initialPrefix.take(maxTotalTokens)
        }

        val srcEncoded = CanonicalStudentTokenizer.encodeSource(latinInput, maxLen = 64)
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        val tokens = initialPrefix.toMutableList()
        val startStep = initialPrefix.size - 1

        baseManager.newSubManager().use { stepManager ->
            for (step in startStep until maxDecodeLen) {
                if (tokens.isNotEmpty() && tokens.last() == EOS_TOKEN_ID) break
                val curLen = tokens.size
                if (curLen >= maxTotalTokens) break

                val logitsArr = stepManager.newSubManager().use { batchManager ->
                    val srcND = batchManager.create(srcIdsArr, Shape(1L, 64L))
                    val srcMaskND = batchManager.create(srcMaskArr, Shape(1L, 64L))
                    val tgtND = batchManager.create(tokens.toIntArray(), Shape(1L, curLen.toLong()))
                    val tgtMaskND = batchManager.create(BooleanArray(curLen) { false }, Shape(1L, curLen.toLong()))

                    val output = backend.evaluateRaw(NDList(srcND, tgtND, srcMaskND, tgtMaskND))
                    val logitsND = output.head()
                    logitsND.get(0L, (curLen - 1).toLong()).toFloatArray()
                }

                var bestToken = EOS_TOKEN_ID
                var bestLogit = Float.NEGATIVE_INFINITY
                for (v in 0 until VOCAB_SIZE) {
                    if (v == PAD_TOKEN_ID || v == BOS_TOKEN_ID) continue
                    if (maskBosVirama && curLen == 1 && v == VIRAMA_TOKEN_ID) continue
                    if (logitsArr[v] > bestLogit) {
                        bestLogit = logitsArr[v]
                        bestToken = v
                    }
                }
                require(bestToken != PAD_TOKEN_ID && bestToken != BOS_TOKEN_ID) {
                    "PAD/BOS cannot be appended during continuation"
                }

                tokens.add(bestToken)
                if (bestToken == EOS_TOKEN_ID) break
            }
        }

        return tokens
    }

    /**
     * Decodes a Latin string using greedy argmax with canonical PAD/BOS exclusion.
     */
    fun decodeGreedy(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        maskBosVirama: Boolean = true
    ): String {
        return decodeTokensToString(decodeGreedyTokens(backend, latinInput, baseManager, maskBosVirama = maskBosVirama))
    }

    fun decodeTokensToString(tokens: List<Int>): String {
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

    fun getCodePoints(s: String): List<Int> {
        val cps = mutableListOf<Int>()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            cps.add(cp)
            i += Character.charCount(cp)
        }
        return cps
    }

    fun computeCodePointEditDistance(s1: String, s2: String): Int {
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
}
