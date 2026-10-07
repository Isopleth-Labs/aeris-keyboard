package com.aeris.core.model.transliteration

import kotlinx.serialization.Serializable

/**
 * Controller-owned immutable request for transliteration evaluation.
 *
 * Invariant: [sessionGeneration], [compositionRevision], and [requestSequence] are owned
 * strictly by the session coordinator (InputSessionController), not the engine.
 */
@Serializable
data class TransliterationRequest(
    val sessionGeneration: Long,
    val compositionRevision: Long,
    val requestSequence: Long,
    val targetLanguage: TransliterationLanguage,
    val rawLatinInput: String,
    @kotlinx.serialization.Transient
    val touchSequence: List<com.aeris.core.model.touch.TouchObservation> = emptyList()
)
