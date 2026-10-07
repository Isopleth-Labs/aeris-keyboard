package com.aeris.core.model.prediction

data class AutocorrectTransaction(
    val originalToken: String,
    val correctedToken: String,
    val separator: String,
    val sessionGeneration: Long,
    val compositionRevision: Long,
    val timestamp: Long = System.currentTimeMillis()
)
