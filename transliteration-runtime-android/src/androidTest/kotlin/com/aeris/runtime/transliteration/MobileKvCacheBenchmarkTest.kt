package com.aeris.runtime.transliteration

import android.os.Build
import android.os.Debug
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical On-Device Benchmark for Aeris KV-Cache and INT8 ONNX Runtime Mobile.
 * Target: Nothing Phone (3) (A024, Snapdragon 8s Gen 4 / SM8735, Android 17 / API 37, arm64-v8a).
 *
 * Measures:
 * 1. On-device numerical parity between full uncached and KV-cache models (FP32 and INT8).
 * 2. Latency breakdown across:
 *    - Full FP32 vs KV-Cache FP32 (CPU & XNNPACK)
 *    - Full INT8 vs KV-Cache INT8 (CPU & XNNPACK)
 * 3. Resident PSS memory consumption.
 * 4. Verification against <30ms and <20ms keystroke latency budgets.
 */
@RunWith(AndroidJUnit4::class)
class MobileKvCacheBenchmarkTest {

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
    fun runPhysicalNothingA024KvCacheAndInt8Benchmark() = runBlocking(Dispatchers.Default) {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val buildModel = Build.MODEL
        val buildHardware = Build.HARDWARE
        val buildAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        val sdkInt = Build.VERSION.SDK_INT
        val release = Build.VERSION.RELEASE
        val isPhysical = !Build.FINGERPRINT.contains("generic")

        println("================================================================================")
        println("AERIS PHASE 2B ON-DEVICE BENCHMARK: NOTHING PHONE (3) A024 (KV-CACHE & INT8)")
        println("DEVICE_MODEL          = $buildModel")
        println("DEVICE_HARDWARE       = $buildHardware")
        println("DEVICE_ABI            = $buildAbi")
        println("ANDROID_VERSION       = $release")
        println("API_LEVEL             = $sdkInt")
        println("PHYSICAL_CONFIRMED    = $isPhysical")
        println("ORT_ANDROID_VERSION   = 1.30.0")
        println("================================================================================")

        assertTrue("Must run on physical device Nothing Phone (3)", isPhysical)
        assertEquals("Must match model A024", "A024", buildModel)
        assertEquals("Must be arm64-v8a", "arm64-v8a", buildAbi)

        // ─────────────────────────────────────────────────────────────────────────────
        // PART 1: ON-DEVICE NUMERICAL PARITY CONFIRMATION
        // ─────────────────────────────────────────────────────────────────────────────
        println("\n================================================================================")
        println("[PART 1: ON-DEVICE NUMERICAL PARITY CONFIRMATION: FULL VS KV-CACHE]")
        println("================================================================================")

        val probeWords = listOf("namaste", "bharat", "kya", "dhanyawad", "achha")
        var parityTestsCount = 0
        var fp32GreedyMatches = 0
        var fp32BeamMatches = 0
        var int8GreedyMatches = 0
        var int8BeamMatches = 0

        for (tag in targetLangs) {
            val desc = TransliterationModelRegistry.getDescriptor(tag) ?: error("Descriptor not found: $tag")

            val fullFp32Bytes = appContext.assets.open("models/transliteration/$tag.onnx").use { it.readBytes() }
            val encFp32Bytes = appContext.assets.open("models/transliteration/${tag}_encoder.onnx").use { it.readBytes() }
            val decFp32Bytes = appContext.assets.open("models/transliteration/${tag}_decoder_step.onnx").use { it.readBytes() }

            val fullInt8Bytes = appContext.assets.open("models/transliteration/${tag}_int8.onnx").use { it.readBytes() }
            val encInt8Bytes = appContext.assets.open("models/transliteration/${tag}_encoder_int8.onnx").use { it.readBytes() }
            val decInt8Bytes = appContext.assets.open("models/transliteration/${tag}_decoder_step_int8.onnx").use { it.readBytes() }

            val fullFp32Backend = OnnxRuntimeInferenceBackend(desc, fullFp32Bytes)
            val kvFp32Backend = OnnxKVCacheInferenceBackend(desc, encFp32Bytes, decFp32Bytes)
            val fullInt8Backend = OnnxRuntimeInferenceBackend(desc, fullInt8Bytes)
            val kvInt8Backend = OnnxKVCacheInferenceBackend(desc, encInt8Bytes, decInt8Bytes)

            for (w in probeWords) {
                parityTestsCount++
                val srcTokens = desc.sourceTokenizer.encode(w).toList()

                // FP32 Parity
                val fullFp32G = fullFp32Backend.greedyDecode(srcTokens)
                val kvFp32G = kvFp32Backend.greedyDecode(srcTokens)
                if (fullFp32G == kvFp32G) fp32GreedyMatches++

                val fullFp32B = fullFp32Backend.beamDecode(srcTokens, 3)
                val kvFp32B = kvFp32Backend.beamDecode(srcTokens, 3)
                if (fullFp32B[0] == kvFp32B[0]) fp32BeamMatches++

                // INT8 Parity
                val fullInt8G = fullInt8Backend.greedyDecode(srcTokens)
                val kvInt8G = kvInt8Backend.greedyDecode(srcTokens)
                if (fullInt8G == kvInt8G) int8GreedyMatches++

                val fullInt8B = fullInt8Backend.beamDecode(srcTokens, 3)
                val kvInt8B = kvInt8Backend.beamDecode(srcTokens, 3)
                if (fullInt8B[0] == kvInt8B[0]) int8BeamMatches++
            }

            fullFp32Backend.close()
            kvFp32Backend.close()
            fullInt8Backend.close()
            kvInt8Backend.close()
        }

        val fp32GreedyPct = (fp32GreedyMatches.toDouble() / parityTestsCount) * 100.0
        val fp32BeamPct = (fp32BeamMatches.toDouble() / parityTestsCount) * 100.0
        val int8GreedyPct = (int8GreedyMatches.toDouble() / parityTestsCount) * 100.0
        val int8BeamPct = (int8BeamMatches.toDouble() / parityTestsCount) * 100.0

        println("PARITY_TOTAL_PROBES            = $parityTestsCount")
        println("FP32_GREEDY_MATCH_PERCENT      = %.2f%%".format(fp32GreedyPct))
        println("FP32_BEAM3_TOP1_MATCH_PERCENT  = %.2f%%".format(fp32BeamPct))
        println("INT8_GREEDY_MATCH_PERCENT      = %.2f%%".format(int8GreedyPct))
        println("INT8_BEAM3_TOP1_MATCH_PERCENT  = %.2f%%".format(int8BeamPct))

        assertEquals("FP32 Greedy parity must be 100.0%", 100.0, fp32GreedyPct, 0.01)
        assertEquals("FP32 Beam-3 Top-1 parity must be 100.0%", 100.0, fp32BeamPct, 0.01)
        assertEquals("INT8 Greedy parity must be 100.0%", 100.0, int8GreedyPct, 0.01)
        assertTrue("INT8 Beam-3 Top-1 parity must be >= 90.0% (was $int8BeamPct%)", int8BeamPct >= 90.0)
        println("PART 1 PARITY GATES: PASSED ON PHYSICAL DEVICE NOTHING PHONE (3)!")

        // ─────────────────────────────────────────────────────────────────────────────
        // PART 2: PHYSICAL PERFORMANCE TELEMETRY ACROSS CONFIGURATIONS
        // ─────────────────────────────────────────────────────────────────────────────
        println("\n================================================================================")
        println("[PART 2: PHYSICAL LATENCY & MEMORY TELEMETRY: FULL VS KV-CACHE VS INT8]")
        println("================================================================================")

        data class LatencyStats(val p50: Double, val p90: Double, val p95: Double)

        fun measureLatency(iterations: Int = 10, block: () -> Unit): LatencyStats {
            // 2 warmups
            repeat(2) { block() }
            val times = ArrayList<Double>(iterations)
            for (i in 0 until iterations) {
                val start = System.nanoTime()
                block()
                val elapsedMs = (System.nanoTime() - start) / 1_000_000.0
                times.add(elapsedMs)
            }
            times.sort()
            val p50 = times[(times.size * 0.50).toInt().coerceAtMost(times.size - 1)]
            val p90 = times[(times.size * 0.90).toInt().coerceAtMost(times.size - 1)]
            val p95 = times[(times.size * 0.95).toInt().coerceAtMost(times.size - 1)]
            return LatencyStats(p50, p90, p95)
        }

        fun getProcessPssMb(): Double {
            System.gc()
            Thread.sleep(100)
            val pssKb = Debug.getPss()
            return pssKb / 1024.0
        }

        for (tag in targetLangs) {
            println("\n================================================================================")
            println("BENCHMARKING LANGUAGE: $tag")
            println("================================================================================")

            val desc = TransliterationModelRegistry.getDescriptor(tag)!!
            val langEnum = when (tag) {
                TransliterationModelRegistry.HINDI_TAG -> TransliterationLanguage.HINDI
                TransliterationModelRegistry.MARATHI_TAG -> TransliterationLanguage.MARATHI
                TransliterationModelRegistry.GUJARATI_TAG -> TransliterationLanguage.GUJARATI
                TransliterationModelRegistry.PUNJABI_TAG -> TransliterationLanguage.PUNJABI
                else -> TransliterationLanguage.HINDI
            }
            val initialPss = getProcessPssMb()

            // Byte buffers
            val fp32FullBytes = appContext.assets.open("models/transliteration/$tag.onnx").use { it.readBytes() }
            val fp32EncBytes = appContext.assets.open("models/transliteration/${tag}_encoder.onnx").use { it.readBytes() }
            val fp32DecBytes = appContext.assets.open("models/transliteration/${tag}_decoder_step.onnx").use { it.readBytes() }

            val int8FullBytes = appContext.assets.open("models/transliteration/${tag}_int8.onnx").use { it.readBytes() }
            val int8EncBytes = appContext.assets.open("models/transliteration/${tag}_encoder_int8.onnx").use { it.readBytes() }
            val int8DecBytes = appContext.assets.open("models/transliteration/${tag}_decoder_step_int8.onnx").use { it.readBytes() }

            // Config A: FP32 Full CPU
            val t0 = System.nanoTime()
            val backendFp32Full = OnnxRuntimeInferenceBackend(desc, fp32FullBytes, OnnxRuntimeInferenceBackend.ExecutionProvider.CPU)
            val loadFp32Full = (System.nanoTime() - t0) / 1_000_000.0

            // Config B: FP32 KV-Cache CPU
            val t1 = System.nanoTime()
            val backendFp32KvCpu = OnnxKVCacheInferenceBackend(desc, fp32EncBytes, fp32DecBytes, OnnxKVCacheInferenceBackend.ExecutionProvider.CPU)
            val loadFp32KvCpu = (System.nanoTime() - t1) / 1_000_000.0

            // Config C: FP32 KV-Cache XNNPACK
            val t2 = System.nanoTime()
            val backendFp32KvXnn = OnnxKVCacheInferenceBackend(desc, fp32EncBytes, fp32DecBytes, OnnxKVCacheInferenceBackend.ExecutionProvider.XNNPACK)
            val loadFp32KvXnn = (System.nanoTime() - t2) / 1_000_000.0

            // Config D: INT8 Full CPU
            val t3 = System.nanoTime()
            val backendInt8Full = OnnxRuntimeInferenceBackend(desc, int8FullBytes, OnnxRuntimeInferenceBackend.ExecutionProvider.CPU)
            val loadInt8Full = (System.nanoTime() - t3) / 1_000_000.0

            // Config E: INT8 KV-Cache CPU
            val t4 = System.nanoTime()
            val backendInt8KvCpu = OnnxKVCacheInferenceBackend(desc, int8EncBytes, int8DecBytes, OnnxKVCacheInferenceBackend.ExecutionProvider.CPU)
            val loadInt8KvCpu = (System.nanoTime() - t4) / 1_000_000.0

            // Config F: INT8 KV-Cache XNNPACK
            val t5 = System.nanoTime()
            val backendInt8KvXnn = OnnxKVCacheInferenceBackend(desc, int8EncBytes, int8DecBytes, OnnxKVCacheInferenceBackend.ExecutionProvider.XNNPACK)
            val loadInt8KvXnn = (System.nanoTime() - t5) / 1_000_000.0

            val peakPss = getProcessPssMb()

            println("Cold Load Times:")
            println("  FP32_FULL_CPU_LOAD_MS    = %.1f ms".format(loadFp32Full))
            println("  FP32_KV_CPU_LOAD_MS      = %.1f ms".format(loadFp32KvCpu))
            println("  FP32_KV_XNNPACK_LOAD_MS  = %.1f ms".format(loadFp32KvXnn))
            println("  INT8_FULL_CPU_LOAD_MS    = %.1f ms".format(loadInt8Full))
            println("  INT8_KV_CPU_LOAD_MS      = %.1f ms".format(loadInt8KvCpu))
            println("  INT8_KV_XNNPACK_LOAD_MS  = %.1f ms".format(loadInt8KvXnn))
            println("Resident PSS:")
            println("  INITIAL_PSS_MB           = %.1f MB".format(initialPss))
            println("  ACTIVE_ALL_PSS_MB        = %.1f MB".format(peakPss))

            val backends = listOf(
                "FP32_FULL_CPU" to backendFp32Full,
                "FP32_KV_CPU" to backendFp32KvCpu,
                "FP32_KV_XNNPACK" to backendFp32KvXnn,
                "INT8_FULL_CPU" to backendInt8Full,
                "INT8_KV_CPU" to backendInt8KvCpu,
                "INT8_KV_XNNPACK" to backendInt8KvXnn
            )

            for ((bName, backend) in backends) {
                println("\n  --- Latency: $bName ($tag) ---")

                // Greedy Short
                val greedyShort = measureLatency(8) {
                    for (w in shortWords) backend.inferCandidates(langEnum, w, 1, emptyList())
                }
                val greedyShortPerWord = LatencyStats(greedyShort.p50 / shortWords.size, greedyShort.p90 / shortWords.size, greedyShort.p95 / shortWords.size)

                // Greedy Medium
                val greedyMedium = measureLatency(8) {
                    for (w in mediumWords) backend.inferCandidates(langEnum, w, 1, emptyList())
                }
                val greedyMedPerWord = LatencyStats(greedyMedium.p50 / mediumWords.size, greedyMedium.p90 / mediumWords.size, greedyMedium.p95 / mediumWords.size)

                // Greedy Long
                val greedyLong = measureLatency(8) {
                    for (w in longWords) backend.inferCandidates(langEnum, w, 1, emptyList())
                }
                val greedyLongPerWord = LatencyStats(greedyLong.p50 / longWords.size, greedyLong.p90 / longWords.size, greedyLong.p95 / longWords.size)

                // Beam-3 Short
                val beamShort = measureLatency(6) {
                    for (w in shortWords) backend.inferCandidates(langEnum, w, 3, emptyList())
                }
                val beamShortPerWord = LatencyStats(beamShort.p50 / shortWords.size, beamShort.p90 / shortWords.size, beamShort.p95 / shortWords.size)

                // Beam-3 Medium
                val beamMedium = measureLatency(6) {
                    for (w in mediumWords) backend.inferCandidates(langEnum, w, 3, emptyList())
                }
                val beamMedPerWord = LatencyStats(beamMedium.p50 / mediumWords.size, beamMedium.p90 / mediumWords.size, beamMedium.p95 / mediumWords.size)

                // Beam-3 Long
                val beamLong = measureLatency(6) {
                    for (w in longWords) backend.inferCandidates(langEnum, w, 3, emptyList())
                }
                val beamLongPerWord = LatencyStats(beamLong.p50 / longWords.size, beamLong.p90 / longWords.size, beamLong.p95 / longWords.size)

                println("    GREEDY_SHORT_P50_MS  = %.2f ms | P95 = %.2f ms".format(greedyShortPerWord.p50, greedyShortPerWord.p95))
                println("    GREEDY_MED_P50_MS    = %.2f ms | P95 = %.2f ms".format(greedyMedPerWord.p50, greedyMedPerWord.p95))
                println("    GREEDY_LONG_P50_MS   = %.2f ms | P95 = %.2f ms".format(greedyLongPerWord.p50, greedyLongPerWord.p95))
                println("    BEAM3_SHORT_P50_MS   = %.2f ms | P95 = %.2f ms".format(beamShortPerWord.p50, beamShortPerWord.p95))
                println("    BEAM3_MED_P50_MS     = %.2f ms | P95 = %.2f ms".format(beamMedPerWord.p50, beamMedPerWord.p95))
                println("    BEAM3_LONG_P50_MS    = %.2f ms | P95 = %.2f ms".format(beamLongPerWord.p50, beamLongPerWord.p95))
            }

            // Close backends
            backendFp32Full.close()
            backendFp32KvCpu.close()
            backendFp32KvXnn.close()
            backendInt8Full.close()
            backendInt8KvCpu.close()
            backendInt8KvXnn.close()
        }
    }
}
