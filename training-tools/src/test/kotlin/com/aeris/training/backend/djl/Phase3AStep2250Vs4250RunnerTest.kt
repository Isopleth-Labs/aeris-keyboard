package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.tools.storage.CanonicalStudentTokenizer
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
 * Phase 3A: Authoritative Hindi Step 2250 vs Step 4250 Apples-to-Apples Quality Runner.
 *
 * Directive I:
 * Re-evaluate both checkpoints on the same current 1207 valid Hindi DEV rows.
 * Do not directly compare new 1207-row metrics to legacy header-contaminated 1208-row metrics.
 * Produce current apples-to-apples:
 * Greedy Top-1, Beam Top-1, Top-3, MRR@3, CER, ranking-recoverable fraction,
 * generation-failure fraction, EOS diagnostics, taxonomy distributions.
 */
class Phase3AStep2250Vs4250RunnerTest {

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

    data class CheckpointDecodeResult(
        val greedyTokens: List<Int>,
        val greedyText: String,
        val greedyEosPos: Int,
        val beam3: List<DetailedBeam>
    )

    data class TeacherForcedResult(
        val nextTokenAccuracy: Double,
        val meanNll: Double,
        val firstErrorStep: Int,
        val firstAutoregressiveDivergenceStep: Int
    )

    @Serializable
    data class RowRecord(
        val pair_index: Int,
        val roman_input: String,
        val gold_target: String,
        val greedy_output: String,
        val greedy_token_ids: List<Int>,
        val greedy_eos_position: Int,
        val beam3_outputs: List<String>,
        val beam3_token_ids: List<List<Int>>,
        val beam3_scores: List<Double>,
        val beam3_eos_positions: List<Int>,
        val teacher_forced_next_token_accuracy: Double,
        val teacher_forced_mean_nll: Double,
        val first_teacher_forced_error_step: Int,
        val first_autoregressive_divergence_step: Int
    )

    @Serializable
    data class CheckpointReport(
        val checkpoint_name: String,
        val checkpoint_dir: String,
        val top1_count: Int,
        val top3_count: Int,
        val rows: List<RowRecord>
    )

    @Serializable
    data class StepComparisonReport(
        val authority: String,
        val generated_at: String,
        val total_valid_rows: Int,
        val unique_keys: Int,
        val step_2250: CheckpointReport,
        val step_4250: CheckpointReport
    )

    private fun decodeBeamDetailed(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        beamWidth: Int = 3,
        lengthPenaltyAlpha: Double = 0.0,
        maskBosVirama: Boolean = true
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

        val maxDecodeLen = minOf(CanonicalAutoregressiveDecoder.MAX_DECODE_LEN, latinInput.length + 6)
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

                beams = CanonicalAutoregressiveDecoder.expandStep(beams, lastLogitsBatch, beamWidth, maskBosVirama)
            }
        }

        return beams.map { b ->
            val text = CanonicalAutoregressiveDecoder.decodeTokensToString(b.tokens)
            val eosPos = b.tokens.indexOf(CanonicalAutoregressiveDecoder.EOS_TOKEN_ID)
            DetailedBeam(b.tokens, text, b.score, b.logProb, eosPos)
        }
    }

    private fun evaluateTeacherForced(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        goldTarget: String,
        baseManager: NDManager,
        greedyTokens: List<Int>
    ): TeacherForcedResult {
        val srcEncoded = CanonicalStudentTokenizer.encodeSource(latinInput, maxLen = 64)
        val tgtEncoded = CanonicalStudentTokenizer.encodeTarget(goldTarget, maxLen = 64)

        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()
        val tgtIdsArr = tgtEncoded.tokenIds.toIntArray()
        val tgtLen = tgtEncoded.length

        if (tgtLen <= 1) {
            return TeacherForcedResult(0.0, 0.0, -1, -1)
        }

        val prefixLen = tgtLen - 1
        val tgtPrefix = IntArray(prefixLen) { tgtIdsArr[it] }

        var correctCount = 0
        var totalNll = 0.0
        var firstErrorStep = -1

        baseManager.newSubManager().use { sub ->
            val srcND = sub.create(srcIdsArr, Shape(1L, 64L))
            val srcMaskND = sub.create(srcMaskArr, Shape(1L, 64L))
            val tgtND = sub.create(tgtPrefix, Shape(1L, prefixLen.toLong()))
            val tgtMaskND = sub.create(BooleanArray(prefixLen) { false }, Shape(1L, prefixLen.toLong()))

            val output = backend.evaluateRaw(NDList(srcND, tgtND, srcMaskND, tgtMaskND))
            val logitsND = output.head()

            for (step in 0 until prefixLen) {
                val stepLogits = logitsND.get(0L, step.toLong()).toFloatArray()
                val logProbs = CanonicalAutoregressiveDecoder.computeMaskedLogSoftmax(
                    stepLogits, maskVirama = (step == 0)
                )

                var bestTok = CanonicalAutoregressiveDecoder.EOS_TOKEN_ID
                var bestLogit = Float.NEGATIVE_INFINITY
                for (v in 0 until 128) {
                    if (v == CanonicalAutoregressiveDecoder.PAD_TOKEN_ID || v == CanonicalAutoregressiveDecoder.BOS_TOKEN_ID) continue
                    if (step == 0 && v == CanonicalAutoregressiveDecoder.VIRAMA_TOKEN_ID) continue
                    if (stepLogits[v] > bestLogit) {
                        bestLogit = stepLogits[v]
                        bestTok = v
                    }
                }

                val goldNext = tgtIdsArr[step + 1]
                if (bestTok == goldNext) {
                    correctCount++
                } else if (firstErrorStep == -1) {
                    firstErrorStep = step + 1
                }

                val goldLp = if (goldNext in 0 until 128) logProbs[goldNext] else -20.0
                totalNll += -goldLp
            }
        }

        var firstDivergenceStep = -1
        val maxComp = maxOf(greedyTokens.size, tgtLen)
        for (i in 1 until maxComp) {
            val gTok = if (i < greedyTokens.size) greedyTokens[i] else -1
            val targetTok = if (i < tgtLen) tgtIdsArr[i] else -1
            if (gTok != targetTok) {
                firstDivergenceStep = i
                break
            }
        }

        val acc = correctCount.toDouble() / prefixLen
        val meanNll = totalNll / prefixLen
        return TeacherForcedResult(acc, meanNll, firstErrorStep, firstDivergenceStep)
    }

    private fun evaluateCheckpointOnDev(
        checkpointName: String,
        checkpointDir: File,
        devRows: List<DevRow>,
        uniqueKeys: List<String>
    ): CheckpointReport {
        println("Evaluating $checkpointName from ${checkpointDir.absolutePath}...")
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "cpu", 42L, 5e-4, 0)
        backend.loadModelCheckpoint(File(checkpointDir, "model.params"))

        val manager = NDManager.newBaseManager(ai.djl.Device.cpu())
        val uniquePredictions = mutableMapOf<String, CheckpointDecodeResult>()

        val t0 = System.currentTimeMillis()
        var decCount = 0
        for (roman in uniqueKeys) {
            val greedyTokens = CanonicalAutoregressiveDecoder.decodeGreedyTokens(
                backend = backend,
                latinInput = roman,
                baseManager = manager,
                maskBosVirama = true
            )
            val greedyText = CanonicalAutoregressiveDecoder.decodeTokensToString(greedyTokens)
            val greedyEosPos = greedyTokens.indexOf(CanonicalAutoregressiveDecoder.EOS_TOKEN_ID)

            val beamResult = decodeBeamDetailed(
                backend = backend,
                latinInput = roman,
                baseManager = manager,
                beamWidth = 3,
                lengthPenaltyAlpha = 0.0,
                maskBosVirama = true
            )

            uniquePredictions[roman] = CheckpointDecodeResult(greedyTokens, greedyText, greedyEosPos, beamResult)
            decCount++
            if (decCount % 250 == 0) {
                println("  [$checkpointName] Decoded $decCount / ${uniqueKeys.size} unique keys (${System.currentTimeMillis() - t0}ms)...")
            }
        }

        val rowRecords = mutableListOf<RowRecord>()
        var top1Matches = 0
        var top3Matches = 0

        for (row in devRows) {
            val pred = uniquePredictions[row.roman]!!
            val tf = evaluateTeacherForced(backend, row.roman, row.target, manager, pred.greedyTokens)

            if (pred.beam3.isNotEmpty() && pred.beam3[0].text == row.target) top1Matches++
            if (pred.beam3.take(3).any { it.text == row.target }) top3Matches++

            val b3Strs = pred.beam3.map { it.text }
            val b3Tokens = pred.beam3.map { it.tokens }
            val b3Scores = pred.beam3.map { it.score }
            val b3Eos = pred.beam3.map { it.eosPosition }

            rowRecords.add(
                RowRecord(
                    pair_index = row.index,
                    roman_input = row.roman,
                    gold_target = row.target,
                    greedy_output = pred.greedyText,
                    greedy_token_ids = pred.greedyTokens,
                    greedy_eos_position = pred.greedyEosPos,
                    beam3_outputs = b3Strs,
                    beam3_token_ids = b3Tokens,
                    beam3_scores = b3Scores,
                    beam3_eos_positions = b3Eos,
                    teacher_forced_next_token_accuracy = tf.nextTokenAccuracy,
                    teacher_forced_mean_nll = tf.meanNll,
                    first_teacher_forced_error_step = tf.firstErrorStep,
                    first_autoregressive_divergence_step = tf.firstAutoregressiveDivergenceStep
                )
            )
        }

        println("  [$checkpointName] Finished: Top-1 = $top1Matches / ${devRows.size} (${"%.2f".format(top1Matches * 100.0 / devRows.size)}%), Top-3 = $top3Matches / ${devRows.size} (${"%.2f".format(top3Matches * 100.0 / devRows.size)}%)")

        manager.close()
        backend.close()

        return CheckpointReport(
            checkpoint_name = checkpointName,
            checkpoint_dir = checkpointDir.absolutePath,
            top1_count = top1Matches,
            top3_count = top3Matches,
            rows = rowRecords
        )
    }

    @Test
    fun testStep2250Vs4250ApplesToApplesEvaluation() {
        val currentDir = File(".").canonicalFile
        val rootDir = if (currentDir.name == "training-tools") currentDir.parentFile else currentDir
        val devFile = File(rootDir, "language-packs/hindi/transliteration/v2/HINDI_DEV_V2.tsv")
        assertTrue("Dev file must exist: ${devFile.absolutePath}", devFile.exists())

        val devRows = mutableListOf<DevRow>()
        var rowIdx = 0
        devFile.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isNotEmpty() && !line.startsWith("#")) {
                val parts = line.split("\t")
                if (parts[0] != "roman_source" && parts.size >= 2) {
                    val r = parts[0].trim().lowercase()
                    val t = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                    devRows.add(DevRow(rowIdx++, r, t))
                }
            }
        }
        assertEquals("Exact 1207 Hindi DEV rows required", 1207, devRows.size)
        val uniqueKeys = devRows.map { it.roman }.distinct()

        val cp2250Dir = File(rootDir, "training/checkpoints/m75_v2_continuation/step_2250_checkpoint_model")
        val cp4250Dir = File(rootDir, "training/checkpoints/m75_v2_coverage_completion/step_4250_checkpoint_model")
        assertTrue("Step 2250 checkpoint must exist: ${cp2250Dir.absolutePath}", cp2250Dir.exists())
        assertTrue("Step 4250 checkpoint must exist: ${cp4250Dir.absolutePath}", cp4250Dir.exists())

        val res2250 = evaluateCheckpointOnDev("STEP_2250", cp2250Dir, devRows, uniqueKeys)
        val res4250 = evaluateCheckpointOnDev("STEP_4250", cp4250Dir, devRows, uniqueKeys)

        val report = StepComparisonReport(
            authority = "KOTLIN_JVM_DJL_PYTORCH",
            generated_at = Instant.now().toString(),
            total_valid_rows = devRows.size,
            unique_keys = uniqueKeys.size,
            step_2250 = res2250,
            step_4250 = res4250
        )

        val outDir = File(rootDir, "reports/phase3a_quality_diagnosis")
        outDir.mkdirs()
        val outFile = File(outDir, "hindi_2250_vs_4250_raw_predictions.json")
        val jsonFormat = Json { prettyPrint = true }
        outFile.writeText(jsonFormat.encodeToString(report))
        println("\n>>> Saved apples-to-apples Hindi 2250 vs 4250 predictions to: ${outFile.absolutePath} (${outFile.length()} bytes)")
    }
}
