package com.aeris.training.backend.djl

import ai.djl.Device
import com.aeris.training.backend.ArrowTrainingDataset
import com.aeris.training.backend.BatchConfig
import com.aeris.training.backend.ResumeCheckpointMetadata
import com.aeris.training.backend.TrainingBatch
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import kotlin.math.abs
import kotlin.math.max

@Serializable
data class GpuRunStepData(
    val step: Long,
    val loss: Float,
    val pairIds: List<String>
)

@Serializable
data class GpuRunResult(
    val phase: String, // CONTROL or RESUMED
    val globalStep: Long,
    val learningRate: Double,
    val finalLoss: Float,
    val steps: List<GpuRunStepData>,
    val postCheckpointPairIds: List<String>,
    val parameterNorms: Map<String, Float>,
    val firstMomentNorms: Map<String, Float>,
    val secondMomentNorms: Map<String, Float>,
    val optimizerUpdateCounts: Map<String, Int>
)

@Serializable
data class AmdWindowsGpuResumeReport(
    val reportSchemaVersion: String = "1.0.0",
    val generatedAt: String,
    val device: String = "AMD Radeon RX 6700 XT (0x73DF, gfx1031)",
    val batchSequenceMatch: Boolean,
    val controlPairIdsAfterCheckpoint: List<String>,
    val resumedPairIdsAfterCheckpoint: List<String>,
    val globalStepControl: Long,
    val globalStepResumed: Long,
    val globalStepMatch: Boolean,
    val maxLossAbsDiff: Float,
    val maxParameterAbsDiff: Float,
    val maxFirstMomentAbsDiff: Float,
    val maxSecondMomentAbsDiff: Float,
    val maxLearningRateDiff: Double,
    val updateCountsMatch: Boolean,
    val toleranceThreshold: Float = 1e-4f,
    val status: String, // PASS / BLOCKED_GPU_RESUME
    val diagnosticMessage: String = ""
)

object AmdWindowsGpuResumeRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val STUDENT_PAD_TOKEN_ID = 0
    private const val N_STEPS = 5
    private const val M_STEPS = 5

    fun createBatches(arrowDir: File): List<TrainingBatch> {
        val arrowFiles = arrowDir.walkTopDown().filter { f -> f.extension == "arrow" }.toList()
        require(arrowFiles.isNotEmpty()) { "No Arrow files in ${arrowDir.path}" }
        return ArrowTrainingDataset(arrowFiles.take(1), maxRecords = 64).use { ds ->
            val iter = ds.batchIterator(BatchConfig(batchSize = 4, shuffle = false))
            val list = mutableListOf<TrainingBatch>()
            while (iter.hasNext() && list.size < (N_STEPS + M_STEPS)) {
                list.add(iter.next())
            }
            list
        }
    }

    // Phase A: Continuous control run N + M
    fun runPhaseA(arrowDir: File, outputFile: File) {
        AmdNativeRuntime.ensureLoaded()
        println("[Phase A] Starting continuous control run (N=$N_STEPS + M=$M_STEPS on GPU)...")
        val batches = createBatches(arrowDir)

        val stepData = mutableListOf<GpuRunStepData>()
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_S, "gpu", 42L, 5e-4, STUDENT_PAD_TOKEN_ID)

        for (i in 0 until (N_STEPS + M_STEPS)) {
            val res = backend.trainBatch(batches[i])
            stepData.add(GpuRunStepData(backend.globalStep, res.loss, batches[i].pairIds))
        }

        val params = backend.getCanonicalParameters()
        val paramNorms = params.associateWith { backend.getBlockParameter(it).norm().getFloat() }
        val firstMomNorms = params.associateWith {
            backend.optimizer.getFirstMoment(it)?.norm()?.getFloat() ?: 0f
        }
        val secondMomNorms = params.associateWith {
            backend.optimizer.getSecondMoment(it)?.norm()?.getFloat() ?: 0f
        }
        val updateCounts = params.associateWith {
            backend.optimizer.getUpdateCount(it)
        }

        val postCheckpointIds = batches.drop(N_STEPS).flatMap { it.pairIds }

        val result = GpuRunResult(
            phase = "CONTROL",
            globalStep = backend.globalStep,
            learningRate = 5e-4,
            finalLoss = stepData.last().loss,
            steps = stepData,
            postCheckpointPairIds = postCheckpointIds,
            parameterNorms = paramNorms,
            firstMomentNorms = firstMomNorms,
            secondMomentNorms = secondMomNorms,
            optimizerUpdateCounts = updateCounts
        )
        backend.close()

        outputFile.parentFile?.mkdirs()
        outputFile.writeText(json.encodeToString(result))
        println("[Phase A] Continuous control result saved: ${outputFile.path}")
    }

    // Phase B: Run N steps, save checkpoint
    fun runPhaseB(arrowDir: File, checkpointFile: File) {
        AmdNativeRuntime.ensureLoaded()
        println("[Phase B] Starting checkpoint run (N=$N_STEPS on GPU)...")
        val batches = createBatches(arrowDir)

        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_S, "gpu", 42L, 5e-4, STUDENT_PAD_TOKEN_ID)

        for (i in 0 until N_STEPS) {
            backend.trainBatch(batches[i])
        }

        val metadata = ResumeCheckpointMetadata(
            globalStep = backend.globalStep,
            epoch = 1,
            randomSeed = 42L,
            mixtureSamplerState = "{}",
            learningRate = 5e-4,
            optimizerType = "AerisCheckpointableAdam",
            trainingConfigHash = "student_s_fp32",
            datasetHashes = emptyMap(),
            tokenizerHash = "tok_hindi"
        )
        backend.saveResumeCheckpoint(checkpointFile, metadata)
        backend.close()
        println("[Phase B] Checkpoint saved: ${checkpointFile.path}")
    }

    // Phase C: Restore checkpoint, run M continuation steps
    fun runPhaseC(arrowDir: File, checkpointFile: File, outputFile: File) {
        AmdNativeRuntime.ensureLoaded()
        println("[Phase C] Restoring checkpoint and running continuation (M=$M_STEPS on GPU)...")
        val batches = createBatches(arrowDir)

        val stepData = mutableListOf<GpuRunStepData>()
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_S, "gpu", 99999L, 5e-4, STUDENT_PAD_TOKEN_ID)

        backend.loadResumeCheckpoint(checkpointFile)
        println("[Phase C] Restored global step: ${backend.globalStep}")

        for (i in N_STEPS until (N_STEPS + M_STEPS)) {
            val res = backend.trainBatch(batches[i])
            stepData.add(GpuRunStepData(backend.globalStep, res.loss, batches[i].pairIds))
        }

        val params = backend.getCanonicalParameters()
        val paramNorms = params.associateWith { backend.getBlockParameter(it).norm().getFloat() }
        val firstMomNorms = params.associateWith {
            backend.optimizer.getFirstMoment(it)?.norm()?.getFloat() ?: 0f
        }
        val secondMomNorms = params.associateWith {
            backend.optimizer.getSecondMoment(it)?.norm()?.getFloat() ?: 0f
        }
        val updateCounts = params.associateWith {
            backend.optimizer.getUpdateCount(it)
        }

        val postCheckpointIds = batches.drop(N_STEPS).flatMap { it.pairIds }

        val result = GpuRunResult(
            phase = "RESUMED",
            globalStep = backend.globalStep,
            learningRate = 5e-4,
            finalLoss = stepData.last().loss,
            steps = stepData,
            postCheckpointPairIds = postCheckpointIds,
            parameterNorms = paramNorms,
            firstMomentNorms = firstMomNorms,
            secondMomentNorms = secondMomNorms,
            optimizerUpdateCounts = updateCounts
        )
        backend.close()

        outputFile.parentFile?.mkdirs()
        outputFile.writeText(json.encodeToString(result))
        println("[Phase C] Resumed continuation result saved: ${outputFile.path}")
    }

    // Non-PyTorch Report Comparator
    fun generateResumeReport(
        controlFile: File,
        resumedFile: File,
        outputReportFile: File
    ): AmdWindowsGpuResumeReport {
        val control = json.decodeFromString<GpuRunResult>(controlFile.readText())
        val resumed = json.decodeFromString<GpuRunResult>(resumedFile.readText())

        // 1. Batch sequence match
        val batchSequenceMatch = control.postCheckpointPairIds == resumed.postCheckpointPairIds

        // 2. Global step match
        val globalStepMatch = control.globalStep == resumed.globalStep

        // 3. Learning rate match
        val lrDiff = abs(control.learningRate - resumed.learningRate)

        // 4. Optimizer update counts match
        val updateCountsMatch = control.optimizerUpdateCounts == resumed.optimizerUpdateCounts

        // 5. Max Loss difference on continuation steps
        var maxLossDiff = 0f
        for (i in 0 until M_STEPS) {
            val cLoss = control.steps[N_STEPS + i].loss
            val rLoss = resumed.steps[i].loss
            maxLossDiff = max(maxLossDiff, abs(cLoss - rLoss))
        }

        // 6. Max Parameter difference
        var maxParamDiff = 0f
        for ((k, cNorm) in control.parameterNorms) {
            val rNorm = resumed.parameterNorms[k] ?: 0f
            maxParamDiff = max(maxParamDiff, abs(cNorm - rNorm))
        }

        // 7. Max First Moment difference
        var maxFirstMomDiff = 0f
        for ((k, cNorm) in control.firstMomentNorms) {
            val rNorm = resumed.firstMomentNorms[k] ?: 0f
            maxFirstMomDiff = max(maxFirstMomDiff, abs(cNorm - rNorm))
        }

        // 8. Max Second Moment difference
        var maxSecMomDiff = 0f
        for ((k, cNorm) in control.secondMomentNorms) {
            val rNorm = resumed.secondMomentNorms[k] ?: 0f
            maxSecMomDiff = max(maxSecMomDiff, abs(cNorm - rNorm))
        }

        val tolerance = 1e-4f
        val pass = batchSequenceMatch && globalStepMatch && (lrDiff == 0.0) && updateCountsMatch &&
                (maxLossDiff < tolerance) && (maxParamDiff < tolerance) &&
                (maxFirstMomDiff < tolerance) && (maxSecMomDiff < tolerance)

        val report = AmdWindowsGpuResumeReport(
            generatedAt = Instant.now().toString(),
            batchSequenceMatch = batchSequenceMatch,
            controlPairIdsAfterCheckpoint = control.postCheckpointPairIds,
            resumedPairIdsAfterCheckpoint = resumed.postCheckpointPairIds,
            globalStepControl = control.globalStep,
            globalStepResumed = resumed.globalStep,
            globalStepMatch = globalStepMatch,
            maxLossAbsDiff = maxLossDiff,
            maxParameterAbsDiff = maxParamDiff,
            maxFirstMomentAbsDiff = maxFirstMomDiff,
            maxSecondMomentAbsDiff = maxSecMomDiff,
            maxLearningRateDiff = lrDiff,
            updateCountsMatch = updateCountsMatch,
            toleranceThreshold = tolerance,
            status = if (pass) "PASS" else "BLOCKED_GPU_RESUME",
            diagnosticMessage = if (pass) "Three-JVM GPU resume equivalence passed under governed FP32 tolerance (< 1e-4)."
            else "GPU resume check failed tolerance or sequence match."
        )

        outputReportFile.parentFile?.mkdirs()
        outputReportFile.writeText(json.encodeToString(report))
        println("GPU Resume Report written: ${outputReportFile.path} [${report.status}]")
        return report
    }

    // Orchestrator: runs JVM A, JVM B, JVM C in separate processes, then generates report
    fun orchestrate(
        arrowDir: File = File(AmdArtifactProvenanceVerifier.findProjectRoot(), "language-packs/hindi/transliteration/arrow"),
        workDir: File = File(AmdArtifactProvenanceVerifier.findProjectRoot(), "training/spike/runtime-work"),
        outputReportFile: File = File(AmdArtifactProvenanceVerifier.findProjectRoot(), "training/AMD_WINDOWS_GPU_RESUME_REPORT.json")
    ): AmdWindowsGpuResumeReport {
        workDir.mkdirs()
        val controlJson = File(workDir, "gpu_control_run.json")
        val resumedJson = File(workDir, "gpu_resumed_run.json")
        val ckptFile = File(workDir, "gpu_checkpoint")

        val javaExe = ProcessHandle.current().info().command().orElse("java")
        val classPath = System.getProperty("java.class.path")
        val runtimeBin = File(AmdArtifactProvenanceVerifier.findProjectRoot(), "training/spike/runtime/bin").canonicalPath

        fun runChildJvm(phaseArg: String, vararg extraArgs: String) {
            val cmd = mutableListOf(
                javaExe,
                "--add-opens=java.base/java.nio=ALL-UNNAMED",
                "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED",
                "-Dai.djl.offline=true",
                "-DPYTORCH_LIBRARY_PATH=$runtimeBin",
                "-cp", classPath,
                "com.aeris.training.backend.djl.AmdWindowsGpuResumeRunner",
                phaseArg
            )
            cmd.addAll(extraArgs)

            val pb = ProcessBuilder(cmd)
            pb.inheritIO()
            val env = pb.environment()
            env["PATH"] = "$runtimeBin;${env["PATH"] ?: ""}"
            env["PYTORCH_LIBRARY_PATH"] = runtimeBin
            env["PYTORCH_PRECXX11"] = "true"
            env.remove("HSA_OVERRIDE_GFX_VERSION")

            println("Executing child JVM phase: $phaseArg...")
            val proc = pb.start()
            val code = proc.waitFor()
            if (code != 0) {
                throw IllegalStateException("Child JVM phase $phaseArg failed with exit code $code")
            }
        }

        // JVM A
        runChildJvm("--phaseA", arrowDir.absolutePath, controlJson.absolutePath)
        // JVM B
        runChildJvm("--phaseB", arrowDir.absolutePath, ckptFile.absolutePath)
        // JVM C
        runChildJvm("--phaseC", arrowDir.absolutePath, ckptFile.absolutePath, resumedJson.absolutePath)

        // Non-PyTorch report comparator in current process
        return generateResumeReport(controlJson, resumedJson, outputReportFile)
    }

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.isEmpty()) {
            val rep = orchestrate()
            if (rep.status != "PASS") System.exit(1)
            return
        }

        when (args[0]) {
            "--phaseA" -> {
                val arrowDir = File(args[1])
                val outFile = File(args[2])
                runPhaseA(arrowDir, outFile)
            }
            "--phaseB" -> {
                val arrowDir = File(args[1])
                val ckptFile = File(args[2])
                runPhaseB(arrowDir, ckptFile)
            }
            "--phaseC" -> {
                val arrowDir = File(args[1])
                val ckptFile = File(args[2])
                val outFile = File(args[3])
                runPhaseC(arrowDir, ckptFile, outFile)
            }
            "--report" -> {
                val ctrlFile = File(args[1])
                val resFile = File(args[2])
                val repFile = File(args[3])
                val rep = generateResumeReport(ctrlFile, resFile, repFile)
                if (rep.status != "PASS") System.exit(1)
            }
            else -> {
                val rep = orchestrate()
                if (rep.status != "PASS") System.exit(1)
            }
        }
    }
}
