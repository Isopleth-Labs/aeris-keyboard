package com.aeris.tools.pack

import com.aeris.engine.prediction.indic.IndicLookupNormalizationPolicy

data class LanguagePackCompilerConfig(
    val languageTag: String,
    val scriptTag: String,
    val normalizationPolicy: IndicLookupNormalizationPolicy = IndicLookupNormalizationPolicy.CANONICAL_PRESERVING,
    val minFrequency: Int = 1,
    val maxEntries: Int = 50000,
    val minBigramCount: Int = 2,
    val maxBigramNextWordsPerWord: Int = 5,
    val isCleanWord: (String) -> Boolean
) {
    companion object {
        val HINDI_CONFIG = LanguagePackCompilerConfig(
            languageTag = "hi-IN",
            scriptTag = "Deva",
            normalizationPolicy = IndicLookupNormalizationPolicy.CANONICAL_PRESERVING,
            minFrequency = 1,
            maxEntries = 50000,
            minBigramCount = 2,
            maxBigramNextWordsPerWord = 5,
            isCleanWord = { word ->
                com.aeris.engine.prediction.indic.IndicUnicodeNormalizer.isCleanDevanagariWord(word)
            }
        )
    }
}
