package com.aeris.runtime.transliteration

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * Hard Gate Test: ONNX FP32 Parity Against Desktop Canonical Traces.
 *
 * Verifies that OnnxRuntimeInferenceBackend achieves 100% Greedy Token Match
 * and 100% Beam-3 Top-1 Match against authoritative desktop reference traces.
 */
class OnnxFp32ParityGateTest {

    private val targetLangs = listOf(
        TransliterationModelRegistry.HINDI_TAG,
        TransliterationModelRegistry.MARATHI_TAG,
        TransliterationModelRegistry.GUJARATI_TAG,
        TransliterationModelRegistry.PUNJABI_TAG
    )

    private val shortWords = listOf("kya", "ghar", "aaj", "kaam")
    private val mediumWords = listOf("bharat", "namaste", "online", "station")
    private val longWords = listOf("dhanyawad", "hospital", "prashasan", "zindagi")

    @Test
    fun testAllLanguagesOnnxFp32ParityGate() {
        val baseDir = File("src/main/assets/models/transliteration")
        val tracesFile = File(baseDir, "canonical_reference_traces.json")
        assertTrue("Traces file must exist: ${tracesFile.absolutePath}", tracesFile.exists())

        val tracesJson = tracesFile.readText(Charsets.UTF_8)
        val jsonRoot = JSONObject(tracesJson)
        val tracesArr = jsonRoot.getJSONArray("traces")
        val tracesMap = mutableMapOf<Pair<String, String>, JSONObject>()
        for (i in 0 until tracesArr.length()) {
            val obj = tracesArr.getJSONObject(i)
            tracesMap[Pair(obj.getString("language"), obj.getString("word"))] = obj
        }

        var totalGreedyTests = 0
        var matchingGreedyTests = 0
        var totalBeam3Tests = 0
        var matchingBeam3Top1 = 0
        var matchingBeam3Top3Set = 0
        var matchingFinalStrings = 0

        var maxOverallAbsLogitError = 0.0
        var sumLogitError = 0.0
        var logitCount = 0

        for (tag in targetLangs) {
            println("\n================================================================================")
            println("ONNX FP32 PARITY GATE AUDIT: $tag")
            println("================================================================================")

            val onnxFile = File(baseDir, "$tag.onnx")
            assertTrue("ONNX file must exist: ${onnxFile.absolutePath}", onnxFile.exists())
            val modelBytes = onnxFile.readBytes()

            val desc = TransliterationModelRegistry.getDescriptor(tag)
            assertNotNull("Descriptor must exist for $tag", desc)

            val backend = OnnxRuntimeInferenceBackend(desc!!, modelBytes)

            val testWords = listOf(shortWords[0], mediumWords[0], longWords[0])
            for (w in testWords) {
                val srcTokens = desc.sourceTokenizer.encode(w).toList()
                val trace = tracesMap[Pair(tag, w)]
                assertNotNull("Desktop canonical reference trace must exist for $tag - $w", trace)

                // 1. Step-1 Logits comparison
                val expectedStep1Arr = trace!!.getJSONArray("step1Logits")
                val candStep1 = backend.getStepLogits(srcTokens, listOf(1)) // 1 = BOS

                var step1MaxErr = 0.0
                var step1MeanErr = 0.0
                for (i in 0 until 128) {
                    val expVal = expectedStep1Arr.getDouble(i).toFloat()
                    val err = abs(expVal - candStep1[i]).toDouble()
                    if (err > step1MaxErr) step1MaxErr = err
                    step1MeanErr += err
                    if (err > maxOverallAbsLogitError) maxOverallAbsLogitError = err
                    sumLogitError += err
                    logitCount++
                }
                step1MeanErr /= 128.0

                // 2. Step-2 Logits comparison
                val expectedStep2Arr = trace.getJSONArray("step2LogitsPrefix14")
                val candStep2 = backend.getStepLogits(srcTokens, listOf(1, 4))
                var step2MaxErr = 0.0
                for (i in 0 until 128) {
                    val expVal = expectedStep2Arr.getDouble(i).toFloat()
                    val err = abs(expVal - candStep2[i]).toDouble()
                    if (err > step2MaxErr) step2MaxErr = err
                }

                // 3. Greedy sequence comparison
                val expectedGreedyJson = trace.getJSONArray("greedyTokens")
                val expectedGreedy = (0 until expectedGreedyJson.length()).map { expectedGreedyJson.getInt(it) }
                val candGreedy = backend.greedyDecode(srcTokens, maxSteps = minOf(32, w.length + 6))
                totalGreedyTests++
                val greedyMatch = (expectedGreedy == candGreedy)
                if (greedyMatch) matchingGreedyTests++

                // 4. Beam-3 sequence comparison
                val expectedBeam1Json = trace.getJSONArray("beam3Top1Tokens")
                val expectedBeam1 = (0 until expectedBeam1Json.length()).map { expectedBeam1Json.getInt(it) }

                val expectedBeam3Arr = trace.getJSONArray("beam3Top3Tokens")
                val expectedBeam3Set = (0 until expectedBeam3Arr.length()).map { bIdx ->
                    val arr = expectedBeam3Arr.getJSONArray(bIdx)
                    (0 until arr.length()).map { arr.getInt(it) }
                }.toSet()

                val candBeams = backend.beamDecode(srcTokens, beamWidth = 3, maxSteps = minOf(32, w.length + 6))

                totalBeam3Tests++
                val beam1Match = (expectedBeam1 == candBeams.firstOrNull())
                if (beam1Match) matchingBeam3Top1++

                val candSet = candBeams.toSet()
                val top3SetMatch = (expectedBeam3Set == candSet)
                if (top3SetMatch) matchingBeam3Top3Set++

                val expectedBeam1Str = trace.getString("beam3Top1String")
                val candStr = desc.targetTokenizer.decode(candBeams.firstOrNull() ?: emptyList())
                val strMatch = (expectedBeam1Str == candStr)
                if (strMatch) matchingFinalStrings++

                println("Word: '$w' (srcLen: ${srcTokens.size})")
                println("  STEP1_MAX_ABS_LOGIT_ERROR  = ${"%.6f".format(step1MaxErr)}")
                println("  STEP1_MEAN_ABS_LOGIT_ERROR = ${"%.6f".format(step1MeanErr)}")
                println("  STEP2_MAX_ABS_LOGIT_ERROR  = ${"%.6f".format(step2MaxErr)}")
                println("  GREEDY_MATCH               = $greedyMatch ($expectedGreedy vs $candGreedy)")
                println("  BEAM3_TOP1_MATCH           = $beam1Match ($expectedBeam1Str vs $candStr)")
                println("  BEAM3_TOP3_SET_MATCH       = $top3SetMatch")
            }
            backend.close()
        }

        val greedyMatchPct = (matchingGreedyTests * 100.0) / totalGreedyTests
        val beam1MatchPct = (matchingBeam3Top1 * 100.0) / totalBeam3Tests
        val beam3SetMatchPct = (matchingBeam3Top3Set * 100.0) / totalBeam3Tests
        val finalStringMatchPct = (matchingFinalStrings * 100.0) / totalBeam3Tests
        val meanOverallLogitErr = if (logitCount > 0) sumLogitError / logitCount else 0.0

        println("\n================================================================================")
        println("ONNX FP32 PARITY GATE SUMMARY:")
        println("MAX_ABS_LOGIT_ERROR                 = ${"%.6f".format(maxOverallAbsLogitError)}")
        println("MEAN_ABS_LOGIT_ERROR                = ${"%.6f".format(meanOverallLogitErr)}")
        println("GREEDY_TOKEN_SEQUENCE_MATCH_PERCENT = ${"%.2f".format(greedyMatchPct)}%")
        println("BEAM3_TOP1_MATCH_PERCENT            = ${"%.2f".format(beam1MatchPct)}%")
        println("BEAM3_TOP3_SET_MATCH_PERCENT        = ${"%.2f".format(beam3SetMatchPct)}%")
        println("FINAL_STRING_MATCH_PERCENT          = ${"%.2f".format(finalStringMatchPct)}%")
        println("================================================================================")

        // HARD GATES
        assertEquals("Hard Gate: GREEDY_TOKEN_SEQUENCE_MATCH_PERCENT must be 100%", 100.0, greedyMatchPct, 0.001)
        assertEquals("Hard Gate: BEAM3_TOP1_MATCH_PERCENT must be 100%", 100.0, beam1MatchPct, 0.001)
        assertTrue("Hard Gate: MAX_ABS_LOGIT_ERROR must be negligible (< 1e-4)", maxOverallAbsLogitError < 1e-4)
    }
}
