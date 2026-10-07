package com.aeris.core.model.transliteration

import kotlinx.serialization.Serializable

/**
 * Result of transliteration evaluation carrying the originating request coordinates.
 *
 * Invariant: Must match current controller sessionGeneration, compositionRevision,
 * requestSequence, and targetLanguage to be accepted.
 */
@Serializable
data class TransliterationResult(
    val sessionGeneration: Long,
    val compositionRevision: Long,
    val requestSequence: Long,
    val targetLanguage: TransliterationLanguage,
    val rawLatinInput: String,
    val resolvedScriptText: String,
    val candidateAlternatives: List<TransliterationCandidate>,
    val isComposing: Boolean
)
