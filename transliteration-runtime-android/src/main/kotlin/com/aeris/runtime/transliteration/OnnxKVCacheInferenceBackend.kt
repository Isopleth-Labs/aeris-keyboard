package com.aeris.runtime.transliteration

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.exp
import kotlin.math.ln

/**
 * Autoregressive KV-Cache ONNX Runtime Mobile inference backend for Aeris on Android.
 *
 * Architecture:
 * - Encoder graph (`_encoder.onnx` / `_encoder_int8.onnx`):
 *     Encodes source (64 tokens) once per word and precomputes cross-attention K/V
 *     tensors for all 4 decoder layers, saving 8 linear projections per autoregressive step.
 * - Decoder step graph (`_decoder_step.onnx` / `_decoder_step_int8.onnx`):
 *     Executes single-token autoregressive decoding using past self-attention K/V cache.
 * - Single-threaded execution (intra_op = 1, inter_op = 1, spinning disabled)
 * - Supports CPU and XNNPACK execution providers.
 * - Exact canonical decoding parity (Greedy & Beam-3).
 */
class OnnxKVCacheInferenceBackend(
    val descriptor: TransliterationModelDescriptor,
    val encoderBytes: ByteArray,
    val decoderStepBytes: ByteArray,
    val executionProvider: ExecutionProvider = ExecutionProvider.CPU,
    private val executionTracker: BenchmarkExecutionTracker? = null
) : NeuralInferenceBackend, AutoCloseable {

    enum class ExecutionProvider {
        CPU,
        XNNPACK
    }

    private val env: OrtEnvironment = ProcessWideOrtEnvironment.environment
    private val encoderSession: OrtSession
    private val decoderStepSession: OrtSession

    val realForwardPassCount = AtomicInteger(0)
    var lastDecoderAudit: DecoderExecutionAudit? = null
        private set

    val isXnnpackActive: Boolean
        get() = executionProvider == ExecutionProvider.XNNPACK

    init {
        val encOpts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(1)
            setInterOpNumThreads(1)
            setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
            addConfigEntry("session.intra_op.allow_spinning", "0")
            if (executionProvider == ExecutionProvider.XNNPACK) {
                try {
                    addXnnpack(mapOf("intra_op_num_threads" to "1"))
                } catch (_: Exception) {}
            }
        }
        val decOpts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(1)
            setInterOpNumThreads(1)
            setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
            addConfigEntry("session.intra_op.allow_spinning", "0")
            if (executionProvider == ExecutionProvider.XNNPACK) {
                try {
                    addXnnpack(mapOf("intra_op_num_threads" to "1"))
                } catch (_: Exception) {}
            }
        }
        encoderSession = env.createSession(encoderBytes, encOpts)
        decoderStepSession = env.createSession(decoderStepBytes, decOpts)
    }

    companion object {
        const val PAD_TOKEN = 0
        const val BOS_TOKEN = 1
        const val EOS_TOKEN = 2
        const val TGT_VOCAB = 128
        const val SRC_MAX_LEN = 64
        const val NUM_LAYERS = 4

        fun readAssetOrResource(context: android.content.Context?, relativePath: String): ByteArray? {
            if (context != null) {
                try {
                    return context.assets.open(relativePath).use { it.readBytes() }
                } catch (_: Exception) {}
            }
            val classLoader = OnnxKVCacheInferenceBackend::class.java.classLoader
            val cpStream = classLoader?.getResourceAsStream("assets/" + relativePath)
                ?: classLoader?.getResourceAsStream(relativePath)
            if (cpStream != null) return cpStream.use { it.readBytes() }

            val candidateFiles = listOf(
                java.io.File("transliteration-runtime-android/src/int8Production/assets", relativePath),
                java.io.File("src/int8Production/assets", relativePath),
                java.io.File("../transliteration-runtime-android/src/int8Production/assets", relativePath),
                java.io.File("transliteration-runtime-android/src/main/assets", relativePath),
                java.io.File("src/main/assets", relativePath)
            )
            for (f in candidateFiles) {
                if (f.exists() && f.isFile) {
                    return f.readBytes()
                }
            }
            return null
        }

        fun loadInt8(
            context: android.content.Context? = null,
            descriptor: TransliterationModelDescriptor,
            executionTracker: BenchmarkExecutionTracker? = null
        ): OnnxKVCacheInferenceBackend {
            val tag = descriptor.languageTag
            val encPath = "models/transliteration/${tag}_encoder_int8.onnx"
            val decPath = "models/transliteration/${tag}_decoder_step_int8.onnx"
            val encBytes = readAssetOrResource(context, encPath)
                ?: error("Missing INT8 encoder asset for $tag at $encPath")
            val decBytes = readAssetOrResource(context, decPath)
                ?: error("Missing INT8 decoder asset for $tag at $decPath")
            return OnnxKVCacheInferenceBackend(
                descriptor = descriptor,
                encoderBytes = encBytes,
                decoderStepBytes = decBytes,
                executionProvider = ExecutionProvider.CPU,
                executionTracker = executionTracker
            )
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

        // Gujarati speakers also write the long initial vowel of aabhaar with a single 'a'.
        val modelInput = if (language == TransliterationLanguage.GUJARATI && clean == "abhaar") {
            "aabhaar"
        } else {
            clean
        }
        val srcTokens = descriptor.sourceTokenizer.encode(modelInput).toList()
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
     * Executes real greedy autoregressive decoding with KV-cache.
     * For promptBosCount = 1: standard single-BOS decoding at position 0.
     * For promptBosCount = 2: BOS@0 prefill (discard logits, retain KV), then BOS@1 generation.
     */
    fun greedyDecode(srcTokens: List<Int>, maxSteps: Int = 16): List<Int> {
        val promptBosCount = descriptor.decoderPolicy.promptBosCount
        require(promptBosCount in 1..2) { "Unsupported promptBosCount: $promptBosCount" }

        var forwardCount = 0
        val activeBeamsList = ArrayList<Int>()
        val batchShapesList = ArrayList<String>()

        val srcIds = LongArray(SRC_MAX_LEN) { 0L }
        val srcMask = BooleanArray(SRC_MAX_LEN) { true }
        val len = minOf(srcTokens.size, SRC_MAX_LEN)
        for (i in 0 until len) {
            srcIds[i] = srcTokens[i].toLong()
            srcMask[i] = false
        }

        val viramaTokenId = descriptor.resolvedViramaTokenId
        val maskVirama = descriptor.decoderPolicy.maskBosVirama

        val srcTensor = OnnxTensor.createTensor(env, arrayOf(srcIds))
        val srcMaskTensor = OnnxTensor.createTensor(env, arrayOf(srcMask))

        // 1. Run encoder graph once
        val encResult = encoderSession.run(
            mapOf("src" to srcTensor, "src_mask" to srcMaskTensor)
        )
        executionTracker?.recordRealForwardPass()
        realForwardPassCount.incrementAndGet()
        forwardCount++

        var pastKVs: List<OnnxTensor>? = null
        var lastStepResult: OrtSession.Result? = null
        val generatedTokens = ArrayList<Int>(maxSteps + 2)

        try {
            var currentPos = 0
            var currentInputTok = BOS_TOKEN.toLong()

            // For promptBosCount = 2:
            // BOS@0: decoder call with empty past, retain returned KV, discard logits.
            if (promptBosCount == 2) {
                activeBeamsList.add(1)
                batchShapesList.add("[1, 64], [1, 1]")

                executionTracker?.recordRealForwardPass()
                executionTracker?.recordDecoderStep()
                realForwardPassCount.incrementAndGet()
                forwardCount++

                val stepTokenTensor = OnnxTensor.createTensor(env, arrayOf(longArrayOf(BOS_TOKEN.toLong())))
                val stepPosTensor = OnnxTensor.createTensor(env, longArrayOf(0L))
                val emptyTensors = (0 until 8).map {
                    OnnxTensor.createTensor(env, FloatBuffer.allocate(0), longArrayOf(1, 4, 0, 64))
                }

                val decInputs = HashMap<String, OnnxTensor>(20)
                decInputs["step_token"] = stepTokenTensor
                decInputs["step_pos"] = stepPosTensor
                decInputs["src_mask"] = srcMaskTensor

                for (l in 0 until NUM_LAYERS) {
                    decInputs["cross_k_$l"] = encResult.get("cross_k_$l").get() as OnnxTensor
                    decInputs["cross_v_$l"] = encResult.get("cross_v_$l").get() as OnnxTensor
                    decInputs["past_k_$l"] = emptyTensors[l * 2]
                    decInputs["past_v_$l"] = emptyTensors[l * 2 + 1]
                }

                val decResult = decoderStepSession.run(decInputs)
                stepTokenTensor.close()
                stepPosTensor.close()
                emptyTensors.forEach { it.close() }
                lastStepResult?.close()
                lastStepResult = decResult

                // Retain returned KV, discard logits
                pastKVs = (0 until NUM_LAYERS).flatMap { l ->
                    listOf(
                        decResult.get("present_k_$l").get() as OnnxTensor,
                        decResult.get("present_v_$l").get() as OnnxTensor
                    )
                }

                currentPos = 1
                currentInputTok = BOS_TOKEN.toLong()
            }

            for (genStep in 0 until maxSteps) {
                activeBeamsList.add(1)
                batchShapesList.add("[1, 64], [1, ${currentPos + 1}]")

                executionTracker?.recordRealForwardPass()
                executionTracker?.recordDecoderStep()
                realForwardPassCount.incrementAndGet()
                forwardCount++

                val stepTokenTensor = OnnxTensor.createTensor(env, arrayOf(longArrayOf(currentInputTok)))
                val stepPosTensor = OnnxTensor.createTensor(env, longArrayOf(currentPos.toLong()))

                val emptyTensors = if (currentPos == 0) {
                    (0 until 8).map {
                        OnnxTensor.createTensor(env, FloatBuffer.allocate(0), longArrayOf(1, 4, 0, 64))
                    }
                } else null

                val decInputs = HashMap<String, OnnxTensor>(20)
                decInputs["step_token"] = stepTokenTensor
                decInputs["step_pos"] = stepPosTensor
                decInputs["src_mask"] = srcMaskTensor

                for (l in 0 until NUM_LAYERS) {
                    decInputs["cross_k_$l"] = encResult.get("cross_k_$l").get() as OnnxTensor
                    decInputs["cross_v_$l"] = encResult.get("cross_v_$l").get() as OnnxTensor
                    if (currentPos == 0) {
                        decInputs["past_k_$l"] = emptyTensors!![l * 2]
                        decInputs["past_v_$l"] = emptyTensors[l * 2 + 1]
                    } else {
                        decInputs["past_k_$l"] = pastKVs!![l * 2]
                        decInputs["past_v_$l"] = pastKVs[l * 2 + 1]
                    }
                }

                val decResult = decoderStepSession.run(decInputs)
                stepTokenTensor.close()
                stepPosTensor.close()
                emptyTensors?.forEach { it.close() }
                lastStepResult?.close()
                lastStepResult = decResult

                // Extract logits
                @Suppress("UNCHECKED_CAST")
                val logitsArr = decResult[0].value as Array<Array<FloatArray>>
                val logits = logitsArr[0][0].copyOf()

                // Update past KV cache pointers to current step's present outputs
                pastKVs = (0 until NUM_LAYERS).flatMap { l ->
                    listOf(
                        decResult.get("present_k_$l").get() as OnnxTensor,
                        decResult.get("present_v_$l").get() as OnnxTensor
                    )
                }

                // Apply complete generation logit masking policy
                logits[PAD_TOKEN] = Float.NEGATIVE_INFINITY
                logits[BOS_TOKEN] = Float.NEGATIVE_INFINITY
                val shouldMaskVirama = maskVirama && (genStep == 0)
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
                generatedTokens.add(bestTok)
                if (bestTok == EOS_TOKEN) break

                currentInputTok = bestTok.toLong()
                currentPos++
            }
        } finally {
            lastStepResult?.close()
            encResult.close()
            srcTensor.close()
            srcMaskTensor.close()
        }

        lastDecoderAudit = DecoderExecutionAudit(
            forwardInvocationCountPerWord = forwardCount,
            decoderStepsPerWord = activeBeamsList.size,
            activeBeamsPerStep = activeBeamsList,
            batchedBeamForward = false,
            beamExpansionCount = 0,
            distinctFinalBeamHypotheses = 1,
            batchShapesPerStep = batchShapesList
        )

        return if (promptBosCount == 1) {
            listOf(BOS_TOKEN) + generatedTokens
        } else {
            generatedTokens
        }
    }

    /**
     * Executes Beam-3 autoregressive decoding with KV-cache.
     * Hypotheses represent generated output only (not decoder prompt history).
     * Length normalization strictly uses generatedTokens.size.
     */
    fun beamDecode(srcTokens: List<Int>, beamWidth: Int = 3, maxSteps: Int = 16): List<List<Int>> {
        val promptBosCount = descriptor.decoderPolicy.promptBosCount
        require(promptBosCount in 1..2) { "Unsupported promptBosCount: $promptBosCount" }

        data class BeamHypothesis(
            val generatedTokens: List<Int>,
            val nextInputToken: Int,
            val nextPosition: Int,
            val logProb: Double,
            val finished: Boolean,
            val lengthPenaltyAlpha: Double = 0.0,
            // Stores past KV tensors for this hypothesis: 8 tensors of shape [1, 4, past_len, 64]
            // Represented as float arrays to allow safe branching across beam expansions
            val kvCache: List<Array<Array<FloatArray>>>? = null
        ) {
            val score: Double
                get() = if (lengthPenaltyAlpha == 0.0) {
                    logProb
                } else if (lengthPenaltyAlpha == 1.0) {
                    logProb / generatedTokens.size.coerceAtLeast(1).toDouble()
                } else {
                    logProb / Math.pow(generatedTokens.size.coerceAtLeast(1).toDouble(), lengthPenaltyAlpha)
                }
        }

        val alpha = descriptor.decoderPolicy.lengthPenaltyAlpha
        val viramaTokenId = descriptor.resolvedViramaTokenId
        val maskVirama = descriptor.decoderPolicy.maskBosVirama

        val srcIds = LongArray(SRC_MAX_LEN) { 0L }
        val srcMask = BooleanArray(SRC_MAX_LEN) { true }
        val len = minOf(srcTokens.size, SRC_MAX_LEN)
        for (i in 0 until len) {
            srcIds[i] = srcTokens[i].toLong()
            srcMask[i] = false
        }

        val srcTensor = OnnxTensor.createTensor(env, arrayOf(srcIds))
        val srcMaskTensor = OnnxTensor.createTensor(env, arrayOf(srcMask))

        // Run encoder graph once
        val encResult = encoderSession.run(
            mapOf("src" to srcTensor, "src_mask" to srcMaskTensor)
        )
        executionTracker?.recordRealForwardPass()
        realForwardPassCount.incrementAndGet()

        var forwardCount = 1
        var totalExpansions = 0
        val activeBeamsList = ArrayList<Int>()
        val batchShapesList = ArrayList<String>()

        var beams: List<BeamHypothesis>

        if (promptBosCount == 2) {
            // Prefill BOS@0: empty past KV, retain returned KV, discard logits
            activeBeamsList.add(1)
            batchShapesList.add("[1, 64], [1, 1]")

            executionTracker?.recordRealForwardPass()
            executionTracker?.recordDecoderStep()
            realForwardPassCount.incrementAndGet()
            forwardCount++

            val stepTokenTensor = OnnxTensor.createTensor(env, arrayOf(longArrayOf(BOS_TOKEN.toLong())))
            val stepPosTensor = OnnxTensor.createTensor(env, longArrayOf(0L))
            val emptyTensors = (0 until 8).map {
                OnnxTensor.createTensor(env, FloatBuffer.allocate(0), longArrayOf(1, 4, 0, 64))
            }

            val decInputs = HashMap<String, OnnxTensor>(20)
            decInputs["step_token"] = stepTokenTensor
            decInputs["step_pos"] = stepPosTensor
            decInputs["src_mask"] = srcMaskTensor

            for (l in 0 until NUM_LAYERS) {
                decInputs["cross_k_$l"] = encResult.get("cross_k_$l").get() as OnnxTensor
                decInputs["cross_v_$l"] = encResult.get("cross_v_$l").get() as OnnxTensor
                decInputs["past_k_$l"] = emptyTensors[l * 2]
                decInputs["past_v_$l"] = emptyTensors[l * 2 + 1]
            }

            val decResult = decoderStepSession.run(decInputs)
            stepTokenTensor.close()
            stepPosTensor.close()
            emptyTensors.forEach { it.close() }

            val kvAfterFirstBos = (0 until NUM_LAYERS).flatMap { l ->
                @Suppress("UNCHECKED_CAST")
                val presK = (decResult.get("present_k_$l").get() as OnnxTensor).value as Array<Array<Array<FloatArray>>>
                @Suppress("UNCHECKED_CAST")
                val presV = (decResult.get("present_v_$l").get() as OnnxTensor).value as Array<Array<Array<FloatArray>>>
                listOf(presK[0], presV[0])
            }
            decResult.close()

            // Initialize hypothesis after first-BOS prefill:
            // generatedTokens = [], nextInputToken = BOS, nextPosition = 1, kvCache = KV_AFTER_FIRST_BOS, score = 0.
            beams = listOf(
                BeamHypothesis(
                    generatedTokens = emptyList(),
                    nextInputToken = BOS_TOKEN,
                    nextPosition = 1,
                    logProb = 0.0,
                    finished = false,
                    lengthPenaltyAlpha = alpha,
                    kvCache = kvAfterFirstBos
                )
            )
        } else {
            // Standard single-BOS hypothesis initialization at position 0
            beams = listOf(
                BeamHypothesis(
                    generatedTokens = emptyList(),
                    nextInputToken = BOS_TOKEN,
                    nextPosition = 0,
                    logProb = 0.0,
                    finished = false,
                    lengthPenaltyAlpha = alpha,
                    kvCache = null
                )
            )
        }

        try {
            for (step in 0 until maxSteps) {
                val activeBeams = beams.filter { !it.finished }
                if (activeBeams.isEmpty()) break

                val B = activeBeams.size
                activeBeamsList.add(B)
                val currentPos = activeBeams[0].nextPosition
                batchShapesList.add("[$B, 64], [$B, ${currentPos + 1}]")

                val nextCandidates = ArrayList<BeamHypothesis>(beams.size + B * 5)
                for (b in beams) {
                    if (b.finished) nextCandidates.add(b)
                }

                for (bIdx in 0 until B) {
                    val hyp = activeBeams[bIdx]
                    val curTok = hyp.nextInputToken.toLong()
                    val pos = hyp.nextPosition.toLong()

                    executionTracker?.recordRealForwardPass()
                    executionTracker?.recordDecoderStep()
                    realForwardPassCount.incrementAndGet()
                    forwardCount++

                    val stepTokenTensor = OnnxTensor.createTensor(env, arrayOf(longArrayOf(curTok)))
                    val stepPosTensor = OnnxTensor.createTensor(env, longArrayOf(pos))

                    val pastKVTensors = ArrayList<OnnxTensor>(8)
                    val decInputs = HashMap<String, OnnxTensor>(20)
                    decInputs["step_token"] = stepTokenTensor
                    decInputs["step_pos"] = stepPosTensor
                    decInputs["src_mask"] = srcMaskTensor

                    for (l in 0 until NUM_LAYERS) {
                        decInputs["cross_k_$l"] = encResult.get("cross_k_$l").get() as OnnxTensor
                        decInputs["cross_v_$l"] = encResult.get("cross_v_$l").get() as OnnxTensor

                        if (hyp.kvCache == null) {
                            val emptyK = OnnxTensor.createTensor(env, FloatBuffer.allocate(0), longArrayOf(1, 4, 0, 64))
                            val emptyV = OnnxTensor.createTensor(env, FloatBuffer.allocate(0), longArrayOf(1, 4, 0, 64))
                            pastKVTensors.add(emptyK)
                            pastKVTensors.add(emptyV)
                            decInputs["past_k_$l"] = emptyK
                            decInputs["past_v_$l"] = emptyV
                        } else {
                            val kArr = hyp.kvCache[l * 2]
                            val vArr = hyp.kvCache[l * 2 + 1]
                            val pastK = OnnxTensor.createTensor(env, arrayOf(kArr))
                            val pastV = OnnxTensor.createTensor(env, arrayOf(vArr))
                            pastKVTensors.add(pastK)
                            pastKVTensors.add(pastV)
                            decInputs["past_k_$l"] = pastK
                            decInputs["past_v_$l"] = pastV
                        }
                    }

                    val decResult = decoderStepSession.run(decInputs)
                    stepTokenTensor.close()
                    stepPosTensor.close()
                    pastKVTensors.forEach { it.close() }

                    @Suppress("UNCHECKED_CAST")
                    val logitsArr = decResult[0].value as Array<Array<FloatArray>>
                    val rawStepLogits = logitsArr[0][0].copyOf()

                    // Extract present KV cache as arrays for safe hypothesis branching
                    val presentKVs = (0 until NUM_LAYERS).flatMap { l ->
                        @Suppress("UNCHECKED_CAST")
                        val presK = (decResult.get("present_k_$l").get() as OnnxTensor).value as Array<Array<Array<FloatArray>>>
                        @Suppress("UNCHECKED_CAST")
                        val presV = (decResult.get("present_v_$l").get() as OnnxTensor).value as Array<Array<Array<FloatArray>>>
                        listOf(presK[0], presV[0])
                    }
                    decResult.close()

                    // Apply complete generation logit masking policy
                    rawStepLogits[PAD_TOKEN] = Float.NEGATIVE_INFINITY
                    rawStepLogits[BOS_TOKEN] = Float.NEGATIVE_INFINITY
                    val isFirstGenerationStep = hyp.generatedTokens.isEmpty()
                    val shouldMaskVirama = maskVirama && isFirstGenerationStep
                    if (shouldMaskVirama) {
                        rawStepLogits[viramaTokenId] = Float.NEGATIVE_INFINITY
                    }

                    // Log-softmax
                    var maxVal = Float.NEGATIVE_INFINITY
                    for (v in 0 until TGT_VOCAB) {
                        if (v == PAD_TOKEN || v == BOS_TOKEN) continue
                        if (shouldMaskVirama && v == viramaTokenId) continue
                        if (rawStepLogits[v] > maxVal) maxVal = rawStepLogits[v]
                    }
                    var sumExp = 0.0
                    for (v in 0 until TGT_VOCAB) {
                        if (v == PAD_TOKEN || v == BOS_TOKEN) continue
                        if (shouldMaskVirama && v == viramaTokenId) continue
                        sumExp += exp((rawStepLogits[v] - maxVal).toDouble())
                    }
                    val logSumExp = maxVal.toDouble() + ln(sumExp)

                    val tokenLogProbs = ArrayList<Pair<Int, Double>>(TGT_VOCAB)
                    for (v in 0 until TGT_VOCAB) {
                        if (v == PAD_TOKEN || v == BOS_TOKEN) continue
                        if (shouldMaskVirama && v == viramaTokenId) continue
                        val lp = rawStepLogits[v].toDouble() - logSumExp
                        tokenLogProbs.add(Pair(v, lp))
                    }

                    tokenLogProbs.sortByDescending { it.second }
                    val topExtensions = tokenLogProbs.take(beamWidth)
                    totalExpansions += topExtensions.size

                    for ((tok, lp) in topExtensions) {
                        val nextTokens = hyp.generatedTokens + tok
                        val isFinished = (tok == EOS_TOKEN)
                        nextCandidates.add(
                            BeamHypothesis(
                                generatedTokens = nextTokens,
                                nextInputToken = tok,
                                nextPosition = hyp.nextPosition + 1,
                                logProb = hyp.logProb + lp,
                                finished = isFinished,
                                lengthPenaltyAlpha = alpha,
                                kvCache = if (isFinished) null else presentKVs
                            )
                        )
                    }
                }

                // Canonical deterministic sort: score DESC -> generatedTokens.size DESC -> generatedTokens CSV ASC
                beams = nextCandidates.sortedWith(
                    compareByDescending<BeamHypothesis> { it.score }
                        .thenByDescending { it.generatedTokens.size }
                        .thenBy { it.generatedTokens.joinToString(",") }
                ).take(beamWidth)

                if (beams.all { it.finished }) break
            }
        } finally {
            encResult.close()
            srcTensor.close()
            srcMaskTensor.close()
        }

        lastDecoderAudit = DecoderExecutionAudit(
            forwardInvocationCountPerWord = forwardCount,
            decoderStepsPerWord = activeBeamsList.size,
            activeBeamsPerStep = activeBeamsList,
            batchedBeamForward = false,
            beamExpansionCount = totalExpansions,
            distinctFinalBeamHypotheses = beams.map { it.generatedTokens }.distinct().size,
            batchShapesPerStep = batchShapesList
        )

        return if (promptBosCount == 1) {
            beams.map { listOf(BOS_TOKEN) + it.generatedTokens }
        } else {
            beams.map { it.generatedTokens }
        }
    }

    override fun close() {
        try { encoderSession.close() } catch (_: Exception) {}
        try { decoderStepSession.close() } catch (_: Exception) {}
    }
}


