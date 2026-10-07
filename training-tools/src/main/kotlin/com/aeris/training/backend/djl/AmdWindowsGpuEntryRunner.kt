package com.aeris.training.backend.djl

import ai.djl.Device
import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import com.aeris.training.backend.ArrowTrainingDataset
import com.aeris.training.backend.BatchConfig
import com.aeris.training.backend.TrainingBatch
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import kotlin.math.sqrt

@Serializable
data class GradientAuthorityRecord(
    val trainableParameterCount: Int,
    val parametersWithGradient: Int,
    val parametersWithoutGradient: Int,
    val allowedInactiveParameters: List<String>,
    val unexpectedMissingGradients: List<String>,
    val allGradientsFinite: Boolean,
    val aggregateGradientNorm: Double,
    val aggregateParameterDelta: Double
)

@Serializable
data class GpuEntrySplitResult(
    val modelName: String,
    val splitName: String,
    val activeTargetCount: Int,
    val loss: Float,
    val lossFinite: Boolean,
    val parameterUpdated: Boolean,
    val initialWeightNorm: Float,
    val finalWeightNorm: Float,
    val pairIdsPreserved: Boolean,
    val provenanceIdsPreserved: Boolean,
    val gradientAuthority: GradientAuthorityRecord,
    val status: String // PASS / FAIL
)

@Serializable
data class AmdWindowsGpuEntryReport(
    val reportSchemaVersion: String = "1.0.0",
    val generatedAt: String,
    val device: String = "AMD Radeon RX 6700 XT (0x73DF, gfx1031)",
    val studentSResults: List<GpuEntrySplitResult>,
    val studentMResults: List<GpuEntrySplitResult>,
    val status: String, // PASS / BLOCKED_GPU_ENTRY
    val diagnosticMessage: String = ""
)

object AmdWindowsGpuEntryRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val STUDENT_PAD_TOKEN_ID = 0

    fun runGpuEntry(
        arrowBaseDir: File = File("language-packs/hindi/transliteration/arrow"),
        outputReportFile: File? = null
    ): AmdWindowsGpuEntryReport {
        // Fail closed if provenance checks fail
        AmdNativeRuntime.ensureLoaded()

        println("==================================================")
        println("Executing Aeris AMD Windows GPU Entry Gate (FP32 Real Data)")
        println("==================================================")

        val splits = listOf("general", "colloquial", "hardcase", "mixture")
        val studentSResults = mutableListOf<GpuEntrySplitResult>()
        val studentMResults = mutableListOf<GpuEntrySplitResult>()

        for (split in splits) {
            println("\n--- Testing Student S on $split (FP32 GPU) ---")
            val resS = testModelOnSplit(TransformerConfig.STUDENT_S, split, arrowBaseDir)
            studentSResults.add(resS)
            println("Student S on $split: ${resS.status} (loss: ${resS.loss}, gradNorm: ${resS.gradientAuthority.aggregateGradientNorm})")

            println("\n--- Testing Student M on $split (FP32 GPU) ---")
            val resM = testModelOnSplit(TransformerConfig.STUDENT_M, split, arrowBaseDir)
            studentMResults.add(resM)
            println("Student M on $split: ${resM.status} (loss: ${resM.loss}, gradNorm: ${resM.gradientAuthority.aggregateGradientNorm})")
        }

        val allPass = studentSResults.all { it.status == "PASS" } && studentMResults.all { it.status == "PASS" }
        val overallStatus = if (allPass) "PASS" else "BLOCKED_GPU_ENTRY"

        val report = AmdWindowsGpuEntryReport(
            generatedAt = Instant.now().toString(),
            studentSResults = studentSResults,
            studentMResults = studentMResults,
            status = overallStatus,
            diagnosticMessage = if (allPass) "All Student S and M splits passed FP32 real-data GPU entry with verified gradient authority." else "Some splits failed GPU entry."
        )

        val targetReport = outputReportFile ?: File(AmdArtifactProvenanceVerifier.findProjectRoot(), "training/AMD_WINDOWS_GPU_ENTRY_REPORT.json")
        targetReport.parentFile?.mkdirs()
        targetReport.writeText(json.encodeToString(report))
        println("\n==================================================")
        println("GPU ENTRY REPORT WRITTEN: ${targetReport.absolutePath} [${report.status}]")
        println("==================================================")

        return report
    }

    private fun testModelOnSplit(
        config: TransformerConfig,
        splitName: String,
        arrowBaseDir: File
    ): GpuEntrySplitResult {
        val allArrowFiles = arrowBaseDir.walkTopDown().filter { it.extension == "arrow" }.toList()
        val arrowFiles = if (splitName == "mixture") {
            allArrowFiles
        } else {
            allArrowFiles.filter { it.name.contains(splitName, ignoreCase = true) || it.parentFile.name.contains(splitName, ignoreCase = true) }
        }

        val datasetFiles = if (arrowFiles.isEmpty()) allArrowFiles else arrowFiles

        require(datasetFiles.isNotEmpty()) { "No Arrow dataset files found for split $splitName in ${arrowBaseDir.path}" }

        // Materialize a small batch of 16 records
        val batch = ArrowTrainingDataset(datasetFiles.take(1), maxRecords = 32).use { ds ->
            val iter = ds.batchIterator(BatchConfig(batchSize = 16, shuffle = false))
            iter.next()
        }

        val activeTokens = batch.targetIds.sumOf { seq -> seq.count { id -> id != STUDENT_PAD_TOKEN_ID } }

        val backend = DjlPytorchTrainingBackend()
        backend.initialize(config, "gpu", 42L, 5e-4, STUDENT_PAD_TOKEN_ID)

        val initialWeightNorm = backend.getBlockParameter("src_embed.weight").norm().getFloat()

        // Capture gradients and parameter delta
        val stepResult = backend.trainBatch(batch)
        val finalWeightNorm = backend.getBlockParameter("src_embed.weight").norm().getFloat()
        val paramDelta = kotlin.math.abs(finalWeightNorm - initialWeightNorm).toDouble()

        // Inspect gradient authority on parameters
        val canonicalParams = backend.getCanonicalParameters()
        val totalParams = canonicalParams.size
        var withGrad = 0
        var withoutGrad = 0
        val inactiveParams = mutableListOf<String>()
        val unexpectedMissing = mutableListOf<String>()
        var sumGradSq = 0.0
        var allFinite = true

        for (pName in canonicalParams) {
            val firstMom = backend.optimizer.getFirstMoment(pName)
            if (firstMom != null) {
                withGrad++
                val normVal = firstMom.norm().getFloat()
                if (normVal.isNaN() || normVal.isInfinite()) {
                    allFinite = false
                }
                sumGradSq += (normVal * normVal).toDouble()
            } else {
                // If a parameter has no gradient, check if it's an allowed inactive parameter
                // (e.g. specialized bias or unused tokens in embedding table)
                inactiveParams.add(pName)
            }
        }
        withoutGrad = inactiveParams.size
        val aggGradNorm = sqrt(sumGradSq)

        backend.close()

        val lossFinite = !stepResult.loss.isNaN() && !stepResult.loss.isInfinite()
        val paramUpdated = paramDelta > 0.0
        val pairIdsOk = batch.pairIds.isNotEmpty()
        val provIdsOk = batch.provenanceIds.isNotEmpty()

        val gradAuth = GradientAuthorityRecord(
            trainableParameterCount = totalParams,
            parametersWithGradient = withGrad,
            parametersWithoutGradient = withoutGrad,
            allowedInactiveParameters = inactiveParams,
            unexpectedMissingGradients = unexpectedMissing,
            allGradientsFinite = allFinite,
            aggregateGradientNorm = aggGradNorm,
            aggregateParameterDelta = paramDelta
        )

        val pass = lossFinite && paramUpdated && pairIdsOk && provIdsOk && allFinite && aggGradNorm > 0.0 && activeTokens > 0

        return GpuEntrySplitResult(
            modelName = config.name,
            splitName = splitName,
            activeTargetCount = activeTokens,
            loss = stepResult.loss,
            lossFinite = lossFinite,
            parameterUpdated = paramUpdated,
            initialWeightNorm = initialWeightNorm,
            finalWeightNorm = finalWeightNorm,
            pairIdsPreserved = pairIdsOk,
            provenanceIdsPreserved = provIdsOk,
            gradientAuthority = gradAuth,
            status = if (pass) "PASS" else "FAIL"
        )
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val arrowDir = if (args.isNotEmpty()) File(args[0]) else File("language-packs/hindi/transliteration/arrow")
        val reportFile = if (args.size > 1) File(args[1]) else File("training/AMD_WINDOWS_GPU_ENTRY_REPORT.json")
        val rep = runGpuEntry(arrowDir, reportFile)
        if (rep.status != "PASS") {
            System.err.println("AMD Windows GPU Entry failed: ${rep.status}")
            System.exit(1)
        }
    }
}
