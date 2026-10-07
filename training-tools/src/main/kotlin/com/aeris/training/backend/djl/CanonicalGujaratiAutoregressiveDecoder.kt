package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.tools.tokenizer.CanonicalGujaratiTokenizer
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln

/**
 * Authoritative autoregressive sequence decoder for Aeris Gujarati Transformer Student models.
 * Uses CanonicalGujaratiTokenizer targetVocab (128 tokens) and Gujarati Virama mask (U+0ACD, index 72).
 */
object CanonicalGujaratiAutoregressiveDecoder {

    const val PAD_TOKEN_ID = 0
    const val BOS_TOKEN_ID = 1
    const val EOS_TOKEN_ID = 2
    const val UNK_TOKEN_ID = 3
    val VIRAMA_TOKEN_ID = CanonicalGujaratiTokenizer.VIRAMA_TOKEN_ID // 72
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
        val srcEncoded = CanonicalGujaratiTokenizer.encodeSource(latinInput, maxLen = 64)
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

        val srcEncoded = CanonicalGujaratiTokenizer.encodeSource(latinInput, maxLen = 64)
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

    fun decodeGreedy(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        maskBosVirama: Boolean = true
    ): String {
        return decodeTokensToString(decodeGreedyTokens(backend, latinInput, baseManager, maskBosVirama = maskBosVirama))
    }

    fun decodeTokensToString(tokens: List<Int>): String {
        val targetVocab = CanonicalGujaratiTokenizer.targetVocab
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
}
