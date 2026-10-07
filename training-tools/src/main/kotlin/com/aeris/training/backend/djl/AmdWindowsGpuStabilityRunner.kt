package com.aeris.training.backend.djl

import ai.djl.Device
import com.aeris.training.backend.ArrowTrainingDataset
import com.aeris.training.backend.BatchConfig
import com.aeris.training.backend.TrainingBatch
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant

@Serializable
data class StabilityStageRecord(
    val stageSteps: Int,
    val avgLatencyMs: Double,
    val tokensPerSec: Double,
    val initialHostMemoryMb: Long,
    val finalHostMemoryMb: Long,
    val finalLoss: Float,
    val noNan: Boolean,
    val noInf: Boolean,
    val status: String // PASS / FAIL
)

@Serializable
data class StudentStabilityRecord(
    val modelName: String,
    val stage100: StabilityStageRecord,
    val stage500: StabilityStageRecord,
    val stage1000: StabilityStageRecord,
    val status: String // PASS / FAIL
)

@Serializable
data class AmdWindowsGpuStabilityReport(
    val reportSchemaVersion: String = "1.0.0",
    val generatedAt: String,
    val device: String = "AMD Radeon RX 6700 XT (0x73DF, gfx1031)",
    val studentS: StudentStabilityRecord,
    val studentM: StudentStabilityRecord,
    val status: String, // PASS / BLOCKED_GPU_STABILITY
    val diagnosticMessage: String = ""
)

object AmdWindowsGpuStabilityRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val STUDENT_PAD_TOKEN_ID = 0

    private fun getHostMemoryMb(): Long {
        val runtime = Runtime.getRuntime()
        return (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
    }

    private fun runStage(
        backend: DjlPytorchTrainingBackend,
        batches: List<TrainingBatch>,
        stepCount: Int
    ): StabilityStageRecord {
        val initMem = getHostMemoryMb()
        var totalTokens = 0L
        var finalLoss = 0f
        var noNan = true
        var noInf = true

        val t0 = System.currentTimeMillis()

        for (i in 0 until stepCount) {
            val batch = batches[i % batches.size]
            val res = backend.trainBatch(batch)
            finalLoss = res.loss // Synchronized host readback forces GPU completion
            if (finalLoss.isNaN()) noNan = false
            if (finalLoss.isInfinite()) noInf = false
            totalTokens += batch.batchSize * 32L
        }

        val totalTimeMs = System.currentTimeMillis() - t0
        val avgLatency = totalTimeMs.toDouble() / stepCount
        val tokensPerSec = (totalTokens.toDouble() / totalTimeMs) * 1000.0
        val finalMem = getHostMemoryMb()

        val pass = noNan && noInf && (finalLoss < 10.0f)

        return StabilityStageRecord(
            stageSteps = stepCount,
            avgLatencyMs = avgLatency,
            tokensPerSec = tokensPerSec,
            initialHostMemoryMb = initMem,
            finalHostMemoryMb = finalMem,
            finalLoss = finalLoss,
            noNan = noNan,
            noInf = noInf,
            status = if (pass) "PASS" else "FAIL"
        )
    }

    private fun runStudentStability(
        config: TransformerConfig,
        arrowDir: File
    ): StudentStabilityRecord {
        val arrowFiles = arrowDir.walkTopDown().filter { f -> f.extension == "arrow" }.toList()
        require(arrowFiles.isNotEmpty()) { "No Arrow files found in ${arrowDir.path}" }

        val batches = ArrowTrainingDataset(arrowFiles.take(1), maxRecords = 64).use { ds ->
            val iter = ds.batchIterator(BatchConfig(batchSize = 16, shuffle = false))
            val list = mutableListOf<TrainingBatch>()
            while (iter.hasNext() && list.size < 16) {
                list.add(iter.next())
            }
            list
        }

        val backend = DjlPytorchTrainingBackend()
        backend.initialize(config, "gpu", 42L, 5e-4, STUDENT_PAD_TOKEN_ID)

        println("\nStarting ${config.name} Stage 100...")
        val stage100 = runStage(backend, batches, 100)
        println("${config.name} Stage 100: ${stage100.status} (loss: ${stage100.finalLoss}, avgLat: ${stage100.avgLatencyMs}ms)")

        val stage500 = if (stage100.status == "PASS") {
            println("Starting ${config.name} Stage 500 (additional 400 steps)...")
            val s500 = runStage(backend, batches, 400)
            s500.copy(stageSteps = 500)
        } else {
            StabilityStageRecord(500, 0.0, 0.0, 0, 0, 0f, false, false, "BLOCKED_PREVIOUS_STAGE")
        }
        println("${config.name} Stage 500: ${stage500.status} (loss: ${stage500.finalLoss}, avgLat: ${stage500.avgLatencyMs}ms)")

        val stage1000 = if (stage500.status == "PASS") {
            println("Starting ${config.name} Stage 1000 (additional 500 steps)...")
            val s1000 = runStage(backend, batches, 500)
            s1000.copy(stageSteps = 1000)
        } else {
            StabilityStageRecord(1000, 0.0, 0.0, 0, 0, 0f, false, false, "BLOCKED_PREVIOUS_STAGE")
        }
        println("${config.name} Stage 1000: ${stage1000.status} (loss: ${stage1000.finalLoss}, avgLat: ${stage1000.avgLatencyMs}ms)")

        backend.close()

        val allPass = stage100.status == "PASS" && stage500.status == "PASS" && stage1000.status == "PASS"

        return StudentStabilityRecord(
            modelName = config.name,
            stage100 = stage100,
            stage500 = stage500,
            stage1000 = stage1000,
            status = if (allPass) "PASS" else "FAIL"
        )
    }

    fun runStability(
        arrowDir: File = File("language-packs/hindi/transliteration/arrow"),
        outputReportFile: File? = null
    ): AmdWindowsGpuStabilityReport {
        AmdNativeRuntime.ensureLoaded()
        val root = AmdArtifactProvenanceVerifier.findProjectRoot()
        val resolvedArrowDir = if (arrowDir.exists()) arrowDir else File(root, "language-packs/hindi/transliteration/arrow")

        println("==================================================")
        println("Executing Aeris AMD Windows GPU Stability Runner (FP32)")
        println("==================================================")

        println("--- Probing Student S Stability (100 -> 500 -> 1000 steps) ---")
        val studentSRecord = runStudentStability(TransformerConfig.STUDENT_S, resolvedArrowDir)

        println("\n--- Probing Student M Stability (100 -> 500 -> 1000 steps) ---")
        val studentMRecord = runStudentStability(TransformerConfig.STUDENT_M, resolvedArrowDir)

        val pass = studentSRecord.status == "PASS" && studentMRecord.status == "PASS"
        val overallStatus = if (pass) "PASS" else "BLOCKED_GPU_STABILITY"

        val report = AmdWindowsGpuStabilityReport(
            generatedAt = Instant.now().toString(),
            studentS = studentSRecord,
            studentM = studentMRecord,
            status = overallStatus,
            diagnosticMessage = if (pass) "Both Student S and Student M reached 1000 steps FP32 stability on AMD GPU."
            else "GPU stability failed."
        )

        val targetReport = outputReportFile ?: File(AmdArtifactProvenanceVerifier.findProjectRoot(), "training/AMD_WINDOWS_GPU_STABILITY_REPORT.json")
        targetReport.parentFile?.mkdirs()
        targetReport.writeText(json.encodeToString(report))
        println("\nGPU STABILITY REPORT WRITTEN: ${targetReport.path} [${report.status}]")

        return report
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val arrowDir = if (args.isNotEmpty()) File(args[0]) else File(AmdArtifactProvenanceVerifier.findProjectRoot(), "language-packs/hindi/transliteration/arrow")
        val reportFile = if (args.size > 1) File(args[1]) else File(AmdArtifactProvenanceVerifier.findProjectRoot(), "training/AMD_WINDOWS_GPU_STABILITY_REPORT.json")
        val rep = runStability(arrowDir, reportFile)
        if (rep.status != "PASS") System.exit(1)
    }
}
