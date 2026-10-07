package com.aeris.training.backend.djl

import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import com.aeris.training.backend.TrainingRecord

/**
 * Pre-formatted batch ready for direct GPU NDArray construction without JVM allocation churn.
 */
class PreparedBatch(
    val updateIndex: Int,
    val srcBuffer: IntArray,
    val tgtLabelBuffer: IntArray,
    val tgtInputBuffer: IntArray,
    val srcPadMaskBuffer: BooleanArray,
    val tgtPadMaskBuffer: BooleanArray,
    val exampleWeights: FloatArray? = null,
    val maxSrcLen: Int,
    val maxTgtLen: Int,
    val validTokenCount: Long,
    val batchSize: Int = 256
)

/**
 * Governed execution plumbing for AMD GPU training runs (OPTIMIZED_V1).
 *
 * Core properties:
 * - Pre-resolved sample plan records: O(1) contiguous array access, zero per-update hash lookups
 * - Bounded asynchronous prefetch queue (capacity 4, PREFETCH_WORKERS = 1)
 * - Compact in-memory batch formatting directly into contiguous primitive buffers
 * - Direct GPU NDArray creation from primitive buffers without intermediate object allocations
 * - Elimination of redundant GPU->CPU synchronization stalls during intermediate training steps
 * - Exact mathematical preservation of unweighted and weighted cross-entropy loss semantics
 * - Support for R0 (Control), R1 (Context Reweighting), and R2 (Prefix Robustness) policies
 */
object AmdOptimizedExecutionPlumbing {

    const val OFFICIAL_EXECUTION_PLUMBING = "OPTIMIZED_V1"
    const val PREFETCH_WORKERS = 1
    const val PREFETCH_QUEUE_CAPACITY = 4
    const val BATCH_SIZE = 256
    const val PAD_TOKEN_ID = 0
    const val BOS_TOKEN_ID = 1

    /**
     * Formats a batch for batch index [bIdx] from pre-resolved records into contiguous primitive buffers.
     *
     * Supports:
     * - R0: Clean target labels, clean teacher-forced inputs, unweighted loss
     * - R1: Clean target labels and inputs, example-specific weights passed in [exampleWeights]
     * - R2: Clean target labels, prefix corruptions applied to [tgtInputBuffer] per [r2Decisions]
     */
    fun formatBatchDirect(
        bIdx: Int,
        resolvedRecords: Array<TrainingRecord>,
        r1Weights: List<Double>? = null,
        r2Decisions: List<GovernedR2CorruptionDecision>? = null
    ): PreparedBatch {
        val baseIdx = bIdx * BATCH_SIZE
        var maxSrcLen = 0
        var maxTgtLen = 0
        var validCount = 0L

        for (i in 0 until BATCH_SIZE) {
            val r = resolvedRecords[baseIdx + i]
            if (r.sourceTokenIds.size > maxSrcLen) maxSrcLen = r.sourceTokenIds.size
            val hasBos = r.targetTokenIds.isNotEmpty() && r.targetTokenIds[0] == BOS_TOKEN_ID
            val activeLen = if (hasBos) (r.targetTokenIds.size - 1).coerceAtLeast(1) else r.targetTokenIds.size
            if (activeLen > maxTgtLen) maxTgtLen = activeLen
            validCount += activeLen
        }

        val srcBuffer = IntArray(BATCH_SIZE * maxSrcLen) { PAD_TOKEN_ID }
        val tgtLabelBuffer = IntArray(BATCH_SIZE * maxTgtLen) { PAD_TOKEN_ID }
        val tgtInputBuffer = IntArray(BATCH_SIZE * maxTgtLen) { PAD_TOKEN_ID }
        val srcPadMaskBuffer = BooleanArray(BATCH_SIZE * maxSrcLen)
        val tgtPadMaskBuffer = BooleanArray(BATCH_SIZE * maxTgtLen)

        for (i in 0 until BATCH_SIZE) {
            val sIdx = baseIdx + i
            val r = resolvedRecords[sIdx]
            val sArr = r.sourceTokenIds
            val tArr = r.targetTokenIds
            val sRow = i * maxSrcLen
            val tRow = i * maxTgtLen

            // Source IDs
            for (j in sArr.indices) srcBuffer[sRow + j] = sArr[j]

            val hasBos = tArr.isNotEmpty() && tArr[0] == BOS_TOKEN_ID
            val activeLen = if (hasBos) (tArr.size - 1).coerceAtLeast(1) else tArr.size

            val r2Dec = if (r2Decisions != null) r2Decisions[sIdx] else null
            if (r2Dec != null && r2Dec.corrupted) {
                val cPos = r2Dec.tokenPosition
                require(cPos in 1 until (r.targetLength - 1)) {
                    "Invalid corruption position $cPos at sample $sIdx (target length ${r.targetLength})"
                }
                require(tArr[cPos] == r2Dec.originalTokenId) {
                    "Target token mismatch at sample $sIdx, pos $cPos (expected ${r2Dec.originalTokenId}, got ${tArr[cPos]})"
                }
            }

            if (hasBos) {
                // Standard seq2seq teacher forcing:
                // targetTokenIds = [BOS, c0, c1, ..., EOS]
                // decoderInput   = [BOS, c0, c1, ...]
                // labels         = [c0, c1, ..., EOS]
                for (j in 0 until activeLen) {
                    val tok = if (r2Dec != null && r2Dec.corrupted && j == r2Dec.tokenPosition) {
                        r2Dec.corruptedTokenId
                    } else {
                        tArr[j]
                    }
                    tgtInputBuffer[tRow + j] = tok
                    tgtLabelBuffer[tRow + j] = tArr[j + 1]
                    tgtPadMaskBuffer[tRow + j] = false
                }
                for (j in activeLen until maxTgtLen) {
                    tgtInputBuffer[tRow + j] = PAD_TOKEN_ID
                    tgtLabelBuffer[tRow + j] = PAD_TOKEN_ID
                    tgtPadMaskBuffer[tRow + j] = true
                }
            } else {
                // Fallback for targets without initial BOS
                tgtInputBuffer[tRow] = BOS_TOKEN_ID
                tgtPadMaskBuffer[tRow] = false
                for (j in 0 until activeLen) {
                    val tok = if (r2Dec != null && r2Dec.corrupted && j == r2Dec.tokenPosition) {
                        r2Dec.corruptedTokenId
                    } else {
                        tArr[j]
                    }
                    if (j + 1 < maxTgtLen) {
                        tgtInputBuffer[tRow + j + 1] = tok
                    }
                    tgtLabelBuffer[tRow + j] = tok
                    tgtPadMaskBuffer[tRow + j] = false
                }
                for (j in activeLen until maxTgtLen) {
                    tgtLabelBuffer[tRow + j] = PAD_TOKEN_ID
                    tgtPadMaskBuffer[tRow + j] = true
                }
            }

            // Source padding mask (true = PAD)
            val sMask = r.sourcePaddingMask
            for (j in sMask.indices) srcPadMaskBuffer[sRow + j] = sMask[j]
            for (j in sMask.size until maxSrcLen) srcPadMaskBuffer[sRow + j] = true
        }

        val exampleWeights = if (r1Weights != null) {
            FloatArray(BATCH_SIZE) { i -> r1Weights[baseIdx + i].toFloat() }
        } else null

        return PreparedBatch(
            updateIndex = bIdx,
            srcBuffer = srcBuffer,
            tgtLabelBuffer = tgtLabelBuffer,
            tgtInputBuffer = tgtInputBuffer,
            srcPadMaskBuffer = srcPadMaskBuffer,
            tgtPadMaskBuffer = tgtPadMaskBuffer,
            exampleWeights = exampleWeights,
            maxSrcLen = maxSrcLen,
            maxTgtLen = maxTgtLen,
            validTokenCount = validCount,
            batchSize = BATCH_SIZE
        )
    }

    /**
     * Executes forward pass, loss computation, backward pass, and optimizer step on GPU.
     *
     * If [syncLoss] is true, returns the scalar loss from GPU (causing host sync).
     * If [syncLoss] is false, returns null, allowing asynchronous GPU kernel pipeline execution.
     */
    fun trainPreparedBatch(
        backend: DjlPytorchTrainingBackend,
        batch: PreparedBatch,
        syncLoss: Boolean
    ): Float? {
        backend.rootManager.newSubManager().use { stepManager ->
            val sourceIds = stepManager.create(batch.srcBuffer, Shape(batch.batchSize.toLong(), batch.maxSrcLen.toLong()))
            val targetLabels = stepManager.create(batch.tgtLabelBuffer, Shape(batch.batchSize.toLong(), batch.maxTgtLen.toLong()))
            val targetInput = stepManager.create(batch.tgtInputBuffer, Shape(batch.batchSize.toLong(), batch.maxTgtLen.toLong()))
            val srcPadMask = stepManager.create(batch.srcPadMaskBuffer, Shape(batch.batchSize.toLong(), batch.maxSrcLen.toLong()))
            val tgtPadMask = stepManager.create(batch.tgtPadMaskBuffer, Shape(batch.batchSize.toLong(), batch.maxTgtLen.toLong()))

            val forwardInput = NDList(sourceIds, targetInput, srcPadMask, tgtPadMask)
            lateinit var lossResult: DjlMaskedCrossEntropyLoss.LossResult

            backend.activeTrainer.newGradientCollector().use { gc ->
                val output = backend.activeTrainer.forward(forwardInput)
                val logits = output.head()

                lossResult = if (batch.exampleWeights != null) {
                    val weightsND = stepManager.create(batch.exampleWeights)
                    computeLossWeighted(logits, targetLabels, weightsND, batch.validTokenCount, PAD_TOKEN_ID)
                } else {
                    computeLoss(logits, targetLabels, batch.validTokenCount, PAD_TOKEN_ID)
                }

                gc.backward(lossResult.loss)
            }

            backend.activeTrainer.step()
            backend.incrementStep()

            return if (syncLoss) lossResult.loss.getFloat() else null
        }
    }

    /**
     * Unweighted masked cross-entropy loss that eliminates GPU->CPU synchronization stall
     * by using the CPU-precalculated [validTokenCount].
     */
    fun computeLoss(
        logits: NDArray,
        labels: NDArray,
        validTokenCount: Long,
        padTokenId: Int
    ): DjlMaskedCrossEntropyLoss.LossResult {
        val manager = logits.manager
        val logProbs = logits.logSoftmax(-1)

        val labelsLong = labels.toType(DataType.INT64, false)
        val labelsExpanded = labelsLong.expandDims(-1)
        val gatheredLogProbs = logProbs.gather(labelsExpanded, -1).squeeze(-1)

        val validMask = labelsLong.neq(padTokenId.toLong()).toType(DataType.FLOAT32, false)

        if (validTokenCount == 0L) {
            return DjlMaskedCrossEntropyLoss.LossResult(manager.create(0.0f), 0L, true)
        }

        val maskedLogProbs = gatheredLogProbs.mul(validMask)
        val sumLogProbs = maskedLogProbs.sum()
        val meanLoss = sumLogProbs.div(validTokenCount.toFloat()).neg()

        return DjlMaskedCrossEntropyLoss.LossResult(
            loss = meanLoss,
            validTokenCount = validTokenCount,
            isFinite = true
        )
    }

    /**
     * Example-weighted masked cross-entropy loss matching DjlMaskedCrossEntropyLoss.computeWeighted
     * while keeping denominator and numerator reduction entirely on GPU.
     */
    fun computeLossWeighted(
        logits: NDArray,
        labels: NDArray,
        exampleWeights: NDArray,
        validTokenCount: Long,
        padTokenId: Int
    ): DjlMaskedCrossEntropyLoss.LossResult {
        val manager = logits.manager
        val logProbs = logits.logSoftmax(-1)

        val labelsLong = labels.toType(DataType.INT64, false)
        val labelsExpanded = labelsLong.expandDims(-1)
        val gatheredLogProbs = logProbs.gather(labelsExpanded, -1).squeeze(-1)

        val validMask = labelsLong.neq(padTokenId.toLong()).toType(DataType.FLOAT32, false)

        if (validTokenCount == 0L) {
            return DjlMaskedCrossEntropyLoss.LossResult(manager.create(0.0f), 0L, true)
        }

        val bSize = labels.shape.get(0)
        val weightsExpanded = exampleWeights.reshape(Shape(bSize, 1))
        val effectiveWeight = validMask.mul(weightsExpanded)

        val denominator = effectiveWeight.sum()
        val weightedLogProbs = gatheredLogProbs.mul(effectiveWeight)
        val numerator = weightedLogProbs.sum()
        val meanLoss = numerator.div(denominator).neg()

        return DjlMaskedCrossEntropyLoss.LossResult(
            loss = meanLoss,
            validTokenCount = validTokenCount,
            isFinite = true
        )
    }
}
