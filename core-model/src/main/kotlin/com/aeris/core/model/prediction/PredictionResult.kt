package com.aeris.core.model.prediction

data class PredictionResult(
    val sessionGeneration: Long,
    val compositionRevision: Long,
    val requestSequence: Long,
    val candidates: List<PredictionCandidate>
) {
    companion object {
        fun empty(sessionGeneration: Long = 0L, compositionRevision: Long = 0L, requestSequence: Long = 0L) =
            PredictionResult(
                sessionGeneration = sessionGeneration,
                compositionRevision = compositionRevision,
                requestSequence = requestSequence,
                candidates = emptyList()
            )
    }
}
