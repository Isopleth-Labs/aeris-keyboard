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
data class TokenAwareBatchRecord(
    val modelName: String,
    val batchSize: Int,
    val sourceTokenCount: Long,
    val targetTokenCount: Long,
    val nonPadTokenCount: Long,
    val maxSourceLength: Int,
    val maxTargetLength: Int,
    val meanSourceLength: Double,
    val meanTargetLength: Double,
    val paddingRatio: Double,
    val stepTimeMs: Long,
    val tokensPerSecond: Double,
    val memoryMb: Long,
    val memoryMetricSource: String = "HOST_WORKING_SET_MB",
    val measurementReliability: String = "HIGH",
    val status: String // PASS / CAPACITY_LIMIT / FAIL
)

@Serializable
data class AmdWindowsBatchProbeReport(
    val reportSchemaVersion: String = "1.0.0",
    val generatedAt: String,
    val device: String = "AMD Radeon RX 6700 XT (0x73DF, gfx1031)",
    val selectedOperatingPointStudentS: Int,
    val selectedOperatingPointStudentM: Int,
    val records: List<TokenAwareBatchRecord>,
    val status: String, // PASS / BLOCKED_BATCH_SELECTION
    val diagnosticMessage: String = ""
)

object AmdWindowsBatchProbeRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val STUDENT_PAD_TOKEN_ID = 0

    private fun getHostMemoryMb(): Long {
        val runtime = Runtime.getRuntime()
        return (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
    }

    fun probeBatchSize(
        config: TransformerConfig,
        bSize: Int,
        arrowDir: File
    ): TokenAwareBatchRecord {
        val arrowFiles = arrowDir.walkTopDown().filter { f -> f.extension == "arrow" }.toList()
        require(arrowFiles.isNotEmpty()) { "No Arrow files found in ${arrowDir.path}" }

        return try {
            val batch = ArrowTrainingDataset(arrowFiles.take(1), maxRecords = bSize * 2).use { ds ->
                val iter = ds.batchIterator(BatchConfig(batchSize = bSize, shuffle = false))
                iter.next()
            }

            var srcTokens = 0L
            var tgtTokens = 0L
            var nonPadTokens = 0L
            var maxSrcLen = 0
            var maxTgtLen = 0

            for (i in 0 until batch.batchSize) {
                val sLen = batch.sourceLengths[i]
                val tLen = batch.targetLengths[i]
                srcTokens += sLen
                tgtTokens += tLen
                maxSrcLen = maxOf(maxSrcLen, sLen)
                maxTgtLen = maxOf(maxTgtLen, tLen)
                nonPadTokens += batch.sourceIds[i].count { it != STUDENT_PAD_TOKEN_ID }
                nonPadTokens += batch.targetIds[i].count { it != STUDENT_PAD_TOKEN_ID }
            }

            val totalPossible = (batch.batchSize * (config.maxLen * 2)).toDouble()
            val padRatio = (totalPossible - nonPadTokens) / totalPossible

            val backend = DjlPytorchTrainingBackend()
            backend.initialize(config, "gpu", 42L, 5e-4, STUDENT_PAD_TOKEN_ID)

            // Warmup
            backend.trainBatch(batch)

            // Timed step (synchronized through loss evaluation)
            val t0 = System.currentTimeMillis()
            val res = backend.trainBatch(batch)
            val lossVal = res.loss // Host readback barrier
            val stepTime = maxOf(1L, System.currentTimeMillis() - t0)

            val totalTokens = (srcTokens + tgtTokens).toDouble()
            val tokensPerSec = (totalTokens / stepTime) * 1000.0
            val memMb = getHostMemoryMb()

            backend.close()

            val pass = !lossVal.isNaN() && !lossVal.isInfinite()

            TokenAwareBatchRecord(
                modelName = config.name,
                batchSize = bSize,
                sourceTokenCount = srcTokens,
                targetTokenCount = tgtTokens,
                nonPadTokenCount = nonPadTokens,
                maxSourceLength = maxSrcLen,
                maxTargetLength = maxTgtLen,
                meanSourceLength = srcTokens.toDouble() / batch.batchSize,
                meanTargetLength = tgtTokens.toDouble() / batch.batchSize,
                paddingRatio = padRatio,
                stepTimeMs = stepTime,
                tokensPerSecond = tokensPerSec,
                memoryMb = memMb,
                status = if (pass) "PASS" else "FAIL"
            )
        } catch (oom: OutOfMemoryError) {
            println("Batch size $bSize on ${config.name} reached CAPACITY_LIMIT (clean OOM)")
            TokenAwareBatchRecord(
                modelName = config.name,
                batchSize = bSize,
                sourceTokenCount = 0,
                targetTokenCount = 0,
                nonPadTokenCount = 0,
                maxSourceLength = 0,
                maxTargetLength = 0,
                meanSourceLength = 0.0,
                meanTargetLength = 0.0,
                paddingRatio = 1.0,
                stepTimeMs = 0,
                tokensPerSecond = 0.0,
                memoryMb = getHostMemoryMb(),
                status = "CAPACITY_LIMIT"
            )
        } catch (t: Throwable) {
            val msg = t.message?.lowercase() ?: ""
            if (msg.contains("out of memory") || msg.contains("cuda oom") || msg.contains("hip oom")) {
                println("Batch size $bSize on ${config.name} reached CAPACITY_LIMIT (clean GPU OOM)")
                TokenAwareBatchRecord(
                    modelName = config.name,
                    batchSize = bSize,
                    sourceTokenCount = 0,
                    targetTokenCount = 0,
                    nonPadTokenCount = 0,
                    maxSourceLength = 0,
                    maxTargetLength = 0,
                    meanSourceLength = 0.0,
                    meanTargetLength = 0.0,
                    paddingRatio = 1.0,
                    stepTimeMs = 0,
                    tokensPerSecond = 0.0,
                    memoryMb = getHostMemoryMb(),
                    status = "CAPACITY_LIMIT"
                )
            } else {
                throw t
            }
        }
    }

    fun runProbe(
        arrowDir: File = File("language-packs/hindi/transliteration/arrow"),
        outputReportFile: File? = null
    ): AmdWindowsBatchProbeReport {
        AmdNativeRuntime.ensureLoaded()
        val root = AmdArtifactProvenanceVerifier.findProjectRoot()
        val resolvedArrowDir = if (arrowDir.exists()) arrowDir else File(root, "language-packs/hindi/transliteration/arrow")

        println("==================================================")
        println("Executing Aeris AMD Windows Batch Size Probe (Token-Aware)")
        println("==================================================")

        val batchSizes = listOf(32, 64, 128, 256)
        val records = mutableListOf<TokenAwareBatchRecord>()

        for (bs in batchSizes) {
            println("\nProbing Student S batchSize = $bs...")
            val recS = probeBatchSize(TransformerConfig.STUDENT_S, bs, resolvedArrowDir)
            records.add(recS)
            println("Student S (bs=$bs): ${recS.status} (${recS.stepTimeMs}ms, ${recS.tokensPerSecond.toInt()} tokens/s)")

            println("Probing Student M batchSize = $bs...")
            val recM = probeBatchSize(TransformerConfig.STUDENT_M, bs, resolvedArrowDir)
            records.add(recM)
            println("Student M (bs=$bs): ${recM.status} (${recM.stepTimeMs}ms, ${recM.tokensPerSecond.toInt()} tokens/s)")
        }

        // Select optimal operating point
        val passedS = records.filter { it.modelName == TransformerConfig.STUDENT_S.name && it.status == "PASS" }
        val bestS = passedS.maxByOrNull { it.tokensPerSecond }?.batchSize ?: 32

        val passedM = records.filter { it.modelName == TransformerConfig.STUDENT_M.name && it.status == "PASS" }
        val bestM = passedM.maxByOrNull { it.tokensPerSecond }?.batchSize ?: 32

        val pass = passedS.isNotEmpty() && passedM.isNotEmpty()
        val overallStatus = if (pass) "PASS" else "BLOCKED_BATCH_SELECTION"

        val report = AmdWindowsBatchProbeReport(
            generatedAt = Instant.now().toString(),
            selectedOperatingPointStudentS = bestS,
            selectedOperatingPointStudentM = bestM,
            records = records,
            status = overallStatus,
            diagnosticMessage = "Selected operating points: Student S = $bestS, Student M = $bestM"
        )

        val targetReport = outputReportFile ?: File(AmdArtifactProvenanceVerifier.findProjectRoot(), "training/AMD_WINDOWS_BATCH_PROBE_REPORT.json")
        targetReport.parentFile?.mkdirs()
        targetReport.writeText(json.encodeToString(report))
        println("\nBATCH PROBE REPORT WRITTEN: ${targetReport.path} [${report.status}]")

        return report
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val arrowDir = if (args.isNotEmpty()) File(args[0]) else File(AmdArtifactProvenanceVerifier.findProjectRoot(), "language-packs/hindi/transliteration/arrow")
        val reportFile = if (args.size > 1) File(args[1]) else File(AmdArtifactProvenanceVerifier.findProjectRoot(), "training/AMD_WINDOWS_BATCH_PROBE_REPORT.json")
        val rep = runProbe(arrowDir, reportFile)
        if (rep.status != "PASS") System.exit(1)
    }
}
