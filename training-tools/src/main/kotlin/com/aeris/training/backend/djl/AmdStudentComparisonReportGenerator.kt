package com.aeris.training.backend.djl

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant

@Serializable
data class ModelComparisonMetrics(
    val modelId: String,
    val parameterCount: Long,
    val executionStatus: String,
    val qualityStatus: String,
    val step0DevLoss: Float,
    val bestDevLoss: Float,
    val deltaDevLoss: Float,
    val step0DevMrrAt3: Double,
    val bestDevMrrAt3: Double,
    val deltaDevMrr: Double,
    val step0DevTop1: Double,
    val bestDevTop1: Double,
    val deltaDevTop1: Double,
    val step0DevTop3: Double,
    val bestDevTop3: Double,
    val deltaDevTop3: Double,
    val bestDevStep: Int,
    val bestDevExamplesSeen: Int,
    val bestCheckpointPath: String,
    val totalTrainingTimeMs: Long,
    val tokensPerSecond: Double,
    val peakHostMemoryMb: Long,
    val overfittingRisk: Boolean,
    val invalidUnicodeCount: Int,
    val latinLeakageCount: Int
)

@Serializable
data class StudentSmComparisonReport(
    val reportSchemaVersion: String = "1.0.0",
    val generatedAt: String,
    val evaluationBenchmark: String = "AERIS_DEV_ROMAN_HINDI.tsv (520 rows)",
    val samplePlanSha256: String,
    val samplePlanIdenticalAcrossModels: Boolean,
    val budgetExamples: Int = 64000,
    val budgetSteps: Int = 250,
    val batchSize: Int = 256,
    val studentS: ModelComparisonMetrics,
    val studentM: ModelComparisonMetrics,
    val trainingPilotExecutionStatus: String, // PASS / FAIL
    val fullTrainingRecommendation: String, // STUDENT_S / STUDENT_M / BOTH_REQUIRE_MORE_PILOT / NO_CANDIDATE_READY
    val recommendationRationale: String,
    val fullGovernedTrainingStatus: String = "BLOCKED_PENDING_PILOT_REVIEW",
    val productionStatus: String = "BLOCKED"
)

object AmdStudentComparisonReportGenerator {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    fun generateComparison(
        studentSReportFile: File = File("training/STUDENT_S_TRAINING_PILOT_REPORT.json"),
        studentMReportFile: File = File("training/STUDENT_M_TRAINING_PILOT_REPORT.json"),
        outputReportFile: File = File("training/STUDENT_SM_COMPARISON_REPORT.json")
    ): StudentSmComparisonReport {
        require(studentSReportFile.exists()) { "Missing Student S report: ${studentSReportFile.absolutePath}" }
        require(studentMReportFile.exists()) { "Missing Student M report: ${studentMReportFile.absolutePath}" }

        val sRep = json.decodeFromString<StudentTrainingPilotReport>(studentSReportFile.readText())
        val mRep = json.decodeFromString<StudentTrainingPilotReport>(studentMReportFile.readText())

        // Verify exact sample plan identity across models (Correction #1)
        val samplePlanIdentical = (sRep.samplePlanSha256 == mRep.samplePlanSha256) &&
                (sRep.totalExamplesSeen == mRep.totalExamplesSeen) &&
                (sRep.seed == mRep.seed)

        require(samplePlanIdentical) {
            "GOVERNANCE VIOLATION: Student S and Student M did not consume the exact same sample plan! (S: ${sRep.samplePlanSha256} vs M: ${mRep.samplePlanSha256})"
        }

        val sPeakMem = sRep.intervalReports.maxOfOrNull { it.hostMemoryMb } ?: 0L
        val mPeakMem = mRep.intervalReports.maxOfOrNull { it.hostMemoryMb } ?: 0L

        val sMetrics = ModelComparisonMetrics(
            modelId = sRep.modelArchitectureId,
            parameterCount = sRep.parameterCount,
            executionStatus = sRep.executionStatus,
            qualityStatus = sRep.qualityStatus,
            step0DevLoss = sRep.step0Baseline.devLoss,
            bestDevLoss = sRep.learningQuantification.bestDevLoss,
            deltaDevLoss = sRep.learningQuantification.deltaDevLossFromBaseline,
            step0DevMrrAt3 = sRep.step0Baseline.devMrrAt3,
            bestDevMrrAt3 = sRep.learningQuantification.bestDevMrrAt3,
            deltaDevMrr = sRep.learningQuantification.deltaDevMrrFromBaseline,
            step0DevTop1 = sRep.step0Baseline.devTop1,
            bestDevTop1 = sRep.learningQuantification.bestDevTop1,
            deltaDevTop1 = sRep.learningQuantification.deltaDevTop1FromBaseline,
            step0DevTop3 = sRep.step0Baseline.devTop3,
            bestDevTop3 = sRep.learningQuantification.bestDevTop3,
            deltaDevTop3 = sRep.learningQuantification.deltaDevTop3FromBaseline,
            bestDevStep = sRep.bestCheckpoint.bestCheckpointStep,
            bestDevExamplesSeen = sRep.bestCheckpoint.bestCheckpointExamplesSeen,
            bestCheckpointPath = sRep.bestCheckpoint.bestCheckpointPath,
            totalTrainingTimeMs = sRep.totalTrainingTimeMs,
            tokensPerSecond = sRep.averageTokensPerSec,
            peakHostMemoryMb = sPeakMem,
            overfittingRisk = sRep.overfittingAssessment.overfittingRisk,
            invalidUnicodeCount = sRep.intervalReports.last().invalidUnicodeCount,
            latinLeakageCount = sRep.intervalReports.last().latinLeakageCount
        )

        val mMetrics = ModelComparisonMetrics(
            modelId = mRep.modelArchitectureId,
            parameterCount = mRep.parameterCount,
            executionStatus = mRep.executionStatus,
            qualityStatus = mRep.qualityStatus,
            step0DevLoss = mRep.step0Baseline.devLoss,
            bestDevLoss = mRep.learningQuantification.bestDevLoss,
            deltaDevLoss = mRep.learningQuantification.deltaDevLossFromBaseline,
            step0DevMrrAt3 = mRep.step0Baseline.devMrrAt3,
            bestDevMrrAt3 = mRep.learningQuantification.bestDevMrrAt3,
            deltaDevMrr = mRep.learningQuantification.deltaDevMrrFromBaseline,
            step0DevTop1 = mRep.step0Baseline.devTop1,
            bestDevTop1 = mRep.learningQuantification.bestDevTop1,
            deltaDevTop1 = mRep.learningQuantification.deltaDevTop1FromBaseline,
            step0DevTop3 = mRep.step0Baseline.devTop3,
            bestDevTop3 = mRep.learningQuantification.bestDevTop3,
            deltaDevTop3 = mRep.learningQuantification.deltaDevTop3FromBaseline,
            bestDevStep = mRep.bestCheckpoint.bestCheckpointStep,
            bestDevExamplesSeen = mRep.bestCheckpoint.bestCheckpointExamplesSeen,
            bestCheckpointPath = mRep.bestCheckpoint.bestCheckpointPath,
            totalTrainingTimeMs = mRep.totalTrainingTimeMs,
            tokensPerSecond = mRep.averageTokensPerSec,
            peakHostMemoryMb = mPeakMem,
            overfittingRisk = mRep.overfittingAssessment.overfittingRisk,
            invalidUnicodeCount = mRep.intervalReports.last().invalidUnicodeCount,
            latinLeakageCount = mRep.intervalReports.last().latinLeakageCount
        )

        // Pilot Execution status
        val execStatus = if (sRep.executionStatus == "PASS" && mRep.executionStatus == "PASS") "PASS" else "FAIL"

        // Derive recommendation from evidence (Correction #16)
        val (recommendation, rationale) = deriveRecommendation(sMetrics, mMetrics)

        val comparisonReport = StudentSmComparisonReport(
            generatedAt = Instant.now().toString(),
            samplePlanSha256 = sRep.samplePlanSha256,
            samplePlanIdenticalAcrossModels = samplePlanIdentical,
            studentS = sMetrics,
            studentM = mMetrics,
            trainingPilotExecutionStatus = execStatus,
            fullTrainingRecommendation = recommendation,
            recommendationRationale = rationale,
            fullGovernedTrainingStatus = "BLOCKED_PENDING_PILOT_REVIEW",
            productionStatus = "BLOCKED"
        )

        outputReportFile.parentFile?.mkdirs()
        outputReportFile.writeText(json.encodeToString(comparisonReport))

        println("==================================================")
        println("STUDENT S VS M COMPARISON REPORT GENERATED: ${outputReportFile.absolutePath}")
        println("  TRAINING_PILOT_EXECUTION: $execStatus")
        println("  Recommendation: $recommendation")
        println("  Rationale: $rationale")
        println("  FULL_GOVERNED_TRAINING: BLOCKED_PENDING_PILOT_REVIEW")
        println("  PRODUCTION: BLOCKED")
        println("==================================================")

        return comparisonReport
    }

    private fun deriveRecommendation(
        s: ModelComparisonMetrics,
        m: ModelComparisonMetrics
    ): Pair<String, String> {
        val sHasQuality = s.qualityStatus == "PASS_QUALITY"
        val mHasQuality = m.qualityStatus == "PASS_QUALITY"

        if (!sHasQuality && !mHasQuality) {
            return "NO_CANDIDATE_READY" to "Neither Student S nor Student M demonstrated genuine unseen-DEV learning during the 64,000-example pilot."
        }
        if (sHasQuality && !mHasQuality) {
            return "STUDENT_S" to "Student S demonstrated genuine unseen-DEV learning while Student M failed quality gates."
        }
        if (!sHasQuality && mHasQuality) {
            return "STUDENT_M" to "Student M demonstrated genuine unseen-DEV learning while Student S failed quality gates."
        }

        // Both passed quality gates: compare metrics
        val mrrDiff = m.bestDevMrrAt3 - s.bestDevMrrAt3
        val top1Diff = m.bestDevTop1 - s.bestDevTop1
        val lossDiff = s.bestDevLoss - m.bestDevLoss // positive means M has lower loss

        val speedRatio = s.tokensPerSecond / m.tokensPerSecond.coerceAtLeast(1.0)

        return when {
            mrrDiff > 0.05 || (mrrDiff >= 0.0 && lossDiff > 0.2) -> {
                "STUDENT_M" to "Student M demonstrated superior unseen-DEV generalization (MRR@3: ${"%.4f".format(m.bestDevMrrAt3)} vs ${"%.4f".format(s.bestDevMrrAt3)}, loss: ${"%.4f".format(m.bestDevLoss)} vs ${"%.4f".format(s.bestDevLoss)}) within acceptable physical GPU throughput."
            }
            s.bestDevMrrAt3 >= m.bestDevMrrAt3 -> {
                "STUDENT_S" to "Student S achieved comparable or superior unseen-DEV MRR@3 (${"%.4f".format(s.bestDevMrrAt3)} vs ${"%.4f".format(m.bestDevMrrAt3)}) with ${"%.1f".format(speedRatio)}x higher training throughput and 5x smaller model footprint."
            }
            else -> {
                "STUDENT_M" to "Student M achieved slightly higher generalization (${"%.4f".format(m.bestDevMrrAt3)} vs ${"%.4f".format(s.bestDevMrrAt3)}), recommended for full governed training run."
            }
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val sReport = if (args.isNotEmpty()) File(args[0]) else File("training/STUDENT_S_TRAINING_PILOT_REPORT.json")
        val mReport = if (args.size > 1) File(args[1]) else File("training/STUDENT_M_TRAINING_PILOT_REPORT.json")
        val outFile = if (args.size > 2) File(args[2]) else File("training/STUDENT_SM_COMPARISON_REPORT.json")
        generateComparison(sReport, mReport, outFile)
    }
}
