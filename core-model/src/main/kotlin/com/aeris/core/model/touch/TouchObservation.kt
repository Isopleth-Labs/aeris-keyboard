package com.aeris.core.model.touch

import com.aeris.core.model.geometry.AerisPoint
import com.aeris.core.model.key.CompiledKey

import com.aeris.core.model.key.KeyId

/**
 * Spatial evidence for an individual touch event over plausible intended keys.
 */
data class KeySpatialLikelihood(
    val key: CompiledKey,
    val logLikelihood: Float,
    val normalizedProbability: Float,
    val spatialCost: Float
)

/**
 * Immutable touch evidence capturing the primary resolved key and
 * top candidate alternative keys with spatial likelihood costs.
 *
 * Provisional DOWN-stage and finalized tap evidence schema:
 * - keyId: ID of primary/down key
 * - pointerId: Pointer index (0-9)
 * - x, y: Physical or virtual coordinates
 * - topKSpatial: Spatial evidence candidates (candidateKeys)
 * - timestampNs: Nanosecond timestamp
 */
data class TouchEvidence(
    val primaryKey: CompiledKey,
    val touchPoint: AerisPoint,
    val candidateKeys: List<KeySpatialLikelihood>,
    val keyId: KeyId = primaryKey.id,
    val pointerId: Int = 0,
    val x: Float = touchPoint.x,
    val y: Float = touchPoint.y,
    val timestampNs: Long = 0L
) {
    val topKSpatial: List<KeySpatialLikelihood> get() = candidateKeys
    val primaryLabel: String get() = primaryKey.commitText ?: primaryKey.primaryLabel

    /**
     * True if the touch is a high-confidence clean center tap with no ambiguous neighbor.
     */
    val isCleanTap: Boolean get() = candidateKeys.size <= 1 || (candidateKeys.getOrNull(1)?.spatialCost ?: Float.MAX_VALUE) >= 2.0f

    /**
     * Alternative candidate key (if within plausible boundary threshold), or null.
     */
    val alternativeKey: KeySpatialLikelihood? get() = candidateKeys.getOrNull(1)

    /**
     * Top-N candidate keys as a probability vector (Top-4 max).
     * Index 0 is always the primary key.
     */
    val probabilityVector: FloatArray get() = FloatArray(candidateKeys.size) { candidateKeys[it].normalizedProbability }

    /**
     * True if there are at least 2 candidates with plausible probability (>5%).
     */
    val isAmbiguous: Boolean get() = candidateKeys.size >= 2 && (candidateKeys[1].normalizedProbability > 0.05f)
}

/**
 * Immutable V4 touch observation capturing full touch context, contact ellipse,
 * and dynamic motion history for decoder integration (Fast Track F2.8).
 *
 * Invariants:
 * 1. Immutable data class — zero mutable state.
 * 2. Timing measured from ACTION_DOWN to logical key resolution.
 * 3. Drift measured from DOWN to UP in dp.
 * 4. Contact ellipse captured from MotionEvent touchMajor/touchMinor/orientation.
 * 5. Motion history captured from historical samples / velocity.
 * 6. NO typed text or persistent raw event sequences stored.
 */
data class TouchObservation(
    val evidence: TouchEvidence,
    val downTimestampMs: Long,
    val resolutionLatencyNs: Long,
    val downX: Float,
    val downY: Float,
    val driftDp: Float = 0f,
    val surfaceWidthDp: Float = 0f,
    val surfaceHeightDp: Float = 0f,
    val hitConfidence: Float = 1.0f,
    // F2.8 Contact Ellipse & Motion Dynamics
    val touchMajorPx: Float = 0f,
    val touchMinorPx: Float = 0f,
    val orientationRad: Float = 0f,
    val pressure: Float = 1.0f,
    val historicalDx: Float = 0f,
    val historicalDy: Float = 0f,
    val velocityX: Float = 0f,
    val velocityY: Float = 0f
) {
    val primaryLabel: String get() = evidence.primaryLabel
    val isCleanTap: Boolean get() = evidence.isCleanTap
    val isAmbiguous: Boolean get() = evidence.isAmbiguous
}
