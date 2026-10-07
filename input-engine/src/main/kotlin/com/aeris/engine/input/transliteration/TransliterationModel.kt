package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage

/**
 * Pluggable language-specific transliteration model interface.
 *
 * Each language implementation (e.g. [HindiTransliterationModel], and future
 * Marathi/Gujarati/Punjabi models) provides:
 * - Full-word candidate generation and ranking for completed/sub-word tokens.
 * - Deterministic incremental prefix conversion for real-time live composing display.
 */
interface TransliterationModel {

    /**
     * Canonical language identity handled by this model.
     */
    val language: TransliterationLanguage

    /**
     * Translates a complete or in-progress [rawLatinInput] token into ranked transliteration candidates.
     *
     * @param rawLatinInput The raw Latin token (e.g. "bharat").
     * @return Ordered candidates with top candidate at index 0.
     */
    fun transliterate(rawLatinInput: String): List<TransliterationCandidate>

    /**
     * Translates [rawLatinInput] with preceding native context tokens for disambiguation.
     */
    fun transliterate(
        rawLatinInput: String,
        precedingWords: List<String>
    ): List<TransliterationCandidate> = transliterate(rawLatinInput)

    /**
     * Computes the immediate visual script text for an in-progress keystroke sequence.
     *
     * @param rawLatinPrefix The current in-flight Latin buffer (e.g. "bh").
     * @return The canonical script rendering for live composing text (e.g. "भ").
     */
    fun transliteratePrefix(rawLatinPrefix: String): String
}
