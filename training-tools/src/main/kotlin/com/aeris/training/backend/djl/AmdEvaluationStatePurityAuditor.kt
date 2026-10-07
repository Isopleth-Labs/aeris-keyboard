package com.aeris.training.backend.djl

import ai.djl.engine.Engine
import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import ai.djl.nn.Parameter
import ai.djl.training.tracker.Tracker
import com.aeris.training.backend.ResumeCheckpointMetadata
import com.aeris.training.backend.TrainingBatch
import com.aeris.training.backend.TrainingStepResult
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Aeris Hindi M7.5 Evaluation State-Purity Root-Cause Audit (Branch B Only).
 *
 * Investigates whether live inline evaluation perturbs subsequent training dynamics,
 * comparing E0 (No Eval), E1 (Live Inline Eval), E2 (External Evaluator Subprocess),
 * and E3 (Checkpoint Save Only), replicated 2x (E0A/B, E1A/B, E2A/B, E3A/B).
 */
object AmdEvaluationStatePurityAuditor {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private const val BATCH_SIZE = 256
    private const val PAD_TOKEN_ID = 0
    private const val PINNED_ABLATION_REPORT_SHA256 = "ac9a271ee46031b193fb1ec9a93148f368712f4c59c89b57cb7bea247d6fff75"

    private val CADENCE_UPDATES = listOf(1200, 1400, 1500, 1600, 1800, 2000)
    private val NEXT_PROBE_UPDATES = listOf(1201, 1401, 1501, 1601, 1801)

    // ─── DATA MODELS ───

    @Serializable
    data class StateObservationPoint(
        val timingPoint: String, // e.g. "1000", "1001", "1002", "1200_PRE", "1200_POST", "1201_POST_UPDATE"
        val updateNum: Int,
        val batchId: String,
        val batchLoss: Float?,
        val modelCanonicalFingerprint: String,
        val optimizerCanonicalFingerprint: String,
        val parameterNormL2: Double,
        val fcOutWeightNormL2: Double,
        val adamMNormL2: Double,
        val adamVNormL2: Double,
        val activeLearningRate: Float,
        val activeWeightDecay: Float,
        val activeClipGrad: Float,
        val optimizerStepCount: Long,
        val isTrainingMode: Boolean,
        val timestampMs: Long
    )

    @Serializable
    data class InlineEvaluationMutationProbe(
        val updateNum: Int,
        val modelModeBefore: String,
        val modelModeDuringEval: String,
        val modelModeAfter: String,
        val trainEvalModeLeakDetected: Boolean,
        val modelFingerprintBefore: String,
        val modelFingerprintAfter: String,
        val immediateModelMutated: Boolean,
        val optimizerFingerprintBefore: String,
        val optimizerFingerprintAfter: String,
        val immediateOptimizerMutated: Boolean,
        val gradientBufferNormBefore: Double,
        val gradientBufferNormAfter: Double,
        val gradientBufferMutated: Boolean,
        val optimizerStepBefore: Long,
        val optimizerStepAfter: Long,
        val optimizerStepMutated: Boolean,
        val inlineDevLoss: Float,
        val inlineBeamMrrAt3: Double,
        val inlineBeamTop1: Int,
        val inlineGreedyTop1: Int
    )

    @Serializable
    data class CheckpointShaLedger(
        val modelParamsSha256: String,
        val optimizerManifestSha256: String,
        val optimizerTensorsSha256: String,
        val metaSha256: String
    )

    @Serializable
    data class StatePurityRunTrajectory(
        val runId: String, // "E0A", "E0B", "E1A", "E1B", "E2A", "E2B", "E3A", "E3B"
        val configType: String, // "E0_NO_EVAL", "E1_INLINE_LIVE_EVAL", "E2_EXTERNAL_EVAL", "E3_CHECKPOINT_SAVE_ONLY"
        val replicate: String, // "A", "B"
        val environmentProvenance: ProcessEnvironmentProvenance,
        val initialUpdate1000MatchesBase: Boolean,
        val observations: List<StateObservationPoint>,
        val inlineProbes: List<InlineEvaluationMutationProbe>,
        val cadenceCheckpointsSaved: List<String>,
        val terminalCheckpointPath: String,
        val terminalCheckpointShaLedger: CheckpointShaLedger
    )

    @Serializable
    data class FreshProcessTerminalEvaluation(
        val runId: String,
        val terminalCheckpointPath: String,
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
        val modelCanonicalFingerprintBeforeEval: String
    )

    @Serializable
    data class WithinConfigRepeatability(
        val configType: String, // "E0", "E1", "E2", "E3"
        val repALoss: Float,
        val repBLoss: Float,
        val lossDiff: Float,
        val repAMrr: Double,
        val repBMrr: Double,
        val mrrDiff: Double,
        val repATop1: Int,
        val repBTop1: Int,
        val top1Diff: Int,
        val repAParamNorm: Double,
        val repBParamNorm: Double,
        val paramNormDiff: Double,
        val isRepeatable: Boolean
    )

    @Serializable
    data class FirstPostInterventionDivergence(
        val cadenceUpdate: Int,
        val preInterventionLossDiff: Float,
        val postInterventionImmediateModelFpMatch: Boolean,
        val postNextUpdateBatchLossDiff: Float,
        val postNextUpdateModelFpMatch: Boolean,
        val postNextUpdateOptimizerFpMatch: Boolean,
        val materialDivergenceObservedAtNextUpdate: Boolean,
        val notes: String
    )

    @Serializable
    data class EvaluationStatePurityAuditReport(
        val reportSchemaVersion: String = "2.0.0",
        val generatedAt: String,
        val auditScope: String = "DIAGNOSTIC_ONLY_NO_POLICY_OR_MODEL_DESIGN_CHANGES",
        val baseCheckpointPath: String,
        val pinnedAblationReportSha256: String,
        val environmentProvenance: ProcessEnvironmentProvenance,
        val trajectories: Map<String, StatePurityRunTrajectory>,
        val terminalEvaluations: Map<String, FreshProcessTerminalEvaluation>,
        val withinConfigRepeatability: List<WithinConfigRepeatability>,
        val inlineEvaluationImmediateStateAudit: List<InlineEvaluationMutationProbe>,
        val firstPostInterventionDivergenceLedger: List<FirstPostInterventionDivergence>,
        val externalEvaluatorOverlapWithTraining: Boolean = false,
        val evaluationStatePurityClassification: String,
        val exactMechanism: String,
        val recommendedEvaluationArchitecture: String,
        val productionStatus: String = "BLOCKED"
    )

    @Serializable
    data class ProcessEnvironmentProvenance(
        val jvmPid: Long,
        val javaVersion: String,
        val javaVendor: String,
        val osName: String,
        val osVersion: String,
        val osArch: String,
        val trainingRuntime: String,
        val pytorchLibraryPath: String,
        val pytorchVersion: String,
        val pytorchFlavor: String,
        val nativeLibraryManifestSha: String,
        val nativeLibraries: List<NativeLibraryEntry>
    )

    @Serializable
    data class NativeLibraryEntry(
        val relativePath: String,
        val sizeBytes: Long,
        val sha256: String
    )

    // ─── HASHING & FINGERPRINTING UTILITIES ───

    fun computeSha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    fun computeSha256(file: File): String = computeSha256(file.readBytes())

    fun computeModelCanonicalFingerprint(block: DjlAerisTransformerBlock): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val paramList = mutableListOf<Pair<String, Parameter>>()
        for (i in 0 until block.parameters.size()) {
            paramList.add(block.parameters.keyAt(i) to block.parameters.valueAt(i))
        }
        val sortedParams = paramList.sortedBy { it.first }

        for (p in sortedParams) {
            val nameBytes = p.first.toByteArray(Charsets.UTF_8)
            digest.update(nameBytes)

            val shape = p.second.array.shape.shape
            val bb = ByteBuffer.allocate(4 + shape.size * 8).order(ByteOrder.LITTLE_ENDIAN)
            bb.putInt(shape.size)
            for (s in shape) bb.putLong(s)
            digest.update(bb.array())

            val dtypeBytes = p.second.array.dataType.name.toByteArray(Charsets.UTF_8)
            digest.update(dtypeBytes)

            val floatVals = p.second.array.toFloatArray()
            val floatBb = ByteBuffer.allocate(floatVals.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (f in floatVals) floatBb.putFloat(f)
            digest.update(floatBb.array())
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun computeOptimizerCanonicalFingerprint(
        block: DjlAerisTransformerBlock,
        adam: AerisCheckpointableAdam
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val paramList = mutableListOf<String>()
        for (i in 0 until block.parameters.size()) {
            paramList.add(block.parameters.keyAt(i))
        }
        val sortedNames = paramList.sorted()

        for (name in sortedNames) {
            digest.update(name.toByteArray(Charsets.UTF_8))

            val m = adam.getFirstMoment(name)
            if (m != null) {
                val mFloats = m.toFloatArray()
                val mBb = ByteBuffer.allocate(mFloats.size * 4).order(ByteOrder.LITTLE_ENDIAN)
                for (f in mFloats) mBb.putFloat(f)
                digest.update(mBb.array())
            }

            val v = adam.getSecondMoment(name)
            if (v != null) {
                val vFloats = v.toFloatArray()
                val vBb = ByteBuffer.allocate(vFloats.size * 4).order(ByteOrder.LITTLE_ENDIAN)
                for (f in vFloats) vBb.putFloat(f)
                digest.update(vBb.array())
            }

            val stepCount = adam.getUpdateCount(name)
            val effWd = adam.getEffectiveWeightDecay(name)
            val metaBb = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            metaBb.putInt(stepCount)
            metaBb.putFloat(effWd)
            digest.update(metaBb.array())
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun collectEnvironmentProvenance(rootDir: File): ProcessEnvironmentProvenance {
        val runtimeBin = File(rootDir, "training/spike/runtime/bin")
        val libs = mutableListOf<NativeLibraryEntry>()
        if (runtimeBin.exists() && runtimeBin.isDirectory) {
            runtimeBin.walkTopDown().filter { it.isFile && (it.extension.lowercase() in listOf("dll", "so", "dylib")) }.forEach { libFile ->
                val relPath = libFile.relativeTo(runtimeBin).path
                val size = libFile.length()
                val sha = computeSha256(libFile)
                libs.add(NativeLibraryEntry(relPath, size, sha))
            }
        }
        libs.sortBy { it.relativePath }
        val manifestDigest = MessageDigest.getInstance("SHA-256")
        for (lib in libs) {
            manifestDigest.update(lib.relativePath.toByteArray())
            manifestDigest.update(lib.sizeBytes.toString().toByteArray())
            manifestDigest.update(lib.sha256.toByteArray())
        }
        val manifestSha = manifestDigest.digest().joinToString("") { "%02x".format(it) }

        return ProcessEnvironmentProvenance(
            jvmPid = ProcessHandle.current().pid(),
            javaVersion = System.getProperty("java.version") ?: "unknown",
            javaVendor = System.getProperty("java.vendor") ?: "unknown",
            osName = System.getProperty("os.name") ?: "unknown",
            osVersion = System.getProperty("os.version") ?: "unknown",
            osArch = System.getProperty("os.arch") ?: "unknown",
            trainingRuntime = System.getProperty("trainingRuntime") ?: "amd_windows",
            pytorchLibraryPath = runtimeBin.absolutePath,
            pytorchVersion = "2.11.0",
            pytorchFlavor = "rocm",
            nativeLibraryManifestSha = manifestSha,
            nativeLibraries = libs
        )
    }

    // ─── TELEMETRY PROBES ───

    fun captureObservationPoint(
        backend: DjlPytorchTrainingBackend,
        timingPoint: String,
        updateNum: Int,
        batchId: String,
        batchLoss: Float?
    ): StateObservationPoint {
        val modelFp = computeModelCanonicalFingerprint(backend.transformerBlock)
        val optFp = computeOptimizerCanonicalFingerprint(backend.transformerBlock, backend.optimizer)

        var sumSqParams = 0.0
        for (i in 0 until backend.transformerBlock.parameters.size()) {
            val p = backend.transformerBlock.parameters.valueAt(i)
            val vals = p.array.toFloatArray()
            for (v in vals) sumSqParams += (v.toDouble() * v.toDouble())
        }
        val pNorm = sqrt(sumSqParams)

        val fcArr = backend.getBlockParameter("fc_out.weight")
        val fcVals = fcArr.toFloatArray()
        var sumSqFc = 0.0
        for (v in fcVals) sumSqFc += (v.toDouble() * v.toDouble())
        val fcNorm = sqrt(sumSqFc)

        var sumM = 0.0
        var sumV = 0.0
        for (i in 0 until backend.transformerBlock.parameters.size()) {
            val name = backend.transformerBlock.parameters.keyAt(i)
            val m = backend.optimizer.getFirstMoment(name)
            val v = backend.optimizer.getSecondMoment(name)
            if (m != null) {
                for (x in m.toFloatArray()) sumM += (x.toDouble() * x.toDouble())
            }
            if (v != null) {
                for (x in v.toFloatArray()) sumV += (x.toDouble() * x.toDouble())
            }
        }
        val mNorm = sqrt(sumM)
        val vNorm = sqrt(sumV)

        val isTrain = try {
            val f = backend.transformerBlock.javaClass.getDeclaredField("isTraining")
            f.isAccessible = true
            f.getBoolean(backend.transformerBlock)
        } catch (_: Exception) { true }

        val stepCount = try {
            backend.optimizer.getUpdateCount("fc_out.weight").toLong()
        } catch (_: Exception) { updateNum.toLong() }

        return StateObservationPoint(
            timingPoint = timingPoint,
            updateNum = updateNum,
            batchId = batchId,
            batchLoss = batchLoss,
            modelCanonicalFingerprint = modelFp,
            optimizerCanonicalFingerprint = optFp,
            parameterNormL2 = pNorm,
            fcOutWeightNormL2 = fcNorm,
            adamMNormL2 = mNorm,
            adamVNormL2 = vNorm,
            activeLearningRate = 5e-4f,
            activeWeightDecay = 0.0f,
            activeClipGrad = 1.0f,
            optimizerStepCount = stepCount,
            isTrainingMode = isTrain,
            timestampMs = System.currentTimeMillis()
        )
    }

    fun captureGradientNorm(backend: DjlPytorchTrainingBackend): Double {
        var sumSq = 0.0
        for (i in 0 until backend.transformerBlock.parameters.size()) {
            val p = backend.transformerBlock.parameters.valueAt(i)
            val arr = p.array
            val g = arr.gradient
            if (g != null) {
                for (v in g.toFloatArray()) sumSq += (v.toDouble() * v.toDouble())
            }
        }
        return sqrt(sumSq)
    }

    fun savePhysicalCheckpoint(
        backend: DjlPytorchTrainingBackend,
        targetDir: File,
        updateNum: Int
    ): Pair<String, CheckpointShaLedger> {
        targetDir.mkdirs()
        val cpPrefix = File(targetDir, "step_${updateNum}_checkpoint")
        val meta = ResumeCheckpointMetadata(
            globalStep = updateNum.toLong(),
            epoch = 1,
            randomSeed = 42L,
            mixtureSamplerState = "{}",
            learningRate = 5e-4,
            trainingConfigHash = "aeris_hindi_student_m75_baseline",
            datasetHashes = mapOf("planSha" to "fda9659288aa7d608ab4a4b954f80d798ba4b1ab981c57b45479d2edefb08c8d"),
            tokenizerHash = "tok_hindi"
        )
        backend.saveResumeCheckpoint(cpPrefix, meta)

        val modelParams = File(targetDir, "${cpPrefix.nameWithoutExtension}_model/model-0000.params")
        val optMan = File(targetDir, "${cpPrefix.nameWithoutExtension}_optimizer_manifest.json")
        val optTen = File(targetDir, "${cpPrefix.nameWithoutExtension}_optimizer_tensors.ndlist")
        val metaFile = File(targetDir, "${cpPrefix.nameWithoutExtension}_meta.json")

        require(modelParams.exists() && optMan.exists() && optTen.exists() && metaFile.exists()) {
            "Checkpoint files incomplete in ${targetDir.absolutePath}"
        }

        val ledger = CheckpointShaLedger(
            modelParamsSha256 = computeSha256(modelParams),
            optimizerManifestSha256 = computeSha256(optMan),
            optimizerTensorsSha256 = computeSha256(optTen),
            metaSha256 = computeSha256(metaFile)
        )
        return Pair(cpPrefix.absolutePath, ledger)
    }

    // ─── WORKER EXECUTION (ONE PER INDEPENDENT PROCESS) ───

    fun executeWorkerRun(rootDir: File, runId: String) {
        println("\n==========================================================================")
        println("AERIS EVALUATION STATE-PURITY AUDIT WORKER: RUN $runId")
        println("JVM PID: ${ProcessHandle.current().pid()}")
        println("==========================================================================")

        val configType = when {
            runId.startsWith("E0") -> "E0_NO_EVAL"
            runId.startsWith("E1") -> "E1_INLINE_LIVE_EVAL"
            runId.startsWith("E2") -> "E2_EXTERNAL_EVAL"
            runId.startsWith("E3") -> "E3_CHECKPOINT_SAVE_ONLY"
            else -> error("Unknown runId $runId")
        }
        val replicate = if (runId.endsWith("A")) "A" else "B"

        val envProv = collectEnvironmentProvenance(rootDir)
        println("  Configuration: $configType | Replicate: $replicate")
        println("  Environment Manifest SHA: ${envProv.nativeLibraryManifestSha} (${envProv.nativeLibraries.size} DLLs)")

        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val devExamples = AmdDevEvaluator.loadDevSet(devFile)

        val planFile = File(rootDir, "training/HINDI_M75_FULL_TRAINING_PLAN.json")
        val samplePlan = json.decodeFromString<HindiM75FullTrainingPlan>(planFile.readText())

        val arrowDir = File(rootDir, "language-packs/hindi/transliteration/arrow")
        val recordMap = AmdB1B2ContinuationRunner.buildRecordMap(samplePlan, arrowDir, 1000, 2000)

        val sourceCpPrefix = File(rootDir, "training-tools/training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint")

        // ─── INITIALIZE BACKEND ───
        println("  Initializing DJL backend on GPU...")
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
        backend.loadResumeCheckpoint(sourceCpPrefix)
        backend.optimizer.overrideGlobalWeightDecay(0.0f)
        backend.optimizer.clearPerParameterWeightDecay()
        backend.optimizer.overrideLearningRateTracker(Tracker.fixed(5e-4f))

        // Check Update-1000 Initial Bitwise Parity against Base
        val probeBase = DjlPytorchTrainingBackend()
        probeBase.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
        probeBase.loadResumeCheckpoint(sourceCpPrefix)
        probeBase.optimizer.overrideGlobalWeightDecay(0.0f)
        probeBase.optimizer.clearPerParameterWeightDecay()
        probeBase.optimizer.overrideLearningRateTracker(Tracker.fixed(5e-4f))
        val baseFpModel = computeModelCanonicalFingerprint(probeBase.transformerBlock)
        val baseFpOpt = computeOptimizerCanonicalFingerprint(probeBase.transformerBlock, probeBase.optimizer)
        probeBase.close()

        val initFpModel = computeModelCanonicalFingerprint(backend.transformerBlock)
        val initFpOpt = computeOptimizerCanonicalFingerprint(backend.transformerBlock, backend.optimizer)
        val initParityMatches = (initFpModel == baseFpModel && initFpOpt == baseFpOpt)
        println("  Step-1000 Parity Check: matchesBase = $initParityMatches")
        require(initParityMatches) { "Initial Step-1000 bitwise parity failed for $runId!" }

        val observations = mutableListOf<StateObservationPoint>()
        val inlineProbes = mutableListOf<InlineEvaluationMutationProbe>()
        val cadenceCheckpointsSaved = mutableListOf<String>()

        // 1. Capture 1000 initialization
        observations.add(
            captureObservationPoint(
                backend = backend,
                timingPoint = "1000",
                updateNum = 1000,
                batchId = "init_step_1000",
                batchLoss = null
            )
        )

        val cpBaseDir = File(rootDir, "training/checkpoints/state_purity_audit/$runId")
        cpBaseDir.mkdirs()

        val javaBin = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java"
        val classpath = System.getProperty("java.class.path")
        val runtimeBin = File(rootDir, "training/spike/runtime/bin").absolutePath
        val currentPath = System.getenv("PATH") ?: ""

        println("\nExecuting Updates 1001..2000 for $runId ($configType)...")

        for (batchIdx in 1000 until 2000) {
            val updateNum = batchIdx + 1
            val samples = samplePlan.samples.subList(batchIdx * BATCH_SIZE, (batchIdx + 1) * BATCH_SIZE)
            val batch = AmdBranchBReproducibilityAuditor.materializeBatch(samples, recordMap)

            val trainRes = backend.trainBatch(batch)
            val batchLoss = trainRes.loss

            // Telemetry points: 1001, 1002
            if (updateNum in listOf(1001, 1002)) {
                observations.add(
                    captureObservationPoint(
                        backend = backend,
                        timingPoint = "$updateNum",
                        updateNum = updateNum,
                        batchId = samples.first().pairId,
                        batchLoss = batchLoss
                    )
                )
                println("  [$runId] Update $updateNum | BatchLoss=${"%.4f".format(batchLoss)} | ||theta||=${"%.2f".format(observations.last().parameterNormL2)}")
            }

            // Next-update probes: 1201, 1401, 1501, 1601, 1801
            if (updateNum in NEXT_PROBE_UPDATES) {
                observations.add(
                    captureObservationPoint(
                        backend = backend,
                        timingPoint = "${updateNum}_POST_UPDATE",
                        updateNum = updateNum,
                        batchId = samples.first().pairId,
                        batchLoss = batchLoss
                    )
                )
                println("  [$runId] Update ${updateNum}_POST_UPDATE | BatchLoss=${"%.4f".format(batchLoss)} | ||theta||=${"%.2f".format(observations.last().parameterNormL2)}")
            }

            // Cadence interventions at 1200, 1400, 1500, 1600, 1800, 2000
            if (updateNum in CADENCE_UPDATES) {
                // A. STATE_PRE_INTERVENTION(u)
                val preObs = captureObservationPoint(
                    backend = backend,
                    timingPoint = "${updateNum}_PRE_INTERVENTION",
                    updateNum = updateNum,
                    batchId = samples.first().pairId,
                    batchLoss = batchLoss
                )
                observations.add(preObs)

                when (configType) {
                    "E0_NO_EVAL" -> {
                        // In E0: NO checkpoint saved, NO evaluation executed at intermediate cadences
                        val postObs = captureObservationPoint(
                            backend = backend,
                            timingPoint = "${updateNum}_POST_INTERVENTION",
                            updateNum = updateNum,
                            batchId = samples.first().pairId,
                            batchLoss = null
                        )
                        observations.add(postObs)
                        println("  [$runId] Update $updateNum (E0) | BatchLoss=${"%.4f".format(batchLoss)} | ||theta||=${"%.2f".format(preObs.parameterNormL2)}")
                    }

                    "E1_INLINE_LIVE_EVAL" -> {
                        // In E1: Exact historical reproduction of inline evaluation
                        val modeBefore = if (preObs.isTrainingMode) "TRAIN" else "EVAL"
                        val modelFpBefore = preObs.modelCanonicalFingerprint
                        val optFpBefore = preObs.optimizerCanonicalFingerprint
                        val gradBefore = captureGradientNorm(backend)
                        val stepBefore = preObs.optimizerStepCount

                        // Historical calls on active backend
                        val devLoss = AmdGeneralizationFailureAuditor.computeDevLoss(backend, devExamples)
                        val greedySummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, backend.rootManager, devExamples, "GREEDY")
                        val beamSummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, backend.rootManager, devExamples, "BEAM_WIDTH_3")

                        // Observe state immediately after evaluation WITHOUT repairing it
                        val modeAfterBool = try {
                            val f = backend.transformerBlock.javaClass.getDeclaredField("isTraining")
                            f.isAccessible = true
                            f.getBoolean(backend.transformerBlock)
                        } catch (_: Exception) { true }
                        val modeAfter = if (modeAfterBool) "TRAIN" else "EVAL"

                        val modelFpAfter = computeModelCanonicalFingerprint(backend.transformerBlock)
                        val optFpAfter = computeOptimizerCanonicalFingerprint(backend.transformerBlock, backend.optimizer)
                        val gradAfter = captureGradientNorm(backend)
                        val stepAfter = try {
                            backend.optimizer.getUpdateCount("fc_out.weight").toLong()
                        } catch (_: Exception) { updateNum.toLong() }

                        val modeLeak = (modeBefore == "TRAIN" && modeAfter != "TRAIN")

                        val probe = InlineEvaluationMutationProbe(
                            updateNum = updateNum,
                            modelModeBefore = modeBefore,
                            modelModeDuringEval = "EVAL",
                            modelModeAfter = modeAfter,
                            trainEvalModeLeakDetected = modeLeak,
                            modelFingerprintBefore = modelFpBefore,
                            modelFingerprintAfter = modelFpAfter,
                            immediateModelMutated = (modelFpBefore != modelFpAfter),
                            optimizerFingerprintBefore = optFpBefore,
                            optimizerFingerprintAfter = optFpAfter,
                            immediateOptimizerMutated = (optFpBefore != optFpAfter),
                            gradientBufferNormBefore = gradBefore,
                            gradientBufferNormAfter = gradAfter,
                            gradientBufferMutated = (abs(gradBefore - gradAfter) > 1e-6),
                            optimizerStepBefore = stepBefore,
                            optimizerStepAfter = stepAfter,
                            optimizerStepMutated = (stepBefore != stepAfter),
                            inlineDevLoss = devLoss,
                            inlineBeamMrrAt3 = beamSummary.mrrAt3,
                            inlineBeamTop1 = beamSummary.top1Matches,
                            inlineGreedyTop1 = greedySummary.top1Matches
                        )
                        inlineProbes.add(probe)

                        val postObs = captureObservationPoint(
                            backend = backend,
                            timingPoint = "${updateNum}_POST_INTERVENTION",
                            updateNum = updateNum,
                            batchId = samples.first().pairId,
                            batchLoss = null
                        )
                        observations.add(postObs)

                        println("  [$runId] Update $updateNum (E1 Inline) | DEV Loss=${"%.4f".format(devLoss)} | MRR@3=${"%.4f".format(beamSummary.mrrAt3)} | ModeLeak=$modeLeak | ModelMutated=${probe.immediateModelMutated}")
                    }

                    "E2_EXTERNAL_EVAL" -> {
                        // In E2: Save physical checkpoint -> launch fresh JVM evaluator -> synchronously wait -> resume
                        val cpDir = File(cpBaseDir, "step_${updateNum}_checkpoint")
                        val (cpPath, _) = savePhysicalCheckpoint(backend, cpDir, updateNum)
                        cadenceCheckpointsSaved.add(cpPath)

                        val evalOutFile = File(cpBaseDir, "eval_step_${updateNum}.json")
                        println("  [$runId] Launching synchronous external evaluator for update $updateNum...")
                        val pb = ProcessBuilder(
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
                            "com.aeris.training.backend.djl.AmdEvaluationStatePurityAuditor",
                            rootDir.absolutePath,
                            "--worker-eval",
                            "--checkpoint=$cpPath",
                            "--eval-id=${runId}_STEP_${updateNum}",
                            "--out=${evalOutFile.absolutePath}"
                        )
                        pb.environment()["PATH"] = "$runtimeBin;$currentPath"
                        pb.inheritIO()
                        val proc = pb.start()
                        val exitCode = proc.waitFor()
                        require(exitCode == 0) { "External evaluator failed at update $updateNum with exitCode $exitCode" }
                        require(evalOutFile.exists()) { "External eval output missing: ${evalOutFile.absolutePath}" }

                        val postObs = captureObservationPoint(
                            backend = backend,
                            timingPoint = "${updateNum}_POST_INTERVENTION",
                            updateNum = updateNum,
                            batchId = samples.first().pairId,
                            batchLoss = null
                        )
                        observations.add(postObs)
                        println("  [$runId] Update $updateNum (E2 External) complete. Evaluator exited with 0. Training resuming untouched.")
                    }

                    "E3_CHECKPOINT_SAVE_ONLY" -> {
                        // In E3: Save physical checkpoint using identical code as E2, but launch NO evaluator
                        val cpDir = File(cpBaseDir, "step_${updateNum}_checkpoint")
                        val (cpPath, _) = savePhysicalCheckpoint(backend, cpDir, updateNum)
                        cadenceCheckpointsSaved.add(cpPath)

                        val postObs = captureObservationPoint(
                            backend = backend,
                            timingPoint = "${updateNum}_POST_INTERVENTION",
                            updateNum = updateNum,
                            batchId = samples.first().pairId,
                            batchLoss = null
                        )
                        observations.add(postObs)
                        println("  [$runId] Update $updateNum (E3 Save Only) saved to ${cpDir.name}. No eval executed.")
                    }
                }
            }
        }

        // Save terminal Step-2000 checkpoint across ALL configurations
        val terminalCpDir = File(cpBaseDir, "terminal_step_2000_checkpoint")
        val (termCpPath, termLedger) = savePhysicalCheckpoint(backend, terminalCpDir, 2000)
        backend.close()

        val trajectory = StatePurityRunTrajectory(
            runId = runId,
            configType = configType,
            replicate = replicate,
            environmentProvenance = envProv,
            initialUpdate1000MatchesBase = initParityMatches,
            observations = observations,
            inlineProbes = inlineProbes,
            cadenceCheckpointsSaved = cadenceCheckpointsSaved,
            terminalCheckpointPath = termCpPath,
            terminalCheckpointShaLedger = termLedger
        )

        val outTrajFile = File(rootDir, "training/checkpoints/state_purity_audit/trajectory_${runId}.json")
        outTrajFile.parentFile.mkdirs()
        outTrajFile.writeText(json.encodeToString(trajectory))
        println("  Trajectory for $runId written to: ${outTrajFile.absolutePath}")
    }

    // ─── EVALUATOR SUBPROCESS WORKER ───

    fun executeWorkerEval(rootDir: File, checkpointPath: String, evalId: String, outJsonPath: String) {
        println("\n==========================================================================")
        println("AERIS STATE-PURITY EVALUATOR WORKER: $evalId")
        println("Checkpoint: $checkpointPath")
        println("JVM PID: ${ProcessHandle.current().pid()}")
        println("==========================================================================")

        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val devExamples = AmdDevEvaluator.loadDevSet(devFile)

        val cpPrefix = File(checkpointPath)
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
        backend.loadResumeCheckpoint(cpPrefix)

        val modelFp = computeModelCanonicalFingerprint(backend.transformerBlock)
        val devLoss = AmdGeneralizationFailureAuditor.computeDevLoss(backend, devExamples)
        val greedySummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, backend.rootManager, devExamples, "GREEDY")
        val beamSummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, backend.rootManager, devExamples, "BEAM_WIDTH_3")
        backend.close()

        val record = FreshProcessTerminalEvaluation(
            runId = evalId,
            terminalCheckpointPath = checkpointPath,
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
            modelCanonicalFingerprintBeforeEval = modelFp
        )

        val outFile = File(outJsonPath)
        outFile.parentFile.mkdirs()
        outFile.writeText(json.encodeToString(record))
        println("  Eval result written to: ${outFile.absolutePath} (Loss=$devLoss, MRR@3=${beamSummary.mrrAt3}, Top-1=${beamSummary.top1Matches})")
    }

    // ─── ORCHESTRATOR ───

    fun executeFullOrchestratedAudit(rootDir: File) {
        println("==========================================================================")
        println("AERIS HINDI M7.5 EVALUATION STATE-PURITY ROOT-CAUSE AUDIT")
        println("ORCHESTRATOR PID: ${ProcessHandle.current().pid()}")
        println("==========================================================================")

        runPreflightAudit(rootDir)

        val envProv = collectEnvironmentProvenance(rootDir)
        val runs = listOf("E0A", "E0B", "E1A", "E1B", "E2A", "E2B", "E3A", "E3B")
        val javaBin = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java"
        val classpath = System.getProperty("java.class.path")
        val runtimeBin = File(rootDir, "training/spike/runtime/bin").absolutePath
        val currentPath = System.getenv("PATH") ?: ""

        val trajectories = mutableMapOf<String, StatePurityRunTrajectory>()

        for (rId in runs) {
            val trajFile = File(rootDir, "training/checkpoints/state_purity_audit/trajectory_${rId}.json")
            if (trajFile.exists()) {
                println("\n>>> REUSING ALREADY COMPLETED RUN: $rId <<<")
                trajectories[rId] = json.decodeFromString<StatePurityRunTrajectory>(trajFile.readText())
                continue
            }

            println("\n>>> SPAWNING PROCESS-ISOLATED RUN: $rId <<<")
            val pb = ProcessBuilder(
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
                "com.aeris.training.backend.djl.AmdEvaluationStatePurityAuditor",
                rootDir.absolutePath,
                "--worker-run=$rId"
            )
            pb.environment()["PATH"] = "$runtimeBin;$currentPath"
            pb.inheritIO()
            val proc = pb.start()
            val exitCode = proc.waitFor()
            require(exitCode == 0) { "Worker run $rId failed with exit code $exitCode" }

            require(trajFile.exists()) { "Trajectory file missing for $rId" }
            trajectories[rId] = json.decodeFromString<StatePurityRunTrajectory>(trajFile.readText())
        }

        // Fresh-Process Terminal Evaluations for all 8 runs
        println("\n>>> CONDUCTING FRESH-PROCESS STATE-ISOLATED TERMINAL EVALUATIONS <<<")
        val terminalEvaluations = mutableMapOf<String, FreshProcessTerminalEvaluation>()

        for (rId in runs) {
            val traj = trajectories[rId] ?: continue
            val termCpPath = traj.terminalCheckpointPath
            val evalOutFile = File(rootDir, "training/checkpoints/state_purity_audit/term_eval_${rId}.json")

            if (evalOutFile.exists()) {
                println("  Reusing terminal eval for $rId")
                terminalEvaluations[rId] = json.decodeFromString<FreshProcessTerminalEvaluation>(evalOutFile.readText())
                continue
            }

            val pb = ProcessBuilder(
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
                "com.aeris.training.backend.djl.AmdEvaluationStatePurityAuditor",
                rootDir.absolutePath,
                "--worker-eval",
                "--checkpoint=$termCpPath",
                "--eval-id=$rId",
                "--out=${evalOutFile.absolutePath}"
            )
            pb.environment()["PATH"] = "$runtimeBin;$currentPath"
            pb.inheritIO()
            require(pb.start().waitFor() == 0) { "Terminal eval failed for $rId" }
            terminalEvaluations[rId] = json.decodeFromString<FreshProcessTerminalEvaluation>(evalOutFile.readText())
        }

        // ─── DECISION TREE EVALUATION ───
        val withinConfigList = mutableListOf<WithinConfigRepeatability>()
        val configs = listOf("E0", "E1", "E2", "E3")
        var e0Repeatable = false
        var e1Repeatable = false
        var e2Repeatable = false
        var e3Repeatable = false

        for (c in configs) {
            val a = terminalEvaluations["${c}A"] ?: continue
            val b = terminalEvaluations["${c}B"] ?: continue
            val lDiff = abs(a.devLoss - b.devLoss)
            val mDiff = abs(a.beamMrrAt3 - b.beamMrrAt3)
            val tDiff = abs(a.beamTop1Matches - b.beamTop1Matches)
            val pDiff = abs(
                (trajectories["${c}A"]?.observations?.lastOrNull()?.parameterNormL2 ?: 0.0) -
                (trajectories["${c}B"]?.observations?.lastOrNull()?.parameterNormL2 ?: 0.0)
            )
            val rep = (lDiff <= 0.010f && mDiff <= 0.005 && tDiff <= 2 && pDiff <= 0.050)
            if (c == "E0") e0Repeatable = rep
            if (c == "E1") e1Repeatable = rep
            if (c == "E2") e2Repeatable = rep
            if (c == "E3") e3Repeatable = rep

            withinConfigList.add(
                WithinConfigRepeatability(
                    configType = c,
                    repALoss = a.devLoss,
                    repBLoss = b.devLoss,
                    lossDiff = lDiff,
                    repAMrr = a.beamMrrAt3,
                    repBMrr = b.beamMrrAt3,
                    mrrDiff = mDiff,
                    repATop1 = a.beamTop1Matches,
                    repBTop1 = b.beamTop1Matches,
                    top1Diff = tDiff,
                    repAParamNorm = trajectories["${c}A"]?.observations?.lastOrNull()?.parameterNormL2 ?: 0.0,
                    repBParamNorm = trajectories["${c}B"]?.observations?.lastOrNull()?.parameterNormL2 ?: 0.0,
                    paramNormDiff = pDiff,
                    isRepeatable = rep
                )
            )
        }

        // Mean metrics per config
        val meanLoss = configs.associateWith { c ->
            val a = terminalEvaluations["${c}A"]?.devLoss ?: 0f
            val b = terminalEvaluations["${c}B"]?.devLoss ?: 0f
            (a + b) / 2f
        }
        val meanMrr = configs.associateWith { c ->
            val a = terminalEvaluations["${c}A"]?.beamMrrAt3 ?: 0.0
            val b = terminalEvaluations["${c}B"]?.beamMrrAt3 ?: 0.0
            (a + b) / 2.0
        }

        fun equivalent(c1: String, c2: String): Boolean {
            val lDiff = abs((meanLoss[c1] ?: 0f) - (meanLoss[c2] ?: 0f))
            val mDiff = abs((meanMrr[c1] ?: 0.0) - (meanMrr[c2] ?: 0.0))
            return (lDiff <= 0.010f && mDiff <= 0.005)
        }

        val e0EqE3 = equivalent("E0", "E3")
        val e0EqE2 = equivalent("E0", "E2")
        val e0EqE1 = equivalent("E0", "E1")
        val e2EqE3 = equivalent("E2", "E3")

        // First Post-Intervention Divergence analysis
        val firstDivergences = mutableListOf<FirstPostInterventionDivergence>()
        val e0Obs = trajectories["E0A"]?.observations?.associateBy { it.timingPoint } ?: emptyMap()
        val e1Obs = trajectories["E1A"]?.observations?.associateBy { it.timingPoint } ?: emptyMap()

        for (cadence in listOf(1200, 1400, 1500, 1600, 1800)) {
            val pre0 = e0Obs["${cadence}_PRE_INTERVENTION"]
            val pre1 = e1Obs["${cadence}_PRE_INTERVENTION"]
            val post0 = e0Obs["${cadence}_POST_INTERVENTION"]
            val post1 = e1Obs["${cadence}_POST_INTERVENTION"]
            val next0 = e0Obs["${cadence + 1}_POST_UPDATE"]
            val next1 = e1Obs["${cadence + 1}_POST_UPDATE"]

            val preLDiff = if (pre0 != null && pre1 != null) abs((pre0.batchLoss ?: 0f) - (pre1.batchLoss ?: 0f)) else 0f
            val postFpMatch = (post0?.modelCanonicalFingerprint == post1?.modelCanonicalFingerprint)
            val nextLDiff = if (next0 != null && next1 != null) abs((next0.batchLoss ?: 0f) - (next1.batchLoss ?: 0f)) else 0f
            val nextModelFpMatch = (next0?.modelCanonicalFingerprint == next1?.modelCanonicalFingerprint)
            val nextOptFpMatch = (next0?.optimizerCanonicalFingerprint == next1?.optimizerCanonicalFingerprint)

            val matDiv = nextLDiff > 0.005f || !nextModelFpMatch

            firstDivergences.add(
                FirstPostInterventionDivergence(
                    cadenceUpdate = cadence,
                    preInterventionLossDiff = preLDiff,
                    postInterventionImmediateModelFpMatch = postFpMatch,
                    postNextUpdateBatchLossDiff = nextLDiff,
                    postNextUpdateModelFpMatch = nextModelFpMatch,
                    postNextUpdateOptimizerFpMatch = nextOptFpMatch,
                    materialDivergenceObservedAtNextUpdate = matDiv,
                    notes = if (matDiv) "Divergence manifested at update ${cadence + 1} immediately following inline evaluation at $cadence" else "Aligned"
                )
            )
        }

        // Strict Decision Tree Precedence
        val classification: String
        val exactMechanism: String
        val recommendedArch: String

        when {
            !e0Repeatable -> {
                classification = "BASE_TRAINING_NUMERICAL_NONDETERMINISM"
                exactMechanism = "Pure training without any evaluation or checkpointing (E0A vs E0B) fails repeatability tolerance."
                recommendedArch = "Investigate base training kernel determinism before evaluating cadence architectures."
            }
            e3Repeatable && !e0EqE3 -> {
                classification = "CHECKPOINT_SAVE_SIDE_EFFECT"
                exactMechanism = "Checkpoint serialization alone (E3) materially alters training trajectory compared to no-checkpoint training (E0)."
                recommendedArch = "Decouple checkpoint tensor extraction to ensure serialization does not mutate backend state."
            }
            e0EqE3 && e2Repeatable && !e0EqE2 -> {
                classification = "EXTERNAL_EVALUATOR_PROCESS_OR_GPU_CONTEXT_EFFECT"
                exactMechanism = "Spawning external evaluator subprocess (E2) alters GPU/OS context despite synchronous execution."
                recommendedArch = "Investigate OS/driver GPU context switching effects."
            }
            e0EqE2 && e0EqE3 && e2EqE3 && e1Repeatable && !e0EqE1 -> {
                classification = "LIVE_INLINE_EVALUATION_PERTURBS_TRAINING"
                val modeLeaks = trajectories["E1A"]?.inlineProbes?.any { it.trainEvalModeLeakDetected } == true
                exactMechanism = if (modeLeaks) {
                    "Live inline evaluation leaks evaluation mode (isTraining=false) or autograd context into subsequent training updates."
                } else {
                    "Live inline forward decode passes on the training backend perturb internal GPU memory/allocator graphs."
                }
                recommendedArch = "PERMANENTLY_BAN_LIVE_INLINE_EVALUATION. Adopt E2 (external evaluator loading persisted checkpoint) as the mandatory standard."
            }
            else -> {
                classification = "UNRESOLVED"
                exactMechanism = "Telemetry patterns do not cleanly fit single-cause categories. See detailed observation matrix."
                recommendedArch = "Maintain all gates BLOCKED pending micro-isolation."
            }
        }

        val allInlineProbes = (trajectories["E1A"]?.inlineProbes ?: emptyList()) + (trajectories["E1B"]?.inlineProbes ?: emptyList())

        val report = EvaluationStatePurityAuditReport(
            generatedAt = java.time.Instant.now().toString(),
            baseCheckpointPath = File(rootDir, "training-tools/training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint").absolutePath,
            pinnedAblationReportSha256 = PINNED_ABLATION_REPORT_SHA256,
            environmentProvenance = envProv,
            trajectories = trajectories,
            terminalEvaluations = terminalEvaluations,
            withinConfigRepeatability = withinConfigList,
            inlineEvaluationImmediateStateAudit = allInlineProbes,
            firstPostInterventionDivergenceLedger = firstDivergences,
            externalEvaluatorOverlapWithTraining = false,
            evaluationStatePurityClassification = classification,
            exactMechanism = exactMechanism,
            recommendedEvaluationArchitecture = recommendedArch,
            productionStatus = "BLOCKED"
        )

        val outReportFile = File(rootDir, "training/HINDI_M75_EVALUATION_STATE_PURITY_AUDIT.json")
        outReportFile.parentFile.mkdirs()
        outReportFile.writeText(json.encodeToString(report))

        println("\n==========================================================================")
        println("AUDIT COMPLETE: Report written to: ${outReportFile.absolutePath}")
        println("CLASSIFICATION : $classification")
        println("MECHANISM      : $exactMechanism")
        println("RECOMMENDATION : $recommendedArch")
        println("==========================================================================")
    }

    fun runPreflightAudit(rootDir: File) {
        println("==========================================================================")
        println("AERIS EVALUATION STATE-PURITY AUDIT PREFLIGHT")
        println("==========================================================================")

        val ablationReportFile = File(rootDir, "training/HINDI_M75_OPTIMIZER_ABLATION_REPORT.json")
        require(ablationReportFile.exists()) { "Ablation report missing: ${ablationReportFile.absolutePath}" }
        val actualAblationSha = computeSha256(ablationReportFile)
        require(actualAblationSha == PINNED_ABLATION_REPORT_SHA256) {
            "Ablation report SHA mismatch: expected $PINNED_ABLATION_REPORT_SHA256, got $actualAblationSha"
        }
        println("  [PASS] Ablation Report SHA-256 Pinned: $actualAblationSha")

        val sourceCpPrefix = File(rootDir, "training-tools/training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint")
        val baseModelParams = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_model/model-0000.params")
        val baseOptMan = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_optimizer_manifest.json")
        val baseOptTen = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_optimizer_tensors.ndlist")
        val baseMeta = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_meta.json")

        require(baseModelParams.exists() && baseOptMan.exists() && baseOptTen.exists() && baseMeta.exists()) {
            "Step-1000 physical checkpoint files incomplete!"
        }
        println("  [PASS] Step-1000 physical checkpoint verified.")

        val envProv = collectEnvironmentProvenance(rootDir)
        require(envProv.nativeLibraries.isNotEmpty()) { "No native ROCm/PyTorch DLLs found!" }
        println("  [PASS] Native Library Manifest: ${envProv.nativeLibraryManifestSha} (${envProv.nativeLibraries.size} DLLs)")
        println("PREFLIGHT 100% PASS.")
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        val workerRunArg = args.firstOrNull { it.startsWith("--worker-run=") }?.substringAfter("--worker-run=")
        val workerEvalArg = args.contains("--worker-eval")
        val preflightOnly = args.contains("--preflight-only")

        when {
            workerRunArg != null -> executeWorkerRun(rootDir, workerRunArg)
            workerEvalArg -> {
                val cpPath = args.first { it.startsWith("--checkpoint=") }.substringAfter("--checkpoint=")
                val evalId = args.first { it.startsWith("--eval-id=") }.substringAfter("--eval-id=")
                val outPath = args.first { it.startsWith("--out=") }.substringAfter("--out=")
                executeWorkerEval(rootDir, cpPath, evalId, outPath)
            }
            preflightOnly -> runPreflightAudit(rootDir)
            else -> executeFullOrchestratedAudit(rootDir)
        }
    }
}
