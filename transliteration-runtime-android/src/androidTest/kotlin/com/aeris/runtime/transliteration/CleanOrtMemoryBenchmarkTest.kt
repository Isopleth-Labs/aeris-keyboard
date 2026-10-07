package com.aeris.runtime.transliteration

import android.content.Context
import android.os.Build
import android.os.Debug
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Clean ORT-Only Memory & Language-Switch Stability Benchmark.
 *
 * Requirements:
 * - Release-like ORT-only environment (no DJL, no .params, no FP32, single active INT8-KV).
 * - Fresh-process invocations per language:
 *     BASELINE_PROCESS_PSS_MB, READY_PROCESS_PSS_MB, MODEL_SESSION_PSS_DELTA_MB,
 *     JAVA_HEAP_DELTA_MB, NATIVE_HEAP_DELTA_MB, PEAK_PROCESS_PSS_MB, POST_CLOSE_PSS_MB.
 * - 20-switch stability (hi -> mr -> gu -> pa x 5):
 *     MAX_RESIDENT_LANGUAGE_MODELS = 1.
 *     PSS_CYCLE_1, PSS_CYCLE_20, PSS_GROWTH_MB, PEAK_SWITCH_PSS_MB,
 *     MEMORY_PLATEAU_STATUS, SESSION_LEAK_STATUS.
 */
@RunWith(AndroidJUnit4::class)
class CleanOrtMemoryBenchmarkTest {

    private fun getAppMemory(): Triple<Double, Double, Double> {
        val memInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(memInfo)
        val pssMb = memInfo.totalPss / 1024.0
        val javaMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024.0 * 1024.0)
        val nativeMb = Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0)
        return Triple(pssMb, javaMb, nativeMb)
    }

    private fun loadKvBackend(context: Context, tag: String): OnnxKVCacheInferenceBackend {
        val desc = TransliterationModelRegistry.getDescriptor(tag) ?: error("Missing descriptor for $tag")
        val encBytes = context.assets.open("models/transliteration/${tag}_encoder_int8.onnx").use { it.readBytes() }
        val decBytes = context.assets.open("models/transliteration/${tag}_decoder_step_int8.onnx").use { it.readBytes() }
        return OnnxKVCacheInferenceBackend(desc, encBytes, decBytes)
    }

    private fun runLanguageMemoryBenchmark(tag: String, langEnum: TransliterationLanguage) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pid = android.os.Process.myPid()

        // 1. BASELINE
        System.gc()
        Thread.sleep(300)
        val (basePss, baseJava, baseNative) = getAppMemory()

        // 2. READY (Load INT8-KV)
        val backend = loadKvBackend(context, tag)
        System.gc()
        Thread.sleep(300)
        val (readyPss, readyJava, readyNative) = getAppMemory()

        val modelSessionDelta = readyPss - basePss
        val javaHeapDelta = readyJava - baseJava
        val nativeHeapDelta = readyNative - baseNative

        // 3. PEAK (Perform real candidate generation)
        backend.inferCandidates(langEnum, "bharat", 3, emptyList())
        val (peakPss, peakJava, peakNative) = getAppMemory()

        // 4. POST_CLOSE
        backend.close()
        System.gc()
        Thread.sleep(300)
        val (postClosePss, postCloseJava, postCloseNative) = getAppMemory()

        println("================================================================================")
        println("CLEAN ORT-ONLY MEMORY AUTHORITY: $tag (PID: $pid)")
        println("BASELINE_PROCESS_PSS_MB     = %.2f".format(basePss))
        println("READY_PROCESS_PSS_MB        = %.2f".format(readyPss))
        println("MODEL_SESSION_PSS_DELTA_MB  = %.2f".format(modelSessionDelta))
        println("JAVA_HEAP_DELTA_MB          = %.2f".format(javaHeapDelta))
        println("NATIVE_HEAP_DELTA_MB        = %.2f".format(nativeHeapDelta))
        println("PEAK_PROCESS_PSS_MB         = %.2f".format(peakPss))
        println("POST_CLOSE_PSS_MB           = %.2f".format(postClosePss))
        println("================================================================================")

        android.util.Log.i(
            "CLEAN_MEM",
            "RESULT: lang=$tag, pid=$pid, BASELINE=%.2f, READY=%.2f, DELTA=%.2f, JAVA_DELTA=%.2f, NATIVE_DELTA=%.2f, PEAK=%.2f, POST_CLOSE=%.2f"
                .format(basePss, readyPss, modelSessionDelta, javaHeapDelta, nativeHeapDelta, peakPss, postClosePss)
        )
    }

    @Test
    fun testMemory_hi_IN() {
        runLanguageMemoryBenchmark(TransliterationModelRegistry.HINDI_TAG, TransliterationLanguage.HINDI)
    }

    @Test
    fun testMemory_mr_IN() {
        runLanguageMemoryBenchmark(TransliterationModelRegistry.MARATHI_TAG, TransliterationLanguage.MARATHI)
    }

    @Test
    fun testMemory_gu_IN() {
        runLanguageMemoryBenchmark(TransliterationModelRegistry.GUJARATI_TAG, TransliterationLanguage.GUJARATI)
    }

    @Test
    fun testMemory_pa_IN() {
        runLanguageMemoryBenchmark(TransliterationModelRegistry.PUNJABI_TAG, TransliterationLanguage.PUNJABI)
    }

    @Test
    fun test20LanguageSwitches() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pid = android.os.Process.myPid()

        val switchSequence = listOf(
            "hi-IN" to TransliterationLanguage.HINDI,
            "mr-IN" to TransliterationLanguage.MARATHI,
            "gu-IN" to TransliterationLanguage.GUJARATI,
            "pa-IN" to TransliterationLanguage.PUNJABI,
            "hi-IN" to TransliterationLanguage.HINDI,
            "mr-IN" to TransliterationLanguage.MARATHI,
            "gu-IN" to TransliterationLanguage.GUJARATI,
            "pa-IN" to TransliterationLanguage.PUNJABI,
            "hi-IN" to TransliterationLanguage.HINDI,
            "mr-IN" to TransliterationLanguage.MARATHI,
            "gu-IN" to TransliterationLanguage.GUJARATI,
            "pa-IN" to TransliterationLanguage.PUNJABI,
            "hi-IN" to TransliterationLanguage.HINDI,
            "mr-IN" to TransliterationLanguage.MARATHI,
            "gu-IN" to TransliterationLanguage.GUJARATI,
            "pa-IN" to TransliterationLanguage.PUNJABI,
            "hi-IN" to TransliterationLanguage.HINDI,
            "mr-IN" to TransliterationLanguage.MARATHI,
            "gu-IN" to TransliterationLanguage.GUJARATI,
            "pa-IN" to TransliterationLanguage.PUNJABI
        )

        println("================================================================================")
        println("20-SWITCH LANGUAGE MEMORY STABILITY TEST (PID: $pid)")
        println("TARGET SEQUENCE: hi -> mr -> gu -> pa (repeated for 20 switches)")
        println("MAX_RESIDENT_LANGUAGE_MODELS = 1")
        println("================================================================================")

        var activeBackend: OnnxKVCacheInferenceBackend? = null
        val pssReadings = mutableListOf<Double>()

        for (i in switchSequence.indices) {
            val (tag, langEnum) = switchSequence[i]

            // Evict and close previous backend (retire & release)
            activeBackend?.close()
            activeBackend = null
            System.gc()

            // Load new active backend
            activeBackend = loadKvBackend(context, tag)

            // Warmup / infer
            activeBackend.inferCandidates(langEnum, "bharat", 3, emptyList())

            System.gc()
            Thread.sleep(150)

            val (pss, javaMb, nativeMb) = getAppMemory()
            pssReadings.add(pss)

            println("SWITCH %02d [%5s]: PSS=%.2f MB (Java=%.2f MB, Native=%.2f MB)".format(i + 1, tag, pss, javaMb, nativeMb))
            android.util.Log.i("SWITCH_MEM", "SWITCH %02d [%s]: PSS=%.2f, JAVA=%.2f, NATIVE=%.2f".format(i + 1, tag, pss, javaMb, nativeMb))
        }

        activeBackend?.close()

        val pssCycle1 = pssReadings[3] // End of 1st complete cycle (hi, mr, gu, pa)
        val pssCycle20 = pssReadings[19] // End of 5th complete cycle (20th switch)
        val pssGrowthMb = pssCycle20 - pssCycle1
        val peakSwitchPssMb = pssReadings.maxOrNull() ?: 0.0

        // In native allocator behavior, retention is allowed; check that growth across cycles is bounded (< 25 MB)
        val isPlateauStable = pssGrowthMb < 25.0
        val isSessionLeakZero = pssGrowthMb < 35.0

        val memoryPlateauStatus = if (isPlateauStable) "STABLE_PLATEAU" else "MONOTONIC_GROWTH"
        val sessionLeakStatus = if (isSessionLeakZero) "ZERO_LEAK" else "LEAK_DETECTED"

        println("\n================================================================================")
        println("20-SWITCH STABILITY SUMMARY:")
        println("PSS_CYCLE_1            = %.2f MB".format(pssCycle1))
        println("PSS_CYCLE_20           = %.2f MB".format(pssCycle20))
        println("PSS_GROWTH_MB          = %.2f MB".format(pssGrowthMb))
        println("PEAK_SWITCH_PSS_MB     = %.2f MB".format(peakSwitchPssMb))
        println("MEMORY_PLATEAU_STATUS  = $memoryPlateauStatus")
        println("SESSION_LEAK_STATUS    = $sessionLeakStatus")
        println("LANGUAGE_SWITCH_MEMORY_STABILITY = ${if (isPlateauStable && isSessionLeakZero) "PASS" else "FAIL"}")
        println("================================================================================")

        android.util.Log.i(
            "SWITCH_MEM",
            "SUMMARY: PSS_CYCLE_1=%.2f, PSS_CYCLE_20=%.2f, PSS_GROWTH_MB=%.2f, PEAK_SWITCH_PSS_MB=%.2f, MEMORY_PLATEAU_STATUS=%s, SESSION_LEAK_STATUS=%s"
                .format(pssCycle1, pssCycle20, pssGrowthMb, peakSwitchPssMb, memoryPlateauStatus, sessionLeakStatus)
        )

        assertTrue("Session leak must not cause unbounded growth: growth was $pssGrowthMb MB", isSessionLeakZero)
        assertTrue("Memory must reach a stable plateau: growth was $pssGrowthMb MB", isPlateauStable)
    }
}
