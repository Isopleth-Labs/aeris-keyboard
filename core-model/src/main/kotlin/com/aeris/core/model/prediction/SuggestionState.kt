package com.aeris.core.model.prediction

import kotlinx.serialization.Serializable

@Serializable
data class SuggestionState(
    val candidates: List<PredictionCandidate> = emptyList(),
    val composingPrefix: String = "",
    val isVisible: Boolean = false,
    val sessionGeneration: Long = 0L,
    val compositionRevision: Long = 0L
) {
    companion object {
        val Idle = SuggestionState()
    }
}
