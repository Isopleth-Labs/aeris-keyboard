package com.aeris.runtime.transliteration

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.Normalizer
import java.time.Instant

class Phase3GCanonicalBeam3RunnerTest {

    data class DevRow(
        val index: Int,
        val roman: String,
        val target: String
    )

    private fun loadDevRows(languageTag: String): Pair<List<DevRow>, File> {
        val rootDir = File("..")
        val filePath = when (languageTag) {
            TransliterationModelRegistry.HINDI_TAG ->
                File(rootDir, "language-packs/hindi/transliteration/v2/HINDI_DEV_V2.tsv")
            TransliterationModelRegistry.MARATHI_TAG ->
                File(rootDir, "language-packs/marathi/transliteration/v2/MARATHI_DEV_V2.tsv")
            TransliterationModelRegistry.GUJARATI_TAG ->
                File(rootDir, "language-packs/gujarati/transliteration/v2/GUJARATI_DEV_V2.tsv")
            TransliterationModelRegistry.PUNJABI_TAG ->
                File(rootDir, "language-packs/punjabi/transliteration/v2/PUNJABI_DEV_V2.tsv")
            else -> error("Unknown language tag: $languageTag")
        }

        assertTrue("Dataset file must exist: ${filePath.absolutePath}", filePath.exists())

        val rows = mutableListOf<DevRow>()
        var idx = 0
        filePath.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isNotEmpty() && !line.startsWith("#")) {
                val parts = line.split("\t")
                if (languageTag == TransliterationModelRegistry.HINDI_TAG || languageTag == TransliterationModelRegistry.MARATHI_TAG) {
                    if (parts[0] != "roman_source" && parts.size >= 2) {
                        val r = parts[0].trim()
                        val t = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                        rows.add(DevRow(idx++, r, t))
                    }
                } else {
                    if (parts[0] != "pair_id" && parts.size >= 3) {
                        val r = parts[1].trim()
                        val t = Normalizer.normalize(parts[2].trim(), Normalizer.Form.NFC)
                        rows.add(DevRow(idx++, r, t))
                    }
                }
            }
        }
        return rows to filePath
    }

    @Test
    fun generateAndVerifyCanonicalBeam3Alpha05DevPredictions() {
        val outDir = File("../reports/phase3g_multilingual_lexicon_feasibility")
        if (!outDir.exists()) outDir.mkdirs()

        val targetLanguages = listOf(
            TransliterationModelRegistry.MARATHI_TAG,
            TransliterationModelRegistry.GUJARATI_TAG,
            TransliterationModelRegistry.PUNJABI_TAG
        )

        val expectedCounts = mapOf(
            TransliterationModelRegistry.MARATHI_TAG to Pair(190, 333),
            TransliterationModelRegistry.GUJARATI_TAG to Pair(81, 132),
            TransliterationModelRegistry.PUNJABI_TAG to Pair(35, 99)
        )

        val masterJson = JSONObject()
        masterJson.put("ROW_LEVEL_PREDICTION_ARTIFACT", "reports/phase3g_multilingual_lexicon_feasibility/canonical_beam3_alpha05_dev_predictions.json")
        masterJson.put("ROW_LEVEL_DECODER_ALPHA", 0.5)
        masterJson.put("authority", "KOTLIN_JVM_CANONICAL_FP32")
        masterJson.put("generated_at", Instant.now().toString())

        val contractJson = JSONObject().apply {
            put("BEAM_WIDTH", 3)
            put("ALPHA", 0.5)
            put("MAX_STEPS", 16)
        }
        masterJson.put("decoder_contract", contractJson)

        val langsJson = JSONObject()

        for (lang in targetLanguages) {
            println("================================================================================")
            println("PHASE 3G CANONICAL RUNNER: Decoding $lang under Beam 3, Alpha 0.5, MaxSteps 16")
            println("================================================================================")

            val desc = TransliterationModelRegistry.getDescriptor(lang) ?: error("Missing descriptor: $lang")
            assertEquals("Length penalty alpha must be 0.5", 0.5, desc.decoderPolicy.lengthPenaltyAlpha, 1e-6)

            val assetsDir = File("src/main/assets/models/transliteration")
            val fp32ModelFile = File(assetsDir, "$lang.onnx")
            assertTrue("FP32 model file must exist: ${fp32ModelFile.absolutePath}", fp32ModelFile.exists())

            val (devRows, datasetFile) = loadDevRows(lang)
            val uniqueRomanKeys = devRows.map { it.roman }.distinct()
            println("[$lang] Loaded ${devRows.size} dev rows (${uniqueRomanKeys.size} unique Roman keys)")

            val engine = Phase3CBeamCoverageRunnerTest.Phase3CBeamSearchEngine(desc, fp32ModelFile.readBytes())
            try {
                // Decode unique Roman keys on Beam 3, Alpha 0.5, MaxSteps 16
                val uniquePreds = mutableMapOf<String, List<String>>()
                var keyCounter = 0
                for (w in uniqueRomanKeys) {
                    keyCounter++
                    if (keyCounter % 250 == 0 || keyCounter == uniqueRomanKeys.size) {
                        print("  [$lang] Decoded $keyCounter / ${uniqueRomanKeys.size} keys\r")
                    }
                    val srcTokens = desc.sourceTokenizer.encode(w).toList()
                    val (hyps, _) = engine.executeBeamDecode(srcTokens, beamWidth = 3, maxSteps = 16)
                    val strings = hyps.map {
                        Normalizer.normalize(desc.targetTokenizer.decode(it.tokens), Normalizer.Form.NFC)
                    }
                    uniquePreds[w] = strings
                }
                println("\n[$lang] Completed unique key decoding.")

                // Evaluate per-row and assert parity
                var top1Count = 0
                var top3Count = 0
                val rowsArray = JSONArray()

                for (row in devRows) {
                    val preds = uniquePreds[row.roman] ?: emptyList()
                    val top1Match = preds.isNotEmpty() && preds[0] == row.target
                    val top3Match = preds.take(3).contains(row.target)

                    if (top1Match) top1Count++
                    if (top3Match) top3Count++

                    val rowObj = JSONObject().apply {
                        put("pair_index", row.index)
                        put("roman_input", row.roman)
                        put("gold_target", row.target)
                        put("beam3_outputs", JSONArray(preds.take(3)))
                        put("beam_top1_match", top1Match)
                        put("beam_top3_match", top3Match)
                    }
                    rowsArray.put(rowObj)
                }

                println("[$lang] Observed: Top-1 = $top1Count / ${devRows.size}, Top-3 = $top3Count / ${devRows.size}")

                val (expTop1, expTop3) = expectedCounts[lang]!!
                assertEquals("[$lang] Parity assertion failure for Top-1 count", expTop1, top1Count)
                assertEquals("[$lang] Parity assertion failure for Top-3 count", expTop3, top3Count)
                println("[$lang] Exact baseline parity assertions PASSED.")

                val langObj = JSONObject().apply {
                    put("language_tag", lang)
                    put("total_valid_rows", devRows.size)
                    put("unique_keys", uniqueRomanKeys.size)
                    put("beam_top1_count", top1Count)
                    put("beam_top3_count", top3Count)
                    put("beam_top1_rate", top1Count.toDouble() / devRows.size)
                    put("beam_top3_rate", top3Count.toDouble() / devRows.size)
                    put("rows", rowsArray)
                }
                langsJson.put(lang, langObj)
            } finally {
                engine.close()
            }
        }

        masterJson.put("ROW_LEVEL_BASELINE_PARITY_STATUS", "PASS")
        masterJson.put("languages", langsJson)

        val outputFile = File(outDir, "canonical_beam3_alpha05_dev_predictions.json")
        outputFile.writeText(masterJson.toString(2), Charsets.UTF_8)
        println("\n>>> Materialized canonical Beam-3 Alpha 0.5 prediction artifact to:")
        println("    ${outputFile.absolutePath} (${outputFile.length()} bytes)")
    }
}
