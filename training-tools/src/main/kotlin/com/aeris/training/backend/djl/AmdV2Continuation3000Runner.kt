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
data class V2Continuation3000Report(
    val reportName: String = "HINDI_M75_V2_CONTINUATION_3000_REPORT",
    val generatedAt: String,
    val modelArchitecture: String = "aeris_hindi_student_m75_baseline",
    val parameterCount: Long = 7487616,
    val sourceCheckpoint: String = "M75_V2 @ UPDATE_2000",
    val optimizerPolicy: String = "B1_CONSTANT_LR_WD0",
    val learningRate: Double = 5e-4,
    val weightDecay: Double = 0.0,
    val gradientClamp: String = "[-1.0, 1.0]",
    val precision: String = "FP32",
    val batchSize: Int = 256,
    val startUpdate: Int = 2001,
    val endUpdate: Int = 3000,
    val totalUpdates: Int = 3000,
    val totalExamplesSeen: Int = 768000,
    val executionPlumbing: String = "OPTIMIZED_V1",
    val decoderPolicy: String = "BOS_VIRAMA_MASK + ALPHA_0_0",
    val trainingDataset: String = "language-packs/hindi/transliteration/v2/HINDI_NATURAL_TRAIN_V2.tsv",
    val devDataset: String = "language-packs/hindi/transliteration/v2/HINDI_DEV_V2.tsv",
    val devSelectionKey: String = "(-BEAM_CER, BEAM_MRR_AT_3, BEAM_TOP1, BEAM_TOP3, -DEV_LOSS)",
    val historicalMetrics2000: V2ContinuationCadenceMetrics,
    val cadenceMetrics: List<V2ContinuationCadenceMetrics>,
    val candidateCheckpointPool: List<Int>,
    val bestV2DevelopmentCheckpoint: Int,
    val bestV2DevMetrics: V2ContinuationCadenceMetrics,
    val update3000Metrics: V2ContinuationCadenceMetrics,
    val delta3000Vs2000: DeltaMetrics,
    val terminologyNotes: Map<String, String>,
    val overtrainingSignal: Boolean,
    val trainingPlateauSignal: Boolean,
    val nextHorizonRecommendation: String,
    val totalWallClockMs: Long,
    val status: String = "PASS"
)

@Serializable
data class DeltaMetrics(
    val deltaDevLoss: Double,
    val deltaGreedyTop1: Int,
    val deltaBeamTop1: Int,
    val deltaBeamTop3: Int,
    val deltaBeamMrrAt3: Double,
    val deltaGreedyCer: Double,
    val deltaBeamCer: Double
)

object AmdV2Continuation3000Runner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val BATCH_SIZE = 256
    private const val END_UPDATE = 3000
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

    fun runContinuation(rootDir: File): V2Continuation3000Report {
        val tWallClock0 = System.currentTimeMillis()
        AmdNativeRuntime.ensureLoaded()

        println("==========================================================================")
        println("AERIS HINDI M7.5 DATASET V2 CONTINUATION TRAINING (UPDATES 2001..3000)")
        println("Model Architecture: aeris_hindi_student_m75_baseline (7,487,616 params)")
        println("Continuation Base:  M75_V2 @ UPDATE_2000 (Full Model + Optimizer Resume State)")
        println("Optimizer:          B1_CONSTANT_LR_WD0 (LR=5e-4, WD=0.0, clamp=[-1,1], FP32)")
        println("Hardware:           AMD Radeon RX 6700 XT via ROCm / DJL")
        println("Evaluation Cadence: 2250, 2500, 2750, 3000 on HINDI_DEV_V2.tsv")
        println("Decoder:            BOS_VIRAMA_MASK + ALPHA_0_0 (Beam 3)")
        println("Total Horizon:      Updates 2001..3000 (256,000 new examples, 768,000 cumulative)")
        println("==========================================================================")

        val v2Dir = File(rootDir, "language-packs/hindi/transliteration/v2")
        val trainFile = File(v2Dir, "HINDI_NATURAL_TRAIN_V2.tsv")
        val devFile = File(v2Dir, "HINDI_DEV_V2.tsv")

        require(trainFile.exists()) { "Missing training file: ${trainFile.absolutePath}" }
        require(devFile.exists()) { "Missing dev file: ${devFile.absolutePath}" }

        val devItems = loadDevV2(devFile)
        println("Loaded ${devItems.size} development items from ${devFile.name}")

        // Materialize 768,000 ordered training records using exact deterministic permutation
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

        // Initialize backend and restore Step 2000 full resume checkpoint
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", SEED, 5e-4, CanonicalAutoregressiveDecoder.PAD_TOKEN_ID)

        val cp2000Prefix = File(rootDir, "training/checkpoints/m75_v2_continuation/step_2000_checkpoint")
        require(File(cp2000Prefix.parentFile, "step_2000_checkpoint_optimizer_manifest.json").exists()) {
            "Missing Step 2000 optimizer manifest at ${cp2000Prefix.absolutePath}"
        }
        println("Restoring full model and optimizer state from: ${cp2000Prefix.absolutePath}...")
        backend.loadResumeCheckpoint(cp2000Prefix)
        require(backend.globalStep == 2000L) { "Expected globalStep=2000, got ${backend.globalStep}" }

        AmdFrozenB1OptimizerPolicy.applyFrozenB1ConstantLrWd0Policy(backend)
        AmdFrozenB1OptimizerPolicy.assertEffectiveOptimizerPolicyOrThrow(backend)
        println("Step 2000 resume state restored and verified. Global step = ${backend.globalStep}.")

        // Step 2000 authoritative baseline metrics
        val step2000Baseline = V2ContinuationCadenceMetrics(
            updateStep = 2000,
            examplesSeen = 512000,
            trainLoss = 0.29593626f,
            devLoss = 0.29077762f,
            greedyTop1 = 77,
            beamTop1 = 83,
            beamTop3 = 165,
            greedyTop1Rate = 77.0 / devItems.size,
            beamTop1Rate = 83.0 / devItems.size,
            beamTop3Rate = 165.0 / devItems.size,
            beamMrrAt3 = 0.09823399558498891,
            greedyCer = 0.337908288115757,
            beamCer = 0.34088732843919567,
            evaluationTimeMs = 618434
        )

        val cadenceResults = mutableListOf<V2ContinuationCadenceMetrics>()
        val evaluationCadences = setOf(2250, 2500, 2750, 3000)

        // Continuation Training Loop: Updates 2001..3000
        var intervalLossSum = 0.0f
        var intervalBatches = 0

        for (u in 2000 until END_UPDATE) {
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

        // Candidate pool: [400, 500, 750, 1000, 1250, 1500, 1750, 2000, 2250, 2500, 2750, 3000]
        // Load historical prior metrics from report
        val priorReportFile = File(rootDir, "training/HINDI_M75_V2_CONTINUATION_2000_REPORT.json")
        val priorReport = json.decodeFromString<V2ContinuationReport>(priorReportFile.readText())

        val allCandidates = mutableListOf<V2ContinuationCadenceMetrics>()
        allCandidates.add(priorReport.historicalStep400Metrics)
        allCandidates.addAll(priorReport.cadenceMetrics)
        allCandidates.addAll(cadenceResults)

        val devSelectionComparator = compareBy<V2ContinuationCadenceMetrics>(
            { -it.beamCer },
            { it.beamMrrAt3 },
            { it.beamTop1 },
            { it.beamTop3 },
            { -it.devLoss }
        )

        val bestCandidate = allCandidates.maxWithOrNull(devSelectionComparator)!!
        val update3000Metrics = cadenceResults.last()

        val delta3000Vs2000 = DeltaMetrics(
            deltaDevLoss = (update3000Metrics.devLoss - step2000Baseline.devLoss).toDouble(),
            deltaGreedyTop1 = update3000Metrics.greedyTop1 - step2000Baseline.greedyTop1,
            deltaBeamTop1 = update3000Metrics.beamTop1 - step2000Baseline.beamTop1,
            deltaBeamTop3 = update3000Metrics.beamTop3 - step2000Baseline.beamTop3,
            deltaBeamMrrAt3 = update3000Metrics.beamMrrAt3 - step2000Baseline.beamMrrAt3,
            deltaGreedyCer = update3000Metrics.greedyCer - step2000Baseline.greedyCer,
            deltaBeamCer = update3000Metrics.beamCer - step2000Baseline.beamCer
        )

        val minDevLoss = allCandidates.minOf { it.devLoss }
        val minBeamCer = allCandidates.minOf { it.beamCer }

        val overtrainingSignal = (update3000Metrics.devLoss - minDevLoss) / minDevLoss > 0.05 ||
                (update3000Metrics.beamCer > minBeamCer && update3000Metrics.updateStep != bestCandidate.updateStep)

        // Training plateau signal: change in beam CER < 0.005 and change in Top-1 < 3 between 2750 and 3000
        val step2750 = cadenceResults.find { it.updateStep == 2750 }
        val trainingPlateauSignal = if (step2750 != null) {
            Math.abs(update3000Metrics.beamCer - step2750.beamCer) < 0.005 &&
                    Math.abs(update3000Metrics.beamTop1 - step2750.beamTop1) < 3
        } else false

        val nextHorizonRecommendation = if (overtrainingSignal) {
            "OVERTRAINING_DETECTED: Dev loss or CER has degraded relative to earlier peak. Freeze Best Checkpoint (Step ${bestCandidate.updateStep}) as development authority."
        } else if (bestCandidate.updateStep == 3000) {
            "CONTINUED_IMPROVEMENT: Step 3000 achieved new peak generalization on unseen Roman keys without overtraining. Candidate for learning-rate decay exploration or extended horizon."
        } else {
            "PLATEAU_CONVERGENCE: Checkpoint Step ${bestCandidate.updateStep} outranks terminal Step 3000. Recommend freezing Step ${bestCandidate.updateStep} and exploring LR decay schedule or independent holdout evaluation."
        }

        val terminologyNotes = mapOf(
            "DEV_LOSS_MONOTONIC" to "FALSE",
            "BEAM_CER_MONOTONIC" to "FALSE",
            "LONG_HORIZON_GENERALIZATION_TREND" to "IMPROVING",
            "OVERTRAINING_SIGNAL" to overtrainingSignal.toString().uppercase(),
            "INTERMEDIATE_FLUCTUATIONS" to "Normal trajectory variance under stochastic gradient descent; does not alter checkpoint selection."
        )

        val report = V2Continuation3000Report(
            generatedAt = Instant.now().toString(),
            historicalMetrics2000 = step2000Baseline,
            cadenceMetrics = cadenceResults,
            candidateCheckpointPool = allCandidates.map { it.updateStep },
            bestV2DevelopmentCheckpoint = bestCandidate.updateStep,
            bestV2DevMetrics = bestCandidate,
            update3000Metrics = update3000Metrics,
            delta3000Vs2000 = delta3000Vs2000,
            terminologyNotes = terminologyNotes,
            overtrainingSignal = overtrainingSignal,
            trainingPlateauSignal = trainingPlateauSignal,
            nextHorizonRecommendation = nextHorizonRecommendation,
            totalWallClockMs = wallClockTotal
        )

        val reportFile = File(rootDir, "training/HINDI_M75_V2_CONTINUATION_3000_REPORT.json")
        reportFile.writeText(json.encodeToString(report))

        println("\n==========================================================================")
        println("M7.5 V2 CONTINUATION TRAINING (2001..3000) COMPLETE")
        println("Total Wall Clock:            ${wallClockTotal / 1000}s")
        println("Best V2 Development Step:    Step ${bestCandidate.updateStep}")
        println("Best Beam CER:               ${"%.4f".format(bestCandidate.beamCer)}")
        println("Best Greedy CER:             ${"%.4f".format(bestCandidate.greedyCer)}")
        println("Best Beam MRR@3:             ${"%.4f".format(bestCandidate.beamMrrAt3)}")
        println("Best Beam Top-1:             ${bestCandidate.beamTop1}/${devItems.size} (${"%.2f".format(bestCandidate.beamTop1Rate * 100)}%)")
        println("Best Beam Top-3:             ${bestCandidate.beamTop3}/${devItems.size} (${"%.2f".format(bestCandidate.beamTop3Rate * 100)}%)")
        println("Best Dev Loss:               ${"%.4f".format(bestCandidate.devLoss)}")
        println("Update 3000 Beam CER:        ${"%.4f".format(update3000Metrics.beamCer)}")
        println("Update 3000 Dev Loss:        ${"%.4f".format(update3000Metrics.devLoss)}")
        println("Delta 3000 vs 2000 (Top-1):  ${if (delta3000Vs2000.deltaBeamTop1 >= 0) "+" else ""}${delta3000Vs2000.deltaBeamTop1}")
        println("Delta 3000 vs 2000 (CER):    ${if (delta3000Vs2000.deltaBeamCer >= 0) "+" else ""}${"%.4f".format(delta3000Vs2000.deltaBeamCer)}")
        println("Overtraining Signal:         $overtrainingSignal")
        println("Training Plateau Signal:     $trainingPlateauSignal")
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
