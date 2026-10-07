package com.aeris.runtime.transliteration

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

@RunWith(AndroidJUnit4::class)
class PhysicalSemanticDiagnosticTest {

    private val targetLangs = listOf(
        TransliterationModelRegistry.HINDI_TAG,
        TransliterationModelRegistry.MARATHI_TAG,
        TransliterationModelRegistry.GUJARATI_TAG,
        TransliterationModelRegistry.PUNJABI_TAG
    )

    private val shortWords = listOf("kya", "ghar", "aaj", "kaam")
    private val mediumWords = listOf("bharat", "namaste", "online", "station")
    private val longWords = listOf("dhanyawad", "hospital", "prashasan", "zindagi")
    private val allFixtures = shortWords + mediumWords + longWords

    data class BeamHypoRecord(
        val tokens: List<Int>,
        val decoded: String,
        val logProb: Double,
        val score: Double
    )

    data class StepLogitTrace(
        val step: Int,
        val fullToken: Int,
        val kvToken: Int,
        val maxAbsLogitDelta: Float,
        val topTokenMarginFull: Float,
        val topTokenMarginKv: Float,
        val fullTopTokens: List<Int>,
        val kvTopTokens: List<Int>
    )

    data class FixtureAudit(
        val language: String,
        val word: String,
        val greedyMatch: Boolean,
        val beamTop1Match: Boolean,
        val beamTop3SetMatch: Boolean,
        val beamOrderMatch: Boolean,
        val fullGreedyTokens: List<Int>,
        val fullGreedyStr: String,
        val kvGreedyTokens: List<Int>,
        val kvGreedyStr: String,
        val fullBeamTop3: List<BeamHypoRecord>,
        val kvBeamTop3: List<BeamHypoRecord>,
        val firstDivergentStage: String,
        val firstDivergentStep: Int,
        val maxAbsLogitDeltaAtDivergence: Float,
        val topMarginFull: Float,
        val topMarginKv: Float,
        val cause: String,
        val stepTraces: List<StepLogitTrace>
    )

    @Test
    fun runPhysicalComprehensiveSemanticDiagnosis() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val buildModel = Build.MODEL
        val env = ProcessWideOrtEnvironment.environment

        println("================================================================================")
        println("PHYSICAL 48-FIXTURE INT8 FULL VS KV DIAGNOSTIC AUDIT ON $buildModel")
        println("================================================================================")

        val audits = mutableListOf<FixtureAudit>()

        for (tag in targetLangs) {
            val desc = TransliterationModelRegistry.getDescriptor(tag) ?: error("Descriptor missing: $tag")
            val fullInt8Bytes = appContext.assets.open("models/transliteration/${tag}_int8.onnx").use { it.readBytes() }
            val encInt8Bytes = appContext.assets.open("models/transliteration/${tag}_encoder_int8.onnx").use { it.readBytes() }
            val decInt8Bytes = appContext.assets.open("models/transliteration/${tag}_decoder_step_int8.onnx").use { it.readBytes() }

            val fullBackend = OnnxRuntimeInferenceBackend(desc, fullInt8Bytes)
            val kvBackend = OnnxKVCacheInferenceBackend(desc, encInt8Bytes, decInt8Bytes)

            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(1)
                setInterOpNumThreads(1)
                setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
                addConfigEntry("session.intra_op.allow_spinning", "0")
            }
            val fullSession = env.createSession(fullInt8Bytes, opts)
            val encSession = env.createSession(encInt8Bytes, opts)
            val decSession = env.createSession(decInt8Bytes, opts)

            try {
                for (w in allFixtures) {
                    val srcTokens = desc.sourceTokenizer.encode(w).toList()
                    val viramaTokenId = desc.resolvedViramaTokenId
                    val maskVirama = desc.decoderPolicy.maskBosVirama
                    val alpha = desc.decoderPolicy.lengthPenaltyAlpha

                    // 1. Run Full Greedy
                    val fG = fullBackend.greedyDecode(srcTokens)
                    val fGStr = desc.targetTokenizer.decode(fG)

                    // 2. Run KV Greedy
                    val kG = kvBackend.greedyDecode(srcTokens)
                    val kGStr = desc.targetTokenizer.decode(kG)

                    // Helper to score a sequence under Full model
                    fun scoreSeqFull(seq: List<Int>): Pair<Double, Double> {
                        var totalLogProb = 0.0
                        for (s in 0 until seq.size - 1) {
                            val prefix = seq.subList(0, s + 1)
                            val rawLogits = fullBackend.getStepLogits(srcTokens, prefix)
                            rawLogits[0] = Float.NEGATIVE_INFINITY
                            rawLogits[1] = Float.NEGATIVE_INFINITY
                            if (maskVirama && s == 0) {
                                rawLogits[viramaTokenId] = Float.NEGATIVE_INFINITY
                            }
                            var maxVal = Float.NEGATIVE_INFINITY
                            for (v in 0 until 128) {
                                if (rawLogits[v] > maxVal) maxVal = rawLogits[v]
                            }
                            var sumExp = 0.0
                            for (v in 0 until 128) {
                                if (rawLogits[v] != Float.NEGATIVE_INFINITY) {
                                    sumExp += exp((rawLogits[v] - maxVal).toDouble())
                                }
                            }
                            val logSumExp = maxVal.toDouble() + ln(sumExp)
                            val nextTok = seq[s + 1]
                            val lp = rawLogits[nextTok].toDouble() - logSumExp
                            totalLogProb += lp
                        }
                        val score = if (alpha == 0.0) totalLogProb else totalLogProb / Math.pow((seq.size - 1).coerceAtLeast(1).toDouble(), alpha)
                        return Pair(totalLogProb, score)
                    }

                    // 3. Run Full Beam-3
                    val fB = fullBackend.beamDecode(srcTokens, 3)
                    val fBRecords = mutableListOf<BeamHypoRecord>()
                    for (seq in fB) {
                        val str = desc.targetTokenizer.decode(seq)
                        val (lp, sc) = scoreSeqFull(seq)
                        fBRecords.add(BeamHypoRecord(seq, str, lp, sc))
                    }

                    // 4. Run KV Beam-3
                    val kB = kvBackend.beamDecode(srcTokens, 3)
                    val kBRecords = mutableListOf<BeamHypoRecord>()
                    for (seq in kB) {
                        val str = desc.targetTokenizer.decode(seq)
                        val (lp, sc) = scoreSeqFull(seq)
                        kBRecords.add(BeamHypoRecord(seq, str, lp, sc))
                    }

                    val gMatch = (fG == kG)
                    val bTop1Match = (fB[0] == kB[0])
                    val bSetMatch = (fB.map { desc.targetTokenizer.decode(it) }.toSet() == kB.map { desc.targetTokenizer.decode(it) }.toSet())
                    val bOrderMatch = (fB == kB)

                    // 5. Numerical step-by-step diagnostic on shared prefix
                    // Prepare source tensors
                    val srcIds = LongArray(64) { 0L }
                    val srcMask = BooleanArray(64) { true }
                    val len = minOf(srcTokens.size, 64)
                    for (i in 0 until len) {
                        srcIds[i] = srcTokens[i].toLong()
                        srcMask[i] = false
                    }
                    val srcTensor = OnnxTensor.createTensor(env, arrayOf(srcIds))
                    val srcMaskTensor = OnnxTensor.createTensor(env, arrayOf(srcMask))

                    val encResult = encSession.run(mapOf("src" to srcTensor, "src_mask" to srcMaskTensor))
                    var pastKVs: List<OnnxTensor>? = null
                    var lastStepResult: OrtSession.Result? = null

                    val traces = mutableListOf<StepLogitTrace>()
                    var firstDivStep = -1
                    var firstDivStage = "NONE"
                    var maxDeltaAtDiv = 0f
                    var marginFullAtDiv = 0f
                    var marginKvAtDiv = 0f
                    var cause = "NONE"

                    val maxInspectSteps = max(fG.size, kG.size).coerceAtMost(16)

                    // Track tokens following KV greedy path to see where it breaks from Full
                    var pastTokens = mutableListOf(1) // BOS

                    for (step in 0 until maxInspectSteps) {
                        // Compute Full logits at this step with pastTokens
                        val tLen = pastTokens.size
                        val tgtIds = LongArray(tLen) { pastTokens[it].toLong() }
                        val tgtMask = BooleanArray(tLen) { false }
                        val tgtTensor = OnnxTensor.createTensor(env, arrayOf(tgtIds))
                        val tgtMaskTensor = OnnxTensor.createTensor(env, arrayOf(tgtMask))

                        val fullLogits: FloatArray
                        try {
                            val inputs = mapOf(
                                "src" to srcTensor,
                                "tgt" to tgtTensor,
                                "src_mask" to srcMaskTensor,
                                "tgt_mask" to tgtMaskTensor
                            )
                            fullSession.run(inputs).use { res ->
                                @Suppress("UNCHECKED_CAST")
                                val arr = res[0].value as Array<Array<FloatArray>>
                                fullLogits = arr[0][tLen - 1].copyOf()
                            }
                        } finally {
                            tgtTensor.close()
                            tgtMaskTensor.close()
                        }

                        // Compute KV logits at this step with pastTokens.last()
                        val curTok = pastTokens.last().toLong()
                        val stepTokenTensor = OnnxTensor.createTensor(env, arrayOf(longArrayOf(curTok)))
                        val stepPosTensor = OnnxTensor.createTensor(env, longArrayOf(step.toLong()))

                        val emptyTensors = if (step == 0) {
                            (0 until 8).map {
                                OnnxTensor.createTensor(env, FloatBuffer.allocate(0), longArrayOf(1, 4, 0, 64))
                            }
                        } else null

                        val decInputs = HashMap<String, OnnxTensor>(20)
                        decInputs["step_token"] = stepTokenTensor
                        decInputs["step_pos"] = stepPosTensor
                        decInputs["src_mask"] = srcMaskTensor

                        for (l in 0 until 4) {
                            decInputs["cross_k_$l"] = encResult.get("cross_k_$l").get() as OnnxTensor
                            decInputs["cross_v_$l"] = encResult.get("cross_v_$l").get() as OnnxTensor
                            if (step == 0) {
                                decInputs["past_k_$l"] = emptyTensors!![l * 2]
                                decInputs["past_v_$l"] = emptyTensors[l * 2 + 1]
                            } else {
                                decInputs["past_k_$l"] = pastKVs!![l * 2]
                                decInputs["past_v_$l"] = pastKVs[l * 2 + 1]
                            }
                        }

                        val decResult = decSession.run(decInputs)
                        stepTokenTensor.close()
                        stepPosTensor.close()
                        emptyTensors?.forEach { it.close() }
                        lastStepResult?.close()
                        lastStepResult = decResult

                        @Suppress("UNCHECKED_CAST")
                        val kvArr = decResult[0].value as Array<Array<FloatArray>>
                        val kvLogits = kvArr[0][0].copyOf()

                        pastKVs = (0 until 4).flatMap { l ->
                            listOf(
                                decResult.get("present_k_$l").get() as OnnxTensor,
                                decResult.get("present_v_$l").get() as OnnxTensor
                            )
                        }

                        // Compare logits before and after masking
                        var maxDelta = 0f
                        for (v in 0 until 128) {
                            val d = abs(fullLogits[v] - kvLogits[v])
                            if (d > maxDelta) maxDelta = d
                        }

                        // Apply masks
                        fullLogits[0] = Float.NEGATIVE_INFINITY
                        fullLogits[1] = Float.NEGATIVE_INFINITY
                        kvLogits[0] = Float.NEGATIVE_INFINITY
                        kvLogits[1] = Float.NEGATIVE_INFINITY

                        val shouldMaskVirama = maskVirama && (step == 0)
                        if (shouldMaskVirama) {
                            fullLogits[viramaTokenId] = Float.NEGATIVE_INFINITY
                            kvLogits[viramaTokenId] = Float.NEGATIVE_INFINITY
                        }

                        // Find top 2 tokens for full and kv
                        val sortedF = (0 until 128).sortedByDescending { fullLogits[it] }
                        val sortedK = (0 until 128).sortedByDescending { kvLogits[it] }

                        val topF = sortedF[0]
                        val marginF = fullLogits[sortedF[0]] - fullLogits[sortedF[1]]
                        val topK = sortedK[0]
                        val marginK = kvLogits[sortedK[0]] - kvLogits[sortedK[1]]

                        traces.add(
                            StepLogitTrace(
                                step = step,
                                fullToken = topF,
                                kvToken = topK,
                                maxAbsLogitDelta = maxDelta,
                                topTokenMarginFull = marginF,
                                topTokenMarginKv = marginK,
                                fullTopTokens = sortedF.take(3),
                                kvTopTokens = sortedK.take(3)
                            )
                        )

                        if (topF != topK && firstDivStep == -1) {
                            firstDivStep = step
                            firstDivStage = "GREEDY_TOKEN_DECISION"
                            maxDeltaAtDiv = maxDelta
                            marginFullAtDiv = marginF
                            marginKvAtDiv = marginK
                            // Classify cause
                            cause = if (marginF < maxDelta * 2.0f || marginK < maxDelta * 2.0f) {
                                "NUMERICAL_NEAR_TIE"
                            } else {
                                "CALCULATION_DIVERGENCE"
                            }
                        }

                        // Next token in trace advances by KV selection
                        pastTokens.add(topK)
                        if (topK == 2) break
                    }

                    encResult.close()
                    lastStepResult?.close()
                    srcTensor.close()
                    srcMaskTensor.close()

                    if (!bTop1Match && firstDivStep == -1) {
                        firstDivStage = "BEAM_EXPANSION_PRUNING"
                        cause = "BEAM_SCORE_NEAR_TIE"
                    }

                    audits.add(
                        FixtureAudit(
                            language = tag,
                            word = w,
                            greedyMatch = gMatch,
                            beamTop1Match = bTop1Match,
                            beamTop3SetMatch = bSetMatch,
                            beamOrderMatch = bOrderMatch,
                            fullGreedyTokens = fG,
                            fullGreedyStr = fGStr,
                            kvGreedyTokens = kG,
                            kvGreedyStr = kGStr,
                            fullBeamTop3 = fBRecords,
                            kvBeamTop3 = kBRecords,
                            firstDivergentStage = firstDivStage,
                            firstDivergentStep = firstDivStep,
                            maxAbsLogitDeltaAtDivergence = maxDeltaAtDiv,
                            topMarginFull = marginFullAtDiv,
                            topMarginKv = marginKvAtDiv,
                            cause = cause,
                            stepTraces = traces
                        )
                    )
                }
            } finally {
                fullBackend.close()
                kvBackend.close()
                fullSession.close()
                encSession.close()
                decSession.close()
            }
        }

        // Emit complete audit
        println("\n" + "=".repeat(80))
        println("PHYSICAL AUDIT RESULTS (48 FIXTURES):")
        val greedyMismatches = audits.filter { !it.greedyMatch }
        val beamTop1Mismatches = audits.filter { !it.beamTop1Match }
        val beamOrderMismatches = audits.filter { it.beamTop3SetMatch && !it.beamOrderMatch }

        println("GREEDY_MATCHES        = ${audits.count { it.greedyMatch }} / ${audits.size}")
        println("BEAM_TOP1_MATCHES     = ${audits.count { it.beamTop1Match }} / ${audits.size}")
        println("BEAM_TOP3_SET_MATCHES = ${audits.count { it.beamTop3SetMatch }} / ${audits.size}")
        println("BEAM_ORDER_MATCHES    = ${audits.count { it.beamOrderMatch }} / ${audits.size}")

        println("\n--- GREEDY MISMATCHES (${greedyMismatches.size}) ---")
        for (m in greedyMismatches) {
            println("MISMATCH_GREEDY: [${m.language}:${m.word}]")
            println("  Full Greedy: ${m.fullGreedyTokens} -> '${m.fullGreedyStr}'")
            println("  KV Greedy:   ${m.kvGreedyTokens} -> '${m.kvGreedyStr}'")
            println("  First Div Step:  ${m.firstDivergentStep}")
            println("  First Div Stage: ${m.firstDivergentStage}")
            println("  Max Logit Delta: ${m.maxAbsLogitDeltaAtDivergence}")
            println("  Top Margin Full: ${m.topMarginFull}")
            println("  Top Margin KV:   ${m.topMarginKv}")
            println("  Cause:           ${m.cause}")
            for (t in m.stepTraces) {
                println("    Step ${t.step}: Full=${t.fullToken} (margin=${t.topTokenMarginFull}) vs KV=${t.kvToken} (margin=${t.topTokenMarginKv}), delta=${t.maxAbsLogitDelta}")
            }
        }

        println("\n--- BEAM TOP-1 MISMATCHES (${beamTop1Mismatches.size}) ---")
        for (m in beamTop1Mismatches) {
            println("MISMATCH_BEAM_TOP1: [${m.language}:${m.word}]")
            println("  Full Beam Top-3:")
            for (h in m.fullBeamTop3) {
                println("    ${h.decoded} [${h.tokens}]: logProb=%.4f, score=%.4f".format(h.logProb, h.score))
            }
            println("  KV Beam Top-3:")
            for (h in m.kvBeamTop3) {
                println("    ${h.decoded} [${h.tokens}]: logProb=%.4f, score=%.4f".format(h.logProb, h.score))
            }
            println("  First Div Step:  ${m.firstDivergentStep}")
            println("  First Div Stage: ${m.firstDivergentStage}")
            println("  Cause:           ${m.cause}")
            for (t in m.stepTraces) {
                println("    Step ${t.step}: FullTop=${t.fullTopTokens} (margin=${t.topTokenMarginFull}), KVTop=${t.kvTopTokens} (margin=${t.topTokenMarginKv}), delta=${t.maxAbsLogitDelta}")
            }
        }

        println("\n--- BEAM ORDER MISMATCHES (${beamOrderMismatches.size}) ---")
        for (m in beamOrderMismatches) {
            println("ORDER_DIFF: [${m.language}:${m.word}]")
            println("  Full: ${m.fullBeamTop3.map { it.decoded }}")
            println("  KV:   ${m.kvBeamTop3.map { it.decoded }}")
        }

        println("================================================================================")
    }
}
