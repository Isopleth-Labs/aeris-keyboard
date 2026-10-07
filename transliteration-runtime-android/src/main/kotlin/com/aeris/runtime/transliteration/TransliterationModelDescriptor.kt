package com.aeris.runtime.transliteration

/**
 * Generic language-independent descriptor contract for an on-device transliteration model.
 */
data class TransliterationModelDescriptor(
    val languageTag: String,
    val script: String,
    val modelSource: RuntimeModelSource,
    val sourceTokenizer: RuntimeTokenizer,
    val targetTokenizer: RuntimeTokenizer,
    val decoderPolicy: RuntimeDecoderPolicy,
    val modelSha256: String,
    val canonicalFingerprint: String,
    val modelVersion: String,
    val candidateCount: Int = 4
) {
    /**
     * Resolves the script-specific virama token ID directly from the target tokenizer.
     * Prevents hardcoded control-token IDs in decoder logic.
     */
    val resolvedViramaTokenId: Int
        get() = targetTokenizer.viramaTokenId()
}
