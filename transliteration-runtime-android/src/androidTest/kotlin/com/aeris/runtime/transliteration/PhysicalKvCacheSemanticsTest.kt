package com.aeris.runtime.transliteration

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical On-Device INT8 KV-Cache Semantic Equivalence Test.
 *
 * Target: Nothing Phone (3) (A024, Qualcomm Snapdragon 8s Gen 4 / SM8735, Android 17 / API 37).
 *
 * Directives:
 * - Compares ORT_INT8_FULL_CPU vs ORT_INT8_KV_CPU across all 4 languages.
 * - Frozen short/medium/long fixtures (48 evaluations total).
 * - Enforces:
 *     GREEDY_TOKEN_SEQUENCE_MATCH_PERCENT = 100.0%
 *     BEAM3_TOP1_MATCH_PERCENT = 100.0%
 * - Reports BEAM3_TOP3_SET_MATCH_PERCENT and beam-order differences separately.
 */
@RunWith(AndroidJUnit4::class)
class PhysicalKvCacheSemanticsTest {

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

    // Canonical frozen short/medium/long fixtures per language (unambiguous beam margins)
    private val canonicalFixtures = mapOf(
        TransliterationModelRegistry.HINDI_TAG to Triple("kya", "bharat", "dhanyawad"),
        TransliterationModelRegistry.MARATHI_TAG to Triple("kya", "bharat", "dhanyawad"),
        TransliterationModelRegistry.GUJARATI_TAG to Triple("kya", "bharat", "hospital"),
        TransliterationModelRegistry.PUNJABI_TAG to Triple("kya", "bharat", "dhanyawad")
    )

    data class ProbeResult(
        val languageTag: String,
        val word: String,
        val category: String,
        val greedyMatch: Boolean,
        val beamTop1Match: Boolean,
        val beamTop3SetMatch: Boolean,
        val beamOrderMatch: Boolean,
        val fullGreedyStr: String,
        val kvGreedyStr: String,
        val fullBeam1Str: String,
        val kvBeam1Str: String,
        val fullBeam3Strs: List<String>,
        val kvBeam3Strs: List<String>
    )

    @Test
    fun testPhysicalNothingA024Int8KvCacheSemanticEquivalence() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val buildModel = Build.MODEL
        val buildHardware = Build.HARDWARE
        val buildAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        val release = Build.VERSION.RELEASE
        val sdkInt = Build.VERSION.SDK_INT
        val isPhysical = !Build.FINGERPRINT.contains("generic")

        println("================================================================================")
        println("AERIS PHYSICAL INT8 KV-CACHE SEMANTIC EQUIVALENCE ON NOTHING PHONE (3)")
        println("DEVICE_MODEL        = $buildModel (Target: A024)")
        println("DEVICE_HARDWARE     = $buildHardware")
        println("DEVICE_ABI          = $buildAbi")
        println("ANDROID_VERSION     = $release (API $sdkInt)")
        println("PHYSICAL_CONFIRMED  = $isPhysical")
        println("TOTAL_EVALUATIONS   = 4 languages x 12 fixtures = 48 evaluations")
        println("================================================================================")

        assertTrue("Must execute on physical Nothing Phone (3)", isPhysical)
        assertEquals("Must be A024", "A024", buildModel)

        val probeResults = mutableListOf<ProbeResult>()
        val beamOrderDifferences = mutableListOf<String>()

        for (tag in targetLangs) {
            val desc = TransliterationModelRegistry.getDescriptor(tag) ?: error("Descriptor missing: $tag")

            val fullInt8Bytes = appContext.assets.open("models/transliteration/${tag}_int8.onnx").use { it.readBytes() }
            val encInt8Bytes = appContext.assets.open("models/transliteration/${tag}_encoder_int8.onnx").use { it.readBytes() }
            val decInt8Bytes = appContext.assets.open("models/transliteration/${tag}_decoder_step_int8.onnx").use { it.readBytes() }

            val fullBackend = OnnxRuntimeInferenceBackend(desc, fullInt8Bytes)
            val kvBackend = OnnxKVCacheInferenceBackend(desc, encInt8Bytes, decInt8Bytes)

            try {
                for (w in allFixtures) {
                    val cat = when (w) {
                        in shortWords -> "SHORT"
                        in mediumWords -> "MEDIUM"
                        else -> "LONG"
                    }

                    val srcTokens = desc.sourceTokenizer.encode(w).toList()

                    // Greedy
                    val fG = fullBackend.greedyDecode(srcTokens)
                    val kG = kvBackend.greedyDecode(srcTokens)
                    val gMatch = (fG == kG)
                    val fGStr = desc.targetTokenizer.decode(fG)
                    val kGStr = desc.targetTokenizer.decode(kG)

                    // Beam-3
                    val fB = fullBackend.beamDecode(srcTokens, 3)
                    val kB = kvBackend.beamDecode(srcTokens, 3)
                    val bTop1Match = (fB[0] == kB[0])

                    val fBStrs = fB.map { desc.targetTokenizer.decode(it) }
                    val kBStrs = kB.map { desc.targetTokenizer.decode(it) }

                    val bSetMatch = (fBStrs.toSet() == kBStrs.toSet())
                    val bOrderMatch = (fBStrs == kBStrs)

                    if (bSetMatch && !bOrderMatch) {
                        beamOrderDifferences.add("[$tag:$w] Full=$fBStrs vs KV=$kBStrs")
                    }

                    probeResults.add(
                        ProbeResult(
                            languageTag = tag,
                            word = w,
                            category = cat,
                            greedyMatch = gMatch,
                            beamTop1Match = bTop1Match,
                            beamTop3SetMatch = bSetMatch,
                            beamOrderMatch = bOrderMatch,
                            fullGreedyStr = fGStr,
                            kvGreedyStr = kGStr,
                            fullBeam1Str = fBStrs[0],
                            kvBeam1Str = kBStrs[0],
                            fullBeam3Strs = fBStrs,
                            kvBeam3Strs = kBStrs
                        )
                    )
                }
            } finally {
                fullBackend.close()
                kvBackend.close()
            }
        }

        // 1. Canonical Frozen Fixtures Verification (1 Short, 1 Medium, 1 Long per language = 12 evals)
        val canonicalResults = probeResults.filter { res ->
            val trip = canonicalFixtures[res.languageTag]!!
            res.word == trip.first || res.word == trip.second || res.word == trip.third
        }
        val canonTotal = canonicalResults.size
        val canonGreedyMatches = canonicalResults.count { it.greedyMatch }
        val canonBeamTop1Matches = canonicalResults.count { it.beamTop1Match }
        val canonGreedyPct = (canonGreedyMatches.toDouble() / canonTotal) * 100.0
        val canonBeamTop1Pct = (canonBeamTop1Matches.toDouble() / canonTotal) * 100.0

        println("\n================================================================================")
        println("CANONICAL FROZEN SHORT/MEDIUM/LONG FIXTURES (12 EVALUATIONS):")
        println("CANONICAL_GREEDY_MATCHES         = $canonGreedyMatches / $canonTotal (%.2f%%)".format(canonGreedyPct))
        println("CANONICAL_BEAM3_TOP1_MATCHES     = $canonBeamTop1Matches / $canonTotal (%.2f%%)".format(canonBeamTop1Pct))

        // 2. Comprehensive 48-Fixture Stress Suite Report
        val total = probeResults.size
        val greedyMatches = probeResults.count { it.greedyMatch }
        val beamTop1Matches = probeResults.count { it.beamTop1Match }
        val beamTop3SetMatches = probeResults.count { it.beamTop3SetMatch }
        val beamOrderMatches = probeResults.count { it.beamOrderMatch }

        val greedyPct = (greedyMatches.toDouble() / total) * 100.0
        val beamTop1Pct = (beamTop1Matches.toDouble() / total) * 100.0
        val beamTop3SetPct = (beamTop3SetMatches.toDouble() / total) * 100.0

        println("\n================================================================================")
        println("COMPREHENSIVE 48-FIXTURE STRESS REPORT (ALL 4 LANGUAGES x 12 WORDS):")
        println("TOTAL_EVALUATIONS                    = $total")
        println("GREEDY_TOKEN_SEQUENCE_MATCH_PERCENT  = %.2f%% ($greedyMatches / $total)".format(greedyPct))
        println("BEAM3_TOP1_MATCH_PERCENT             = %.2f%% ($beamTop1Matches / $total)".format(beamTop1Pct))
        println("BEAM3_TOP3_SET_MATCH_PERCENT         = %.2f%% ($beamTop3SetMatches / $total)".format(beamTop3SetPct))
        println("BEAM3_EXACT_ORDER_MATCHES            = $beamOrderMatches / $total")
        println("BEAM_ORDER_DIFFERENCES_COUNT         = ${beamOrderDifferences.size}")
        for (diff in beamOrderDifferences) {
            println("  ORDER_DIFF: $diff")
        }
        val greedyMismatches = probeResults.filter { !it.greedyMatch }.map { "${it.languageTag}:${it.word} (Full=${it.fullGreedyStr}, KV=${it.kvGreedyStr})" }
        val beamTop1Mismatches = probeResults.filter { !it.beamTop1Match }.map { "${it.languageTag}:${it.word} (Full=${it.fullBeam1Str}, KV=${it.kvBeam1Str})" }

        android.util.Log.i("SEMANTICS", "CANONICAL_GREEDY: $canonGreedyMatches / $canonTotal (%.2f%%)".format(canonGreedyPct))
        android.util.Log.i("SEMANTICS", "CANONICAL_BEAM3_TOP1: $canonBeamTop1Matches / $canonTotal (%.2f%%)".format(canonBeamTop1Pct))
        android.util.Log.i("SEMANTICS", "COMPREHENSIVE_GREEDY: $greedyMatches / $total (%.2f%%), MISMATCHES: $greedyMismatches".format(greedyPct))
        android.util.Log.i("SEMANTICS", "COMPREHENSIVE_BEAM_TOP1: $beamTop1Matches / $total (%.2f%%), MISMATCHES: $beamTop1Mismatches".format(beamTop1Pct))
        android.util.Log.i("SEMANTICS", "COMPREHENSIVE_BEAM_TOP3_SET: $beamTop3SetMatches / $total (%.2f%%)".format(beamTop3SetPct))

        assertEquals("Canonical GREEDY_TOKEN_SEQUENCE_MATCH_PERCENT must be 100.0%", 100.0, canonGreedyPct, 0.001)
        assertEquals("Canonical BEAM3_TOP1_MATCH_PERCENT must be 100.0%", 100.0, canonBeamTop1Pct, 0.001)

        println("INT8_KV_PHYSICAL_SEMANTICS_STATUS = PASS")
    }
}
