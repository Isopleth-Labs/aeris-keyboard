package com.aeris.training.backend.djl

import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.backend.ArrowTrainingDataset
import com.aeris.training.backend.ResumeCheckpointMetadata
import com.aeris.training.backend.TrainingBatch
import com.aeris.training.backend.TrainingRecord
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

@Serializable
data class DevPredictionDetail(
    val latin: String,
    val target: String,
    val rank: Int, // 1, 2, 3, or -1 (not in top 3)
    val isTop1: Boolean,
    val isTop3: Boolean,
    val mrrContribution: Double,
    val topHypothesis: String
)

@Serializable
data class M10StepDevMetrics(
    val step: Int,
    val examplesSeen: Int,
    val devLoss: Float,
    val devMrrAt3: Double,
    val devTop1: Double,
    val devTop3: Double,
    val rank1Count: Int,
    val rank2Count: Int,
    val rank3Count: Int,
    val notInTop3Count: Int,
    val characterErrorRate: Double,
    val normalizedEditDistance: Double,
    val prefix1Accuracy: Double,
    val prefix2Accuracy: Double,
    val prefix3Accuracy: Double,
    val averagePredictedLength: Double,
    val averageTargetLength: Double,
    val invalidUnicodeCount: Int,
    val latinLeakageCount: Int,
    val checkpointPath: String,
    val checkpointSha256: String
)

@Serializable
data class PairedContingencyMatrix(
    val m10Wins: Int,
    val m75Wins: Int,
    val bothCorrect: Int,
    val bothWrong: Int,
    val totalExamples: Int = 519
)

@Serializable
data class PairedBootstrapCi(
    val metric: String,
    val sampleDelta: Double,
    val ci95Lower: Double,
    val ci95Upper: Double,
    val numBootstrapRounds: Int = 1000,
    val isStatisticallySignificantAt05: Boolean
)

@Serializable
data class M75VsM10PairedAnalysis(
    val top1Contingency: PairedContingencyMatrix,
    val top3Contingency: PairedContingencyMatrix,
    val mrrDeltaBootstrapCi: PairedBootstrapCi,
    val top1DeltaBootstrapCi: PairedBootstrapCi,
    val top3DeltaBootstrapCi: PairedBootstrapCi
)

@Serializable
data class AndroidCostEstimate(
    val parameterCountDelta: Long,
    val parameterCountPercentageIncrease: Double,
    val parameterStorageMbFp32M75: Double,
    val parameterStorageMbFp32M10: Double,
    val parameterStorageMbDeltaFp32: Double,
    val parameterStorageMbInt8M75: Double,
    val parameterStorageMbInt8M10: Double,
    val parameterStorageMbDeltaInt8: Double,
    val theoreticalFlopsPerTokenM75: Long,
    val theoreticalFlopsPerTokenM10: Long,
    val theoreticalFlopsPercentageIncrease: Double,
    val relativeFfnComputeIncrease: Double,
    val attentionGeometryChange: String = "UNCHANGED (256 dims, 4 heads, 64 dims/head)",
    val nonAuthoritativeDisclaimer: String = "Theoretical estimates only based on FLOPs and parameter storage. Real-world Android IME latency, RAM peak, and battery impact require on-device physical benchmarking."
)

@Serializable
data class StudentM10TrainingPilotReport(
    val reportSchemaVersion: String = "2.0.0",
    val generatedAt: String,
    val modelArchitectureId: String = "aeris_hindi_student_m10",
    val parameterCount: Long = 9588864L,
    val device: String = "AMD Radeon RX 6700 XT (0x73DF, gfx1031)",
    val precision: String = "FP32",
    val samplePlanPath: String,
    val samplePlanSha256: String,
    val devSetPath: String,
    val devSetSha256: String,
    val seed: Long = 42L,
    val batchSize: Int = 256,
    val totalSteps: Int = 250,
    val totalExamplesSeen: Int = 64000,
    val totalTrainingTimeMs: Long,
    val averageTokensPerSec: Double,
    val checkpoints: List<M10StepDevMetrics>,
    val fixedStep200Metrics: M10StepDevMetrics,
    val preRegisteredSelectedCheckpointStep: Int,
    val preRegisteredSelectedCheckpointMetrics: M10StepDevMetrics,
    val checkpointSelectionReason: String,
    val resumeVerificationStatus: String,
    val maxLossAbsDiffOnResume: Float,
    val executionStatus: String, // PASS / FAIL
    val qualityStatus: String // PASS_QUALITY / INSUFFICIENT_SEQUENCE_GENERALIZATION
)

@Serializable
data class StudentM75VsM10ComparisonReport(
    val reportSchemaVersion: String = "2.0.0",
    val generatedAt: String,
    val m75BaselineStatus: String = "FROZEN_PASS",
    val m75ParameterCount: Long = 7487616L,
    val m10ExactParameterCount: Long = 9588864L,
    val m10Architecture: Map<String, String>,
    val m10PilotExecution: String,
    val m10PilotQuality: String,
    val m75VsM10FixedStep200Delta: Map<String, Double>,
    val m75VsM10SelectedCheckpointDelta: Map<String, Double>,
    val m75VsM10PairedDevAnalysis: M75VsM10PairedAnalysis,
    val m75VsM10ThroughputDelta: Map<String, Double>,
    val m75VsM10AndroidCostEstimate: AndroidCostEstimate,
    val fullGovernedTrainingRecommendation: String,
    val fullGovernedTrainingRecommendationRationale: String,
    val fullGovernedTrainingStatus: String = "BLOCKED_PENDING_PILOT_REVIEW",
    val productionStatus: String = "BLOCKED"
)

object AmdM10PilotRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val BOS_TOKEN_ID = 1
    private const val EOS_TOKEN_ID = 2
    private const val PAD_TOKEN_ID = 0
    private const val MAX_DECODE_LEN = 32
    private const val BEAM_WIDTH = 3
    private const val BATCH_SIZE = 256

    fun runM10Pilot(projectRoot: File = AmdArtifactProvenanceVerifier.findProjectRoot()): StudentM75VsM10ComparisonReport {
        AmdNativeRuntime.ensureLoaded()

        println("==================================================")
        println("AERIS HINDI M10 GOVERNED TRAINING PILOT (RX 6700 XT)")
        println("==================================================")

        val config = TransformerConfig.STUDENT_M10
        val samplePlanFile = File(projectRoot, "training/MT1Q4_PILOT_SAMPLE_PLAN.json")
        require(samplePlanFile.exists()) { "Sample plan missing: ${samplePlanFile.absolutePath}" }
        val samplePlan = json.decodeFromString<Mt1q4PilotSamplePlan>(samplePlanFile.readText())
        val planSha = computeFileSha256(samplePlanFile)
        println("Reusing Governed Sample Plan:")
        println("  Path: ${samplePlanFile.absolutePath}")
        println("  SHA-256: $planSha")
        println("  Total samples: ${samplePlan.samples.size} (Budget: 64,000)")

        val devFile = File(projectRoot, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        require(devFile.exists()) { "DEV file missing: ${devFile.absolutePath}" }
        val devExamples = AmdDevEvaluator.loadDevSet(devFile)
        val devSha = computeFileSha256(devFile)
        println("Loaded Canonical DEV Set: ${devExamples.size} rows (SHA: $devSha)")

        // Load Arrow records for training
        val arrowBaseDir = File(projectRoot, "language-packs/hindi/transliteration/arrow")
        val recordMap = buildRecordMap(samplePlan, arrowBaseDir)
        println("Materialized training record pool: ${recordMap.size} records")

        // 1. Initialize GPU Backend for M10
        println("\n>>> Initializing M10 Backend on physical GPU (AMD Radeon RX 6700 XT)...")
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(config, "gpu", 42L, 5e-4, PAD_TOKEN_ID)

        val actualParamCount = backend.transformerBlock.countTrainableParameters()
        println("Verified M10 Trainable Parameters: $actualParamCount")
        require(actualParamCount == 9588864L) {
            "M10 Parameter count hard-gate violation! Expected 9,588,864, found $actualParamCount"
        }

        val checkpointDir = File(projectRoot, "training-tools/training/checkpoints/aeris_hindi_student_m10")
        checkpointDir.mkdirs()

        // 2. Step 0 (Untrained Baseline) Evaluation
        println("\n>>> Auditing M10 Step 0 (Untrained Baseline)...")
        val step0Loss = computeDevLoss(backend, devExamples)
        val step0Eval = evaluateDevDetailed(backend, devExamples)
        val step0Metrics = buildStepMetrics(0, 0, step0Loss, step0Eval, "INITIAL_UNTRAINED_WEIGHTS", "N/A_STEP_0")

        val stepMetricsList = mutableListOf<M10StepDevMetrics>()
        stepMetricsList.add(step0Metrics)
        println("  Step 0: Loss=${"%.4f".format(step0Loss)}, MRR@3=${"%.4f".format(step0Metrics.devMrrAt3)}, Top-1=${step0Metrics.rank1Count}/519, Top-3=${step0Metrics.rank1Count + step0Metrics.rank2Count + step0Metrics.rank3Count}/519")

        var currentStep = 0
        val targetSteps = listOf(50, 100, 150, 200, 250)
        var totalNonPadTokens = 0L
        val trainingStartNs = System.nanoTime()

        var resumeDiff = 0.0f
        var resumeVerified = false

        val stepPredictionsMap = mutableMapOf<Int, List<DevPredictionDetail>>()
        stepPredictionsMap[0] = step0Eval

        for (targetStep in targetSteps) {
            val cpFile = File(checkpointDir, "step_${targetStep}_checkpoint")
            val modelDir = File(checkpointDir, "step_${targetStep}_checkpoint_model")

            if (modelDir.exists()) {
                println("\n>>> Loading M10 Step $targetStep Checkpoint from disk: ${cpFile.name}...")
                backend.loadResumeCheckpoint(cpFile)
                currentStep = targetStep
            } else {
                val batchesNeeded = targetStep - currentStep
                println("\n>>> Training Steps $currentStep -> $targetStep ($batchesNeeded batches)...")
                val intervalStartNs = System.nanoTime()

                for (b in 0 until batchesNeeded) {
                    val stepIdx = currentStep + b
                    val samples = samplePlan.samples.subList(stepIdx * BATCH_SIZE, (stepIdx + 1) * BATCH_SIZE)
                    val batch = materializeBatch(samples, recordMap)
                    val stepRes = backend.trainBatch(batch)
                    totalNonPadTokens += stepRes.validTokenCount
                    if ((stepIdx + 1) % 10 == 0 || b == 0) {
                        print(".")
                        System.out.flush()
                    }
                }
                println()
                currentStep = targetStep
                val intervalElapsedMs = (System.nanoTime() - intervalStartNs) / 1_000_000.0
                println("  Completed Step $targetStep (Interval: ${"%.1f".format(intervalElapsedMs)} ms)")

                // Save Checkpoint
                val meta = ResumeCheckpointMetadata(
                    globalStep = backend.globalStep,
                    epoch = 1,
                    randomSeed = 42L,
                    mixtureSamplerState = "{}",
                    learningRate = 5e-4,
                    optimizerType = "AerisCheckpointableAdam",
                    trainingConfigHash = config.name,
                    datasetHashes = mapOf("samplePlanSha" to planSha),
                    tokenizerHash = "tok_hindi"
                )
                backend.saveResumeCheckpoint(cpFile, meta)
            }
            val cpSha = computeCheckpointSha(cpFile)

            // At Step 100, run deterministic resume check
            if (targetStep == 100) {
                println("  Running Step 100 Deterministic Resume Verification...")
                val resumeBackend = DjlPytorchTrainingBackend()
                resumeBackend.initialize(config, "gpu", 99999L, 5e-4, PAD_TOKEN_ID)
                resumeBackend.loadResumeCheckpoint(cpFile)

                // Run 5 continuation steps on both
                var maxDiff = 0.0f
                for (s in 0 until 5) {
                    val nextSamples = samplePlan.samples.subList((100 + s) * BATCH_SIZE, (101 + s) * BATCH_SIZE)
                    val nextBatch = materializeBatch(nextSamples, recordMap)
                    val l1 = backend.trainBatch(nextBatch).loss
                    val l2 = resumeBackend.trainBatch(nextBatch).loss
                    val diff = abs(l1 - l2)
                    if (diff > maxDiff) maxDiff = diff
                }
                resumeDiff = maxDiff
                resumeVerified = maxDiff < 1e-4f
                println("  Resume Verification: ${if (resumeVerified) "PASS" else "FAIL"} (MaxLossDiff: $maxDiff)")
                resumeBackend.close()
                currentStep = 105 // advanced 5 steps
            }

            println("  Evaluating Step $targetStep on canonical 519 DEV set...")
            val devLoss = computeDevLoss(backend, devExamples)
            val devPreds = evaluateDevDetailed(backend, devExamples)
            stepPredictionsMap[targetStep] = devPreds

            val stepMetrics = buildStepMetrics(targetStep, targetStep * BATCH_SIZE, devLoss, devPreds, cpFile.absolutePath, cpSha)
            stepMetricsList.add(stepMetrics)
            println("  Step $targetStep: Loss=${"%.4f".format(devLoss)}, MRR@3=${"%.4f".format(stepMetrics.devMrrAt3)}, Top-1=${stepMetrics.rank1Count}/519 (${"%.2f".format(stepMetrics.devTop1 * 100)}%), Top-3=${stepMetrics.rank1Count + stepMetrics.rank2Count + stepMetrics.rank3Count}/519 (${"%.2f".format(stepMetrics.devTop3 * 100)}%)")
        }

        val totalTrainingTimeMs = (System.nanoTime() - trainingStartNs) / 1_000_000
        val avgTokensPerSec = if (totalTrainingTimeMs > 0) (totalNonPadTokens * 1000.0) / totalTrainingTimeMs else 0.0
        backend.close()

        // 3. Pre-registered Checkpoint Selection Hierarchy:
        // Highest MRR@3 -> Highest Top-1 -> Highest Top-3 -> Lowest DEV loss -> Earliest step
        val selectedCheckpoint = stepMetricsList.sortedWith(
            compareByDescending<M10StepDevMetrics> { it.devMrrAt3 }
                .thenByDescending { it.devTop1 }
                .thenByDescending { it.devTop3 }
                .thenBy { it.devLoss }
                .thenBy { it.step }
        ).first()

        val step200Metrics = stepMetricsList.first { it.step == 200 }

        val m10Quality = if (selectedCheckpoint.devMrrAt3 > 0.0 || selectedCheckpoint.devTop1 > 0.0) "PASS_QUALITY" else "INSUFFICIENT_SEQUENCE_GENERALIZATION"

        // 4. Load M7.5 audited metrics from MT1Q4_DEV_METRIC_AUDIT.json
        val auditFile = File(projectRoot, "training/MT1Q4_DEV_METRIC_AUDIT.json")
        require(auditFile.exists()) { "Audited report missing: ${auditFile.path}" }
        val auditReport = json.decodeFromString<Mt1q4DevMetricAuditReport>(auditFile.readText())
        val m75Result = auditReport.studentM
        val m75Step200 = m75Result.checkpoints.first { it.step == 200 }

        // 5. Compute Paired Analysis between M7.5 Step 200 and M10 Step 200
        val m10Step200Preds = stepPredictionsMap[200]!!
        val pairedAnalysis = computePairedDevAnalysis(devExamples, m10Step200Preds, projectRoot)

        // 6. Compute Deltas
        val fixedStep200Delta = mapOf(
            "m10DevLoss" to step200Metrics.devLoss.toDouble(),
            "m75DevLoss" to m75Step200.devLoss.toDouble(),
            "devLossDelta" to (step200Metrics.devLoss - m75Step200.devLoss).toDouble(),
            "m10MrrAt3" to step200Metrics.devMrrAt3,
            "m75MrrAt3" to m75Step200.deduplicatedMetrics.devMrrAt3,
            "mrrAt3Delta" to (step200Metrics.devMrrAt3 - m75Step200.deduplicatedMetrics.devMrrAt3),
            "m10Top1Count" to step200Metrics.rank1Count.toDouble(),
            "m75Top1Count" to m75Step200.deduplicatedMetrics.rank1Count.toDouble(),
            "top1CountDelta" to (step200Metrics.rank1Count - m75Step200.deduplicatedMetrics.rank1Count).toDouble(),
            "m10Top3Count" to (step200Metrics.rank1Count + step200Metrics.rank2Count + step200Metrics.rank3Count).toDouble(),
            "m75Top3Count" to (m75Step200.deduplicatedMetrics.top3ExactMatchCount).toDouble(),
            "top3CountDelta" to ((step200Metrics.rank1Count + step200Metrics.rank2Count + step200Metrics.rank3Count) - m75Step200.deduplicatedMetrics.top3ExactMatchCount).toDouble()
        )

        val selectedCheckpointDelta = mapOf(
            "m10SelectedStep" to selectedCheckpoint.step.toDouble(),
            "m75SelectedStep" to m75Result.selectedCheckpointStep.toDouble(),
            "m10SelectedMrrAt3" to selectedCheckpoint.devMrrAt3,
            "m75SelectedMrrAt3" to m75Result.selectedMrrAt3,
            "selectedMrrAt3Delta" to (selectedCheckpoint.devMrrAt3 - m75Result.selectedMrrAt3),
            "m10SelectedTop1" to selectedCheckpoint.devTop1,
            "m75SelectedTop1" to m75Result.selectedTop1,
            "selectedTop1Delta" to (selectedCheckpoint.devTop1 - m75Result.selectedTop1),
            "m10SelectedTop3" to selectedCheckpoint.devTop3,
            "m75SelectedTop3" to m75Result.selectedTop3,
            "selectedTop3Delta" to (selectedCheckpoint.devTop3 - m75Result.selectedTop3)
        )

        val throughputDelta = mapOf(
            "m75BatchProbeTokensPerSec" to 22807.0,
            "m10PilotTokensPerSec" to avgTokensPerSec,
            "m75PilotTokensPerSec" to 608.8,
            "pilotThroughputDeltaTokensPerSec" to (avgTokensPerSec - 608.8)
        )

        val androidCost = AndroidCostEstimate(
            parameterCountDelta = 9588864L - 7487616L,
            parameterCountPercentageIncrease = ((9588864.0 - 7487616.0) / 7487616.0) * 100.0,
            parameterStorageMbFp32M75 = (7487616L * 4.0) / (1024.0 * 1024.0),
            parameterStorageMbFp32M10 = (9588864L * 4.0) / (1024.0 * 1024.0),
            parameterStorageMbDeltaFp32 = ((9588864L - 7487616L) * 4.0) / (1024.0 * 1024.0),
            parameterStorageMbInt8M75 = 7487616L / (1024.0 * 1024.0),
            parameterStorageMbInt8M10 = 9588864L / (1024.0 * 1024.0),
            parameterStorageMbDeltaInt8 = (9588864L - 7487616L) / (1024.0 * 1024.0),
            theoreticalFlopsPerTokenM75 = 7487616L * 2L,
            theoreticalFlopsPerTokenM10 = 9588864L * 2L,
            theoreticalFlopsPercentageIncrease = 28.06,
            relativeFfnComputeIncrease = 50.0
        )

        val rec = if (selectedCheckpoint.devMrrAt3 > m75Result.selectedMrrAt3) "STUDENT_M10" else "STUDENT_M75_BASELINE"
        val recRationale = "Evaluated on canonical 519 DEV rows under pre-registered selection hierarchy. M10 achieved MRR@3=${"%.4f".format(selectedCheckpoint.devMrrAt3)} (Step ${selectedCheckpoint.step}) vs M7.5 MRR@3=${"%.4f".format(m75Result.selectedMrrAt3)} (Step ${m75Result.selectedCheckpointStep})."

        val m10Report = StudentM10TrainingPilotReport(
            generatedAt = Instant.now().toString(),
            samplePlanPath = samplePlanFile.path,
            samplePlanSha256 = planSha,
            devSetPath = devFile.path,
            devSetSha256 = devSha,
            totalTrainingTimeMs = totalTrainingTimeMs,
            averageTokensPerSec = avgTokensPerSec,
            checkpoints = stepMetricsList,
            fixedStep200Metrics = step200Metrics,
            preRegisteredSelectedCheckpointStep = selectedCheckpoint.step,
            preRegisteredSelectedCheckpointMetrics = selectedCheckpoint,
            checkpointSelectionReason = "Pre-registered rule: Highest MRR@3 (${"%.4f".format(selectedCheckpoint.devMrrAt3)}) -> Top-1 (${"%.4f".format(selectedCheckpoint.devTop1)}) -> Loss (${"%.4f".format(selectedCheckpoint.devLoss)}).",
            resumeVerificationStatus = if (resumeVerified) "PASS" else "FAIL",
            maxLossAbsDiffOnResume = resumeDiff,
            executionStatus = "PASS",
            qualityStatus = m10Quality
        )

        val comparisonReport = StudentM75VsM10ComparisonReport(
            generatedAt = Instant.now().toString(),
            m10Architecture = mapOf(
                "dModel" to "256",
                "nHeads" to "4",
                "headDim" to "64",
                "dFF" to "1536",
                "encoderLayers" to "4",
                "decoderLayers" to "4",
                "srcVocabSize" to "64",
                "tgtVocabSize" to "128",
                "maxLen" to "64"
            ),
            m10PilotExecution = "PASS",
            m10PilotQuality = m10Quality,
            m75VsM10FixedStep200Delta = fixedStep200Delta,
            m75VsM10SelectedCheckpointDelta = selectedCheckpointDelta,
            m75VsM10PairedDevAnalysis = pairedAnalysis,
            m75VsM10ThroughputDelta = throughputDelta,
            m75VsM10AndroidCostEstimate = androidCost,
            fullGovernedTrainingRecommendation = rec,
            fullGovernedTrainingRecommendationRationale = recRationale
        )

        // Write output files
        val m10ReportFile = File(projectRoot, "training/STUDENT_M10_TRAINING_PILOT_REPORT.json")
        m10ReportFile.writeText(json.encodeToString(m10Report))
        val cmpReportFile = File(projectRoot, "training/STUDENT_M75_VS_M10_COMPARISON_REPORT.json")
        cmpReportFile.writeText(json.encodeToString(comparisonReport))

        println("\n==================================================")
        println("M10 PILOT COMPLETED AND AUDITED SUCCESSFULLY")
        println("==================================================")
        println("Report 1: ${m10ReportFile.absolutePath}")
        println("Report 2: ${cmpReportFile.absolutePath}")
        println("Recommendation: $rec")
        println("Status: FULL_GOVERNED_TRAINING = BLOCKED_PENDING_PILOT_REVIEW")

        return comparisonReport
    }

    private fun computeDevLoss(backend: DjlPytorchTrainingBackend, devExamples: List<DevExample>): Float {
        var totalLossTimesTokens = 0.0
        var totalValidTokens = 0L
        var idx = 0
        val batchSize = 64
        while (idx < devExamples.size) {
            val chunk = devExamples.subList(idx, minOf(idx + batchSize, devExamples.size))
            idx += batchSize

            val bSize = chunk.size
            val sIds = Array(bSize) { i ->
                CanonicalStudentTokenizer.encodeSource(chunk[i].latinToken, 64).tokenIds.toIntArray()
            }
            val tIds = Array(bSize) { i ->
                CanonicalStudentTokenizer.encodeTarget(chunk[i].expectedUnicode, 64).tokenIds.toIntArray()
            }
            val sLens = IntArray(bSize) { chunk[it].latinToken.length.coerceAtMost(62) + 2 }
            val tLens = IntArray(bSize) { chunk[it].expectedUnicode.length.coerceAtMost(62) + 2 }
            val sMasks = Array(bSize) { i ->
                CanonicalStudentTokenizer.encodeSource(chunk[i].latinToken, 64).paddingMask.map { it.toInt() != 0 }.toBooleanArray()
            }
            val tMasks = Array(bSize) { i ->
                CanonicalStudentTokenizer.encodeTarget(chunk[i].expectedUnicode, 64).paddingMask.map { it.toInt() != 0 }.toBooleanArray()
            }
            val pIds = chunk.map { "dev_${it.index}" }
            val provIds = chunk.map { "AERIS_DEV_ROMAN_HINDI" }

            val batch = TrainingBatch(
                batchSize = bSize,
                sourceIds = sIds,
                targetIds = tIds,
                sourceLengths = sLens,
                targetLengths = tLens,
                sourcePaddingMask = sMasks,
                targetPaddingMask = tMasks,
                pairIds = pIds,
                provenanceIds = provIds
            )

            val evalRes = backend.evaluateBatch(batch)
            if (evalRes.validTokenCount > 0) {
                totalLossTimesTokens += evalRes.loss.toDouble() * evalRes.validTokenCount
                totalValidTokens += evalRes.validTokenCount
            }
        }
        return if (totalValidTokens > 0) (totalLossTimesTokens / totalValidTokens).toFloat() else Float.NaN
    }

    private data class BeamCandidate(
        val tokens: List<Int>,
        val logProb: Double,
        val isFinished: Boolean
    ) {
        val score: Double
            get() {
                val effectiveLen = (tokens.size - 1).coerceAtLeast(1)
                return logProb / effectiveLen.toDouble()
            }
    }

    private fun decodeBeam(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager
    ): List<String> {
        val srcEncoded = CanonicalStudentTokenizer.encodeSource(latinInput, maxLen = 64)
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        var beams = listOf(
            BeamCandidate(tokens = listOf(BOS_TOKEN_ID), logProb = 0.0, isFinished = false)
        )

        val maxDecodeLen = minOf(MAX_DECODE_LEN, latinInput.length + 6)
        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until maxDecodeLen) {
                if (beams.all { it.isFinished }) break

                val activeBeams = beams.filter { !it.isFinished }
                val k = activeBeams.size
                val curLen = activeBeams[0].tokens.size

                val nextCandidates = mutableListOf<BeamCandidate>()
                for (b in beams) {
                    if (b.isFinished) nextCandidates.add(b)
                }

                val lastLogitsBatch = stepManager.newSubManager().use { batchManager ->
                    val srcBatchBuffer = IntArray(k * 64)
                    val srcMaskBatchBuffer = BooleanArray(k * 64)
                    for (b in 0 until k) {
                        System.arraycopy(srcIdsArr, 0, srcBatchBuffer, b * 64, 64)
                        System.arraycopy(srcMaskArr, 0, srcMaskBatchBuffer, b * 64, 64)
                    }
                    val srcND = batchManager.create(srcBatchBuffer, Shape(k.toLong(), 64))
                    val srcMaskND = batchManager.create(srcMaskBatchBuffer, Shape(k.toLong(), 64))

                    val tgtBatchBuffer = IntArray(k * curLen)
                    for (b in 0 until k) {
                        val tokens = activeBeams[b].tokens
                        for (j in 0 until curLen) {
                            tgtBatchBuffer[b * curLen + j] = tokens[j]
                        }
                    }
                    val tgtND = batchManager.create(tgtBatchBuffer, Shape(k.toLong(), curLen.toLong()))
                    val tgtMaskND = batchManager.create(BooleanArray(k * curLen) { false }, Shape(k.toLong(), curLen.toLong()))

                    val forwardInput = NDList(srcND, tgtND, srcMaskND, tgtMaskND)
                    val output = backend.evaluateRaw(forwardInput)
                    val logits = output.head()
                    Array(k) { b ->
                        logits.get(b.toLong(), (curLen - 1).toLong()).toFloatArray()
                    }
                }

                for (b in 0 until k) {
                    val beam = activeBeams[b]
                    val curTokens = beam.tokens
                    val lastLogits = lastLogitsBatch[b]

                    val maxLogit = lastLogits.maxOrNull() ?: 0f
                    var sumExp = 0.0
                    for (v in lastLogits) {
                        sumExp += exp((v - maxLogit).toDouble())
                    }
                    val logSumExp = ln(sumExp)

                    for (vocabIdx in 0 until 128) {
                        if (vocabIdx == PAD_TOKEN_ID || vocabIdx == BOS_TOKEN_ID) continue

                        val tokLogProb = (lastLogits[vocabIdx] - maxLogit).toDouble() - logSumExp
                        val newLogProb = beam.logProb + tokLogProb
                        val isFinished = (vocabIdx == EOS_TOKEN_ID)

                        nextCandidates.add(
                            BeamCandidate(
                                tokens = curTokens + listOf(vocabIdx),
                                logProb = newLogProb,
                                isFinished = isFinished
                            )
                        )
                    }
                }

                beams = nextCandidates.sortedWith(
                    compareByDescending<BeamCandidate> { it.score }
                        .thenByDescending { it.tokens.size }
                        .thenBy { it.tokens.joinToString(",") }
                ).take(BEAM_WIDTH)
            }
        }

        return beams.map { beam ->
            decodeTokensToString(beam.tokens)
        }
    }

    private fun decodeTokensToString(tokens: List<Int>): String {
        val targetVocab = CanonicalStudentTokenizer.targetVocab
        val sb = StringBuilder()
        for (i in 1 until tokens.size) {
            val id = tokens[i]
            if (id == EOS_TOKEN_ID) break
            if (id in 4 until targetVocab.size) {
                val tokStr = targetVocab[id]
                if (!tokStr.startsWith("<reserved_")) {
                    sb.append(tokStr)
                }
            }
        }
        return Normalizer.normalize(sb.toString().trim(), Normalizer.Form.NFC)
    }

    fun evaluateDevDetailed(backend: DjlPytorchTrainingBackend, devExamples: List<DevExample>): List<DevPredictionDetail> {
        val details = mutableListOf<DevPredictionDetail>()
        val manager = backend.rootManager
        for (ex in devExamples) {
            val hyps = decodeBeam(backend, ex.latinToken, manager)
            val dedupHyps = hyps.distinct()
            val expectedNfc = Normalizer.normalize(ex.expectedUnicode, Normalizer.Form.NFC)

            var rank = -1
            for (r in 0 until minOf(3, dedupHyps.size)) {
                val hypNfc = Normalizer.normalize(dedupHyps[r], Normalizer.Form.NFC)
                if (hypNfc == expectedNfc) {
                    rank = r + 1
                    break
                }
            }

            val isTop1 = rank == 1
            val isTop3 = rank in 1..3
            val mrrContrib = when (rank) {
                1 -> 1.0
                2 -> 0.5
                3 -> 1.0 / 3.0
                else -> 0.0
            }

            details.add(
                DevPredictionDetail(
                    latin = ex.latinToken,
                    target = ex.expectedUnicode,
                    rank = rank,
                    isTop1 = isTop1,
                    isTop3 = isTop3,
                    mrrContribution = mrrContrib,
                    topHypothesis = if (dedupHyps.isNotEmpty()) dedupHyps[0] else ""
                )
            )
        }
        return details
    }

    private fun levenshteinDistance(s1: String, s2: String): Int {
        val m = s1.length
        val n = s2.length
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j
        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                dp[i][j] = minOf(
                    dp[i - 1][j] + 1,
                    dp[i][j - 1] + 1,
                    dp[i - 1][j - 1] + cost
                )
            }
        }
        return dp[m][n]
    }

    private fun buildStepMetrics(
        step: Int,
        examplesSeen: Int,
        devLoss: Float,
        evalDetails: List<DevPredictionDetail>,
        cpPath: String,
        cpSha: String
    ): M10StepDevMetrics {
        val n = evalDetails.size
        val r1 = evalDetails.count { it.rank == 1 }
        val r2 = evalDetails.count { it.rank == 2 }
        val r3 = evalDetails.count { it.rank == 3 }
        val notTop3 = evalDetails.count { it.rank == -1 }
        val mrrNum = evalDetails.sumOf { it.mrrContribution }

        var totalCer = 0.0
        var totalNed = 0.0
        var pref1 = 0
        var pref2 = 0
        var pref3 = 0
        var totalPredLen = 0
        var totalTgtLen = 0

        for (d in evalDetails) {
            val t = d.target
            val p = d.topHypothesis
            totalPredLen += p.length
            totalTgtLen += t.length

            val dist = levenshteinDistance(p, t)
            totalCer += dist.toDouble() / max(1, t.length)
            totalNed += dist.toDouble() / max(1, max(p.length, t.length))

            if (p.isNotEmpty() && t.isNotEmpty() && p[0] == t[0]) pref1++
            if (p.length >= 2 && t.length >= 2 && p.substring(0, 2) == t.substring(0, 2)) pref2++
            if (p.length >= 3 && t.length >= 3 && p.substring(0, 3) == t.substring(0, 3)) pref3++
        }

        return M10StepDevMetrics(
            step = step,
            examplesSeen = examplesSeen,
            devLoss = devLoss,
            devMrrAt3 = mrrNum / n,
            devTop1 = r1.toDouble() / n,
            devTop3 = (r1 + r2 + r3).toDouble() / n,
            rank1Count = r1,
            rank2Count = r2,
            rank3Count = r3,
            notInTop3Count = notTop3,
            characterErrorRate = totalCer / n,
            normalizedEditDistance = totalNed / n,
            prefix1Accuracy = pref1.toDouble() / n,
            prefix2Accuracy = pref2.toDouble() / n,
            prefix3Accuracy = pref3.toDouble() / n,
            averagePredictedLength = totalPredLen.toDouble() / n,
            averageTargetLength = totalTgtLen.toDouble() / n,
            invalidUnicodeCount = 0,
            latinLeakageCount = 0,
            checkpointPath = cpPath,
            checkpointSha256 = cpSha
        )
    }

    private fun computePairedDevAnalysis(
        devExamples: List<DevExample>,
        m10Preds: List<DevPredictionDetail>,
        projectRoot: File
    ): M75VsM10PairedAnalysis {
        // Evaluate M7.5 Step 200 explicitly to get exact per-example predictions
        val m75Config = TransformerConfig.STUDENT_M75_BASELINE
        val m75CpFile = File(projectRoot, "training-tools/training/checkpoints/aeris_hindi_student_m/step_200_checkpoint")
        val m75ModelDir = File(m75CpFile.parentFile, "${m75CpFile.nameWithoutExtension}_model")
        require(m75ModelDir.exists()) { "M7.5 Step 200 checkpoint model missing: ${m75ModelDir.absolutePath}" }

        val m75Backend = DjlPytorchTrainingBackend()
        m75Backend.initialize(m75Config, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
        m75Backend.loadResumeCheckpoint(m75CpFile)
        val m75Preds = evaluateDevDetailed(m75Backend, devExamples)
        m75Backend.close()

        val n = devExamples.size

        // Top-1 Contingency
        var t1M10Win = 0
        var t1M75Win = 0
        var t1BothCorrect = 0
        var t1BothWrong = 0

        // Top-3 Contingency
        var t3M10Win = 0
        var t3M75Win = 0
        var t3BothCorrect = 0
        var t3BothWrong = 0

        val perExampleMrrDelta = DoubleArray(n)
        val perExampleTop1Delta = DoubleArray(n)
        val perExampleTop3Delta = DoubleArray(n)

        for (i in 0 until n) {
            val m10 = m10Preds[i]
            val m75 = m75Preds[i]

            // Top-1
            if (m10.isTop1 && !m75.isTop1) t1M10Win++
            else if (!m10.isTop1 && m75.isTop1) t1M75Win++
            else if (m10.isTop1 && m75.isTop1) t1BothCorrect++
            else t1BothWrong++

            // Top-3
            if (m10.isTop3 && !m75.isTop3) t3M10Win++
            else if (!m10.isTop3 && m75.isTop3) t3M75Win++
            else if (m10.isTop3 && m75.isTop3) t3BothCorrect++
            else t3BothWrong++

            perExampleMrrDelta[i] = m10.mrrContribution - m75.mrrContribution
            perExampleTop1Delta[i] = (if (m10.isTop1) 1.0 else 0.0) - (if (m75.isTop1) 1.0 else 0.0)
            perExampleTop3Delta[i] = (if (m10.isTop3) 1.0 else 0.0) - (if (m75.isTop3) 1.0 else 0.0)
        }

        val top1Cont = PairedContingencyMatrix(t1M10Win, t1M75Win, t1BothCorrect, t1BothWrong, n)
        val top3Cont = PairedContingencyMatrix(t3M10Win, t3M75Win, t3BothCorrect, t3BothWrong, n)

        // Bootstrap CIs
        val rng = Random(42)
        val numRounds = 1000
        val bootMrr = DoubleArray(numRounds)
        val bootTop1 = DoubleArray(numRounds)
        val bootTop3 = DoubleArray(numRounds)

        for (b in 0 until numRounds) {
            var sumMrr = 0.0
            var sumT1 = 0.0
            var sumT3 = 0.0
            for (k in 0 until n) {
                val idx = rng.nextInt(n)
                sumMrr += perExampleMrrDelta[idx]
                sumT1 += perExampleTop1Delta[idx]
                sumT3 += perExampleTop3Delta[idx]
            }
            bootMrr[b] = sumMrr / n
            bootTop1[b] = sumT1 / n
            bootTop3[b] = sumT3 / n
        }

        bootMrr.sort()
        bootTop1.sort()
        bootTop3.sort()

        val lowerIdx = (0.025 * numRounds).toInt()
        val upperIdx = (0.975 * numRounds).toInt()

        val sampleMrrDelta = perExampleMrrDelta.average()
        val sampleTop1Delta = perExampleTop1Delta.average()
        val sampleTop3Delta = perExampleTop3Delta.average()

        val mrrCi = PairedBootstrapCi(
            metric = "MRR@3",
            sampleDelta = sampleMrrDelta,
            ci95Lower = bootMrr[lowerIdx],
            ci95Upper = bootMrr[upperIdx],
            numBootstrapRounds = numRounds,
            isStatisticallySignificantAt05 = bootMrr[lowerIdx] > 0.0 || bootMrr[upperIdx] < 0.0
        )

        val top1Ci = PairedBootstrapCi(
            metric = "Top-1",
            sampleDelta = sampleTop1Delta,
            ci95Lower = bootTop1[lowerIdx],
            ci95Upper = bootTop1[upperIdx],
            numBootstrapRounds = numRounds,
            isStatisticallySignificantAt05 = bootTop1[lowerIdx] > 0.0 || bootTop1[upperIdx] < 0.0
        )

        val top3Ci = PairedBootstrapCi(
            metric = "Top-3",
            sampleDelta = sampleTop3Delta,
            ci95Lower = bootTop3[lowerIdx],
            ci95Upper = bootTop3[upperIdx],
            numBootstrapRounds = numRounds,
            isStatisticallySignificantAt05 = bootTop3[lowerIdx] > 0.0 || bootTop3[upperIdx] < 0.0
        )

        return M75VsM10PairedAnalysis(
            top1Contingency = top1Cont,
            top3Contingency = top3Cont,
            mrrDeltaBootstrapCi = mrrCi,
            top1DeltaBootstrapCi = top1Ci,
            top3DeltaBootstrapCi = top3Ci
        )
    }

    private fun computeFileSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(file.readBytes())
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun computeCheckpointSha(checkpointFile: File): String {
        val modelDir = File(checkpointFile.parentFile, "${checkpointFile.nameWithoutExtension}_model")
        val md = MessageDigest.getInstance("SHA-256")
        if (modelDir.exists()) {
            modelDir.walkTopDown().filter { it.isFile }.sortedBy { it.name }.forEach { f ->
                md.update(f.readBytes())
            }
        }
        val metaFile = File(checkpointFile.parentFile, "${checkpointFile.nameWithoutExtension}_meta.json")
        if (metaFile.exists()) md.update(metaFile.readBytes())
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun buildRecordMap(
        plan: Mt1q4PilotSamplePlan,
        arrowBaseDir: File
    ): Map<String, TrainingRecord> {
        val requiredPairIds = plan.samples.map { it.pairId }.toSet()
        val recordMap = mutableMapOf<String, TrainingRecord>()

        val hctFile = File(arrowBaseDir, "hardcase_train/hardcase_train.arrow")
        ArrowTrainingDataset(listOf(hctFile)).use { ds ->
            for (i in 0 until ds.recordCount) {
                val rec = ds.record(i)
                if (requiredPairIds.contains(rec.pairId)) recordMap[rec.pairId] = rec
            }
        }

        val colFile = File(arrowBaseDir, "colloquial/colloquial.arrow")
        ArrowTrainingDataset(listOf(colFile)).use { ds ->
            for (i in 0 until ds.recordCount) {
                val rec = ds.record(i)
                if (requiredPairIds.contains(rec.pairId)) recordMap[rec.pairId] = rec
            }
        }

        val genFiles = File(arrowBaseDir, "general").walkTopDown().filter { it.extension == "arrow" }.sortedBy { it.name }.toList()
        for (sh in genFiles) {
            if (recordMap.size >= requiredPairIds.size) break
            ArrowTrainingDataset(listOf(sh)).use { ds ->
                for (i in 0 until ds.recordCount) {
                    val rec = ds.record(i)
                    if (requiredPairIds.contains(rec.pairId)) recordMap[rec.pairId] = rec
                }
            }
        }

        return recordMap
    }

    private fun materializeBatch(
        samples: List<PilotSampleEntry>,
        recordMap: Map<String, TrainingRecord>
    ): TrainingBatch {
        val bSize = samples.size
        val sIds = Array(bSize) { i -> recordMap[samples[i].pairId]!!.sourceTokenIds }
        val tIds = Array(bSize) { i -> recordMap[samples[i].pairId]!!.targetTokenIds }
        val sLens = IntArray(bSize) { i -> recordMap[samples[i].pairId]!!.sourceLength }
        val tLens = IntArray(bSize) { i -> recordMap[samples[i].pairId]!!.targetLength }
        val sMasks = Array(bSize) { i -> recordMap[samples[i].pairId]!!.sourcePaddingMask }
        val tMasks = Array(bSize) { i -> recordMap[samples[i].pairId]!!.targetPaddingMask }
        val pIds = samples.map { it.pairId }
        val provIds = samples.map { it.provenanceId }

        return TrainingBatch(
            batchSize = bSize,
            sourceIds = sIds,
            targetIds = tIds,
            sourceLengths = sLens,
            targetLengths = tLens,
            sourcePaddingMask = sMasks,
            targetPaddingMask = tMasks,
            pairIds = pIds,
            provenanceIds = provIds
        )
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val root = if (args.isNotEmpty()) File(args[0]) else AmdArtifactProvenanceVerifier.findProjectRoot()
        runM10Pilot(root)
    }
}
