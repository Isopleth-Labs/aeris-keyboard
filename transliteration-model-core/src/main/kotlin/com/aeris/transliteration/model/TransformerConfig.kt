package com.aeris.transliteration.model

import kotlinx.serialization.Serializable

@Serializable
data class TransformerConfig(
    val name: String,
    val dModel: Int,
    val nHeads: Int,
    val dFF: Int,
    val encoderLayers: Int,
    val decoderLayers: Int,
    val srcVocabSize: Int = 64,
    val tgtVocabSize: Int = 128,
    val maxLen: Int = 64,
    val dropout: Float = 0.1f
) {
    companion object {
        const val DEFAULT_SRC_VOCAB_SIZE = 64
        const val DEFAULT_TGT_VOCAB_SIZE = 128
        const val DEFAULT_MAX_LEN = 64
        const val PAD_TOKEN_ID = 0
        const val BOS_TOKEN_ID = 1
        const val EOS_TOKEN_ID = 2

        val STUDENT_S = TransformerConfig(
            name = "aeris_hindi_student_s",
            dModel = 128,
            nHeads = 4,
            dFF = 512,
            encoderLayers = 3,
            decoderLayers = 3,
            srcVocabSize = 64,
            tgtVocabSize = 128,
            maxLen = 64
        )

        val STUDENT_M75_BASELINE = TransformerConfig(
            name = "aeris_hindi_student_m75_baseline",
            dModel = 256,
            nHeads = 4,
            dFF = 1024,
            encoderLayers = 4,
            decoderLayers = 4,
            srcVocabSize = 64,
            tgtVocabSize = 128,
            maxLen = 64
        )

        val STUDENT_M = STUDENT_M75_BASELINE

        val STUDENT_M10 = TransformerConfig(
            name = "aeris_hindi_student_m10",
            dModel = 256,
            nHeads = 4,
            dFF = 1536,
            encoderLayers = 4,
            decoderLayers = 4,
            srcVocabSize = 64,
            tgtVocabSize = 128,
            maxLen = 64
        )
    }
}
