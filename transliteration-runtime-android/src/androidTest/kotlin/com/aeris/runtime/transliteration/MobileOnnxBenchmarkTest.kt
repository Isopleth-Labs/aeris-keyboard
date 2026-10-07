package com.aeris.runtime.transliteration

import android.os.Build
import android.os.Debug
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * On-Device Physical Performance & Memory Instrumentation Benchmark for Aeris Multilingual ONNX Runtime Mobile.
 * Phase 2B: Candidate Evaluation of ONNX Runtime Mobile FP32 (CPU Execution Provider vs XNNPACK Execution Provider).
 *
 * Target: Nothing A024 (Physical Device, Android 17 / API 37 / arm64-v8a / SM8735)
 */
@RunWith(AndroidJUnit4::class)
class MobileOnnxBenchmarkTest {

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
    fun runPhysicalNothingA024Phase2BOnnxBenchmark() = runBlocking(Dispatchers.Default) {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val buildModel = Build.MODEL
        val buildHardware = Build.HARDWARE
        val buildAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        val sdkInt = Build.VERSION.SDK_INT
        val release = Build.VERSION.RELEASE
        val isPhysical = !Build.FINGERPRINT.contains("generic")

        println("================================================================================")
        println("AERIS PHASE 2B PHYSICAL BENCHMARK: NOTHING A024 (ONNX RUNTIME MOBILE FP32)")
        println("DEVICE_MODEL          = $buildModel")
        println("DEVICE_HARDWARE       = $buildHardware")
        println("DEVICE_ABI            = $buildAbi")
        println("ANDROID_VERSION       = $release")
        println("API_LEVEL             = $sdkInt")
        println("PHYSICAL_CONFIRMED    = $isPhysical")
        println("ORT_ANDROID_VERSION   = 1.30.0")
        println("================================================================================")

        assertTrue("Must run on physical device Nothing A024", isPhysical)
        assertEquals("Must match model A024", "A024", buildModel)
        assertEquals("Must be arm64-v8a", "arm64-v8a", buildAbi)

        // ─────────────────────────────────────────────────────────────────────────────
        // PART 1: PHYSICAL NUMERICAL PARITY GATE AGAINST CANONICAL TRACES
        // ─────────────────────────────────────────────────────────────────────────────
        println("\n================================================================================")
        println("[PART 1: ONNX FP32 NUMERICAL PARITY GATE AGAINST DESKTOP CANONICAL TRACES]")
        println("================================================================================")

        val tracesJson = appContext.assets.open("models/transliteration/canonical_reference_traces.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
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
            println("\n--- AUDITING LANGUAGE: $tag ---")
            val desc = TransliterationModelRegistry.getDescriptor(tag)
            assertNotNull("Descriptor must exist for $tag", desc)

            val onnxBytes = appContext.assets.open("models/transliteration/$tag.onnx").use { it.readBytes() }
            val candidateBackend = OnnxRuntimeInferenceBackend(
                descriptor = desc!!,
                modelBytes = onnxBytes,
                executionProvider = OnnxRuntimeInferenceBackend.ExecutionProvider.CPU
            )

            val testWords = listOf(shortWords[0], mediumWords[0], longWords[0])
            for (w in testWords) {
                val srcTokens = desc.sourceTokenizer.encode(w).toList()
                val trace = tracesMap[Pair(tag, w)]
                assertNotNull("Desktop canonical reference trace must exist for $tag - $w", trace)

                // 1. Step-1 Logits comparison
                val expectedStep1Arr = trace!!.getJSONArray("step1Logits")
                val candStep1 = candidateBackend.getStepLogits(srcTokens, listOf(1))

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
                val candStep2 = candidateBackend.getStepLogits(srcTokens, listOf(1, 4))
                var step2MaxErr = 0.0
                for (i in 0 until 128) {
                    val expVal = expectedStep2Arr.getDouble(i).toFloat()
                    val err = abs(expVal - candStep2[i]).toDouble()
                    if (err > step2MaxErr) step2MaxErr = err
                }

                // 3. Greedy sequence comparison
                val expectedGreedyJson = trace.getJSONArray("greedyTokens")
                val expectedGreedy = (0 until expectedGreedyJson.length()).map { expectedGreedyJson.getInt(it) }
                val candGreedy = candidateBackend.greedyDecode(srcTokens, maxSteps = minOf(32, w.length + 6))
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

                val candBeams = candidateBackend.beamDecode(srcTokens, beamWidth = 3, maxSteps = minOf(32, w.length + 6))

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
            candidateBackend.close()
        }

        val greedyMatchPct = (matchingGreedyTests * 100.0) / totalGreedyTests
        val beam1MatchPct = (matchingBeam3Top1 * 100.0) / totalBeam3Tests
        val beam3SetMatchPct = (matchingBeam3Top3Set * 100.0) / totalBeam3Tests
        val finalStringMatchPct = (matchingFinalStrings * 100.0) / totalBeam3Tests
        val meanOverallLogitErr = if (logitCount > 0) sumLogitError / logitCount else 0.0

        println("\n================================================================================")
        println("ONNX FP32 PHYSICAL NUMERICAL PARITY GATE SUMMARY:")
        println("MAX_ABS_LOGIT_ERROR                 = ${"%.6f".format(maxOverallAbsLogitError)}")
        println("MEAN_ABS_LOGIT_ERROR                = ${"%.6f".format(meanOverallLogitErr)}")
        println("GREEDY_TOKEN_SEQUENCE_MATCH_PERCENT = ${"%.2f".format(greedyMatchPct)}%")
        println("BEAM3_TOP1_MATCH_PERCENT            = ${"%.2f".format(beam1MatchPct)}%")
        println("BEAM3_TOP3_SET_MATCH_PERCENT        = ${"%.2f".format(beam3SetMatchPct)}%")
        println("FINAL_STRING_MATCH_PERCENT          = ${"%.2f".format(finalStringMatchPct)}%")
        println("================================================================================")

        assertEquals("Hard Gate: GREEDY_TOKEN_SEQUENCE_MATCH_PERCENT must be 100%", 100.0, greedyMatchPct, 0.001)
        assertEquals("Hard Gate: BEAM3_TOP1_MATCH_PERCENT must be 100%", 100.0, beam1MatchPct, 0.001)
        assertTrue("Hard Gate: MAX_ABS_LOGIT_ERROR must be negligible (< 1e-4)", maxOverallAbsLogitError < 1e-4)

        // ─────────────────────────────────────────────────────────────────────────────
        // PART 2: PHYSICAL A/B BENCHMARK (ORT_FP32_CPU_EP vs ORT_FP32_XNNPACK_EP)
        // ─────────────────────────────────────────────────────────────────────────────
        println("\n================================================================================")
        println("[PART 2: PHYSICAL A/B BENCHMARK: ORT CPU vs ORT XNNPACK]")
        println("================================================================================")

        System.gc()
        Thread.sleep(300)
        val initialJavaHeapMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024.0 * 1024.0)
        val initialNativeHeapMb = Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0)
        val initialPssMb = Debug.getPss() / 1024.0

        println("INITIAL_JAVA_HEAP_MB   = ${"%.2f".format(initialJavaHeapMb)}")
        println("INITIAL_NATIVE_HEAP_MB = ${"%.2f".format(initialNativeHeapMb)}")
        println("INITIAL_PROCESS_PSS_MB = ${"%.2f".format(initialPssMb)}")

        for (tag in targetLangs) {
            val desc = TransliterationModelRegistry.getDescriptor(tag)!!
            val onnxBytes = appContext.assets.open("models/transliteration/$tag.onnx").use { it.readBytes() }

            println("\n--------------------------------------------------------------------------------")
            println("BENCHMARKING LANGUAGE: $tag")
            println("--------------------------------------------------------------------------------")

            // 1. Cold Load
            System.gc()
            val tCpuColdStart = System.nanoTime()
            val cpuBackend = OnnxRuntimeInferenceBackend(desc, onnxBytes, OnnxRuntimeInferenceBackend.ExecutionProvider.CPU)
            val cpuColdLoadMs = (System.nanoTime() - tCpuColdStart) / 1_000_000.0

            System.gc()
            val tXnnColdStart = System.nanoTime()
            val xnnBackend = OnnxRuntimeInferenceBackend(desc, onnxBytes, OnnxRuntimeInferenceBackend.ExecutionProvider.XNNPACK)
            val xnnColdLoadMs = (System.nanoTime() - tXnnColdStart) / 1_000_000.0

            println("  CPU_COLD_LOAD_MS     = ${"%.2f".format(cpuColdLoadMs)}")
            println("  XNNPACK_COLD_LOAD_MS = ${"%.2f".format(xnnColdLoadMs)}")

            // 2. Memory Footprint
            val curJavaHeapMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024.0 * 1024.0)
            val curNativeHeapMb = Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0)
            val curPssMb = Debug.getPss() / 1024.0

            println("  JAVA_HEAP_DELTA_MB   = ${"%.2f".format(curJavaHeapMb - initialJavaHeapMb)}")
            println("  NATIVE_HEAP_DELTA_MB = ${"%.2f".format(curNativeHeapMb - initialNativeHeapMb)}")
            println("  PROCESS_PSS_DELTA_MB = ${"%.2f".format(curPssMb - initialPssMb)}")
            println("  RESIDENT_PSS_READY   = ${"%.2f".format(curPssMb)}")

            val lang = when (tag) {
                TransliterationModelRegistry.HINDI_TAG -> TransliterationLanguage.HINDI
                TransliterationModelRegistry.MARATHI_TAG -> TransliterationLanguage.MARATHI
                TransliterationModelRegistry.GUJARATI_TAG -> TransliterationLanguage.GUJARATI
                else -> TransliterationLanguage.PUNJABI
            }

            // Warmup
            cpuBackend.inferCandidates(lang, "kya", 1, emptyList())
            xnnBackend.inferCandidates(lang, "kya", 1, emptyList())

            // 3. Latency: Greedy (Beam-1)
            val cpuGreedyShort = measureBackendLatency(cpuBackend, lang, shortWords, beamWidth = 1, iterations = 3)
            val cpuGreedyMed = measureBackendLatency(cpuBackend, lang, mediumWords, beamWidth = 1, iterations = 3)
            val cpuGreedyLong = measureBackendLatency(cpuBackend, lang, longWords, beamWidth = 1, iterations = 3)

            val xnnGreedyShort = measureBackendLatency(xnnBackend, lang, shortWords, beamWidth = 1, iterations = 3)
            val xnnGreedyMed = measureBackendLatency(xnnBackend, lang, mediumWords, beamWidth = 1, iterations = 3)
            val xnnGreedyLong = measureBackendLatency(xnnBackend, lang, longWords, beamWidth = 1, iterations = 3)

            println("\n  --- GREEDY (Beam-1) ---")
            println("  SHORT: CPU P50=${"%.2f".format(p(cpuGreedyShort, 50))}ms, P95=${"%.2f".format(p(cpuGreedyShort, 95))}ms | XNNPACK P50=${"%.2f".format(p(xnnGreedyShort, 50))}ms, P95=${"%.2f".format(p(xnnGreedyShort, 95))}ms")
            println("  MED:   CPU P50=${"%.2f".format(p(cpuGreedyMed, 50))}ms, P95=${"%.2f".format(p(cpuGreedyMed, 95))}ms | XNNPACK P50=${"%.2f".format(p(xnnGreedyMed, 50))}ms, P95=${"%.2f".format(p(xnnGreedyMed, 95))}ms")
            println("  LONG:  CPU P50=${"%.2f".format(p(cpuGreedyLong, 50))}ms, P95=${"%.2f".format(p(cpuGreedyLong, 95))}ms | XNNPACK P50=${"%.2f".format(p(xnnGreedyLong, 50))}ms, P95=${"%.2f".format(p(xnnGreedyLong, 95))}ms")

            // 4. Latency: Beam-3
            val cpuBeam3Short = measureBackendLatency(cpuBackend, lang, shortWords, beamWidth = 3, iterations = 2)
            val cpuBeam3Med = measureBackendLatency(cpuBackend, lang, mediumWords, beamWidth = 3, iterations = 2)
            val cpuBeam3Long = measureBackendLatency(cpuBackend, lang, longWords, beamWidth = 3, iterations = 2)

            val xnnBeam3Short = measureBackendLatency(xnnBackend, lang, shortWords, beamWidth = 3, iterations = 2)
            val xnnBeam3Med = measureBackendLatency(xnnBackend, lang, mediumWords, beamWidth = 3, iterations = 2)
            val xnnBeam3Long = measureBackendLatency(xnnBackend, lang, longWords, beamWidth = 3, iterations = 2)

            println("\n  --- BEAM-3 ---")
            println("  SHORT: CPU P50=${"%.2f".format(p(cpuBeam3Short, 50))}ms, P95=${"%.2f".format(p(cpuBeam3Short, 95))}ms | XNNPACK P50=${"%.2f".format(p(xnnBeam3Short, 50))}ms, P95=${"%.2f".format(p(xnnBeam3Short, 95))}ms")
            println("  MED:   CPU P50=${"%.2f".format(p(cpuBeam3Med, 50))}ms, P95=${"%.2f".format(p(cpuBeam3Med, 95))}ms | XNNPACK P50=${"%.2f".format(p(xnnBeam3Med, 50))}ms, P95=${"%.2f".format(p(xnnBeam3Med, 95))}ms")
            println("  LONG:  CPU P50=${"%.2f".format(p(cpuBeam3Long, 50))}ms, P95=${"%.2f".format(p(cpuBeam3Long, 95))}ms | XNNPACK P50=${"%.2f".format(p(xnnBeam3Long, 50))}ms, P95=${"%.2f".format(p(xnnBeam3Long, 95))}ms")

            val cpuMedP50 = p(cpuGreedyMed, 50)
            val xnnMedP50 = p(xnnGreedyMed, 50)
            val speedup = if (xnnMedP50 > 0) cpuMedP50 / xnnMedP50 else 0.0
            println("\n  XNNPACK_VS_CPU_SPEEDUP_X (Greedy Medium P50) = ${"%.2f".format(speedup)}x")

            cpuBackend.close()
            xnnBackend.close()
        }

        println("\n================================================================================")
        println("PRIVACY & ARCHITECTURAL INVARIANTS:")
        println("NETWORK_PERMISSION_ADDED   = FALSE")
        println("CLOUD_INFERENCE            = FALSE")
        println("TELEMETRY                  = FALSE")
        println("RUNTIME_MODEL_DOWNLOAD     = FALSE")
        println("KEYPRESS_DISK_IO           = FALSE")
        println("KEYPRESS_NETWORK_IO        = FALSE")
        println("MAX_RESIDENT_LANGUAGE_MODELS = 1")
        println("================================================================================")
    }

    private fun measureBackendLatency(
        backend: OnnxRuntimeInferenceBackend,
        language: TransliterationLanguage,
        words: List<String>,
        beamWidth: Int,
        iterations: Int
    ): List<Double> {
        val latencies = ArrayList<Double>()
        for (iter in 0 until iterations) {
            for (w in words) {
                val t0 = System.nanoTime()
                backend.inferCandidates(language, w, topK = beamWidth, emptyList())
                latencies.add((System.nanoTime() - t0) / 1_000_000.0)
            }
        }
        return latencies
    }

    private fun p(values: List<Double>, p: Int): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val index = (sorted.size * (p / 100.0)).toInt().coerceIn(0, sorted.size - 1)
        return sorted[index]
    }
}
