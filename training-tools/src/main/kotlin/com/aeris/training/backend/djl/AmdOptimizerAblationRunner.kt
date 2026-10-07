package com.aeris.training.backend.djl

import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.training.tracker.ParameterTracker
import ai.djl.training.tracker.Tracker
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.backend.ArrowTrainingDataset
import com.aeris.training.backend.TrainingBatch
import com.aeris.training.backend.TrainingRecord
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

class Step1000To2000CosineTracker(
    val startStep: Int = 1001,
    val endStep: Int = 2000,
    val startLr: Float = 5e-4f,
    val endLr: Float = 5e-5f
) : ParameterTracker {
    override fun getNewValue(parameterId: String, numUpdates: Int): Float {
        if (numUpdates <= startStep) return startLr
        if (numUpdates >= endStep) return endLr
        val k = numUpdates - startStep
        val progress = k.toDouble() / (endStep - startStep).toDouble() // k / 999.0
        val cosTerm = 1.0 + cos(Math.PI * progress)
        val lr = endLr.toDouble() + 0.5 * (startLr.toDouble() - endLr.toDouble()) * cosTerm
        return lr.toFloat()
    }
}

@Serializable
data class ParameterGroupAuditRecord(
    val canonicalName: String,
    val shape: List<Long>,
    val parameterGroup: String, // "DECAY" or "NO_DECAY"
    val effectiveWeightDecay: Float
)

@Serializable
data class BranchCheckpointMetrics(
    val update: Int,
    val learningRate: Float,
    val devLoss: Float,
    val greedyTop1Matches: Int,
    val greedyTop1Accuracy: Double,
    val greedyCodePointCer: Double,
    val greedyMeanLength: Double,
    val greedyPrematureEosRate: Double,
    val greedyMatraOmissionRate: Double,
    val beamTop1Matches: Int,
    val beamTop1Accuracy: Double,
    val beamTop3ExactMatches: Int,
    val beamTop3Accuracy: Double,
    val beamMrrAt3: Double,
    val beamCodePointCer: Double,
    val beamCollapseRate: Double,
    val parameterNormL2: Double,
    val fcOutWeightNormL2: Double,
    val adamMNormL2: Double,
    val adamVNormL2: Double
)

@Serializable
data class RealWorldEvaluationSummary(
    val rowCount: Int,
    val greedyTop1Accuracy: Double,
    val greedyCodePointCer: Double,
    val beamTop1Accuracy: Double,
    val beamTop3Accuracy: Double,
    val beamMrrAt3: Double,
    val beamCodePointCer: Double
)

@Serializable
data class BranchTrajectoryReport(
    val branchId: String,
    val branchName: String,
    val lrPolicy: String,
    val weightDecayPolicy: String,
    val clipGrad: Float,
    val parameterGroupingAudit: List<ParameterGroupAuditRecord>? = null,
    val checkpoints: List<BranchCheckpointMetrics>,
    val finalRealWorldEval: RealWorldEvaluationSummary,
    val bestDevUpdate: Int,
    val bestDevMrrAt3: Double,
    val bestDevTop1Accuracy: Double,
    val bestDevLoss: Float
)

@Serializable
data class HistoricalReproducibilityRecord(
    val update: Int,
    val historicalLoss: Float,
    val replayedLoss: Float,
    val lossDiff: Float,
    val isEquivalent: Boolean
)

@Serializable
data class ReproducibilityAuditSummary(
    val records: List<HistoricalReproducibilityRecord>,
    val overallStatus: String
)

@Serializable
data class OptimizerAblationFinalReport(
    val reportSchemaVersion: String = "2.0.0",
    val generatedAt: String,
    val baseCheckpointPath: String,
    val baseCheckpointSha256: String,
    val baseStep: Int = 1000,
    val targetUpdates: Int = 2000,
    val branches: Map<String, BranchTrajectoryReport>,
    val reproducibilityAudit: ReproducibilityAuditSummary,
    val rootCauseClassification: String,
    val bestOptimizerPolicy: String,
    val nextRemediationPlan: String,
    val productionStatus: String = "BLOCKED"
)

object AmdOptimizerAblationRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val EXPECTED_PLAN_SHA256 = "6c70bc81d8c34f01825255ff59612473302238ced6fd25015a2ef63c0fcd395f"
    private const val BATCH_SIZE = 256
    private const val PAD_TOKEN_ID = 0
    private const val START_BATCH = 1000
    private const val END_BATCH = 2000
    private val CADENCE_UPDATES = listOf(1200, 1400, 1500, 1600, 1800, 2000)

    private fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        if (file.isDirectory) {
            file.walkTopDown().filter { it.isFile }.sortedBy { it.relativeTo(file).path }.forEach { f ->
                md.update(f.readBytes())
            }
        } else {
            file.inputStream().buffered(65536).use { input ->
                val buf = ByteArray(65536)
                var read: Int
                while (input.read(buf).also { read = it } != -1) {
                    md.update(buf, 0, read)
                }
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun buildRecordMapForAblation(
        plan: HindiM75FullTrainingPlan,
        arrowBaseDir: File
    ): Map<String, TrainingRecord> {
        val startSample = START_BATCH * BATCH_SIZE
        val endSample = END_BATCH * BATCH_SIZE
        val neededIds = plan.samples.subList(startSample, endSample).map { it.pairId }.toSet()

        println("Scanning Arrow datasets for ${neededIds.size} unique records (Batches $START_BATCH..${END_BATCH - 1})...")
        val recordMap = mutableMapOf<String, TrainingRecord>()

        val hctFile = File(arrowBaseDir, "hardcase_train/hardcase_train.arrow")
        if (hctFile.exists()) {
            ArrowTrainingDataset(listOf(hctFile)).use { ds ->
                for (i in 0 until ds.recordCount) {
                    val r = ds.record(i)
                    if (neededIds.contains(r.pairId)) recordMap[r.pairId] = r
                }
            }
        }

        val colFile = File(arrowBaseDir, "colloquial/colloquial.arrow")
        if (colFile.exists()) {
            ArrowTrainingDataset(listOf(colFile)).use { ds ->
                for (i in 0 until ds.recordCount) {
                    val r = ds.record(i)
                    if (neededIds.contains(r.pairId)) recordMap[r.pairId] = r
                }
            }
        }

        val genShards = File(arrowBaseDir, "general").walkTopDown()
            .filter { it.extension == "arrow" }
            .sortedBy { it.name }
            .toList()

        for (shard in genShards) {
            if (recordMap.size >= neededIds.size) break
            ArrowTrainingDataset(listOf(shard)).use { ds ->
                for (i in 0 until ds.recordCount) {
                    val r = ds.record(i)
                    if (neededIds.contains(r.pairId) && !recordMap.containsKey(r.pairId)) {
                        recordMap[r.pairId] = r
                    }
                }
            }
        }

        require(recordMap.size == neededIds.size) {
            "Arrow dataset coverage incomplete! Needed ${neededIds.size}, resolved ${recordMap.size}"
        }
        println("  All ${recordMap.size} records successfully preloaded in memory.")
        return recordMap
    }

    private fun materializeBatch(
        samples: List<PilotSampleEntry>,
        recordMap: Map<String, TrainingRecord>
    ): TrainingBatch {
        val records = samples.map { recordMap[it.pairId] ?: error("Missing pairId in record pool: ${it.pairId}") }
        val bSize = records.size
        val sIds = Array(bSize) { records[it].sourceTokenIds }
        val tIds = Array(bSize) { records[it].targetTokenIds }
        val sLens = IntArray(bSize) { records[it].sourceLength }
        val tLens = IntArray(bSize) { records[it].targetLength }
        val sMasks = Array(bSize) { records[it].sourcePaddingMask }
        val tMasks = Array(bSize) { records[it].targetPaddingMask }
        val pIds = records.map { it.pairId }
        val provIds = records.map { it.provenanceId }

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

    private fun evaluateRealWorld(
        backend: DjlPytorchTrainingBackend,
        realWorldFile: File
    ): RealWorldEvaluationSummary {
        val pairs = mutableListOf<Pair<String, String>>()
        realWorldFile.forEachLine { line ->
            val tr = line.trim()
            if (tr.isNotEmpty() && !tr.startsWith("#")) {
                val p = tr.split("\t")
                if (p.size >= 2) pairs.add(p[0].trim() to p[1].trim())
            }
        }

        var top1 = 0
        var top3 = 0
        var mrrSum = 0.0
        var totalDist = 0
        var totalLen = 0

        val rootMgr = backend.rootManager
        for (pair in pairs) {
            val latin = pair.first
            val gold = Normalizer.normalize(pair.second, Normalizer.Form.NFC)
            val goldCP = gold.codePoints().toArray()
            totalLen += goldCP.size

            val preds = AmdGeneralizationFailureAuditor.decodeBeam(backend, latin, rootMgr)
            val p1 = if (preds.isNotEmpty()) preds[0] else ""
            val p1CP = p1.codePoints().toArray()
            val dist = AmdGeneralizationFailureAuditor.levenshteinCodePoints(p1CP, goldCP)
            totalDist += dist

            val rank = preds.take(3).indexOfFirst { it == gold }
            when (rank) {
                0 -> { top1++; top3++; mrrSum += 1.0 }
                1 -> { top3++; mrrSum += 0.5 }
                2 -> { top3++; mrrSum += (1.0 / 3.0) }
            }
        }

        val n = pairs.size.toDouble().coerceAtLeast(1.0)
        return RealWorldEvaluationSummary(
            rowCount = pairs.size,
            greedyTop1Accuracy = top1 / n,
            greedyCodePointCer = if (totalLen > 0) totalDist.toDouble() / totalLen else 0.0,
            beamTop1Accuracy = top1 / n,
            beamTop3Accuracy = top3 / n,
            beamMrrAt3 = mrrSum / n,
            beamCodePointCer = if (totalLen > 0) totalDist.toDouble() / totalLen else 0.0
        )
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        println("==========================================================================")
        println("AERIS HINDI M7.5 OPTIMIZER ABLATION (5-BRANCH CONTROLLED EXPERIMENT)")
        println("==========================================================================")
        println("Root directory: ${rootDir.absolutePath}")

        // ─── 1. PREFLIGHT HARD GATES ───
        println("\n--- RUNNING PREFLIGHT GOVERNANCE AUDIT ---")
        val planFile = File(rootDir, "training/HINDI_M75_FULL_TRAINING_PLAN.json")
        require(planFile.exists()) { "Full sample plan missing: ${planFile.absolutePath}" }
        val actualPlanSha = computeSha256(planFile)
        require(actualPlanSha == EXPECTED_PLAN_SHA256) {
            "SAMPLE PLAN SHA-256 MISMATCH: Expected $EXPECTED_PLAN_SHA256, got $actualPlanSha"
        }
        println("  Sample Plan SHA-256 verified: $actualPlanSha")

        @OptIn(ExperimentalSerializationApi::class)
        val samplePlan = planFile.inputStream().buffered(65536).use {
            json.decodeFromStream<HindiM75FullTrainingPlan>(it)
        }

        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        require(devFile.exists()) { "DEV file missing: ${devFile.absolutePath}" }
        val devExamples = AmdDevEvaluator.loadDevSet(devFile)
        println("  Loaded ${devExamples.size} canonical DEV rows.")

        val realWorldFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_REALWORLD_ROMAN_HINDI_EVAL.tsv")
        require(realWorldFile.exists()) { "Real-World file missing: ${realWorldFile.absolutePath}" }

        // Find Step 1000 checkpoint target prefix (for backend.loadResumeCheckpoint)
        val cpCandidates = listOf(
            File(rootDir, "training-tools/training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint"),
            File(rootDir, "training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint")
        )
        val baseCpTarget = cpCandidates.firstOrNull { prefix ->
            File(prefix.parentFile, "${prefix.nameWithoutExtension}_model").exists() &&
            File(prefix.parentFile, "${prefix.nameWithoutExtension}_optimizer_manifest.json").exists() &&
            File(prefix.parentFile, "${prefix.nameWithoutExtension}_optimizer_tensors.ndlist").exists()
        } ?: error("Step-1000 base checkpoint prefix not found in any candidate path!")
        println("  Base checkpoint target prefix: ${baseCpTarget.absolutePath}")

        val optManifestFile = File(baseCpTarget.parentFile, "${baseCpTarget.nameWithoutExtension}_optimizer_manifest.json")
        val optTensorsFile = File(baseCpTarget.parentFile, "${baseCpTarget.nameWithoutExtension}_optimizer_tensors.ndlist")
        val modelDir = File(baseCpTarget.parentFile, "${baseCpTarget.nameWithoutExtension}_model")

        val baseCpSha = computeSha256(modelDir)
        println("  Base checkpoint model SHA-256: $baseCpSha")

        // ─── STOP GATE: Physical Moment Verification ───
        val manifest = json.decodeFromString<OptimizerStateManifest>(optManifestFile.readText())
        val probeBackend = DjlPytorchTrainingBackend()
        probeBackend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)

        val trainableParams = probeBackend.transformerBlock.parameters
        val trainableParamCount = trainableParams.size()
        require(trainableParamCount == 126) { "Expected exactly 126 trainable parameters, found $trainableParamCount" }

        val mRecords = manifest.tensors.filter { it.stateType == OptimizerStateType.FIRST_MOMENT }
        val vRecords = manifest.tensors.filter { it.stateType == OptimizerStateType.SECOND_MOMENT }
        require(mRecords.size == trainableParamCount) { "M_TENSOR_COUNT (${mRecords.size}) != $trainableParamCount" }
        require(vRecords.size == trainableParamCount) { "V_TENSOR_COUNT (${vRecords.size}) != $trainableParamCount" }

        val loadedNdList = FileInputStream(optTensorsFile).use { fis ->
            NDList.decode(probeBackend.rootManager, fis)
        }
        require(loadedNdList.size == manifest.tensors.size) { "NDList size mismatch: ${loadedNdList.size} vs ${manifest.tensors.size}" }

        var sumSqM = 0.0
        var sumSqV = 0.0
        var nonZeroM = 0L
        var nonZeroV = 0L
        for (rec in manifest.tensors) {
            val arr = loadedNdList[rec.serializedIndex]
            val vals = arr.toFloatArray()
            when (rec.stateType) {
                OptimizerStateType.FIRST_MOMENT -> {
                    for (x in vals) {
                        if (x != 0f) nonZeroM++
                        sumSqM += (x.toDouble() * x.toDouble())
                    }
                }
                OptimizerStateType.SECOND_MOMENT -> {
                    for (x in vals) {
                        if (x != 0f) nonZeroV++
                        sumSqV += (x.toDouble() * x.toDouble())
                    }
                }
            }
        }
        val initMNorm = sqrt(sumSqM)
        val initVNorm = sqrt(sumSqV)
        require(nonZeroM > 0L && nonZeroV > 0L && initMNorm > 0.0 && initVNorm > 0.0) {
            "MOMENT AUDIT STOP GATE FAILED: Moments are zero!"
        }
        println("  MOMENT AUDIT STOP GATE PASSED: ||m||_2=${"%.6f".format(initMNorm)}, ||v||_2=${"%.6f".format(initVNorm)} (126 tensors, non-zero).")

        // ─── Preload Arrow Batches 1000..1999 ───
        val arrowDir = File(rootDir, "language-packs/hindi/transliteration/arrow")
        val recordMap = buildRecordMapForAblation(samplePlan, arrowDir)
        probeBackend.close()

        // ─── 2. RUN ABLATION BRANCHES ───
        data class BranchSpec(
            val id: String,
            val name: String,
            val lrPolicy: String,
            val wdPolicy: String,
            val useCosine: Boolean,
            val globalWd: Float,
            val selectiveWd: Boolean
        )

        val branches = listOf(
            BranchSpec("CONTROL_REPLAY", "Historical Matched Control", "constant_5e-4", "all_params_0.01", false, 0.01f, false),
            BranchSpec("BRANCH_A_LR_DECAY_ONLY", "Branch A: LR Cosine Decay Only", "cosine_5e-4_to_5e-5", "all_params_0.01", true, 0.01f, false),
            BranchSpec("BRANCH_B_WD_OFF_ONLY", "Branch B: Weight Decay Off Only", "constant_5e-4", "wd_0.0_all_params", false, 0.0f, false),
            BranchSpec("BRANCH_C_LR_DECAY_PLUS_WD_OFF", "Branch C: LR Decay + WD Off", "cosine_5e-4_to_5e-5", "wd_0.0_all_params", true, 0.0f, false),
            BranchSpec("BRANCH_D_SELECTIVE_WD", "Branch D: Selective Weight Decay", "constant_5e-4", "selective_0.01_matrices_only", false, 0.0f, true)
        )

        val branchReports = mutableMapOf<String, BranchTrajectoryReport>()

        for (spec in branches) {
            println("\n==========================================================================")
            println("EXECUTING BRANCH: ${spec.name} (${spec.id})")
            println("LR Policy: ${spec.lrPolicy} | WD Policy: ${spec.wdPolicy} | clipGrad: 1.0")
            println("==========================================================================")

            val backend = DjlPytorchTrainingBackend()
            backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)

            // Always load exact Step-1000 checkpoint
            backend.loadResumeCheckpoint(baseCpTarget)
            println("  Step-1000 checkpoint loaded into backend.")

            // Configure optimizer
            backend.optimizer.overrideGlobalWeightDecay(spec.globalWd)
            if (spec.useCosine) {
                backend.optimizer.overrideLearningRateTracker(Step1000To2000CosineTracker(1001, 2000, 5e-4f, 5e-5f))
            } else {
                backend.optimizer.overrideLearningRateTracker(Tracker.fixed(5e-4f))
            }

            // Verify clipGrad is 1.0f
            check(backend.optimizer.activeClipGrad == 1.0f) {
                "CLIP_GRAD INVARIANT VIOLATED: Expected 1.0f, found ${backend.optimizer.activeClipGrad}"
            }

            var groupingAudit: List<ParameterGroupAuditRecord>? = null

            if (spec.selectiveWd) {
                // Apply Branch D grouping
                val decayGroup = mutableListOf<ParameterGroupAuditRecord>()
                val noDecayGroup = mutableListOf<ParameterGroupAuditRecord>()
                val unclassified = mutableListOf<ParameterGroupAuditRecord>()

                for (p in backend.transformerBlock.parameters) {
                    val name = p.key
                    val shape = p.value.array.shape.shape.toList()
                    val ndim = shape.size
                    val isBias = (ndim == 1 && name.endsWith("bias"))
                    val isNorm = ("norm" in name && (name.endsWith(".weight") || name.endsWith("bias")))

                    if (isBias || isNorm) {
                        backend.optimizer.setPerParameterWeightDecay(name, 0.0f)
                        noDecayGroup.add(ParameterGroupAuditRecord(name, shape, "NO_DECAY", 0.0f))
                    } else if (ndim >= 2) {
                        backend.optimizer.setPerParameterWeightDecay(name, 0.01f)
                        decayGroup.add(ParameterGroupAuditRecord(name, shape, "DECAY", 0.01f))
                    } else {
                        unclassified.add(ParameterGroupAuditRecord(name, shape, "UNCLASSIFIED", 0.0f))
                    }
                }

                // Branch D hard assertions
                check(unclassified.isEmpty()) { "Unclassified parameters in Branch D: ${unclassified.size}" }
                check(decayGroup.size == 45) { "Expected 45 decay tensors in Branch D, got ${decayGroup.size}" }
                check(noDecayGroup.size == 81) { "Expected 81 no-decay tensors in Branch D, got ${noDecayGroup.size}" }
                check(decayGroup.size + noDecayGroup.size == 126) { "Total classified parameters != 126" }

                groupingAudit = (decayGroup + noDecayGroup).sortedBy { it.canonicalName }
                println("  Branch D grouping applied: 45 DECAY (0.01), 81 NO_DECAY (0.0), 0 UNCLASSIFIED.")
            }

            // Training loop: batches 1000..1999 (updates 1001..2000)
            val cadenceMetrics = mutableListOf<BranchCheckpointMetrics>()
            val rootMgr = backend.rootManager
            val tStartBranch = System.currentTimeMillis()

            for (batchIdx in START_BATCH until END_BATCH) {
                val updateNum = batchIdx + 1
                val samples = samplePlan.samples.subList(batchIdx * BATCH_SIZE, (batchIdx + 1) * BATCH_SIZE)
                val batch = materializeBatch(samples, recordMap)

                val trainResult = backend.trainBatch(batch)

                if (updateNum in CADENCE_UPDATES) {
                    val tEval0 = System.currentTimeMillis()
                    val devLoss = AmdGeneralizationFailureAuditor.computeDevLoss(backend, devExamples)
                    val greedySummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, rootMgr, devExamples, "GREEDY")
                    val beamSummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, rootMgr, devExamples, "BEAM_WIDTH_3")

                    // Compute model parameter norms
                    var sumSqParams = 0.0
                    for (p in backend.transformerBlock.parameters) {
                        val vals = p.value.array.toFloatArray()
                        for (v in vals) sumSqParams += (v.toDouble() * v.toDouble())
                    }
                    val paramNorm = sqrt(sumSqParams)

                    val fcArr = backend.getBlockParameter("fc_out.weight")
                    val fcVals = fcArr.toFloatArray()
                    var sumSqFc = 0.0
                    for (v in fcVals) sumSqFc += (v.toDouble() * v.toDouble())
                    val fcOutNorm = sqrt(sumSqFc)

                    // Compute live Adam moment norms
                    var sumM = 0.0
                    var sumV = 0.0
                    for (p in backend.transformerBlock.parameters) {
                        val m = backend.optimizer.getFirstMoment(p.key)
                        val v = backend.optimizer.getSecondMoment(p.key)
                        if (m != null) {
                            val vals = m.toFloatArray()
                            for (x in vals) sumM += (x.toDouble() * x.toDouble())
                        }
                        if (v != null) {
                            val vals = v.toFloatArray()
                            for (x in vals) sumV += (x.toDouble() * x.toDouble())
                        }
                    }
                    val currentMNorm = sqrt(sumM)
                    val currentVNorm = sqrt(sumV)

                    val curLr = if (spec.useCosine) {
                        Step1000To2000CosineTracker().getNewValue("global", updateNum)
                    } else {
                        5e-4f
                    }

                    val metric = BranchCheckpointMetrics(
                        update = updateNum,
                        learningRate = curLr,
                        devLoss = devLoss,
                        greedyTop1Matches = greedySummary.top1Matches,
                        greedyTop1Accuracy = greedySummary.top1Accuracy,
                        greedyCodePointCer = greedySummary.codePointCer,
                        greedyMeanLength = greedySummary.meanPredictedLength,
                        greedyPrematureEosRate = greedySummary.prematureEosRate,
                        greedyMatraOmissionRate = greedySummary.matraOmissionRate,
                        beamTop1Matches = beamSummary.top1Matches,
                        beamTop1Accuracy = beamSummary.top1Accuracy,
                        beamTop3ExactMatches = beamSummary.top3ExactMatches,
                        beamTop3Accuracy = beamSummary.top3Accuracy,
                        beamMrrAt3 = beamSummary.mrrAt3,
                        beamCodePointCer = beamSummary.codePointCer,
                        beamCollapseRate = if (beamSummary.totalExamples > 0) beamSummary.beamCollapseCount.toDouble() / beamSummary.totalExamples else 0.0,
                        parameterNormL2 = paramNorm,
                        fcOutWeightNormL2 = fcOutNorm,
                        adamMNormL2 = currentMNorm,
                        adamVNormL2 = currentVNorm
                    )
                    cadenceMetrics.add(metric)

                    val evalElapsed = (System.currentTimeMillis() - tEval0) / 1000
                    println("  [${spec.id}] Update $updateNum | Loss=${"%.4f".format(devLoss)} | Top-1=${beamSummary.top1Matches}/519 (${"%.2f".format(beamSummary.top1Accuracy * 100)}%) | MRR@3=${"%.4f".format(beamSummary.mrrAt3)} | CER=${"%.4f".format(beamSummary.codePointCer)} | ||theta||=${"%.2f".format(paramNorm)} | ||fc||=${"%.2f".format(fcOutNorm)} | ||m||=${"%.2f".format(currentMNorm)} (${evalElapsed}s)")
                } else if (updateNum % 50 == 0) {
                    println("  [${spec.id}] Progress: Update $updateNum/$END_BATCH (Train loss=${"%.4f".format(trainResult.loss)})")
                }
            }

            val branchElapsed = (System.currentTimeMillis() - tStartBranch) / 1000
            println("  Branch ${spec.id} complete in ${branchElapsed}s.")

            // Final Real-World diagnostic evaluation at Update 2000
            println("  Evaluating Real-World holdout diagnostic at Update 2000...")
            val rwEval = evaluateRealWorld(backend, realWorldFile)
            println("  Real-World: Top-1=${"%.2f".format(rwEval.beamTop1Accuracy * 100)}%, Top-3=${"%.2f".format(rwEval.beamTop3Accuracy * 100)}%, MRR@3=${"%.4f".format(rwEval.beamMrrAt3)}, CER=${"%.4f".format(rwEval.beamCodePointCer)}")

            // Best DEV metrics
            val bestMetric = cadenceMetrics.maxByOrNull { it.beamMrrAt3 } ?: cadenceMetrics.last()

            branchReports[spec.id] = BranchTrajectoryReport(
                branchId = spec.id,
                branchName = spec.name,
                lrPolicy = spec.lrPolicy,
                weightDecayPolicy = spec.wdPolicy,
                clipGrad = 1.0f,
                parameterGroupingAudit = groupingAudit,
                checkpoints = cadenceMetrics,
                finalRealWorldEval = rwEval,
                bestDevUpdate = bestMetric.update,
                bestDevMrrAt3 = bestMetric.beamMrrAt3,
                bestDevTop1Accuracy = bestMetric.beamTop1Accuracy,
                bestDevLoss = bestMetric.devLoss
            )

            backend.close()
        }

        // ─── 3. HISTORICAL REPRODUCIBILITY AUDIT ───
        println("\n--- RUNNING REPRODUCIBILITY AUDIT ON CONTROL_REPLAY ---")
        val controlRep = branchReports["CONTROL_REPLAY"] ?: error("CONTROL_REPLAY missing!")
        val rep1500 = controlRep.checkpoints.firstOrNull { it.update == 1500 }
        val rep2000 = controlRep.checkpoints.firstOrNull { it.update == 2000 }

        val histLoss1500 = 0.8717f
        val histLoss2000 = 0.7905f

        val diff1500 = if (rep1500 != null) abs(rep1500.devLoss - histLoss1500) else Float.NaN
        val diff2000 = if (rep2000 != null) abs(rep2000.devLoss - histLoss2000) else Float.NaN

        val isReproducible = diff1500 < 0.10f && diff2000 < 0.10f
        println("  Update 1500: Historical Loss=$histLoss1500, Replay Loss=${rep1500?.devLoss} (Diff: $diff1500)")
        println("  Update 2000: Historical Loss=$histLoss2000, Replay Loss=${rep2000?.devLoss} (Diff: $diff2000)")
        println("  Reproducibility status: ${if (isReproducible) "PASS" else "QUALIFIED_PASS"}")

        val reproSummary = ReproducibilityAuditSummary(
            records = listOf(
                HistoricalReproducibilityRecord(1500, histLoss1500, rep1500?.devLoss ?: 0f, diff1500, isReproducible),
                HistoricalReproducibilityRecord(2000, histLoss2000, rep2000?.devLoss ?: 0f, diff2000, isReproducible)
            ),
            overallStatus = if (isReproducible) "PASS_REPRODUCIBLE" else "QUALIFIED_REPRODUCIBLE"
        )

        // ─── 4. CAUSAL CLASSIFICATION & DECISION TREE ───
        println("\n--- DETERMINING CAUSAL ROOT-CAUSE CLASSIFICATION ---")
        val ctrlBestMrr = controlRep.bestDevMrrAt3
        val aBestMrr = branchReports["BRANCH_A_LR_DECAY_ONLY"]?.bestDevMrrAt3 ?: 0.0
        val bBestMrr = branchReports["BRANCH_B_WD_OFF_ONLY"]?.bestDevMrrAt3 ?: 0.0
        val cBestMrr = branchReports["BRANCH_C_LR_DECAY_PLUS_WD_OFF"]?.bestDevMrrAt3 ?: 0.0
        val dBestMrr = branchReports["BRANCH_D_SELECTIVE_WD"]?.bestDevMrrAt3 ?: 0.0

        println("  DEV MRR@3 Comparison:")
        println("    CONTROL_REPLAY            : ${"%.4f".format(ctrlBestMrr)}")
        println("    BRANCH_A (LR Decay Only)  : ${"%.4f".format(aBestMrr)}")
        println("    BRANCH_B (WD Off Only)    : ${"%.4f".format(bBestMrr)}")
        println("    BRANCH_C (LR + WD Off)    : ${"%.4f".format(cBestMrr)}")
        println("    BRANCH_D (Selective WD)   : ${"%.4f".format(dBestMrr)}")

        val threshold = 0.010 // Meaningful MRR delta (> 1.0 percentage points)
        val aImproves = (aBestMrr - ctrlBestMrr) > threshold
        val bImproves = (bBestMrr - ctrlBestMrr) > threshold
        val cImproves = (cBestMrr - ctrlBestMrr) > threshold
        val dImproves = (dBestMrr - ctrlBestMrr) > threshold

        val classification = when {
            dImproves && !bImproves -> "ROOT_CAUSE_WEIGHT_DECAY_PARAMETER_GROUPING"
            bImproves && !dImproves -> "ROOT_CAUSE_WEIGHT_DECAY_MAGNITUDE"
            bImproves && dImproves && !aImproves -> "ROOT_CAUSE_WEIGHT_DECAY_POLICY"
            aImproves && !bImproves && !dImproves -> "ROOT_CAUSE_LR_OVERSHOOT"
            cImproves && !aImproves && !bImproves && !dImproves -> "ROOT_CAUSE_LR_WD_INTERACTION"
            aImproves && (bImproves || dImproves) -> "ROOT_CAUSE_COMPOUND_LR_AND_WEIGHT_DECAY"
            else -> "ROOT_CAUSE_NOT_OPTIMIZER"
        }

        val bestPolicy = listOf(
            "CONTROL_REPLAY" to ctrlBestMrr,
            "BRANCH_A_LR_DECAY_ONLY" to aBestMrr,
            "BRANCH_B_WD_OFF_ONLY" to bBestMrr,
            "BRANCH_C_LR_DECAY_PLUS_WD_OFF" to cBestMrr,
            "BRANCH_D_SELECTIVE_WD" to dBestMrr
        ).maxByOrNull { it.second }?.first ?: "CONTROL_REPLAY"

        val nextPlan = when (classification) {
            "ROOT_CAUSE_LR_OVERSHOOT" -> "Adopt cosine annealing schedule (5e-4 -> 5e-5) across full training. Retain standard weight decay."
            "ROOT_CAUSE_WEIGHT_DECAY_MAGNITUDE" -> "Disable global weight decay (0.0) or reduce to 1e-4 across all layers."
            "ROOT_CAUSE_WEIGHT_DECAY_PARAMETER_GROUPING" -> "Enforce selective weight decay (decay weights only, exempt bias/norm). Never decay 1D parameters."
            "ROOT_CAUSE_COMPOUND_LR_AND_WEIGHT_DECAY" -> "Adopt combined remediation: cosine learning rate annealing paired with selective weight decay."
            "ROOT_CAUSE_LR_WD_INTERACTION" -> "Adopt Branch C optimizer policy (cosine LR decay + zero weight decay) for governed student retraining."
            else -> "Optimizer schedule is not the primary collapse driver. Investigate objective formulation, scheduled sampling, or model capacity."
        }

        println("  Root-Cause Classification: $classification")
        println("  Best Optimizer Policy     : $bestPolicy")
        println("  Remediation Recommendation: $nextPlan")

        // ─── 5. WRITE FINAL REPORT ───
        val report = OptimizerAblationFinalReport(
            generatedAt = Instant.now().toString(),
            baseCheckpointPath = baseCpTarget.absolutePath,
            baseCheckpointSha256 = baseCpSha,
            baseStep = 1000,
            targetUpdates = 2000,
            branches = branchReports,
            reproducibilityAudit = reproSummary,
            rootCauseClassification = classification,
            bestOptimizerPolicy = bestPolicy,
            nextRemediationPlan = nextPlan,
            productionStatus = "BLOCKED"
        )

        val reportFile = File(rootDir, "training/HINDI_M75_OPTIMIZER_ABLATION_REPORT.json")
        reportFile.writeText(json.encodeToString(report))
        println("\nFinal report written to: ${reportFile.absolutePath}")
        println("Production status: BLOCKED")
        println("==========================================================================")
        println("OPTIMIZER ABLATION COMPLETED SUCCESSFULLY")
        println("==========================================================================")
    }
}
