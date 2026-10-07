package com.aeris.training.distillation

import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.max

class TeacherVocabularyProjection(
    val teacherVocab: List<String>,
    val studentVocab: List<String>
) {
    val studentToTeacherIndices: IntArray
    val unmappedTokens: Int

    init {
        val teacherMap = teacherVocab.mapIndexed { idx, tok -> tok to idx }.toMap()
        val indices = IntArray(studentVocab.size)
        var unmapped = 0

        for (sId in studentVocab.indices) {
            val sTok = studentVocab[sId]
            val tIdx = when {
                sTok == "<pad>" -> 1 // teacher pad
                sTok == "<s>" -> 0   // teacher bos
                sTok == "</s>" -> 2  // teacher eos
                sTok == "<unk>" -> 3 // teacher unk
                teacherMap.containsKey(sTok) -> teacherMap[sTok]!!
                else -> {
                    // Check decomposed fallback (e.g. ऩ -> न)
                    val nfd = Normalizer.normalize(sTok, Normalizer.Form.NFD)
                    val base = if (nfd.isNotEmpty()) nfd[0].toString() else sTok
                    if (teacherMap.containsKey(base)) {
                        teacherMap[base]!!
                    } else {
                        unmapped++
                        3 // teacher unk
                    }
                }
            }
            indices[sId] = tIdx
        }
        studentToTeacherIndices = indices
        unmappedTokens = unmapped
    }

    fun projectLogits(teacherLogits: FloatArray): FloatArray {
        require(teacherLogits.size == teacherVocab.size) {
            "Teacher logits size (${teacherLogits.size}) does not match teacher vocab size (${teacherVocab.size})"
        }
        val studentLogits = FloatArray(studentVocab.size)
        for (sId in studentVocab.indices) {
            val tIdx = studentToTeacherIndices[sId]
            studentLogits[sId] = teacherLogits[tIdx]
        }
        return studentLogits
    }

    fun renormalizeDistribution(
        projectedLogits: FloatArray,
        temperature: Float = 2.0f
    ): FloatArray {
        require(projectedLogits.size == studentVocab.size) {
            "Projected logits size (${projectedLogits.size}) does not match student vocab size (${studentVocab.size})"
        }
        val scaled = FloatArray(projectedLogits.size) { projectedLogits[it] / temperature }

        var maxVal = Float.NEGATIVE_INFINITY
        for (v in scaled) {
            if (v > maxVal) maxVal = v
        }

        var sumExp = 0.0
        val expVals = DoubleArray(scaled.size)
        for (i in scaled.indices) {
            val e = exp((scaled[i] - maxVal).toDouble())
            expVals[i] = e
            sumExp += e
        }

        val probs = FloatArray(scaled.size)
        for (i in expVals.indices) {
            probs[i] = (expVals[i] / sumExp).toFloat()
        }
        return probs
    }
}
