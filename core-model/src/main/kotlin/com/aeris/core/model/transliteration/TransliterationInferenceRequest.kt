package com.aeris.core.model.transliteration

import kotlinx.serialization.Serializable

/**
 * Asynchronous, cancellable request for neural candidate generation.
 *
 * Invariants:
 * - [sessionGeneration], [compositionRevision], and [requestSequence] are frozen controller-owned
 *   lifecycle coordinates used to identify and drop stale results.
 * - [precedingWords] provides contextual tokens for native-language disambiguation.
 */
@Serializable
data class TransliterationInferenceRequest(
    val sessionGeneration: Long,
    val compositionRevision: Long,
    val requestSequence: Long,
    val targetLanguage: TransliterationLanguage,
    val rawLatinInput: String,
    val precedingWords: List<String> = emptyList(),
    val topK: Int = 4
)
