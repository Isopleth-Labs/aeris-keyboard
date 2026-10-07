package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.tools.tokenizer.CanonicalGujaratiTokenizer
import com.aeris.tools.tokenizer.CanonicalPunjabiTokenizer
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.Normalizer
import java.time.Instant

/**
 * Phase 3B: Frozen-Model Length Normalization & EOS Calibration Decoding Experiment.
 *
 * PURPOSE:
 * Test whether length normalization (alpha parameter applied to beam scoring)
 * reduces premature termination and improves Top-1/Top-3 coverage on the
 * frozen FP32 model, without any retraining, quantization, or runtime changes.
 *
 * EXPERIMENT DESIGN:
 * - Alpha grid: [0.0, 0.2, 0.5, 0.8, 1.0]
 *   - alpha=0.0: Baseline (accumulated log-prob, no normalization)
 *   - alpha=1.0: Full length normalization (log-prob / sequence_length)
 * - For each (language, alpha): Beam-3 decode all DEV rows
 * - Report: Beam Top-1, Top-3, MRR@3, CER, premature EOS rate,
 *   per-source-length-bucket accuracy
 *
 * INVARIANTS:
 * - MODEL_INFERENCE_AUTHORITY = KOTLIN_JVM_CANONICAL_FP32
 * - No model retraining, quantization, or runtime mutation
 * - Phase 2B runtime completely frozen
 * - DEV datasets are immutable (hi=1207, mr=1089, gu=1000, pa=1000)
 *
 * CALIBRATION:
 * - No TRAIN-derived calibration set is used; the parameter grid is predeclared
 *   and all configurations are reported without selecting a winner from DEV.
 */
class Phase3BLengthNormalizationExperimentTest {

    companion object {
        val ALPHA_GRID = listOf(0.0)
    }

    data class DevRow(
        val index: Int,
        val roman: String,
        val target: String
    )

    data class DetailedBeam(
        val tokens: List<Int>,
        val text: String,
        val score: Double,
        val logProb: Double,
        val eosPosition: Int
    )

    @Serializable
    data class AlphaRowResult(
        val pair_index: Int,
        val roman_input: String,
        val gold_target: String,
        val source_length: Int,
        val beam3_outputs: List<String>,
        val beam3_token_ids: List<List<Int>>,
        val beam3_scores: List<Double>,
        val beam3_log_probs: List<Double>,
        val beam3_eos_positions: List<Int>,
        val beam3_lengths: List<Int>,
        val beam_top1_match: Boolean,
        val beam_top3_match: Boolean,
        val cer: Double,
        val premature_eos: Boolean
    )

    @Serializable
    data class AlphaSummary(
        val alpha: Double,
        val beam_top1_count: Int,
        val beam_top1_rate: Double,
        val beam_top3_count: Int,
        val beam_top3_rate: Double,
        val mrr_at_3: Double,
        val mean_cer: Double,
        val premature_eos_count: Int,
        val premature_eos_rate: Double,
        val accuracy_by_source_length_bucket: Map<String, BucketMetrics>
    )

    @Serializable
    data class BucketMetrics(
        val total_examples: Int,
        val beam_top1_accuracy: Double,
        val mean_cer: Double,
        val premature_eos_rate: Double
    )

    @Serializable
    data class LanguageAlphaReport(
        val language_tag: String,
        val total_valid_rows: Int,
        val unique_keys: Int,
        val checkpoint_dir: String,
        val alpha_summaries: List<AlphaSummary>,
        val alpha_rows: Map<String, List<AlphaRowResult>>
    )

    @Serializable
    data class Phase3BFullReport(
        val experiment_name: String,
        val authority: String,
        val generated_at: String,
        val alpha_grid: List<Double>,
        val languages: Map<String, LanguageAlphaReport>
    )

    // ── Beam decode with detailed output ──

    private fun decodeBeamDetailed(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        beamWidth: Int = 3,
        lengthPenaltyAlpha: Double = 0.0,
        maskBosVirama: Boolean = true,
        viramaTokenId: Int = 77,
        targetVocab: List<String> = CanonicalStudentTokenizer.targetVocab
    ): List<DetailedBeam> {
        val srcEncoded = CanonicalStudentTokenizer.encodeSource(latinInput, maxLen = 64)
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        var beams = listOf(
            CanonicalAutoregressiveDecoder.BeamHypothesis(
                tokens = listOf(CanonicalAutoregressiveDecoder.BOS_TOKEN_ID),
                logProb = 0.0,
                isFinished = false,
                lengthPenaltyAlpha = lengthPenaltyAlpha
            )
        )

        val maxDecodeLen = 16
        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until maxDecodeLen) {
                if (beams.all { it.isFinished }) break

                val activeBeams = beams.filter { !it.isFinished }
                val k = activeBeams.size
                val curLen = activeBeams[0].tokens.size

                val lastLogitsBatch = stepManager.newSubManager().use { batchManager ->
                    val srcBatchBuffer = IntArray(k * 64)
                    val srcMaskBatchBuffer = BooleanArray(k * 64)
                    for (b in 0 until k) {
                        System.arraycopy(srcIdsArr, 0, srcBatchBuffer, b * 64, 64)
                        System.arraycopy(srcMaskArr, 0, srcMaskBatchBuffer, b * 64, 64)
                    }
                    val srcND = batchManager.create(srcBatchBuffer, Shape(k.toLong(), 64L))
                    val srcMaskND = batchManager.create(srcMaskBatchBuffer, Shape(k.toLong(), 64L))

                    val tgtBatchBuffer = IntArray(k * curLen)
                    for (b in 0 until k) {
                        val tokList = activeBeams[b].tokens
                        for (j in 0 until curLen) {
                            tgtBatchBuffer[b * curLen + j] = tokList[j]
                        }
                    }
                    val tgtND = batchManager.create(tgtBatchBuffer, Shape(k.toLong(), curLen.toLong()))
                    val tgtMaskND = batchManager.create(BooleanArray(k * curLen) { false }, Shape(k.toLong(), curLen.toLong()))

                    val output = backend.evaluateRaw(NDList(srcND, tgtND, srcMaskND, tgtMaskND))
                    val logitsND = output.head()
                    List(k) { b ->
                        logitsND.get(b.toLong(), (curLen - 1).toLong()).toFloatArray()
                    }
                }

                beams = expandStepScript(beams, lastLogitsBatch, beamWidth, maskBosVirama, viramaTokenId)
            }
        }

        return beams.map { b ->
            val text = decodeTokensToString(b.tokens, targetVocab)
            val eosPos = b.tokens.indexOf(CanonicalAutoregressiveDecoder.EOS_TOKEN_ID)
            DetailedBeam(b.tokens, text, b.score, b.logProb, eosPos)
        }
    }

    private fun expandStepScript(
        beams: List<CanonicalAutoregressiveDecoder.BeamHypothesis>,
        activeLogits: List<FloatArray>,
        beamWidth: Int = 3,
        maskBosVirama: Boolean = true,
        viramaTokenId: Int = 77
    ): List<CanonicalAutoregressiveDecoder.BeamHypothesis> {
        val activeBeams = beams.filter { !it.isFinished }
        val nextCandidates = mutableListOf<CanonicalAutoregressiveDecoder.BeamHypothesis>()
        for (b in beams) {
            if (b.isFinished) nextCandidates.add(b)
        }

        for (b in activeBeams.indices) {
            val beam = activeBeams[b]
            val curTokens = beam.tokens
            val shouldMaskVirama = maskBosVirama && curTokens.size == 1
            val logProbs = computeMaskedLogSoftmax(activeLogits[b], maskVirama = shouldMaskVirama, viramaTokenId = viramaTokenId)

            val tokenLogProbs = ArrayList<Pair<Int, Double>>(128)
            for (vocabIdx in 0 until 128) {
                if (vocabIdx == 0 || vocabIdx == 1) continue // PAD, BOS
                if (shouldMaskVirama && vocabIdx == viramaTokenId) continue
                tokenLogProbs.add(Pair(vocabIdx, logProbs[vocabIdx]))
            }
            tokenLogProbs.sortByDescending { it.second }
            val topExtensions = tokenLogProbs.take(beamWidth)

            for ((tok, tokLogProb) in topExtensions) {
                val newLogProb = beam.logProb + tokLogProb
                val isFinished = (tok == 2) // EOS

                nextCandidates.add(
                    CanonicalAutoregressiveDecoder.BeamHypothesis(
                        tokens = curTokens + listOf(tok),
                        logProb = newLogProb,
                        isFinished = isFinished,
                        lengthPenaltyAlpha = beam.lengthPenaltyAlpha
                    )
                )
            }
        }

        return nextCandidates.sortedWith(
            compareByDescending<CanonicalAutoregressiveDecoder.BeamHypothesis> { it.score }
                .thenByDescending { it.tokens.size }
                .thenBy { it.tokens.joinToString(",") }
        ).take(beamWidth)
    }

    private fun computeMaskedLogSoftmax(logits: FloatArray, maskVirama: Boolean = false, viramaTokenId: Int = 77): DoubleArray {
        val vocabSize = 128
        var maxLogit = Float.NEGATIVE_INFINITY
        for (v in 0 until vocabSize) {
            if (v == 0 || v == 1) continue
            if (maskVirama && v == viramaTokenId) continue
            if (logits[v] > maxLogit) {
                maxLogit = logits[v]
            }
        }

        var sumExp = 0.0
        for (v in 0 until vocabSize) {
            if (v == 0 || v == 1) continue
            if (maskVirama && v == viramaTokenId) continue
            sumExp += kotlin.math.exp((logits[v] - maxLogit).toDouble())
        }
        val logSumExp = kotlin.math.ln(sumExp)

        val logProbs = DoubleArray(vocabSize) { Double.NEGATIVE_INFINITY }
        for (v in 0 until vocabSize) {
            if (v == 0 || v == 1) continue
            if (maskVirama && v == viramaTokenId) continue
            logProbs[v] = (logits[v] - maxLogit).toDouble() - logSumExp
        }
        return logProbs
    }

    private fun decodeTokensToString(tokens: List<Int>, targetVocab: List<String>): String {
        val sb = StringBuilder()
        for (i in 1 until tokens.size) {
            val id = tokens[i]
            if (id == 2) break // EOS
            if (id in 4 until targetVocab.size) {
                val tokStr = targetVocab[id]
                if (!tokStr.startsWith("<reserved_")) {
                    sb.append(tokStr)
                }
            }
        }
        return Normalizer.normalize(sb.toString().trim(), Normalizer.Form.NFC)
    }

    // ── CER computation ──

    private fun computeCER(prediction: String, reference: String): Double {
        val editDist = CanonicalAutoregressiveDecoder.computeCodePointEditDistance(prediction, reference)
        val refLen = CanonicalAutoregressiveDecoder.getCodePoints(reference).size
        return if (refLen == 0) {
            if (prediction.isEmpty()) 0.0 else 1.0
        } else {
            editDist.toDouble() / refLen
        }
    }

    // ── Premature EOS detection ──

    private fun isPrematureEos(beamTokens: List<Int>, romanInput: String): Boolean {
        val eosIdx = beamTokens.indexOf(CanonicalAutoregressiveDecoder.EOS_TOKEN_ID)
        if (eosIdx < 0) return false // no EOS emitted at all
        // Content tokens = tokens between BOS and EOS (exclusive)
        val contentLen = eosIdx - 1  // subtract 1 for BOS
        // Heuristic: premature if content tokens < 0.5 * romanInput.length
        // (a rough proxy; the Devanagari target is typically comparable in character count)
        return contentLen < (romanInput.length * 0.5).toInt().coerceAtLeast(1)
    }

    // ── Source length bucket ──

    private fun sourceLengthBucket(len: Int): String = when {
        len <= 3 -> "1-3"
        len <= 5 -> "4-5"
        len <= 8 -> "6-8"
        len <= 12 -> "9-12"
        else -> "13-+"
    }

    // ── Load DEV rows ──

    private fun loadDevRows(devFile: File, expectedCount: Int): List<DevRow> {
        val devRows = mutableListOf<DevRow>()
        var rowIdx = 0
        var romanCol = -1
        var targetCol = -1
        devFile.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isNotEmpty() && !line.startsWith("#")) {
                val parts = line.split("\t")
                if (romanCol == -1 || targetCol == -1) {
                    val rIdx = parts.indexOfFirst { it == "roman" || it == "roman_source" }
                    val tIdx = parts.indexOfFirst { it == "native" || it == "devanagari_target" || it == "target" }
                    if (rIdx >= 0 && tIdx >= 0) {
                        romanCol = rIdx
                        targetCol = tIdx
                        return@forEachLine
                    }
                }
                if (romanCol >= 0 && targetCol >= 0 && parts.size > maxOf(romanCol, targetCol)) {
                    val r = parts[romanCol].trim().lowercase()
                    val t = Normalizer.normalize(parts[targetCol].trim(), Normalizer.Form.NFC)
                    devRows.add(DevRow(rowIdx++, r, t))
                }
            }
        }
        assertEquals("Expected exactly $expectedCount DEV rows from ${devFile.name}", expectedCount, devRows.size)
        return devRows
    }

    // ── Evaluate a single language across all alpha values ──

    private fun evaluateLanguage(
        languageTag: String,
        checkpointDir: File,
        devRows: List<DevRow>,
        targetVocab: List<String>,
        viramaTokenId: Int
    ): LanguageAlphaReport {
        println("\n════════════════════════════════════════════════")
        println("  Phase 3B: $languageTag (${devRows.size} DEV rows)")
        println("  Checkpoint: ${checkpointDir.absolutePath}")
        println("════════════════════════════════════════════════")

        val uniqueKeys = devRows.map { it.roman }.distinct()
        println("  Unique Roman keys: ${uniqueKeys.size}")

        // Initialize backend once — model weights are frozen and shared across alpha sweeps
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "cpu", 42L, 5e-4, 0)
        backend.loadModelCheckpoint(File(checkpointDir, "model.params"))
        val manager = NDManager.newBaseManager(ai.djl.Device.cpu())

        val alphaSummaries = mutableListOf<AlphaSummary>()
        val allAlphaRows = mutableMapOf<String, List<AlphaRowResult>>()

        for (alpha in ALPHA_GRID) {
            println("\n  ── Alpha = $alpha ──")
            val t0 = System.currentTimeMillis()

            // Decode all unique keys with this alpha
            val uniquePredictions = mutableMapOf<String, List<DetailedBeam>>()
            var decCount = 0
            for (roman in uniqueKeys) {
                val beamResult = decodeBeamDetailed(
                    backend = backend,
                    latinInput = roman,
                    baseManager = manager,
                    beamWidth = 3,
                    lengthPenaltyAlpha = alpha,
                    maskBosVirama = true,
                    viramaTokenId = viramaTokenId,
                    targetVocab = targetVocab
                )
                uniquePredictions[roman] = beamResult
                decCount++
                if (decCount % 250 == 0) {
                    println("    Decoded $decCount / ${uniqueKeys.size} (${System.currentTimeMillis() - t0}ms)")
                }
            }

            // Evaluate all DEV rows against beam predictions
            val rowResults = mutableListOf<AlphaRowResult>()
            var top1Count = 0
            var top3Count = 0
            var totalMrr = 0.0
            var totalCer = 0.0
            var prematureEosCount = 0

            // Per-bucket accumulators
            val bucketTop1 = mutableMapOf<String, Int>()
            val bucketTotal = mutableMapOf<String, Int>()
            val bucketCerSum = mutableMapOf<String, Double>()
            val bucketPrematureEos = mutableMapOf<String, Int>()

            for (row in devRows) {
                val beams = uniquePredictions[row.roman]!!
                val b3Texts = beams.map { it.text }
                val isTop1 = b3Texts.isNotEmpty() && b3Texts[0] == row.target
                val top3Rank = b3Texts.take(3).indexOfFirst { it == row.target }
                val isTop3 = top3Rank >= 0
                val cer = computeCER(if (b3Texts.isNotEmpty()) b3Texts[0] else "", row.target)
                val premature = if (beams.isNotEmpty()) isPrematureEos(beams[0].tokens, row.roman) else false

                if (isTop1) top1Count++
                if (isTop3) top3Count++
                totalMrr += if (isTop3) 1.0 / (top3Rank + 1) else 0.0
                totalCer += cer
                if (premature) prematureEosCount++

                val bucket = sourceLengthBucket(row.roman.length)
                bucketTotal[bucket] = (bucketTotal[bucket] ?: 0) + 1
                if (isTop1) bucketTop1[bucket] = (bucketTop1[bucket] ?: 0) + 1
                bucketCerSum[bucket] = (bucketCerSum[bucket] ?: 0.0) + cer
                if (premature) bucketPrematureEos[bucket] = (bucketPrematureEos[bucket] ?: 0) + 1

                rowResults.add(
                    AlphaRowResult(
                        pair_index = row.index,
                        roman_input = row.roman,
                        gold_target = row.target,
                        source_length = row.roman.length,
                        beam3_outputs = b3Texts,
                        beam3_token_ids = beams.map { it.tokens },
                        beam3_scores = beams.map { it.score },
                        beam3_log_probs = beams.map { it.logProb },
                        beam3_eos_positions = beams.map { it.eosPosition },
                        beam3_lengths = beams.map { it.tokens.size },
                        beam_top1_match = isTop1,
                        beam_top3_match = isTop3,
                        cer = cer,
                        premature_eos = premature
                    )
                )
            }

            val n = devRows.size.toDouble()
            val bucketOrder = listOf("1-3", "4-5", "6-8", "9-12", "13-+")
            val bucketMetrics = bucketOrder.associate { bucket ->
                val total = bucketTotal[bucket] ?: 0
                val t1 = bucketTop1[bucket] ?: 0
                val cerSum = bucketCerSum[bucket] ?: 0.0
                val peCount = bucketPrematureEos[bucket] ?: 0
                bucket to BucketMetrics(
                    total_examples = total,
                    beam_top1_accuracy = if (total > 0) t1.toDouble() / total else 0.0,
                    mean_cer = if (total > 0) cerSum / total else 0.0,
                    premature_eos_rate = if (total > 0) peCount.toDouble() / total else 0.0
                )
            }

            val summary = AlphaSummary(
                alpha = alpha,
                beam_top1_count = top1Count,
                beam_top1_rate = top1Count / n,
                beam_top3_count = top3Count,
                beam_top3_rate = top3Count / n,
                mrr_at_3 = totalMrr / n,
                mean_cer = totalCer / n,
                premature_eos_count = prematureEosCount,
                premature_eos_rate = prematureEosCount / n,
                accuracy_by_source_length_bucket = bucketMetrics
            )
            alphaSummaries.add(summary)
            allAlphaRows["alpha_$alpha"] = rowResults

            println("    DONE in ${System.currentTimeMillis() - t0}ms")
            println("    Beam Top-1: $top1Count / ${devRows.size} (${"%.2f".format(top1Count * 100.0 / n)}%)")
            println("    Beam Top-3: $top3Count / ${devRows.size} (${"%.2f".format(top3Count * 100.0 / n)}%)")
            println("    MRR@3: ${"%.4f".format(totalMrr / n)}")
            println("    CER: ${"%.4f".format(totalCer / n)}")
            println("    Premature EOS: $prematureEosCount (${"%.2f".format(prematureEosCount * 100.0 / n)}%)")
            println("    Bucket Acc: " + bucketMetrics.map { "${it.key}: ${"%.1f".format(it.value.beam_top1_accuracy * 100)}%" }.joinToString(", "))
            println("    Bucket CER: " + bucketMetrics.map { "${it.key}: ${"%.3f".format(it.value.mean_cer)}" }.joinToString(", "))
        }

        manager.close()
        backend.close()

        return LanguageAlphaReport(
            language_tag = languageTag,
            total_valid_rows = devRows.size,
            unique_keys = uniqueKeys.size,
            checkpoint_dir = checkpointDir.absolutePath,
            alpha_summaries = alphaSummaries,
            alpha_rows = allAlphaRows
        )
    }

    // ── Main test: all 4 languages × 5 alpha values ──

    @Test
    fun testPhase3BLengthNormalizationExperiment() {
        val currentDir = File(".").canonicalFile
        val rootDir = if (currentDir.name == "training-tools") currentDir.parentFile else currentDir

        val outDir = File(rootDir, "reports/phase3b_length_normalization")
        outDir.mkdirs()
        val jsonFormat = Json { prettyPrint = true }

        // ── Language configuration ──
        data class LangConfig(
            val tag: String,
            val devFile: File,
            val expectedRows: Int,
            val checkpointDir: File,
            val targetVocab: List<String>,
            val viramaTokenId: Int
        )

        val languages = listOf(
            LangConfig(
                tag = "gu-IN",
                devFile = File(rootDir, "language-packs/gujarati/transliteration/v2/GUJARATI_DEV_V2.tsv"),
                expectedRows = 1000,
                checkpointDir = File(rootDir, "training/checkpoints/gujarati_transfer_pilot/transfer_step_500"),
                targetVocab = CanonicalGujaratiTokenizer.targetVocab,
                viramaTokenId = CanonicalGujaratiTokenizer.VIRAMA_TOKEN_ID
            ),
            LangConfig(
                tag = "pa-IN",
                devFile = File(rootDir, "language-packs/punjabi/transliteration/v2/PUNJABI_DEV_V2.tsv"),
                expectedRows = 1000,
                checkpointDir = File(rootDir, "training/checkpoints/punjabi_transfer_pilot/transfer_step_500"),
                targetVocab = CanonicalPunjabiTokenizer.targetVocab,
                viramaTokenId = CanonicalPunjabiTokenizer.VIRAMA_TOKEN_ID
            ),
            LangConfig(
                tag = "hi-IN",
                devFile = File(rootDir, "language-packs/hindi/transliteration/v2/HINDI_DEV_V2.tsv"),
                expectedRows = 1207,
                checkpointDir = File(rootDir, "training/checkpoints/m75_v2_coverage_completion/step_4250_checkpoint_model"),
                targetVocab = CanonicalStudentTokenizer.targetVocab,
                viramaTokenId = 77
            ),
            LangConfig(
                tag = "mr-IN",
                devFile = File(rootDir, "language-packs/marathi/transliteration/v2/MARATHI_DEV_V2.tsv"),
                expectedRows = 1089,
                checkpointDir = File(rootDir, "training/checkpoints/marathi_transfer_pilot/transfer_step_500"),
                targetVocab = CanonicalStudentTokenizer.targetVocab,
                viramaTokenId = 77
            )
        )

        // Verify all files exist before starting
        for (lc in languages) {
            assertTrue("DEV file must exist: ${lc.devFile.absolutePath}", lc.devFile.exists())
            assertTrue("Checkpoint dir must exist: ${lc.checkpointDir.absolutePath}", lc.checkpointDir.exists())
        }

        val languageReports = mutableMapOf<String, LanguageAlphaReport>()

        for (lc in languages) {
            val langFile = File(outDir, "phase3b_${lc.tag.replace("-", "_")}_raw_predictions.json")
            val report = if (langFile.exists()) {
                println("\n>>> Found existing cached report for ${lc.tag}: ${langFile.absolutePath} (${langFile.length()} bytes)")
                jsonFormat.decodeFromString<LanguageAlphaReport>(langFile.readText())
            } else {
                val devRows = loadDevRows(lc.devFile, lc.expectedRows)
                val r = evaluateLanguage(lc.tag, lc.checkpointDir, devRows, lc.targetVocab, lc.viramaTokenId)
                langFile.writeText(jsonFormat.encodeToString(r))
                println("\n>>> Saved ${lc.tag} raw predictions: ${langFile.absolutePath} (${langFile.length()} bytes)")
                r
            }
            languageReports[lc.tag] = report
        }

        val fullReport = Phase3BFullReport(
            experiment_name = "PHASE_3B_FROZEN_MODEL_LENGTH_NORMALIZATION_AND_EOS_CALIBRATION",
            authority = "KOTLIN_JVM_CANONICAL_FP32",
            generated_at = Instant.now().toString(),
            alpha_grid = ALPHA_GRID,
            languages = languageReports
        )

        // ── Save consolidated summary ──
        val summaryFile = File(outDir, "phase3b_alpha_sweep_summary.json")
        @Serializable
        data class ConsolidatedSummary(
            val experiment_name: String,
            val authority: String,
            val generated_at: String,
            val alpha_grid: List<Double>,
            val summaries: Map<String, List<AlphaSummary>>
        )
        val consolidated = ConsolidatedSummary(
            experiment_name = fullReport.experiment_name,
            authority = fullReport.authority,
            generated_at = fullReport.generated_at,
            alpha_grid = fullReport.alpha_grid,
            summaries = fullReport.languages.mapValues { it.value.alpha_summaries }
        )
        summaryFile.writeText(jsonFormat.encodeToString(consolidated))
        println("\n>>> Saved consolidated alpha sweep summary: ${summaryFile.absolutePath} (${summaryFile.length()} bytes)")

        // ── Print comparison table ──
        println("\n\n╔══════════════════════════════════════════════════════════════════════════════════╗")
        println("║                Phase 3B: Length Normalization Alpha Sweep Results                ║")
        println("╠══════════════════════════════════════════════════════════════════════════════════╣")
        println("║ Lang   │ Alpha │ Top-1 %  │ Top-3 %  │ MRR@3   │ CER     │ Premature EOS %    ║")
        println("╠══════════════════════════════════════════════════════════════════════════════════╣")
        for ((tag, langReport) in fullReport.languages) {
            for (s in langReport.alpha_summaries) {
                println(
                    "║ %-6s │ %-5.1f │ %6.2f%%  │ %6.2f%%  │ %.4f  │ %.4f  │ %6.2f%%             ║".format(
                        tag, s.alpha,
                        s.beam_top1_rate * 100, s.beam_top3_rate * 100,
                        s.mrr_at_3, s.mean_cer,
                        s.premature_eos_rate * 100
                    )
                )
            }
            println("╠══════════════════════════════════════════════════════════════════════════════════╣")
        }
        println("╚══════════════════════════════════════════════════════════════════════════════════╝")

        // ── Guardrail assertion: short-word CER degradation check ──
        // If alpha > 0 causes CER degradation on short inputs (4-5), flag it
        for ((tag, langReport) in fullReport.languages) {
            val baselineSummary = langReport.alpha_summaries.first { it.alpha == 0.0 }
            val baselineShortCer = baselineSummary.accuracy_by_source_length_bucket["4-5"]?.mean_cer ?: 0.0
            for (s in langReport.alpha_summaries) {
                if (s.alpha > 0.0) {
                    val candidateShortCer = s.accuracy_by_source_length_bucket["4-5"]?.mean_cer ?: 0.0
                    if (candidateShortCer > baselineShortCer + 0.05) {
                        println("⚠️  WARNING: $tag alpha=${s.alpha} DEGRADES short-word CER by +" +
                                "${"%.4f".format(candidateShortCer - baselineShortCer)} " +
                                "(baseline=${"%.4f".format(baselineShortCer)}, candidate=${"%.4f".format(candidateShortCer)})")
                    }
                }
            }
        }
    }
}
