package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.tools.tokenizer.CanonicalPunjabiTokenizer
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln

/**
 * Authoritative autoregressive sequence decoder for Aeris Punjabi/Gurmukhi Transformer Student models.
 * Uses CanonicalPunjabiTokenizer targetVocab (128 tokens) and Gurmukhi Virama mask (U+0A4D).
 */
object CanonicalPunjabiAutoregressiveDecoder {

    const val PAD_TOKEN_ID = 0
    const val BOS_TOKEN_ID = 1
    const val EOS_TOKEN_ID = 2
    const val UNK_TOKEN_ID = 3
    val VIRAMA_TOKEN_ID = CanonicalPunjabiTokenizer.VIRAMA_TOKEN_ID // 59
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

        val allCandidates = mutableListOf<BeamHypothesis>()
        for (beam in beams) {
            if (beam.isFinished) {
                allCandidates.add(beam)
            }
        }

        for (bIdx in activeBeams.indices) {
            val beam = activeBeams[bIdx]
            val logits = activeLogits[bIdx]
            val isStep0 = (beam.tokens.size == 1) // Only [BOS]
            val maskVirama = maskBosVirama && isStep0

            val logProbs = computeMaskedLogSoftmax(logits, maskVirama = maskVirama)

            for (v in 0 until VOCAB_SIZE) {
                if (v == PAD_TOKEN_ID || v == BOS_TOKEN_ID) continue
                if (maskVirama && v == VIRAMA_TOKEN_ID) continue

                val lp = logProbs[v]
                if (lp.isInfinite() && lp < 0) continue

                val newTokens = beam.tokens + listOf(v)
                val newLogProb = beam.logProb + lp
                val isFinished = (v == EOS_TOKEN_ID)

                allCandidates.add(
                    BeamHypothesis(
                        tokens = newTokens,
                        logProb = newLogProb,
                        isFinished = isFinished,
                        lengthPenaltyAlpha = beam.lengthPenaltyAlpha
                    )
                )
            }
        }

        val sorted = allCandidates.sortedWith(
            compareByDescending<BeamHypothesis> { it.score }
                .thenByDescending { it.tokens.size }
                .thenBy { it.tokens.joinToString(",") }
        )

        return sorted.take(beamWidth)
    }

    fun decodeBeam(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        beamWidth: Int = DEFAULT_BEAM_WIDTH,
        lengthPenaltyAlpha: Double = 0.0,
        maskBosVirama: Boolean = true
    ): List<String> {
        val maxDecodeLen = minOf(MAX_DECODE_LEN, latinInput.length + 6)
        val srcEncoded = CanonicalPunjabiTokenizer.encodeSource(latinInput, maxLen = 64)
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

        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until maxDecodeLen) {
                val activeBeams = beams.filter { !it.isFinished }
                if (activeBeams.isEmpty()) break

                val numActive = activeBeams.size
                val curLens = activeBeams.map { it.tokens.size }
                val maxCurLen = curLens.maxOrNull() ?: 1

                val tgtBuf = IntArray(numActive * maxCurLen)
                val tgtMaskBuf = BooleanArray(numActive * maxCurLen) { true }

                for (b in 0 until numActive) {
                    val tokList = activeBeams[b].tokens
                    val rowStart = b * maxCurLen
                    for (t in tokList.indices) {
                        tgtBuf[rowStart + t] = tokList[t]
                        tgtMaskBuf[rowStart + t] = false
                    }
                }

                val lastLogitsBatch = stepManager.newSubManager().use { batchManager ->
                    val srcND = batchManager.create(srcIdsArr, Shape(1L, 64L)).repeat(0, numActive.toLong())
                    val srcMaskND = batchManager.create(srcMaskArr, Shape(1L, 64L)).repeat(0, numActive.toLong())
                    val tgtND = batchManager.create(tgtBuf, Shape(numActive.toLong(), maxCurLen.toLong()))
                    val tgtMaskND = batchManager.create(tgtMaskBuf, Shape(numActive.toLong(), maxCurLen.toLong()))

                    val output = backend.evaluateRaw(NDList(srcND, tgtND, srcMaskND, tgtMaskND))
                    val logitsND = output.head()

                    (0 until numActive).map { b ->
                        val beamLen = activeBeams[b].tokens.size
                        logitsND.get(b.toLong(), (beamLen - 1).toLong()).toFloatArray()
                    }
                }

                beams = expandStep(beams, lastLogitsBatch, beamWidth, maskBosVirama)
            }
        }

        return beams.map { beam ->
            decodeTokensToString(beam.tokens)
        }
    }

    fun decodeGreedyTokens(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        maskBosVirama: Boolean = true
    ): List<Int> {
        val maxDecodeLen = minOf(MAX_DECODE_LEN, latinInput.length + 6)
        val srcEncoded = CanonicalPunjabiTokenizer.encodeSource(latinInput, maxLen = 64)
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        val generatedTokens = mutableListOf(BOS_TOKEN_ID)

        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until maxDecodeLen) {
                val curLen = generatedTokens.size
                val tgtBuf = generatedTokens.toIntArray()
                val tgtMaskBuf = BooleanArray(curLen) { false }

                val nextToken = stepManager.newSubManager().use { tokenManager ->
                    val srcND = tokenManager.create(srcIdsArr, Shape(1L, 64L))
                    val srcMaskND = tokenManager.create(srcMaskArr, Shape(1L, 64L))
                    val tgtND = tokenManager.create(tgtBuf, Shape(1L, curLen.toLong()))
                    val tgtMaskND = tokenManager.create(tgtMaskBuf, Shape(1L, curLen.toLong()))

                    val output = backend.evaluateRaw(NDList(srcND, tgtND, srcMaskND, tgtMaskND))
                    val logits = output.head().get(0L, (curLen - 1).toLong()).toFloatArray()

                    val isStep0 = (step == 0)
                    val maskVirama = maskBosVirama && isStep0

                    var bestTok = -1
                    var bestScore = Float.NEGATIVE_INFINITY
                    for (v in 0 until VOCAB_SIZE) {
                        if (v == PAD_TOKEN_ID || v == BOS_TOKEN_ID) continue
                        if (maskVirama && v == VIRAMA_TOKEN_ID) continue
                        if (logits[v] > bestScore) {
                            bestScore = logits[v]
                            bestTok = v
                        }
                    }
                    bestTok
                }

                if (nextToken == -1 || nextToken == EOS_TOKEN_ID) {
                    break
                }
                generatedTokens.add(nextToken)
            }
        }

        return generatedTokens
    }

    fun decodeGreedy(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        maskBosVirama: Boolean = true
    ): String {
        val tokenIds = decodeGreedyTokens(backend, latinInput, baseManager, maskBosVirama)
        return decodeTokensToString(tokenIds)
    }

    fun decodeTokensToString(tokens: List<Int>): String {
        val targetVocab = CanonicalPunjabiTokenizer.targetVocab
        val sb = StringBuilder()
        for (tokId in tokens) {
            if (tokId == BOS_TOKEN_ID) continue
            if (tokId == EOS_TOKEN_ID || tokId == PAD_TOKEN_ID) break
            if (tokId in targetVocab.indices) {
                val tokStr = targetVocab[tokId]
                if (!tokStr.startsWith("<") && !tokStr.startsWith("[")) {
                    sb.append(tokStr)
                }
            }
        }
        return Normalizer.normalize(sb.toString(), Normalizer.Form.NFC)
    }
}
