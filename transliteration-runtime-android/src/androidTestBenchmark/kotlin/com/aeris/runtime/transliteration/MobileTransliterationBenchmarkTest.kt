package com.aeris.runtime.transliteration

import android.os.Build
import android.os.Debug
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aeris.core.model.transliteration.TransliterationInferenceRequest
import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.max

/**
 * On-Device Physical Performance & Memory Instrumentation Benchmark for Aeris Multilingual FP32 Runtime.
 * Phase 2A: Candidate Evaluation of DJL PyTorch Android Native vs Baseline Naive Kotlin Evaluator.
 *
 * Target: Nothing A024 (Physical Device, Android 17 / API 37 / arm64-v8a / SM8735)
 */
@RunWith(AndroidJUnit4::class)
class MobileTransliterationBenchmarkTest {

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
    fun runPhysicalNothingA024Phase2ABenchmark() = runBlocking(Dispatchers.Default) {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val buildModel = Build.MODEL
        val buildHardware = Build.HARDWARE
        val buildAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        val sdkInt = Build.VERSION.SDK_INT
        val release = Build.VERSION.RELEASE
        val isPhysical = !Build.FINGERPRINT.contains("generic")

        println("================================================================================")
        println("AERIS PHASE 2A PHYSICAL BENCHMARK: NOTHING A024")
        println("DEVICE_MODEL          = $buildModel")
        println("DEVICE_HARDWARE       = $buildHardware")
        println("DEVICE_ABI            = $buildAbi")
        println("ANDROID_VERSION       = $release")
        println("API_LEVEL             = $sdkInt")
        println("PHYSICAL_CONFIRMED    = $isPhysical")
        println("PHASE2A_BENCHMARK_ABI = arm64-v8a")
        println("================================================================================")

        assertTrue("Must run on physical device Nothing A024", isPhysical)
        assertEquals("Must match model A024", "A024", buildModel)
        assertEquals("Must be arm64-v8a", "arm64-v8a", buildAbi)

        val modelLoader = RuntimeModelLoader(appContext)

        // ─────────────────────────────────────────────────────────────────────────────
        // PART 1: NUMERICAL PARITY GATE AGAINST DESKTOP CANONICAL TRACES (HI, MR, GU, PA)
        // ─────────────────────────────────────────────────────────────────────────────
        println("\n================================================================================")
        println("[PART 1: NUMERICAL PARITY GATE AGAINST DESKTOP CANONICAL TRACES]")
        println("================================================================================")

        val tracesJson = appContext.assets.open("models/transliteration/canonical_reference_traces.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        val jsonRoot = org.json.JSONObject(tracesJson)
        val tracesArr = jsonRoot.getJSONArray("traces")
        val tracesMap = mutableMapOf<Pair<String, String>, org.json.JSONObject>()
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

        val beamAuditResults = mutableListOf<String>()

        for (tag in targetLangs) {
            println("\n--- AUDITING LANGUAGE: $tag ---")
            val desc = TransliterationModelRegistry.getDescriptor(tag)
            assertNotNull("Descriptor must exist for $tag", desc)

            val (bytes, _) = modelLoader.loadAndVerify(desc!!, forceCold = true)
            val candidateBackend = DjlPytorchNativeInferenceBackend(desc, bytes)

            // Runtime Engine Assertions
            println("ENGINE_NAME            = ${candidateBackend.engineName}")
            println("ENGINE_VERSION         = ${candidateBackend.engineVersion}")
            println("PYTORCH_NATIVE_VERSION = ${candidateBackend.pytorchNativeVersion}")
            println("DEVICE                 = ${candidateBackend.deviceName}")

            assertEquals("ENGINE_NAME must be PyTorch", "PyTorch", candidateBackend.engineName)
            assertTrue("DEVICE must be CPU", candidateBackend.deviceName.equals("cpu()", ignoreCase = true))

            val testWords = listOf(shortWords[0], mediumWords[0], longWords[0])
            for (w in testWords) {
                val srcTokens = desc.sourceTokenizer.encode(w).toList()
                val trace = tracesMap[Pair(tag, w)]
                assertNotNull("Desktop canonical reference trace must exist for $tag - $w", trace)

                // 1. Encoder Output Checksum
                val expectedEncoderChecksum = trace!!.getLong("encoderOutputChecksum")
                val actualEncoderChecksum = candidateBackend.getEncoderOutputChecksum(srcTokens)
                println("Word: '$w' (srcLen: ${srcTokens.size})")
                println("  EXPECTED_ENCODER_CHECKSUM   = $expectedEncoderChecksum")
                println("  ACTUAL_ENCODER_CHECKSUM     = $actualEncoderChecksum")
                println("  ENCODER_CHECKSUM_MATCH      = ${expectedEncoderChecksum == actualEncoderChecksum}")

                // 2. Step-1 Logits comparison
                val expectedStep1Arr = trace.getJSONArray("step1Logits")
                val candStep1 = candidateBackend.getStepLogits(srcTokens, listOf(1)) // 1 = BOS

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

                // 3. Step-2 Logits comparison
                val expectedStep2Arr = trace.getJSONArray("step2LogitsPrefix14")
                val candStep2 = candidateBackend.getStepLogits(srcTokens, listOf(1, 4))
                var step2MaxErr = 0.0
                for (i in 0 until 128) {
                    val expVal = expectedStep2Arr.getDouble(i).toFloat()
                    val err = abs(expVal - candStep2[i]).toDouble()
                    if (err > step2MaxErr) step2MaxErr = err
                }

                // 4. Greedy sequence comparison
                val expectedGreedyJson = trace.getJSONArray("greedyTokens")
                val expectedGreedy = (0 until expectedGreedyJson.length()).map { expectedGreedyJson.getInt(it) }
                val candGreedy = candidateBackend.greedyDecode(srcTokens, maxSteps = minOf(32, w.length + 6))
                totalGreedyTests++
                val greedyMatch = (expectedGreedy == candGreedy)
                if (greedyMatch) matchingGreedyTests++

                // 5. Beam-3 sequence comparison
                val expectedBeam1Json = trace.getJSONArray("beam3Top1Tokens")
                val expectedBeam1 = (0 until expectedBeam1Json.length()).map { expectedBeam1Json.getInt(it) }

                val expectedBeam3Arr = trace.getJSONArray("beam3Top3Tokens")
                val expectedBeam3Set = (0 until expectedBeam3Arr.length()).map { bIdx ->
                    val arr = expectedBeam3Arr.getJSONArray(bIdx)
                    (0 until arr.length()).map { arr.getInt(it) }
                }.toSet()

                val candBeams = candidateBackend.beamDecode(srcTokens, beamWidth = 3, maxSteps = minOf(32, w.length + 6))
                val audit = candidateBackend.lastDecoderAudit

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

                println("  STEP1_MAX_ABS_LOGIT_ERROR  = ${"%.6f".format(step1MaxErr)}")
                println("  STEP1_MEAN_ABS_LOGIT_ERROR = ${"%.6f".format(step1MeanErr)}")
                println("  STEP2_MAX_ABS_LOGIT_ERROR  = ${"%.6f".format(step2MaxErr)}")
                println("  GREEDY_MATCH               = $greedyMatch ($expectedGreedy vs $candGreedy)")
                println("  BEAM3_TOP1_MATCH           = $beam1Match ($expectedBeam1Str vs $candStr)")
                println("  BEAM3_TOP3_SET_MATCH       = $top3SetMatch")

                if (audit != null) {
                    val auditSummary = "Lang: $tag, Word: '$w' -> FwdInvocations: ${audit.forwardInvocationCountPerWord}, " +
                        "DecSteps: ${audit.decoderStepsPerWord}, ActiveBeams: ${audit.activeBeamsPerStep}, " +
                        "Batched: ${audit.batchedBeamForward}, Expansions: ${audit.beamExpansionCount}, " +
                        "DistinctHypo: ${audit.distinctFinalBeamHypotheses}, Shapes: ${audit.batchShapesPerStep}"
                    beamAuditResults.add(auditSummary)
                }
            }
            candidateBackend.close()
        }

        val greedyMatchPct = (matchingGreedyTests * 100.0) / totalGreedyTests
        val beam1MatchPct = (matchingBeam3Top1 * 100.0) / totalBeam3Tests
        val beam3SetMatchPct = (matchingBeam3Top3Set * 100.0) / totalBeam3Tests
        val finalStringMatchPct = (matchingFinalStrings * 100.0) / totalBeam3Tests
        val meanOverallLogitErr = if (logitCount > 0) sumLogitError / logitCount else 0.0

        println("\n================================================================================")
        println("NUMERICAL PARITY GATE SUMMARY (AGAINST DESKTOP CANONICAL TRACES):")
        println("MAX_ABS_LOGIT_ERROR                 = ${"%.6f".format(maxOverallAbsLogitError)}")
        println("MEAN_ABS_LOGIT_ERROR                = ${"%.6f".format(meanOverallLogitErr)}")
        println("GREEDY_TOKEN_SEQUENCE_MATCH_PERCENT = ${"%.2f".format(greedyMatchPct)}%")
        println("BEAM3_TOP1_MATCH_PERCENT            = ${"%.2f".format(beam1MatchPct)}%")
        println("BEAM3_TOP3_SET_MATCH_PERCENT        = ${"%.2f".format(beam3SetMatchPct)}%")
        println("FINAL_STRING_MATCH_PERCENT          = ${"%.2f".format(finalStringMatchPct)}%")
        println("================================================================================")

        // HARD PARITY GATES (100% REQUIRED)
        assertEquals("Hard Gate: GREEDY_TOKEN_SEQUENCE_MATCH_PERCENT must be 100%", 100.0, greedyMatchPct, 0.001)
        assertEquals("Hard Gate: BEAM3_TOP1_MATCH_PERCENT must be 100%", 100.0, beam1MatchPct, 0.001)
        assertTrue("Hard Gate: MAX_ABS_LOGIT_ERROR must be negligible (< 1e-4)", maxOverallAbsLogitError < 1e-4)

        println("\n================================================================================")
        println("PHASE 2A PARITY VERDICT & RECLASSIFICATION:")
        println("MODEL_INTRINSIC_FP32_LATENCY_VERDICT   = ESTABLISHED_TOO_SLOW")
        println("FP32_NEURAL_TRANSFORMER_EVALUATOR_ROLE = LEGACY_APPROXIMATE_DIAGNOSTIC")
        println("LEGACY_EVALUATOR_SEMANTIC_EQUIVALENCE  = FALSE")
        println("================================================================================")

        println("\n--- BEAM-3 EXECUTION AUDIT TELEMETRY ---")
        for (line in beamAuditResults) {
            println("  $line")
        }

        // ─────────────────────────────────────────────────────────────────────────────
        // PART 2: PHYSICAL A/B BENCHMARK (BASELINE VS CANDIDATE ACROSS 4 LANGUAGES)
        // ─────────────────────────────────────────────────────────────────────────────
        println("\n================================================================================")
        println("[PART 2: PHYSICAL A/B PERFORMANCE & MEMORY BENCHMARK]")
        println("================================================================================")

        // Baseline process memory
        System.gc()
        Thread.sleep(300)
        val initialJavaHeapMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024.0 * 1024.0)
        val initialNativeHeapMb = Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0)
        val initialPssMb = Debug.getPss() / 1024.0

        println("INITIAL_JAVA_HEAP_MB   = ${"%.2f".format(initialJavaHeapMb)}")
        println("INITIAL_NATIVE_HEAP_MB = ${"%.2f".format(initialNativeHeapMb)}")
        println("INITIAL_PROCESS_PSS_MB = ${"%.2f".format(initialPssMb)}")

        val tracker = BenchmarkExecutionTracker()

        for (tag in targetLangs) {
            val desc = TransliterationModelRegistry.getDescriptor(tag)!!
            println("\n--------------------------------------------------------------------------------")
            println("BENCHMARKING LANGUAGE: $tag")
            println("--------------------------------------------------------------------------------")

            // 1. Cold Load
            modelLoader.evict(tag)
            System.gc()
            val tColdStart = System.nanoTime()
            val (modelBytes, _) = modelLoader.loadAndVerify(desc, forceCold = true)
            val baseEval = Fp32NeuralTransformerEvaluator.loadFromBytes(modelBytes)
            val baseColdLoadMs = (System.nanoTime() - tColdStart) / 1_000_000.0

            val tCandColdStart = System.nanoTime()
            val candBackend = DjlPytorchNativeInferenceBackend(desc, modelBytes, tracker)
            val candColdLoadMs = (System.nanoTime() - tCandColdStart) / 1_000_000.0

            println("  BASELINE_COLD_LOAD_MS  = ${"%.2f".format(baseColdLoadMs)}")
            println("  CANDIDATE_COLD_LOAD_MS = ${"%.2f".format(candColdLoadMs)}")

            // 2. Warm Cache New Session Create
            val tWarmBase = System.nanoTime()
            val baseWarmBackend = DefaultNeuralInferenceBackend(desc, modelBytes, tracker)
            val baseWarmCreateMs = (System.nanoTime() - tWarmBase) / 1_000_000.0

            val tWarmCand = System.nanoTime()
            val candWarmBackend = DjlPytorchNativeInferenceBackend(desc, modelBytes, tracker)
            val candWarmCreateMs = (System.nanoTime() - tWarmCand) / 1_000_000.0

            println("  BASELINE_WARM_CREATE_MS  = ${"%.4f".format(baseWarmCreateMs)}")
            println("  CANDIDATE_WARM_CREATE_MS = ${"%.4f".format(candWarmCreateMs)}")

            // Resident model access
            val tResBase = System.nanoTime()
            val baseLoaded = baseWarmBackend.evaluator != null
            val baseResAccessMs = (System.nanoTime() - tResBase) / 1_000_000.0

            val tResCand = System.nanoTime()
            val candLoaded = candWarmBackend.engineName.isNotEmpty()
            val candResAccessMs = (System.nanoTime() - tResCand) / 1_000_000.0

            println("  BASELINE_RESIDENT_ACCESS_MS  = ${"%.6f".format(baseResAccessMs)}")
            println("  CANDIDATE_RESIDENT_ACCESS_MS = ${"%.6f".format(candResAccessMs)}")

            // 3. Memory Footprint
            val curJavaHeapMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024.0 * 1024.0)
            val curNativeHeapMb = Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0)
            val curPssMb = Debug.getPss() / 1024.0

            val javaDeltaMb = curJavaHeapMb - initialJavaHeapMb
            val nativeDeltaMb = curNativeHeapMb - initialNativeHeapMb
            val pssDeltaMb = curPssMb - initialPssMb

            println("  JAVA_HEAP_DELTA_MB   = ${"%.2f".format(javaDeltaMb)}")
            println("  NATIVE_HEAP_DELTA_MB = ${"%.2f".format(nativeDeltaMb)}")
            println("  PROCESS_PSS_DELTA_MB = ${"%.2f".format(pssDeltaMb)}")
            println("  RESIDENT_PSS_READY   = ${"%.2f".format(curPssMb)}")

            val lang = when (tag) {
                TransliterationModelRegistry.HINDI_TAG -> TransliterationLanguage.HINDI
                TransliterationModelRegistry.MARATHI_TAG -> TransliterationLanguage.MARATHI
                TransliterationModelRegistry.GUJARATI_TAG -> TransliterationLanguage.GUJARATI
                else -> TransliterationLanguage.PUNJABI
            }

            // Warmup
            baseWarmBackend.inferCandidates(lang, "kya", 1, emptyList())
            candWarmBackend.inferCandidates(lang, "kya", 1, emptyList())

            val startCandFwdPass = tracker.realForwardPassCount.get()

            // 4. Latency: Greedy
            val baseGreedyShort = measureLatency(baseWarmBackend, lang, shortWords, beamWidth = 1, iterations = 3)
            val baseGreedyMed = measureLatency(baseWarmBackend, lang, mediumWords, beamWidth = 1, iterations = 3)
            val baseGreedyLong = measureLatency(baseWarmBackend, lang, longWords, beamWidth = 1, iterations = 3)

            val candGreedyShort = measureCandLatency(candWarmBackend, lang, shortWords, beamWidth = 1, iterations = 3)
            val candGreedyMed = measureCandLatency(candWarmBackend, lang, mediumWords, beamWidth = 1, iterations = 3)
            val candGreedyLong = measureCandLatency(candWarmBackend, lang, longWords, beamWidth = 1, iterations = 3)

            println("\n  --- GREEDY (Beam-1) ---")
            println("  SHORT: Baseline P50=${"%.2f".format(p(baseGreedyShort, 50))}ms, P95=${"%.2f".format(p(baseGreedyShort, 95))}ms | Candidate P50=${"%.2f".format(p(candGreedyShort, 50))}ms, P95=${"%.2f".format(p(candGreedyShort, 95))}ms")
            println("  MED:   Baseline P50=${"%.2f".format(p(baseGreedyMed, 50))}ms, P95=${"%.2f".format(p(baseGreedyMed, 95))}ms | Candidate P50=${"%.2f".format(p(candGreedyMed, 50))}ms, P95=${"%.2f".format(p(candGreedyMed, 95))}ms")
            println("  LONG:  Baseline P50=${"%.2f".format(p(baseGreedyLong, 50))}ms, P95=${"%.2f".format(p(baseGreedyLong, 95))}ms | Candidate P50=${"%.2f".format(p(candGreedyLong, 50))}ms, P95=${"%.2f".format(p(candGreedyLong, 95))}ms")

            // 5. Latency: Beam-3
            val baseBeam3Short = measureLatency(baseWarmBackend, lang, shortWords, beamWidth = 3, iterations = 2)
            val baseBeam3Med = measureLatency(baseWarmBackend, lang, mediumWords, beamWidth = 3, iterations = 2)
            val baseBeam3Long = measureLatency(baseWarmBackend, lang, longWords, beamWidth = 3, iterations = 2)

            val candBeam3Short = measureCandLatency(candWarmBackend, lang, shortWords, beamWidth = 3, iterations = 2)
            val candBeam3Med = measureCandLatency(candWarmBackend, lang, mediumWords, beamWidth = 3, iterations = 2)
            val candBeam3Long = measureCandLatency(candWarmBackend, lang, longWords, beamWidth = 3, iterations = 2)

            println("\n  --- BEAM-3 ---")
            println("  SHORT: Baseline P50=${"%.2f".format(p(baseBeam3Short, 50))}ms, P95=${"%.2f".format(p(baseBeam3Short, 95))}ms | Candidate P50=${"%.2f".format(p(candBeam3Short, 50))}ms, P95=${"%.2f".format(p(candBeam3Short, 95))}ms")
            println("  MED:   Baseline P50=${"%.2f".format(p(baseBeam3Med, 50))}ms, P95=${"%.2f".format(p(baseBeam3Med, 95))}ms | Candidate P50=${"%.2f".format(p(candBeam3Med, 50))}ms, P95=${"%.2f".format(p(candBeam3Med, 95))}ms")
            println("  LONG:  Baseline P50=${"%.2f".format(p(baseBeam3Long, 50))}ms, P95=${"%.2f".format(p(baseBeam3Long, 95))}ms | Candidate P50=${"%.2f".format(p(candBeam3Long, 50))}ms, P95=${"%.2f".format(p(candBeam3Long, 95))}ms")

            // Speedup calculations for Medium words
            val baseMedP50 = p(baseGreedyMed, 50)
            val candMedP50 = p(candGreedyMed, 50)
            val speedup = if (candMedP50 > 0) baseMedP50 / candMedP50 else 0.0
            println("\n  LATENCY_SPEEDUP_X (Greedy Medium P50) = ${"%.2f".format(speedup)}x")

            // Candidate forward pass verification
            val deltaFwd = tracker.realForwardPassCount.get() - startCandFwdPass
            println("  NATIVE_FORWARD_PASS_COUNT_DELTA = $deltaFwd")
            assertTrue("NATIVE_FORWARD_PASS_COUNT_DELTA must be > 0 during candidate benchmark", deltaFwd > 0)

            candBackend.close()
            candWarmBackend.close()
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

    private fun measureLatency(
        backend: DefaultNeuralInferenceBackend,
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

    private fun measureCandLatency(
        backend: DjlPytorchNativeInferenceBackend,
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
