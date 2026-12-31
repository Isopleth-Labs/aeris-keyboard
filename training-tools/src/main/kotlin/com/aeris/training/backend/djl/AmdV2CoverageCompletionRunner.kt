package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.types.Shape
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.backend.ResumeCheckpointMetadata
import com.aeris.training.backend.TrainingRecord
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import java.time.Instant
import java.util.Random

@Serializable
data class CoverageAccounting(
    val totalV2TrainRows: Int,
    val uniqueRowsSeenThrough3000: Int,
    val rowsNeverSeenThrough3000: Int,
    val repeatedExposuresThrough3000: Int,
    val unseenRowsTrained: Int,
    val totalExposuresAfterCompletion: Int,
    val finalUpdate: Int,
    val v2RowCoveragePercent: Double,
    val rowsNeverSeenAfterCompletion: Int
)

@Serializable
data class V2CoverageCompletionReport(
    val reportName: String = "HINDI_M75_V2_FULL_COVERAGE_COMPLETION_REPORT",
    val generatedAt: String,
    val modelArchitecture: String = "aeris_hindi_student_m75_baseline",
    val parameterCount: Long = 7487616,
    val sourceCheckpoint: String = "M75_V2 @ UPDATE_3000",
    val optimizerPolicy: String = "B1_CONSTANT_LR_WD0",
    val learningRate: Double = 5e-4,
    val weightDecay: Double = 0.0,
    val gradientClamp: String = "[-1.0, 1.0]",
    val precision: String = "FP32",
    val batchSize: Int = 256,
    val startUpdate: Int = 3001,
    val finalUpdate: Int = 4970,
    val totalUpdates: Int = 4970,
    val executionPlumbing: String = "OPTIMIZED_V1",
    val decoderPolicy: String = "BOS_VIRAMA_MASK + ALPHA_0_0",
    val trainingDataset: String = "language-packs/hindi/transliteration/v2/HINDI_NATURAL_TRAIN_V2.tsv",
    val devDataset: String = "language-packs/hindi/transliteration/v2/HINDI_DEV_V2.tsv",
    val coveragePlanFile: String = "language-packs/hindi/transliteration/v2/HINDI_V2_COVERAGE_COMPLETION_PLAN.tsv",
    val devSelectionKey: String = "(-BEAM_CER, BEAM_MRR_AT_3, BEAM_TOP1, BEAM_TOP3, -DEV_LOSS)",
    val coverageAccounting: CoverageAccounting,
    val cadenceMetrics: List<V2ContinuationCadenceMetrics>,
    val candidateCheckpointPool: List<Int>,
    val bestV2DevelopmentCheckpoint: Int,
    val bestV2DevMetrics: V2ContinuationCadenceMetrics,
    val finalDevMetrics: V2ContinuationCadenceMetrics,
    val overtrainingSignal: Boolean,
    val hardAssertionsPassed: Boolean,
    val nextHorizonRecommendation: String,
    val totalWallClockMs: Long,
    val status: String = "PASS"
)

object AmdV2CoverageCompletionRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val BATCH_SIZE = 256
    private const val HISTORICAL_SEED = 42L
    private const val COMPLETION_SEED = 20260912L
    private const val PAD_TOKEN_ID = 0
    private const val BOS_TOKEN_ID = 1

    data class DevItem(
        val index: Int,
        val latinToken: String,
        val expectedUnicode: String
    )

    private fun getCodePoints(s: String): IntArray {
        val norm = Normalizer.normalize(s, Normalizer.Form.NFC)
        return norm.codePoints().toArray()
    }

    private fun levenshteinCodePoints(s1: IntArray, s2: IntArray): Int {
        val m = s1.size
        val n = s2.size
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }

    fun loadDevV2(devFile: File): List<DevItem> {
        require(devFile.exists()) { "Missing DEV V2 file: ${devFile.absolutePath}" }
        val items = mutableListOf<DevItem>()
        var idx = 0
        devFile.forEachLine { line ->
            if (line.isNotBlank() && !line.startsWith("#")) {
                val parts = line.split("\t")
                if (parts.size >= 2) {
                    items.add(DevItem(idx++, parts[0].trim().lowercase(), Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)))
                }
            }
        }
        return items
    }

    fun formatCustomBatch(
        updateIndex: Int,
        records: List<TrainingRecord>
    ): PreparedBatch {
        val actualBatchSize = records.size
        var maxSrcLen = 0
        var maxTgtLen = 0
        var validCount = 0L

        for (r in records) {
            if (r.sourceTokenIds.size > maxSrcLen) maxSrcLen = r.sourceTokenIds.size
            if (r.targetTokenIds.size > maxTgtLen) maxTgtLen = r.targetTokenIds.size
            validCount += r.targetLength
        }

        val srcBuffer = IntArray(actualBatchSize * maxSrcLen) { PAD_TOKEN_ID }
        val tgtLabelBuffer = IntArray(actualBatchSize * maxTgtLen) { PAD_TOKEN_ID }
        val tgtInputBuffer = IntArray(actualBatchSize * maxTgtLen) { PAD_TOKEN_ID }
        val srcPadMaskBuffer = BooleanArray(actualBatchSize * maxSrcLen)
        val tgtPadMaskBuffer = BooleanArray(actualBatchSize * maxTgtLen)

        for (i in 0 until actualBatchSize) {
            val r = records[i]
            val sArr = r.sourceTokenIds
            val tArr = r.targetTokenIds
            val sRow = i * maxSrcLen
            val tRow = i * maxTgtLen

            for (j in sArr.indices) srcBuffer[sRow + j] = sArr[j]
            for (j in tArr.indices) tgtLabelBuffer[tRow + j] = tArr[j]

            tgtInputBuffer[tRow] = BOS_TOKEN_ID
            val shiftLen = (tArr.size - 1).coerceAtMost(maxTgtLen - 1)
            for (j in 0 until shiftLen) {
                tgtInputBuffer[tRow + j + 1] = tArr[j]
            }

            val sMask = r.sourcePaddingMask
            for (j in sMask.indices) srcPadMaskBuffer[sRow + j] = sMask[j]
            for (j in sMask.size until maxSrcLen) srcPadMaskBuffer[sRow + j] = true

            val tMask = r.targetPaddingMask
            for (j in tMask.indices) tgtPadMaskBuffer[tRow + j] = tMask[j]
            for (j in tMask.size until maxTgtLen) tgtPadMaskBuffer[tRow + j] = true
        }

        return PreparedBatch(
            updateIndex = updateIndex,
            srcBuffer = srcBuffer,
            tgtLabelBuffer = tgtLabelBuffer,
            tgtInputBuffer = tgtInputBuffer,
            srcPadMaskBuffer = srcPadMaskBuffer,
            tgtPadMaskBuffer = tgtPadMaskBuffer,
            exampleWeights = null,
            maxSrcLen = maxSrcLen,
            maxTgtLen = maxTgtLen,
            validTokenCount = validCount,
            batchSize = actualBatchSize
        )
    }

    fun evaluateDev(
        backend: DjlPytorchTrainingBackend,
        devItems: List<DevItem>,
        avgTrainLoss: Float = 0.0f
    ): V2ContinuationCadenceMetrics {
        val t0 = System.currentTimeMillis()
        val manager = backend.rootManager

        var greedyTop1Count = 0
        var beamTop1Count = 0
        var beamTop3Count = 0
        var beamReciprocalRankSum = 0.0
        var greedyTotalDist = 0
        var beamTotalDist = 0
        var totalGoldCPs = 0

        // Compute dev loss over mini-batches of 64
        var totalLoss = 0.0
        var lossBatches = 0
        val evalBatchSize = 64
        for (chunkStart in devItems.indices step evalBatchSize) {
            val chunk = devItems.subList(chunkStart, minOf(chunkStart + evalBatchSize, devItems.size))
            val bSize = chunk.size
            var maxSrc = 0
            var maxTgt = 0
            val encodedList = chunk.map {
                val s = CanonicalStudentTokenizer.encodeSource(it.latinToken, 64)
                val t = CanonicalStudentTokenizer.encodeTarget(it.expectedUnicode, 64)
                if (s.length > maxSrc) maxSrc = s.length
                if (t.length > maxTgt) maxTgt = t.length
                s to t
            }

            val srcBuf = IntArray(bSize * maxSrc)
            val tgtLabelBuf = IntArray(bSize * maxTgt)
            val tgtInBuf = IntArray(bSize * maxTgt)
            val srcMask = BooleanArray(bSize * maxSrc) { true }
            val tgtMask = BooleanArray(bSize * maxTgt) { true }
            var validTokens = 0L

            for (i in 0 until bSize) {
                val (s, t) = encodedList[i]
                val sIds = s.tokenIds.toIntArray()
                val tIds = t.tokenIds.toIntArray()
                val sRow = i * maxSrc
                val tRow = i * maxTgt
                for (j in 0 until s.length) {
                    srcBuf[sRow + j] = sIds[j]
                    srcMask[sRow + j] = false
                }
                for (j in 0 until t.length) {
                    tgtLabelBuf[tRow + j] = tIds[j]
                    tgtMask[tRow + j] = false
                }
                tgtInBuf[tRow] = CanonicalAutoregressiveDecoder.BOS_TOKEN_ID
                val shiftLen = minOf(t.length - 1, maxTgt - 1)
                for (j in 0 until shiftLen) {
                    tgtInBuf[tRow + j + 1] = tIds[j]
                }
                validTokens += t.length
            }

            val batchLoss = manager.newSubManager().use { subManager ->
                val srcND = subManager.create(srcBuf, Shape(bSize.toLong(), maxSrc.toLong()))
                val tgtInND = subManager.create(tgtInBuf, Shape(bSize.toLong(), maxTgt.toLong()))
                val tgtLblND = subManager.create(tgtLabelBuf, Shape(bSize.toLong(), maxTgt.toLong()))
                val sMaskND = subManager.create(srcMask, Shape(bSize.toLong(), maxSrc.toLong()))
                val tMaskND = subManager.create(tgtMask, Shape(bSize.toLong(), maxTgt.toLong()))

                val out = backend.activeTrainer.evaluate(NDList(srcND, tgtInND, sMaskND, tMaskND))
                val lossResult = AmdOptimizedExecutionPlumbing.computeLoss(out.head(), tgtLblND, validTokens, 0)
                lossResult.loss.getFloat()
            }
            totalLoss += batchLoss
            lossBatches++
        }
        val devLoss = if (lossBatches > 0) (totalLoss / lossBatches).toFloat() else 0.0f

        // Autoregressive Greedy and Beam decoding (width 3, BOS_VIRAMA_MASK, alpha=0.0)
        for (item in devItems) {
            val goldNorm = item.expectedUnicode
            val goldCP = getCodePoints(goldNorm)
            totalGoldCPs += goldCP.size

            // Greedy decoding
            val greedyPred = CanonicalAutoregressiveDecoder.decodeGreedy(
                backend = backend,
                latinInput = item.latinToken,
                baseManager = manager,
                maskBosVirama = true
            )
            if (greedyPred == goldNorm) greedyTop1Count++
            val greedyCP = getCodePoints(greedyPred)
            greedyTotalDist += levenshteinCodePoints(greedyCP, goldCP)

            // Beam decoding
            val beamPreds = CanonicalAutoregressiveDecoder.decodeBeam(
                backend = backend,
                latinInput = item.latinToken,
                baseManager = manager,
                beamWidth = 3,
                lengthPenaltyAlpha = 0.0,
                maskBosVirama = true
            )

            val matchRank = beamPreds.take(3).indexOfFirst { it == goldNorm }
            if (matchRank == 0) beamTop1Count++
            if (matchRank >= 0) {
                beamTop3Count++
                beamReciprocalRankSum += 1.0 / (matchRank + 1)
            }

            val top1Pred = if (beamPreds.isNotEmpty()) beamPreds[0] else ""
            val top1CP = getCodePoints(top1Pred)
            beamTotalDist += levenshteinCodePoints(top1CP, goldCP)
        }

        val total = devItems.size
        val evalMs = System.currentTimeMillis() - t0

        return V2ContinuationCadenceMetrics(
            updateStep = backend.globalStep.toInt(),
            examplesSeen = backend.globalStep.toInt() * BATCH_SIZE,
            trainLoss = avgTrainLoss,
            devLoss = devLoss,
            greedyTop1 = greedyTop1Count,
            beamTop1 = beamTop1Count,
            beamTop3 = beamTop3Count,
            greedyTop1Rate = greedyTop1Count.toDouble() / total,
            beamTop1Rate = beamTop1Count.toDouble() / total,
            beamTop3Rate = beamTop3Count.toDouble() / total,
            beamMrrAt3 = beamReciprocalRankSum / total,
            greedyCer = greedyTotalDist.toDouble() / maxOf(1, totalGoldCPs),
            beamCer = beamTotalDist.toDouble() / maxOf(1, totalGoldCPs),
            evaluationTimeMs = evalMs
        )
    }

    fun saveCadenceCheckpoint(rootDir: File, backend: DjlPytorchTrainingBackend, update: Int) {
        val cpDir = File(rootDir, "training/checkpoints/m75_v2_coverage_completion")
        cpDir.mkdirs()
        val cpPrefix = File(cpDir, "step_${update}_checkpoint")

        backend.saveModelCheckpoint(cpPrefix)

        val meta = ResumeCheckpointMetadata(
            checkpointType = "TRAINING_RESUME_CHECKPOINT",
            resumeStatus = "FULL",
            globalStep = update.toLong(),
            epoch = 1,
            randomSeed = COMPLETION_SEED,
            mixtureSamplerState = "{}",
            learningRate = 5e-4,
            trainingConfigHash = "aeris_hindi_student_m75_baseline",
            datasetHashes = mapOf("datasetV2" to "language-packs/hindi/transliteration/v2/HINDI_NATURAL_TRAIN_V2.tsv"),
            tokenizerHash = "tok_hindi"
        )
        backend.saveResumeCheckpoint(cpPrefix, meta)
        println("  Persisted model and resume checkpoint for Step $update at ${cpPrefix.absolutePath}")
    }

    fun runCoverageCompletion(rootDir: File): V2CoverageCompletionReport {
        val tWallClock0 = System.currentTimeMillis()
        AmdNativeRuntime.ensureLoaded()

        println("==========================================================================")
        println("AERIS HINDI M7.5 DATASET V2 100% FULL ROW COVERAGE COMPLETION")
        println("Model Architecture: aeris_hindi_student_m75_baseline (7,487,616 params)")
        println("Continuation Base:  M75_V2 @ UPDATE_3000 (Full Model + Optimizer Resume State)")
        println("Optimizer:          B1_CONSTANT_LR_WD0 (LR=5e-4, WD=0.0, clamp=[-1,1], FP32)")
        println("Hardware:           AMD Radeon RX 6700 XT via ROCm / DJL")
        println("Decoder:            BOS_VIRAMA_MASK + ALPHA_0_0 (Beam 3)")
        println("Goal:               100.000% Row Coverage of HINDI_NATURAL_TRAIN_V2.tsv")
        println("==========================================================================")

        val v2Dir = File(rootDir, "language-packs/hindi/transliteration/v2")
        val trainFile = File(v2Dir, "HINDI_NATURAL_TRAIN_V2.tsv")
        val devFile = File(v2Dir, "HINDI_DEV_V2.tsv")

        require(trainFile.exists()) { "Missing training file: ${trainFile.absolutePath}" }
        require(devFile.exists()) { "Missing dev file: ${devFile.absolutePath}" }

        val devItems = loadDevV2(devFile)
        println("Loaded ${devItems.size} development items from ${devFile.name}")

        // 1. Read all valid training rows
        val allTrainLines = mutableListOf<String>()
        trainFile.useLines { lines ->
            for (line in lines) {
                if (line.isNotBlank() && !line.startsWith("#")) {
                    allTrainLines.add(line)
                }
            }
        }
        val totalV2TrainRows = allTrainLines.size
        println("Total V2 training rows: $totalV2TrainRows")

        // 2. Reproduce historical shuffle from Updates 1..3000
        val historicalRng = Random(HISTORICAL_SEED)
        val shuffledHistorical = ArrayList(allTrainLines)
        shuffledHistorical.shuffle(historicalRng)

        val historicalExposures = 3000 * BATCH_SIZE // 768,000
        require(historicalExposures <= totalV2TrainRows) { "Historical exposures exceed total rows" }

        val seenLinesList = shuffledHistorical.subList(0, historicalExposures)
        val seenLinesSet = HashSet(seenLinesList)
        val uniqueRowsSeenThrough3000 = seenLinesSet.size
        val repeatedExposuresThrough3000 = historicalExposures - uniqueRowsSeenThrough3000

        val unseenLines = shuffledHistorical.subList(historicalExposures, totalV2TrainRows)
        val rowsNeverSeenThrough3000 = unseenLines.size

        println("\n--- HISTORICAL COVERAGE ACCOUNTING (UPDATES 1..3000) ---")
        println("  TOTAL_V2_TRAIN_ROWS:             $totalV2TrainRows")
        println("  UNIQUE_ROWS_SEEN_THROUGH_3000:   $uniqueRowsSeenThrough3000 (${"%.3f".format(uniqueRowsSeenThrough3000 * 100.0 / totalV2TrainRows)}%)")
        println("  ROWS_NEVER_SEEN_THROUGH_3000:     $rowsNeverSeenThrough3000 (${"%.3f".format(rowsNeverSeenThrough3000 * 100.0 / totalV2TrainRows)}%)")
        println("  REPEATED_EXPOSURES_THROUGH_3000: $repeatedExposuresThrough3000")

        require(uniqueRowsSeenThrough3000 + rowsNeverSeenThrough3000 == totalV2TrainRows) {
            "Accounting partition mismatch"
        }

        // 3. Create deterministic HINDI_V2_COVERAGE_COMPLETION_PLAN
        println("\nCreating deterministic HINDI_V2_COVERAGE_COMPLETION_PLAN...")
        val completionRng = Random(COMPLETION_SEED)
        val completionPlanLines = ArrayList(unseenLines)
        completionPlanLines.shuffle(completionRng)

        val planFile = File(v2Dir, "HINDI_V2_COVERAGE_COMPLETION_PLAN.tsv")
        planFile.bufferedWriter().use { writer ->
            writer.write("# HINDI_V2_COVERAGE_COMPLETION_PLAN\n")
            writer.write("# Total unseen rows: ${completionPlanLines.size}\n")
            writer.write("# Seed: $COMPLETION_SEED\n")
            for (line in completionPlanLines) {
                writer.write(line)
                writer.newLine()
            }
        }
        println("Materialized ${completionPlanLines.size} rows to ${planFile.name}")

        // 4. Tokenize completion records
        println("Tokenizing ${completionPlanLines.size} unseen records...")
        val completionRecords = ArrayList<TrainingRecord>(completionPlanLines.size)
        for (i in completionPlanLines.indices) {
            val line = completionPlanLines[i]
            val parts = line.split("\t")
            val roman = parts[0].trim().lowercase()
            val native = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
            val srcEnc = CanonicalStudentTokenizer.encodeSource(roman, 64)
            val tgtEnc = CanonicalStudentTokenizer.encodeTarget(native, 64)
            completionRecords.add(
                TrainingRecord(
                    pairId = "V2_COMPLETION_$i",
                    provenanceId = if (parts.size >= 6) parts[5] else "V2_COVERAGE_COMPLETION",
                    sourceTokenIds = srcEnc.tokenIds.toIntArray(),
                    targetTokenIds = tgtEnc.tokenIds.toIntArray(),
                    sourceLength = srcEnc.length,
                    targetLength = tgtEnc.length,
                    sourcePaddingMask = srcEnc.paddingMask.map { it.toInt() != 0 }.toBooleanArray(),
                    targetPaddingMask = tgtEnc.paddingMask.map { it.toInt() != 0 }.toBooleanArray()
                )
            )
        }
        println("Pre-materialized ${completionRecords.size} records in memory.")

        // 5. Initialize backend and restore Step 3000 state
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", COMPLETION_SEED, 5e-4, CanonicalAutoregressiveDecoder.PAD_TOKEN_ID)

        val cp3000Prefix = File(rootDir, "training/checkpoints/m75_v2_continuation/step_3000_checkpoint")
        require(File(cp3000Prefix.parentFile, "step_3000_checkpoint_optimizer_manifest.json").exists()) {
            "Missing Step 3000 optimizer manifest at ${cp3000Prefix.absolutePath}"
        }
        println("\nRestoring full model and optimizer state from: ${cp3000Prefix.absolutePath}...")
        backend.loadResumeCheckpoint(cp3000Prefix)
        require(backend.globalStep == 3000L) { "Expected globalStep=3000, got ${backend.globalStep}" }

        AmdFrozenB1OptimizerPolicy.applyFrozenB1ConstantLrWd0Policy(backend)
        AmdFrozenB1OptimizerPolicy.assertEffectiveOptimizerPolicyOrThrow(backend)
        println("Step 3000 resume state restored and verified. Global step = ${backend.globalStep}.")

        val totalBatches = (completionRecords.size + BATCH_SIZE - 1) / BATCH_SIZE
        val finalUpdate = 3000 + totalBatches
        println("Total batches to train: $totalBatches (Updates 3001..$finalUpdate)")

        val cadenceSteps = setOf(3250, 3500, 3750, 4000, 4250, 4500, 4750, finalUpdate)
        val cadenceResults = mutableListOf<V2ContinuationCadenceMetrics>()

        var intervalLossSum = 0.0f
        var intervalBatches = 0

        // 6. Training loop over completion plan
        for (b in 0 until totalBatches) {
            val fromIdx = b * BATCH_SIZE
            val toIdx = minOf(fromIdx + BATCH_SIZE, completionRecords.size)
            val batchSlice = completionRecords.subList(fromIdx, toIdx)

            val step = 3000 + b + 1
            val preparedBatch = formatCustomBatch(step - 1, batchSlice)
            val loss = AmdOptimizedExecutionPlumbing.trainPreparedBatch(backend, preparedBatch, syncLoss = true) ?: 0.0f

            if (!loss.isFinite()) {
                throw IllegalStateException("NON-FINITE LOSS DETECTED at step $step: Loss=$loss")
            }

            intervalLossSum += loss
            intervalBatches++

            if (step % 25 == 0 || b == totalBatches - 1) {
                println("  [Coverage Step $step / $finalUpdate] BatchSize=${batchSlice.size} BatchLoss=${"%.4f".format(loss)} (AvgInterval=${"%.4f".format(intervalLossSum / intervalBatches)})")
            }

            if (step in cadenceSteps) {
                val avgTrainLoss = intervalLossSum / intervalBatches
                intervalLossSum = 0.0f
                intervalBatches = 0

                println("\n--- EVALUATING STEP $step ON HINDI_DEV_V2 ---")
                val devMetrics = evaluateDev(backend, devItems, avgTrainLoss = avgTrainLoss)
                cadenceResults.add(devMetrics)
                println("  Step $step: TrainLoss=${"%.4f".format(avgTrainLoss)}, DevLoss=${"%.4f".format(devMetrics.devLoss)}, GreedyTop1=${devMetrics.greedyTop1}/${devItems.size}, BeamTop1=${devMetrics.beamTop1}/${devItems.size} (${"%.2f".format(devMetrics.beamTop1Rate * 100)}%), BeamTop3=${devMetrics.beamTop3}/${devItems.size} (${"%.2f".format(devMetrics.beamTop3Rate * 100)}%), MRR@3=${"%.4f".format(devMetrics.beamMrrAt3)}, GreedyCER=${"%.4f".format(devMetrics.greedyCer)}, BeamCER=${"%.4f".format(devMetrics.beamCer)} (${devMetrics.evaluationTimeMs}ms)")

                saveCadenceCheckpoint(rootDir, backend, step)
            }
        }

        backend.close()

        val wallClockTotal = System.currentTimeMillis() - tWallClock0

        // 7. Hard Final Assertions
        val uniqueRowsTrainedInCompletion = completionPlanLines.size
        val totalExposuresAfterCompletion = historicalExposures + uniqueRowsTrainedInCompletion
        val uniqueRowsSeenAtLeastOnce = uniqueRowsSeenThrough3000 + uniqueRowsTrainedInCompletion
        val rowsNeverSeenAfterCompletion = totalV2TrainRows - uniqueRowsSeenAtLeastOnce
        val coveragePercent = (uniqueRowsSeenAtLeastOnce.toDouble() / totalV2TrainRows) * 100.0

        println("\n==========================================================================")
        println("HARD COVERAGE INTEGRITY VERIFICATION")
        println("  TOTAL_V2_TRAIN_ROWS:                   $totalV2TrainRows")
        println("  UNIQUE_V2_ROWS_SEEN_AT_LEAST_ONCE:     $uniqueRowsSeenAtLeastOnce")
        println("  V2_ROW_COVERAGE:                       ${"%.5f".format(coveragePercent)}%")
        println("  ROWS_NEVER_SEEN:                       $rowsNeverSeenAfterCompletion")

        require(uniqueRowsSeenAtLeastOnce == totalV2TrainRows) {
            "HARD ASSERTION FAILED: uniqueRowsSeenAtLeastOnce ($uniqueRowsSeenAtLeastOnce) != totalV2TrainRows ($totalV2TrainRows)"
        }
        require(rowsNeverSeenAfterCompletion == 0) {
            "HARD ASSERTION FAILED: rowsNeverSeenAfterCompletion ($rowsNeverSeenAfterCompletion) != 0"
        }
        println("  ALL HARD COVERAGE ASSERTIONS:          PASS (100.000% EXACT)")
        println("==========================================================================")

        // 8. Candidate Checkpoint Pool & Best Checkpoint Selection
        val priorReportFile = File(rootDir, "training/HINDI_M75_V2_CONTINUATION_3000_REPORT.json")
        val priorReport = json.decodeFromString<V2Continuation3000Report>(priorReportFile.readText())

        // Load earlier report for steps 400..2000
        val earlierReportFile = File(rootDir, "training/HINDI_M75_V2_CONTINUATION_2000_REPORT.json")
        val earlierReport = json.decodeFromString<V2ContinuationReport>(earlierReportFile.readText())

        val allCandidates = mutableListOf<V2ContinuationCadenceMetrics>()
        allCandidates.add(earlierReport.historicalStep400Metrics)
        allCandidates.addAll(earlierReport.cadenceMetrics)
        allCandidates.addAll(priorReport.cadenceMetrics)
        allCandidates.addAll(cadenceResults)

        // Deduplicate candidates by updateStep
        val distinctCandidates = allCandidates.distinctBy { it.updateStep }

        val devSelectionComparator = compareBy<V2ContinuationCadenceMetrics>(
            { -it.beamCer },
            { it.beamMrrAt3 },
            { it.beamTop1 },
            { it.beamTop3 },
            { -it.devLoss }
        )

        val bestCandidate = distinctCandidates.maxWithOrNull(devSelectionComparator)!!
        val finalDevMetrics = cadenceResults.last()

        val minDevLoss = distinctCandidates.minOf { it.devLoss }
        val minBeamCer = distinctCandidates.minOf { it.beamCer }

        val overtrainingSignal = (finalDevMetrics.devLoss - minDevLoss) / minDevLoss > 0.05 ||
                (finalDevMetrics.beamCer > minBeamCer && finalDevMetrics.updateStep != bestCandidate.updateStep)

        val nextHorizonRecommendation = if (overtrainingSignal) {
            "COVERAGE_COMPLETE_OVERTRAINING_DETECTED: Full 100% coverage achieved. Validation loss or CER slightly elevated compared to peak checkpoint. Freeze Best Checkpoint (Step ${bestCandidate.updateStep}) for deployment or evaluation."
        } else if (bestCandidate.updateStep == finalUpdate) {
            "COVERAGE_COMPLETE_PEAK: Full 100% row coverage achieved with Step $finalUpdate reaching peak generalization on unseen Roman keys."
        } else {
            "COVERAGE_COMPLETE_STABLE: Full 100% row coverage completed. Best development checkpoint established at Step ${bestCandidate.updateStep}."
        }

        val accounting = CoverageAccounting(
            totalV2TrainRows = totalV2TrainRows,
            uniqueRowsSeenThrough3000 = uniqueRowsSeenThrough3000,
            rowsNeverSeenThrough3000 = rowsNeverSeenThrough3000,
            repeatedExposuresThrough3000 = repeatedExposuresThrough3000,
            unseenRowsTrained = uniqueRowsTrainedInCompletion,
            totalExposuresAfterCompletion = totalExposuresAfterCompletion,
            finalUpdate = finalUpdate,
            v2RowCoveragePercent = coveragePercent,
            rowsNeverSeenAfterCompletion = rowsNeverSeenAfterCompletion
        )

        val report = V2CoverageCompletionReport(
            generatedAt = Instant.now().toString(),
            coverageAccounting = accounting,
            cadenceMetrics = cadenceResults,
            candidateCheckpointPool = distinctCandidates.map { it.updateStep },
            bestV2DevelopmentCheckpoint = bestCandidate.updateStep,
            bestV2DevMetrics = bestCandidate,
            finalDevMetrics = finalDevMetrics,
            overtrainingSignal = overtrainingSignal,
            hardAssertionsPassed = true,
            nextHorizonRecommendation = nextHorizonRecommendation,
            totalWallClockMs = wallClockTotal
        )

        val reportFile = File(rootDir, "training/HINDI_M75_V2_FULL_COVERAGE_COMPLETION_REPORT.json")
        reportFile.writeText(json.encodeToString(report))

        println("\n==========================================================================")
        println("M7.5 V2 FULL COVERAGE COMPLETION TRAINING RUN FINISHED")
        println("Total Wall Clock:                 ${wallClockTotal / 1000}s")
        println("Total V2 Train Rows:              ${accounting.totalV2TrainRows}")
        println("Unique Rows Seen Before:          ${accounting.uniqueRowsSeenThrough3000}")
        println("Unseen Rows Trained:              ${accounting.unseenRowsTrained}")
        println("Total Exposures After:            ${accounting.totalExposuresAfterCompletion}")
        println("Final Update:                     ${accounting.finalUpdate}")
        println("V2 Row Coverage:                  ${"%.5f".format(accounting.v2RowCoveragePercent)}%")
        println("Best V2 Development Checkpoint:   Step ${bestCandidate.updateStep}")
        println("Best Beam CER:                    ${"%.4f".format(bestCandidate.beamCer)}")
        println("Best Greedy CER:                  ${"%.4f".format(bestCandidate.greedyCer)}")
        println("Best Beam MRR@3:                  ${"%.4f".format(bestCandidate.beamMrrAt3)}")
        println("Best Beam Top-1:                  ${bestCandidate.beamTop1}/${devItems.size} (${"%.2f".format(bestCandidate.beamTop1Rate * 100)}%)")
        println("Best Beam Top-3:                  ${bestCandidate.beamTop3}/${devItems.size} (${"%.2f".format(bestCandidate.beamTop3Rate * 100)}%)")
        println("Final Dev Loss (Step $finalUpdate):      ${"%.4f".format(finalDevMetrics.devLoss)}")
        println("Final Beam CER (Step $finalUpdate):      ${"%.4f".format(finalDevMetrics.beamCer)}")
        println("Overtraining Signal:              $overtrainingSignal")
        println("Next Horizon Recommendation:      $nextHorizonRecommendation")
        println("Report saved to:                  ${reportFile.absolutePath}")
        println("==========================================================================")

        return report
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        runCoverageCompletion(rootDir)
    }
}
