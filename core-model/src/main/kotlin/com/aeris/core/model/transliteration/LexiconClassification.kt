package com.aeris.core.model.transliteration

/**
 * Classification for curated lexicon entries governing candidate ranking influence.
 */
enum class LexiconClassification {
    /**
     * Unambiguous high-confidence entry (e.g. "accha" -> "अच्छा", "bohot" -> "बहुत").
     * Receives high additive bonus in deterministic ranking without obliterating context signals.
     */
    VERIFIED_UNAMBIGUOUS_BONUS,

    /**
     * Context-sensitive Roman token (e.g. "main" -> "मैं" vs "मैन", "kal" -> "कल" vs "काल").
     * Provides moderate curated bonus, letting context & frequency determine the winner.
     */
    CONTEXTUAL_BONUS,

    /**
     * Secondary spelling or lower-ranked alternative.
     */
    ALTERNATIVE_ONLY,

    /**
     * Explicitly verified hard override (rare, for extreme exceptions).
     */
    VERIFIED_UNAMBIGUOUS_OVERRIDE
}
