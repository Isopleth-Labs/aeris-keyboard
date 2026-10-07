package com.aeris.training.backend.djl

import ai.djl.ndarray.NDArray
import ai.djl.ndarray.types.DataType

/**
 * PAD-masked cross-entropy loss for Aeris student training.
 *
 * Configurable PAD token ID: received from governed vocabulary metadata,
 * NEVER hardcoded.
 *
 * Algorithm:
 *   1. log-softmax over vocabulary dimension: [B, T, V] → [B, T, V]
 *   2. Gather log-probs at target label indices: [B, T]
 *   3. Create PAD mask from labels: (labels != padTokenId) → [B, T] float
 *   4. Zero out PAD positions in gathered log-probs
 *   5. Sum valid log-probs, divide by valid token count (not batch*seqLen)
 *   6. Return negative mean (cross-entropy is negative log-likelihood)
 *   7. Verify result is finite
 */
object DjlMaskedCrossEntropyLoss {

    data class LossResult(
        val loss: NDArray,
        val validTokenCount: Long,
        val isFinite: Boolean
    )

    /**
     * Compute masked cross-entropy loss (unweighted baseline).
     *
     * @param logits Student model output: [B, T, V] (raw, pre-softmax)
     * @param labels Target token IDs: [B, T]
     * @param padTokenId PAD token ID from governed student vocabulary
     * @return LossResult with scalar loss, valid token count, and finiteness check
     */
    fun compute(
        logits: NDArray,
        labels: NDArray,
        padTokenId: Int
    ): LossResult {
        return computeWeighted(logits, labels, padTokenId, null)
    }

    /**
     * Compute masked cross-entropy loss with normalized per-example weighting.
     *
     * Exact reduction contract:
     *   weighted_loss = SUM_i SUM_t [mask_it * w_i * CE_it] / SUM_i SUM_t [mask_it * w_i]
     *
     * Governed properties:
     *   1. If exampleWeights is null or all 1.0, weighted_loss == baseline unweighted loss.
     *   2. If exampleWeights is multiplied by any positive scalar c, weighted_loss is unchanged
     *      (scalar invariance prevents batch-average weight variation from changing gradient scale).
     *   3. PAD positions (mask_it == 0) contribute 0 to both numerator and denominator.
     *
     * @param logits Student model output: [B, T, V] (raw, pre-softmax)
     * @param labels Target token IDs: [B, T]
     * @param padTokenId PAD token ID from governed student vocabulary
     * @param exampleWeights Optional precomputed example weights: [B] float32
     * @return LossResult with scalar loss, valid token count, and finiteness check
     */
    fun computeWeighted(
        logits: NDArray,
        labels: NDArray,
        padTokenId: Int,
        exampleWeights: NDArray? = null
    ): LossResult {
        val manager = logits.manager

        // log-softmax over vocabulary axis (last dimension)
        val logProbs = logits.logSoftmax(-1) // [B, T, V]

        // Gather log-probs at target indices
        // labels: [B, T] → unsqueeze to [B, T, 1] for gather
        val labelsLong = labels.toType(DataType.INT64, false)
        val labelsExpanded = labelsLong.expandDims(-1) // [B, T, 1]
        val gatheredLogProbs = logProbs.gather(labelsExpanded, -1).squeeze(-1) // [B, T]

        // PAD mask: 1.0 for valid tokens, 0.0 for PAD tokens
        val validMask = labelsLong.neq(padTokenId.toLong())
            .toType(DataType.FLOAT32, false) // [B, T]

        // Count valid tokens
        val validCount = validMask.sum().getFloat().toLong()

        if (validCount == 0L) {
            // Edge case: entire batch is PAD — return zero loss
            return LossResult(
                loss = manager.create(0.0f),
                validTokenCount = 0L,
                isFinite = true
            )
        }

        if (exampleWeights == null) {
            // Masked negative log-likelihood (unweighted baseline)
            val maskedLogProbs = gatheredLogProbs.mul(validMask) // zero out PAD positions
            val sumLogProbs = maskedLogProbs.sum()
            val meanLoss = sumLogProbs.div(validCount.toFloat()).neg() // negative mean for minimization

            val lossValue = meanLoss.getFloat()
            val isFinite = lossValue.isFinite()

            return LossResult(
                loss = meanLoss,
                validTokenCount = validCount,
                isFinite = isFinite
            )
        }

        // Example-weighted reduction:
        // effectiveWeight_it = validMask_it * w_i
        val bSize = labels.shape.get(0)
        val weightsExpanded = exampleWeights.reshape(ai.djl.ndarray.types.Shape(bSize, 1)) // [B, 1]
        val effectiveWeight = validMask.mul(weightsExpanded) // [B, T]

        val denominator = effectiveWeight.sum() // scalar sum of valid weights
        val weightedLogProbs = gatheredLogProbs.mul(effectiveWeight) // [B, T]
        val numerator = weightedLogProbs.sum() // scalar sum of weighted log-probs

        val meanLoss = numerator.div(denominator).neg() // normalized negative mean

        val lossValue = meanLoss.getFloat()
        val isFinite = lossValue.isFinite()

        return LossResult(
            loss = meanLoss,
            validTokenCount = validCount,
            isFinite = isFinite
        )
    }
}
