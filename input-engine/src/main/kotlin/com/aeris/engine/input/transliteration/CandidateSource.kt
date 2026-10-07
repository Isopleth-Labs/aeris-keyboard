package com.aeris.engine.input.transliteration

/**
 * Candidate source provenance for the transliteration pipeline
 * (HINDI_DECODER_V2 Component 4).
 *
 * Every candidate in the [CandidateLattice] tracks which sources contributed
 * evidence for it. A single Devanagari candidate may be supported by multiple
 * sources (e.g. both lexicon and neural beam produce "भारत" for "bharat").
 */
enum class CandidateSource {
    /** Exact match from production AERX packed lexicon. */
    EXACT_LEXICON,

    /** Match via [RomanInputNormalizer] variant of user input. */
    ROMAN_VARIANT,

    /** Match from the proper-name/place entity lexicon. */
    PROPER_NAME,

    /** Candidate from neural beam search (ONNX model). */
    NEURAL_BEAM,

    /** Candidate from [RomanErrorChannel] typo correction. */
    ERROR_CHANNEL,

    /** Candidate from [RomanPhonologicalCandidateGenerator]. */
    PHONOLOGICAL,

    /** Candidate from Akshara state-machine algorithmic fallback. */
    AKSHARA_FALLBACK,

    /** Candidate from [ColloquialVariantGenerator] transformations. */
    COLLOQUIAL_VARIANT,

    /** Candidate from [ChatAbbreviationGenerator] expansions. */
    CHAT_ABBREVIATION,

    /** Raw Latin input preserved for Hinglish code-switch. */
    RAW_LATIN,

    /** Candidate generated via spatial touch evidence and alternative Roman hypotheses. */
    SPATIAL_TOUCH,

    /** Candidate generated via [UnknownNamePhoneticGenerator] for unseen proper names. */
    UNKNOWN_NAME_PHONETIC
}
