package com.aeris.runtime.transliteration

/**
 * Audit telemetry captured during autoregressive decoding.
 */
data class DecoderExecutionAudit(
    val forwardInvocationCountPerWord: Int,
    val decoderStepsPerWord: Int,
    val activeBeamsPerStep: List<Int>,
    val batchedBeamForward: Boolean,
    val beamExpansionCount: Int,
    val distinctFinalBeamHypotheses: Int,
    val batchShapesPerStep: List<String>
)
