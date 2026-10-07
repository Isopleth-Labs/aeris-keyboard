package com.aeris.runtime.transliteration

import java.util.concurrent.atomic.AtomicInteger

/**
 * Transliteration Candidate Merger.
 *
 * Implements deterministic candidate merging policies combining local lexicon entries
 * with neural beam search hypotheses.
 *
 * Safety & Behavioral Contracts:
 * 1. LEXICON_MISS: Neural candidates returned 100% unaltered. Parity guaranteed.
 * 2. LEXICON_UNIQUE_HIGH_CONFIDENCE: Supports two offline policies:
 *    - LEXICON_PIN_TOP1: Dominant lexicon target promoted to rank 1; neural candidates fill remaining slots.
 *    - LEXICON_INSERT_TOP3_WITH_NEURAL: Lexicon target is prominently inserted in Top-3 without overriding
 *      neural top-1 unless neural agreement or high confidence applies.
 * 3. LEXICON_AMBIGUOUS: If any plausible lexicon target exists in neural beam, that target is boosted;
 *    otherwise neural top-1 is preserved at rank 1, and top lexicon target is presented alongside.
 *    Neural top-1 is never destructively overwritten when ambiguous keys disagree.
 * 4. Candidate Hygiene: Rejects structurally malformed candidates (e.g. beginning with an isolated
 *    combining vowel sign / matra or virama or nukta) and deduplicates identical native forms.
 * 5. User Choice Invariant: Raw Roman input is never forcibly committed; user can always select alternatives.
 */

enum class LexiconMergePolicy {
    LEXICON_PIN_TOP1,
    LEXICON_INSERT_TOP3_WITH_NEURAL
}

object TransliterationCandidateMerger {

    val malformedCandidateFilterCount = AtomicInteger(0)

    /**
     * Checks whether a Devanagari string is structurally malformed at its start.
     * (e.g. starting with dependent vowel signs \u093E..\u094F, \u0955..\u0957, \u0962..\u0963,
     * virama \u094D, or nukta \u093C).
     */
    fun isMalformedDevanagari(cand: String): Boolean {
        if (cand.isEmpty()) return true
        val firstChar = cand[0]
        if (firstChar in '\u093E'..'\u094F' ||
            firstChar in '\u0955'..'\u0957' ||
            firstChar in '\u0962'..'\u0963' ||
            firstChar == '\u093C' ||
            firstChar == '\u094D'
        ) {
            return true
        }
        return false
    }

    /**
     * Filters and deduplicates candidates.
     */
    fun sanitizeCandidates(candidates: List<String>): List<String> {
        val clean = ArrayList<String>(candidates.size)
        for (c in candidates) {
            val trimmed = c.trim()
            if (trimmed.isEmpty()) continue
            if (isMalformedDevanagari(trimmed)) {
                malformedCandidateFilterCount.incrementAndGet()
                continue
            }
            if (!clean.contains(trimmed)) {
                clean.add(trimmed)
            }
        }
        return clean
    }

    fun merge(
        romanRaw: String,
        neuralCandidates: List<String>,
        lexiconEntry: LexiconEntry?,
        policy: LexiconMergePolicy = LexiconMergePolicy.LEXICON_PIN_TOP1,
        maxCandidates: Int = 3,
        enableCandidateHygiene: Boolean = false
    ): List<String> {
        val effectiveNeural = if (enableCandidateHygiene) sanitizeCandidates(neuralCandidates) else neuralCandidates

        if (lexiconEntry == null || lexiconEntry.confidenceClass == LexiconConfidenceClass.LEXICON_MISS) {
            return effectiveNeural.take(maxCandidates)
        }

        val result = ArrayList<String>(maxCandidates)

        when (lexiconEntry.confidenceClass) {
            LexiconConfidenceClass.LEXICON_UNIQUE_HIGH_CONFIDENCE -> {
                val dominantTarget = lexiconEntry.candidates.firstOrNull()?.nativeTarget
                val cleanDominant = if (dominantTarget != null) {
                    if (enableCandidateHygiene && isMalformedDevanagari(dominantTarget)) null else dominantTarget
                } else null

                when (policy) {
                    LexiconMergePolicy.LEXICON_PIN_TOP1 -> {
                        if (cleanDominant != null) {
                            result.add(cleanDominant)
                        }
                        for (cand in effectiveNeural) {
                            if (cand != cleanDominant && !result.contains(cand)) {
                                result.add(cand)
                            }
                            if (result.size >= maxCandidates) break
                        }
                    }
                    LexiconMergePolicy.LEXICON_INSERT_TOP3_WITH_NEURAL -> {
                        val topNeural = effectiveNeural.firstOrNull()
                        if (cleanDominant != null && cleanDominant == topNeural) {
                            // Perfect agreement: dominant target at rank 1
                            result.add(cleanDominant)
                            for (cand in effectiveNeural) {
                                if (!result.contains(cand)) result.add(cand)
                                if (result.size >= maxCandidates) break
                            }
                        } else if (cleanDominant != null && effectiveNeural.contains(cleanDominant)) {
                            // Dominant target supported in neural top-3: promote to rank 1
                            result.add(cleanDominant)
                            for (cand in effectiveNeural) {
                                if (!result.contains(cand)) result.add(cand)
                                if (result.size >= maxCandidates) break
                            }
                        } else {
                            // Neural top-1 disagrees and dominant target absent from neural beam:
                            // Keep neural top-1 at rank 1, insert dominant lexicon target at rank 2
                            if (topNeural != null) result.add(topNeural)
                            if (cleanDominant != null && !result.contains(cleanDominant)) result.add(cleanDominant)
                            for (cand in effectiveNeural) {
                                if (!result.contains(cand)) result.add(cand)
                                if (result.size >= maxCandidates) break
                            }
                        }
                    }
                }
            }
            LexiconConfidenceClass.LEXICON_AMBIGUOUS -> {
                // Phase 3F-B Policy: For LEXICON_AMBIGUOUS_OR_LOW_CONFIDENCE, preserve raw neural Top-1 unconditionally.
                // Lexicon candidates may affect ranks 2-3 only.
                val topNeural = effectiveNeural.firstOrNull()
                if (topNeural != null) {
                    result.add(topNeural)
                }

                // Lexicon candidate at rank 2/3
                val topLexicon = lexiconEntry.candidates.firstOrNull()?.nativeTarget
                if (topLexicon != null && !result.contains(topLexicon)) {
                    result.add(topLexicon)
                }

                for (cand in effectiveNeural) {
                    if (!result.contains(cand)) {
                        result.add(cand)
                    }
                    if (result.size >= maxCandidates) break
                }

                if (result.size < maxCandidates) {
                    for (cand in lexiconEntry.candidates) {
                        if (!result.contains(cand.nativeTarget)) {
                            result.add(cand.nativeTarget)
                        }
                        if (result.size >= maxCandidates) break
                    }
                }
            }
            LexiconConfidenceClass.LEXICON_MISS -> {
                return effectiveNeural.take(maxCandidates)
            }
        }

        return result.take(maxCandidates)
    }
}
