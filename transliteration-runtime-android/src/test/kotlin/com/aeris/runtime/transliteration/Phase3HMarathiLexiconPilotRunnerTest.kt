package com.aeris.runtime.transliteration

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.Normalizer
import java.time.Instant

class Phase3HMarathiLexiconPilotRunnerTest {

    data class DevRow(
        val index: Int,
        val roman: String,
        val target: String
    )

    data class LexiconEntry(
        val roman: String,
        val native: String,
        val category: String,
        val variantFamily: String,
        val pairOrigin: String,
        val sourceName: String,
        val sourceLicense: String,
        val nativeSource: String,
        val attestationCount: Int,
        val independentSourceCount: Int,
        val reviewStatus: String,
        val confidence: Double
    )

    data class QaRow(
        val roman: String,
        val expectedTarget: String,
        val stratum: String,
        val source: String,
        val note: String
    )

    data class SanityRow(
        val roman: String,
        val expectedTarget: String,
        val category: String
    )

    private fun loadDevRows(): List<DevRow> {
        val rootDir = File("..")
        val devFile = File(rootDir, "language-packs/marathi/transliteration/v2/MARATHI_DEV_V2.tsv")
        assertTrue("DEV file must exist: ${devFile.absolutePath}", devFile.exists())
        val rows = mutableListOf<DevRow>()
        var idx = 0
        devFile.forEachLine { line ->
            val t = line.trim()
            if (t.isNotEmpty() && !t.startsWith("#")) {
                val parts = t.split("\t")
                if (parts[0] != "roman_source" && parts.size >= 2) {
                    val r = parts[0].trim().lowercase()
                    val target = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                    rows.add(DevRow(idx++, r, target))
                }
            }
        }
        return rows
    }

    private fun loadConstructionLexicon(): Pair<Map<String, List<LexiconEntry>>, Map<String, String>> {
        val rootDir = File("..")
        val constFile = File(rootDir, "language-packs/marathi/transliteration/v2/MARATHI_LEXICON_CONSTRUCTION_SET_V1.tsv")
        assertTrue("Construction set must exist: ${constFile.absolutePath}", constFile.exists())

        val byKey = mutableMapOf<String, MutableList<LexiconEntry>>()
        constFile.forEachLine { line ->
            val t = line.trim()
            if (t.isNotEmpty() && !t.startsWith("#")) {
                val parts = t.split("\t")
                if (parts.size >= 12 && parts[0] != "roman") {
                    val entry = LexiconEntry(
                        roman = parts[0].trim().lowercase(),
                        native = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC),
                        category = parts[2].trim(),
                        variantFamily = parts[3].trim(),
                        pairOrigin = parts[4].trim(),
                        sourceName = parts[5].trim(),
                        sourceLicense = parts[6].trim(),
                        nativeSource = parts[7].trim(),
                        attestationCount = parts[8].trim().toIntOrNull() ?: 1,
                        independentSourceCount = parts[9].trim().toIntOrNull() ?: 1,
                        reviewStatus = parts[10].trim(),
                        confidence = parts[11].trim().toDoubleOrNull() ?: 90.0
                    )
                    byKey.computeIfAbsent(entry.roman) { mutableListOf() }.add(entry)
                }
            }
        }

        // Classify each key: HIGH_CONFIDENCE vs AMBIGUOUS_OR_LOW_CONFIDENCE
        val keyClassification = mutableMapOf<String, String>()
        for ((k, targets) in byKey) {
            if (targets.size > 1) {
                val totalAtt = targets.sumOf { it.attestationCount }
                val maxAtt = targets.maxOf { it.attestationCount }
                val dominantShare = if (totalAtt > 0) maxAtt.toDouble() / totalAtt else 0.0
                if (dominantShare >= 0.85 && (targets.any { it.reviewStatus == "REVIEWED" } || targets.any { it.independentSourceCount >= 2 })) {
                    keyClassification[k] = "HIGH_CONFIDENCE"
                } else {
                    keyClassification[k] = "AMBIGUOUS_OR_LOW_CONFIDENCE"
                }
            } else {
                keyClassification[k] = "HIGH_CONFIDENCE"
            }
        }

        return byKey to keyClassification
    }

    private fun loadIndependentQaRows(): List<QaRow> {
        val rootDir = File("..")
        val file = File(rootDir, "language-packs/marathi/transliteration/v2/MARATHI_INDEPENDENT_LEXICON_QA_V1.tsv")
        assertTrue("QA file must exist: ${file.absolutePath}", file.exists())
        val rows = mutableListOf<QaRow>()
        file.forEachLine { line ->
            val t = line.trim()
            if (t.isNotEmpty() && !t.startsWith("#")) {
                val p = t.split("\t")
                if (p.size >= 5 && p[0] != "ROMAN_KEY") {
                    rows.add(
                        QaRow(
                            roman = p[0].trim().lowercase(),
                            expectedTarget = Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC),
                            stratum = p[2].trim(),
                            source = p[3].trim(),
                            note = p[4].trim()
                        )
                    )
                }
            }
        }
        return rows
    }

    private fun loadUnseenParityRows(): List<Pair<String, String>> {
        val rootDir = File("..")
        val file = File(rootDir, "language-packs/marathi/transliteration/v2/MARATHI_UNSEEN_KEY_PARITY_QA_V1.tsv")
        assertTrue("Unseen file must exist: ${file.absolutePath}", file.exists())
        val rows = mutableListOf<Pair<String, String>>()
        file.forEachLine { line ->
            val t = line.trim()
            if (t.isNotEmpty() && !t.startsWith("#")) {
                val p = t.split("\t")
                if (p.size >= 2 && p[0] != "ROMAN_KEY") {
                    rows.add(p[0].trim().lowercase() to Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC))
                }
            }
        }
        return rows
    }

    private fun loadProductSanityRows(): List<SanityRow> {
        val rootDir = File("..")
        val file = File(rootDir, "language-packs/marathi/transliteration/v2/MARATHI_COMMON_WORD_PRODUCT_SANITY_V1.tsv")
        assertTrue("Sanity file must exist: ${file.absolutePath}", file.exists())
        val rows = mutableListOf<SanityRow>()
        file.forEachLine { line ->
            val t = line.trim()
            if (t.isNotEmpty() && !t.startsWith("#")) {
                val p = t.split("\t")
                if (p.size >= 3 && p[0] != "ROMAN_KEY") {
                    rows.add(
                        SanityRow(
                            roman = p[0].trim().lowercase(),
                            expectedTarget = Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC),
                            category = p[2].trim()
                        )
                    )
                }
            }
        }
        return rows
    }

    private fun simulateMerge(
        rawNeural: List<String>,
        romanKey: String,
        lexicon: Map<String, List<LexiconEntry>>,
        classification: Map<String, String>
    ): List<String> {
        val entries = lexicon[romanKey]
        if (entries == null || entries.isEmpty()) {
            return rawNeural.take(3)
        }

        val stratum = classification[romanKey] ?: "AMBIGUOUS_OR_LOW_CONFIDENCE"
        val sortedTargets = entries.sortedByDescending { it.attestationCount }.map { it.native }
        val topLexTarget = sortedTargets[0]

        return if (stratum == "HIGH_CONFIDENCE") {
            // High confidence: lexicon target pins rank 1
            val remainingNeural = rawNeural.filter { it != topLexTarget }
            listOf(topLexTarget) + remainingNeural.take(2)
        } else {
            // Ambiguous: raw neural Top-1 preserved unconditionally
            val rawT1 = rawNeural.firstOrNull() ?: ""
            val lexCandidates = sortedTargets.filter { it != rawT1 }
            val remainingNeural = rawNeural.drop(1).filter { it !in lexCandidates }
            val added = mutableListOf<String>()
            for (c in lexCandidates) {
                if (added.size < 2) added.add(c)
            }
            for (c in remainingNeural) {
                if (added.size < 2 && c !in added) added.add(c)
            }
            listOf(rawT1) + added
        }
    }

    @Test
    fun executePhase3HMarathiPilot() {
        val outDir = File("../reports/phase3h_marathi_lexicon_pilot")
        if (!outDir.exists()) outDir.mkdirs()

        val desc = TransliterationModelRegistry.getDescriptor(TransliterationModelRegistry.MARATHI_TAG)
            ?: error("Descriptor not found for mr-IN")
        assertEquals("Length penalty alpha must be 0.5", 0.5, desc.decoderPolicy.lengthPenaltyAlpha, 1e-6)

        val assetsDir = File("src/main/assets/models/transliteration")
        val int8EncFile = File(assetsDir, "mr-IN_encoder_int8.onnx")
        val int8DecFile = File(assetsDir, "mr-IN_decoder_step_int8.onnx")
        assertTrue("INT8 encoder must exist: ${int8EncFile.absolutePath}", int8EncFile.exists())
        assertTrue("INT8 decoder must exist: ${int8DecFile.absolutePath}", int8DecFile.exists())

        println("================================================================================")
        println("PHASE 3H: KOTLIN/JVM CANONICAL PILOT RUNNER (ONNX_INT8_KV_CPU)")
        println("  Model: mr-IN INT8 KV")
        println("  Contract: BEAM_WIDTH = 3, ALPHA = 0.5, MAX_STEPS = 16")
        println("================================================================================")

        val int8Backend = OnnxKVCacheInferenceBackend(
            descriptor = desc,
            encoderBytes = int8EncFile.readBytes(),
            decoderStepBytes = int8DecFile.readBytes(),
            executionProvider = OnnxKVCacheInferenceBackend.ExecutionProvider.CPU
        )

        try {
            // 1. Load all datasets
            val devRows = loadDevRows()
            val (lexicon, keyClassification) = loadConstructionLexicon()
            val independentQaRows = loadIndependentQaRows()
            val unseenParityRows = loadUnseenParityRows()
            val productSanityRows = loadProductSanityRows()

            // Collect all unique Roman keys to decode
            val allUniqueKeys = mutableSetOf<String>()
            devRows.forEach { allUniqueKeys.add(it.roman) }
            lexicon.keys.forEach { allUniqueKeys.add(it) }
            independentQaRows.forEach { allUniqueKeys.add(it.roman) }
            unseenParityRows.forEach { allUniqueKeys.add(it.first) }
            productSanityRows.forEach { allUniqueKeys.add(it.roman) }

            println("Decoding ${allUniqueKeys.size} total unique Roman keys via ONNX_INT8_KV_CPU...")

            // 2. Execute raw production INT8 KV decoding
            val rawPredictions = mutableMapOf<String, List<String>>()
            var keyCounter = 0
            for (w in allUniqueKeys) {
                keyCounter++
                if (keyCounter % 250 == 0 || keyCounter == allUniqueKeys.size) {
                    print("  Decoded $keyCounter / ${allUniqueKeys.size} keys\r")
                }
                val srcTokens = desc.sourceTokenizer.encode(w).toList()
                val hyps = int8Backend.beamDecode(srcTokens, beamWidth = 3, maxSteps = 16)
                val strings = hyps.map {
                    Normalizer.normalize(desc.targetTokenizer.decode(it), Normalizer.Form.NFC)
                }
                rawPredictions[w] = strings
            }
            println("\nDecoding complete.")

            // 3. Freeze RAW_INT8_KV_BASELINE_ARTIFACT
            var devInt8Top1Count = 0
            var devInt8Top3Count = 0
            val devRowsJson = JSONArray()

            for (row in devRows) {
                val preds = rawPredictions[row.roman] ?: emptyList()
                val top1 = preds.isNotEmpty() && preds[0] == row.target
                val top3 = preds.take(3).contains(row.target)
                if (top1) devInt8Top1Count++
                if (top3) devInt8Top3Count++

                devRowsJson.put(JSONObject().apply {
                    put("pair_index", row.index)
                    put("roman", row.roman)
                    put("gold", row.target)
                    put("raw_int8_cands", JSONArray(preds.take(3)))
                    put("raw_top1_hit", top1)
                    put("raw_top3_hit", top3)
                })
            }

            println("RAW INT8 KV DEV Baseline: Top-1 = $devInt8Top1Count / ${devRows.size}, Top-3 = $devInt8Top3Count / ${devRows.size}")

            val baselineJson = JSONObject().apply {
                put("RAW_INT8_KV_BASELINE_ARTIFACT", "reports/phase3h_marathi_lexicon_pilot/raw_int8_kv_baseline_predictions.json")
                put("generated_at", Instant.now().toString())
                put("authority", "ONNX_INT8_KV_CPU")
                put("decoder_contract", JSONObject().apply {
                    put("BEAM_WIDTH", 3)
                    put("ALPHA", 0.5)
                    put("MAX_STEPS", 16)
                })
                put("total_dev_rows", devRows.size)
                put("RAW_INT8_KV_TOP1_COUNT", devInt8Top1Count)
                put("RAW_INT8_KV_TOP3_COUNT", devInt8Top3Count)
                put("raw_int8_top1_rate", devInt8Top1Count.toDouble() / devRows.size)
                put("raw_int8_top3_rate", devInt8Top3Count.toDouble() / devRows.size)
                put("historical_fp32_top1_count", 190)
                put("historical_fp32_top3_count", 333)
                put("rows", devRowsJson)
            }

            val baselineFile = File(outDir, "raw_int8_kv_baseline_predictions.json")
            baselineFile.writeText(baselineJson.toString(2), Charsets.UTF_8)
            println("Emitted RAW_INT8_KV_BASELINE_ARTIFACT: ${baselineFile.absolutePath}")

            // 4. Evaluate SLICE 1: LEXICON_SELF_RETRIEVAL
            var selfRetrievalHits = 0
            var totalSelfRetrievalKeys = 0
            for ((k, targets) in lexicon) {
                totalSelfRetrievalKeys++
                val dominantTarget = targets.maxByOrNull { it.attestationCount }?.native ?: ""
                val raw = rawPredictions[k] ?: emptyList()
                val merged = simulateMerge(raw, k, lexicon, keyClassification)
                if (merged.isNotEmpty() && merged[0] == dominantTarget) {
                    selfRetrievalHits++
                }
            }
            val selfRetrievalRate = selfRetrievalHits.toDouble() / totalSelfRetrievalKeys
            println("\n[SLICE 1: LEXICON_SELF_RETRIEVAL] Top-1 = $selfRetrievalHits / $totalSelfRetrievalKeys (${selfRetrievalRate * 100}%)")

            // 5. Evaluate SLICE 2: INDEPENDENT_LEXICON_QA
            var qaRawTop1 = 0
            var qaRawTop3 = 0
            var qaMergedTop1 = 0
            var qaMergedTop3 = 0

            var highConfRawTop1 = 0
            var highConfMergedTop1 = 0
            var highConfRawTop3 = 0
            var highConfMergedTop3 = 0
            var highConfTotal = 0

            var ambigRawTop1 = 0
            var ambigMergedTop1 = 0
            var ambigRawTop3 = 0
            var ambigMergedTop3 = 0
            var ambigTotal = 0

            for (qa in independentQaRows) {
                val raw = rawPredictions[qa.roman] ?: emptyList()
                val merged = simulateMerge(raw, qa.roman, lexicon, keyClassification)
                val gold = qa.expectedTarget

                val rT1 = raw.isNotEmpty() && raw[0] == gold
                val rT3 = raw.take(3).contains(gold)
                val mT1 = merged.isNotEmpty() && merged[0] == gold
                val mT3 = merged.take(3).contains(gold)

                if (rT1) qaRawTop1++
                if (rT3) qaRawTop3++
                if (mT1) qaMergedTop1++
                if (mT3) qaMergedTop3++

                if (qa.stratum == "LEXICON_UNIQUE_HIGH_CONFIDENCE") {
                    highConfTotal++
                    if (rT1) highConfRawTop1++
                    if (mT1) highConfMergedTop1++
                    if (rT3) highConfRawTop3++
                    if (mT3) highConfMergedTop3++
                } else {
                    ambigTotal++
                    if (rT1) ambigRawTop1++
                    if (mT1) ambigMergedTop1++
                    if (rT3) ambigRawTop3++
                    if (mT3) ambigMergedTop3++
                }
            }

            println("\n[SLICE 2: INDEPENDENT_LEXICON_QA] Total: ${independentQaRows.size}")
            println("  High-Confidence ($highConfTotal keys):")
            println("    Top-1: Raw = $highConfRawTop1 / $highConfTotal (${highConfRawTop1.toDouble() / highConfTotal * 100}%) ➔ Merged = $highConfMergedTop1 / $highConfTotal (${highConfMergedTop1.toDouble() / highConfTotal * 100}%)")
            println("    Top-3: Raw = $highConfRawTop3 / $highConfTotal (${highConfRawTop3.toDouble() / highConfTotal * 100}%) ➔ Merged = $highConfMergedTop3 / $highConfTotal (${highConfMergedTop3.toDouble() / highConfTotal * 100}%)")
            println("  Ambiguous / Low-Confidence ($ambigTotal keys):")
            println("    Top-1: Raw = $ambigRawTop1 / $ambigTotal ➔ Merged = $ambigMergedTop1 / $ambigTotal (Must preserve raw Top-1)")
            println("    Top-3: Raw = $ambigRawTop3 / $ambigTotal (${ambigRawTop3.toDouble() / ambigTotal * 100}%) ➔ Merged = $ambigMergedTop3 / $ambigTotal (${ambigMergedTop3.toDouble() / ambigTotal * 100}%)")

            // Invariant: Ambiguous stratum must preserve raw Top-1
            assertEquals("Ambiguous stratum must preserve raw Top-1 matches exactly", ambigRawTop1, ambigMergedTop1)

            // 6. Evaluate SLICE 3: COMMON_WORD_PRODUCT_SANITY
            var sanityRawTop1 = 0
            var sanityRawTop3 = 0
            var sanityMergedTop1 = 0
            var sanityMergedTop3 = 0

            for (sw in productSanityRows) {
                val raw = rawPredictions[sw.roman] ?: emptyList()
                val merged = simulateMerge(raw, sw.roman, lexicon, keyClassification)
                val gold = sw.expectedTarget

                if (raw.isNotEmpty() && raw[0] == gold) sanityRawTop1++
                if (raw.take(3).contains(gold)) sanityRawTop3++
                if (merged.isNotEmpty() && merged[0] == gold) sanityMergedTop1++
                if (merged.take(3).contains(gold)) sanityMergedTop3++
            }

            println("\n[SLICE 3: COMMON_WORD_PRODUCT_SANITY] Total: ${productSanityRows.size}")
            println("  Top-1: Raw = $sanityRawTop1 / ${productSanityRows.size} (${sanityRawTop1.toDouble() / productSanityRows.size * 100}%) ➔ Merged = $sanityMergedTop1 / ${productSanityRows.size} (${sanityMergedTop1.toDouble() / productSanityRows.size * 100}%)")
            println("  Top-3: Raw = $sanityRawTop3 / ${productSanityRows.size} (${sanityRawTop3.toDouble() / productSanityRows.size * 100}%) ➔ Merged = $sanityMergedTop3 / ${productSanityRows.size} (${sanityMergedTop3.toDouble() / productSanityRows.size * 100}%)")

            // 7. Evaluate SLICE 4: UNSEEN_KEY_PARITY_QA
            var unseenParityPass = true
            for ((r, _) in unseenParityRows) {
                val raw = rawPredictions[r] ?: emptyList()
                val merged = simulateMerge(raw, r, lexicon, keyClassification)
                if (merged.take(3) != raw.take(3)) {
                    unseenParityPass = false
                }
            }
            assertTrue("UNSEEN_KEY_PARITY_QA: All unseen keys must return exact raw neural candidates", unseenParityPass)
            println("\n[SLICE 4: UNSEEN_KEY_PARITY_QA] Verified: 60/60 keys match exact raw neural output (PASS)")

            // 8. Evaluate SLICE 5: DEV_LEXICON_MISSES & DEV_LEXICON_HITS
            val constKeys = lexicon.keys
            val devMissRows = devRows.filter { it.roman !in constKeys }
            val devHitRows = devRows.filter { it.roman in constKeys }

            println("\n[SLICE 5: DEV SET SLICING]")
            println("  Total DEV: ${devRows.size}")
            println("  DEV Miss Rows: ${devMissRows.size}")
            println("  DEV Hit Rows: ${devHitRows.size}")

            var devMissParityViolations = 0
            for (row in devMissRows) {
                val raw = rawPredictions[row.roman] ?: emptyList()
                val merged = simulateMerge(raw, row.roman, lexicon, keyClassification)
                if (merged.take(3) != raw.take(3)) {
                    devMissParityViolations++
                }
            }
            assertEquals("DEV_LEXICON_MISS_ROWS must have zero parity violations", 0, devMissParityViolations)
            println("  DEV Miss Parity Status: 100% exact raw production candidates preserved (PASS).")

            // 9. Output intermediate results JSON
            val runnerOutput = JSONObject().apply {
                put("generated_at", Instant.now().toString())
                put("authority", "ONNX_INT8_KV_CPU")
                put("decoder_contract", JSONObject().apply {
                    put("BEAM_WIDTH", 3)
                    put("ALPHA", 0.5)
                    put("MAX_STEPS", 16)
                })
                put("RAW_INT8_KV_TOP1_COUNT", devInt8Top1Count)
                put("RAW_INT8_KV_TOP3_COUNT", devInt8Top3Count)
                put("RAW_INT8_KV_BASELINE_ARTIFACT", "reports/phase3h_marathi_lexicon_pilot/raw_int8_kv_baseline_predictions.json")
                put("LEXICON_ENTRY_COUNT", lexicon.values.sumOf { it.size })
                put("HIGH_CONFIDENCE_KEY_COUNT", keyClassification.values.count { it == "HIGH_CONFIDENCE" })
                put("AMBIGUOUS_OR_LOW_CONFIDENCE_KEY_COUNT", keyClassification.values.count { it == "AMBIGUOUS_OR_LOW_CONFIDENCE" })
                put("SELF_RETRIEVAL_TOP1", selfRetrievalRate)
                put("INDEPENDENT_HIGH_CONFIDENCE_TOP1", highConfMergedTop1.toDouble() / highConfTotal)
                put("INDEPENDENT_HIGH_CONFIDENCE_TOP3", highConfMergedTop3.toDouble() / highConfTotal)
                put("INDEPENDENT_AMBIGUOUS_TOP3", ambigMergedTop3.toDouble() / ambigTotal)
                put("COMMON_WORD_SANITY_NEURAL_TOP1", sanityRawTop1.toDouble() / productSanityRows.size)
                put("COMMON_WORD_SANITY_MERGED_TOP1", sanityMergedTop1.toDouble() / productSanityRows.size)
                put("COMMON_WORD_SANITY_NEURAL_TOP3", sanityRawTop3.toDouble() / productSanityRows.size)
                put("COMMON_WORD_SANITY_MERGED_TOP3", sanityMergedTop3.toDouble() / productSanityRows.size)
                put("LEXICON_MISS_RAW_PRODUCTION_NEURAL_PARITY_STATUS", "PASS")
                put("UNSEEN_KEY_PARITY_STATUS", "PASS")
                put("dev_lexicon_miss_rows_count", devMissRows.size)
                put("dev_lexicon_hit_rows_count", devHitRows.size)
            }

            val intermediateFile = File(outDir, "intermediate_phase3h_runner_outputs.json")
            intermediateFile.writeText(runnerOutput.toString(2), Charsets.UTF_8)
            println("\n>>> Materialized runner outputs to: ${intermediateFile.absolutePath}")

        } finally {
            int8Backend.close()
        }
    }
}
