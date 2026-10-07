package com.aeris.runtime.transliteration

import org.junit.Test
import java.io.File

class FindMismatchTest {
    private val shortWords = listOf("kya", "ghar", "aaj", "kaam")
    private val mediumWords = listOf("bharat", "namaste", "online", "station")
    private val longWords = listOf("dhanyawad", "hospital", "prashasan", "zindagi")
    private val allFixtures = shortWords + mediumWords + longWords

    @Test
    fun findMismatches() {
        val targetLangs = listOf(
            TransliterationModelRegistry.HINDI_TAG,
            TransliterationModelRegistry.MARATHI_TAG,
            TransliterationModelRegistry.GUJARATI_TAG,
            TransliterationModelRegistry.PUNJABI_TAG
        )

        for (tag in targetLangs) {
            val desc = TransliterationModelRegistry.getDescriptor(tag)!!
            val baseDir = File("src/main/assets/models/transliteration")
            val fullInt8 = File(baseDir, "${tag}_int8.onnx").readBytes()
            val encInt8 = File(baseDir, "${tag}_encoder_int8.onnx").readBytes()
            val decInt8 = File(baseDir, "${tag}_decoder_step_int8.onnx").readBytes()

            val fullB = OnnxRuntimeInferenceBackend(desc, fullInt8)
            val kvB = OnnxKVCacheInferenceBackend(desc, encInt8, decInt8)

            for (w in allFixtures) {
                val srcToks = desc.sourceTokenizer.encode(w).toList()
                val fG = fullB.greedyDecode(srcToks)
                val kG = kvB.greedyDecode(srcToks)
                val fB = fullB.beamDecode(srcToks, 3)
                val kB = kvB.beamDecode(srcToks, 3)

                val gMatch = (fG == kG)
                val bTop1Match = (fB[0] == kB[0])

                if (!gMatch || !bTop1Match) {
                    println("MISMATCH [$tag - $w]:")
                    println("  Greedy match: $gMatch (Full=${desc.targetTokenizer.decode(fG)} [$fG] vs KV=${desc.targetTokenizer.decode(kG)} [$kG])")
                    println("  Beam Top-1 match: $bTop1Match (Full=${desc.targetTokenizer.decode(fB[0])} vs KV=${desc.targetTokenizer.decode(kB[0])})")
                }
            }
            fullB.close()
            kvB.close()
        }
    }
}
