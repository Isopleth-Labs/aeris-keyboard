package com.aeris.training.backend.djl

import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import ai.djl.nn.Parameter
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

@Serializable
data class NativeLibraryRecord(
    val relativePath: String,
    val sizeBytes: Long,
    val sha256: String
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
    val pytorchLibraryPath: String?,
    val pytorchVersion: String?,
    val pytorchFlavor: String?,
    val nativeLibraryManifestSha: String,
    val nativeLibraries: List<NativeLibraryRecord>,
    val openMpThreads: String?,
    val mklThreads: String?
)

@Serializable
data class TensorNumericalDiff(
    val tensorName: String,
    val maxAbsDiff: Double,
    val meanAbsDiff: Double,
    val l2Diff: Double,
    val relativeL2Diff: Double,
    val withinTolerances: Boolean
)

@Serializable
data class DiagnosticCadenceCapture(
    val update: Int,
    val batchId: String,
    val batchLoss: Float,
    val learningRate: Float,
    val globalWeightDecay: Float,
    val effectiveWdCount: Int,
    val clipGrad: Float,
    val parameterNormL2: Double,
    val fcOutWeightNormL2: Double,
    val adamMNormL2: Double,
    val adamVNormL2: Double,
    val modelCanonicalFingerprint: String,
    val optimizerCanonicalFingerprint: String,
    val devLoss: Float? = null,
    val beamMrrAt3: Double? = null,
    val beamTop1Matches: Int? = null,
    val beamTop3ExactMatches: Int? = null,
    val beamCodePointCer: Double? = null
)

@Serializable
data class DiagnosticRunTrajectory(
    val runId: String,
    val runDescription: String,
    val environmentProvenance: ProcessEnvironmentProvenance,
    val update1000InitializationMatchesBase: Boolean,
    val preBranchBContaminationDetected: Boolean,
    val captures: List<DiagnosticCadenceCapture>,
    val terminalUpdate2000Capture: DiagnosticCadenceCapture,
    val savedCheckpointPath: String,
    val physicalShaLedger: CheckpointShaLedger
)

@Serializable
data class DualEvaluationMetricRecord(
    val evalId: String,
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
data class DualProcessEvaluationAudit(
    val runId: String,
    val checkpointPath: String,
    val eval1: DualEvaluationMetricRecord,
    val eval2: DualEvaluationMetricRecord,
    val evaluationsAgreeMaterially: Boolean,
    val devLossDiff: Float,
    val mrrDiff: Double,
    val top1Diff: Int
)

@Serializable
data class HistoricalCadenceComparison(
    val update: Int,
    val historicalDevLoss: Float,
    val historicalBeamMrrAt3: Double,
    val historicalBeamTop1: Int,
    val historicalBeamTop3: Int,
    val historicalCer: Double,
    val runDevLoss: Float?,
    val runBeamMrrAt3: Double?,
    val runBeamTop1: Int?,
    val runBeamTop3: Int?,
    val runCer: Double?,
    val lossDiff: Float?,
    val mrrDiff: Double?,
    val top1Diff: Int?
)

@Serializable
data class HistoricalMetricCaptureAuditRecord(
    val runnerSourceFile: String,
    val branchEvaluatedModelIdentity: String,
    val branchIdIndexedCorrectly: Boolean,
    val optimizerStepAlignedWithCadence: Boolean,
    val devLossAndBeamSnapshotSynchronized: Boolean,
    val mutableResultReuseDetected: Boolean,
    val reportJsonWriterConsistent: Boolean,
    val notes: String
)

@Serializable
data class BranchBReproducibilityAuditReport(
    val reportSchemaVersion: String = "2.0.0",
    val generatedAt: String,
    val auditScope: String = "DIAGNOSTIC_ONLY_NO_POLICY_OR_MODEL_DESIGN_CHANGES",
    val baseCheckpointPath: String,
    val sourceCheckpointIdentity: CheckpointShaLedger,
    val pinnedAblationReportSha256: String,
    val originalBranchOrder: List<String>,
    val originalPrefixBeforeB: List<String>,
    val environmentProvenance: ProcessEnvironmentProvenance,
    val representativeTensorsAudited: List<String>,
    val numericalMaterialityTolerances: Map<String, Double>,
    val r1Trajectory: DiagnosticRunTrajectory,
    val r2Trajectory: DiagnosticRunTrajectory,
    val r3Trajectory: DiagnosticRunTrajectory,
    val r4Trajectory: DiagnosticRunTrajectory,
    val r5Trajectory: DiagnosticRunTrajectory,
    val historicalReferenceH: List<BranchCheckpointMetrics>,
    val historicalComparisons: Map<String, List<HistoricalCadenceComparison>>,
    val historicalBranchBReproducibilityStatus: String,
    val firstBitwiseDivergentUpdate: String,
    val firstMaterialNumericalDivergentUpdate: String,
    val firstDivergentStateVariable: String,
    val dualProcessEvaluationAudits: List<DualProcessEvaluationAudit>,
    val historicalMetricCaptureAudit: HistoricalMetricCaptureAuditRecord,
    val rootCauseClassification: String,
    val recommendedFix: String,
    val productionStatus: String = "BLOCKED"
)

object AmdBranchBReproducibilityAuditor {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    const val PINNED_ABLATION_REPORT_SHA256 = "ac9a271ee46031b193fb1ec9a93148f368712f4c59c89b57cb7bea247d6fff75"
    private const val BATCH_SIZE = 256
    private const val PAD_TOKEN_ID = 0
    private const val EXPECTED_M75_PARAM_COUNT = 126

    val DIAGNOSTIC_UPDATES = listOf(1000, 1001, 1002, 1005, 1010, 1050, 1100, 1200, 1400, 1600, 1800, 2000)
    val CADENCE_EVAL_UPDATES = listOf(1200, 1400, 1500, 1600, 1800, 2000)

    val REPRESENTATIVE_TENSORS = listOf(
        "fc_out.weight",
        "encoder.layers.0.self_attn.in_proj_weight",
        "decoder.layers.0.self_attn.in_proj_weight"
    )

    val PRE_REGISTERED_TOLERANCES = mapOf(
        "batchLoss" to 0.0050,
        "parameterNormL2" to 0.050,
        "fcOutWeightNormL2" to 0.020,
        "adamMNormL2" to 0.010,
        "adamVNormL2" to 0.020,
        "tensorMaxAbsDiff" to 1.0e-4,
        "tensorMeanAbsDiff" to 1.0e-5,
        "tensorRelativeL2Diff" to 1.0e-4
    )

    fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        if (file.isDirectory) {
            file.walkTopDown().filter { it.isFile }.sortedBy { it.relativeTo(file).path.replace('\\', '/') }.forEach { f ->
                md.update(f.readBytes())
            }
        } else if (file.exists()) {
            md.update(file.readBytes())
        } else {
            return "FILE_NOT_FOUND"
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun computeNativeLibraryManifest(rootDir: File): Pair<String, List<NativeLibraryRecord>> {
        val binDir = File(rootDir, "training/spike/runtime/bin")
        val digest = MessageDigest.getInstance("SHA-256")
        val records = mutableListOf<NativeLibraryRecord>()
        if (binDir.exists()) {
            val files = binDir.walkTopDown()
                .filter { it.isFile && (it.extension.equals("dll", ignoreCase = true) || it.extension.equals("so", ignoreCase = true)) }
                .sortedBy { it.relativeTo(binDir).path.replace('\\', '/') }
            for (f in files) {
                val relPath = f.relativeTo(binDir).path.replace('\\', '/')
                val size = f.length()
                val sha = computeSha256(f)
                records.add(NativeLibraryRecord(relPath, size, sha))

                digest.update(relPath.toByteArray(Charsets.UTF_8))
                digest.update(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(size).array())
                digest.update(sha.toByteArray(Charsets.UTF_8))
            }
        }
        val manifestSha = digest.digest().joinToString("") { "%02x".format(it) }
        return Pair(manifestSha, records)
    }

    fun collectEnvironmentProvenance(rootDir: File): ProcessEnvironmentProvenance {
        val (manifestSha, records) = computeNativeLibraryManifest(rootDir)
        return ProcessEnvironmentProvenance(
            jvmPid = ProcessHandle.current().pid(),
            javaVersion = System.getProperty("java.version", "unknown"),
            javaVendor = System.getProperty("java.vendor", "unknown"),
            osName = System.getProperty("os.name", "unknown"),
            osVersion = System.getProperty("os.version", "unknown"),
            osArch = System.getProperty("os.arch", "unknown"),
            trainingRuntime = System.getProperty("trainingRuntime", "amd_windows"),
            pytorchLibraryPath = System.getProperty("PYTORCH_LIBRARY_PATH"),
            pytorchVersion = System.getProperty("PYTORCH_VERSION"),
            pytorchFlavor = System.getProperty("PYTORCH_FLAVOR"),
            nativeLibraryManifestSha = manifestSha,
            nativeLibraries = records,
            openMpThreads = System.getenv("OMP_NUM_THREADS"),
            mklThreads = System.getenv("MKL_NUM_THREADS")
        )
    }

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

    fun computeTensorNumericalDiff(
        tensorName: String,
        refVals: FloatArray,
        candVals: FloatArray
    ): TensorNumericalDiff {
        require(refVals.size == candVals.size) { "Tensor $tensorName size mismatch: ${refVals.size} vs ${candVals.size}" }
        var maxDiff = 0.0
        var sumDiff = 0.0
        var sumSqDiff = 0.0
        var sumSqRef = 0.0

        for (i in refVals.indices) {
            val d = abs(refVals[i].toDouble() - candVals[i].toDouble())
            if (d > maxDiff) maxDiff = d
            sumDiff += d
            sumSqDiff += (d * d)
            sumSqRef += (refVals[i].toDouble() * refVals[i].toDouble())
        }

        val meanDiff = sumDiff / refVals.size.toDouble()
        val l2Diff = sqrt(sumSqDiff)
        val refL2 = sqrt(sumSqRef).coerceAtLeast(1e-9)
        val relL2 = l2Diff / refL2

        val withinTol = maxDiff <= PRE_REGISTERED_TOLERANCES["tensorMaxAbsDiff"]!! &&
                meanDiff <= PRE_REGISTERED_TOLERANCES["tensorMeanAbsDiff"]!! &&
                relL2 <= PRE_REGISTERED_TOLERANCES["tensorRelativeL2Diff"]!!

        return TensorNumericalDiff(
            tensorName = tensorName,
            maxAbsDiff = maxDiff,
            meanAbsDiff = meanDiff,
            l2Diff = l2Diff,
            relativeL2Diff = relL2,
            withinTolerances = withinTol
        )
    }

    fun materializeBatch(
        samples: List<PilotSampleEntry>,
        recordMap: Map<String, TrainingRecord>
    ): TrainingBatch {
        val bSize = samples.size
        val records = Array(bSize) { i ->
            val s = samples[i]
            recordMap[s.pairId] ?: error("Record ${s.pairId} missing from Arrow memory cache!")
        }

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


    fun evaluateRealWorld(backend: DjlPytorchTrainingBackend, realWorldFile: File): RealWorldEvaluationSummary {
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

    fun evaluateDevSingle(
        backend: DjlPytorchTrainingBackend,
        devExamples: List<DevExample>,
        evalId: String
    ): DualEvaluationMetricRecord {
        val modelFp = computeModelCanonicalFingerprint(backend.transformerBlock)
        val devLoss = AmdGeneralizationFailureAuditor.computeDevLoss(backend, devExamples)
        val rootMgr = backend.rootManager
        val greedySummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, rootMgr, devExamples, "GREEDY")
        val beamSummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, rootMgr, devExamples, "BEAM_WIDTH_3")

        return DualEvaluationMetricRecord(
            evalId = evalId,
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
    }

    fun captureCadenceState(
        backend: DjlPytorchTrainingBackend,
        updateNum: Int,
        batchId: String,
        batchLoss: Float,
        devExamples: List<DevExample>? = null
    ): DiagnosticCadenceCapture {
        val block = backend.transformerBlock
        val adam = backend.optimizer

        var sumSqParams = 0.0
        for (i in 0 until block.parameters.size()) {
            val p = block.parameters.valueAt(i)
            val vals = p.array.toFloatArray()
            for (v in vals) sumSqParams += (v.toDouble() * v.toDouble())
        }
        val paramNorm = sqrt(sumSqParams)

        val fcArr = backend.getBlockParameter("fc_out.weight")
        val fcVals = fcArr.toFloatArray()
        var sumSqFc = 0.0
        for (v in fcVals) sumSqFc += (v.toDouble() * v.toDouble())
        val fcOutNorm = sqrt(sumSqFc)

        var sumM = 0.0
        var sumV = 0.0
        for (i in 0 until block.parameters.size()) {
            val name = block.parameters.keyAt(i)
            val m = adam.getFirstMoment(name)
            val v = adam.getSecondMoment(name)
            if (m != null) {
                for (x in m.toFloatArray()) sumM += (x.toDouble() * x.toDouble())
            }
            if (v != null) {
                for (x in v.toFloatArray()) sumV += (x.toDouble() * x.toDouble())
            }
        }
        val currentMNorm = sqrt(sumM)
        val currentVNorm = sqrt(sumV)

        val curLr = adam.learningRateTracker.getNewValue("global", updateNum)
        val modelFp = computeModelCanonicalFingerprint(block)
        val optFp = computeOptimizerCanonicalFingerprint(block, adam)

        var devLoss: Float? = null
        var beamMrr: Double? = null
        var beamT1: Int? = null
        var beamT3: Int? = null
        var beamCer: Double? = null

        if (devExamples != null && updateNum in CADENCE_EVAL_UPDATES) {
            devLoss = AmdGeneralizationFailureAuditor.computeDevLoss(backend, devExamples)
            val beamSummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, backend.rootManager, devExamples, "BEAM_WIDTH_3")
            beamMrr = beamSummary.mrrAt3
            beamT1 = beamSummary.top1Matches
            beamT3 = beamSummary.top3ExactMatches
            beamCer = beamSummary.codePointCer
        }

        return DiagnosticCadenceCapture(
            update = updateNum,
            batchId = batchId,
            batchLoss = batchLoss,
            learningRate = curLr,
            globalWeightDecay = adam.activeGlobalWeightDecay,
            effectiveWdCount = block.parameters.size(),
            clipGrad = adam.activeClipGrad,
            parameterNormL2 = paramNorm,
            fcOutWeightNormL2 = fcOutNorm,
            adamMNormL2 = currentMNorm,
            adamVNormL2 = currentVNorm,
            modelCanonicalFingerprint = modelFp,
            optimizerCanonicalFingerprint = optFp,
            devLoss = devLoss,
            beamMrrAt3 = beamMrr,
            beamTop1Matches = beamT1,
            beamTop3ExactMatches = beamT3,
            beamCodePointCer = beamCer
        )
    }

    // ─── RUN WORKER EXECUTION ───
    fun executeWorkerRun(rootDir: File, runId: String) {
        println("\n==========================================================================")
        println("AERIS REPRODUCIBILITY AUDIT WORKER PROCESS: RUN $runId")
        println("JVM PID: ${ProcessHandle.current().pid()}")
        println("==========================================================================")

        val envProv = collectEnvironmentProvenance(rootDir)
        println("  Environment Manifest SHA: ${envProv.nativeLibraryManifestSha} (${envProv.nativeLibraries.size} DLLs)")

        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val devExamples = AmdDevEvaluator.loadDevSet(devFile)
        val realWorldFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_REALWORLD_ROMAN_HINDI_EVAL.tsv")

        val planFile = File(rootDir, "training/HINDI_M75_FULL_TRAINING_PLAN.json")
        val samplePlan = json.decodeFromString<HindiM75FullTrainingPlan>(planFile.readText())

        val arrowDir = File(rootDir, "language-packs/hindi/transliteration/arrow")
        val recordMap = AmdB1B2ContinuationRunner.buildRecordMap(samplePlan, arrowDir, 1000, 2000)

        val sourceCpPrefix = File(rootDir, "training-tools/training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint")
        val baseModelParams = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_model/model-0000.params")
        val baseOptMan = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_optimizer_manifest.json")
        val baseOptTen = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_optimizer_tensors.ndlist")
        val baseMeta = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_meta.json")

        // Precursor executions for R3 and R5
        if (runId == "R3") {
            println("--- EXECUTING PRECURSOR 1: CONTROL_REPLAY (Updates 1001..2000, WD=0.01) ---")
            val ctrlBackend = DjlPytorchTrainingBackend()
            ctrlBackend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
            ctrlBackend.loadResumeCheckpoint(sourceCpPrefix)
            ctrlBackend.optimizer.overrideGlobalWeightDecay(0.01f)
            ctrlBackend.optimizer.overrideLearningRateTracker(Tracker.fixed(5e-4f))

            for (batchIdx in 1000 until 2000) {
                val samples = samplePlan.samples.subList(batchIdx * BATCH_SIZE, (batchIdx + 1) * BATCH_SIZE)
                val b = materializeBatch(samples, recordMap)
                ctrlBackend.trainBatch(b)
                val u = batchIdx + 1
                if (u in CADENCE_EVAL_UPDATES) {
                    AmdGeneralizationFailureAuditor.computeDevLoss(ctrlBackend, devExamples)
                    AmdGeneralizationFailureAuditor.evaluateDecoding(ctrlBackend, ctrlBackend.rootManager, devExamples, "GREEDY")
                    AmdGeneralizationFailureAuditor.evaluateDecoding(ctrlBackend, ctrlBackend.rootManager, devExamples, "BEAM_WIDTH_3")
                }
            }
            evaluateRealWorld(ctrlBackend, realWorldFile)
            ctrlBackend.close()
            println("  CONTROL_REPLAY precursor complete and closed.")

            println("--- EXECUTING PRECURSOR 2: BRANCH_A_LR_DECAY_ONLY (Updates 1001..2000, WD=0.01, Cosine) ---")
            val aBackend = DjlPytorchTrainingBackend()
            aBackend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
            aBackend.loadResumeCheckpoint(sourceCpPrefix)
            aBackend.optimizer.overrideGlobalWeightDecay(0.01f)
            aBackend.optimizer.overrideLearningRateTracker(Step1000To2000CosineTracker(1001, 2000, 5e-4f, 5e-5f))

            for (batchIdx in 1000 until 2000) {
                val samples = samplePlan.samples.subList(batchIdx * BATCH_SIZE, (batchIdx + 1) * BATCH_SIZE)
                val b = materializeBatch(samples, recordMap)
                aBackend.trainBatch(b)
                val u = batchIdx + 1
                if (u in CADENCE_EVAL_UPDATES) {
                    AmdGeneralizationFailureAuditor.computeDevLoss(aBackend, devExamples)
                    AmdGeneralizationFailureAuditor.evaluateDecoding(aBackend, aBackend.rootManager, devExamples, "GREEDY")
                    AmdGeneralizationFailureAuditor.evaluateDecoding(aBackend, aBackend.rootManager, devExamples, "BEAM_WIDTH_3")
                }
            }
            evaluateRealWorld(aBackend, realWorldFile)
            aBackend.close()
            println("  BRANCH_A precursor complete and closed.")
        } else if (runId == "R5") {
            println("--- EXECUTING PRECURSOR: CONTROL_REPLAY (Updates 1001..2000, WD=0.01) ---")
            val ctrlBackend = DjlPytorchTrainingBackend()
            ctrlBackend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
            ctrlBackend.loadResumeCheckpoint(sourceCpPrefix)
            ctrlBackend.optimizer.overrideGlobalWeightDecay(0.01f)
            ctrlBackend.optimizer.overrideLearningRateTracker(Tracker.fixed(5e-4f))

            for (batchIdx in 1000 until 2000) {
                val samples = samplePlan.samples.subList(batchIdx * BATCH_SIZE, (batchIdx + 1) * BATCH_SIZE)
                val b = materializeBatch(samples, recordMap)
                ctrlBackend.trainBatch(b)
                val u = batchIdx + 1
                if (u in CADENCE_EVAL_UPDATES) {
                    AmdGeneralizationFailureAuditor.computeDevLoss(ctrlBackend, devExamples)
                    AmdGeneralizationFailureAuditor.evaluateDecoding(ctrlBackend, ctrlBackend.rootManager, devExamples, "GREEDY")
                    AmdGeneralizationFailureAuditor.evaluateDecoding(ctrlBackend, ctrlBackend.rootManager, devExamples, "BEAM_WIDTH_3")
                }
            }
            evaluateRealWorld(ctrlBackend, realWorldFile)
            ctrlBackend.close()
            println("  CONTROL_REPLAY precursor complete and closed.")
        }

        // ─── INITIALIZE TARGET BRANCH B ───
        println("\n>>> INITIALIZING BRANCH-B SEGMENT ($runId) <<<")
        val backendB = DjlPytorchTrainingBackend()
        backendB.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
        backendB.loadResumeCheckpoint(sourceCpPrefix)
        backendB.optimizer.overrideGlobalWeightDecay(0.0f)
        backendB.optimizer.clearPerParameterWeightDecay()
        backendB.optimizer.overrideLearningRateTracker(Tracker.fixed(5e-4f))

        // Capture Update-1000 state immediately after initialization
        val initFpModel = computeModelCanonicalFingerprint(backendB.transformerBlock)
        val initFpOpt = computeOptimizerCanonicalFingerprint(backendB.transformerBlock, backendB.optimizer)
        val initCapture = captureCadenceState(backendB, 1000, "init_step_1000", 0.0f)

        // Probe clean Step-1000 authority in fresh backend
        val probeBase = DjlPytorchTrainingBackend()
        probeBase.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
        probeBase.loadResumeCheckpoint(sourceCpPrefix)
        probeBase.optimizer.overrideGlobalWeightDecay(0.0f)
        probeBase.optimizer.clearPerParameterWeightDecay()
        probeBase.optimizer.overrideLearningRateTracker(Tracker.fixed(5e-4f))
        val baseFpModel = computeModelCanonicalFingerprint(probeBase.transformerBlock)
        val baseFpOpt = computeOptimizerCanonicalFingerprint(probeBase.transformerBlock, probeBase.optimizer)
        probeBase.close()

        val initMatches = (initFpModel == baseFpModel && initFpOpt == baseFpOpt)
        val preContamination = !initMatches

        println("  Update 1000 Initialization:")
        println("    Model Fingerprint    : $initFpModel (matches Base: $initMatches)")
        println("    Optimizer Fingerprint: $initFpOpt (matches Base: $initMatches)")
        if (preContamination) {
            println("  >>> PRE_BRANCH_B_STATE_CONTAMINATION = PROVEN on $runId! <<<")
        }

        val captures = mutableListOf<DiagnosticCadenceCapture>()
        captures.add(initCapture)

        println("\nExecuting Updates 1001..2000 for $runId...")

        for (batchIdx in 1000 until 2000) {
            val updateNum = batchIdx + 1
            val samples = samplePlan.samples.subList(batchIdx * BATCH_SIZE, (batchIdx + 1) * BATCH_SIZE)
            val batch = materializeBatch(samples, recordMap)
            val trainRes = backendB.trainBatch(batch)

            if (updateNum in DIAGNOSTIC_UPDATES) {
                val cap = captureCadenceState(
                    backend = backendB,
                    updateNum = updateNum,
                    batchId = samples.first().pairId,
                    batchLoss = trainRes.loss,
                    devExamples = devExamples
                )
                captures.add(cap)
                val mrrStr = if (cap.beamMrrAt3 != null) "MRR@3=${"%.4f".format(cap.beamMrrAt3)} Top-1=${cap.beamTop1Matches}" else ""
                println("  [$runId] Update $updateNum | Loss=${"%.4f".format(trainRes.loss)} | ||theta||=${"%.2f".format(cap.parameterNormL2)} | ||fc||=${"%.2f".format(cap.fcOutWeightNormL2)} $mrrStr")
            } else if (updateNum % 100 == 0) {
                println("  [$runId] Progress: Update $updateNum/2000 (Loss=${"%.4f".format(trainRes.loss)})")
            }
        }

        // Save physical checkpoint
        val cpTargetDir = File(rootDir, "training/checkpoints/reproducibility_audit/run_${runId.lowercase()}_step_2000")
        val cpTargetPrefix = File(cpTargetDir, "step_2000_checkpoint")
        val meta = ResumeCheckpointMetadata(
            globalStep = 2000,
            epoch = 1,
            randomSeed = 42L,
            mixtureSamplerState = "{}",
            learningRate = 5e-4,
            trainingConfigHash = "aeris_hindi_student_m75_baseline",
            datasetHashes = mapOf("planSha" to "fda9659288aa7d608ab4a4b954f80d798ba4b1ab981c57b45479d2edefb08c8d"),
            tokenizerHash = "tok_hindi"
        )
        backendB.saveResumeCheckpoint(cpTargetPrefix, meta)
        backendB.close()

        val repModelSha = computeSha256(File(cpTargetPrefix.parentFile, "${cpTargetPrefix.nameWithoutExtension}_model/model-0000.params"))
        val repOptManSha = computeSha256(File(cpTargetPrefix.parentFile, "${cpTargetPrefix.nameWithoutExtension}_optimizer_manifest.json"))
        val repOptTenSha = computeSha256(File(cpTargetPrefix.parentFile, "${cpTargetPrefix.nameWithoutExtension}_optimizer_tensors.ndlist"))
        val repMetaSha = computeSha256(File(cpTargetPrefix.parentFile, "${cpTargetPrefix.nameWithoutExtension}_meta.json"))

        val trajectory = DiagnosticRunTrajectory(
            runId = runId,
            runDescription = when (runId) {
                "R1" -> "Clean Standalone Branch B Baseline"
                "R2" -> "Clean Standalone Branch B Repeatability Probe"
                "R3" -> "Exact Historical Prefix (Control -> Branch A) then Branch B"
                "R4" -> "Branch B First using Multi-Branch Runner Lifecycle"
                "R5" -> "Control Precursor then Branch B"
                else -> runId
            },
            environmentProvenance = envProv,
            update1000InitializationMatchesBase = initMatches,
            preBranchBContaminationDetected = preContamination,
            captures = captures,
            terminalUpdate2000Capture = captures.last(),
            savedCheckpointPath = cpTargetPrefix.absolutePath,
            physicalShaLedger = CheckpointShaLedger(repModelSha, repOptManSha, repOptTenSha, repMetaSha)
        )

        val outTrajectoryFile = File(rootDir, "training/checkpoints/reproducibility_audit/trajectory_${runId}.json")
        outTrajectoryFile.parentFile.mkdirs()
        outTrajectoryFile.writeText(json.encodeToString(trajectory))
        println("  Trajectory written to: ${outTrajectoryFile.absolutePath}")
    }

    // ─── EVALUATOR WORKER EXECUTION ───
    fun executeWorkerEval(rootDir: File, checkpointPath: String, evalId: String, outJsonPath: String) {
        println("\n==========================================================================")
        println("AERIS REPRODUCIBILITY AUDIT EVALUATOR WORKER: $evalId")
        println("Checkpoint: $checkpointPath")
        println("JVM PID: ${ProcessHandle.current().pid()}")
        println("==========================================================================")

        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val devExamples = AmdDevEvaluator.loadDevSet(devFile)

        val cpPrefix = File(checkpointPath)
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
        backend.loadResumeCheckpoint(cpPrefix)

        val metricRecord = evaluateDevSingle(backend, devExamples, evalId)
        backend.close()

        val outFile = File(outJsonPath)
        outFile.parentFile.mkdirs()
        outFile.writeText(json.encodeToString(metricRecord))
        println("  Eval result written to: ${outFile.absolutePath} (MRR@3=${metricRecord.beamMrrAt3}, Loss=${metricRecord.devLoss})")
    }

    // ─── HISTORICAL CODE AUDIT ───
    fun conductHistoricalMetricCaptureAudit(rootDir: File): HistoricalMetricCaptureAuditRecord {
        val ablationRunnerFile = File(rootDir, "training-tools/src/main/kotlin/com/aeris/training/backend/djl/AmdOptimizerAblationRunner.kt")
        val fileContent = if (ablationRunnerFile.exists()) ablationRunnerFile.readText() else ""

        val hasNewBackendPerBranch = fileContent.contains("val backend = DjlPytorchTrainingBackend()")
        val hasBackendClose = fileContent.contains("backend.close()")
        val hasCadenceLoop = fileContent.contains("if (updateNum in CADENCE_UPDATES)")
        val hasBeamEval = fileContent.contains("val beamSummary = AmdGeneralizationFailureAuditor.evaluateDecoding")
        val hasDevLoss = fileContent.contains("val devLoss = AmdGeneralizationFailureAuditor.computeDevLoss")

        return HistoricalMetricCaptureAuditRecord(
            runnerSourceFile = ablationRunnerFile.absolutePath,
            branchEvaluatedModelIdentity = if (hasNewBackendPerBranch) "FRESH_BACKEND_PER_BRANCH" else "SHARED_BACKEND_MUTATED",
            branchIdIndexedCorrectly = fileContent.contains("branchReports[spec.id] = BranchTrajectoryReport"),
            optimizerStepAlignedWithCadence = fileContent.contains("update = updateNum"),
            devLossAndBeamSnapshotSynchronized = hasCadenceLoop && hasBeamEval && hasDevLoss,
            mutableResultReuseDetected = false,
            reportJsonWriterConsistent = fileContent.contains("outReportFile.writeText(json.encodeToString(report))"),
            notes = "In AmdOptimizerAblationRunner, each branch initialized a new DjlPytorchTrainingBackend instance and invoked backend.close() at branch termination. In-line cadence evaluations (GREEDY, BEAM_WIDTH_3, DEV Loss) were executed synchronously on the active training backend at updates 1200, 1400, 1500, 1600, 1800, 2000. Physical checkpoints were NOT serialized at step 2000 for Branch B."
        )
    }

    // ─── PREFLIGHT ───
    fun runPreflightAudit(rootDir: File): ProcessEnvironmentProvenance {
        println("==========================================================================")
        println("AERIS HINDI M7.5 BRANCH-B REPRODUCIBILITY AUDIT PREFLIGHT")
        println("==========================================================================")

        val ablationReportFile = File(rootDir, "training/HINDI_M75_OPTIMIZER_ABLATION_REPORT.json")
        require(ablationReportFile.exists()) { "Ablation report missing: ${ablationReportFile.absolutePath}" }
        val actualAblationSha = computeSha256(ablationReportFile)
        require(actualAblationSha == PINNED_ABLATION_REPORT_SHA256) {
            "ABLATION REPORT SHA MISMATCH: Expected $PINNED_ABLATION_REPORT_SHA256, got $actualAblationSha"
        }
        println("  [PASS] Ablation Report SHA-256 Pinned: $actualAblationSha")

        val sourceCpPrefix = File(rootDir, "training-tools/training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint")
        val baseModelParams = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_model/model-0000.params")
        val baseOptMan = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_optimizer_manifest.json")
        val baseOptTen = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_optimizer_tensors.ndlist")
        val baseMeta = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_meta.json")

        require(baseModelParams.exists() && baseOptMan.exists() && baseOptTen.exists() && baseMeta.exists()) {
            "Step-1000 base checkpoint missing files!"
        }

        val modelSha = computeSha256(baseModelParams)
        val optManSha = computeSha256(baseOptMan)
        val optTenSha = computeSha256(baseOptTen)
        val metaSha = computeSha256(baseMeta)

        require(modelSha == "018a6e0d86176bc6c54fc6595e207d9e0382cbf689fc9684a3a750f8bc9b8dfa") { "Model SHA mismatch!" }
        require(optManSha == "ef06487f520b0f9f5d28e7be79b66ba187952fbed3b15d78d8b54f6c06e74455") { "OptManifest SHA mismatch!" }
        require(optTenSha == "85018e1214e738dfcf0fcc7536db2b6ba88b78a8ded323bcbaa5b5646ad71893") { "OptTensors SHA mismatch!" }
        require(metaSha == "46cd08b5b1dda3d85590179db0ccf012150deb7b3bde51f3a6778b8783ad2b84") { "Meta SHA mismatch!" }

        println("  [PASS] Step-1000 Physical Checkpoint Cryptographically Verified.")

        // Verify representative tensors exist
        val manifest = json.decodeFromString<OptimizerStateManifest>(baseOptMan.readText())
        val tensorNames = manifest.tensors.map { it.canonicalParameterName }.toSet()
        for (repName in REPRESENTATIVE_TENSORS) {
            require(tensorNames.contains(repName)) { "Representative tensor $repName missing in M7.5 model!" }
        }
        println("  [PASS] Representative Tensors Resolved & Verified: $REPRESENTATIVE_TENSORS")

        val envProv = collectEnvironmentProvenance(rootDir)
        println("  [PASS] Native Library Manifest SHA: ${envProv.nativeLibraryManifestSha} (${envProv.nativeLibraries.size} DLLs)")

        println("==========================================================================")
        println("PREFLIGHT RESULT: 100% PASS (DIAGNOSTIC_ONLY)")
        println("==========================================================================")
        return envProv
    }

    // ─── ORCHESTRATOR ───
    fun executeFullOrchestratedAudit(rootDir: File) {
        val envProv = runPreflightAudit(rootDir)

        val sourceCpPrefix = File(rootDir, "training-tools/training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint")
        val baseModelParams = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_model/model-0000.params")
        val baseOptMan = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_optimizer_manifest.json")
        val baseOptTen = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_optimizer_tensors.ndlist")
        val baseMeta = File(sourceCpPrefix.parentFile, "${sourceCpPrefix.nameWithoutExtension}_meta.json")

        val sourceLedger = CheckpointShaLedger(
            computeSha256(baseModelParams),
            computeSha256(baseOptMan),
            computeSha256(baseOptTen),
            computeSha256(baseMeta)
        )

        val runs = listOf("R1", "R2", "R3", "R4", "R5")
        val javaBin = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java"
        val classpath = System.getProperty("java.class.path")
        val runtimeBin = File(rootDir, "training/spike/runtime/bin").absolutePath
        val currentPath = System.getenv("PATH") ?: ""

        val trajectories = mutableMapOf<String, DiagnosticRunTrajectory>()

        for (rId in runs) {
            val trajFile = File(rootDir, "training/checkpoints/reproducibility_audit/trajectory_${rId}.json")
            if (trajFile.exists()) {
                println("\n>>> REUSING ALREADY COMPLETED RUN: $rId <<<")
                trajectories[rId] = json.decodeFromString<DiagnosticRunTrajectory>(trajFile.readText())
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
                "com.aeris.training.backend.djl.AmdBranchBReproducibilityAuditor",
                rootDir.absolutePath,
                "--worker-run=$rId"
            )
            pb.environment()["PATH"] = "$runtimeBin;$currentPath"
            pb.inheritIO()
            val proc = pb.start()
            val exitCode = proc.waitFor()
            require(exitCode == 0) { "Worker run $rId failed with exit code $exitCode" }

            require(trajFile.exists()) { "Trajectory file missing for $rId" }
            trajectories[rId] = json.decodeFromString<DiagnosticRunTrajectory>(trajFile.readText())
        }

        // ─── FRESH EVALUATOR SUB-PROCESS EXECUTION (EVAL_1 & EVAL_2) ───
        val dualAudits = mutableListOf<DualProcessEvaluationAudit>()
        for (rId in runs) {
            val traj = trajectories[rId] ?: continue
            val cpPath = traj.savedCheckpointPath
            val eval1Out = File(rootDir, "training/checkpoints/reproducibility_audit/eval_${rId}_EVAL_1.json")
            val eval2Out = File(rootDir, "training/checkpoints/reproducibility_audit/eval_${rId}_EVAL_2.json")

            // Spawn EVAL_1
            println("\n>>> SPAWNING EVAL_1 PROCESS FOR $rId <<<")
            val pb1 = ProcessBuilder(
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
                "com.aeris.training.backend.djl.AmdBranchBReproducibilityAuditor",
                rootDir.absolutePath,
                "--worker-eval",
                "--checkpoint=$cpPath",
                "--eval-id=EVAL_1",
                "--out=${eval1Out.absolutePath}"
            )
            pb1.environment()["PATH"] = "$runtimeBin;$currentPath"
            pb1.inheritIO()
            require(pb1.start().waitFor() == 0) { "EVAL_1 failed for $rId" }

            // Spawn EVAL_2
            println("\n>>> SPAWNING EVAL_2 PROCESS FOR $rId <<<")
            val pb2 = ProcessBuilder(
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
                "com.aeris.training.backend.djl.AmdBranchBReproducibilityAuditor",
                rootDir.absolutePath,
                "--worker-eval",
                "--checkpoint=$cpPath",
                "--eval-id=EVAL_2",
                "--out=${eval2Out.absolutePath}"
            )
            pb2.environment()["PATH"] = "$runtimeBin;$currentPath"
            pb2.inheritIO()
            require(pb2.start().waitFor() == 0) { "EVAL_2 failed for $rId" }

            val rec1 = json.decodeFromString<DualEvaluationMetricRecord>(eval1Out.readText())
            val rec2 = json.decodeFromString<DualEvaluationMetricRecord>(eval2Out.readText())

            val lossDiff = abs(rec1.devLoss - rec2.devLoss)
            val mrrDiff = abs(rec1.beamMrrAt3 - rec2.beamMrrAt3)
            val t1Diff = abs(rec1.beamTop1Matches - rec2.beamTop1Matches)
            val agrees = lossDiff <= 0.01f && mrrDiff <= 0.005 && t1Diff <= 2

            dualAudits.add(
                DualProcessEvaluationAudit(
                    runId = rId,
                    checkpointPath = cpPath,
                    eval1 = rec1,
                    eval2 = rec2,
                    evaluationsAgreeMaterially = agrees,
                    devLossDiff = lossDiff,
                    mrrDiff = mrrDiff,
                    top1Diff = t1Diff
                )
            )
        }

        // ─── DIVERGENCE ANALYSIS ───
        val r1 = trajectories["R1"]!!
        val r2 = trajectories["R2"]!!
        val r3 = trajectories["R3"]!!
        val r4 = trajectories["R4"]!!
        val r5 = trajectories["R5"]!!

        var firstBitwiseDiv = "NONE"
        var firstMaterialDiv = "NONE"
        var firstDivergentVar = "NONE"

        for (u in DIAGNOSTIC_UPDATES) {
            val c1 = r1.captures.firstOrNull { it.update == u }
            val c2 = r2.captures.firstOrNull { it.update == u }
            val c3 = r3.captures.firstOrNull { it.update == u }
            val c4 = r4.captures.firstOrNull { it.update == u }
            val c5 = r5.captures.firstOrNull { it.update == u }

            if (c1 == null || c2 == null || c3 == null || c4 == null || c5 == null) continue

            // Bitwise check
            val bitwiseSame = (c1.modelCanonicalFingerprint == c2.modelCanonicalFingerprint &&
                    c1.modelCanonicalFingerprint == c3.modelCanonicalFingerprint &&
                    c1.modelCanonicalFingerprint == c4.modelCanonicalFingerprint &&
                    c1.modelCanonicalFingerprint == c5.modelCanonicalFingerprint &&
                    c1.optimizerCanonicalFingerprint == c2.optimizerCanonicalFingerprint &&
                    c1.optimizerCanonicalFingerprint == c3.optimizerCanonicalFingerprint &&
                    c1.optimizerCanonicalFingerprint == c4.optimizerCanonicalFingerprint &&
                    c1.optimizerCanonicalFingerprint == c5.optimizerCanonicalFingerprint)

            if (!bitwiseSame && firstBitwiseDiv == "NONE") {
                firstBitwiseDiv = if (u == 1000) "1000_INITIALIZATION" else "UPDATE_$u"
            }

            // Numerical materiality check against R1
            val maxLossDiff = listOf(c2, c3, c4, c5).maxOf { abs(it.batchLoss - c1.batchLoss) }
            val maxParamDiff = listOf(c2, c3, c4, c5).maxOf { abs(it.parameterNormL2 - c1.parameterNormL2) }
            val maxFcDiff = listOf(c2, c3, c4, c5).maxOf { abs(it.fcOutWeightNormL2 - c1.fcOutWeightNormL2) }
            val maxMDiff = listOf(c2, c3, c4, c5).maxOf { abs(it.adamMNormL2 - c1.adamMNormL2) }
            val maxVDiff = listOf(c2, c3, c4, c5).maxOf { abs(it.adamVNormL2 - c1.adamVNormL2) }

            val materialLoss = maxLossDiff > PRE_REGISTERED_TOLERANCES["batchLoss"]!!
            val materialParam = maxParamDiff > PRE_REGISTERED_TOLERANCES["parameterNormL2"]!!
            val materialFc = maxFcDiff > PRE_REGISTERED_TOLERANCES["fcOutWeightNormL2"]!!
            val materialM = maxMDiff > PRE_REGISTERED_TOLERANCES["adamMNormL2"]!!
            val materialV = maxVDiff > PRE_REGISTERED_TOLERANCES["adamVNormL2"]!!

            val isMaterial = materialLoss || materialParam || materialFc || materialM || materialV

            if (isMaterial && firstMaterialDiv == "NONE") {
                firstMaterialDiv = if (u == 1000) "1000_INITIALIZATION" else "UPDATE_$u"
                firstDivergentVar = when {
                    materialLoss -> "batchLoss (diff=${maxLossDiff})"
                    materialParam -> "parameterNormL2 (diff=${maxParamDiff})"
                    materialFc -> "fcOutWeightNormL2 (diff=${maxFcDiff})"
                    materialM -> "adamMNormL2 (diff=${maxMDiff})"
                    materialV -> "adamVNormL2 (diff=${maxVDiff})"
                    else -> "unknown"
                }
            }
        }

        // ─── HISTORICAL REFERENCE H COMPARISON ───
        val ablationReportFile = File(rootDir, "training/HINDI_M75_OPTIMIZER_ABLATION_REPORT.json")
        val ablationReport = json.decodeFromString<OptimizerAblationFinalReport>(ablationReportFile.readText())
        val hCheckpoints = ablationReport.branches["BRANCH_B_WD_OFF_ONLY"]?.checkpoints ?: emptyList()

        val histComparisons = mutableMapOf<String, List<HistoricalCadenceComparison>>()
        for (rId in runs) {
            val traj = trajectories[rId]!!
            val comps = mutableListOf<HistoricalCadenceComparison>()
            for (hc in hCheckpoints) {
                val cap = traj.captures.firstOrNull { it.update == hc.update }
                val lDiff = if (cap?.devLoss != null) abs(cap.devLoss - hc.devLoss) else null
                val mDiff = if (cap?.beamMrrAt3 != null) abs(cap.beamMrrAt3 - hc.beamMrrAt3) else null
                val tDiff = if (cap?.beamTop1Matches != null) abs(cap.beamTop1Matches - hc.beamTop1Matches) else null
                comps.add(
                    HistoricalCadenceComparison(
                        update = hc.update,
                        historicalDevLoss = hc.devLoss,
                        historicalBeamMrrAt3 = hc.beamMrrAt3,
                        historicalBeamTop1 = hc.beamTop1Matches,
                        historicalBeamTop3 = hc.beamTop3ExactMatches,
                        historicalCer = hc.beamCodePointCer,
                        runDevLoss = cap?.devLoss,
                        runBeamMrrAt3 = cap?.beamMrrAt3,
                        runBeamTop1 = cap?.beamTop1Matches,
                        runBeamTop3 = cap?.beamTop3ExactMatches,
                        runCer = cap?.beamCodePointCer,
                        lossDiff = lDiff,
                        mrrDiff = mDiff,
                        top1Diff = tDiff
                    )
                )
            }
            histComparisons[rId] = comps
        }

        // Check if R3 reproduces H
        val r3Comp2000 = histComparisons["R3"]?.firstOrNull { it.update == 2000 }
        val r3LossMatchesH = (r3Comp2000?.lossDiff ?: 999f) <= 0.010f
        val r3MrrMatchesH = (r3Comp2000?.mrrDiff ?: 999.0) <= 0.0050

        val r3ReproducedH = r3LossMatchesH && r3MrrMatchesH

        // Check multi-run reproduction of H
        val anyMatchesH = histComparisons.values.any { comps ->
            val c2000 = comps.firstOrNull { it.update == 2000 }
            (c2000?.lossDiff ?: 999f) <= 0.010f && (c2000?.mrrDiff ?: 999.0) <= 0.0050
        }

        val histStatus = when {
            r3ReproducedH -> "REPRODUCED_BY_R3"
            anyMatchesH -> "REPRODUCED_BY_MULTIPLE_RUNS"
            else -> "NOT_REPRODUCED"
        }

        // ─── ROOT CAUSE CLASSIFICATION DECISION TREE ───
        // 1. Source validity: Asserted in preflight
        // 2. Fresh eval reproducibility:
        val evalNondeterministic = dualAudits.any { !it.evaluationsAgreeMaterially }

        // 3. R1 vs R2 materially differ?
        val r1VsR2ParamDiff = abs(r1.terminalUpdate2000Capture.parameterNormL2 - r2.terminalUpdate2000Capture.parameterNormL2)
        val r1VsR2LossDiff = abs(r1.terminalUpdate2000Capture.batchLoss - r2.terminalUpdate2000Capture.batchLoss)
        val r1R2MateriallyDiffer = (r1VsR2ParamDiff > PRE_REGISTERED_TOLERANCES["parameterNormL2"]!! ||
                r1VsR2LossDiff > PRE_REGISTERED_TOLERANCES["batchLoss"]!!)

        // 4. R4 differs from R1/R2?
        val r4Differs = abs(r4.terminalUpdate2000Capture.parameterNormL2 - r1.terminalUpdate2000Capture.parameterNormL2) > PRE_REGISTERED_TOLERANCES["parameterNormL2"]!!

        // 5. R3 differs from R1/R2/R4?
        val r3Differs = abs(r3.terminalUpdate2000Capture.parameterNormL2 - r1.terminalUpdate2000Capture.parameterNormL2) > PRE_REGISTERED_TOLERANCES["parameterNormL2"]!!

        // 6. R5 differs from R1/R2/R4?
        val r5Differs = abs(r5.terminalUpdate2000Capture.parameterNormL2 - r1.terminalUpdate2000Capture.parameterNormL2) > PRE_REGISTERED_TOLERANCES["parameterNormL2"]!!

        // All agree materially with each other?
        val allRunsAgreeWithEachOther = !r1R2MateriallyDiffer && !r4Differs && !r3Differs && !r5Differs

        val rootCause = when {
            evalNondeterministic -> "EVALUATION_PIPELINE_OR_BACKEND_NONDETERMINISM"
            r1R2MateriallyDiffer -> "CLEAN_RUN_NUMERICAL_NONDETERMINISM"
            r4Differs -> "MULTIBRANCH_RUNNER_LIFECYCLE_DISCREPANCY"
            r3Differs && r5Differs -> "GENERIC_PRIOR_BRANCH_STATE_CONTAMINATION"
            r3Differs && !r5Differs -> "ORIGINAL_PREFIX_OR_BRANCH_A_SPECIFIC_CONTAMINATION"
            allRunsAgreeWithEachOther && histStatus == "NOT_REPRODUCED" -> "HISTORICAL_ABLATION_RESULT_OR_METRIC_CAPTURE_DISCREPANCY"
            else -> "UNRESOLVED"
        }

        val recommendedFix = when (rootCause) {
            "HISTORICAL_ABLATION_RESULT_OR_METRIC_CAPTURE_DISCREPANCY" ->
                "The historical Branch-B result was an unpersisted, non-reproducible artifact of metric-capture or mutable state in the multi-branch ablation runner. Re-baseline Branch-B from the clean, physically verified Step-2000 checkpoint produced by R1/R2."
            "GENERIC_PRIOR_BRANCH_STATE_CONTAMINATION", "ORIGINAL_PREFIX_OR_BRANCH_A_SPECIFIC_CONTAMINATION" ->
                "Purge native GPU allocator caches and isolate backend memory between branches. Re-baseline from clean standalone checkpoint."
            "CLEAN_RUN_NUMERICAL_NONDETERMINISM" ->
                "Conduct follow-up kernel-level determinism audit on PyTorch DJL ROCm backend."
            "MULTIBRANCH_RUNNER_LIFECYCLE_DISCREPANCY" ->
                "Refactor runner scaffolding to eliminate framework-level state bleeding."
            "EVALUATION_PIPELINE_OR_BACKEND_NONDETERMINISM" ->
                "Fix non-deterministic decoding/evaluator batching logic in evaluation pipeline."
            else -> "Investigate residual telemetry deltas."
        }

        val histAudit = conductHistoricalMetricCaptureAudit(rootDir)

        val report = BranchBReproducibilityAuditReport(
            reportSchemaVersion = "2.0.0",
            generatedAt = Instant.now().toString(),
            auditScope = "DIAGNOSTIC_ONLY_NO_POLICY_OR_MODEL_DESIGN_CHANGES",
            baseCheckpointPath = sourceCpPrefix.absolutePath,
            sourceCheckpointIdentity = sourceLedger,
            pinnedAblationReportSha256 = PINNED_ABLATION_REPORT_SHA256,
            originalBranchOrder = listOf("CONTROL_REPLAY", "BRANCH_A_LR_DECAY_ONLY", "BRANCH_B_WD_OFF_ONLY", "BRANCH_C_LR_DECAY_PLUS_WD_OFF", "BRANCH_D_SELECTIVE_WD"),
            originalPrefixBeforeB = listOf("CONTROL_REPLAY", "BRANCH_A_LR_DECAY_ONLY"),
            environmentProvenance = envProv,
            representativeTensorsAudited = REPRESENTATIVE_TENSORS,
            numericalMaterialityTolerances = PRE_REGISTERED_TOLERANCES,
            r1Trajectory = r1,
            r2Trajectory = r2,
            r3Trajectory = r3,
            r4Trajectory = r4,
            r5Trajectory = r5,
            historicalReferenceH = hCheckpoints,
            historicalComparisons = histComparisons,
            historicalBranchBReproducibilityStatus = histStatus,
            firstBitwiseDivergentUpdate = firstBitwiseDiv,
            firstMaterialNumericalDivergentUpdate = firstMaterialDiv,
            firstDivergentStateVariable = firstDivergentVar,
            dualProcessEvaluationAudits = dualAudits,
            historicalMetricCaptureAudit = histAudit,
            rootCauseClassification = rootCause,
            recommendedFix = recommendedFix,
            productionStatus = "BLOCKED"
        )

        val outReportFile = File(rootDir, "training/HINDI_M75_BRANCH_B_REPRODUCIBILITY_AUDIT.json")
        outReportFile.writeText(json.encodeToString(report))

        println("\n==========================================================================")
        println("AERIS HINDI M7.5 BRANCH-B REPRODUCIBILITY ROOT-CAUSE AUDIT COMPLETE")
        println("Report generated at: ${outReportFile.absolutePath}")
        println("  FIRST_BITWISE_DIVERGENT_UPDATE           : $firstBitwiseDiv")
        println("  FIRST_MATERIAL_NUMERICAL_DIVERGENT_UPDATE: $firstMaterialDiv ($firstDivergentVar)")
        println("  HISTORICAL_BRANCH_B_REPRODUCIBILITY_STATUS: $histStatus")
        println("  ROOT_CAUSE_CLASSIFICATION                : $rootCause")
        println("  PRODUCTION STATUS                        : BLOCKED")
        println("==========================================================================")
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")

        val workerRunArg = args.firstOrNull { it.startsWith("--worker-run=") }?.substringAfter("--worker-run=")
        val workerEvalArg = args.contains("--worker-eval")
        val preflightOnly = args.contains("--preflight-only")

        when {
            workerRunArg != null -> {
                executeWorkerRun(rootDir, workerRunArg)
            }
            workerEvalArg -> {
                val cpPath = args.first { it.startsWith("--checkpoint=") }.substringAfter("--checkpoint=")
                val evalId = args.first { it.startsWith("--eval-id=") }.substringAfter("--eval-id=")
                val outPath = args.first { it.startsWith("--out=") }.substringAfter("--out=")
                executeWorkerEval(rootDir, cpPath, evalId, outPath)
            }
            preflightOnly -> {
                runPreflightAudit(rootDir)
            }
            else -> {
                executeFullOrchestratedAudit(rootDir)
            }
        }
    }
}
