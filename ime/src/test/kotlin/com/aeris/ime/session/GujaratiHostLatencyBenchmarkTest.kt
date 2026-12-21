package com.aeris.ime.session

import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.runtime.transliteration.OnnxKVCacheInferenceBackend
import com.aeris.runtime.transliteration.TransliterationModelRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Host/JVM benchmark, not physical-device latency evidence. Retains the production-adoption
 * smoke suite's existing inputs and budgets so separation does not weaken the CI gate.
 */
class GujaratiHostLatencyBenchmarkTest {
    @Test
    fun measuresWordLatencyAcrossExistingLengthGroups() {
        OnnxKVCacheInferenceBackend.loadInt8(null, TransliterationModelRegistry.GUJARATI_DESCRIPTOR).use { backend ->
            val language = TransliterationLanguage.GUJARATI
            val groups = mapOf(
                "SHORT" to listOf("kem", "chho", "su", "aa", "te"),
                "MEDIUM" to listOf("bharat", "gujarat", "namaste", "abhaar", "saaru"),
                "LONG" to listOf("dhanyavaad", "mitro", "swagatam", "pariwar", "bhavishya")
            )
            for (word in listOf("test", "kem", "bharat")) {
                backend.inferCandidates(language, word, 3, emptyList())
            }

            val allLatencies = mutableListOf<Double>()
            for ((group, words) in groups) {
                val latencies = words.map { word ->
                    val start = System.nanoTime()
                    // Exceptions fail the benchmark directly instead of being silently omitted.
                    val candidates = backend.inferCandidates(language, word, 3, emptyList())
                    val durationMs = (System.nanoTime() - start) / 1_000_000.0
                    assertTrue("Candidates must be non-empty for '$word'", candidates.isNotEmpty())
                    durationMs
                }
                println("$group: N=${latencies.size}, mean=${latencies.average()} ms")
                allLatencies.addAll(latencies)
            }
            assertEquals(groups.values.sumOf { it.size }, allLatencies.size)
            allLatencies.sort()
            val p50 = allLatencies[(allLatencies.size * 0.50).toInt()]
            val p95 = allLatencies[(allLatencies.size * 0.95).toInt()]
            println("Gujarati host JVM latency: P50=$p50 ms, P95=$p95 ms")
            assertTrue("Host P50 latency must be <= 120 ms (was $p50 ms)", p50 <= 120.0)
            assertTrue("Host P95 latency must be <= 200 ms (was $p95 ms)", p95 <= 200.0)
        }
    }
}
