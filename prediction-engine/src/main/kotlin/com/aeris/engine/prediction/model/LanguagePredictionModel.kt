package com.aeris.engine.prediction.model

import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionLanguage
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.engine.prediction.autocorrect.AutocorrectCandidate

/**
 * Common platform-neutral interface for language-specific prediction models in Aeris.
 */
interface LanguagePredictionModel {
    val language: PredictionLanguage
    val languageTag: String get() = language.standardTag

    /**
     * Generates prefix completions ordered deterministically by model score.
     */
    fun predictCompletions(
        prefix: String,
        precedingWords: List<String>,
        policy: PredictionPolicy,
        limit: Int = 6
    ): List<PredictionCandidate>

    /**
     * Generates prefix completions with sequence-level spatial touch evidence.
     * Default implementation delegates to [predictCompletions].
     */
    fun predictCompletionsWithTouch(
        prefix: String,
        precedingWords: List<String>,
        policy: PredictionPolicy,
        touchSequence: List<com.aeris.core.model.touch.TouchObservation>,
        limit: Int = 6
    ): List<PredictionCandidate> {
        return predictCompletions(prefix, precedingWords, policy, limit)
    }

    /**
     * Generates next-word predictions given preceding completed tokens.
     */
    fun predictNextWords(
        precedingWords: List<String>,
        policy: PredictionPolicy,
        limit: Int = 3
    ): List<PredictionCandidate>

    /**
     * Evaluates whether a committed token should be autocorrected.
     */
    fun evaluateWordCommit(
        token: String,
        policy: PredictionPolicy
    ): AutocorrectCandidate?

    /**
     * Returns true if the word exists in the language's static lexicon.
     */
    fun isKnownWord(word: String): Boolean

    /**
     * Returns the unigram frequency of the word (0..255).
     */
    fun getWordFrequency(word: String): Int
}
