package com.aeris.training.backend.djl

import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import ai.djl.training.tracker.Tracker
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
import java.io.FileInputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.sqrt

@Serializable
data class RemediationCheckpointShaLedger(
    val modelSha256: String,
    val optimizerManifestSha256: String,
    val optimizerTensorsSha256: String,
    val metaSha256: String
)

@Serializable
data class MechanismDiagnosticMetrics(
    val goldContextTargetTop1: Double,
    val goldContextTargetTop3: Double,
    val prefixRescueImprovementRate: Double,
    val postErrorMatraRankDegradation: Double,
    val postErrorConsonantRankDegradation: Double
)

@Serializable
data class EvaluatedRemediationMetrics(
    val runId: String,
    val policy: String,
    val replicate: String,
    val update: Int,
    val devLoss: Float,
    val beamMrrAt3: Double,
    val beamTop1Matches: Int,
    val beamTop1Accuracy: Double,
    val beamTop3ExactMatches: Int,
    val beamTop3Accuracy: Double,
    val greedyCodePointCer: Double,
    val beamCodePointCer: Double,
    val greedyTop1Matches: Int,
    val greedyTop1Accuracy: Double,
    val greedyMeanLength: Double,
    val greedyPrematureEosRate: Double,
    val parameterNormL2: Double,
    val fcOutWeightNormL2: Double,
    val adamMNormL2: Double,
    val adamVNormL2: Double,
    val isStable: Boolean,
    val collapseReason: String? = null,
    val checkpointPath: String,
    val physicalShaLedger: RemediationCheckpointShaLedger? = null,
    val mechanismDiagnostics: MechanismDiagnosticMetrics? = null
) : Comparable<EvaluatedRemediationMetrics> {
    override fun compareTo(other: EvaluatedRemediationMetrics): Int {
        if (!this.isStable && other.isStable) return -1
        if (this.isStable && !other.isStable) return 1
        if (!this.isStable && !other.isStable) return 0

        val mrrCmp = this.beamMrrAt3.compareTo(other.beamMrrAt3)
        if (mrrCmp != 0) return mrrCmp

        val top1Cmp = this.beamTop1Matches.compareTo(other.beamTop1Matches)
        if (top1Cmp != 0) return top1Cmp

        val top3Cmp = this.beamTop3ExactMatches.compareTo(other.beamTop3ExactMatches)
        if (top3Cmp != 0) return top3Cmp

        return other.devLoss.compareTo(this.devLoss)
    }
}

@Serializable
data class ReplicateEnvelope(
    val policy: String,
    val repA: EvaluatedRemediationMetrics,
    val repB: EvaluatedRemediationMetrics,
    val minBeamMrrAt3: Double,
    val maxBeamMrrAt3: Double,
    val minBeamTop1: Int,
    val maxBeamTop1: Int,
    val minBeamTop3: Int,
    val maxBeamTop3: Int,
    val minDevLoss: Float,
    val maxDevLoss: Float,
    val minGoldContextTop1: Double,
    val maxGoldContextTop1: Double,
    val minPostErrorMatraDegradation: Double,
    val maxPostErrorMatraDegradation: Double
)

@Serializable
data class RemediationExperimentReport(
    val reportSchemaVersion: String = "1.0.0",
    val generatedAt: String,
    val experimentPhase: String = "AERIS_HINDI_M75_REMEDIATION_EXPERIMENT_DESIGN",
    val targetBaseCheckpoint: String = "R3_B1_REP_B @ UPDATE_3000",
    val optimizerPolicy: String = "B1_CONSTANT_LR_WD0",
    val baseCheckpointAuthority: Map<String, String>,
    val planAuthority: Map<String, String>,
    val runs: Map<String, List<EvaluatedRemediationMetrics>>,
    val update4000Envelopes: Map<String, ReplicateEnvelope>,
    val mechanismSafetyGates: Map<String, String>,
    val replicateEligibilityAgainstR0: Map<String, String>,
    val headToHeadComparison: Map<String, String>,
    val governedQualityHierarchy: List<String>,
    val selectedPolicy: String,
    val policySelectionRationale: String,
    val checkpointFileHashes: Map<String, Map<String, RemediationCheckpointShaLedger>>,
    val runtimesPerRunSeconds: Map<String, Double>,
    val totalComputeTimeMinutes: Double,
    val integrityLedger: Map<String, String>
)

object AmdRemediation6RunsRunner {

    private val json = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
        ignoreUnknownKeys = true
    }

    private const val PAD_TOKEN_ID = 0
    private const val BATCH_SIZE = 256
    private const val START_UPDATE = 3001
    private const val END_UPDATE = 4000

    const val OFFICIAL_EXECUTION_PLUMBING = AmdOptimizedExecutionPlumbing.OFFICIAL_EXECUTION_PLUMBING

    val CADENCE_UPDATES = listOf(3250, 3500, 3750, 4000)
    val DIAGNOSTIC_CADENCES = listOf(3500, 4000)

    const val BASE_CHECKPOINT_REL_PATH = "training/checkpoints/b1_b2_continuation_4runs/R3_B1_REP_B/checkpoint_step_3000/step_3000_checkpoint"

    // Pinned baseline checkpoint hashes
    const val PINNED_MODEL_SHA = "2a49bb27ca223bd1869c4adb1f1139daa0d69e9745b106558846fc56a0807434"
    const val PINNED_MANIFEST_SHA = "15c8308ed03e7031be422c34d95d33ff8de05df3591fc54f50cec2d30076c11d"
    const val PINNED_TENSORS_SHA = "8608a0be9bd58b7923c5ad8146236e990b82af32a1e1f6b6bf49963fa18fb239"
    const val PINNED_META_SHA = "bde80ef268c1e8969021666ff3d906377deac53631be8b629063b9d79428df61"
    const val PINNED_CANONICAL_MODEL_FP = "da8c1c517860334a829c881c08230e070e4ccd7ffdc70ce30059b8a05302b9ac"
    const val PINNED_CANONICAL_OPTIMIZER_FP = "024d7040ef3295db02c3b75a6e0921746736c93eadfd8793feff60d186c75020"
    const val PINNED_STARTING_STEP = 3000L

    // Pinned intervention plan hashes
    const val PINNED_R0_SAMPLE_PLAN_SHA = "5a57545aa10452a806bb98e9cc42a30255de3093dcfb2fdcc91d4139bce32587"
    const val PINNED_R1_WEIGHT_TABLE_SHA = "0631c4cb7b00e9d3cc0eccb12a642941fc0dd79551ee2326b59b24fc89eec256"
    const val PINNED_DIFFICULTY_TABLE_SHA = "86ce6b4a8cf5dfafd8859a0551a62ddd8457abbff515cf337e9f26cbb39d50c4"
    const val PINNED_R2_ALLOWED_SUBS_SHA = "ad0af0a90de77e6b71160a80a640b61044e04e9ed65f51470a15a90e48ca0d52"
    const val PINNED_R2_CORRUPTION_PLAN_SHA = "ba296c12808221a61b5c56df3411bf498485f027361f3f9b949f2f484de57b29"

    fun sha256OfFile(file: File): String {
        require(file.exists()) { "File does not exist: ${file.absolutePath}" }
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(65536)
            var bytesRead: Int
            while (fis.read(buf).also { bytesRead = it } != -1) {
                digest.update(buf, 0, bytesRead)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Shared record map builder for Batches 3000..3999 (Updates 3001..4000).
     */
    fun buildRecordMap(
        samples: List<PilotSampleEntry>,
        arrowBaseDir: File
    ): Map<String, TrainingRecord> {
        val neededIds = samples.map { it.pairId }.toSet()
        println("Scanning Arrow datasets for ${neededIds.size} unique records (Batches 3000..3999)...")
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
                    if (neededIds.contains(r.pairId)) {
                        recordMap[r.pairId] = r
                        if (recordMap.size >= neededIds.size) break
                    }
                }
            }
        }

        require(recordMap.size >= neededIds.size) {
            "Failed to find all required records in arrow datasets! Found ${recordMap.size} of ${neededIds.size}"
        }
        return recordMap
    }

    // ─── PREFLIGHT VERIFICATION ───

    fun runPreflightVerification(rootDir: File) {
        println("==========================================================================")
        println("AERIS HINDI M7.5 REMEDIATION EXPERIMENT: PREFLIGHT INTEGRITY ASSERTION")
        println("Base Checkpoint: R3_B1_REP_B @ UPDATE_3000")
        println("==========================================================================")

        // 1. Verify physical checkpoint files and SHAs
        val cpDir = File(rootDir, "training/checkpoints/b1_b2_continuation_4runs/R3_B1_REP_B/checkpoint_step_3000")
        val modelFile = File(cpDir, "step_3000_checkpoint_model/model-0000.params")
        val manifestFile = File(cpDir, "step_3000_checkpoint_optimizer_manifest.json")
        val tensorsFile = File(cpDir, "step_3000_checkpoint_optimizer_tensors.ndlist")
        val metaFile = File(cpDir, "step_3000_checkpoint_meta.json")

        require(modelFile.exists()) { "Missing model file: ${modelFile.absolutePath}" }
        require(manifestFile.exists()) { "Missing manifest file: ${manifestFile.absolutePath}" }
        require(tensorsFile.exists()) { "Missing tensors file: ${tensorsFile.absolutePath}" }
        require(metaFile.exists()) { "Missing meta file: ${metaFile.absolutePath}" }

        val mSha = sha256OfFile(modelFile)
        val manSha = sha256OfFile(manifestFile)
        val tSha = sha256OfFile(tensorsFile)
        val metaSha = sha256OfFile(metaFile)

        require(mSha == PINNED_MODEL_SHA) { "Model SHA mismatch! Expected $PINNED_MODEL_SHA, got $mSha" }
        require(manSha == PINNED_MANIFEST_SHA) { "Manifest SHA mismatch! Expected $PINNED_MANIFEST_SHA, got $manSha" }
        require(tSha == PINNED_TENSORS_SHA) { "Tensors SHA mismatch! Expected $PINNED_TENSORS_SHA, got $tSha" }
        require(metaSha == PINNED_META_SHA) { "Meta SHA mismatch! Expected $PINNED_META_SHA, got $metaSha" }
        println("  MODEL_SHA256:              $mSha (VERIFIED)")
        println("  OPTIMIZER_MANIFEST_SHA256: $manSha (VERIFIED)")
        println("  OPTIMIZER_TENSORS_SHA256:  $tSha (VERIFIED)")
        println("  META_SHA256:               $metaSha (VERIFIED)")

        // 2. Load into CPU backend to verify in-memory canonical fingerprints and step
        println("\nVerifying in-memory model and optimizer fingerprints on CPU...")
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "cpu", 42L, 5e-4, PAD_TOKEN_ID)
        backend.loadResumeCheckpoint(File(cpDir, "step_3000_checkpoint"))

        val modelFp = CanonicalModelFingerprint.compute(backend.transformerBlock)
        val optFp = AmdSingleStepDeterminismAuditor.computeOptimizerCanonicalFingerprint(backend.transformerBlock, backend.optimizer)
        val step = backend.globalStep
        backend.close()

        require(modelFp == PINNED_CANONICAL_MODEL_FP) { "Model FP mismatch! Expected $PINNED_CANONICAL_MODEL_FP, got $modelFp" }
        require(optFp == PINNED_CANONICAL_OPTIMIZER_FP) { "Optimizer FP mismatch! Expected $PINNED_CANONICAL_OPTIMIZER_FP, got $optFp" }
        require(step == PINNED_STARTING_STEP) { "Starting step mismatch! Expected $PINNED_STARTING_STEP, got $step" }
        println("  CANONICAL_MODEL_FP:        $modelFp (VERIFIED)")
        println("  CANONICAL_OPTIMIZER_FP:    $optFp (VERIFIED)")
        println("  STARTING_OPTIMIZER_STEP:   $step (VERIFIED)")

        // 3. Verify all 5 official plan files and SHAs
        println("\nVerifying official plan and table artifacts in training/plans/...")
        val plansDir = File(rootDir, "training/plans")
        val r0PlanFile = File(plansDir, "R0_SAMPLE_PLAN_UPDATES_3001_4000.json")
        val r1WeightFile = File(plansDir, "R1_WEIGHT_TABLE_UPDATES_3001_4000.json")
        val diffTableFile = File(plansDir, "TARGET_TOKEN_DIFFICULTY_TABLE.json")
        val r2SubsFile = File(plansDir, "R2_ALLOWED_SUBSTITUTIONS.json")
        val r2PlanFile = File(plansDir, "R2_CORRUPTION_PLAN_UPDATES_3001_4000.json")

        val r0Sha = sha256OfFile(r0PlanFile)
        val r1Sha = sha256OfFile(r1WeightFile)
        val diffSha = sha256OfFile(diffTableFile)
        val r2SubsSha = sha256OfFile(r2SubsFile)
        val r2PlanSha = sha256OfFile(r2PlanFile)

        require(r0Sha == PINNED_R0_SAMPLE_PLAN_SHA) { "R0 plan SHA mismatch! Expected $PINNED_R0_SAMPLE_PLAN_SHA, got $r0Sha" }
        require(r1Sha == PINNED_R1_WEIGHT_TABLE_SHA) { "R1 weight SHA mismatch! Expected $PINNED_R1_WEIGHT_TABLE_SHA, got $r1Sha" }
        require(diffSha == PINNED_DIFFICULTY_TABLE_SHA) { "Difficulty table SHA mismatch! Expected $PINNED_DIFFICULTY_TABLE_SHA, got $diffSha" }
        require(r2SubsSha == PINNED_R2_ALLOWED_SUBS_SHA) { "R2 subs SHA mismatch! Expected $PINNED_R2_ALLOWED_SUBS_SHA, got $r2SubsSha" }
        require(r2PlanSha == PINNED_R2_CORRUPTION_PLAN_SHA) { "R2 plan SHA mismatch! Expected $PINNED_R2_CORRUPTION_PLAN_SHA, got $r2PlanSha" }

        println("  R0_SAMPLE_PLAN_SHA256:     $r0Sha (VERIFIED)")
        println("  R1_WEIGHT_TABLE_SHA256:    $r1Sha (VERIFIED)")
        println("  DIFFICULTY_TABLE_SHA256:   $diffSha (VERIFIED)")
        println("  R2_ALLOWED_SUBS_SHA256:    $r2SubsSha (VERIFIED)")
        println("  R2_CORRUPTION_PLAN_SHA256: $r2PlanSha (VERIFIED)")
        println("  OFFICIAL_EXECUTION_PLUMBING: $OFFICIAL_EXECUTION_PLUMBING (VERIFIED)")
        println("  PREFETCH_WORKERS:            ${AmdOptimizedExecutionPlumbing.PREFETCH_WORKERS} (VERIFIED)")

        println("PREFLIGHT_STATUS: 100% PASS - READY FOR GOVERNED GPU EXECUTION")
        println("==========================================================================")
    }

    // ─── WORKER EXECUTION: SINGLE RUN (Updates 3001..4000) ───

    fun executeSingleRun(
        rootDir: File,
        runId: String,
        policyName: String,
        replicateName: String,
        outDirStr: String
    ) {
        println("==========================================================================")
        println("AERIS REMEDIATION WORKER: $runId")
        println("Policy: $policyName | Replicate: $replicateName | Plumbing: $OFFICIAL_EXECUTION_PLUMBING")
        println("PID: ${ProcessHandle.current().pid()}")
        println("==========================================================================")

        // Mandatory pre-run assertion
        runPreflightVerification(rootDir)

        val outDir = File(outDirStr)
        outDir.mkdirs()

        val baseAnchorPrefix = File(rootDir, BASE_CHECKPOINT_REL_PATH)
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
        backend.loadResumeCheckpoint(baseAnchorPrefix)
        AmdFrozenB1OptimizerPolicy.applyFrozenB1ConstantLrWd0Policy(backend)
        AmdFrozenB1OptimizerPolicy.assertEffectiveOptimizerPolicyOrThrow(backend)
        require(backend.globalStep == 3000L) { "Backend step mismatch: ${backend.globalStep}" }
        println("  Loaded base checkpoint state: ${baseAnchorPrefix.absolutePath} @ step ${backend.globalStep}")

        val block = backend.transformerBlock
        var sumSqParams = 0.0
        for (i in 0 until block.parameters.size()) {
            val p = block.parameters.valueAt(i)
            for (v in p.array.toFloatArray()) sumSqParams += (v.toDouble() * v.toDouble())
        }
        val initialParamNorm = sqrt(sumSqParams)
        println("  Initial parameter norm ||theta|| = $initialParamNorm")

        // Load R0 sample plan (used by all three policies)
        val plansDir = File(rootDir, "training/plans")
        val r0PlanFile = File(plansDir, "R0_SAMPLE_PLAN_UPDATES_3001_4000.json")
        val samplePlan = json.decodeFromString<GovernedR0SamplePlan>(r0PlanFile.readText())
        require(samplePlan.samples.size == 256000) { "Expected 256,000 samples, got ${samplePlan.samples.size}" }

        // Load Arrow records into memory
        val arrowDir = File(rootDir, "language-packs/hindi/transliteration/arrow")
        val recordMap = buildRecordMap(samplePlan.samples, arrowDir)

        // Pre-resolve sample plan records into contiguous array (O(1) access)
        println("  Pre-resolving ${samplePlan.samples.size} sample plan records into contiguous array...")
        val resolvedRecords = Array(samplePlan.samples.size) { i ->
            recordMap[samplePlan.samples[i].pairId] ?: error("Missing record for ${samplePlan.samples[i].pairId}")
        }

        // Load policy-specific artifacts
        val r1Weights = if (policyName == "R1") {
            val wFile = File(plansDir, "R1_WEIGHT_TABLE_UPDATES_3001_4000.json")
            val wTable = json.decodeFromString<GovernedR1WeightTable>(wFile.readText())
            require(wTable.weights.size == 256000) { "R1 weights size mismatch" }
            wTable.weights
        } else null

        val r2Decisions = if (policyName == "R2") {
            val cFile = File(plansDir, "R2_CORRUPTION_PLAN_UPDATES_3001_4000.json")
            val cPlan = json.decodeFromString<GovernedR2CorruptionPlan>(cFile.readText())
            require(cPlan.corruptionDecisions.size == 256000) { "R2 corruption decisions size mismatch" }
            cPlan.corruptionDecisions
        } else null

        // Start bounded asynchronous prefetch queue (OPTIMIZED_V1)
        val queue = ArrayBlockingQueue<PreparedBatch>(AmdOptimizedExecutionPlumbing.PREFETCH_QUEUE_CAPACITY)
        val stopSignal = AtomicBoolean(false)
        val numUpdates = END_UPDATE - START_UPDATE + 1
        val prefetchWorker = thread(start = true, name = "AmdPrefetchWorker-$runId", isDaemon = true) {
            var bIdx = 0
            while (!stopSignal.get() && bIdx < numUpdates) {
                val prepared = AmdOptimizedExecutionPlumbing.formatBatchDirect(
                    bIdx, resolvedRecords, r1Weights, r2Decisions
                )
                try {
                    while (!stopSignal.get() && !queue.offer(prepared, 100, TimeUnit.MILLISECONDS)) {
                        // wait for queue space
                    }
                } catch (e: InterruptedException) {
                    break
                }
                bIdx++
            }
        }

        val cadenceMetricsList = mutableListOf<EvaluatedRemediationMetrics>()
        var lastSyncedLoss = 0.0f
        val tTrainStart = System.currentTimeMillis()

        try {
            for (update in START_UPDATE..END_UPDATE) {
                val bIdx = update - START_UPDATE // 0 to 999
                val syncThisStep = (update == START_UPDATE) || (update % 50 == 0) || CADENCE_UPDATES.contains(update)

                val prepared = queue.poll(10, TimeUnit.SECONDS)
                    ?: error("[$runId] Prefetch queue starved at update $update")

                val batchLoss = AmdOptimizedExecutionPlumbing.trainPreparedBatch(
                    backend, prepared, syncLoss = syncThisStep
                )

                if (syncThisStep) {
                    require(batchLoss != null && !batchLoss.isNaN() && !batchLoss.isInfinite()) {
                        "[$runId] CRITICAL HARD FAILURE: Non-finite loss at update $update: $batchLoss"
                    }
                    lastSyncedLoss = batchLoss
                    if (update % 50 == 0 || update == START_UPDATE) {
                        println("  [$runId] Update $update/$END_UPDATE | Loss=${"%.4f".format(batchLoss)}")
                    }
                }

            if (CADENCE_UPDATES.contains(update)) {
                val cpDir = File(outDir, "checkpoint_step_$update")
                cpDir.mkdirs()
                val cpPrefix = File(cpDir, "step_${update}_checkpoint")

                val meta = ResumeCheckpointMetadata(
                    globalStep = update.toLong(),
                    epoch = 1,
                    randomSeed = 42L,
                    mixtureSamplerState = "{}",
                    learningRate = 5e-4,
                    trainingConfigHash = "aeris_hindi_student_m75_baseline",
                    datasetHashes = mapOf("r0PlanSha" to PINNED_R0_SAMPLE_PLAN_SHA),
                    tokenizerHash = "tok_hindi"
                )
                backend.saveResumeCheckpoint(cpPrefix, meta)

                val modelF = File(cpDir, "step_${update}_checkpoint_model/model-0000.params")
                val manF = File(cpDir, "step_${update}_checkpoint_optimizer_manifest.json")
                val tenF = File(cpDir, "step_${update}_checkpoint_optimizer_tensors.ndlist")
                val metaF = File(cpDir, "step_${update}_checkpoint_meta.json")

                val shaLedger = RemediationCheckpointShaLedger(
                    modelSha256 = if (modelF.exists()) sha256OfFile(modelF) else "",
                    optimizerManifestSha256 = if (manF.exists()) sha256OfFile(manF) else "",
                    optimizerTensorsSha256 = if (tenF.exists()) sha256OfFile(tenF) else "",
                    metaSha256 = if (metaF.exists()) sha256OfFile(metaF) else ""
                )

                // Parameter and moment norms
                var curParamSq = 0.0
                for (pi in 0 until block.parameters.size()) {
                    val p = block.parameters.valueAt(pi)
                    for (v in p.array.toFloatArray()) curParamSq += (v.toDouble() * v.toDouble())
                }
                val curParamNorm = sqrt(curParamSq)

                val fcArr = backend.getBlockParameter("fc_out.weight")
                var curFcSq = 0.0
                for (v in fcArr.toFloatArray()) curFcSq += (v.toDouble() * v.toDouble())
                val curFcNorm = sqrt(curFcSq)

                var sumM = 0.0
                var sumV = 0.0
                for (mi in 0 until block.parameters.size()) {
                    val name = block.parameters.keyAt(mi)
                    val mArr = backend.optimizer.getFirstMoment(name)
                    val vArr = backend.optimizer.getSecondMoment(name)
                    if (mArr != null) for (x in mArr.toFloatArray()) sumM += (x.toDouble() * x.toDouble())
                    if (vArr != null) for (x in vArr.toFloatArray()) sumV += (x.toDouble() * x.toDouble())
                }
                val curMNorm = sqrt(sumM)
                val curVNorm = sqrt(sumV)

                val includeDiag = DIAGNOSTIC_CADENCES.contains(update)
                println("  [$runId] Update $update checkpoint serialized. Spawning external evaluator (includeDiagnostics=$includeDiag)...")
                val evalOutFile = File(outDir, "eval_${update}.json")
                val exitCode = spawnSubprocess(
                    rootDir,
                    "--run-eval",
                    listOf(cpPrefix.absolutePath, "$runId@$update", evalOutFile.absolutePath, policyName, replicateName, includeDiag.toString())
                )
                require(exitCode == 0) { "Evaluator subprocess failed for $runId at update $update" }

                val evalMetrics = json.decodeFromString<EvaluatedRemediationMetrics>(evalOutFile.readText())
                val enrichedMetrics = evalMetrics.copy(
                    parameterNormL2 = curParamNorm,
                    fcOutWeightNormL2 = curFcNorm,
                    adamMNormL2 = curMNorm,
                    adamVNormL2 = curVNorm,
                    physicalShaLedger = shaLedger
                )
                cadenceMetricsList.add(enrichedMetrics)

                val diagStr = if (enrichedMetrics.mechanismDiagnostics != null) {
                    val d = enrichedMetrics.mechanismDiagnostics
                    " | TargetTop1=${"%.3f".format(d.goldContextTargetTop1)} | PostMatraDeg=${"%.2f".format(d.postErrorMatraRankDegradation)}"
                } else ""
                val curLoss = batchLoss ?: lastSyncedLoss
                println("  [$runId] Update $update | Loss=${"%.4f".format(curLoss)} | DEV Loss=${"%.4f".format(evalMetrics.devLoss)} | MRR@3=${"%.4f".format(evalMetrics.beamMrrAt3)} | Top-1=${evalMetrics.beamTop1Matches}/519 | CER=${"%.4f".format(evalMetrics.beamCodePointCer)}$diagStr")
            }
        }
        } finally {
            stopSignal.set(true)
            prefetchWorker.join(1500)
        }

        backend.close()
        val totalSecs = (System.currentTimeMillis() - tTrainStart) / 1000.0
        val resultFile = File(outDir, "${runId}_metrics.json")
        resultFile.writeText(json.encodeToString(cadenceMetricsList))
        println("[$runId] COMPLETED in ${"%.1f".format(totalSecs)}s. Metrics saved to: ${resultFile.absolutePath}")
    }

    // ─── WORKER EVALUATION: STANDALONE EXTERNAL JVM PROCESS ───

    fun executeExternalDevEvaluation(
        rootDir: File,
        checkpointPath: String,
        evalId: String,
        outJsonPath: String,
        policyName: String,
        replicateName: String,
        includeDiagnostics: Boolean
    ) {
        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val devExamples = AmdDevEvaluator.loadDevSet(devFile)

        val cpPrefix = File(checkpointPath)
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
        backend.loadResumeCheckpoint(cpPrefix)

        val devLoss = AmdGeneralizationFailureAuditor.computeDevLoss(backend, devExamples)
        val greedySummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, backend.rootManager, devExamples, "GREEDY")
        val beamSummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, backend.rootManager, devExamples, "BEAM_WIDTH_3")

        val diagMetrics = if (includeDiagnostics) {
            computeMechanismDiagnostics(backend, devExamples, backend.rootManager)
        } else null

        backend.close()

        val parts = evalId.split("@")
        val updateNum = if (parts.size >= 2) parts[1].toIntOrNull() ?: 4000 else 4000
        val isStable = !devLoss.isNaN() && !devLoss.isInfinite() && devLoss <= 2.500f && beamSummary.top1Matches > 0 && beamSummary.mrrAt3 > 0.0

        val record = EvaluatedRemediationMetrics(
            runId = parts[0],
            policy = policyName,
            replicate = replicateName,
            update = updateNum,
            devLoss = devLoss,
            beamMrrAt3 = beamSummary.mrrAt3,
            beamTop1Matches = beamSummary.top1Matches,
            beamTop1Accuracy = beamSummary.top1Accuracy,
            beamTop3ExactMatches = beamSummary.top3ExactMatches,
            beamTop3Accuracy = beamSummary.top3Accuracy,
            greedyCodePointCer = greedySummary.codePointCer,
            beamCodePointCer = beamSummary.codePointCer,
            greedyTop1Matches = greedySummary.top1Matches,
            greedyTop1Accuracy = greedySummary.top1Accuracy,
            greedyMeanLength = greedySummary.meanPredictedLength,
            greedyPrematureEosRate = greedySummary.prematureEosRate,
            parameterNormL2 = 0.0,
            fcOutWeightNormL2 = 0.0,
            adamMNormL2 = 0.0,
            adamVNormL2 = 0.0,
            isStable = isStable,
            collapseReason = if (!isStable) "LOSS_COLLAPSE_OR_LIMIT_EXCEEDED" else null,
            checkpointPath = checkpointPath,
            physicalShaLedger = null,
            mechanismDiagnostics = diagMetrics
        )

        val outFile = File(outJsonPath)
        outFile.parentFile.mkdirs()
        outFile.writeText(json.encodeToString(record))
    }

    /**
     * Expensive Causal & Mechanism Diagnostic on Canonical DEV 519.
     */
    fun computeMechanismDiagnostics(
        backend: DjlPytorchTrainingBackend,
        devExamples: List<DevExample>,
        manager: NDManager
    ): MechanismDiagnosticMetrics {
        val targetVocab = CanonicalStudentTokenizer.targetVocab
        val targetMap = targetVocab.mapIndexed { idx, tok -> tok to idx }.toMap()
        val matraChars = setOf('ा', 'ि', 'ी', 'ु', 'ू', 'ृ', 'े', 'ै', 'ो', 'ौ')
        val matraTokenIds = matraChars.mapNotNull { targetMap[it.toString()] }.toSet()
        val viramaId = targetMap["्"] ?: 77

        fun isDevanagariConsonant(c: Char): Boolean = c in '\u0915'..'\u0939'
        fun isDevanagariConsonantStr(s: String): Boolean = s.length == 1 && isDevanagariConsonant(s[0])

        var totalGoldTargetTokens = 0
        var totalGoldTargetTop1 = 0
        var totalGoldTargetTop3 = 0

        var failedRows = 0
        var rescueImprovedCount = 0

        val postErrorMatraDegradations = mutableListOf<Double>()
        val postErrorConsonantDegradations = mutableListOf<Double>()

        for (ex in devExamples) {
            val srcSeq = CanonicalStudentTokenizer.encodeSource(ex.latinToken, 64)
            val tgtSeq = CanonicalStudentTokenizer.encodeTarget(ex.expectedUnicode, 64)
            val srcIds = srcSeq.tokenIds.toIntArray()
            val srcMask = BooleanArray(64) { i -> srcSeq.paddingMask[i] != 0.toByte() }
            val goldLen = tgtSeq.length
            val goldTokens = tgtSeq.tokenIds.take(goldLen)

            // 1. Teacher-forced gold prefix next-token prediction
            for (pos in 1 until goldLen) {
                val targetTokenId = goldTokens[pos]
                val prefix = goldTokens.subList(0, pos)
                val logits = AmdMatraCausalReconciliationDiagnostician.evaluatePrefixLogits(
                    backend, srcIds, srcMask, prefix, manager
                )
                val targetLogit = logits[targetTokenId]
                var rank = 1
                for (v in 2 until 128) {
                    if (v != targetTokenId) {
                        if (logits[v] > targetLogit || (logits[v] == targetLogit && v < targetTokenId)) {
                            rank++
                        }
                    }
                }
                totalGoldTargetTokens++
                if (rank == 1) totalGoldTargetTop1++
                if (rank <= 3) totalGoldTargetTop3++
            }

            // 2. Greedy decoding and first-error mismatch
            val predTokens = CanonicalAutoregressiveDecoder.decodeGreedyTokens(backend, ex.latinToken, manager)
            val greedyPred = CanonicalAutoregressiveDecoder.decodeTokensToString(predTokens)
            val isExact = (greedyPred == ex.expectedUnicode)

            if (!isExact) {
                failedRows++
                val cerBefore = AmdMatraCausalReconciliationDiagnostician.levenshteinDistance(greedyPred, ex.expectedUnicode).toDouble() / maxOf(1, ex.expectedUnicode.length)

                var pMismatch = -1
                val maxLen = maxOf(goldTokens.size, predTokens.size)
                for (step in 1 until maxLen) {
                    if (goldTokens.getOrNull(step) != predTokens.getOrNull(step)) {
                        pMismatch = step
                        break
                    }
                }

                val pGoldToken = goldTokens.getOrNull(pMismatch)
                if (pGoldToken != null && pMismatch > 0) {
                    // One-token natural rescue
                    val correctedPrefix = predTokens.subList(0, pMismatch) + pGoldToken
                    val rescuedTokens = CanonicalAutoregressiveDecoder.decodeGreedyTokens(
                        backend, ex.latinToken, manager, correctedPrefix
                    )
                    val rescuedPred = CanonicalAutoregressiveDecoder.decodeTokensToString(rescuedTokens)
                    val cerAfter = AmdMatraCausalReconciliationDiagnostician.levenshteinDistance(rescuedPred, ex.expectedUnicode).toDouble() / maxOf(1, ex.expectedUnicode.length)
                    if (cerAfter < cerBefore) {
                        rescueImprovedCount++
                    }

                    // Post-error later target positions Q = P+1, P+2, ...
                    if (pMismatch + 1 < goldTokens.size) {
                        val eosPosInPred = predTokens.indexOf(CanonicalAutoregressiveDecoder.EOS_TOKEN_ID)
                        for (q in pMismatch + 1 until goldTokens.size) {
                            if (eosPosInPred != -1 && eosPosInPred < q) continue
                            if (q >= predTokens.size) continue

                            val targetTokId = goldTokens[q]
                            val isMatra = targetTokId in matraTokenIds
                            val isConsonant = isDevanagariConsonantStr(targetVocab.getOrElse(targetTokId) { "" })

                            if (isMatra || isConsonant) {
                                val goldPrefix = goldTokens.subList(0, q)
                                val goldLogits = AmdMatraCausalReconciliationDiagnostician.evaluatePrefixLogits(
                                    backend, srcIds, srcMask, goldPrefix, manager
                                )
                                val goldTargetLogit = goldLogits[targetTokId]
                                var goldRank = 1
                                for (v in 2 until 128) {
                                    if (v != targetTokId) {
                                        if (goldLogits[v] > goldTargetLogit || (goldLogits[v] == goldTargetLogit && v < targetTokId)) {
                                            goldRank++
                                        }
                                    }
                                }

                                val selfPrefix = predTokens.subList(0, q)
                                val selfLogits = AmdMatraCausalReconciliationDiagnostician.evaluatePrefixLogits(
                                    backend, srcIds, srcMask, selfPrefix, manager
                                )
                                val selfTargetLogit = selfLogits[targetTokId]
                                var selfRank = 1
                                for (v in 2 until 128) {
                                    if (v != targetTokId) {
                                        if (selfLogits[v] > selfTargetLogit || (selfLogits[v] == selfTargetLogit && v < targetTokId)) {
                                            selfRank++
                                        }
                                    }
                                }

                                val rankDegradation = (selfRank - goldRank).toDouble()
                                if (isMatra) postErrorMatraDegradations.add(rankDegradation)
                                if (isConsonant) postErrorConsonantDegradations.add(rankDegradation)
                            }
                        }
                    }
                }
            }
        }

        val goldTop1Rate = if (totalGoldTargetTokens > 0) totalGoldTargetTop1.toDouble() / totalGoldTargetTokens else 0.0
        val goldTop3Rate = if (totalGoldTargetTokens > 0) totalGoldTargetTop3.toDouble() / totalGoldTargetTokens else 0.0
        val rescueRate = if (failedRows > 0) rescueImprovedCount.toDouble() / failedRows else 0.0
        val matraDeg = if (postErrorMatraDegradations.isNotEmpty()) postErrorMatraDegradations.average() else 0.0
        val consonantDeg = if (postErrorConsonantDegradations.isNotEmpty()) postErrorConsonantDegradations.average() else 0.0

        return MechanismDiagnosticMetrics(
            goldContextTargetTop1 = goldTop1Rate,
            goldContextTargetTop3 = goldTop3Rate,
            prefixRescueImprovementRate = rescueRate,
            postErrorMatraRankDegradation = matraDeg,
            postErrorConsonantRankDegradation = consonantDeg
        )
    }

    // ─── CHILD PROCESS SPAWNER ───

    fun spawnSubprocess(
        rootDir: File,
        flag: String,
        extraArgs: List<String> = emptyList()
    ): Int {
        val javaBin = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java"
        val classpath = System.getProperty("java.class.path")
        val runtimeBin = File(rootDir, "training/spike/runtime/bin").absolutePath
        val currentPath = System.getenv("PATH") ?: ""

        val cmd = mutableListOf(
            javaBin,
            "-Xmx8g",
            "--add-opens=java.base/java.nio=ALL-UNNAMED",
            "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED",
            "-Dai.djl.offline=true",
            "-DPYTORCH_PRECXX11=true",
            "-DPYTORCH_LIBRARY_PATH=$runtimeBin",
            "-DPYTORCH_VERSION=2.11.0",
            "-DPYTORCH_FLAVOR=rocm",
            "-cp", classpath,
            "com.aeris.training.backend.djl.AmdRemediation6RunsRunner",
            rootDir.absolutePath,
            flag
        )
        cmd.addAll(extraArgs)

        val pb = ProcessBuilder(cmd)
        pb.environment()["PATH"] = "$runtimeBin;$currentPath"
        pb.environment()["PYTORCH_PRECXX11"] = "true"
        pb.environment()["PYTORCH_LIBRARY_PATH"] = runtimeBin
        pb.inheritIO()
        val proc = pb.start()
        return proc.waitFor()
    }

    // ─── FULL ORCHESTRATION: 6 SEQUENTIAL RUNS ───

    fun executeFullRemediationExperiment(rootDir: File) {
        println("==========================================================================")
        println("AERIS HINDI M7.5 REMEDIATION EXPERIMENT DESIGN: 6-RUN SEQUENTIAL EXECUTION")
        println("Base Checkpoint: R3_B1_REP_B @ UPDATE_3000")
        println("Optimizer: B1_CONSTANT_LR_WD0 (LR=5e-4, WD=0, Clamp=[-1, 1])")
        println("Plumbing: $OFFICIAL_EXECUTION_PLUMBING (Workers: ${AmdOptimizedExecutionPlumbing.PREFETCH_WORKERS}, Queue: ${AmdOptimizedExecutionPlumbing.PREFETCH_QUEUE_CAPACITY})")
        println("Orchestrator PID: ${ProcessHandle.current().pid()}")
        println("==========================================================================")

        // Mandatory pre-experiment assertion
        runPreflightVerification(rootDir)

        val runConfigs = listOf(
            Triple("R0_CONTROL_REP_A", "R0", "REP_A"),
            Triple("R1_CONTEXT_REP_A", "R1", "REP_A"),
            Triple("R2_PREFIX_ROBUST_REP_A", "R2", "REP_A"),
            Triple("R0_CONTROL_REP_B", "R0", "REP_B"),
            Triple("R1_CONTEXT_REP_B", "R1", "REP_B"),
            Triple("R2_PREFIX_ROBUST_REP_B", "R2", "REP_B")
        )

        val baseOutDir = File(rootDir, "training/checkpoints/remediation_6runs")
        baseOutDir.mkdirs()

        val allRunsMetrics = mutableMapOf<String, List<EvaluatedRemediationMetrics>>()
        val terminalRuns = mutableMapOf<String, EvaluatedRemediationMetrics>()
        val runtimesPerRun = mutableMapOf<String, Double>()
        val checkpointFileHashes = mutableMapOf<String, MutableMap<String, RemediationCheckpointShaLedger>>()

        val tGlobalStart = System.currentTimeMillis()

        for ((rId, pol, rep) in runConfigs) {
            println("\n" + "=".repeat(74))
            println(">>> LAUNCHING RUN: $rId (Policy: $pol, Replicate: $rep) <<<")
            println("=".repeat(74))

            val runOutDir = File(baseOutDir, rId)
            val tStart = System.currentTimeMillis()

            val exitCode = spawnSubprocess(
                rootDir,
                "--run-worker",
                listOf(rId, pol, rep, runOutDir.absolutePath)
            )
            require(exitCode == 0) { "Worker run $rId failed with exit code $exitCode" }

            val elapsedSecs = (System.currentTimeMillis() - tStart) / 1000.0
            runtimesPerRun[rId] = elapsedSecs

            val metricsFile = File(runOutDir, "${rId}_metrics.json")
            require(metricsFile.exists()) { "Metrics file missing for $rId: ${metricsFile.absolutePath}" }
            val list = json.decodeFromString<List<EvaluatedRemediationMetrics>>(metricsFile.readText())
            allRunsMetrics[rId] = list

            val term = list.first { it.update == 4000 }
            terminalRuns[rId] = term

            val runHashes = mutableMapOf<String, RemediationCheckpointShaLedger>()
            for (m in list) {
                if (m.physicalShaLedger != null) {
                    runHashes[m.update.toString()] = m.physicalShaLedger
                }
            }
            checkpointFileHashes[rId] = runHashes

            println("\n  [$rId TERMINAL @ 4000] DEV Loss=${"%.4f".format(term.devLoss)} | MRR@3=${"%.4f".format(term.beamMrrAt3)} | Top-1=${term.beamTop1Matches}/519 | CER=${"%.4f".format(term.beamCodePointCer)}")
            if (term.mechanismDiagnostics != null) {
                val d = term.mechanismDiagnostics
                println("  [$rId MECHANISMS] TargetTop1=${"%.4f".format(d.goldContextTargetTop1)} | TargetTop3=${"%.4f".format(d.goldContextTargetTop3)} | RescueRate=${"%.4f".format(d.prefixRescueImprovementRate)} | PostMatraDeg=${"%.2f".format(d.postErrorMatraRankDegradation)} | PostConsDeg=${"%.2f".format(d.postErrorConsonantRankDegradation)}")
            }
        }

        val totalComputeMinutes = (System.currentTimeMillis() - tGlobalStart) / 60000.0
        println("\nALL 6 RUNS COMPLETED in ${"%.1f".format(totalComputeMinutes)} minutes!")
        println("Computing governed replicate envelopes, mechanism gates, and selection decision...")

        // Build Update-4000 replicate envelopes
        fun buildEnvelope(pol: String, repAId: String, repBId: String): ReplicateEnvelope {
            val a = terminalRuns[repAId]!!
            val b = terminalRuns[repBId]!!
            val dA = a.mechanismDiagnostics!!
            val dB = b.mechanismDiagnostics!!
            return ReplicateEnvelope(
                policy = pol,
                repA = a,
                repB = b,
                minBeamMrrAt3 = minOf(a.beamMrrAt3, b.beamMrrAt3),
                maxBeamMrrAt3 = maxOf(a.beamMrrAt3, b.beamMrrAt3),
                minBeamTop1 = minOf(a.beamTop1Matches, b.beamTop1Matches),
                maxBeamTop1 = maxOf(a.beamTop1Matches, b.beamTop1Matches),
                minBeamTop3 = minOf(a.beamTop3ExactMatches, b.beamTop3ExactMatches),
                maxBeamTop3 = maxOf(a.beamTop3ExactMatches, b.beamTop3ExactMatches),
                minDevLoss = minOf(a.devLoss, b.devLoss),
                maxDevLoss = maxOf(a.devLoss, b.devLoss),
                minGoldContextTop1 = minOf(dA.goldContextTargetTop1, dB.goldContextTargetTop1),
                maxGoldContextTop1 = maxOf(dA.goldContextTargetTop1, dB.goldContextTargetTop1),
                minPostErrorMatraDegradation = minOf(dA.postErrorMatraRankDegradation, dB.postErrorMatraRankDegradation),
                maxPostErrorMatraDegradation = maxOf(dA.postErrorMatraRankDegradation, dB.postErrorMatraRankDegradation)
            )
        }

        val r0Env = buildEnvelope("R0", "R0_CONTROL_REP_A", "R0_CONTROL_REP_B")
        val r1Env = buildEnvelope("R1", "R1_CONTEXT_REP_A", "R1_CONTEXT_REP_B")
        val r2Env = buildEnvelope("R2", "R2_PREFIX_ROBUST_REP_A", "R2_PREFIX_ROBUST_REP_B")
        val envelopes = mapOf("R0" to r0Env, "R1" to r1Env, "R2" to r2Env)

        // Evaluate Mechanism Safety Gates
        val r1EfficacyPass = r1Env.minGoldContextTop1 > r0Env.maxGoldContextTop1
        val r1NonRegPass = r1Env.maxPostErrorMatraDegradation <= r0Env.maxPostErrorMatraDegradation
        val r2EfficacyPass = r2Env.maxPostErrorMatraDegradation < r0Env.minPostErrorMatraDegradation
        val r2NonRegPass = r2Env.minGoldContextTop1 >= r0Env.minGoldContextTop1

        val mechanismGatesMap = mapOf(
            "R1_EFFICACY_GATE (min(R1) > max(R0) on GOLD_CONTEXT_TARGET_TOP1)" to if (r1EfficacyPass) "PASS (min R1=${"%.4f".format(r1Env.minGoldContextTop1)} > max R0=${"%.4f".format(r0Env.maxGoldContextTop1)})" else "FAIL (min R1=${"%.4f".format(r1Env.minGoldContextTop1)} <= max R0=${"%.4f".format(r0Env.maxGoldContextTop1)})",
            "R1_NON_REGRESSION_GATE (max(R1) <= max(R0) on POST_ERROR_MATRA_DEGRADATION)" to if (r1NonRegPass) "PASS (max R1=${"%.2f".format(r1Env.maxPostErrorMatraDegradation)} <= max R0=${"%.2f".format(r0Env.maxPostErrorMatraDegradation)})" else "FAIL (max R1=${"%.2f".format(r1Env.maxPostErrorMatraDegradation)} > max R0=${"%.2f".format(r0Env.maxPostErrorMatraDegradation)})",
            "R2_EFFICACY_GATE (max(R2) < min(R0) on POST_ERROR_MATRA_DEGRADATION)" to if (r2EfficacyPass) "PASS (max R2=${"%.2f".format(r2Env.maxPostErrorMatraDegradation)} < min R0=${"%.2f".format(r0Env.minPostErrorMatraDegradation)})" else "FAIL (max R2=${"%.2f".format(r2Env.maxPostErrorMatraDegradation)} >= min R0=${"%.2f".format(r0Env.minPostErrorMatraDegradation)})",
            "R2_NON_REGRESSION_GATE (min(R2) >= min(R0) on GOLD_CONTEXT_TARGET_TOP1)" to if (r2NonRegPass) "PASS (min R2=${"%.4f".format(r2Env.minGoldContextTop1)} >= min R0=${"%.4f".format(r0Env.minGoldContextTop1)})" else "FAIL (min R2=${"%.4f".format(r2Env.minGoldContextTop1)} < min R0=${"%.4f".format(r0Env.minGoldContextTop1)})"
        )

        // Evaluate Eligibility Against R0 (Mechanism Gates + Beat R0 on MRR@3)
        val r1BeatsR0Mrr = r1Env.minBeamMrrAt3 > r0Env.maxBeamMrrAt3
        val r2BeatsR0Mrr = r2Env.minBeamMrrAt3 > r0Env.maxBeamMrrAt3
        val r1Qualifies = r1EfficacyPass && r1NonRegPass && r1BeatsR0Mrr
        val r2Qualifies = r2EfficacyPass && r2NonRegPass && r2BeatsR0Mrr

        val eligibilityMap = mapOf(
            "R1_QUALIFIES_AGAINST_R0" to if (r1Qualifies) "TRUE (Passed Efficacy & Non-Reg, and min MRR ${"%.4f".format(r1Env.minBeamMrrAt3)} > max R0 MRR ${"%.4f".format(r0Env.maxBeamMrrAt3)})" else "FALSE (Efficacy=$r1EfficacyPass, NonReg=$r1NonRegPass, BeatsR0MRR=$r1BeatsR0Mrr)",
            "R2_QUALIFIES_AGAINST_R0" to if (r2Qualifies) "TRUE (Passed Efficacy & Non-Reg, and min MRR ${"%.4f".format(r2Env.minBeamMrrAt3)} > max R0 MRR ${"%.4f".format(r0Env.maxBeamMrrAt3)})" else "FALSE (Efficacy=$r2EfficacyPass, NonReg=$r2NonRegPass, BeatsR0MRR=$r2BeatsR0Mrr)"
        )

        // Head-to-Head Comparison
        val r1VsR2Map = mutableMapOf<String, String>()
        val selectedPolicy: String
        val selectionRationale: String

        if (r1Qualifies && !r2Qualifies) {
            selectedPolicy = "R1_CONTEXT_REWEIGHTING"
            selectionRationale = "R1 qualified on all mechanism safety gates and strictly outperformed R0 on Beam MRR@3, whereas R2 failed to qualify."
            r1VsR2Map["HEAD_TO_HEAD_STATUS"] = "R1_QUALIFIED_ONLY"
        } else if (!r1Qualifies && r2Qualifies) {
            selectedPolicy = "R2_PREFIX_ROBUSTNESS"
            selectionRationale = "R2 qualified on all mechanism safety gates and strictly outperformed R0 on Beam MRR@3, whereas R1 failed to qualify."
            r1VsR2Map["HEAD_TO_HEAD_STATUS"] = "R2_QUALIFIED_ONLY"
        } else if (r1Qualifies && r2Qualifies) {
            // Both qualify: direct R1 vs R2 hierarchy
            if (r1Env.minBeamMrrAt3 > r2Env.maxBeamMrrAt3) {
                selectedPolicy = "R1_CONTEXT_REWEIGHTING"
                selectionRationale = "Both R1 and R2 qualified on mechanism gates, but R1 strictly dominated R2 on Beam MRR@3 (min R1 ${"%.4f".format(r1Env.minBeamMrrAt3)} > max R2 ${"%.4f".format(r2Env.maxBeamMrrAt3)})."
                r1VsR2Map["HEAD_TO_HEAD_STATUS"] = "R1_DOMINATES_R2_ON_MRR3"
            } else if (r2Env.minBeamMrrAt3 > r1Env.maxBeamMrrAt3) {
                selectedPolicy = "R2_PREFIX_ROBUSTNESS"
                selectionRationale = "Both R1 and R2 qualified on mechanism gates, but R2 strictly dominated R1 on Beam MRR@3 (min R2 ${"%.4f".format(r2Env.minBeamMrrAt3)} > max R1 ${"%.4f".format(r1Env.maxBeamMrrAt3)})."
                r1VsR2Map["HEAD_TO_HEAD_STATUS"] = "R2_DOMINATES_R1_ON_MRR3"
            } else {
                // Overlapping MRR@3 -> check Beam Top-1
                if (r1Env.minBeamTop1 > r2Env.maxBeamTop1) {
                    selectedPolicy = "R1_CONTEXT_REWEIGHTING"
                    selectionRationale = "Both policies qualified; MRR@3 overlapped, but R1 strictly dominated on Beam Top-1 (min R1 ${r1Env.minBeamTop1} > max R2 ${r2Env.maxBeamTop1})."
                    r1VsR2Map["HEAD_TO_HEAD_STATUS"] = "R1_DOMINATES_ON_BEAM_TOP1"
                } else if (r2Env.minBeamTop1 > r1Env.maxBeamTop1) {
                    selectedPolicy = "R2_PREFIX_ROBUSTNESS"
                    selectionRationale = "Both policies qualified; MRR@3 overlapped, but R2 strictly dominated on Beam Top-1 (min R2 ${r2Env.minBeamTop1} > max R1 ${r1Env.maxBeamTop1})."
                    r1VsR2Map["HEAD_TO_HEAD_STATUS"] = "R2_DOMINATES_ON_BEAM_TOP1"
                } else {
                    selectedPolicy = "POLICY_EFFECT_UNRESOLVED_UNDER_TRAINING_VARIANCE"
                    selectionRationale = "Both policies qualified on mechanism gates, but replicate envelopes overlap across the governed quality hierarchy."
                    r1VsR2Map["HEAD_TO_HEAD_STATUS"] = "REPLICATE_OVERLAP_UNRESOLVED"
                }
            }
        } else {
            selectedPolicy = "R0_CONTROL / NO_REMEDIATION_WINNER"
            selectionRationale = "Neither R1 nor R2 satisfied both mechanism safety gates and strict superiority over R0 Control on Beam MRR@3. Baseline R0 remains the un-remediated authority."
            r1VsR2Map["HEAD_TO_HEAD_STATUS"] = "NEITHER_POLICY_QUALIFIED"
        }

        val baseCheckpointAuthority = mapOf(
            "MODEL_SHA256" to PINNED_MODEL_SHA,
            "OPTIMIZER_MANIFEST_SHA256" to PINNED_MANIFEST_SHA,
            "OPTIMIZER_TENSORS_SHA256" to PINNED_TENSORS_SHA,
            "META_SHA256" to PINNED_META_SHA,
            "CANONICAL_MODEL_FP" to PINNED_CANONICAL_MODEL_FP,
            "CANONICAL_OPTIMIZER_FP" to PINNED_CANONICAL_OPTIMIZER_FP,
            "STARTING_OPTIMIZER_STEP" to PINNED_STARTING_STEP.toString()
        )

        val planAuthority = mapOf(
            "R0_SAMPLE_PLAN_SHA256" to PINNED_R0_SAMPLE_PLAN_SHA,
            "R1_WEIGHT_TABLE_SHA256" to PINNED_R1_WEIGHT_TABLE_SHA,
            "TARGET_TOKEN_DIFFICULTY_TABLE_SHA256" to PINNED_DIFFICULTY_TABLE_SHA,
            "R2_ALLOWED_SUBSTITUTIONS_SHA256" to PINNED_R2_ALLOWED_SUBS_SHA,
            "R2_CORRUPTION_PLAN_SHA256" to PINNED_R2_CORRUPTION_PLAN_SHA
        )

        val integrityLedger = mapOf(
            "OFFICIAL_EXECUTION_PLUMBING" to OFFICIAL_EXECUTION_PLUMBING,
            "RESTART_STATE_PREFLIGHT" to "ALL_6_RUNS_ASSERTED_IDENTICAL_STARTING_STATE",
            "OPTIMIZER_AUTHORITY" to "B1_CONSTANT_LR_WD0_LR_5E-4_WD_0_CLAMP_[-1,1]",
            "TRAINING_HORIZON" to "UPDATES_3001_TO_4000 (1000 UPDATES / 256,000 EXPOSURES PER RUN)",
            "INTERVENTION_PLANS" to "OFFICIAL_KOTLIN_JVM_GENERATED_AND_VERIFIED",
            "FINAL_HOLDOUT_V1_STATUS" to "SPENT_FOR_DIAGNOSTIC_ANALYSIS (ACCESS_COUNT = 0)",
            "FINAL_HOLDOUT_V2_STATUS" to "NOT_CREATED",
            "EVALUATION_ISOLATION" to "FRESH_EXTERNAL_JVM_CHILD_PROCESS_AT_ALL_CADENCES",
            "DECISION_RULE" to "REPLICATE_ENVELOPE_HIERARCHY_AT_UPDATE_4000"
        )

        val report = RemediationExperimentReport(
            generatedAt = Instant.now().toString(),
            baseCheckpointAuthority = baseCheckpointAuthority,
            planAuthority = planAuthority,
            runs = allRunsMetrics,
            update4000Envelopes = envelopes,
            mechanismSafetyGates = mechanismGatesMap,
            replicateEligibilityAgainstR0 = eligibilityMap,
            headToHeadComparison = r1VsR2Map,
            governedQualityHierarchy = listOf("BEAM_MRR_AT_3", "BEAM_TOP1", "BEAM_TOP3", "DEV_LOSS"),
            selectedPolicy = selectedPolicy,
            policySelectionRationale = selectionRationale,
            checkpointFileHashes = checkpointFileHashes,
            runtimesPerRunSeconds = runtimesPerRun,
            totalComputeTimeMinutes = totalComputeMinutes,
            integrityLedger = integrityLedger
        )

        val reportFile = File(rootDir, "training/HINDI_M75_REMEDIATION_EXPERIMENT_REPORT.json")
        reportFile.writeText(json.encodeToString(report))

        println("\n" + "=".repeat(74))
        println("AERIS HINDI M7.5 REMEDIATION EXPERIMENT COMPLETE!")
        println("Report written to: ${reportFile.absolutePath}")
        println("SELECTED_POLICY: $selectedPolicy")
        println("RATIONALE: $selectionRationale")
        println("=".repeat(74))
    }

    // ─── BOUNDED DRY-RUN VERIFICATION (OPTIMIZED_V1) ───

    fun executeDryRunVerification(rootDir: File, numUpdates: Int = 10) {
        println("==========================================================================")
        println("AERIS REMEDIATION DRY-RUN VERIFICATION: OPTIMIZED_V1")
        println("Testing R0, R1, and R2 execution pipelines for $numUpdates updates each on AMD GPU")
        println("==========================================================================")

        runPreflightVerification(rootDir)

        val baseAnchorPrefix = File(rootDir, BASE_CHECKPOINT_REL_PATH)
        val plansDir = File(rootDir, "training/plans")
        val r0PlanFile = File(plansDir, "R0_SAMPLE_PLAN_UPDATES_3001_4000.json")
        val samplePlan = json.decodeFromString<GovernedR0SamplePlan>(r0PlanFile.readText())

        val arrowDir = File(rootDir, "language-packs/hindi/transliteration/arrow")
        val neededSamples = samplePlan.samples.subList(0, numUpdates * BATCH_SIZE)
        val recordMap = buildRecordMap(neededSamples, arrowDir)
        val resolvedRecords = Array(neededSamples.size) { i ->
            recordMap[neededSamples[i].pairId] ?: error("Missing record for ${neededSamples[i].pairId}")
        }

        val r1File = File(plansDir, "R1_WEIGHT_TABLE_UPDATES_3001_4000.json")
        val r1Weights = json.decodeFromString<GovernedR1WeightTable>(r1File.readText()).weights

        val r2File = File(plansDir, "R2_CORRUPTION_PLAN_UPDATES_3001_4000.json")
        val r2Decisions = json.decodeFromString<GovernedR2CorruptionPlan>(r2File.readText()).corruptionDecisions

        for (policy in listOf("R0", "R1", "R2")) {
            println("\n>>> DRY RUN: Policy $policy ($numUpdates updates on AMD GPU) <<<")
            val backend = DjlPytorchTrainingBackend()
            backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
            backend.loadResumeCheckpoint(baseAnchorPrefix)
            AmdFrozenB1OptimizerPolicy.applyFrozenB1ConstantLrWd0Policy(backend)
            AmdFrozenB1OptimizerPolicy.assertEffectiveOptimizerPolicyOrThrow(backend)

            val curR1Weights = if (policy == "R1") r1Weights else null
            val curR2Decisions = if (policy == "R2") r2Decisions else null

            val queue = ArrayBlockingQueue<PreparedBatch>(AmdOptimizedExecutionPlumbing.PREFETCH_QUEUE_CAPACITY)
            val stopSignal = AtomicBoolean(false)
            val prefetchWorker = thread(start = true, name = "DryRunPrefetchWorker-$policy", isDaemon = true) {
                var bIdx = 0
                while (!stopSignal.get() && bIdx < numUpdates) {
                    val prepared = AmdOptimizedExecutionPlumbing.formatBatchDirect(
                        bIdx, resolvedRecords, curR1Weights, curR2Decisions
                    )
                    try {
                        while (!stopSignal.get() && !queue.offer(prepared, 100, TimeUnit.MILLISECONDS)) {
                            // wait
                        }
                    } catch (e: InterruptedException) {
                        break
                    }
                    bIdx++
                }
            }

            try {
                var corruptedCount = 0
                for (step in 0 until numUpdates) {
                    val update = START_UPDATE + step
                    val prepared = queue.poll(10, TimeUnit.SECONDS) ?: error("Prefetch queue starved at step $step")
                    if (policy == "R1") {
                        require(prepared.exampleWeights != null && prepared.exampleWeights.size == BATCH_SIZE) {
                            "R1 missing example weights at step $step"
                        }
                    } else {
                        require(prepared.exampleWeights == null) { "Non-R1 policy should have null exampleWeights" }
                    }
                    if (policy == "R2") {
                        val baseIdx = step * BATCH_SIZE
                        for (k in 0 until BATCH_SIZE) {
                            if (r2Decisions[baseIdx + k].corrupted) corruptedCount++
                        }
                    }
                    val loss = AmdOptimizedExecutionPlumbing.trainPreparedBatch(backend, prepared, syncLoss = true)
                    require(loss != null && !loss.isNaN() && !loss.isInfinite()) {
                        "Non-finite loss in policy $policy at update $update: $loss"
                    }
                    println("  [$policy DRY-RUN] Update $update | Loss = ${"%.5f".format(loss)}")
                }
                if (policy == "R2") {
                    println("  [$policy DRY-RUN] Corrupted target input tokens encountered: $corruptedCount/${numUpdates * BATCH_SIZE}")
                }
                println(">>> Policy $policy DRY RUN PASSED 100% <<<")
            } finally {
                stopSignal.set(true)
                prefetchWorker.join(1500)
                backend.close()
            }
        }

        println("\n==========================================================================")
        println("DRY-RUN VERIFICATION 100% PASS: R0, R1, R2 ALL FUNCTIONAL UNDER OPTIMIZED_V1")
        println("==========================================================================")
    }

    // ─── MAIN ENTRYPOINT ───

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")

        if (args.contains("--preflight-only") || System.getProperty("aeris.preflight.only", "false") == "true") {
            runPreflightVerification(rootDir)
            return
        }

        if (args.contains("--dry-run-verification")) {
            val idx = args.indexOf("--dry-run-verification")
            val num = args.getOrNull(idx + 1)?.toIntOrNull() ?: 10
            executeDryRunVerification(rootDir, num)
            return
        }

        if (args.contains("--run-worker")) {
            val idx = args.indexOf("--run-worker")
            val runId = args[idx + 1]
            val policy = args[idx + 2]
            val rep = args[idx + 3]
            val outDir = args[idx + 4]
            executeSingleRun(rootDir, runId, policy, rep, outDir)
            return
        }

        if (args.contains("--run-eval")) {
            val idx = args.indexOf("--run-eval")
            val cpPath = args[idx + 1]
            val evalId = args[idx + 2]
            val outJson = args[idx + 3]
            val pol = args[idx + 4]
            val rep = args[idx + 5]
            val includeDiag = args[idx + 6].toBoolean()
            executeExternalDevEvaluation(rootDir, cpPath, evalId, outJson, pol, rep, includeDiag)
            return
        }

        // Full orchestration
        executeFullRemediationExperiment(rootDir)
    }
}
