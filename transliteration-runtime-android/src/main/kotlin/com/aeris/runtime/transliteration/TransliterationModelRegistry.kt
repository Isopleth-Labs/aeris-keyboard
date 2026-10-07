package com.aeris.runtime.transliteration

/**
 * Registry of approved on-device transliteration model descriptors for Aeris.
 * Supports:
 * - hi-IN (Hindi Devanagari)
 * - mr-IN (Marathi Devanagari)
 * - gu-IN (Gujarati)
 * - pa-IN (Punjabi Gurmukhi)
 */
object TransliterationModelRegistry {
    const val HINDI_TAG = "hi-IN"
    const val MARATHI_TAG = "mr-IN"
    const val GUJARATI_TAG = "gu-IN"
    const val PUNJABI_TAG = "pa-IN"

    val HINDI_DESCRIPTOR = TransliterationModelDescriptor(
        languageTag = HINDI_TAG,
        script = "Deva",
        modelSource = RuntimeModelSource.Asset("models/transliteration/hi-IN.params"),
        sourceTokenizer = AsciiRuntimeTokenizer,
        targetTokenizer = DevanagariRuntimeTokenizer,
        decoderPolicy = RuntimeDecoderPolicy(maskBosVirama = true, maxDecodeLen = 16, beamWidth = 3, lengthPenaltyAlpha = 0.5),
        modelSha256 = "0ab592b0d3a621e6fd002ee5ade15f9792950f33356b25cfd5211479a2b462e8",
        canonicalFingerprint = "04b0fe9caa9e2f5224229e03df7320861a00df42cd0d7799dd5a68386916777e",
        modelVersion = "hi-v2-m75-step4250",
        candidateCount = 4
    )

    val MARATHI_DESCRIPTOR = TransliterationModelDescriptor(
        languageTag = MARATHI_TAG,
        script = "Deva",
        modelSource = RuntimeModelSource.Asset("models/transliteration/mr-IN.params"),
        sourceTokenizer = AsciiRuntimeTokenizer,
        targetTokenizer = DevanagariRuntimeTokenizer,
        decoderPolicy = RuntimeDecoderPolicy(maskBosVirama = true, maxDecodeLen = 16, beamWidth = 3, lengthPenaltyAlpha = 0.5),
        modelSha256 = "732b106967becc203dfe81b78480fabe1adbf0c974164cd3a8eb2d4f28d517dc",
        canonicalFingerprint = "mr-in-step500-candidate",
        modelVersion = "mr-transfer-m75-step500",
        candidateCount = 4
    )

    val GUJARATI_DESCRIPTOR = TransliterationModelDescriptor(
        languageTag = GUJARATI_TAG,
        script = "Gujr",
        modelSource = RuntimeModelSource.Asset("models/transliteration/gu-IN.params"),
        sourceTokenizer = AsciiRuntimeTokenizer,
        targetTokenizer = GujaratiRuntimeTokenizer,
        decoderPolicy = RuntimeDecoderPolicy(maskBosVirama = true, maxDecodeLen = 16, beamWidth = 3, lengthPenaltyAlpha = 0.5, promptBosCount = 2),
        modelSha256 = "35f4754252352be94e47bcadfac292aad77f00a7d903a948db6e9002f969a85a",
        canonicalFingerprint = "gu-in-step500-authority",
        modelVersion = "gu-transfer-m75-step500",
        candidateCount = 4
    )

    val PUNJABI_DESCRIPTOR = TransliterationModelDescriptor(
        languageTag = PUNJABI_TAG,
        script = "Guru",
        modelSource = RuntimeModelSource.Asset("models/transliteration/pa-IN.params"),
        sourceTokenizer = AsciiRuntimeTokenizer,
        targetTokenizer = GurmukhiRuntimeTokenizer,
        decoderPolicy = RuntimeDecoderPolicy(maskBosVirama = true, maxDecodeLen = 16, beamWidth = 3, lengthPenaltyAlpha = 0.5, promptBosCount = 2),
        modelSha256 = "af870db238b30e0a5eb1626716f8346179a08cbd7a8e745fee745a11338a1917",
        canonicalFingerprint = "pa-in-step500-authority",
        modelVersion = "pa-transfer-m75-step500",
        candidateCount = 4
    )

    private val registry = mapOf(
        HINDI_TAG to HINDI_DESCRIPTOR,
        MARATHI_TAG to MARATHI_DESCRIPTOR,
        GUJARATI_TAG to GUJARATI_DESCRIPTOR,
        PUNJABI_TAG to PUNJABI_DESCRIPTOR
    )

    fun getDescriptor(languageTag: String): TransliterationModelDescriptor? = registry[languageTag]

    fun getAllDescriptors(): List<TransliterationModelDescriptor> = registry.values.toList()

    fun isSupported(languageTag: String): Boolean = registry.containsKey(languageTag)
}
