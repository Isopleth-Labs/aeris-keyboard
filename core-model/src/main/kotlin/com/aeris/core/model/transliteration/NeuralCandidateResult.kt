package com.aeris.core.model.transliteration

import kotlinx.serialization.Serializable

/**
 * Single candidate produced by a neural or hybrid candidate generator.
 *
 * [confidenceScore]: 0..255 integer log-probability / confidence score.
 */
@Serializable
data class NeuralCandidate(
    val text: String,
    val confidenceScore: Int
)

/**
 * Asynchronous inference result carrying original request coordinates.
 *
 * Invariant: Must strictly match the active controller's [sessionGeneration],
 * [compositionRevision], [requestSequence], and [targetLanguage].
 * Outdated results must be dropped with zero UI side effects.
 */
@Serializable
data class NeuralCandidateResult(
    val sessionGeneration: Long,
    val compositionRevision: Long,
    val requestSequence: Long,
    val targetLanguage: TransliterationLanguage,
    val rawLatinInput: String,
    val candidates: List<NeuralCandidate>
)
