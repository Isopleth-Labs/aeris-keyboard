package com.aeris.engine.prediction.lm

/**
 * Production-grade loader for the compiled Hindi sparse bigram model (`hi_bigram.bin`).
 *
 * Employs zero-parsing binary stream deserialization (AERB v1).
 */
object HindiBigramData {

    private const val RESOURCE_PATH = "/com/aeris/engine/prediction/lexicon/hindi/hi_bigram.bin"

    @Volatile
    private var cachedModel: SparseBigramModel? = null

    fun getBigramModel(): SparseBigramModel {
        return cachedModel ?: synchronized(this) {
            cachedModel ?: loadModelFromResource().also { cachedModel = it }
        }
    }

    private fun loadModelFromResource(): SparseBigramModel {
        val stream = HindiBigramData::class.java.getResourceAsStream(RESOURCE_PATH)
            ?: return SparseBigramModel(emptyMap(), languageTag = "hi-IN")

        return stream.use {
            SparseBigramModel.fromBinaryStream(it, languageTag = "hi-IN")
        }
    }
}
