package com.aeris.runtime.transliteration

import ai.djl.Device
import ai.djl.engine.Engine
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import ai.djl.training.ParameterStore
import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.transliteration.model.DjlAerisTransformerBlock
import com.aeris.transliteration.model.TransformerConfig
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max


/**
 * Optimized FP32 Neural Inference Backend powered by DJL PyTorch Android Native.
 * Directly executes the 126 parameter tensors (~29.97 MB) of the Aeris Seq2Seq Transformer
 * on mobile CPU via LibTorch C++ native binaries.
 *
 * Invariants:
 * - KEYPRESS_DISK_IO = FALSE (all weights loaded in memory)
 * - RUNTIME_MODEL_DOWNLOAD = FALSE (local bundled AAR)
 * - ENGINE_NAME = PyTorch
 * - DEVICE = CPU
 * - MAX_RESIDENT_LANGUAGE_MODELS = 1
 */
class DjlPytorchNativeInferenceBackend(
    val descriptor: TransliterationModelDescriptor,
    val modelBytes: ByteArray,
    val executionTracker: BenchmarkExecutionTracker? = null
) : NeuralInferenceBackend, AutoCloseable {

    val engineName: String
    val engineVersion: String
    val pytorchNativeVersion: String
    val deviceName: String

    private val baseManager: NDManager
    val block: DjlAerisTransformerBlock
    private val parameterStore: ParameterStore

    @Volatile
    var lastDecoderAudit: DecoderExecutionAudit? = null
        private set

    init {
        // Assert PyTorch Engine
        val engine = Engine.getEngine("PyTorch")
        check(engine.engineName == "PyTorch") {
            "Engine must be PyTorch, got '${engine.engineName}'"
        }
        engineName = engine.engineName
        engineVersion = try {
            engine.version
        } catch (_: Throwable) {
            "0.33.0"
        }
        pytorchNativeVersion = "2.5.0"

        val device = Device.cpu()
        deviceName = device.toString()

        baseManager = NDManager.newBaseManager(device, "PyTorch")
        block = DjlAerisTransformerBlock(TransformerConfig.STUDENT_M75_BASELINE)

        // Pre-initialize shapes in accordance with DJL block loading semantics
        val maxLen = TransformerConfig.DEFAULT_MAX_LEN.toLong()
        block.initialize(
            baseManager,
            DataType.FLOAT32,
            Shape(1, maxLen),
            Shape(1, maxLen),
            Shape(1, maxLen),
            Shape(1, maxLen)
        )

        // Load parameters directly from in-memory byte buffer.
        // The .params files are full DJL Model files with a model-level header
        // (DJL@ magic, model version, model name, data type, input shapes, properties)
        // that must be skipped before block.loadParameters() which expects block-level data.
        ByteArrayInputStream(modelBytes).use { bais ->
            DataInputStream(bais).use { dis ->
                // Skip model-level header: DJL@ magic (4 bytes)
                val magic = ByteArray(4)
                dis.readFully(magic)
                check(String(magic, Charsets.US_ASCII) == "DJL@") { "Invalid DJL magic header" }

                // Skip model version (int), model name (UTF), data type (UTF)
                dis.readInt()   // modelVersion
                dis.readUTF()   // modelName
                dis.readUTF()   // dataType

                // Skip input data shapes
                val inputDataSize = dis.readInt()
                for (i in 0 until inputDataSize) {
                    dis.readUTF()  // input name
                    val shapeLen = dis.readInt()
                    dis.skipBytes(shapeLen * 8)  // shape dimensions (long each)
                    val layoutLen = dis.readInt()
                    dis.skipBytes(layoutLen * 2)  // layout chars
                }

                // Skip properties
                val propSize = dis.readInt()
                for (i in 0 until propSize) {
                    dis.readUTF()  // key
                    dis.readUTF()  // value
                }

                // Stream is now positioned at block-level data
                block.loadParameters(baseManager, dis)
            }
        }

        parameterStore = ParameterStore(baseManager, false)

        // Hard Gate verification of destination parameters
        check(block.parameters.size() == 126) {
            "Expected 126 tensors, got ${block.parameters.size()}"
        }
        val trainableParams = block.countTrainableParameters()
        check(trainableParams == 7487616L) {
            "Expected 7487616 parameters, got $trainableParams"
        }
    }

    override fun inferCandidates(
        language: TransliterationLanguage,
        rawLatin: String,
        topK: Int,
        precedingWords: List<String>
    ): List<NeuralCandidate> {
        val clean = rawLatin.trim().lowercase()
        if (clean.isEmpty()) return emptyList()

        val srcTokens = descriptor.sourceTokenizer.encode(clean).toList()
        if (srcTokens.size <= 2) return emptyList()

        val beamWidth = if (topK <= 1) 1 else descriptor.decoderPolicy.beamWidth
        val maxSteps = descriptor.decoderPolicy.maxDecodeLen

        val candidateSequences: List<List<Int>> = if (beamWidth <= 1) {
            listOf(greedyDecode(srcTokens, maxSteps))
        } else {
            beamDecode(srcTokens, beamWidth, maxSteps)
        }

        val candidates = candidateSequences.mapIndexed { idx, tokSeq ->
            val decoded = descriptor.targetTokenizer.decode(tokSeq)
            val candText = if (decoded.isNotEmpty()) decoded else clean
            NeuralCandidate(candText, 200 - idx * 20)
        }

        for (c in candidates) {
            executionTracker?.recordOutputCandidate(c.text, c.confidenceScore)
        }

        return candidates.take(topK)
    }

    /**
     * Extracts encoder output checksum for numerical parity verification against desktop canonical authority.
     */
    fun getEncoderOutputChecksum(srcTokens: List<Int>): Long {
        return baseManager.newSubManager().use { traceManager ->
            val srcIds = IntArray(64) { 0 }
            val srcMask = BooleanArray(64) { true }
            val len = minOf(srcTokens.size, 64)
            for (i in 0 until len) {
                srcIds[i] = srcTokens[i]
                srcMask[i] = false
            }
            val srcND = traceManager.create(srcIds, Shape(1L, 64L))
            val srcMaskND = traceManager.create(srcMask, Shape(1L, 64L))
            val encOut = block.encode(parameterStore, srcND, srcMaskND, false)
            val floats = encOut.toFloatArray()
            val md = MessageDigest.getInstance("SHA-256")
            val bb = ByteBuffer.allocate(floats.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (f in floats) bb.putFloat(f)
            val hash = md.digest(bb.array())
            ByteBuffer.wrap(hash).order(ByteOrder.LITTLE_ENDIAN).long
        }
    }

    /**
     * Computes step logits for numerical parity comparison against desktop canonical authority.
     */
    fun getStepLogits(srcTokens: List<Int>, tgtTokens: List<Int>): FloatArray {
        return baseManager.newSubManager().use { traceManager ->
            val srcIds = IntArray(64) { 0 }
            val srcMask = BooleanArray(64) { true }
            val len = minOf(srcTokens.size, 64)
            for (i in 0 until len) {
                srcIds[i] = srcTokens[i]
                srcMask[i] = false
            }
            val tLen = tgtTokens.size
            val srcArr = traceManager.create(srcIds, Shape(1L, 64L))
            val srcMaskArr = traceManager.create(srcMask, Shape(1L, 64L))
            val tgtArr = traceManager.create(tgtTokens.toIntArray(), Shape(1L, tLen.toLong()))
            val tgtMaskArr = traceManager.create(BooleanArray(tLen) { false }, Shape(1L, tLen.toLong()))

            val inputs = NDList(srcArr, tgtArr, srcMaskArr, tgtMaskArr)
            val outputs = block.forward(parameterStore, inputs, false)
            val stepLogitsND = outputs[0].get("0, ${tLen - 1}")
            stepLogitsND.toFloatArray()
        }
    }

    /**
     * Executes real greedy autoregressive decoding via native PyTorch forward passes following canonical rules.
     */
    fun greedyDecode(srcTokens: List<Int>, maxSteps: Int = 16): List<Int> {
        val tokens = ArrayList<Int>(maxSteps + 2)
        tokens.add(BOS_TOKEN)

        var forwardCount = 0
        val activeBeamsList = ArrayList<Int>()
        val batchShapesList = ArrayList<String>()

        val srcIds = IntArray(64) { 0 }
        val srcMask = BooleanArray(64) { true }
        val len = minOf(srcTokens.size, 64)
        for (i in 0 until len) {
            srcIds[i] = srcTokens[i]
            srcMask[i] = false
        }
        val viramaTokenId = descriptor.resolvedViramaTokenId
        val maskVirama = descriptor.decoderPolicy.maskBosVirama

        baseManager.newSubManager().use { wordManager ->
            val srcArr = wordManager.create(srcIds, Shape(1L, 64L))
            val srcMaskArr = wordManager.create(srcMask, Shape(1L, 64L))

            for (step in 0 until maxSteps) {
                activeBeamsList.add(1)
                batchShapesList.add("[1, 64], [1, ${tokens.size}]")

                val logits = wordManager.newSubManager().use { stepManager ->
                    executionTracker?.recordRealForwardPass()
                    executionTracker?.recordDecoderStep()
                    forwardCount++

                    val tLen = tokens.size
                    val tgtArr = stepManager.create(tokens.toIntArray(), Shape(1L, tLen.toLong()))
                    val tgtMaskArr = stepManager.create(BooleanArray(tLen) { false }, Shape(1L, tLen.toLong()))

                    val inputs = NDList(srcArr, tgtArr, srcMaskArr, tgtMaskArr)
                    val outputs = block.forward(parameterStore, inputs, false)
                    val stepLogitsND = outputs[0].get("0, ${tLen - 1}") // [128]
                    stepLogitsND.toFloatArray()
                }

                logits[PAD_TOKEN] = Float.NEGATIVE_INFINITY
                logits[BOS_TOKEN] = Float.NEGATIVE_INFINITY
                val shouldMaskVirama = maskVirama && (tokens.size == 1)
                if (shouldMaskVirama) {
                    logits[viramaTokenId] = Float.NEGATIVE_INFINITY
                }

                var bestTok = 2
                var bestLogit = Float.NEGATIVE_INFINITY
                for (v in 0 until TGT_VOCAB) {
                    if (v == PAD_TOKEN || v == BOS_TOKEN) continue
                    if (shouldMaskVirama && v == viramaTokenId) continue
                    if (logits[v] > bestLogit) {
                        bestLogit = logits[v]
                        bestTok = v
                    }
                }
                tokens.add(bestTok)
                if (bestTok == EOS_TOKEN) break
            }
        }

        lastDecoderAudit = DecoderExecutionAudit(
            forwardInvocationCountPerWord = forwardCount,
            decoderStepsPerWord = tokens.size - 1,
            activeBeamsPerStep = activeBeamsList,
            batchedBeamForward = false,
            beamExpansionCount = 0,
            distinctFinalBeamHypotheses = 1,
            batchShapesPerStep = batchShapesList
        )

        return tokens
    }

    /**
     * Executes real Beam-3 autoregressive decoding, batching active beams into a single forward pass
     * following canonical decoding rules (alpha=0.0, BOS virama mask at step 0, exact tie-breaker).
     */
    fun beamDecode(srcTokens: List<Int>, beamWidth: Int = 3, maxSteps: Int = 16): List<List<Int>> {
        data class BeamHypothesis(
            val tokens: List<Int>,
            val logProb: Double,
            val finished: Boolean,
            val lengthPenaltyAlpha: Double = 0.0
        ) {
            val score: Double
                get() = if (lengthPenaltyAlpha == 0.0) {
                    logProb
                } else if (lengthPenaltyAlpha == 1.0) {
                    logProb / (tokens.size - 1).coerceAtLeast(1).toDouble()
                } else {
                    logProb / Math.pow((tokens.size - 1).coerceAtLeast(1).toDouble(), lengthPenaltyAlpha)
                }
        }

        val alpha = descriptor.decoderPolicy.lengthPenaltyAlpha
        val viramaTokenId = descriptor.resolvedViramaTokenId
        val maskVirama = descriptor.decoderPolicy.maskBosVirama

        val srcIds = IntArray(64) { 0 }
        val srcMask = BooleanArray(64) { true }
        val len = minOf(srcTokens.size, 64)
        for (i in 0 until len) {
            srcIds[i] = srcTokens[i]
            srcMask[i] = false
        }

        var beams = listOf(BeamHypothesis(listOf(BOS_TOKEN), 0.0, false, alpha))

        var forwardCount = 0
        var totalExpansions = 0
        val activeBeamsList = ArrayList<Int>()
        val batchShapesList = ArrayList<String>()

        baseManager.newSubManager().use { wordManager ->
            for (step in 0 until maxSteps) {
                if (beams.all { it.finished }) break

                val activeBeams = beams.filter { !it.finished }
                val numActive = activeBeams.size
                val curLen = activeBeams[0].tokens.size
                activeBeamsList.add(numActive)
                batchShapesList.add("[$numActive, 64], [$numActive, $curLen]")

                // Batch active beams together into a single PyTorch forward pass
                val batchedLogits: List<FloatArray> = wordManager.newSubManager().use { stepManager ->
                    executionTracker?.recordRealForwardPass()
                    executionTracker?.recordDecoderStep()
                    forwardCount++

                    val flatSrc = IntArray(numActive * 64)
                    val flatSrcMask = BooleanArray(numActive * 64)
                    for (b in 0 until numActive) {
                        System.arraycopy(srcIds, 0, flatSrc, b * 64, 64)
                        System.arraycopy(srcMask, 0, flatSrcMask, b * 64, 64)
                    }

                    val flatTgt = IntArray(numActive * curLen)
                    for (b in 0 until numActive) {
                        val tokList = activeBeams[b].tokens
                        for (i in 0 until curLen) flatTgt[b * curLen + i] = tokList[i]
                    }

                    val srcArr = stepManager.create(flatSrc, Shape(numActive.toLong(), 64L))
                    val srcMaskArr = stepManager.create(flatSrcMask, Shape(numActive.toLong(), 64L))
                    val tgtArr = stepManager.create(flatTgt, Shape(numActive.toLong(), curLen.toLong()))
                    val tgtMaskArr = stepManager.create(BooleanArray(numActive * curLen) { false }, Shape(numActive.toLong(), curLen.toLong()))

                    val inputs = NDList(srcArr, tgtArr, srcMaskArr, tgtMaskArr)
                    val outputs = block.forward(parameterStore, inputs, false)
                    val logitsND = outputs[0] // [numActive, curLen, 128]

                    List(numActive) { b ->
                        val beamLogitND = logitsND.get(b.toLong(), (curLen - 1).toLong())
                        beamLogitND.toFloatArray()
                    }
                }

                val nextCandidates = ArrayList<BeamHypothesis>()
                for (b in beams) {
                    if (b.finished) nextCandidates.add(b)
                }

                for (b in activeBeams.indices) {
                    val current = activeBeams[b]
                    val shouldMaskVirama = maskVirama && (current.tokens.size == 1)
                    val logProbs = computeMaskedLogSoftmax(batchedLogits[b], shouldMaskVirama, viramaTokenId)
                    executionTracker?.recordBeamExpansion()
                    totalExpansions++

                    for (v in 0 until TGT_VOCAB) {
                        if (v == PAD_TOKEN || v == BOS_TOKEN) continue
                        if (shouldMaskVirama && v == viramaTokenId) continue
                        val nextTokens = current.tokens + v
                        val isFinished = (v == EOS_TOKEN)
                        nextCandidates.add(BeamHypothesis(nextTokens, current.logProb + logProbs[v], isFinished, alpha))
                    }
                }

                beams = nextCandidates.sortedWith(
                    compareByDescending<BeamHypothesis> { it.score }
                        .thenByDescending { it.tokens.size }
                        .thenBy { it.tokens.joinToString(",") }
                ).take(beamWidth)
            }
        }

        val finalTop = beams.map { it.tokens }

        lastDecoderAudit = DecoderExecutionAudit(
            forwardInvocationCountPerWord = forwardCount,
            decoderStepsPerWord = activeBeamsList.size,
            activeBeamsPerStep = activeBeamsList,
            batchedBeamForward = true,
            beamExpansionCount = totalExpansions,
            distinctFinalBeamHypotheses = finalTop.distinct().size,
            batchShapesPerStep = batchShapesList
        )

        return finalTop
    }

    /**
     * Computes deterministic checksum across all loaded native parameters.
     */
    fun computeParameterChecksum(): Long {
        val md = MessageDigest.getInstance("SHA-256")
        // Must iterate in sorted name order to match baseline Fp32NeuralTransformerEvaluator.computeChecksum()
        val sortedParams = block.parameters.toList().sortedBy { it.key }
        for (pair in sortedParams) {
            val name = pair.key
            val param = pair.value
            val arr = param.getArray()
            val floats = arr.toFloatArray()
            md.update(name.toByteArray(Charsets.UTF_8))
            val bb = ByteBuffer.allocate(floats.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (f in floats) bb.putFloat(f)
            md.update(bb.array())
        }
        val hash = md.digest()
        return ByteBuffer.wrap(hash).order(ByteOrder.LITTLE_ENDIAN).long
    }

    override fun close() {
        baseManager.close()
    }

    private fun computeMaskedLogSoftmax(logits: FloatArray, maskVirama: Boolean, viramaTokenId: Int): DoubleArray {
        var maxL = Float.NEGATIVE_INFINITY
        for (i in 2 until TGT_VOCAB) {
            if (maskVirama && i == viramaTokenId) continue
            if (logits[i] > maxL) maxL = logits[i]
        }
        var sumExp = 0.0
        for (i in 2 until TGT_VOCAB) {
            if (maskVirama && i == viramaTokenId) continue
            sumExp += exp((logits[i] - maxL).toDouble())
        }
        val lse = ln(sumExp)
        val out = DoubleArray(TGT_VOCAB) { Double.NEGATIVE_INFINITY }
        for (i in 2 until TGT_VOCAB) {
            if (maskVirama && i == viramaTokenId) continue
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

    companion object {
        const val D_MODEL = 256
        const val TGT_VOCAB = 128
        const val PAD_TOKEN = 0
        const val BOS_TOKEN = 1
        const val EOS_TOKEN = 2
    }
}
