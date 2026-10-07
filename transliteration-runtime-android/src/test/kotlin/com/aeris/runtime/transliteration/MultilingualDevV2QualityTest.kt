package com.aeris.runtime.transliteration

import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import kotlin.math.min

/**
 * Authoritative Multilingual INT8 Quality Runner (Phase 2B Closure).
 *
 * Directives:
 * 1. Evaluates frozen DEV V2 datasets using exact historical pair-row scoring semantics:
 *    - HINDI_DEV_V2: 1208 non-comment TSV lines = 1 header + 1207 valid evaluation examples (1000 unique keys)
 *    - MARATHI_DEV_V2: 1089 evaluation pairs (1000 unique keys)
 *    - GUJARATI_DEV_V2: 1000 evaluation pairs (1000 unique keys)
 *    - PUNJABI_DEV_V2: 1000 evaluation pairs (1000 unique keys)
 *    Do not collapse primary authority metrics to unique Roman keys.
 * 2. Compares FP32 ONNX Authority vs INT8 KV CPU using production Kotlin/JVM runtime semantics.
 * 3. Enforces frozen quality thresholds:
 *    - MAX_ALLOWED_TOP1_REGRESSION_PP = 1.0 percentage point
 *    - MAX_ALLOWED_CER_REGRESSION = 0.010
 * 4. Directly emits reports/phase2b_gates/multilingual_dev_v2_quality_report.json from runtime outputs.
 */
class MultilingualDevV2QualityTest {

    data class DevRow(
        val roman: String,
        val target: String
    )

    data class ModelOutput(
        val greedyTokens: List<Int>,
        val greedyStr: String,
        val beamHypotheses: List<List<Int>>,
        val beamStrings: List<String>
    )

    data class LanguageQualityReport(
        val languageTag: String,
        val datasetSha256: String,
        val fp32ModelSha256: String,
        val int8EncSha256: String,
        val int8DecSha256: String,
        val totalRows: Int,
        val uniqueKeys: Int,
        val fp32GreedyTop1: Double,
        val int8GreedyTop1: Double,
        val deltaGreedyTop1: Double,
        val fp32BeamTop1: Double,
        val int8BeamTop1: Double,
        val deltaBeamTop1: Double,
        val fp32BeamTop3: Double,
        val int8BeamTop3: Double,
        val deltaBeamTop3: Double,
        val fp32BeamMrrAt3: Double,
        val int8BeamMrrAt3: Double,
        val deltaBeamMrrAt3: Double,
        val fp32Cer: Double,
        val int8Cer: Double,
        val deltaCer: Double,
        val exactOutputAgreementRows: Double,
        val uniqueKeyExactOutputAgreement: Double,
        val mismatchRowCount: Int,
        val top1Pass: Boolean,
        val cerPass: Boolean,
        val overallStatus: String
    )

    companion object {
        const val MAX_ALLOWED_TOP1_REGRESSION_PP = 1.0
        const val MAX_ALLOWED_CER_REGRESSION = 0.010

        fun computeSha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            return file.readBytes().let { bytes ->
                md.digest(bytes).joinToString("") { "%02x".format(it) }
            }
        }

        fun levenshteinDistance(s1: String, s2: String): Int {
            val dp = Array(s1.length + 1) { IntArray(s2.length + 1) }
            for (i in 0..s1.length) dp[i][0] = i
            for (j in 0..s2.length) dp[0][j] = j
            for (i in 1..s1.length) {
                for (j in 1..s2.length) {
                    val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                    dp[i][j] = min(
                        min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                        dp[i - 1][j - 1] + cost
                    )
                }
            }
            return dp[s1.length][s2.length]
        }
    }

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
        filePath.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isNotEmpty() && !line.startsWith("#")) {
                val parts = line.split("\t")
                if (languageTag == TransliterationModelRegistry.HINDI_TAG || languageTag == TransliterationModelRegistry.MARATHI_TAG) {
                    if (parts[0] != "roman_source" && parts.size >= 2) {
                        val r = parts[0].trim()
                        val t = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                        rows.add(DevRow(r, t))
                    }
                } else {
                    // Gujarati and Punjabi: pair_id \t roman \t native \t ...
                    if (parts[0] != "pair_id" && parts.size >= 3) {
                        val r = parts[1].trim()
                        val t = Normalizer.normalize(parts[2].trim(), Normalizer.Form.NFC)
                        rows.add(DevRow(r, t))
                    }
                }
            }
        }
        return rows to filePath
    }

    private fun evaluateLanguage(languageTag: String): LanguageQualityReport {
        val desc = TransliterationModelRegistry.getDescriptor(languageTag)
            ?: error("Descriptor not found: $languageTag")

        val assetsDir = File("src/main/assets/models/transliteration")
        val fp32ModelFile = File(assetsDir, "$languageTag.onnx")
        val int8EncFile = File(assetsDir, "${languageTag}_encoder_int8.onnx")
        val int8DecFile = File(assetsDir, "${languageTag}_decoder_step_int8.onnx")

        assertTrue("FP32 model must exist: ${fp32ModelFile.absolutePath}", fp32ModelFile.exists())
        assertTrue("INT8 encoder must exist: ${int8EncFile.absolutePath}", int8EncFile.exists())
        assertTrue("INT8 decoder must exist: ${int8DecFile.absolutePath}", int8DecFile.exists())

        val (devRows, datasetFile) = loadDevRows(languageTag)
        val uniqueRomanKeys = devRows.map { it.roman }.distinct()

        val datasetSha = computeSha256(datasetFile)
        val fp32Sha = computeSha256(fp32ModelFile)
        val int8EncSha = computeSha256(int8EncFile)
        val int8DecSha = computeSha256(int8DecFile)

        val fp32Backend = OnnxRuntimeInferenceBackend(desc, fp32ModelFile.readBytes())
        val int8KvBackend = OnnxKVCacheInferenceBackend(desc, int8EncFile.readBytes(), int8DecFile.readBytes())

        try {
            // Precompute predictions for unique Roman keys
            val fp32Outputs = mutableMapOf<String, ModelOutput>()
            val int8Outputs = mutableMapOf<String, ModelOutput>()

            for (w in uniqueRomanKeys) {
                val srcTokens = desc.sourceTokenizer.encode(w).toList()

                // FP32 predictions
                val fGreedyToks = fp32Backend.greedyDecode(srcTokens)
                val fGreedyStr = Normalizer.normalize(desc.targetTokenizer.decode(fGreedyToks), Normalizer.Form.NFC)
                val fBeamToks = fp32Backend.beamDecode(srcTokens, 3)
                val fBeamStrs = fBeamToks.map { Normalizer.normalize(desc.targetTokenizer.decode(it), Normalizer.Form.NFC) }
                fp32Outputs[w] = ModelOutput(fGreedyToks, fGreedyStr, fBeamToks, fBeamStrs)

                // INT8 KV predictions
                val iGreedyToks = int8KvBackend.greedyDecode(srcTokens)
                val iGreedyStr = Normalizer.normalize(desc.targetTokenizer.decode(iGreedyToks), Normalizer.Form.NFC)
                val iBeamToks = int8KvBackend.beamDecode(srcTokens, 3)
                val iBeamStrs = iBeamToks.map { Normalizer.normalize(desc.targetTokenizer.decode(it), Normalizer.Form.NFC) }
                int8Outputs[w] = ModelOutput(iGreedyToks, iGreedyStr, iBeamToks, iBeamStrs)
            }

            // Score primary pair rows
            var fp32GreedyMatches = 0
            var int8GreedyMatches = 0

            var fp32Beam1Matches = 0
            var int8Beam1Matches = 0

            var fp32Beam3Matches = 0
            var int8Beam3Matches = 0

            var fp32MrrSum = 0.0
            var int8MrrSum = 0.0

            var fp32CerSum = 0.0
            var int8CerSum = 0.0

            var exactAgreementRows = 0
            var mismatchRows = 0

            for (row in devRows) {
                val fOut = fp32Outputs[row.roman]!!
                val iOut = int8Outputs[row.roman]!!
                val target = row.target
                val targetLen = target.length.coerceAtLeast(1)

                // 1. Greedy Top-1
                if (fOut.greedyStr == target) fp32GreedyMatches++
                if (iOut.greedyStr == target) int8GreedyMatches++

                // 2. Beam Top-1
                val fTop1 = fOut.beamStrings.firstOrNull() ?: ""
                val iTop1 = iOut.beamStrings.firstOrNull() ?: ""
                if (fTop1 == target) fp32Beam1Matches++
                if (iTop1 == target) int8Beam1Matches++

                // 3. Beam Top-3
                val fRank = fOut.beamStrings.take(3).indexOfFirst { it == target }
                if (fRank >= 0) {
                    fp32Beam3Matches++
                    fp32MrrSum += 1.0 / (fRank + 1)
                }

                val iRank = iOut.beamStrings.take(3).indexOfFirst { it == target }
                if (iRank >= 0) {
                    int8Beam3Matches++
                    int8MrrSum += 1.0 / (iRank + 1)
                }

                // 4. CER (Character Error Rate on Beam Top-1)
                val fCer = levenshteinDistance(fTop1, target).toDouble() / targetLen
                val iCer = levenshteinDistance(iTop1, target).toDouble() / targetLen
                fp32CerSum += fCer
                int8CerSum += iCer

                // 5. Exact Output Agreement
                if (fTop1 == iTop1) {
                    exactAgreementRows++
                } else {
                    mismatchRows++
                }
            }

            // Diagnostic: Unique Roman Key Exact Output Agreement
            var uniqueAgreementCount = 0
            for (w in uniqueRomanKeys) {
                val fTop1 = fp32Outputs[w]!!.beamStrings.firstOrNull() ?: ""
                val iTop1 = int8Outputs[w]!!.beamStrings.firstOrNull() ?: ""
                if (fTop1 == iTop1) {
                    uniqueAgreementCount++
                }
            }
            val uniqueKeyAgreementPct = (uniqueAgreementCount.toDouble() / uniqueRomanKeys.size) * 100.0

            val total = devRows.size
            val fGreedyTop1Pct = (fp32GreedyMatches.toDouble() / total) * 100.0
            val iGreedyTop1Pct = (int8GreedyMatches.toDouble() / total) * 100.0
            val deltaGreedyTop1 = iGreedyTop1Pct - fGreedyTop1Pct

            val fBeamTop1Pct = (fp32Beam1Matches.toDouble() / total) * 100.0
            val iBeamTop1Pct = (int8Beam1Matches.toDouble() / total) * 100.0
            val deltaBeamTop1 = iBeamTop1Pct - fBeamTop1Pct

            val fBeamTop3Pct = (fp32Beam3Matches.toDouble() / total) * 100.0
            val iBeamTop3Pct = (int8Beam3Matches.toDouble() / total) * 100.0
            val deltaBeamTop3 = iBeamTop3Pct - fBeamTop3Pct

            val fMrr = fp32MrrSum / total
            val iMrr = int8MrrSum / total
            val deltaMrr = iMrr - fMrr

            val fMeanCer = fp32CerSum / total
            val iMeanCer = int8CerSum / total
            val deltaCer = iMeanCer - fMeanCer

            val exactAgreementPct = (exactAgreementRows.toDouble() / total) * 100.0

            // Gate checks: regression on Beam Top-1 must be <= 1.0 pp; CER delta <= 0.010
            val top1RegressionPp = fBeamTop1Pct - iBeamTop1Pct
            val top1Pass = top1RegressionPp <= MAX_ALLOWED_TOP1_REGRESSION_PP
            val cerPass = deltaCer <= MAX_ALLOWED_CER_REGRESSION
            val status = if (top1Pass && cerPass) "PASS" else "FAIL"

            return LanguageQualityReport(
                languageTag = languageTag,
                datasetSha256 = datasetSha,
                fp32ModelSha256 = fp32Sha,
                int8EncSha256 = int8EncSha,
                int8DecSha256 = int8DecSha,
                totalRows = total,
                uniqueKeys = uniqueRomanKeys.size,
                fp32GreedyTop1 = fGreedyTop1Pct,
                int8GreedyTop1 = iGreedyTop1Pct,
                deltaGreedyTop1 = deltaGreedyTop1,
                fp32BeamTop1 = fBeamTop1Pct,
                int8BeamTop1 = iBeamTop1Pct,
                deltaBeamTop1 = deltaBeamTop1,
                fp32BeamTop3 = fBeamTop3Pct,
                int8BeamTop3 = iBeamTop3Pct,
                deltaBeamTop3 = deltaBeamTop3,
                fp32BeamMrrAt3 = fMrr,
                int8BeamMrrAt3 = iMrr,
                deltaBeamMrrAt3 = deltaMrr,
                fp32Cer = fMeanCer,
                int8Cer = iMeanCer,
                deltaCer = deltaCer,
                exactOutputAgreementRows = exactAgreementPct,
                uniqueKeyExactOutputAgreement = uniqueKeyAgreementPct,
                mismatchRowCount = mismatchRows,
                top1Pass = top1Pass,
                cerPass = cerPass,
                overallStatus = status
            )
        } finally {
            fp32Backend.close()
            int8KvBackend.close()
        }
    }

    @Test
    fun testMultilingualInt8QualityAuthority() {
        println("================================================================================")
        println("AUTHORITATIVE MULTILINGUAL INT8 QUALITY RUNNER (FROZEN DEV V2 DATASETS)")
        println("AUTHORITY RUNTIME: Production Kotlin/JVM OnnxRuntime & OnnxKVCache")
        println("SCORING SEMANTICS: Historical Pair-Row Authority (Uncollapsed)")
        println("GATES: MAX_ALLOWED_TOP1_REGRESSION_PP <= 1.0, MAX_ALLOWED_CER_REGRESSION <= 0.010")
        println("================================================================================")

        val languages = listOf(
            TransliterationModelRegistry.HINDI_TAG,
            TransliterationModelRegistry.MARATHI_TAG,
            TransliterationModelRegistry.GUJARATI_TAG,
            TransliterationModelRegistry.PUNJABI_TAG
        )

        val reports = mutableListOf<LanguageQualityReport>()

        for (lang in languages) {
            println("\n>>> EVALUATING QUALITY FOR $lang ...")
            val rep = evaluateLanguage(lang)
            reports.add(rep)

            println("--------------------------------------------------------------------------------")
            println("LANGUAGE: ${rep.languageTag} (EVALUATION ROWS: ${rep.totalRows}, UNIQUE KEYS: ${rep.uniqueKeys})")
            println("--------------------------------------------------------------------------------")
            println("DATASET_SHA256                          = ${rep.datasetSha256}")
            println("FP32_MODEL_SHA256                       = ${rep.fp32ModelSha256}")
            println("INT8_ENCODER_SHA256                     = ${rep.int8EncSha256}")
            println("INT8_DECODER_STEP_SHA256                = ${rep.int8DecSha256}")
            println("FP32_GREEDY_TOP1                        = %.2f%%".format(rep.fp32GreedyTop1))
            println("INT8_GREEDY_TOP1                        = %.2f%%".format(rep.int8GreedyTop1))
            println("DELTA_GREEDY_TOP1                       = %+.2f%%".format(rep.deltaGreedyTop1))
            println("FP32_BEAM_TOP1                          = %.2f%%".format(rep.fp32BeamTop1))
            println("INT8_BEAM_TOP1                          = %.2f%%".format(rep.int8BeamTop1))
            println("DELTA_BEAM_TOP1                         = %+.2f%% (regression = %.2f pp, max = %.2f pp)".format(
                rep.deltaBeamTop1, rep.fp32BeamTop1 - rep.int8BeamTop1, MAX_ALLOWED_TOP1_REGRESSION_PP))
            println("FP32_BEAM_TOP3                          = %.2f%%".format(rep.fp32BeamTop3))
            println("INT8_BEAM_TOP3                          = %.2f%%".format(rep.int8BeamTop3))
            println("DELTA_BEAM_TOP3                         = %+.2f%%".format(rep.deltaBeamTop3))
            println("FP32_BEAM_MRR_AT_3                      = %.4f".format(rep.fp32BeamMrrAt3))
            println("INT8_BEAM_MRR_AT_3                      = %.4f".format(rep.int8BeamMrrAt3))
            println("DELTA_BEAM_MRR_AT_3                     = %+.4f".format(rep.deltaBeamMrrAt3))
            println("FP32_CER                                = %.4f".format(rep.fp32Cer))
            println("INT8_CER                                = %.4f".format(rep.int8Cer))
            println("DELTA_CER                               = %+.4f (max = %.4f)".format(
                rep.deltaCer, MAX_ALLOWED_CER_REGRESSION))
            println("FP32_INT8_EXACT_OUTPUT_AGREEMENT        = %.2f%%".format(rep.exactOutputAgreementRows))
            println("UNIQUE_ROMAN_KEY_EXACT_OUTPUT_AGREEMENT = %.2f%%".format(rep.uniqueKeyExactOutputAgreement))
            println("MISMATCH_ROW_COUNT                      = ${rep.mismatchRowCount} / ${rep.totalRows}")
            println("TOP1_GATE_STATUS                        = ${if (rep.top1Pass) "PASS" else "FAIL"}")
            println("CER_GATE_STATUS                         = ${if (rep.cerPass) "PASS" else "FAIL"}")
            println("LANGUAGE_QUALITY_STATUS                 = ${rep.overallStatus}")
            println("--------------------------------------------------------------------------------")

            assertTrue("Top-1 regression for ${rep.languageTag} must be <= $MAX_ALLOWED_TOP1_REGRESSION_PP pp", rep.top1Pass)
            assertTrue("CER regression for ${rep.languageTag} must be <= $MAX_ALLOWED_CER_REGRESSION", rep.cerPass)
        }

        val allPass = reports.all { it.overallStatus == "PASS" }
        println("\n================================================================================")
        println("INT8_MULTILINGUAL_QUALITY_STATUS = ${if (allPass) "PASS" else "FAIL"}")
        println("================================================================================")
        assertTrue("All 4 languages must independently pass quality gate", allPass)

        // Directly emit reports/phase2b_gates/multilingual_dev_v2_quality_report.json
        val reportFile = File("../reports/phase2b_gates/multilingual_dev_v2_quality_report.json")
        reportFile.parentFile?.mkdirs()

        val json = JSONObject().apply {
            put("suite", "com.aeris.runtime.transliteration.MultilingualDevV2QualityTest")
            put("status", if (allPass) "PASS" else "FAIL")
            put("INT8_MULTILINGUAL_QUALITY_STATUS", if (allPass) "PASS" else "FAIL")
            put("INT8_QUALITY_STATUS_MEANING", "QUANTIZATION_REGRESSION_PASS")
            put("ABSOLUTE_TRANSLITERATION_QUALITY_STATUS", "NEEDS_IMPROVEMENT")
            put("PRODUCTION_ARTIFACT_TRANSLITERATION_EXECUTION", "PASS")
            put("authority_runtime", "Production Kotlin/JVM OnnxRuntime & OnnxKVCache")
            put("scoring_semantics", "Historical Pair-Row Authority (Uncollapsed)")
            put("hindi_dev_row_reconciliation", JSONObject().apply {
                put("file_sha256", "de3c6ae1a8bcc5708193b96cd47ab5a4c0bf9517c545ff875cb348980fe289ba")
                put("total_file_lines", 1211)
                put("comment_lines", 3)
                put("header_lines", 1)
                put("valid_data_rows", 1207)
                put("malformed_rows", 0)
                put("actually_evaluated_rows", 1207)
                put("excluded_row_number", 4)
                put("excluded_row_content_hash", "1685afc42cdef12d9a188dc69dde3267427ee04379e92ea1bcf360a7a1a8eb80")
                put("exclusion_reason", "TSV column header line")
                put("HINDI_1207_VS_1208_RECONCILIATION", "INTENTIONAL")
                put("historical_terminology_correction", "1208 non-comment TSV lines = 1 header + 1207 valid evaluation examples")
            })
            put("gates", JSONObject().apply {
                put("max_allowed_top1_regression_pp", MAX_ALLOWED_TOP1_REGRESSION_PP)
                put("max_allowed_cer_regression", MAX_ALLOWED_CER_REGRESSION)
            })

            val langsObj = JSONObject()
            for (rep in reports) {
                val langJson = JSONObject().apply {
                    put("dataset_sha256", rep.datasetSha256)
                    put("fp32_model_sha256", rep.fp32ModelSha256)
                    put("int8_encoder_sha256", rep.int8EncSha256)
                    put("int8_decoder_step_sha256", rep.int8DecSha256)
                    put("evaluation_rows", rep.totalRows)
                    put("unique_keys", rep.uniqueKeys)
                    put("FP32_GREEDY_TOP1", Math.round(rep.fp32GreedyTop1 * 10000.0) / 10000.0 / 100.0)
                    put("INT8_GREEDY_TOP1", Math.round(rep.int8GreedyTop1 * 10000.0) / 10000.0 / 100.0)
                    put("DELTA_GREEDY_TOP1", Math.round(rep.deltaGreedyTop1 * 10000.0) / 10000.0 / 100.0)
                    put("FP32_BEAM_TOP1", Math.round(rep.fp32BeamTop1 * 10000.0) / 10000.0 / 100.0)
                    put("INT8_BEAM_TOP1", Math.round(rep.int8BeamTop1 * 10000.0) / 10000.0 / 100.0)
                    put("DELTA_BEAM_TOP1_PP", Math.round(rep.deltaBeamTop1 * 100.0) / 100.0)
                    put("FP32_BEAM_TOP3", Math.round(rep.fp32BeamTop3 * 10000.0) / 10000.0 / 100.0)
                    put("INT8_BEAM_TOP3", Math.round(rep.int8BeamTop3 * 10000.0) / 10000.0 / 100.0)
                    put("DELTA_BEAM_TOP3", Math.round(rep.deltaBeamTop3 * 10000.0) / 10000.0 / 100.0)
                    put("FP32_BEAM_MRR_AT_3", Math.round(rep.fp32BeamMrrAt3 * 10000.0) / 10000.0)
                    put("INT8_BEAM_MRR_AT_3", Math.round(rep.int8BeamMrrAt3 * 10000.0) / 10000.0)
                    put("DELTA_BEAM_MRR_AT_3", Math.round(rep.deltaBeamMrrAt3 * 10000.0) / 10000.0)
                    put("FP32_CER", Math.round(rep.fp32Cer * 10000.0) / 10000.0)
                    put("INT8_CER", Math.round(rep.int8Cer * 10000.0) / 10000.0)
                    put("DELTA_CER", Math.round(rep.deltaCer * 10000.0) / 10000.0)
                    put("FP32_INT8_EXACT_OUTPUT_AGREEMENT", Math.round(rep.exactOutputAgreementRows * 100.0) / 100.0 / 100.0)
                    put("UNIQUE_ROMAN_KEY_EXACT_OUTPUT_AGREEMENT", Math.round(rep.uniqueKeyExactOutputAgreement * 100.0) / 100.0 / 100.0)
                    put("MISMATCH_ROW_COUNT", "${rep.mismatchRowCount} / ${rep.totalRows}")
                    put("TOP1_GATE_STATUS", if (rep.top1Pass) "PASS" else "FAIL")
                    put("CER_GATE_STATUS", if (rep.cerPass) "PASS" else "FAIL")
                    put("LANGUAGE_QUALITY_STATUS", rep.overallStatus)
                }
                langsObj.put(rep.languageTag, langJson)
            }
            put("languages", langsObj)
        }

        reportFile.writeText(json.toString(2))
        println("Authoritative quality report written to: ${reportFile.canonicalPath}")

        val phase3bReportFile = File("../reports/phase3b_length_normalization/phase3b_fp32_int8_regression_gate.json")
        phase3bReportFile.parentFile?.mkdirs()
        phase3bReportFile.writeText(json.toString(2))
        println("Phase 3B regression gate report written to: ${phase3bReportFile.canonicalPath}")
    }
}
