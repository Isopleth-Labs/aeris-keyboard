package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage

/**
 * Generic multilingual state model output emitted by [MultilingualTransliterationEngine].
 *
 * Adheres strictly to engine-neutral naming:
 * - [rawLatinInput]: Exact ASCII keystrokes typed by user (e.g. "bharat").
 * - [currentLanguage]: Active language identity (e.g. [TransliterationLanguage.HINDI]).
 * - [languageConfidence]: Confidence score in [0.0, 1.0].
 * - [resolvedScriptText]: Displayed active composing text (e.g. "भारत").
 * - [candidateAlternatives]: Full ranked candidates available for the suggestion rail.
 * - [compositionRevision]: Monotonically increasing revision counter for async staleness guards.
 * - [isComposing]: Whether an active transliteration session is in flight.
 */
data class TransliterationOutput(
    val rawLatinInput: String,
    val currentLanguage: TransliterationLanguage,
    val languageConfidence: Float,
    val resolvedScriptText: String,
    val candidateAlternatives: List<TransliterationCandidate>,
    val compositionRevision: Long,
    val isComposing: Boolean
) {
    companion object {
        fun empty(language: TransliterationLanguage = TransliterationLanguage.HINDI, revision: Long = 0L) = TransliterationOutput(
            rawLatinInput = "",
            currentLanguage = language,
            languageConfidence = 1.0f,
            resolvedScriptText = "",
            candidateAlternatives = emptyList(),
            compositionRevision = revision,
            isComposing = false
        )
    }
}

/**
 * Result of committing an in-flight transliteration at a word or sentence boundary.
 *
 * Invariant: Commits the authoritative [displayedScriptText] that was visible to the user
 * at boundary event time.
 */
data class TransliterationBoundaryResult(
    val textToCommit: String,
    val separatorToCommit: String,
    val candidatesToClear: Boolean = true
)
