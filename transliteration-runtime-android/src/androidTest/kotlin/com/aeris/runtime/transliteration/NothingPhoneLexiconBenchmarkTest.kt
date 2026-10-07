package com.aeris.runtime.transliteration

import android.os.Build
import android.os.Debug
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.text.Normalizer

/**
 * Phase 3F-B Physical Device Benchmark on Nothing Phone (3) (A024).
 *
 * Invariants & Requirements:
 * 1. Physical device execution: Nothing Phone (3) A024, Android 17 / API 37, arm64-v8a.
 * 2. Deterministic mixture benchmark: High-confidence hits, ambiguous hits, and misses.
 * 3. Exact reporting metrics:
 *    - LOOKUP_P50_US
 *    - LOOKUP_P95_US
 *    - LOOKUP_P99_US
 *    - LEXICON_LOAD_TIME_MS
 *    - JAVA_HEAP_DELTA_BYTES_AFTER_LOAD
 *    - PROCESS_PSS_DELTA_KB
 *    - SERIALIZED_ASSET_BYTES
 * 4. Primary memory metric: Java heap delta and process PSS delta (NOT Debug.getNativeHeapAllocatedSize()).
 * 5. Physical gate: P95 <= 500 us (0.5 ms).
 */
@RunWith(AndroidJUnit4::class)
class NothingPhoneLexiconBenchmarkTest {

    @Test
    fun benchmarkLexiconOnNothingPhone3() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val buildModel = Build.MODEL
        val buildHardware = Build.HARDWARE
        val buildAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        val sdkInt = Build.VERSION.SDK_INT
        val release = Build.VERSION.RELEASE
        val isPhysical = !Build.FINGERPRINT.contains("generic")

        println("================================================================================")
        println("AERIS PHASE 3F-B PHYSICAL BENCHMARK: NOTHING PHONE (3) A024")
        println("DEVICE_MODEL          = $buildModel")
        println("DEVICE_HARDWARE       = $buildHardware")
        println("DEVICE_ABI            = $buildAbi")
        println("ANDROID_VERSION       = $release")
        println("API_LEVEL             = $sdkInt")
        println("PHYSICAL_CONFIRMED    = $isPhysical")
        println("================================================================================")

        assertTrue("Must run on physical Nothing Phone (3)", isPhysical)
        assertEquals("Must match model A024", "A024", buildModel)

        // 1. Asset size
        val assetPath = "models/transliteration/hi-IN_lexicon.json"
        val serializedAssetBytes = appContext.assets.open(assetPath).use { it.available().toLong() }
        println("SERIALIZED_ASSET_BYTES: $serializedAssetBytes bytes (${serializedAssetBytes / 1024} KB)")

        // 2. Pre-load Memory Baseline
        val runtime = Runtime.getRuntime()
        System.gc()
        Thread.sleep(150)
        val heapBeforeBytes = runtime.totalMemory() - runtime.freeMemory()
        val pssBeforeKb = Debug.getPss().toLong()

        // 3. Measure Lexicon Load Time
        val t0Load = System.nanoTime()
        val lexiconJson = appContext.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val lexiconIndex = LocalLexiconIndex.fromJson(lexiconJson)
        val loadTimeMs = (System.nanoTime() - t0Load) / 1_000_000.0

        // 4. Post-load Memory Delta
        System.gc()
        Thread.sleep(150)
        val heapAfterBytes = runtime.totalMemory() - runtime.freeMemory()
        val pssAfterKb = Debug.getPss().toLong()

        val javaHeapDeltaBytes = (heapAfterBytes - heapBeforeBytes).coerceAtLeast(0L)
        val processPssDeltaKb = (pssAfterKb - pssBeforeKb).coerceAtLeast(0L)

        val totalEntries = lexiconIndex.size
        val hcCount = lexiconIndex.entries.values.count { it.confidenceClass == LexiconConfidenceClass.LEXICON_UNIQUE_HIGH_CONFIDENCE }
        val ambCount = lexiconIndex.entries.values.count { it.confidenceClass == LexiconConfidenceClass.LEXICON_AMBIGUOUS }

        println("--- LEXICON LOAD METRICS ---")
        println("  TOTAL_ENTRIES:                    $totalEntries")
        println("  HIGH_CONFIDENCE_ENTRIES:          $hcCount")
        println("  AMBIGUOUS_ENTRIES:                $ambCount")
        println("  LEXICON_LOAD_TIME_MS:             ${"%.2f".format(loadTimeMs)} ms")
        println("  JAVA_HEAP_DELTA_BYTES_AFTER_LOAD: $javaHeapDeltaBytes bytes (${javaHeapDeltaBytes / 1024} KB)")
        println("  PROCESS_PSS_DELTA_KB:             $processPssDeltaKb KB")
        println("  SERIALIZED_ASSET_BYTES:           $serializedAssetBytes bytes")

        // 5. Deterministic Mixture Benchmark
        // High-confidence hits (10 keys)
        val hcHits = listOf("aaj", "aap", "hum", "apna", "ek", "ghar", "kaam", "kuch", "mera", "naam")
        // Ambiguous hits (10 keys)
        val ambHits = listOf("main", "kaise", "bharat", "bhi", "hi", "nahi", "koi", "hu", "intezar", "jindagi")
        // Misses (10 keys)
        val misses = listOf(
            "aerisrandomkey1", "nonexistentroman2", "typingfast3", "keyboardword4", "arbitraryterm5",
            "unknowntoken6", "misskey7", "testprefix8", "englishinput9", "zerohit10"
        )

        // Verify mixture classification
        for (k in hcHits) {
            assertEquals("Key '$k' must be HIGH_CONFIDENCE", LexiconConfidenceClass.LEXICON_UNIQUE_HIGH_CONFIDENCE, lexiconIndex.getConfidenceClass(k))
        }
        for (k in ambHits) {
            assertEquals("Key '$k' must be AMBIGUOUS", LexiconConfidenceClass.LEXICON_AMBIGUOUS, lexiconIndex.getConfidenceClass(k))
        }
        for (k in misses) {
            assertEquals("Key '$k' must be MISS", LexiconConfidenceClass.LEXICON_MISS, lexiconIndex.getConfidenceClass(k))
        }

        // Interleave to form deterministic uniform 30-key sequence: HC, AMB, MISS, HC, AMB, MISS...
        val evalSequence = ArrayList<String>(30)
        for (i in 0 until 10) {
            evalSequence.add(hcHits[i])
            evalSequence.add(ambHits[i])
            evalSequence.add(misses[i])
        }

        // Warmup: 5,000 lookups
        for (i in 0 until 5000) {
            lexiconIndex.lookup(evalSequence[i % evalSequence.size])
        }

        // Benchmark: 60,000 lookups (2,000 full cycles across the 30-key deterministic mixture)
        val totalLookups = 60000
        val latenciesMicros = DoubleArray(totalLookups)

        for (i in 0 until totalLookups) {
            val key = evalSequence[i % evalSequence.size]
            val tStart = System.nanoTime()
            val entry = lexiconIndex.lookup(key)
            val elapsedUs = (System.nanoTime() - tStart) / 1000.0
            latenciesMicros[i] = elapsedUs
        }

        latenciesMicros.sort()
        val p50Us = latenciesMicros[(totalLookups * 0.50).toInt()]
        val p95Us = latenciesMicros[(totalLookups * 0.95).toInt()]
        val p99Us = latenciesMicros[(totalLookups * 0.99).toInt()]

        println("\n--- DETERMINISTIC MIXTURE LOOKUP BENCHMARK (60,000 iterations) ---")
        println("  LOOKUP_P50_US:                    ${"%.2f".format(p50Us)} us")
        println("  LOOKUP_P95_US:                    ${"%.2f".format(p95Us)} us")
        println("  LOOKUP_P99_US:                    ${"%.2f".format(p99Us)} us")
        println("  PHYSICAL_P95_CEILING_US:          500.0 us")

        // Assert physical gate: P95 <= 500 us
        assertTrue("Physical P95 lookup latency must be <= 500 us (was ${p95Us} us)", p95Us <= 500.0)
        assertTrue("Memory footprint must be <= 16384 KB (was ${javaHeapDeltaBytes / 1024} KB)", javaHeapDeltaBytes <= 16384 * 1024)

        println("\n================================================================================")
        println("NOTHING PHONE (3) PHYSICAL LEXICON BENCHMARK: PASSED ALL BUDGETS!")
        println("================================================================================")
    }

    @Test
    fun benchmarkMarathiLexiconOnNothingPhone3() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val buildModel = Build.MODEL
        val buildHardware = Build.HARDWARE
        val buildAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        val sdkInt = Build.VERSION.SDK_INT
        val release = Build.VERSION.RELEASE
        val isPhysical = !Build.FINGERPRINT.contains("generic")

        println("================================================================================")
        println("AERIS PHASE 3I PHYSICAL BENCHMARK: MARATHI ON NOTHING PHONE (3) A024")
        println("DEVICE_MODEL          = $buildModel")
        println("DEVICE_HARDWARE       = $buildHardware")
        println("DEVICE_ABI            = $buildAbi")
        println("ANDROID_VERSION       = $release")
        println("API_LEVEL             = $sdkInt")
        println("PHYSICAL_CONFIRMED    = $isPhysical")
        println("================================================================================")

        assertTrue("Must run on physical Nothing Phone (3)", isPhysical)
        assertEquals("Must match model A024", "A024", buildModel)

        // 1. Asset size
        val assetPath = "models/transliteration/mr-IN_lexicon.json"
        val serializedAssetBytes = appContext.assets.open(assetPath).use { it.available().toLong() }
        println("SERIALIZED_ASSET_BYTES: $serializedAssetBytes bytes (${serializedAssetBytes / 1024} KB)")

        // 2. Pre-load Memory Baseline
        val runtime = Runtime.getRuntime()
        System.gc()
        Thread.sleep(150)
        val heapBeforeBytes = runtime.totalMemory() - runtime.freeMemory()
        val pssBeforeKb = Debug.getPss().toLong()

        // 3. Measure Lexicon Load Time
        val t0Load = System.nanoTime()
        val lexiconJson = appContext.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val lexiconIndex = LocalLexiconIndex.fromJson(lexiconJson)
        val loadTimeMs = (System.nanoTime() - t0Load) / 1_000_000.0

        // 4. Post-load Memory Delta
        System.gc()
        Thread.sleep(150)
        val heapAfterBytes = runtime.totalMemory() - runtime.freeMemory()
        val pssAfterKb = Debug.getPss().toLong()

        val javaHeapDeltaBytes = (heapAfterBytes - heapBeforeBytes).coerceAtLeast(0L)
        val processPssDeltaKb = (pssAfterKb - pssBeforeKb).coerceAtLeast(0L)

        val totalEntries = lexiconIndex.size
        val hcCount = lexiconIndex.entries.values.count { it.confidenceClass == LexiconConfidenceClass.LEXICON_UNIQUE_HIGH_CONFIDENCE }
        val ambCount = lexiconIndex.entries.values.count { it.confidenceClass == LexiconConfidenceClass.LEXICON_AMBIGUOUS }

        println("--- MARATHI LEXICON LOAD METRICS ---")
        println("  TOTAL_ENTRIES:                    $totalEntries")
        println("  HIGH_CONFIDENCE_ENTRIES:          $hcCount")
        println("  AMBIGUOUS_ENTRIES:                $ambCount")
        println("  LEXICON_LOAD_TIME_MS:             ${"%.2f".format(loadTimeMs)} ms")
        println("  JAVA_HEAP_DELTA_BYTES_AFTER_LOAD: $javaHeapDeltaBytes bytes (${javaHeapDeltaBytes / 1024} KB)")
        println("  PROCESS_PSS_DELTA_KB:             $processPssDeltaKb KB")
        println("  SERIALIZED_ASSET_BYTES:           $serializedAssetBytes bytes")

        // 5. Deterministic Mixture Benchmark (Marathi)
        // High-confidence hits (10 keys)
        val hcHits = listOf("aahe", "nahi", "hota", "hoti", "hote", "pan", "tar", "kay", "mala", "namaskar")
        // Ambiguous hits (10 keys)
        val ambHits = listOf("aalo", "alo", "alpsankhyak", "arun", "aruna", "adhikaaryaane", "adhikaryane", "abraham", "baby", "bab")
        // Misses (10 keys)
        val misses = listOf(
            "aerisrandomkey1", "nonexistentroman2", "typingfast3", "keyboardword4", "arbitraryterm5",
            "unknowntoken6", "misskey7", "testprefix8", "englishinput9", "zerohit10"
        )

        // Verify mixture classification
        for (k in hcHits) {
            assertEquals("Key '$k' must be HIGH_CONFIDENCE", LexiconConfidenceClass.LEXICON_UNIQUE_HIGH_CONFIDENCE, lexiconIndex.getConfidenceClass(k))
        }
        for (k in ambHits) {
            assertEquals("Key '$k' must be AMBIGUOUS", LexiconConfidenceClass.LEXICON_AMBIGUOUS, lexiconIndex.getConfidenceClass(k))
        }
        for (k in misses) {
            assertEquals("Key '$k' must be MISS", LexiconConfidenceClass.LEXICON_MISS, lexiconIndex.getConfidenceClass(k))
        }

        // Interleave to form deterministic uniform 30-key sequence: HC, AMB, MISS, HC, AMB, MISS...
        val evalSequence = ArrayList<String>(30)
        for (i in 0 until 10) {
            evalSequence.add(hcHits[i])
            evalSequence.add(ambHits[i])
            evalSequence.add(misses[i])
        }

        // Warmup: 5,000 lookups
        for (i in 0 until 5000) {
            lexiconIndex.lookup(evalSequence[i % evalSequence.size])
        }

        // Benchmark: 60,000 lookups (2,000 full cycles across the 30-key deterministic mixture)
        val totalLookups = 60000
        val latenciesMicros = DoubleArray(totalLookups)

        for (i in 0 until totalLookups) {
            val key = evalSequence[i % evalSequence.size]
            val tStart = System.nanoTime()
            val entry = lexiconIndex.lookup(key)
            val elapsedUs = (System.nanoTime() - tStart) / 1000.0
            latenciesMicros[i] = elapsedUs
        }

        latenciesMicros.sort()
        val p50Us = latenciesMicros[(totalLookups * 0.50).toInt()]
        val p95Us = latenciesMicros[(totalLookups * 0.95).toInt()]
        val p99Us = latenciesMicros[(totalLookups * 0.99).toInt()]

        println("\n--- MARATHI DETERMINISTIC MIXTURE LOOKUP BENCHMARK (60,000 iterations) ---")
        println("  LOOKUP_P50_US:                    ${"%.2f".format(p50Us)} us")
        println("  LOOKUP_P95_US:                    ${"%.2f".format(p95Us)} us")
        println("  LOOKUP_P99_US:                    ${"%.2f".format(p99Us)} us")
        println("  PHYSICAL_P95_CEILING_US:          500.0 us")

        // Assert physical gate: P95 <= 500 us
        assertTrue("Physical P95 lookup latency must be <= 500 us (was ${p95Us} us)", p95Us <= 500.0)
        assertTrue("Memory footprint must be <= 16384 KB (was ${javaHeapDeltaBytes / 1024} KB)", javaHeapDeltaBytes <= 16384 * 1024)

        println("\n================================================================================")
        println("NOTHING PHONE (3) PHYSICAL MARATHI LEXICON BENCHMARK: PASSED ALL BUDGETS!")
        println("================================================================================")
    }
}
