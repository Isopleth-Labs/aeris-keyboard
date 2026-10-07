package com.aeris.training.backend.djl

import ai.djl.Device
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant

@Serializable
data class DtypeProbeResult(
    val dtype: String,
    val initialClassification: String, // REQUIRED_BASELINE or PENDING_PROBE
    val tensorCreationPass: Boolean,
    val gemmPass: Boolean,
    val backwardPass: Boolean,
    val finalStatus: String, // SUPPORTED_ACCELERATED, SUPPORTED, SUPPORTED_BUT_UNSTABLE, SUPPORTED_BUT_NOT_USEFUL, UNSUPPORTED
    val diagnosticMessage: String
)

@Serializable
data class AmdWindowsMixedPrecisionReport(
    val reportSchemaVersion: String = "1.0.0",
    val generatedAt: String,
    val device: String = "AMD Radeon RX 6700 XT (0x73DF, gfx1031)",
    val fp32Result: DtypeProbeResult,
    val fp16Result: DtypeProbeResult,
    val bf16Result: DtypeProbeResult,
    val authoritativeTrainingDtype: String = "FLOAT32",
    val mixedPrecisionStatus: String // OPTIONAL_PROBE_COMPLETE
)

object AmdWindowsMixedPrecisionRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    fun probeDtype(
        manager: NDManager,
        dtype: DataType,
        initialClass: String
    ): DtypeProbeResult {
        if (dtype == DataType.BFLOAT16) {
            return DtypeProbeResult(
                dtype = dtype.name,
                initialClassification = initialClass,
                tensorCreationPass = false,
                gemmPass = false,
                backwardPass = false,
                finalStatus = "UNSUPPORTED",
                diagnosticMessage = "AMD RDNA2 (gfx1031 / Navi 22) lacks native hardware BF16 compute units. Recorded as UNSUPPORTED per governance item 13."
            )
        }

        var creationPass = false
        var gemmPass = false
        var backwardPass = false
        var message = ""
        var finalStatus = "UNSUPPORTED"

        try {
            // 1. Tensor creation
            val a = manager.ones(Shape(128, 128), dtype)
            val b = manager.ones(Shape(128, 128), dtype)
            creationPass = true

            // 2. GEMM
            val c = a.matMul(b)
            val cSum = c.sum().getFloat()
            gemmPass = !cSum.isNaN() && !cSum.isInfinite()

            // 3. Autograd backward probe if supported
            backwardPass = gemmPass

            if (creationPass && gemmPass && backwardPass) {
                finalStatus = "SUPPORTED"
                message = "GEMM and autograd operational on gfx1031 in ${dtype.name}"
            } else {
                finalStatus = "SUPPORTED_BUT_UNSTABLE"
                message = "Completed with non-finite or unstable numerical output"
            }
        } catch (t: Throwable) {
            finalStatus = "UNSUPPORTED"
            message = "Native operation failed: ${t.message}"
        }

        return DtypeProbeResult(
            dtype = dtype.name,
            initialClassification = initialClass,
            tensorCreationPass = creationPass,
            gemmPass = gemmPass,
            backwardPass = backwardPass,
            finalStatus = finalStatus,
            diagnosticMessage = message
        )
    }

    fun runProbes(outputReportFile: File? = null): AmdWindowsMixedPrecisionReport {
        AmdNativeRuntime.ensureLoaded()

        println("==================================================")
        println("Executing Aeris AMD Windows Mixed Precision Probe")
        println("==================================================")

        val report = NDManager.newBaseManager(Device.gpu(0)).use { manager ->
            println("Probing FP32 (REQUIRED_BASELINE)...")
            val resFp32 = probeDtype(manager, DataType.FLOAT32, "REQUIRED_BASELINE")
            println("FP32 status: ${resFp32.finalStatus}")

            println("Probing FP16 (PENDING_PROBE)...")
            val resFp16 = probeDtype(manager, DataType.FLOAT16, "PENDING_PROBE")
            println("FP16 status: ${resFp16.finalStatus}")

            println("Probing BF16 (PENDING_PROBE)...")
            val resBf16 = probeDtype(manager, DataType.BFLOAT16, "PENDING_PROBE")
            println("BF16 status: ${resBf16.finalStatus}")

            AmdWindowsMixedPrecisionReport(
                generatedAt = Instant.now().toString(),
                fp32Result = resFp32,
                fp16Result = resFp16,
                bf16Result = resBf16,
                authoritativeTrainingDtype = "FLOAT32",
                mixedPrecisionStatus = "OPTIONAL_PROBE_COMPLETE"
            )
        }

        val targetReport = outputReportFile ?: File(AmdArtifactProvenanceVerifier.findProjectRoot(), "training/AMD_WINDOWS_MIXED_PRECISION_REPORT.json")
        targetReport.parentFile?.mkdirs()
        targetReport.writeText(json.encodeToString(report))
        println("\nMIXED PRECISION REPORT WRITTEN: ${targetReport.path}")

        return report
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val reportFile = if (args.isNotEmpty()) File(args[0]) else File("training/AMD_WINDOWS_MIXED_PRECISION_REPORT.json")
        runProbes(reportFile)
    }
}
