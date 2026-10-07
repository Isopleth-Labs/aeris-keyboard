package com.aeris.engine.input.transliteration

import java.text.Normalizer

/**
 * Unified candidate lattice for the transliteration pipeline
 * (HINDI_DECODER_V2 Component 4).
 *
 * Merges candidates from all sources (lexicon, neural, error-channel,
 * proper-name, phonological, Akshara fallback) into a single structure
 * for deterministic ranking by [ContextualHindiRanker].
 *
 * Key Invariants:
 * 1. Same Devanagari text from different sources is deduplicated but retains
 *    combined evidence (merged source set, maximum scores).
 * 2. Provenance is never lost — every candidate tracks its contributing sources.
 * 3. All text is NFC-normalized before insertion.
 * 4. Thread-safe for single-writer usage (one keypress at a time).
 */
class CandidateLattice {

    private val entries = LinkedHashMap<String, LatticeCandidate>(16)

    /**
     * A candidate in the lattice with multi-signal scoring metadata.
     *
     * @param text NFC-normalized Devanagari (or Latin for code-switch) text.
     * @param sources All sources that contributed this candidate.
     * @param lexicalFrequency Corpus frequency rank (lower = more frequent).
     * @param lexicalConfidence Lexicon confidence score (0-255).
     * @param neuralRank Position in neural beam (0 = top-1, -1 = not from neural).
     * @param neuralScore Neural confidence score (0-255).
     * @param romanEditCost Edit distance cost from error channel (0.0 = exact match).
     * @param contextScore Contextual n-gram score (computed by ranker).
     * @param codeSwitchScore Code-switch prior score (computed by ranker).
     * @param phonologicalScore Score from phonological hypothesis generator.
     * @param aksharaScore Score from Akshara fallback.
     * @param finalScore Composite score computed by ranker (initially 0).
     */
    data class LatticeCandidate(
        val text: String,
        val sources: MutableSet<CandidateSource> = mutableSetOf(),
        var lexicalFrequency: Int = 0,
        var lexicalConfidence: Int = 0,
        var neuralRank: Int = -1,
        var neuralScore: Int = 0,
        var romanEditCost: Float = 0f,
        var spatialCost: Float = 0f,
        var phoneticCost: Float = 0f,
        var contextScore: Float = 0f,
        var codeSwitchScore: Float = 0f,
        var phonologicalScore: Int = 0,
        var aksharaScore: Int = 0,
        var isCanonicalLexiconEntry: Boolean = false,
        var lexiconVariantOrdinal: Int = -1,
        var finalScore: Float = 0f
    )

    /**
     * Add or merge a candidate into the lattice.
     *
     * If the same NFC-normalized text already exists, the source is added
     * and score fields are merged (maximum wins for most signals).
     */
    fun addCandidate(
        text: String,
        source: CandidateSource,
        lexicalFrequency: Int = 0,
        lexicalConfidence: Int = 0,
        neuralRank: Int = -1,
        neuralScore: Int = 0,
        romanEditCost: Float = 0f,
        spatialCost: Float = 0f,
        phoneticCost: Float = 0f,
        phonologicalScore: Int = 0,
        aksharaScore: Int = 0,
        isCanonicalLexiconEntry: Boolean = false,
        lexiconVariantOrdinal: Int = -1
    ) {
        val normalized = Normalizer.normalize(text.trim(), Normalizer.Form.NFC)
        if (normalized.isEmpty()) return

        val existing = entries[normalized]
        if (existing != null) {
            // Merge: add source, take maximum of each signal
            existing.sources.add(source)
            existing.lexicalFrequency = maxOf(existing.lexicalFrequency, lexicalFrequency)
            existing.lexicalConfidence = maxOf(existing.lexicalConfidence, lexicalConfidence)
            if (isCanonicalLexiconEntry) existing.isCanonicalLexiconEntry = true
            if (lexiconVariantOrdinal >= 0 && (existing.lexiconVariantOrdinal < 0 || lexiconVariantOrdinal < existing.lexiconVariantOrdinal)) {
                existing.lexiconVariantOrdinal = lexiconVariantOrdinal
            }
            if (neuralRank >= 0 && (existing.neuralRank < 0 || neuralRank < existing.neuralRank)) {
                existing.neuralRank = neuralRank
            }
            existing.neuralScore = maxOf(existing.neuralScore, neuralScore)
            // For error cost, take the minimum (best correction)
            if (romanEditCost > 0f && (existing.romanEditCost == 0f || romanEditCost < existing.romanEditCost)) {
                existing.romanEditCost = romanEditCost
            }
            // For spatial cost, take the minimum (best spatial alignment)
            if (spatialCost > 0f && (existing.spatialCost == 0f || spatialCost < existing.spatialCost)) {
                existing.spatialCost = spatialCost
            }
            // For unknown-name phonetic cost, take the minimum (best phonetic fit)
            if (phoneticCost > 0f && (existing.phoneticCost == 0f || phoneticCost < existing.phoneticCost)) {
                existing.phoneticCost = phoneticCost
            }
            existing.phonologicalScore = maxOf(existing.phonologicalScore, phonologicalScore)
            existing.aksharaScore = maxOf(existing.aksharaScore, aksharaScore)
        } else {
            entries[normalized] = LatticeCandidate(
                text = normalized,
                sources = mutableSetOf(source),
                lexicalFrequency = lexicalFrequency,
                lexicalConfidence = lexicalConfidence,
                neuralRank = neuralRank,
                neuralScore = neuralScore,
                romanEditCost = romanEditCost,
                spatialCost = spatialCost,
                phoneticCost = phoneticCost,
                phonologicalScore = phonologicalScore,
                aksharaScore = aksharaScore,
                isCanonicalLexiconEntry = isCanonicalLexiconEntry,
                lexiconVariantOrdinal = lexiconVariantOrdinal
            )
        }
    }

    /** Get all candidates in insertion order. */
    fun candidates(): List<LatticeCandidate> = entries.values.toList()

    /** Number of unique candidates in the lattice. */
    val size: Int get() = entries.size

    /** True if the lattice has no candidates. */
    val isEmpty: Boolean get() = entries.isEmpty()

    /** Clear all candidates (for reuse across keypresses). */
    fun clear() = entries.clear()

    /** Check if a specific text is already in the lattice. */
    fun contains(text: String): Boolean {
        val normalized = Normalizer.normalize(text.trim(), Normalizer.Form.NFC)
        return entries.containsKey(normalized)
    }

    /** Get a specific candidate by text, or null. */
    fun get(text: String): LatticeCandidate? {
        val normalized = Normalizer.normalize(text.trim(), Normalizer.Form.NFC)
        return entries[normalized]
    }
}
