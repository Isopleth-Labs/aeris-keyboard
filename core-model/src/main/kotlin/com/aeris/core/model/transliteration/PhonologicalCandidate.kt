package com.aeris.core.model.transliteration

/**
 * Evidence flags describing which phonological patterns were applied
 * to generate a candidate hypothesis.
 *
 * These are informational signals for the deterministic ranker,
 * NOT authoritative rules. The ranker combines phonological evidence
 * with neural, curated lexicon, frequency, and context signals.
 */
enum class PhonologicalEvidence {
    /** Vowel nasalization hypothesis: V+n+stop → anusvara on vowel (e.g. gandu → गां...) */
    NASALIZED_VOWEL_HYPOTHESIS,

    /** Consonant-position nasal hypothesis: n before stop → anusvara (e.g. bandar → बंदर) */
    CONSONANT_NASAL_HYPOTHESIS,

    /** Long vowel hypothesis: aa/ee/oo/uu → long matra (e.g. kaam → काम) */
    LONG_VOWEL_HYPOTHESIS,

    /** Short vowel hypothesis: single a/i/u → short matra (e.g. guru → गुरु) */
    SHORT_VOWEL_HYPOTHESIS,

    /** Aspiration cluster match: kh/gh/ch/jh/th/dh/ph/bh detected */
    ASPIRATION_MATCH,

    /** Consonant cluster match: recognized cluster pattern */
    CLUSTER_MATCH,

    /** Chandrabindu nasalization: nasal vowel with chandrabindu (e.g. haan → हाँ) */
    CHANDRABINDU_HYPOTHESIS,

    /** Retroflex consonant hypothesis: d/t in colloquial context may be retroflex */
    RETROFLEX_HYPOTHESIS,

    /** Base Akshara algorithmic output (no phonological transformation applied) */
    AKSHARA_BASE
}

/**
 * A candidate transliteration hypothesis produced by the phonological
 * candidate generator.
 *
 * Invariants:
 * - [text] is NFC-normalized Devanagari.
 * - [evidenceFlags] describes which phonological rules produced this hypothesis.
 * - [phonologicalScore] is a deterministic integer (0..100) representing the
 *   phonological plausibility of this interpretation.
 * - The generator NEVER destructively rewrites the rawLatinInput.
 */
data class PhonologicalCandidate(
    val text: String,
    val evidenceFlags: Set<PhonologicalEvidence>,
    val phonologicalScore: Int
)
