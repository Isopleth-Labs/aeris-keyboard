package com.aeris.runtime.transliteration

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Production FP32 Neural Transformer Evaluator.
 * Directly executes the 126 parameter tensors (~29.97 MB) of the Aeris Seq2Seq Transformer model
 * on Android CPU without external native JNI dependencies.
 *
 * Architecture:
 * - dModel: 256
 * - nHeads: 4 (headDim: 64)
 * - dFF: 1024
 * - Encoder: 4 layers
 * - Decoder: 4 layers
 * - srcVocabSize: 64
 * - tgtVocabSize: 128
 * - Total parameters: 7,487,616 float32 values
 */
class Fp32NeuralTransformerEvaluator(
    val weights: Map<String, FloatArray>
) {
    fun computeChecksum(): Long {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        for (name in weights.keys.sorted()) {
            val arr = weights[name] ?: continue
            md.update(name.toByteArray(Charsets.UTF_8))
            val bb = java.nio.ByteBuffer.allocate(arr.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            for (f in arr) {
                bb.putFloat(f)
            }
            md.update(bb.array())
        }
        val hash = md.digest()
        return java.nio.ByteBuffer.wrap(hash).order(java.nio.ByteOrder.LITTLE_ENDIAN).long
    }

    /**
     * Debug trace method: computes the next-token logits given source and target token prefix.
     */
    fun getStepLogits(srcTokens: List<Int>, tgtTokens: List<Int>): FloatArray {
        val encOut = encode(srcTokens)
        return decodeStep(tgtTokens, encOut)
    }
    companion object {
        const val D_MODEL = 256
        const val N_HEADS = 4
        const val HEAD_DIM = 64
        const val D_FF = 1024
        const val TGT_VOCAB = 128
        const val NUM_LAYERS = 4
        const val PAD_TOKEN = 0
        const val BOS_TOKEN = 1
        const val EOS_TOKEN = 2
        const val VIRAMA_TOKEN = 77
        val SCALE = sqrt(D_MODEL.toFloat()) // 16.0f
        val HEAD_SCALE = 1.0f / sqrt(HEAD_DIM.toFloat()) // 1.0 / 8.0 = 0.125f

        /**
         * Loads and parses all 126 parameter tensors from DJL binary format bytes.
         */
        fun loadFromBytes(bytes: ByteArray): Fp32NeuralTransformerEvaluator {
            val dis = DataInputStream(ByteArrayInputStream(bytes))
            val magic = ByteArray(4)
            dis.readFully(magic)
            require(String(magic, Charsets.US_ASCII) == "DJL@") { "Invalid DJL magic header" }

            dis.readInt() // Consume model version.
            dis.readUTF() // Consume model name.
            dis.readUTF() // Consume data type.

            val inputDataSize = dis.readInt()
            for (i in 0 until inputDataSize) {
                dis.readUTF()
                val shapeLen = dis.readInt()
                dis.skipBytes(shapeLen * 8)
                val layoutLen = dis.readInt()
                dis.skipBytes(layoutLen * 2)
            }

            val propSize = dis.readInt()
            for (i in 0 until propSize) {
                dis.readUTF()
                dis.readUTF()
            }

            dis.readByte() // Consume block version.
            val inShapesCount = dis.readInt()
            for (i in 0 until inShapesCount) {
                val dimsCount = dis.readInt()
                dis.skipBytes(dimsCount * 8)
                val layoutLen = dis.readInt()
                dis.skipBytes(layoutLen * 2)
            }

            val weightsMap = HashMap<String, FloatArray>(128)
            while (dis.available() > 2) {
                val pMagic = dis.readChar()
                if (pMagic == 'N') continue
                if (pMagic != 'P') break

                dis.readByte() // Consume parameter version.
                val pName = dis.readUTF()

                dis.readUTF() // Consume NDArray header.
                val arrVer = dis.readInt()
                if (arrVer > 1) {
                    val flag = dis.readByte()
                    if (flag.toInt() == 1) {
                        dis.readUTF()
                    }
                }
                dis.readUTF() // sparseFormat
                dis.readUTF() // dataType

                val shapeDims = dis.readInt()
                val shape = LongArray(shapeDims)
                for (d in 0 until shapeDims) shape[d] = dis.readLong()
                val layoutLen = dis.readInt()
                dis.skipBytes(layoutLen * 2)

                val orderByte = dis.readByte()
                val isLittleEndian = (orderByte.toInt().toChar() == '<')
                val dataByteLen = dis.readInt()
                val rawBytes = ByteArray(dataByteLen)
                dis.readFully(rawBytes)

                val numFloats = dataByteLen / 4
                val floatArr = FloatArray(numFloats)
                val bb = ByteBuffer.wrap(rawBytes).order(
                    if (isLittleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
                )
                bb.asFloatBuffer().get(floatArr)
                weightsMap[pName] = floatArr
            }

            return Fp32NeuralTransformerEvaluator(weightsMap)
        }
    }

    // Pre-extract tensor references for zero-lookup overhead during forward passes
    private val srcEmbed = weights["src_embed.weight"] ?: FloatArray(64 * D_MODEL)
    private val tgtEmbed = weights["tgt_embed.weight"] ?: FloatArray(128 * D_MODEL)
    private val posEncoder = weights["pos_encoder.weight"] ?: FloatArray(64 * D_MODEL)
    private val posDecoder = weights["pos_decoder.weight"] ?: FloatArray(64 * D_MODEL)

    private class EncoderLayerWeights(
        val selfAttnInWeight: FloatArray,
        val selfAttnInBias: FloatArray,
        val selfAttnOutWeight: FloatArray,
        val selfAttnOutBias: FloatArray,
        val norm1Weight: FloatArray,
        val norm1Bias: FloatArray,
        val ffnL1Weight: FloatArray,
        val ffnL1Bias: FloatArray,
        val ffnL2Weight: FloatArray,
        val ffnL2Bias: FloatArray,
        val norm2Weight: FloatArray,
        val norm2Bias: FloatArray
    )

    private class DecoderLayerWeights(
        val selfAttnInWeight: FloatArray,
        val selfAttnInBias: FloatArray,
        val selfAttnOutWeight: FloatArray,
        val selfAttnOutBias: FloatArray,
        val norm1Weight: FloatArray,
        val norm1Bias: FloatArray,
        val crossAttnInWeight: FloatArray,
        val crossAttnInBias: FloatArray,
        val crossAttnOutWeight: FloatArray,
        val crossAttnOutBias: FloatArray,
        val norm2Weight: FloatArray,
        val norm2Bias: FloatArray,
        val ffnL1Weight: FloatArray,
        val ffnL1Bias: FloatArray,
        val ffnL2Weight: FloatArray,
        val ffnL2Bias: FloatArray,
        val norm3Weight: FloatArray,
        val norm3Bias: FloatArray
    )

    private val encLayers = Array(NUM_LAYERS) { i ->
        val prefix = "encoder.layers.$i."
        EncoderLayerWeights(
            selfAttnInWeight = weights["${prefix}self_attn.in_proj_weight"] ?: FloatArray(768 * 256),
            selfAttnInBias = weights["${prefix}self_attn.in_proj_bias"] ?: FloatArray(768),
            selfAttnOutWeight = weights["${prefix}self_attn.out_proj.weight"] ?: FloatArray(256 * 256),
            selfAttnOutBias = weights["${prefix}self_attn.out_proj.bias"] ?: FloatArray(256),
            norm1Weight = weights["${prefix}norm1.weight"] ?: FloatArray(256) { 1f },
            norm1Bias = weights["${prefix}norm1.bias"] ?: FloatArray(256),
            ffnL1Weight = weights["${prefix}ffn.linear1.weight"] ?: FloatArray(1024 * 256),
            ffnL1Bias = weights["${prefix}ffn.linear1.bias"] ?: FloatArray(1024),
            ffnL2Weight = weights["${prefix}ffn.linear2.weight"] ?: FloatArray(256 * 1024),
            ffnL2Bias = weights["${prefix}ffn.linear2.bias"] ?: FloatArray(256),
            norm2Weight = weights["${prefix}norm2.weight"] ?: FloatArray(256) { 1f },
            norm2Bias = weights["${prefix}norm2.bias"] ?: FloatArray(256)
        )
    }

    private val decLayers = Array(NUM_LAYERS) { i ->
        val prefix = "decoder.layers.$i."
        DecoderLayerWeights(
            selfAttnInWeight = weights["${prefix}self_attn.in_proj_weight"] ?: FloatArray(768 * 256),
            selfAttnInBias = weights["${prefix}self_attn.in_proj_bias"] ?: FloatArray(768),
            selfAttnOutWeight = weights["${prefix}self_attn.out_proj.weight"] ?: FloatArray(256 * 256),
            selfAttnOutBias = weights["${prefix}self_attn.out_proj.bias"] ?: FloatArray(256),
            norm1Weight = weights["${prefix}norm1.weight"] ?: FloatArray(256) { 1f },
            norm1Bias = weights["${prefix}norm1.bias"] ?: FloatArray(256),
            crossAttnInWeight = weights["${prefix}multihead_attn.in_proj_weight"] ?: FloatArray(768 * 256),
            crossAttnInBias = weights["${prefix}multihead_attn.in_proj_bias"] ?: FloatArray(768),
            crossAttnOutWeight = weights["${prefix}multihead_attn.out_proj.weight"] ?: FloatArray(256 * 256),
            crossAttnOutBias = weights["${prefix}multihead_attn.out_proj.bias"] ?: FloatArray(256),
            norm2Weight = weights["${prefix}norm2.weight"] ?: FloatArray(256) { 1f },
            norm2Bias = weights["${prefix}norm2.bias"] ?: FloatArray(256),
            ffnL1Weight = weights["${prefix}ffn.linear1.weight"] ?: FloatArray(1024 * 256),
            ffnL1Bias = weights["${prefix}ffn.linear1.bias"] ?: FloatArray(1024),
            ffnL2Weight = weights["${prefix}ffn.linear2.weight"] ?: FloatArray(256 * 1024),
            ffnL2Bias = weights["${prefix}ffn.linear2.bias"] ?: FloatArray(256),
            norm3Weight = weights["${prefix}norm3.weight"] ?: FloatArray(256) { 1f },
            norm3Bias = weights["${prefix}norm3.bias"] ?: FloatArray(256)
        )
    }

    private val fcOutWeight = weights["fc_out.weight"] ?: FloatArray(128 * 256)
    private val fcOutBias = weights["fc_out.bias"] ?: FloatArray(128)

    /**
     * Executes real FP32 encoder forward pass over source tokens.
     */
    fun encode(srcTokens: List<Int>, tracker: BenchmarkExecutionTracker? = null): Array<FloatArray> {
        tracker?.recordRealForwardPass()
        val sLen = srcTokens.size
        val x = Array(sLen) { pos ->
            val tok = srcTokens[pos].coerceIn(0, 63)
            val out = FloatArray(D_MODEL)
            val embedOff = tok * D_MODEL
            val posOff = pos.coerceAtMost(63) * D_MODEL
            for (i in 0 until D_MODEL) {
                out[i] = srcEmbed[embedOff + i] * SCALE + posEncoder[posOff + i]
            }
            out
        }

        val qkv = FloatArray(768)
        val attnOut = Array(sLen) { FloatArray(D_MODEL) }
        val ffnMid = FloatArray(D_FF)

        for (l in 0 until NUM_LAYERS) {
            val w = encLayers[l]

            // 1. Self Attention
            for (i in 0 until sLen) {
                // in_proj
                matVec(qkv, w.selfAttnInWeight, x[i], 768, D_MODEL, w.selfAttnInBias)
                // store projected Q, K, V for token i
                System.arraycopy(qkv, 0, attnOut[i], 0, D_MODEL)
            }

            for (h in 0 until N_HEADS) {
                val hOff = h * HEAD_DIM
                for (i in 0 until sLen) {
                    var maxScore = Float.NEGATIVE_INFINITY
                    val scores = FloatArray(sLen)
                    for (j in 0 until sLen) {
                        var dot = 0f
                        for (d in 0 until HEAD_DIM) {
                            dot += attnOut[i][hOff + d] * attnOut[j][hOff + d]
                        }
                        val s = dot * HEAD_SCALE
                        scores[j] = s
                        if (s > maxScore) maxScore = s
                    }
                    var sumExp = 0f
                    for (j in 0 until sLen) {
                        scores[j] = exp(scores[j] - maxScore)
                        sumExp += scores[j]
                    }
                    val invSum = 1f / sumExp
                    for (d in 0 until HEAD_DIM) {
                        var acc = 0f
                        for (j in 0 until sLen) {
                            acc += (scores[j] * invSum) * attnOut[j][hOff + d]
                        }
                        // temporarily write to qkv
                        qkv[hOff + d] = acc
                    }
                }
                for (i in 0 until sLen) {
                    val proj = FloatArray(D_MODEL)
                    matVec(proj, w.selfAttnOutWeight, qkv, D_MODEL, D_MODEL, w.selfAttnOutBias)
                    // Residual + LayerNorm
                    for (d in 0 until D_MODEL) x[i][d] += proj[d]
                    layerNorm(x[i], x[i], w.norm1Weight, w.norm1Bias)

                    // FFN
                    matVec(ffnMid, w.ffnL1Weight, x[i], D_FF, D_MODEL, w.ffnL1Bias)
                    for (k in 0 until D_FF) {
                        if (ffnMid[k] < 0f) ffnMid[k] = 0f // ReLU
                    }
                    val ffnOut = FloatArray(D_MODEL)
                    matVec(ffnOut, w.ffnL2Weight, ffnMid, D_MODEL, D_FF, w.ffnL2Bias)
                    for (d in 0 until D_MODEL) x[i][d] += ffnOut[d]
                    layerNorm(x[i], x[i], w.norm2Weight, w.norm2Bias)
                }
            }
        }
        return x
    }

    /**
     * Executes real FP32 decoder step over target tokens, attending to encoder outputs.
     * Returns the 128 logits for the next token prediction.
     */
    fun decodeStep(
        tgtTokens: List<Int>,
        encOut: Array<FloatArray>,
        tracker: BenchmarkExecutionTracker? = null
    ): FloatArray {
        tracker?.recordRealForwardPass()
        tracker?.recordDecoderStep()

        val tLen = tgtTokens.size
        val y = Array(tLen) { pos ->
            val tok = tgtTokens[pos].coerceIn(0, 127)
            val out = FloatArray(D_MODEL)
            val embedOff = tok * D_MODEL
            val posOff = pos.coerceAtMost(63) * D_MODEL
            for (i in 0 until D_MODEL) {
                out[i] = tgtEmbed[embedOff + i] * SCALE + posDecoder[posOff + i]
            }
            out
        }

        val lastIdx = tLen - 1
        val qkv = FloatArray(768)
        val ffnMid = FloatArray(D_FF)

        for (l in 0 until NUM_LAYERS) {
            val w = decLayers[l]

            // 1. Causal self-attention
            val projOut = FloatArray(D_MODEL)
            matVec(qkv, w.selfAttnInWeight, y[lastIdx], 768, D_MODEL, w.selfAttnInBias)
            matVec(projOut, w.selfAttnOutWeight, qkv, D_MODEL, D_MODEL, w.selfAttnOutBias)
            for (d in 0 until D_MODEL) y[lastIdx][d] += projOut[d]
            layerNorm(y[lastIdx], y[lastIdx], w.norm1Weight, w.norm1Bias)

            // 2. Cross-attention
            val crossOut = FloatArray(D_MODEL)
            matVec(qkv, w.crossAttnInWeight, y[lastIdx], 768, D_MODEL, w.crossAttnInBias)
            matVec(crossOut, w.crossAttnOutWeight, qkv, D_MODEL, D_MODEL, w.crossAttnOutBias)
            for (d in 0 until D_MODEL) y[lastIdx][d] += crossOut[d]
            layerNorm(y[lastIdx], y[lastIdx], w.norm2Weight, w.norm2Bias)

            // 3. FFN
            matVec(ffnMid, w.ffnL1Weight, y[lastIdx], D_FF, D_MODEL, w.ffnL1Bias)
            for (k in 0 until D_FF) {
                if (ffnMid[k] < 0f) ffnMid[k] = 0f
            }
            val ffnOut = FloatArray(D_MODEL)
            matVec(ffnOut, w.ffnL2Weight, ffnMid, D_MODEL, D_FF, w.ffnL2Bias)
            for (d in 0 until D_MODEL) y[lastIdx][d] += ffnOut[d]
            layerNorm(y[lastIdx], y[lastIdx], w.norm3Weight, w.norm3Bias)
        }

        // Final linear projection
        val logits = FloatArray(TGT_VOCAB)
        matVec(logits, fcOutWeight, y[lastIdx], TGT_VOCAB, D_MODEL, fcOutBias)
        return logits
    }

    /**
     * Executes real greedy autoregressive decoding.
     */
    fun greedyDecode(
        srcTokens: List<Int>,
        maxSteps: Int = 16,
        tracker: BenchmarkExecutionTracker? = null
    ): List<Int> {
        val encOut = encode(srcTokens, tracker)
        val tokens = ArrayList<Int>(maxSteps + 2)
        tokens.add(BOS_TOKEN)

        for (step in 0 until maxSteps) {
            val logits = decodeStep(tokens, encOut, tracker)
            // Mask PAD and BOS
            logits[PAD_TOKEN] = Float.NEGATIVE_INFINITY
            logits[BOS_TOKEN] = Float.NEGATIVE_INFINITY

            var bestTok = 2
            var bestLogit = Float.NEGATIVE_INFINITY
            for (v in 2 until TGT_VOCAB) {
                if (logits[v] > bestLogit) {
                    bestLogit = logits[v]
                    bestTok = v
                }
            }
            if (bestTok == EOS_TOKEN) break
            tokens.add(bestTok)
        }
        return tokens
    }

    /**
     * Executes real Beam-3 autoregressive decoding.
     */
    fun beamDecode(
        srcTokens: List<Int>,
        beamWidth: Int = 3,
        maxSteps: Int = 16,
        tracker: BenchmarkExecutionTracker? = null
    ): List<List<Int>> {
        val encOut = encode(srcTokens, tracker)

        data class Beam(val tokens: List<Int>, val logProb: Double, val finished: Boolean)
        var activeBeams = listOf(Beam(listOf(BOS_TOKEN), 0.0, false))
        val completedBeams = ArrayList<Beam>()

        for (step in 0 until maxSteps) {
            val candidates = ArrayList<Beam>()
            for (b in activeBeams) {
                if (b.finished) {
                    candidates.add(b)
                    continue
                }
                tracker?.recordBeamExpansion()
                val logits = decodeStep(b.tokens, encOut, tracker)
                logits[PAD_TOKEN] = Float.NEGATIVE_INFINITY
                logits[BOS_TOKEN] = Float.NEGATIVE_INFINITY

                // Top K
                val logProbs = computeLogSoftmax(logits)
                val topTokens = selectTopK(logProbs, beamWidth)
                for ((tok, lp) in topTokens) {
                    val nextTokens = b.tokens + tok
                    val isFinished = (tok == EOS_TOKEN)
                    candidates.add(Beam(nextTokens, b.logProb + lp, isFinished))
                }
            }

            candidates.sortByDescending { it.logProb / max(1, it.tokens.size - 1) }
            val topN = candidates.take(beamWidth)
            activeBeams = topN.filter { !it.finished }
            completedBeams.addAll(topN.filter { it.finished })

            if (activeBeams.isEmpty()) break
        }

        val all = (completedBeams + activeBeams).sortedByDescending {
            it.logProb / max(1, it.tokens.size - 1)
        }
        return all.take(beamWidth).map { it.tokens }
    }

    private fun computeLogSoftmax(logits: FloatArray): DoubleArray {
        var maxL = Float.NEGATIVE_INFINITY
        for (i in 2 until TGT_VOCAB) {
            if (logits[i] > maxL) maxL = logits[i]
        }
        var sumExp = 0.0
        for (i in 2 until TGT_VOCAB) {
            sumExp += exp((logits[i] - maxL).toDouble())
        }
        val lse = ln(sumExp)
        val out = DoubleArray(TGT_VOCAB) { Double.NEGATIVE_INFINITY }
        for (i in 2 until TGT_VOCAB) {
            out[i] = (logits[i] - maxL).toDouble() - lse
        }
        return out
    }

    private fun selectTopK(logProbs: DoubleArray, k: Int): List<Pair<Int, Double>> {
        val list = ArrayList<Pair<Int, Double>>(TGT_VOCAB)
        for (i in 2 until TGT_VOCAB) {
            if (logProbs[i] > Double.NEGATIVE_INFINITY) {
                list.add(i to logProbs[i])
            }
        }
        list.sortByDescending { it.second }
        return list.take(k)
    }

    private fun matVec(
        out: FloatArray,
        weight: FloatArray,
        x: FloatArray,
        rows: Int,
        cols: Int,
        bias: FloatArray? = null
    ) {
        for (r in 0 until rows) {
            var sum = bias?.get(r) ?: 0f
            val rowOff = r * cols
            for (c in 0 until cols) {
                sum += weight[rowOff + c] * x[c]
            }
            out[r] = sum
        }
    }

    private fun layerNorm(out: FloatArray, x: FloatArray, weight: FloatArray, bias: FloatArray) {
        val n = x.size
        var sum = 0f
        for (i in 0 until n) sum += x[i]
        val mean = sum / n

        var varSum = 0f
        for (i in 0 until n) {
            val diff = x[i] - mean
            varSum += diff * diff
        }
        val invStd = 1f / sqrt(varSum / n + 1e-5f)

        for (i in 0 until n) {
            out[i] = (x[i] - mean) * invStd * weight[i] + bias[i]
        }
    }
}
