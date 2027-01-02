package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.backend.TrainingRecord
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant
import java.util.Random

@Serializable
data class V2DevCadenceMetrics(
    val updateStep: Int,
    val examplesSeen: Int,
    val trainLoss: Float,
    val devLoss: Float,
    val beamTop1: Int,
    val beamTop3: Int,
    val beamTop1Rate: Double,
    val beamTop3Rate: Double,
    val beamMrrAt3: Double,
    val beamCer: Double,
    val evaluationTimeMs: Long
)

@Serializable
data class V2ScratchBaselineReport(
    val reportName: String = "HINDI_M75_V2_SCRATCH_BASELINE_REPORT",
    val generatedAt: String,
    val modelArchitecture: String = "aeris_hindi_student_m75_baseline",
    val parameterCount: Long = 7487616,
    val optimizerPolicy: String = "B1_CONSTANT_LR_WD0",
    val learningRate: Double = 5e-4,
    val weightDecay: Double = 0.0,
    val gradientClamp: String = "[-1.0, 1.0]",
    val precision: String = "FP32",
    val batchSize: Int = 256,
    val totalUpdates: Int = 500,
    val totalExamplesSeen: Int = 128000,
    val executionPlumbing: String = "OPTIMIZED_V1",
    val decoderPolicy: String = "BOS_VIRAMA_MASK + ALPHA_0_0",
    val trainingDataset: String = "language-packs/hindi/transliteration/v2/HINDI_NATURAL_TRAIN_V2.tsv",
    val devDataset: String = "language-packs/hindi/transliteration/v2/HINDI_DEV_V2.tsv",
    val cadenceMetrics: List<V2DevCadenceMetrics>,
    val bestDevStep: Int,
    val bestDevMrrAt3: Double,
    val bestDevTop1: Int,
    val bestDevTop3: Int,
    val bestDevCer: Double,
    val totalWallClockMs: Long,
    val status: String = "PASS"
)

object AmdV2ScratchBaselineRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val BATCH_SIZE = 256
    private const val TOTAL_UPDATES = 500
    private const val REPORTING_CADENCE = 100 // 0, 100, 200, 300, 400, 500
    private const val SEED = 42L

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

    fun evaluateDev(
        backend: DjlPytorchTrainingBackend,
        devItems: List<DevItem>
    ): V2DevCadenceMetrics {
        val t0 = System.currentTimeMillis()
        val manager = backend.rootManager

        var top1Count = 0
        var top3Count = 0
        var reciprocalRankSum = 0.0
        var totalDist = 0
        var totalGoldCPs = 0

        // Compute loss over batches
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

        // Beam search evaluation (width 3, BOS_VIRAMA_MASK, alpha=0.0)
        for (item in devItems) {
            val goldNorm = item.expectedUnicode
            val goldCP = getCodePoints(goldNorm)
            totalGoldCPs += goldCP.size

            val beamPreds = CanonicalAutoregressiveDecoder.decodeBeam(
                backend = backend,
                latinInput = item.latinToken,
                baseManager = manager,
                beamWidth = 3,
                lengthPenaltyAlpha = 0.0,
                maskBosVirama = true
            )

            val matchRank = beamPreds.take(3).indexOfFirst { it == goldNorm }
            if (matchRank == 0) top1Count++
            if (matchRank >= 0) {
                top3Count++
                reciprocalRankSum += 1.0 / (matchRank + 1)
            }

            val top1Pred = if (beamPreds.isNotEmpty()) beamPreds[0] else ""
            val top1CP = getCodePoints(top1Pred)
            totalDist += levenshteinCodePoints(top1CP, goldCP)
        }

        val total = devItems.size
        val evalMs = System.currentTimeMillis() - t0

        return V2DevCadenceMetrics(
            updateStep = backend.globalStep.toInt(),
            examplesSeen = backend.globalStep.toInt() * BATCH_SIZE,
            trainLoss = 0.0f,
            devLoss = devLoss,
            beamTop1 = top1Count,
            beamTop3 = top3Count,
            beamTop1Rate = top1Count.toDouble() / total,
            beamTop3Rate = top3Count.toDouble() / total,
            beamMrrAt3 = reciprocalRankSum / total,
            beamCer = totalDist.toDouble() / maxOf(1, totalGoldCPs),
            evaluationTimeMs = evalMs
        )
    }

    fun runBaseline(rootDir: File): V2ScratchBaselineReport {
        val tWallClock0 = System.currentTimeMillis()
        AmdNativeRuntime.ensureLoaded()

        println("==========================================================================")
        println("AERIS HINDI M7.5 DATASET V2 SCRATCH BASELINE TRAINING")
        println("Model Architecture: aeris_hindi_student_m75_baseline (7,487,616 params)")
        println("Initialization:     RANDOM FROM SEED 42 (No continuation from Update 3750)")
        println("Optimizer:          B1_CONSTANT_LR_WD0 (LR=5e-4, WD=0.0, clamp=[-1,1], FP32)")
        println("Hardware:           AMD Radeon RX 6700 XT via ROCm / DJL")
        println("Validation Set:     HINDI_DEV_V2.tsv only (CANONICAL_DEV_519 strictly unread)")
        println("Decoder:            BOS_VIRAMA_MASK + ALPHA_0_0")
        println("Updates:            $TOTAL_UPDATES (${TOTAL_UPDATES * BATCH_SIZE} examples)")
        println("==========================================================================")

        val v2Dir = File(rootDir, "language-packs/hindi/transliteration/v2")
        val trainFile = File(v2Dir, "HINDI_NATURAL_TRAIN_V2.tsv")
        val devFile = File(v2Dir, "HINDI_DEV_V2.tsv")

        require(trainFile.exists()) { "Missing training file: ${trainFile.absolutePath}" }
        require(devFile.exists()) { "Missing dev file: ${devFile.absolutePath}" }

        val devItems = loadDevV2(devFile)
        println("Loaded ${devItems.size} development items from ${devFile.name}")

        // Read and tokenize 128,000 ordered training records
        val neededSamples = TOTAL_UPDATES * BATCH_SIZE
        println("Reading and tokenizing $neededSamples training records from ${trainFile.name}...")
        val records = ArrayList<TrainingRecord>(neededSamples)

        val rng = Random(SEED)
        val allTrainLines = mutableListOf<String>()
        trainFile.useLines { lines ->
            for (line in lines) {
                if (line.isNotBlank() && !line.startsWith("#")) {
                    allTrainLines.add(line)
                }
            }
        }
        println("Total available training lines: ${allTrainLines.size}. Deterministically sampling $neededSamples records...")
        allTrainLines.shuffle(rng)

        for (i in 0 until neededSamples) {
            val line = allTrainLines[i % allTrainLines.size]
            val parts = line.split("\t")
            val roman = parts[0].trim().lowercase()
            val native = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
            val srcEnc = CanonicalStudentTokenizer.encodeSource(roman, 64)
            val tgtEnc = CanonicalStudentTokenizer.encodeTarget(native, 64)
            records.add(
                TrainingRecord(
                    pairId = "V2_$i",
                    provenanceId = if (parts.size >= 6) parts[5] else "V2_NATURAL",
                    sourceTokenIds = srcEnc.tokenIds.toIntArray(),
                    targetTokenIds = tgtEnc.tokenIds.toIntArray(),
                    sourceLength = srcEnc.length,
                    targetLength = tgtEnc.length,
                    sourcePaddingMask = srcEnc.paddingMask.map { it.toInt() != 0 }.toBooleanArray(),
                    targetPaddingMask = tgtEnc.paddingMask.map { it.toInt() != 0 }.toBooleanArray()
                )
            )
        }
        val recordsArray = records.toTypedArray()
        println("Pre-materialized ${recordsArray.size} training records in O(1) contiguous memory.")

        // Initialize model from scratch
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", SEED, 5e-4, CanonicalAutoregressiveDecoder.PAD_TOKEN_ID)
        AmdFrozenB1OptimizerPolicy.applyFrozenB1ConstantLrWd0Policy(backend)
        AmdFrozenB1OptimizerPolicy.assertEffectiveOptimizerPolicyOrThrow(backend)

        println("\nModel initialized from scratch. Parameter count = 7,487,616.")
        val cadenceResults = mutableListOf<V2DevCadenceMetrics>()

        // Cadence 0 (Untrained random baseline)
        println("\n--- EVALUATING STEP 0 (UNTRAINED RANDOM BASELINE) ---")
        val step0Metrics = evaluateDev(backend, devItems)
        cadenceResults.add(step0Metrics)
        println("  Step 0: DevLoss=${"%.4f".format(step0Metrics.devLoss)}, BeamTop1=${step0Metrics.beamTop1}/${devItems.size} (${"%.2f".format(step0Metrics.beamTop1Rate * 100)}%), BeamTop3=${step0Metrics.beamTop3}/${devItems.size} (${"%.2f".format(step0Metrics.beamTop3Rate * 100)}%), MRR@3=${"%.4f".format(step0Metrics.beamMrrAt3)}, CER=${"%.4f".format(step0Metrics.beamCer)} (${step0Metrics.evaluationTimeMs}ms)")

        // Training loop: Updates 1..500
        var intervalLossSum = 0.0f
        var intervalBatches = 0

        for (u in 0 until TOTAL_UPDATES) {
            val batch = AmdOptimizedExecutionPlumbing.formatBatchDirect(
                bIdx = u,
                resolvedRecords = recordsArray
            )
            val loss = AmdOptimizedExecutionPlumbing.trainPreparedBatch(backend, batch, syncLoss = true) ?: 0.0f
            intervalLossSum += loss
            intervalBatches++

            val step = u + 1
            if (step % 20 == 0) {
                println("  [Update $step / $TOTAL_UPDATES] BatchLoss=${"%.4f".format(loss)} (AvgInterval=${"%.4f".format(intervalLossSum / intervalBatches)})")
            }

            if (step % REPORTING_CADENCE == 0 || step == TOTAL_UPDATES) {
                val avgTrainLoss = intervalLossSum / intervalBatches
                intervalLossSum = 0.0f
                intervalBatches = 0

                println("\n--- EVALUATING STEP $step ON HINDI_DEV_V2 ---")
                val devMetrics = evaluateDev(backend, devItems).copy(trainLoss = avgTrainLoss)
                cadenceResults.add(devMetrics)
                println("  Step $step: TrainLoss=${"%.4f".format(avgTrainLoss)}, DevLoss=${"%.4f".format(devMetrics.devLoss)}, BeamTop1=${devMetrics.beamTop1}/${devItems.size} (${"%.2f".format(devMetrics.beamTop1Rate * 100)}%), BeamTop3=${devMetrics.beamTop3}/${devItems.size} (${"%.2f".format(devMetrics.beamTop3Rate * 100)}%), MRR@3=${"%.4f".format(devMetrics.beamMrrAt3)}, CER=${"%.4f".format(devMetrics.beamCer)} (${devMetrics.evaluationTimeMs}ms)")
            }
        }

        // Checkpoint the final model
        val cpDir = File(rootDir, "training/checkpoints/m75_v2_scratch_baseline")
        cpDir.mkdirs()
        val cpFile = File(cpDir, "step_${backend.globalStep}_checkpoint")
        backend.saveModelCheckpoint(cpFile)
        println("\nSaved baseline checkpoint to: ${cpFile.absolutePath}")

        backend.close()

        val wallClockTotal = System.currentTimeMillis() - tWallClock0
        val bestMetric = cadenceResults.filter { it.updateStep > 0 }.maxByOrNull { it.beamMrrAt3 } ?: cadenceResults.last()

        val report = V2ScratchBaselineReport(
            generatedAt = Instant.now().toString(),
            totalUpdates = TOTAL_UPDATES,
            totalExamplesSeen = TOTAL_UPDATES * BATCH_SIZE,
            cadenceMetrics = cadenceResults,
            bestDevStep = bestMetric.updateStep,
            bestDevMrrAt3 = bestMetric.beamMrrAt3,
            bestDevTop1 = bestMetric.beamTop1,
            bestDevTop3 = bestMetric.beamTop3,
            bestDevCer = bestMetric.beamCer,
            totalWallClockMs = wallClockTotal
        )

        val reportFile = File(rootDir, "training/HINDI_M75_V2_SCRATCH_BASELINE_REPORT.json")
        reportFile.writeText(json.encodeToString(report))
        println("\n==========================================================================")
        println("M7.5 V2 SCRATCH BASELINE EXECUTION COMPLETE")
        println("Total Wall Clock: ${wallClockTotal / 1000}s")
        println("Best DEV MRR@3:   ${"%.4f".format(report.bestDevMrrAt3)} @ Step ${report.bestDevStep}")
        println("Best DEV Top-1:   ${report.bestDevTop1}/${devItems.size} (${"%.2f".format(report.bestDevTop1 * 100.0 / devItems.size)}%)")
        println("Best DEV Top-3:   ${report.bestDevTop3}/${devItems.size} (${"%.2f".format(report.bestDevTop3 * 100.0 / devItems.size)}%)")
        println("Best DEV CER:     ${"%.4f".format(report.bestDevCer)}")
        println("Report saved to:  ${reportFile.absolutePath}")
        println("==========================================================================")

        return report
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        runBaseline(rootDir)
    }
}
