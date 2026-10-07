package com.aeris.training.model

/**
 * Instantiated layer component representing weights and biases.
 */
interface ModelComponent {
    val name: String
    fun parameterCount(): Long
    fun parameterBreakdown(): Map<String, Long>
}

class EmbeddingLayer(
    override val name: String,
    val numEmbeddings: Int,
    val embeddingDim: Int
) : ModelComponent {
    val weightSize: Long = numEmbeddings.toLong() * embeddingDim

    override fun parameterCount(): Long = weightSize
    override fun parameterBreakdown(): Map<String, Long> = mapOf("$name.weight" to weightSize)
}

class PositionalEncodingLayer(
    override val name: String,
    val maxLen: Int,
    val embeddingDim: Int
) : ModelComponent {
    val weightSize: Long = maxLen.toLong() * embeddingDim

    override fun parameterCount(): Long = weightSize
    override fun parameterBreakdown(): Map<String, Long> = mapOf("$name.weight" to weightSize)
}

class LayerNormLayer(
    override val name: String,
    val dModel: Int
) : ModelComponent {
    val weightSize: Long = dModel.toLong()
    val biasSize: Long = dModel.toLong()

    override fun parameterCount(): Long = weightSize + biasSize
    override fun parameterBreakdown(): Map<String, Long> = mapOf(
        "$name.weight" to weightSize,
        "$name.bias" to biasSize
    )
}

class MultiheadAttentionLayer(
    override val name: String,
    val embedDim: Int,
    val numHeads: Int
) : ModelComponent {
    // in_proj_weight: (3 * embedDim) x embedDim
    val inProjWeightSize: Long = 3L * embedDim * embedDim
    // in_proj_bias: 3 * embedDim
    val inProjBiasSize: Long = 3L * embedDim
    // out_proj.weight: embedDim x embedDim
    val outProjWeightSize: Long = embedDim.toLong() * embedDim
    // out_proj.bias: embedDim
    val outProjBiasSize: Long = embedDim.toLong()

    override fun parameterCount(): Long = inProjWeightSize + inProjBiasSize + outProjWeightSize + outProjBiasSize

    override fun parameterBreakdown(): Map<String, Long> = mapOf(
        "$name.in_proj_weight" to inProjWeightSize,
        "$name.in_proj_bias" to inProjBiasSize,
        "$name.out_proj.weight" to outProjWeightSize,
        "$name.out_proj.bias" to outProjBiasSize
    )
}

class FeedForwardLayer(
    override val name: String,
    val dModel: Int,
    val dFF: Int
) : ModelComponent {
    // linear1: dModel -> dFF
    val linear1WeightSize: Long = dFF.toLong() * dModel
    val linear1BiasSize: Long = dFF.toLong()
    // linear2: dFF -> dModel
    val linear2WeightSize: Long = dModel.toLong() * dFF
    val linear2BiasSize: Long = dModel.toLong()

    override fun parameterCount(): Long = linear1WeightSize + linear1BiasSize + linear2WeightSize + linear2BiasSize

    override fun parameterBreakdown(): Map<String, Long> = mapOf(
        "$name.linear1.weight" to linear1WeightSize,
        "$name.linear1.bias" to linear1BiasSize,
        "$name.linear2.weight" to linear2WeightSize,
        "$name.linear2.bias" to linear2BiasSize
    )
}

class TransformerEncoderLayer(
    override val name: String,
    val dModel: Int,
    val nHeads: Int,
    val dFF: Int
) : ModelComponent {
    val selfAttn = MultiheadAttentionLayer("$name.self_attn", dModel, nHeads)
    val norm1 = LayerNormLayer("$name.norm1", dModel)
    val ffn = FeedForwardLayer("$name.ffn", dModel, dFF)
    val norm2 = LayerNormLayer("$name.norm2", dModel)

    override fun parameterCount(): Long = selfAttn.parameterCount() + norm1.parameterCount() + ffn.parameterCount() + norm2.parameterCount()

    override fun parameterBreakdown(): Map<String, Long> {
        val map = mutableMapOf<String, Long>()
        map.putAll(selfAttn.parameterBreakdown())
        map.putAll(norm1.parameterBreakdown())
        map.putAll(ffn.parameterBreakdown())
        map.putAll(norm2.parameterBreakdown())
        return map
    }
}

class TransformerDecoderLayer(
    override val name: String,
    val dModel: Int,
    val nHeads: Int,
    val dFF: Int
) : ModelComponent {
    val selfAttn = MultiheadAttentionLayer("$name.self_attn", dModel, nHeads)
    val norm1 = LayerNormLayer("$name.norm1", dModel)
    val crossAttn = MultiheadAttentionLayer("$name.multihead_attn", dModel, nHeads)
    val norm2 = LayerNormLayer("$name.norm2", dModel)
    val ffn = FeedForwardLayer("$name.ffn", dModel, dFF)
    val norm3 = LayerNormLayer("$name.norm3", dModel)

    override fun parameterCount(): Long = (
        selfAttn.parameterCount() + norm1.parameterCount() +
        crossAttn.parameterCount() + norm2.parameterCount() +
        ffn.parameterCount() + norm3.parameterCount()
    )

    override fun parameterBreakdown(): Map<String, Long> {
        val map = mutableMapOf<String, Long>()
        map.putAll(selfAttn.parameterBreakdown())
        map.putAll(norm1.parameterBreakdown())
        map.putAll(crossAttn.parameterBreakdown())
        map.putAll(norm2.parameterBreakdown())
        map.putAll(ffn.parameterBreakdown())
        map.putAll(norm3.parameterBreakdown())
        return map
    }
}

class LinearProjectionLayer(
    override val name: String,
    val inFeatures: Int,
    val outFeatures: Int
) : ModelComponent {
    val weightSize: Long = outFeatures.toLong() * inFeatures
    val biasSize: Long = outFeatures.toLong()

    override fun parameterCount(): Long = weightSize + biasSize

    override fun parameterBreakdown(): Map<String, Long> = mapOf(
        "$name.weight" to weightSize,
        "$name.bias" to biasSize
    )
}

/**
 * Typed, instantiated Aeris Seq2Seq Transformer model.
 * Computes parameter counts directly from instantiated typed layers.
 */
class AerisTransformer(
    val config: TransformerConfig
) : ModelComponent {
    override val name: String = config.name

    val srcEmbed = EmbeddingLayer("src_embed", config.srcVocabSize, config.dModel)
    val tgtEmbed = EmbeddingLayer("tgt_embed", config.tgtVocabSize, config.dModel)
    val posEncoder = PositionalEncodingLayer("pos_encoder", config.maxLen, config.dModel)
    val posDecoder = PositionalEncodingLayer("pos_decoder", config.maxLen, config.dModel)

    val encoderLayers: List<TransformerEncoderLayer> = (0 until config.encoderLayers).map { i ->
        TransformerEncoderLayer("encoder.layers.$i", config.dModel, config.nHeads, config.dFF)
    }

    val decoderLayers: List<TransformerDecoderLayer> = (0 until config.decoderLayers).map { i ->
        TransformerDecoderLayer("decoder.layers.$i", config.dModel, config.nHeads, config.dFF)
    }

    val fcOut = LinearProjectionLayer("fc_out", config.dModel, config.tgtVocabSize)

    val components: List<ModelComponent> = listOf(
        srcEmbed,
        tgtEmbed,
        posEncoder,
        posDecoder
    ) + encoderLayers + decoderLayers + listOf(fcOut)

    override fun parameterCount(): Long = components.sumOf { it.parameterCount() }

    override fun parameterBreakdown(): Map<String, Long> {
        val map = mutableMapOf<String, Long>()
        components.forEach { map.putAll(it.parameterBreakdown()) }
        return map
    }
}

object StudentModelFactory {
    fun createStudentS(): AerisTransformer = AerisTransformer(TransformerConfig.STUDENT_S)
    fun createStudentM(): AerisTransformer = AerisTransformer(TransformerConfig.STUDENT_M)
    fun createStudentM75Baseline(): AerisTransformer = AerisTransformer(TransformerConfig.STUDENT_M75_BASELINE)
    fun createStudentM10(): AerisTransformer = AerisTransformer(TransformerConfig.STUDENT_M10)
}

