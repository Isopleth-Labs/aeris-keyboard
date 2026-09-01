package com.aeris.core.model.prediction

data class PredictionRequest(
    val sessionGeneration: Long,
    val compositionRevision: Long,
    val requestSequence: Long,
    val composingPrefix: String,
    val precedingWords: List<String> = emptyList(),
    val languageTag: String = "en",
    val isSensitiveContext: Boolean = false
)
