package com.aeris.training.backend.djl

import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import com.aeris.training.backend.TrainingBatch

/**
 * Converts a backend-neutral [TrainingBatch] into DJL NDArrays.
 *
 * Handles:
 * - Token ID arrays → int32 NDArrays [B, maxLen]
 * - Boolean padding masks → boolean NDArrays [B, maxLen]
 * - Teacher-forced target shifting (prepend BOS, drop last)
 * - Precise host→device transfer timing
 */
object DjlTensorAdapter {

    data class BatchTensors(
        val sourceIds: NDArray,     // [B, maxSrcLen] int32
        val targetInput: NDArray,   // [B, maxTgtLen] int32 (shifted: BOS prepended, last dropped)
        val targetLabels: NDArray,  // [B, maxTgtLen] int32 (original targets for loss computation)
        val srcPadMask: NDArray,    // [B, maxSrcLen] boolean
        val tgtPadMask: NDArray,    // [B, maxTgtLen] boolean
        val preparationMs: Long
    ) {
        /**
         * Build the NDList expected by DjlAerisTransformerBlock.forward():
         *   [0] sourceIds, [1] targetInput, [2] srcPadMask, [3] tgtPadMask
         */
        fun toForwardInput(): NDList = NDList(sourceIds, targetInput, srcPadMask, tgtPadMask)
    }

    /**
     * Convert a TrainingBatch into NDArrays owned by the given [manager].
     *
     * @param batch The backend-neutral training batch from Arrow dataset
     * @param manager NDManager that owns the created tensors
     * @param bosTokenId BOS/SOS token ID for teacher-forced target shifting
     * @param padTokenId PAD token ID (from governed vocabulary, NOT hardcoded)
     */
    fun convert(
        batch: TrainingBatch,
        manager: NDManager,
        bosTokenId: Int,
        padTokenId: Int
    ): BatchTensors {
        val t0 = System.nanoTime()

        val batchSize = batch.batchSize

        // Requirement #8: Enforce sourceValidTokenCount > 0 and targetValidTokenCount > 0
        for (i in 0 until batchSize) {
            val srcValid = batch.sourceIds[i].count { it != padTokenId }
            val tgtValid = batch.targetIds[i].count { it != padTokenId }
            require(srcValid > 0) {
                "Invalid training record at batch index $i (pairId=${batch.pairIds.getOrNull(i)}): source has 0 valid tokens (all PAD)"
            }
            require(tgtValid > 0) {
                "Invalid training record at batch index $i (pairId=${batch.pairIds.getOrNull(i)}): target has 0 valid tokens (all PAD)"
            }
        }

        val maxSrcLen = batch.sourceIds.maxOf { it.size }.toLong()
        val maxTgtLen = batch.targetIds.maxOf { it.size }.toLong()

        // Source IDs: [B, maxSrcLen]
        val srcBuffer = IntArray(batchSize * maxSrcLen.toInt()) { padTokenId }
        for (i in 0 until batchSize) {
            val src = batch.sourceIds[i]
            for (j in src.indices) {
                srcBuffer[i * maxSrcLen.toInt() + j] = src[j]
            }
        }
        val sourceIds = manager.create(srcBuffer, Shape(batchSize.toLong(), maxSrcLen))

        // Target labels (unshifted, for loss): [B, maxTgtLen]
        val tgtLabelBuffer = IntArray(batchSize * maxTgtLen.toInt()) { padTokenId }
        for (i in 0 until batchSize) {
            val tgt = batch.targetIds[i]
            for (j in tgt.indices) {
                tgtLabelBuffer[i * maxTgtLen.toInt() + j] = tgt[j]
            }
        }
        val targetLabels = manager.create(tgtLabelBuffer, Shape(batchSize.toLong(), maxTgtLen))

        // Target input (shifted right: prepend BOS, drop last): [B, maxTgtLen]
        val tgtInputBuffer = IntArray(batchSize * maxTgtLen.toInt()) { padTokenId }
        for (i in 0 until batchSize) {
            val tgt = batch.targetInputIds?.get(i) ?: batch.targetIds[i]
            tgtInputBuffer[i * maxTgtLen.toInt()] = bosTokenId // prepend BOS
            for (j in 0 until (tgt.size - 1).coerceAtMost(maxTgtLen.toInt() - 1)) {
                tgtInputBuffer[i * maxTgtLen.toInt() + j + 1] = tgt[j]
            }
        }
        val targetInput = manager.create(tgtInputBuffer, Shape(batchSize.toLong(), maxTgtLen))

        // Source padding mask: [B, maxSrcLen] boolean (true = PAD)
        val srcMaskBuffer = BooleanArray(batchSize * maxSrcLen.toInt())
        for (i in 0 until batchSize) {
            val mask = batch.sourcePaddingMask[i]
            for (j in mask.indices) {
                srcMaskBuffer[i * maxSrcLen.toInt() + j] = mask[j]
            }
            // Positions beyond original length are PAD
            for (j in mask.size until maxSrcLen.toInt()) {
                srcMaskBuffer[i * maxSrcLen.toInt() + j] = true
            }
        }
        val srcPadMask = manager.create(srcMaskBuffer, Shape(batchSize.toLong(), maxSrcLen))

        // Target padding mask: [B, maxTgtLen] boolean (true = PAD)
        val tgtMaskBuffer = BooleanArray(batchSize * maxTgtLen.toInt())
        for (i in 0 until batchSize) {
            val mask = batch.targetPaddingMask[i]
            for (j in mask.indices) {
                tgtMaskBuffer[i * maxTgtLen.toInt() + j] = mask[j]
            }
            for (j in mask.size until maxTgtLen.toInt()) {
                tgtMaskBuffer[i * maxTgtLen.toInt() + j] = true
            }
        }
        val tgtPadMask = manager.create(tgtMaskBuffer, Shape(batchSize.toLong(), maxTgtLen))

        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L

        return BatchTensors(
            sourceIds = sourceIds,
            targetInput = targetInput,
            targetLabels = targetLabels,
            srcPadMask = srcPadMask,
            tgtPadMask = tgtPadMask,
            preparationMs = elapsedMs
        )
    }
}
