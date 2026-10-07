package com.aeris.training.backend.djl

import ai.djl.Model
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.training.model.TransformerConfig
import com.aeris.tools.storage.CanonicalStudentTokenizer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.text.Normalizer

object AmdPhase3dProbeEvaluator {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun run(rootDir: File) {
        AmdNativeRuntime.ensureLoaded()

        val probeKeys = listOf("main", "bharat", "namaste", "pyar", "accha", "dhanyawad")
        val probeTargets = mapOf(
            "main" to "मैं",
            "bharat" to "भारत",
            "namaste" to "नमस्ते",
            "pyar" to "प्यार",
            "accha" to "अच्छा",
            "dhanyawad" to "धन्यवाद"
        )

        println("Loading CONTROL_ARM model...")
        val ctrlBackend = DjlPytorchTrainingBackend()
        ctrlBackend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 1.5e-4, 0)
        ctrlBackend.loadModelCheckpoint(File(rootDir, "training/checkpoints/phase3d_control_arm/model.params"))

        val ctrlOutputs = mutableMapOf<String, List<String>>()
        val ctrlManager = ctrlBackend.rootManager.newSubManager()
        for (k in probeKeys) {
            val beam = AmdV2RepairControlledExperimentRunner.decodeBeamCanonical(ctrlBackend, k, ctrlManager)
            ctrlOutputs[k] = beam.map { it.text }
        }
        ctrlManager.close()
        ctrlBackend.close()

        println("Loading TREATMENT_ARM model...")
        val trtBackend = DjlPytorchTrainingBackend()
        trtBackend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 1.5e-4, 0)
        trtBackend.loadModelCheckpoint(File(rootDir, "training/checkpoints/phase3d_treatment_arm/model.params"))

        val trtOutputs = mutableMapOf<String, List<String>>()
        val trtManager = trtBackend.rootManager.newSubManager()
        for (k in probeKeys) {
            val beam = AmdV2RepairControlledExperimentRunner.decodeBeamCanonical(trtBackend, k, trtManager)
            trtOutputs[k] = beam.map { it.text }
        }
        trtManager.close()
        trtBackend.close()

        println("\n" + "=".repeat(80))
        println("TARGET PROBE WORDS EVALUATION (CONTROL vs TREATMENT)")
        println("=".repeat(80))
        val probeList = mutableListOf<WordPredictionComparison>()
        for (k in probeKeys) {
            val gold = probeTargets[k] ?: ""
            val cList = ctrlOutputs[k] ?: emptyList()
            val tList = trtOutputs[k] ?: emptyList()
            val cTop1 = if (cList.isNotEmpty()) cList[0] else ""
            val tTop1 = if (tList.isNotEmpty()) tList[0] else ""
            println("  ${k.padEnd(12)} | Gold: ${gold.padEnd(8)} | Control: ${cTop1.padEnd(12)} (${cList.take(3)}) | Treatment: ${tTop1.padEnd(12)} (${tList.take(3)})")
            probeList.add(
                WordPredictionComparison(
                    roman = k,
                    gold = gold,
                    controlTop1 = cTop1,
                    controlTop3 = cList.take(3),
                    treatmentTop1 = tTop1,
                    treatmentTop3 = tList.take(3)
                )
            )
        }

        // Update JSON report
        val reportFile = File(rootDir, "training/reports/PHASE_3D_AUTHORITATIVE_KOTLIN_EXPERIMENT_REPORT.json")
        if (reportFile.exists()) {
            val existing = json.decodeFromString<ControlledExperimentReport>(reportFile.readText())
            val updated = existing.copy(probeWords = probeList)
            reportFile.writeText(json.encodeToString(updated))
            println("\nUpdated ${reportFile.absolutePath} with authoritative probe words.")
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".").canonicalFile
        run(rootDir)
    }
}
