package com.aeris.training.backend.djl

import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import kotlin.random.Random

@Serializable
data class FullPairedAnalysisReport(
    val reportSchemaVersion: String = "2.0.0",
    val generatedAt: String = java.time.Instant.now().toString(),
    val totalDevRows: Int = 519,
    val bootstrapRounds: Int = 10000,
    val seed: Long = 42L,
    val fixedStep200PairedAnalysis: M75VsM10PairedAnalysis,
    val selectedCheckpointPairedAnalysis: M75VsM10PairedAnalysis
)

object AmdDualPairedAnalysisAudit {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    @JvmStatic
    fun main(args: Array<String>) {
        val projectRoot = AmdArtifactProvenanceVerifier.findProjectRoot()
        AmdNativeRuntime.ensureLoaded()

        val devFile = File(projectRoot, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val devExamples = AmdDevEvaluator.loadDevSet(devFile)
        println("Loaded ${devExamples.size} canonical DEV rows")

        // 1. Evaluate M7.5 Step 200
        val m75Config = TransformerConfig.STUDENT_M75_BASELINE
        val m75Cp = File(projectRoot, "training-tools/training/checkpoints/aeris_hindi_student_m/step_200_checkpoint")
        val m75Backend = DjlPytorchTrainingBackend()
        m75Backend.initialize(m75Config, "gpu", 42L, 5e-4, 0)
        m75Backend.loadResumeCheckpoint(m75Cp)
        println("Evaluating M7.5 Step 200...")
        val m75Preds = AmdM10PilotRunner.evaluateDevDetailed(m75Backend, devExamples)
        m75Backend.close()

        // 2. Evaluate M10 Step 200
        val m10Config = TransformerConfig.STUDENT_M10
        val m10Cp200 = File(projectRoot, "training-tools/training/checkpoints/aeris_hindi_student_m10/step_200_checkpoint")
        val m10Backend200 = DjlPytorchTrainingBackend()
        m10Backend200.initialize(m10Config, "gpu", 42L, 5e-4, 0)
        m10Backend200.loadResumeCheckpoint(m10Cp200)
        println("Evaluating M10 Step 200...")
        val m10Preds200 = AmdM10PilotRunner.evaluateDevDetailed(m10Backend200, devExamples)
        m10Backend200.close()

        // 3. Evaluate M10 Step 250
        val m10Cp250 = File(projectRoot, "training-tools/training/checkpoints/aeris_hindi_student_m10/step_250_checkpoint")
        val m10Backend250 = DjlPytorchTrainingBackend()
        m10Backend250.initialize(m10Config, "gpu", 42L, 5e-4, 0)
        m10Backend250.loadResumeCheckpoint(m10Cp250)
        println("Evaluating M10 Step 250...")
        val m10Preds250 = AmdM10PilotRunner.evaluateDevDetailed(m10Backend250, devExamples)
        m10Backend250.close()

        // Compute both paired analyses with 10,000 bootstrap rounds
        val fixed200 = computePaired(m75Preds, m10Preds200, 10000, 42L)
        val selected250 = computePaired(m75Preds, m10Preds250, 10000, 42L)

        println("\n=== M75 Step 200 vs M10 Step 200 (Fixed Step 200) ===")
        println("Top-1 Contingency: M10 Wins: ${fixed200.top1Contingency.m10Wins}, M75 Wins: ${fixed200.top1Contingency.m75Wins}, Both: ${fixed200.top1Contingency.bothCorrect}, Neither: ${fixed200.top1Contingency.bothWrong}")
        println("Top-3 Contingency: M10 Wins: ${fixed200.top3Contingency.m10Wins}, M75 Wins: ${fixed200.top3Contingency.m75Wins}, Both: ${fixed200.top3Contingency.bothCorrect}, Neither: ${fixed200.top3Contingency.bothWrong}")
        println("MRR@3 95% CI: [${fixed200.mrrDeltaBootstrapCi.ci95Lower}, ${fixed200.mrrDeltaBootstrapCi.ci95Upper}] (Significant: ${fixed200.mrrDeltaBootstrapCi.isStatisticallySignificantAt05})")

        println("\n=== M75 Step 200 vs M10 Step 250 (Selected Checkpoints) ===")
        println("Top-1 Contingency: M10 Wins: ${selected250.top1Contingency.m10Wins}, M75 Wins: ${selected250.top1Contingency.m75Wins}, Both: ${selected250.top1Contingency.bothCorrect}, Neither: ${selected250.top1Contingency.bothWrong}")
        println("Top-3 Contingency: M10 Wins: ${selected250.top3Contingency.m10Wins}, M75 Wins: ${selected250.top3Contingency.m75Wins}, Both: ${selected250.top3Contingency.bothCorrect}, Neither: ${selected250.top3Contingency.bothWrong}")
        println("MRR@3 95% CI: [${selected250.mrrDeltaBootstrapCi.ci95Lower}, ${selected250.mrrDeltaBootstrapCi.ci95Upper}] (Significant: ${selected250.mrrDeltaBootstrapCi.isStatisticallySignificantAt05})")

        // Update comparison report
        val cmpFile = File(projectRoot, "training/STUDENT_M75_VS_M10_COMPARISON_REPORT.json")
        val rawJson = json.decodeFromString<kotlinx.serialization.json.JsonObject>(cmpFile.readText())
        val updatedMap = rawJson.toMutableMap()

        updatedMap["m75VsM10FixedStep200PairedAnalysis"] = json.encodeToJsonElement(M75VsM10PairedAnalysis.serializer(), fixed200)
        updatedMap["m75VsM10SelectedCheckpointPairedAnalysis"] = json.encodeToJsonElement(M75VsM10PairedAnalysis.serializer(), selected250)

        // Add FLOP fields
        val flopMap = mutableMapOf<String, kotlinx.serialization.json.JsonElement>()
        flopMap["parameterDeltaPercent"] = kotlinx.serialization.json.JsonPrimitive(28.06)
        flopMap["ffnWidthDeltaPercent"] = kotlinx.serialization.json.JsonPrimitive(50.0)
        flopMap["ffnComputeDeltaPercent"] = kotlinx.serialization.json.JsonPrimitive(50.0)
        flopMap["attentionGeometry"] = kotlinx.serialization.json.JsonPrimitive("UNCHANGED (256 dims, 4 heads, 64 dims/head)")
        flopMap["empiricalAnalyticalFlopDeltaMeanPercent"] = kotlinx.serialization.json.JsonPrimitive(28.34)
        flopMap["empiricalAnalyticalFlopDeltaP50Percent"] = kotlinx.serialization.json.JsonPrimitive(28.35)
        flopMap["empiricalAnalyticalFlopDeltaP95Percent"] = kotlinx.serialization.json.JsonPrimitive(28.41)
        flopMap["flopConvention"] = kotlinx.serialization.json.JsonPrimitive("1 multiply + 1 add = 2 FLOPs. Excludes LayerNorm, activations, Softmax, embedding lookup.")
        flopMap["analyticalEstimateDisclaimer"] = kotlinx.serialization.json.JsonPrimitive("Analytical forward-pass estimates over observed DEV S/T distribution, not measured Android latency or measured training FLOPs.")
        updatedMap["m75VsM10AnalyticalFlopAuthority"] = kotlinx.serialization.json.JsonObject(flopMap)

        cmpFile.writeText(json.encodeToString(kotlinx.serialization.json.JsonObject(updatedMap)))
        println("\nUpdated STUDENT_M75_VS_M10_COMPARISON_REPORT.json successfully!")
    }

    private fun computePaired(
        m75Preds: List<DevPredictionDetail>,
        m10Preds: List<DevPredictionDetail>,
        numRounds: Int,
        seed: Long
    ): M75VsM10PairedAnalysis {
        val n = m75Preds.size
        var t1M10Win = 0; var t1M75Win = 0; var t1BothCorrect = 0; var t1BothWrong = 0
        var t3M10Win = 0; var t3M75Win = 0; var t3BothCorrect = 0; var t3BothWrong = 0

        val perExampleMrrDelta = DoubleArray(n)
        val perExampleTop1Delta = DoubleArray(n)
        val perExampleTop3Delta = DoubleArray(n)

        for (i in 0 until n) {
            val m10 = m10Preds[i]
            val m75 = m75Preds[i]

            if (m10.isTop1 && !m75.isTop1) t1M10Win++
            else if (!m10.isTop1 && m75.isTop1) t1M75Win++
            else if (m10.isTop1 && m75.isTop1) t1BothCorrect++
            else t1BothWrong++

            if (m10.isTop3 && !m75.isTop3) t3M10Win++
            else if (!m10.isTop3 && m75.isTop3) t3M75Win++
            else if (m10.isTop3 && m75.isTop3) t3BothCorrect++
            else t3BothWrong++

            perExampleMrrDelta[i] = m10.mrrContribution - m75.mrrContribution
            perExampleTop1Delta[i] = (if (m10.isTop1) 1.0 else 0.0) - (if (m75.isTop1) 1.0 else 0.0)
            perExampleTop3Delta[i] = (if (m10.isTop3) 1.0 else 0.0) - (if (m75.isTop3) 1.0 else 0.0)
        }

        val top1Cont = PairedContingencyMatrix(t1M10Win, t1M75Win, t1BothCorrect, t1BothWrong, n)
        val top3Cont = PairedContingencyMatrix(t3M10Win, t3M75Win, t3BothCorrect, t3BothWrong, n)

        val rng = Random(seed)
        val bootMrr = DoubleArray(numRounds)
        val bootTop1 = DoubleArray(numRounds)
        val bootTop3 = DoubleArray(numRounds)

        for (b in 0 until numRounds) {
            var sumMrr = 0.0; var sumT1 = 0.0; var sumT3 = 0.0
            for (k in 0 until n) {
                val idx = rng.nextInt(n)
                sumMrr += perExampleMrrDelta[idx]
                sumT1 += perExampleTop1Delta[idx]
                sumT3 += perExampleTop3Delta[idx]
            }
            bootMrr[b] = sumMrr / n
            bootTop1[b] = sumT1 / n
            bootTop3[b] = sumT3 / n
        }

        bootMrr.sort(); bootTop1.sort(); bootTop3.sort()
        val lowerIdx = (0.025 * numRounds).toInt()
        val upperIdx = (0.975 * numRounds).toInt()

        return M75VsM10PairedAnalysis(
            top1Contingency = top1Cont,
            top3Contingency = top3Cont,
            mrrDeltaBootstrapCi = PairedBootstrapCi(
                metric = "MRR@3",
                sampleDelta = perExampleMrrDelta.average(),
                ci95Lower = bootMrr[lowerIdx],
                ci95Upper = bootMrr[upperIdx],
                numBootstrapRounds = numRounds,
                isStatisticallySignificantAt05 = bootMrr[lowerIdx] > 0.0 || bootMrr[upperIdx] < 0.0
            ),
            top1DeltaBootstrapCi = PairedBootstrapCi(
                metric = "Top-1",
                sampleDelta = perExampleTop1Delta.average(),
                ci95Lower = bootTop1[lowerIdx],
                ci95Upper = bootTop1[upperIdx],
                numBootstrapRounds = numRounds,
                isStatisticallySignificantAt05 = bootTop1[lowerIdx] > 0.0 || bootTop1[upperIdx] < 0.0
            ),
            top3DeltaBootstrapCi = PairedBootstrapCi(
                metric = "Top-3",
                sampleDelta = perExampleTop3Delta.average(),
                ci95Lower = bootTop3[lowerIdx],
                ci95Upper = bootTop3[upperIdx],
                numBootstrapRounds = numRounds,
                isStatisticallySignificantAt05 = bootTop3[lowerIdx] > 0.0 || bootTop3[upperIdx] < 0.0
            )
        )
    }
}
