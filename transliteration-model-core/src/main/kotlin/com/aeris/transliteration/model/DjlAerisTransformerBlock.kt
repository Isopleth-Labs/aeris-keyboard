package com.aeris.transliteration.model

import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import ai.djl.nn.AbstractBlock
import ai.djl.nn.Parameter
import ai.djl.training.ParameterStore
import ai.djl.training.initializer.Initializer
import ai.djl.training.initializer.NormalInitializer
import ai.djl.util.PairList
import kotlin.math.sqrt

/**
 * Complete Aeris Seq2Seq Transformer implemented as a DJL AbstractBlock.
 *
 * Architecture (preserving exact specification):
 *   Source Embedding + Positional Encoding
 *   Target Embedding + Positional Encoding
 *   N × Encoder Layer (self-attention + FFN + residual + LayerNorm)
 *   N × Decoder Layer (causal self-attention + cross-attention + FFN + residual + LayerNorm)
 *   Linear Output Projection → tgtVocabSize
 *
 * Masking:
 *   Source PAD mask
 *   Target PAD mask
 *   Causal target mask (upper-triangular)
 *
 * Teacher forcing:
 *   Target input is shifted right (prepend BOS, drop last)
 */
class DjlAerisTransformerBlock(
    val config: TransformerConfig
) : AbstractBlock() {

    // ─── Parameters ───

    // Source embedding: [srcVocabSize, dModel]
    private val srcEmbedWeight = addParameter(
        Parameter.builder().setName("src_embed.weight")
            .setType(Parameter.Type.WEIGHT)
            .build()
    )

    // Target embedding: [tgtVocabSize, dModel]
    private val tgtEmbedWeight = addParameter(
        Parameter.builder().setName("tgt_embed.weight")
            .setType(Parameter.Type.WEIGHT)
            .build()
    )

    // Positional encoding (learnable): [maxLen, dModel]
    private val posEncoderWeight = addParameter(
        Parameter.builder().setName("pos_encoder.weight")
            .setType(Parameter.Type.WEIGHT)
            .build()
    )
    private val posDecoderWeight = addParameter(
        Parameter.builder().setName("pos_decoder.weight")
            .setType(Parameter.Type.WEIGHT)
            .build()
    )

    // Encoder layers
    private val encoderParams = (0 until config.encoderLayers).map { i ->
        EncoderLayerParams(i, config.dModel, config.nHeads, config.dFF, this)
    }

    // Decoder layers
    private val decoderParams = (0 until config.decoderLayers).map { i ->
        DecoderLayerParams(i, config.dModel, config.nHeads, config.dFF, this)
    }

    // Output projection: [dModel, tgtVocabSize]
    private val fcOutWeight = addParameter(
        Parameter.builder().setName("fc_out.weight")
            .setType(Parameter.Type.WEIGHT)
            .build()
    )
    private val fcOutBias = addParameter(
        Parameter.builder().setName("fc_out.bias")
            .setType(Parameter.Type.BIAS)
            .build()
    )

    init {
        initializeAllShapes()
        for (pair in parameters) {
            val param = pair.value
            val name = pair.key
            when {
                name.endsWith(".bias") || param.type == Parameter.Type.BIAS -> {
                    param.setInitializer(Initializer.ZEROS)
                }
                name.contains("norm") && name.endsWith(".weight") -> {
                    param.setInitializer(Initializer.ONES)
                }
                else -> {
                    param.setInitializer(NormalInitializer(0.02f))
                }
            }
        }
    }

    private fun initializeAllShapes() {
        srcEmbedWeight.setShape(Shape(config.srcVocabSize.toLong(), config.dModel.toLong()))
        tgtEmbedWeight.setShape(Shape(config.tgtVocabSize.toLong(), config.dModel.toLong()))
        posEncoderWeight.setShape(Shape(config.maxLen.toLong(), config.dModel.toLong()))
        posDecoderWeight.setShape(Shape(config.maxLen.toLong(), config.dModel.toLong()))

        for (enc in encoderParams) enc.initializeShapes()
        for (dec in decoderParams) dec.initializeShapes()

        fcOutWeight.setShape(Shape(config.tgtVocabSize.toLong(), config.dModel.toLong()))
        fcOutBias.setShape(Shape(config.tgtVocabSize.toLong()))
    }

    override fun prepare(inputShapes: Array<Shape>) {
        // Shapes are initialized in init block
    }

    override fun initializeChildBlocks(manager: NDManager, dataType: DataType, vararg inputShapes: Shape) {
        // Direct parameters are initialized by AbstractBaseBlock. No child blocks.
    }

    /**
     * Executes the encoder stack for a given batch of source token IDs and padding masks.
     * Output shape: [B, srcLen, dModel]
     */
    fun encode(
        parameterStore: ParameterStore,
        sourceIds: NDArray,
        srcPadMask: NDArray,
        training: Boolean = false
    ): NDArray {
        val manager = sourceIds.manager
        val srcLen = sourceIds.shape[1]
        val scale = sqrt(config.dModel.toDouble()).toFloat()

        val srcEmb = lookup(parameterStore, srcEmbedWeight, sourceIds, manager).mul(scale)
        val srcPos = parameterStore.getValue(posEncoderWeight, sourceIds.device, training).get("0:$srcLen")
        srcPos.attach(manager)
        var encoderOut = srcEmb.add(srcPos)

        for (enc in encoderParams) {
            encoderOut = encoderLayer(parameterStore, enc, encoderOut, srcPadMask, training, manager)
        }
        return encoderOut
    }

    /**
     * Forward pass.
     *
     * Input NDList layout:
     *   [0] sourceIds:     [B, srcLen] int32
     *   [1] targetIds:     [B, tgtLen] int32 (already shifted for teacher forcing)
     *   [2] srcPadMask:    [B, srcLen] boolean (true = PAD position)
     *   [3] tgtPadMask:    [B, tgtLen] boolean (true = PAD position)
     *
     * Output NDList:
     *   [0] logits:        [B, tgtLen, tgtVocabSize]
     */
    override fun forwardInternal(
        parameterStore: ParameterStore,
        inputs: NDList,
        training: Boolean,
        params: PairList<String, Any>?
    ): NDList {
        val manager = inputs[0].manager
        val sourceIds = inputs[0]    // [B, srcLen]
        val targetIds = inputs[1]    // [B, tgtLen]
        val srcPadMask = inputs[2]   // [B, srcLen] boolean
        val tgtPadMask = inputs[3]   // [B, tgtLen] boolean

        val srcLen = sourceIds.shape[1]
        val tgtLen = targetIds.shape[1]
        val scale = sqrt(config.dModel.toDouble()).toFloat()

        // ─── Encoder ───
        val srcKeyPaddingMask = srcPadMask // [B, srcLen] boolean
        var encoderOut = encode(parameterStore, sourceIds, srcKeyPaddingMask, training)

        // ─── Target Embedding + Positional ───
        val tgtEmb = lookup(parameterStore, tgtEmbedWeight, targetIds, manager)
            .mul(scale)
        val tgtPos = parameterStore.getValue(posDecoderWeight, targetIds.device, training)
            .get("0:$tgtLen")
        tgtPos.attach(manager)
        var decoderOut = tgtEmb.add(tgtPos)

        // Build additive causal mask: [tgtLen, tgtLen]
        val causalMaskFloat = buildCausalMask(manager, tgtLen)

        // ─── Target key padding mask ───
        val tgtKeyPaddingMask = tgtPadMask

        // ─── Decoder ───
        for (dec in decoderParams) {
            decoderOut = decoderLayer(
                parameterStore, dec, decoderOut, encoderOut,
                causalMaskFloat, tgtKeyPaddingMask, srcKeyPaddingMask,
                training, manager
            )
        }

        // ─── Output Projection ───
        val fcW = parameterStore.getValue(fcOutWeight, decoderOut.device, training) // [tgtVocab, dModel]
        val fcB = parameterStore.getValue(fcOutBias, decoderOut.device, training)   // [tgtVocab]
        val fcWT = fcW.transpose()
        fcWT.attach(manager)
        val logits = decoderOut.matMul(fcWT).add(fcB) // [B, tgtLen, tgtVocab]

        return NDList(logits)
    }

    override fun getOutputShapes(inputShapes: Array<Shape>): Array<Shape> {
        val batchSize = inputShapes[1].head() // target input batch dim
        val tgtLen = inputShapes[1][1]
        return arrayOf(Shape(batchSize, tgtLen, config.tgtVocabSize.toLong()))
    }

    // ─── Helper: Embedding lookup ───
    private fun lookup(ps: ParameterStore, param: Parameter, indices: NDArray, manager: NDManager): NDArray {
        val weight = ps.getValue(param, indices.device, true) // [vocabSize, dModel]
        // Embedding lookup: gather rows from weight matrix
        val emb = weight.get(indices) // DJL supports indexing with integer NDArray → [B, seqLen, dModel]
        emb.attach(manager)
        return emb
    }

    // ─── Helper: Build causal mask ───
    private fun buildCausalMask(manager: NDManager, seqLen: Long): NDArray {
        // Additive mask: 0 for visible positions, -10000.0f for masked positions (upper triangle)
        // -10000.0f is safe under FP16 (finite range [-65504, 65504]), BF16, and FP32
        val n = seqLen.toInt()
        val maskData = FloatArray(n * n)
        for (i in 0 until n) {
            for (j in 0 until n) {
                maskData[i * n + j] = if (j > i) -10000.0f else 0f
            }
        }
        return manager.create(maskData, Shape(seqLen, seqLen))
    }

    // ─── Encoder Layer ───
    private fun encoderLayer(
        ps: ParameterStore,
        p: EncoderLayerParams,
        x: NDArray,
        keyPadMask: NDArray,
        training: Boolean,
        manager: NDManager
    ): NDArray {
        // Self-attention with residual
        val attnOut = multiheadAttention(ps, p.selfAttn, x, x, x, keyPadMask, null, training, manager)
        val norm1Out = layerNorm(ps, p.norm1W, p.norm1B, x.add(attnOut))

        // FFN with residual
        val ffnOut = feedForward(ps, p.ffnL1W, p.ffnL1B, p.ffnL2W, p.ffnL2B, norm1Out, training, manager)
        return layerNorm(ps, p.norm2W, p.norm2B, norm1Out.add(ffnOut))
    }

    // ─── Decoder Layer ───
    private fun decoderLayer(
        ps: ParameterStore,
        p: DecoderLayerParams,
        x: NDArray,
        encoderOut: NDArray,
        causalMask: NDArray,
        tgtPadMask: NDArray,
        srcPadMask: NDArray,
        training: Boolean,
        manager: NDManager
    ): NDArray {
        // Causal self-attention with residual
        val selfAttnOut = multiheadAttention(ps, p.selfAttn, x, x, x, tgtPadMask, causalMask, training, manager)
        val norm1Out = layerNorm(ps, p.norm1W, p.norm1B, x.add(selfAttnOut))

        // Cross-attention with residual
        val crossAttnOut = multiheadAttention(ps, p.crossAttn, norm1Out, encoderOut, encoderOut, srcPadMask, null, training, manager)
        val norm2Out = layerNorm(ps, p.norm2W, p.norm2B, norm1Out.add(crossAttnOut))

        // FFN with residual
        val ffnOut = feedForward(ps, p.ffnL1W, p.ffnL1B, p.ffnL2W, p.ffnL2B, norm2Out, training, manager)
        return layerNorm(ps, p.norm3W, p.norm3B, norm2Out.add(ffnOut))
    }

    // ─── Multihead Attention ───
    private fun multiheadAttention(
        ps: ParameterStore,
        attn: AttentionParams,
        query: NDArray,
        key: NDArray,
        value: NDArray,
        keyPadMask: NDArray?,
        attnMask: NDArray?, // additive [tgtLen, srcLen] or null
        training: Boolean,
        manager: NDManager
    ): NDArray {
        val inProjW = ps.getValue(attn.inProjWeight, query.device, training) // [3*dModel, dModel]
        val inProjB = ps.getValue(attn.inProjBias, query.device, training)   // [3*dModel]
        val outProjW = ps.getValue(attn.outProjWeight, query.device, training) // [dModel, dModel]
        val outProjB = ps.getValue(attn.outProjBias, query.device, training)   // [dModel]

        val dModel = config.dModel.toLong()
        val nHeads = config.nHeads.toLong()
        val headDim = dModel / nHeads

        // Linear projections: Q, K, V
        // query: [B, tgtLen, dModel]
        val batchSize = query.shape[0]
        val tgtLen = query.shape[1]
        val srcLen = key.shape[1]

        // in_proj: [B, seqLen, dModel] × [dModel, 3*dModel] + bias → [B, seqLen, 3*dModel]
        val qW = inProjW.get("0:$dModel")
        qW.attach(manager)
        val qSliceW = qW.transpose()
        qSliceW.attach(manager)
        val qSliceB = inProjB.get("0:$dModel")
        qSliceB.attach(manager)
        val qProj = query.matMul(qSliceW).add(qSliceB)

        val kW = inProjW.get("$dModel:${2*dModel}")
        kW.attach(manager)
        val kSliceW = kW.transpose()
        kSliceW.attach(manager)
        val kSliceB = inProjB.get("$dModel:${2*dModel}")
        kSliceB.attach(manager)
        val kProj = key.matMul(kSliceW).add(kSliceB)

        val vW = inProjW.get("${2*dModel}:${3*dModel}")
        vW.attach(manager)
        val vSliceW = vW.transpose()
        vSliceW.attach(manager)
        val vSliceB = inProjB.get("${2*dModel}:${3*dModel}")
        vSliceB.attach(manager)
        val vProj = value.matMul(vSliceW).add(vSliceB)

        // Reshape to [B, nHeads, seqLen, headDim]
        val q = qProj.reshape(batchSize, tgtLen, nHeads, headDim).transpose(0, 2, 1, 3)
        val k = kProj.reshape(batchSize, srcLen, nHeads, headDim).transpose(0, 2, 1, 3)
        val v = vProj.reshape(batchSize, srcLen, nHeads, headDim).transpose(0, 2, 1, 3)

        // Scaled dot-product attention: [B, nHeads, tgtLen, srcLen]
        val scale = sqrt(headDim.toFloat())
        var scores = q.matMul(k.transpose(0, 1, 3, 2)).div(scale)

        var validMask: NDArray? = null

        // Apply causal mask (additive)
        if (attnMask != null) {
            scores = scores.add(attnMask) // broadcast [tgtLen, srcLen] → [B, nHeads, tgtLen, srcLen]
            validMask = attnMask.eq(0f).toType(DataType.FLOAT32, false)
                .reshape(1, 1, tgtLen, srcLen)
        }

        // Apply key padding mask
        if (keyPadMask != null) {
            // keyPadMask: [B, srcLen] boolean (true = PAD)
            val padFloat = keyPadMask.toType(DataType.FLOAT32, false)
                .reshape(batchSize, 1, 1, srcLen)
            val padPenalty = padFloat.mul(-10000.0f)
            scores = scores.add(padPenalty)

            val validKey = keyPadMask.logicalNot().toType(DataType.FLOAT32, false)
                .reshape(batchSize, 1, 1, srcLen)
            validMask = if (validMask != null) {
                validMask.mul(validKey)
            } else {
                validKey
            }
        }

        // Softmax across key dimension
        var attnWeights = scores.softmax(-1) // [B, nHeads, tgtLen, srcLen]

        // Explicit masked softmax safety (Correction #8):
        // 1. Explicitly zero out masked positions
        if (validMask != null) {
            attnWeights = attnWeights.mul(validMask)

            // 2. Normalize valid attention positions where required
            val rowSum = attnWeights.sum(intArrayOf(-1), true) // [B, nHeads, tgtLen, 1]
            val safeSum = rowSum.add(rowSum.eq(0f).toType(DataType.FLOAT32, false)).stopGradient()
            attnWeights = attnWeights.div(safeSum)
        }

        val attnOutput = attnWeights.matMul(v) // [B, nHeads, tgtLen, headDim]

        // Reshape back to [B, tgtLen, dModel]
        val concatenated = attnOutput.transpose(0, 2, 1, 3).reshape(batchSize, tgtLen, dModel)

        // Output projection
        val outW = outProjW.transpose()
        outW.attach(manager)
        return concatenated.matMul(outW).add(outProjB)
    }

    // ─── Layer Normalization ───
    private fun layerNorm(ps: ParameterStore, wParam: Parameter, bParam: Parameter, x: NDArray): NDArray {
        val w = ps.getValue(wParam, x.device, true) // [dModel]
        val b = ps.getValue(bParam, x.device, true) // [dModel]
        val eps = 1e-5f

        val mean = x.mean(intArrayOf(-1), true)
        val variance = x.sub(mean).pow(2).mean(intArrayOf(-1), true)
        val normalized = x.sub(mean).div(variance.add(eps).sqrt())
        return normalized.mul(w).add(b)
    }

    // ─── Feed Forward Network ───
    private fun feedForward(
        ps: ParameterStore,
        l1w: Parameter, l1b: Parameter,
        l2w: Parameter, l2b: Parameter,
        x: NDArray,
        training: Boolean,
        manager: NDManager
    ): NDArray {
        val w1 = ps.getValue(l1w, x.device, training) // [dFF, dModel]
        val b1 = ps.getValue(l1b, x.device, training) // [dFF]
        val w2 = ps.getValue(l2w, x.device, training) // [dModel, dFF]
        val b2 = ps.getValue(l2b, x.device, training) // [dModel]

        val w1T = w1.transpose()
        w1T.attach(manager)
        val w2T = w2.transpose()
        w2T.attach(manager)

        val hidden = x.matMul(w1T).add(b1).getNDArrayInternal().relu()
        return hidden.matMul(w2T).add(b2)
    }

    // ─── Parameter holder classes ───

    class AttentionParams(
        val inProjWeight: Parameter,
        val inProjBias: Parameter,
        val outProjWeight: Parameter,
        val outProjBias: Parameter,
        val dModel: Int
    ) {
        fun initializeShapes() {
            val d = dModel.toLong()
            inProjWeight.setShape(Shape(3 * d, d))
            inProjBias.setShape(Shape(3 * d))
            outProjWeight.setShape(Shape(d, d))
            outProjBias.setShape(Shape(d))
        }
    }

    class EncoderLayerParams(
        layerIdx: Int,
        dModel: Int,
        nHeads: Int,
        dFF: Int,
        block: DjlAerisTransformerBlock
    ) {
        val selfAttn: AttentionParams
        val norm1W: Parameter
        val norm1B: Parameter
        val ffnL1W: Parameter
        val ffnL1B: Parameter
        val ffnL2W: Parameter
        val ffnL2B: Parameter
        val norm2W: Parameter
        val norm2B: Parameter

        init {
            val prefix = "encoder.layers.$layerIdx"
            selfAttn = AttentionParams(
                block.addParameter(Parameter.builder().setName("$prefix.self_attn.in_proj_weight").setType(Parameter.Type.WEIGHT).build()),
                block.addParameter(Parameter.builder().setName("$prefix.self_attn.in_proj_bias").setType(Parameter.Type.BIAS).build()),
                block.addParameter(Parameter.builder().setName("$prefix.self_attn.out_proj.weight").setType(Parameter.Type.WEIGHT).build()),
                block.addParameter(Parameter.builder().setName("$prefix.self_attn.out_proj.bias").setType(Parameter.Type.BIAS).build()),
                dModel
            )
            norm1W = block.addParameter(Parameter.builder().setName("$prefix.norm1.weight").setType(Parameter.Type.WEIGHT).build())
            norm1B = block.addParameter(Parameter.builder().setName("$prefix.norm1.bias").setType(Parameter.Type.BIAS).build())
            ffnL1W = block.addParameter(Parameter.builder().setName("$prefix.ffn.linear1.weight").setType(Parameter.Type.WEIGHT).build())
            ffnL1B = block.addParameter(Parameter.builder().setName("$prefix.ffn.linear1.bias").setType(Parameter.Type.BIAS).build())
            ffnL2W = block.addParameter(Parameter.builder().setName("$prefix.ffn.linear2.weight").setType(Parameter.Type.WEIGHT).build())
            ffnL2B = block.addParameter(Parameter.builder().setName("$prefix.ffn.linear2.bias").setType(Parameter.Type.BIAS).build())
            norm2W = block.addParameter(Parameter.builder().setName("$prefix.norm2.weight").setType(Parameter.Type.WEIGHT).build())
            norm2B = block.addParameter(Parameter.builder().setName("$prefix.norm2.bias").setType(Parameter.Type.BIAS).build())
        }

        private val actualDFF = dFF.toLong()

        fun initializeShapes() {
            val d = selfAttn.dModel.toLong()
            selfAttn.initializeShapes()
            norm1W.setShape(Shape(d))
            norm1B.setShape(Shape(d))
            ffnL1W.setShape(Shape(actualDFF, d))
            ffnL1B.setShape(Shape(actualDFF))
            ffnL2W.setShape(Shape(d, actualDFF))
            ffnL2B.setShape(Shape(d))
            norm2W.setShape(Shape(d))
            norm2B.setShape(Shape(d))
        }
    }

    class DecoderLayerParams(
        layerIdx: Int,
        dModel: Int,
        nHeads: Int,
        dFF: Int,
        block: DjlAerisTransformerBlock
    ) {
        val selfAttn: AttentionParams
        val norm1W: Parameter
        val norm1B: Parameter
        val crossAttn: AttentionParams
        val norm2W: Parameter
        val norm2B: Parameter
        val ffnL1W: Parameter
        val ffnL1B: Parameter
        val ffnL2W: Parameter
        val ffnL2B: Parameter
        val norm3W: Parameter
        val norm3B: Parameter

        init {
            val prefix = "decoder.layers.$layerIdx"
            selfAttn = AttentionParams(
                block.addParameter(Parameter.builder().setName("$prefix.self_attn.in_proj_weight").setType(Parameter.Type.WEIGHT).build()),
                block.addParameter(Parameter.builder().setName("$prefix.self_attn.in_proj_bias").setType(Parameter.Type.BIAS).build()),
                block.addParameter(Parameter.builder().setName("$prefix.self_attn.out_proj.weight").setType(Parameter.Type.WEIGHT).build()),
                block.addParameter(Parameter.builder().setName("$prefix.self_attn.out_proj.bias").setType(Parameter.Type.BIAS).build()),
                dModel
            )
            norm1W = block.addParameter(Parameter.builder().setName("$prefix.norm1.weight").setType(Parameter.Type.WEIGHT).build())
            norm1B = block.addParameter(Parameter.builder().setName("$prefix.norm1.bias").setType(Parameter.Type.BIAS).build())
            crossAttn = AttentionParams(
                block.addParameter(Parameter.builder().setName("$prefix.multihead_attn.in_proj_weight").setType(Parameter.Type.WEIGHT).build()),
                block.addParameter(Parameter.builder().setName("$prefix.multihead_attn.in_proj_bias").setType(Parameter.Type.BIAS).build()),
                block.addParameter(Parameter.builder().setName("$prefix.multihead_attn.out_proj.weight").setType(Parameter.Type.WEIGHT).build()),
                block.addParameter(Parameter.builder().setName("$prefix.multihead_attn.out_proj.bias").setType(Parameter.Type.BIAS).build()),
                dModel
            )
            norm2W = block.addParameter(Parameter.builder().setName("$prefix.norm2.weight").setType(Parameter.Type.WEIGHT).build())
            norm2B = block.addParameter(Parameter.builder().setName("$prefix.norm2.bias").setType(Parameter.Type.BIAS).build())
            ffnL1W = block.addParameter(Parameter.builder().setName("$prefix.ffn.linear1.weight").setType(Parameter.Type.WEIGHT).build())
            ffnL1B = block.addParameter(Parameter.builder().setName("$prefix.ffn.linear1.bias").setType(Parameter.Type.BIAS).build())
            ffnL2W = block.addParameter(Parameter.builder().setName("$prefix.ffn.linear2.weight").setType(Parameter.Type.WEIGHT).build())
            ffnL2B = block.addParameter(Parameter.builder().setName("$prefix.ffn.linear2.bias").setType(Parameter.Type.BIAS).build())
            norm3W = block.addParameter(Parameter.builder().setName("$prefix.norm3.weight").setType(Parameter.Type.WEIGHT).build())
            norm3B = block.addParameter(Parameter.builder().setName("$prefix.norm3.bias").setType(Parameter.Type.BIAS).build())
        }

        private val actualDFF = dFF.toLong()

        fun initializeShapes() {
            val d = selfAttn.dModel.toLong()
            selfAttn.initializeShapes()
            norm1W.setShape(Shape(d))
            norm1B.setShape(Shape(d))
            crossAttn.initializeShapes()
            norm2W.setShape(Shape(d))
            norm2B.setShape(Shape(d))
            ffnL1W.setShape(Shape(actualDFF, d))
            ffnL1B.setShape(Shape(actualDFF))
            ffnL2W.setShape(Shape(d, actualDFF))
            ffnL2B.setShape(Shape(d))
            norm3W.setShape(Shape(d))
            norm3B.setShape(Shape(d))
        }
    }

    /**
     * Count total trainable parameters from the actual native block.
     * Used for the HARD GATE parameter count reconciliation.
     */
    fun countTrainableParameters(): Long {
        return parameters.values.sumOf { param ->
            param.shape.size()
        }
    }

    /**
     * Component-level parameter breakdown for reconciliation.
     */
    fun parameterBreakdown(): Map<String, Long> {
        val breakdown = mutableMapOf<String, Long>()
        for (pair in parameters) {
            breakdown[pair.key] = pair.value.shape.size()
        }
        return breakdown
    }

    /**
     * Grouped parameter breakdown by component type.
     */
    fun componentBreakdown(): Map<String, Long> {
        val grouped = mutableMapOf(
            "sourceEmbedding" to 0L,
            "targetEmbedding" to 0L,
            "positionalEncoding" to 0L,
            "encoder" to 0L,
            "decoder" to 0L,
            "outputProjection" to 0L
        )
        for (pair in parameters) {
            val name = pair.key
            val size = pair.value.shape.size()
            when {
                name.startsWith("src_embed") -> grouped["sourceEmbedding"] = grouped["sourceEmbedding"]!! + size
                name.startsWith("tgt_embed") -> grouped["targetEmbedding"] = grouped["targetEmbedding"]!! + size
                name.startsWith("pos_") -> grouped["positionalEncoding"] = grouped["positionalEncoding"]!! + size
                name.startsWith("encoder") -> grouped["encoder"] = grouped["encoder"]!! + size
                name.startsWith("decoder") -> grouped["decoder"] = grouped["decoder"]!! + size
                name.startsWith("fc_out") -> grouped["outputProjection"] = grouped["outputProjection"]!! + size
            }
        }
        return grouped
    }
}
