package com.aeris.runtime.transliteration

/**
 * Autoregressive decoding configuration for on-device inference.
 * Control-token IDs (e.g. virama) are resolved dynamically from the target tokenizer.
 */
data class RuntimeDecoderPolicy(
    val maskBosVirama: Boolean = true,
    val maxDecodeLen: Int = 16,
    val beamWidth: Int = 3,
    val lengthPenaltyAlpha: Double = 0.5,
    val promptBosCount: Int = 1
) {
    init {
        require(promptBosCount in 1..2) {
            "Unsupported promptBosCount: $promptBosCount (must be 1 or 2)"
        }
    }
}
