package com.aeris.core.model.prediction

import com.aeris.core.model.touch.TouchObservation

data class PredictionRequest(
    val sessionGeneration: Long,
    val compositionRevision: Long,
    val requestSequence: Long,
    val composingPrefix: String,
    val precedingWords: List<String> = emptyList(),
    val policy: PredictionPolicy = PredictionPolicy.Default,
    val explicitCandidates: List<PredictionCandidate> = emptyList(),
    val touchSequence: List<TouchObservation> = emptyList()
)
