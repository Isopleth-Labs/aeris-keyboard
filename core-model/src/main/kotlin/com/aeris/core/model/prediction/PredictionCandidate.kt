package com.aeris.core.model.prediction

import kotlinx.serialization.Serializable

@Serializable
data class PredictionCandidate(
    val displayText: String,
    val commitText: String,
    val kind: CandidateKind,
    val source: String,
    val score: Int,
    val languageTag: String = "en",
    val replacementSpanLength: Int = 0
)
