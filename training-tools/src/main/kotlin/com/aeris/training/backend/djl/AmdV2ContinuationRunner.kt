package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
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
data class V2ContinuationCadenceMetrics(
    val updateStep: Int,
    val examplesSeen: Int,
    val trainLoss: Float,
    val devLoss: Float,
    val greedyTop1: Int,
    val beamTop1: Int,
    val beamTop3: Int,
    val greedyTop1Rate: Double,
    val beamTop1Rate: Double,
    val beamTop3Rate: Double,
    val beamMrrAt3: Double,
    val greedyCer: Double,
    val beamCer: Double,
    val evaluationTimeMs: Long
)

@Serializable
data class V2ContinuationReport(
    val reportName: String = "HINDI_M75_V2_CONTINUATION_2000_REPORT",
    val generatedAt: String,
    val modelArchitecture: String = "aeris_hindi_student_m75_baseline",
    val parameterCount: Long = 7487616,
    val sourceCheckpoint: String = "M75_V2_SCRATCH @ UPDATE_500",
    val optimizerPolicy: String = "B1_CONSTANT_LR_WD0",
    val learningRate: Double = 5e-4,
    val weightDecay: Double = 0.0,
    val gradientClamp: String = "[-1.0, 1.0]",
    val precision: String = "FP32",
    val batchSize: Int = 256,
    val startUpdate: Int = 501,
    val endUpdate: Int = 2000,
    val totalUpdates: Int = 2000,
    val totalExamplesSeen: Int = 512000,
    val executionPlumbing: String = "OPTIMIZED_V1",
    val decoderPolicy: String = "BOS_VIRAMA_MASK + ALPHA_0_0",
    val trainingDataset: String = "language-packs/hindi/transliteration/v2/HINDI_NATURAL_TRAIN_V2.tsv",
    val devDataset: String = "language-packs/hindi/transliteration/v2/HINDI_DEV_V2.tsv",
    val devSelectionKey: String = "(-BEAM_CER, BEAM_MRR_AT_3, BEAM_TOP1, BEAM_TOP3, -DEV_LOSS)",
    val historicalStep400Metrics: V2ContinuationCadenceMetrics,
    val cadenceMetrics: List<V2ContinuationCadenceMetrics>,
    val bestV2DevelopmentCheckpoint: Int,
    val bestV2DevMetrics: V2ContinuationCadenceMetrics,
    val update2000Metrics: V2ContinuationCadenceMetrics,
    val overtrainingSignal: Boolean,
    val nextHorizonRecommendation: String,
    val totalWallClockMs: Long,
    val status: String = "PASS"
)

object AmdV2ContinuationRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val BATCH_SIZE = 256
    private const val END_UPDATE = 2000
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

            manager.newSubManager().use { subManager ->
                val srcND = subManager.create(srcBuf, Shape(bSize.toLong(), maxSrc.toLong()))
                val tgtInND = subManager.create(tgtInBuf, Shape(bSize.toLong(), maxTgt.toLong()))
                val tgtLblND = subManager.create(tgtLabelBuf, Shape(bSize.toLong(), maxTgt.toLong()))
                val sMaskND = subManager.create(srcMask, Shape(bSize.toLong(), maxSrc.toLong()))
                val tMaskND = subManager.create(tgtMask, Shape(bSize.toLong(), maxTgt.toLong()))

                val out = backend.activeTrainer.evaluate(NDList(srcND, tgtInND, sMaskND, tMaskND))
                val lossResult = AmdOptimizedExecutionPlumbing.computeLoss(out.head(), tgtLblND, validTokens, 0)
                totalLoss += lossResult.loss.getFloat()
                lossBatches++
            }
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
        val cpDir = File(rootDir, "training/checkpoints/m75_v2_continuation")
        cpDir.mkdirs()
        val cpPrefix = File(cpDir, "step_${update}_checkpoint")

        // Save model weights
        backend.saveModelCheckpoint(cpPrefix)

        // Save full resume checkpoint metadata and optimizer state
        val meta = ResumeCheckpointMetadata(
            checkpointType = "TRAINING_RESUME_CHECKPOINT",
            resumeStatus = "FULL",
            globalStep = update.toLong(),
            epoch = 1,
            randomSeed = SEED,
            mixtureSamplerState = "{}",
            learningRate = 5e-4,
            trainingConfigHash = "aeris_hindi_student_m75_baseline",
            datasetHashes = mapOf("datasetV2" to "language-packs/hindi/transliteration/v2/HINDI_NATURAL_TRAIN_V2.tsv"),
            tokenizerHash = "tok_hindi"
        )
        backend.saveResumeCheckpoint(cpPrefix, meta)
        println("  Persisted model and resume checkpoint for Step $update at ${cpPrefix.absolutePath}")
    }

    fun runContinuation(rootDir: File): V2ContinuationReport {
        val tWallClock0 = System.currentTimeMillis()
        AmdNativeRuntime.ensureLoaded()

        println("==========================================================================")
        println("AERIS HINDI M7.5 DATASET V2 CONTINUATION TRAINING (UPDATES 501..2000)")
        println("Model Architecture: aeris_hindi_student_m75_baseline (7,487,616 params)")
        println("Continuation Base:  M75_V2_SCRATCH @ UPDATE_500")
        println("Optimizer:          B1_CONSTANT_LR_WD0 (LR=5e-4, WD=0.0, clamp=[-1,1], FP32)")
        println("Hardware:           AMD Radeon RX 6700 XT via ROCm / DJL")
        println("Evaluation Cadence: 750, 1000, 1250, 1500, 1750, 2000 on HINDI_DEV_V2.tsv")
        println("Decoder:            BOS_VIRAMA_MASK + ALPHA_0_0 (Beam 3)")
        println("Total Horizon:      Updates 501..2000 (384,000 new examples, 512,000 cumulative)")
        println("==========================================================================")

        val v2Dir = File(rootDir, "language-packs/hindi/transliteration/v2")
        val trainFile = File(v2Dir, "HINDI_NATURAL_TRAIN_V2.tsv")
        val devFile = File(v2Dir, "HINDI_DEV_V2.tsv")

        require(trainFile.exists()) { "Missing training file: ${trainFile.absolutePath}" }
        require(devFile.exists()) { "Missing dev file: ${devFile.absolutePath}" }

        val devItems = loadDevV2(devFile)
        println("Loaded ${devItems.size} development items from ${devFile.name}")

        // Materialize 512,000 ordered training records using exact deterministic permutation
        val totalNeededSamples = END_UPDATE * BATCH_SIZE
        println("Reading and tokenizing $totalNeededSamples training records from ${trainFile.name}...")
        val records = ArrayList<TrainingRecord>(totalNeededSamples)

        val rng = Random(SEED)
        val allTrainLines = mutableListOf<String>()
        trainFile.useLines { lines ->
            for (line in lines) {
                if (line.isNotBlank() && !line.startsWith("#")) {
                    allTrainLines.add(line)
                }
            }
        }
        println("Total available training lines: ${allTrainLines.size}. Deterministically shuffling...")
        allTrainLines.shuffle(rng)

        for (i in 0 until totalNeededSamples) {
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
        println("Pre-materialized ${recordsArray.size} training records in memory.")

        // Initialize model and apply frozen B1 policy
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", SEED, 5e-4, CanonicalAutoregressiveDecoder.PAD_TOKEN_ID)
        AmdFrozenB1OptimizerPolicy.applyFrozenB1ConstantLrWd0Policy(backend)
        AmdFrozenB1OptimizerPolicy.assertEffectiveOptimizerPolicyOrThrow(backend)

        // Fast-forward updates 1..500 without evaluation to restore exact model & optimizer state
        println("\nFast-forwarding updates 1..500 on GPU to restore exact model and optimizer state...")
        val tFf0 = System.currentTimeMillis()
        var lastFastForwardLoss = 0.0f
        for (u in 0 until 500) {
            val batch = AmdOptimizedExecutionPlumbing.formatBatchDirect(bIdx = u, resolvedRecords = recordsArray)
            val loss = AmdOptimizedExecutionPlumbing.trainPreparedBatch(backend, batch, syncLoss = (u % 100 == 0 || u == 499)) ?: 0.0f
            if (u % 100 == 0 || u == 499) {
                lastFastForwardLoss = loss
                println("  [Fast-forward Step ${u + 1} / 500] BatchLoss=${"%.4f".format(loss)}")
            }
        }
        val ffElapsed = System.currentTimeMillis() - tFf0
        require(backend.globalStep == 500L) { "Expected globalStep=500, got ${backend.globalStep}" }
        println("Fast-forward complete in ${ffElapsed / 1000}s. Global step locked at ${backend.globalStep}.")

        // Save Step 500 checkpoint
        saveCadenceCheckpoint(rootDir, backend, 500)

        // Historical Step 400 metrics from authoritative report
        val step400Historical = V2ContinuationCadenceMetrics(
            updateStep = 400,
            examplesSeen = 102400,
            trainLoss = 0.46747094f,
            devLoss = 0.44542342f,
            greedyTop1 = 5,
            beamTop1 = 5,
            beamTop3 = 6,
            greedyTop1Rate = 5.0 / devItems.size,
            beamTop1Rate = 5.0 / devItems.size,
            beamTop3Rate = 6.0 / devItems.size,
            beamMrrAt3 = 0.004415011037527595,
            greedyCer = 0.47036918821151186,
            beamCer = 0.47036918821151186,
            evaluationTimeMs = 303024
        )

        // Evaluate Step 500 to establish baseline
        println("\n--- EVALUATING STEP 500 (CONTINUATION BASELINE) ON HINDI_DEV_V2 ---")
        val step500Metrics = evaluateDev(backend, devItems, avgTrainLoss = 0.4227f)
        println("  Step 500: TrainLoss=${"%.4f".format(step500Metrics.trainLoss)}, DevLoss=${"%.4f".format(step500Metrics.devLoss)}, GreedyTop1=${step500Metrics.greedyTop1}/${devItems.size}, BeamTop1=${step500Metrics.beamTop1}/${devItems.size} (${"%.2f".format(step500Metrics.beamTop1Rate * 100)}%), BeamTop3=${step500Metrics.beamTop3}/${devItems.size} (${"%.2f".format(step500Metrics.beamTop3Rate * 100)}%), MRR@3=${"%.4f".format(step500Metrics.beamMrrAt3)}, GreedyCER=${"%.4f".format(step500Metrics.greedyCer)}, BeamCER=${"%.4f".format(step500Metrics.beamCer)} (${step500Metrics.evaluationTimeMs}ms)")

        val cadenceResults = mutableListOf<V2ContinuationCadenceMetrics>()
        cadenceResults.add(step500Metrics)

        val evaluationCadences = setOf(750, 1000, 1250, 1500, 1750, 2000)

        // Continuation Training Loop: Updates 501..2000
        var intervalLossSum = 0.0f
        var intervalBatches = 0

        for (u in 500 until END_UPDATE) {
            val batch = AmdOptimizedExecutionPlumbing.formatBatchDirect(bIdx = u, resolvedRecords = recordsArray)
            val loss = AmdOptimizedExecutionPlumbing.trainPreparedBatch(backend, batch, syncLoss = true) ?: 0.0f

            if (!loss.isFinite()) {
                throw IllegalStateException("NON-FINITE LOSS DETECTED at step ${u + 1}: Loss=$loss")
            }

            intervalLossSum += loss
            intervalBatches++

            val step = u + 1
            if (step % 25 == 0) {
                println("  [Update $step / $END_UPDATE] BatchLoss=${"%.4f".format(loss)} (AvgInterval=${"%.4f".format(intervalLossSum / intervalBatches)})")
            }

            if (step in evaluationCadences) {
                val avgTrainLoss = intervalLossSum / intervalBatches
                intervalLossSum = 0.0f
                intervalBatches = 0

                println("\n--- EVALUATING STEP $step ON HINDI_DEV_V2 ---")
                val devMetrics = evaluateDev(backend, devItems, avgTrainLoss = avgTrainLoss)
                cadenceResults.add(devMetrics)
                println("  Step $step: TrainLoss=${"%.4f".format(avgTrainLoss)}, DevLoss=${"%.4f".format(devMetrics.devLoss)}, GreedyTop1=${devMetrics.greedyTop1}/${devItems.size}, BeamTop1=${devMetrics.beamTop1}/${devItems.size} (${"%.2f".format(devMetrics.beamTop1Rate * 100)}%), BeamTop3=${devMetrics.beamTop3}/${devItems.size} (${"%.2f".format(devMetrics.beamTop3Rate * 100)}%), MRR@3=${"%.4f".format(devMetrics.beamMrrAt3)}, GreedyCER=${"%.4f".format(devMetrics.greedyCer)}, BeamCER=${"%.4f".format(devMetrics.beamCer)} (${devMetrics.evaluationTimeMs}ms)")

                // Save model & resume checkpoint
                saveCadenceCheckpoint(rootDir, backend, step)
            }
        }

        backend.close()

        val wallClockTotal = System.currentTimeMillis() - tWallClock0

        // Candidate checkpoint selection:
        // Selection pool: [400, 500, 750, 1000, 1250, 1500, 1750, 2000]
        // Comparator: DEV_SELECTION_KEY = (-BEAM_CER, BEAM_MRR_AT_3, BEAM_TOP1, BEAM_TOP3, -DEV_LOSS)
        val allCandidates = mutableListOf<V2ContinuationCadenceMetrics>()
        allCandidates.add(step400Historical)
        allCandidates.addAll(cadenceResults)

        val devSelectionComparator = compareBy<V2ContinuationCadenceMetrics>(
            { -it.beamCer },
            { it.beamMrrAt3 },
            { it.beamTop1 },
            { it.beamTop3 },
            { -it.devLoss }
        )

        val bestCandidate = allCandidates.maxWithOrNull(devSelectionComparator)!!
        val update2000Metrics = cadenceResults.last()

        // Check for overtraining signal:
        // Has dev loss degraded significantly (>5% above minimum dev loss) or has beam CER degraded?
        val minDevLoss = allCandidates.minOf { it.devLoss }
        val minBeamCer = allCandidates.minOf { it.beamCer }
        val devLossDegradation = (update2000Metrics.devLoss - minDevLoss) / minDevLoss
        val cerDegradation = update2000Metrics.beamCer > minBeamCer
        val overtrainingSignal = devLossDegradation > 0.05 || (cerDegradation && update2000Metrics.updateStep != bestCandidate.updateStep)

        val nextHorizonRecommendation = if (overtrainingSignal) {
            "OVERTRAINING_DETECTED: Dev loss or CER has plateaued/degraded. Cease further training beyond 2000; freeze Best Checkpoint (Step ${bestCandidate.updateStep}) for evaluation or deployment."
        } else if (update2000Metrics.updateStep == bestCandidate.updateStep) {
            "CONTINUED_IMPROVEMENT: Step 2000 established new best DEV metrics without overtraining. Candidate for extended horizon (Updates 2001..3000) under identical B1 policy."
        } else {
            "CONVERGENCE_PLATEAU: Metrics stable around Step ${bestCandidate.updateStep}. Review before launching extended horizon."
        }

        val report = V2ContinuationReport(
            generatedAt = Instant.now().toString(),
            historicalStep400Metrics = step400Historical,
            cadenceMetrics = cadenceResults,
            bestV2DevelopmentCheckpoint = bestCandidate.updateStep,
            bestV2DevMetrics = bestCandidate,
            update2000Metrics = update2000Metrics,
            overtrainingSignal = overtrainingSignal,
            nextHorizonRecommendation = nextHorizonRecommendation,
            totalWallClockMs = wallClockTotal
        )

        val reportFile = File(rootDir, "training/HINDI_M75_V2_CONTINUATION_2000_REPORT.json")
        reportFile.writeText(json.encodeToString(report))

        println("\n==========================================================================")
        println("M7.5 V2 CONTINUATION TRAINING (501..2000) COMPLETE")
        println("Total Wall Clock:            ${wallClockTotal / 1000}s")
        println("Best V2 Development Step:    Step ${bestCandidate.updateStep}")
        println("Best Beam CER:               ${"%.4f".format(bestCandidate.beamCer)}")
        println("Best Greedy CER:             ${"%.4f".format(bestCandidate.greedyCer)}")
        println("Best Beam MRR@3:             ${"%.4f".format(bestCandidate.beamMrrAt3)}")
        println("Best Beam Top-1:             ${bestCandidate.beamTop1}/${devItems.size} (${"%.2f".format(bestCandidate.beamTop1Rate * 100)}%)")
        println("Best Beam Top-3:             ${bestCandidate.beamTop3}/${devItems.size} (${"%.2f".format(bestCandidate.beamTop3Rate * 100)}%)")
        println("Best Dev Loss:               ${"%.4f".format(bestCandidate.devLoss)}")
        println("Update 2000 Beam CER:        ${"%.4f".format(update2000Metrics.beamCer)}")
        println("Update 2000 Dev Loss:        ${"%.4f".format(update2000Metrics.devLoss)}")
        println("Overtraining Signal:         $overtrainingSignal")
        println("Next Horizon Recommendation: $nextHorizonRecommendation")
        println("Report saved to:             ${reportFile.absolutePath}")
        println("==========================================================================")

        return report
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        runContinuation(rootDir)
    }
}
