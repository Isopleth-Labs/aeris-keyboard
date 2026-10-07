package com.aeris.training.distillation

import kotlin.math.ln
import kotlin.math.max

data class DistillationAlignmentResult(
    val sequenceLength: Int,
    val validTokensCount: Int,
    val padTokensCount: Int,
    val averageKlDivergence: Float
)

object SequenceDistillationAlignment {

    fun computeMaskedKlDivergence(
        teacherProbs: Array<FloatArray>, // [seqLen, vocabSize]
        studentLogProbs: Array<FloatArray>, // [seqLen, vocabSize]
        paddingMask: ByteArray // 0 = valid token, 1 = pad
    ): DistillationAlignmentResult {
        val seqLen = teacherProbs.size
        require(seqLen == studentLogProbs.size) { "Sequence length mismatch: teacher=$seqLen, student=${studentLogProbs.size}" }
        require(seqLen == paddingMask.size) { "Padding mask length mismatch: seqLen=$seqLen, maskLen=${paddingMask.size}" }

        var totalKl = 0.0
        var validTokens = 0
        var padTokens = 0

        val eps = 1e-9f

        for (t in 0 until seqLen) {
            if (paddingMask[t].toInt() != 0) {
                padTokens++
                continue
            }
            validTokens++

            val tProb = teacherProbs[t]
            val sLogProb = studentLogProbs[t]
            val vocabSize = tProb.size

            var stepKl = 0.0
            for (v in 0 until vocabSize) {
                val p = max(tProb[v], eps)
                val logP = ln(p.toDouble())
                val logQ = sLogProb[v].toDouble()
                stepKl += p * (logP - logQ)
            }
            totalKl += max(0.0, stepKl)
        }

        val avgKl = if (validTokens > 0) (totalKl / validTokens).toFloat() else 0.0f
        return DistillationAlignmentResult(
            sequenceLength = seqLen,
            validTokensCount = validTokens,
            padTokensCount = padTokens,
            averageKlDivergence = avgKl
        )
    }

    fun verifyTeacherForcingAlignment(
        sourceLength: Int,
        targetLength: Int,
        maxSeqLen: Int = 64
    ): Boolean {
        return sourceLength in 1..maxSeqLen && targetLength in 1..maxSeqLen
    }
}
