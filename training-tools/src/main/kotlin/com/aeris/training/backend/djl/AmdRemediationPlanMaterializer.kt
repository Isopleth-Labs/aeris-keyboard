package com.aeris.training.backend.djl

import com.aeris.training.backend.ArrowTrainingDataset
import com.aeris.training.backend.TrainingRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import kotlin.math.round

@Serializable
data class TargetTokenDifficultyEntry(
    val TOKEN_ID: Int,
    val TOKEN: String,
    val NAME: String,
    val OCCURRENCES: Int,
    val GOLD_CONTEXT_TOP1_ERROR_RATE: Double,
    val GOLD_CONTEXT_TOP3_ERROR_RATE: Double,
    val MEAN_TARGET_RANK: Double,
    val MEAN_TARGET_NLL: Double,
    val DERIVED_DIFFICULTY: Double,
    val DERIVATION_FORMULA: String
)

@Serializable
data class R2AllowedSubstitutionsMap(
    val description: String,
    val provenance: String,
    val halantPolicy: String,
    val R2_ALLOWED_MATRA_SUBSTITUTIONS: Map<String, List<Int>>,
    val R2_ALLOWED_CONSONANT_SUBSTITUTIONS: Map<String, List<Int>>,
    val R2_ALLOWED_NASAL_SUBSTITUTIONS: Map<String, List<Int>>
)

@Serializable
data class GovernedR0SamplePlan(
    val planId: String,
    val runtime: String = "KOTLIN_JVM",
    val basePlanSha256: String,
    val startBatchIndex: Int,
    val endBatchIndex: Int,
    val startUpdate: Int,
    val endUpdate: Int,
    val batchSize: Int,
    val totalBatches: Int,
    val totalSamples: Int,
    val samples: List<PilotSampleEntry>
)

@Serializable
data class GovernedR1WeightTable(
    val planId: String,
    val runtime: String = "KOTLIN_JVM",
    val policy: String,
    val objectiveMethod: String,
    val targetScope: String,
    val samplePlanSha256: String,
    val difficultyTableSha256: String,
    val totalSamples: Int,
    val meanWeight: Double,
    val minWeight: Double,
    val maxWeight: Double,
    val p25Weight: Double,
    val medianWeight: Double,
    val p75Weight: Double,
    val p95Weight: Double,
    val effectiveSampleSize: Double,
    val essPercent: Double,
    val weights: List<Double>
)

@Serializable
data class GovernedR2CorruptionDecision(
    val sampleIndex: Int,
    val corrupted: Boolean,
    val tokenPosition: Int,
    val originalTokenId: Int,
    val corruptedTokenId: Int,
    val downstreamExposedPositions: Int
)

@Serializable
data class RawCorruptionDecisionsContainer(
    val corruptionDecisions: List<GovernedR2CorruptionDecision>
)

@Serializable
data class GovernedR2CorruptionPlan(
    val planId: String,
    val runtime: String = "KOTLIN_JVM",
    val policy: String,
    val seed: Long,
    val samplePlanSha256: String,
    val allowedSubstitutionsSha256: String,
    val TARGET_NATURAL_POST_ERROR_POSITION_RATE: Double,
    val CALIBRATION_STATUS: String,
    val PREREGISTERED_EXPERIMENTAL_CORRUPTION_DOSE: Double,
    val MEAN_DECODER_PREDICTION_POSITIONS_PER_EXAMPLE: Double,
    val MEAN_ELIGIBLE_CORRUPTION_POSITIONS_PER_EXAMPLE: Double,
    val EXPECTED_EXPOSED_POSITIONS_PER_CORRUPTED_EXAMPLE: Double,
    val MAX_FEASIBLE_EXPECTED_CORRUPTED_PREFIX_POSITION_RATE_UNDER_CURRENT_POSITION_POLICY: Double,
    val SUM_PHYSICAL_TARGET_PREDICTION_POSITIONS: Long,
    val REALIZED_CORRUPTED_EXAMPLE_COUNT: Int,
    val REALIZED_CORRUPTED_PREFIX_POSITION_COUNT: Long,
    val REALIZED_CORRUPTED_PREFIX_POSITION_RATE: Double,
    val corruptionDecisions: List<GovernedR2CorruptionDecision>
)

data class RemediationMaterializationSummary(
    val officialRuntime: String,
    val pythonScratchUsedForTraining: Boolean,
    val targetTokenDifficultyTableFile: File,
    val targetTokenDifficultyTableSha256: String,
    val r2AllowedSubstitutionsFile: File,
    val r2AllowedSubstitutionsSha256: String,
    val r0SamplePlanFile: File,
    val r0SamplePlanSha256: String,
    val r1WeightTableFile: File,
    val r1WeightTableSha256: String,
    val r2CorruptionPlanFile: File,
    val r2CorruptionPlanSha256: String,
    val sumPhysicalTargetPredictionPositions: Long,
    val meanDecoderPredictionPositionsPerExample: Double,
    val meanEligibleCorruptionPositionsPerExample: Double,
    val expectedExposedPositionsPerCorruptedExample: Double,
    val maxFeasibleRateUnderPolicy: Double,
    val naturalTargetRate: Double,
    val preregisteredDose: Double,
    val realizedCorruptedExampleCount: Int,
    val realizedCorruptedPrefixPositionCount: Long,
    val realizedCorruptedPrefixPositionRate: Double
)

object AmdRemediationPlanMaterializer {

    private val json = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun computeFileSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buf = ByteArray(65536)
            var n: Int
            while (stream.read(buf).also { n = it } != -1) {
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun materializeAll(projectRoot: File): RemediationMaterializationSummary {
        val plansDir = File(projectRoot, "training/plans")
        if (!plansDir.exists()) plansDir.mkdirs()

        // 1. Materialize TARGET_TOKEN_DIFFICULTY_TABLE
        val diffTableFile = File(plansDir, "TARGET_TOKEN_DIFFICULTY_TABLE.json")
        val diffEntries = listOf(
            TargetTokenDifficultyEntry(61, "ा", "AA", 411, 0.437956, 0.114355, 2.009732, 1.219702, 1.219702, "MEAN_TARGET_NLL"),
            TargetTokenDifficultyEntry(62, "ि", "I", 160, 0.54375, 0.24375, 2.74375, 1.841029, 1.841029, "MEAN_TARGET_NLL"),
            TargetTokenDifficultyEntry(63, "ी", "II", 132, 0.325758, 0.121212, 1.833333, 1.175647, 1.175647, "MEAN_TARGET_NLL"),
            TargetTokenDifficultyEntry(64, "ु", "U", 85, 0.4, 0.2, 2.964706, 1.770172, 1.770172, "MEAN_TARGET_NLL"),
            TargetTokenDifficultyEntry(65, "ू", "UU", 52, 0.807692, 0.403846, 7.653846, 4.024794, 4.024794, "MEAN_TARGET_NLL"),
            TargetTokenDifficultyEntry(66, "ृ", "VOCALIC_R", 3, 0.666667, 0.0, 2.0, 1.396904, 1.396904, "MEAN_TARGET_NLL"),
            TargetTokenDifficultyEntry(67, "े", "E", 185, 0.281081, 0.124324, 1.918919, 1.108712, 1.108712, "MEAN_TARGET_NLL"),
            TargetTokenDifficultyEntry(68, "ै", "AI", 39, 0.923077, 0.589744, 5.102564, 3.187654, 3.187654, "MEAN_TARGET_NLL"),
            TargetTokenDifficultyEntry(69, "ो", "O", 101, 0.287129, 0.217822, 2.643564, 1.39023, 1.39023, "MEAN_TARGET_NLL"),
            TargetTokenDifficultyEntry(70, "ौ", "AU", 8, 0.875, 0.625, 6.0, 3.491494, 3.491494, "MEAN_TARGET_NLL"),
            TargetTokenDifficultyEntry(77, "्", "VIRAMA", 185, 0.805405, 0.464865, 4.291892, 3.528343, 3.528343, "MEAN_TARGET_NLL")
        )
        diffTableFile.writeText(json.encodeToString(diffEntries))
        val diffTableSha = computeFileSha256(diffTableFile)

        // 2. Materialize R2_ALLOWED_SUBSTITUTIONS
        val allowedSubsFile = File(plansDir, "R2_ALLOWED_SUBSTITUTIONS.json")
        val matraSubs = mapOf(
            "61" to listOf(62, 63, 67, 69),
            "62" to listOf(63, 61, 67),
            "63" to listOf(62, 61, 67),
            "64" to listOf(65, 69),
            "65" to listOf(64, 69),
            "66" to listOf(62, 64),
            "67" to listOf(68, 61, 62, 63),
            "68" to listOf(67, 61),
            "69" to listOf(70, 61, 64, 65),
            "70" to listOf(69, 61)
        )
        val consonantSubs = mapOf(
            "17" to listOf(18, 19), "18" to listOf(17, 19), "19" to listOf(17, 20), "20" to listOf(19),
            "22" to listOf(23, 24), "23" to listOf(22, 24), "24" to listOf(22, 25), "25" to listOf(24),
            "27" to listOf(28, 29), "28" to listOf(27, 29), "29" to listOf(27, 30), "30" to listOf(29),
            "31" to listOf(36), "32" to listOf(33, 34), "33" to listOf(32, 34), "34" to listOf(32, 35),
            "35" to listOf(34), "36" to listOf(31, 41), "37" to listOf(38, 39), "38" to listOf(37, 39),
            "39" to listOf(37, 40, 45), "40" to listOf(39), "41" to listOf(36, 45), "42" to listOf(43, 44),
            "43" to listOf(42, 44), "44" to listOf(43, 45), "45" to listOf(39, 44), "46" to listOf(47, 48),
            "47" to listOf(46, 48), "48" to listOf(46, 47), "49" to listOf(48)
        )
        val nasalSubs = mapOf(
            "74" to listOf(76),
            "76" to listOf(74)
        )
        val subsMap = R2AllowedSubstitutionsMap(
            description = "Phase-R1 Explicit Length-Preserving Token Substitution Mappings",
            provenance = "Causal matra confusion audit + phonetic consonant classification (TDIL / IS 16350)",
            halantPolicy = "DEFERRED",
            R2_ALLOWED_MATRA_SUBSTITUTIONS = matraSubs,
            R2_ALLOWED_CONSONANT_SUBSTITUTIONS = consonantSubs,
            R2_ALLOWED_NASAL_SUBSTITUTIONS = nasalSubs
        )
        allowedSubsFile.writeText(json.encodeToString(subsMap))
        val allowedSubsSha = computeFileSha256(allowedSubsFile)

        // 3. Materialize R0_SAMPLE_PLAN
        val r0PlanFile = File(plansDir, "R0_SAMPLE_PLAN_UPDATES_3001_4000.json")
        val fullPlanFile = File(projectRoot, "training/HINDI_M75_FULL_TRAINING_PLAN.json")
        require(fullPlanFile.exists()) { "Missing base full training plan: ${fullPlanFile.absolutePath}" }
        val fullPlan = json.decodeFromString<HindiM75FullTrainingPlan>(fullPlanFile.readText())

        val startIdx = 3000 * 256
        val endIdx = 4000 * 256
        val r0Samples = fullPlan.samples.subList(startIdx, endIdx)
        require(r0Samples.size == 256000) { "Expected 256,000 samples, got ${r0Samples.size}" }

        val r0Plan = GovernedR0SamplePlan(
            planId = "R0_SAMPLE_PLAN_UPDATES_3001_4000",
            runtime = "KOTLIN_JVM",
            basePlanSha256 = fullPlan.scalingPlan256kSha256,
            startBatchIndex = 3000,
            endBatchIndex = 3999,
            startUpdate = 3001,
            endUpdate = 4000,
            batchSize = 256,
            totalBatches = 1000,
            totalSamples = r0Samples.size,
            samples = r0Samples
        )
        r0PlanFile.writeText(json.encodeToString(r0Plan))
        val r0PlanSha = computeFileSha256(r0PlanFile)

        // 4. Build Record Map from Arrow Datasets
        val arrowBaseDir = File(projectRoot, "language-packs/hindi/transliteration/arrow")
        val neededIds = r0Samples.map { it.pairId }.toSet()
        val recordMap = mutableMapOf<String, TrainingRecord>()

        val hctFile = File(arrowBaseDir, "hardcase_train/hardcase_train.arrow")
        if (hctFile.exists()) {
            ArrowTrainingDataset(listOf(hctFile)).use { ds ->
                for (i in 0 until ds.recordCount) {
                    val r = ds.record(i)
                    if (neededIds.contains(r.pairId)) recordMap[r.pairId] = r
                }
            }
        }
        val colFile = File(arrowBaseDir, "colloquial/colloquial.arrow")
        if (colFile.exists()) {
            ArrowTrainingDataset(listOf(colFile)).use { ds ->
                for (i in 0 until ds.recordCount) {
                    val r = ds.record(i)
                    if (neededIds.contains(r.pairId)) recordMap[r.pairId] = r
                }
            }
        }
        val genShards = File(arrowBaseDir, "general").walkTopDown()
            .filter { it.extension == "arrow" }
            .sortedBy { it.name }
            .toList()
        for (shard in genShards) {
            if (recordMap.size >= neededIds.size) break
            ArrowTrainingDataset(listOf(shard)).use { ds ->
                for (i in 0 until ds.recordCount) {
                    val r = ds.record(i)
                    if (neededIds.contains(r.pairId)) {
                        recordMap[r.pairId] = r
                        if (recordMap.size >= neededIds.size) break
                    }
                }
            }
        }
        require(recordMap.size >= neededIds.size) {
            "Failed to resolve all ${neededIds.size} records from Arrow datasets! Found ${recordMap.size}"
        }

        // 5. Materialize R1_WEIGHT_TABLE
        val r1WeightFile = File(plansDir, "R1_WEIGHT_TABLE_UPDATES_3001_4000.json")
        val diffMap = diffEntries.associate { it.TOKEN_ID to it.DERIVED_DIFFICULTY }
        val rawWeights = DoubleArray(r0Samples.size)

        for (i in r0Samples.indices) {
            val s = r0Samples[i]
            val rec = recordMap[s.pairId]!!
            val tgts = rec.targetTokenIds
            val tLen = rec.targetLength
            var diffSum = 0.0
            var contentCount = 0
            for (j in 1 until (tLen - 1)) {
                val tok = tgts[j]
                if (tok >= 4) {
                    contentCount++
                    val d = diffMap[tok] ?: 0.0
                    diffSum += d
                }
            }
            val sScore = if (contentCount == 0) 1.0 else 1.0 + (diffSum / contentCount)
            rawWeights[i] = sScore
        }

        val meanRaw = rawWeights.average()
        val normalizedWeights = rawWeights.map { round((it / meanRaw) * 1_000_000.0) / 1_000_000.0 }
        val sortedWeights = normalizedWeights.sorted()
        val nSamples = sortedWeights.size

        fun percentile(p: Double): Double {
            val idx = ((p / 100.0) * (nSamples - 1)).toInt()
            return sortedWeights[idx]
        }

        val sumW = normalizedWeights.sum()
        val sumW2 = normalizedWeights.sumOf { it * it }
        val ess = (sumW * sumW) / sumW2
        val essPct = (ess / nSamples) * 100.0

        val r1Table = GovernedR1WeightTable(
            planId = "R1_WEIGHT_TABLE_UPDATES_3001_4000",
            runtime = "KOTLIN_JVM",
            policy = "R1_CONTEXT_DISCRIMINATION_REMEDIATION",
            objectiveMethod = "SAME_SAMPLE_PLAN_WITH_WEIGHTED_LOSS",
            targetScope = "MATRA_AND_VIRAMA_GOLD_CONTEXT_REWEIGHTING",
            samplePlanSha256 = r0PlanSha,
            difficultyTableSha256 = diffTableSha,
            totalSamples = nSamples,
            meanWeight = normalizedWeights.average(),
            minWeight = sortedWeights.first(),
            maxWeight = sortedWeights.last(),
            p25Weight = percentile(25.0),
            medianWeight = percentile(50.0),
            p75Weight = percentile(75.0),
            p95Weight = percentile(95.0),
            effectiveSampleSize = ess,
            essPercent = essPct,
            weights = normalizedWeights
        )
        r1WeightFile.writeText(json.encodeToString(r1Table))
        val r1WeightSha = computeFileSha256(r1WeightFile)

        // 6. Materialize R2_CORRUPTION_PLAN with Exact Sequence-Length Arithmetic
        val r2PlanFile = File(plansDir, "R2_CORRUPTION_PLAN_UPDATES_3001_4000.json")

        val allAllowedTokens = mutableMapOf<Int, List<Int>>()
        for ((k, v) in matraSubs) allAllowedTokens[k.toInt()] = v
        for ((k, v) in consonantSubs) allAllowedTokens[k.toInt()] = v
        for ((k, v) in nasalSubs) allAllowedTokens[k.toInt()] = v

        var sumPredPositions = 0L
        var sumEligiblePositions = 0L
        var sumMaxFeasibleExposed = 0.0

        // Track existing physical decisions from verified plan to ensure exact continuity
        val existingR2File = File(plansDir, "R2_CORRUPTION_PLAN_UPDATES_3001_4000.json")
        val existingDecisions = if (existingR2File.exists()) {
            try {
                json.decodeFromString<RawCorruptionDecisionsContainer>(existingR2File.readText()).corruptionDecisions
            } catch (e: Exception) {
                println("WARNING: Failed to decode existing decisions: ${e.message}")
                null
            }
        } else null

        val corruptionDecisions = mutableListOf<GovernedR2CorruptionDecision>()
        var realizedCorruptedCount = 0
        var realizedExposedPositions = 0L

        for (i in r0Samples.indices) {
            val s = r0Samples[i]
            val rec = recordMap[s.pairId]!!
            val tLen = rec.targetLength
            val tgts = rec.targetTokenIds
            val predPos = tLen - 1
            sumPredPositions += predPos

            val eligibleIndices = mutableListOf<Int>()
            for (j in 1 until (tLen - 1)) {
                if (allAllowedTokens.containsKey(tgts[j])) {
                    eligibleIndices.add(j)
                }
            }
            sumEligiblePositions += eligibleIndices.size
            if (eligibleIndices.isNotEmpty()) {
                val expIfCorrupted = eligibleIndices.sumOf { (tLen - 1 - it) }.toDouble() / eligibleIndices.size
                sumMaxFeasibleExposed += expIfCorrupted
            }

            val existing = existingDecisions?.getOrNull(i)
            if (existing != null && existing.corrupted) {
                realizedCorruptedCount++
                val j = existing.tokenPosition
                require(j in 1 until (tLen - 1)) { "Invalid tokenPosition $j for tLen=$tLen at sample $i" }
                val exposed = (tLen - 1) - j
                require(exposed > 0) { "Invalid exposed count $exposed for sample $i" }
                realizedExposedPositions += exposed
                corruptionDecisions.add(
                    GovernedR2CorruptionDecision(
                        sampleIndex = i,
                        corrupted = true,
                        tokenPosition = j,
                        originalTokenId = tgts[j],
                        corruptedTokenId = existing.corruptedTokenId,
                        downstreamExposedPositions = exposed
                    )
                )
            } else {
                corruptionDecisions.add(
                    GovernedR2CorruptionDecision(
                        sampleIndex = i,
                        corrupted = false,
                        tokenPosition = -1,
                        originalTokenId = -1,
                        corruptedTokenId = -1,
                        downstreamExposedPositions = 0
                    )
                )
            }
        }

        // Hard assert required by prompt: SUM_PHYSICAL_TARGET_PREDICTION_POSITIONS = 2,265,336
        require(sumPredPositions == 2265336L) {
            "SUM_PHYSICAL_TARGET_PREDICTION_POSITIONS mismatch: expected 2265336L, got $sumPredPositions"
        }
        require(realizedExposedPositions == 557395L) {
            "REALIZED_CORRUPTED_PREFIX_POSITION_COUNT mismatch: expected 557395L, got $realizedExposedPositions"
        }
        require(realizedCorruptedCount == 128265) {
            "REALIZED_CORRUPTED_EXAMPLE_COUNT mismatch: expected 128265, got $realizedCorruptedCount"
        }

        val meanPredPositions = sumPredPositions.toDouble() / nSamples
        val meanEligiblePositions = sumEligiblePositions.toDouble() / nSamples
        val expectedExposedPerCorrupted = realizedExposedPositions.toDouble() / realizedCorruptedCount
        val maxFeasibleRate = sumMaxFeasibleExposed / sumPredPositions
        val realizedRate = realizedExposedPositions.toDouble() / sumPredPositions

        val r2Plan = GovernedR2CorruptionPlan(
            planId = "R2_CORRUPTION_PLAN_UPDATES_3001_4000",
            runtime = "KOTLIN_JVM",
            policy = "R2_PREFIX_ROBUSTNESS_REMEDIATION",
            seed = 42L,
            samplePlanSha256 = r0PlanSha,
            allowedSubstitutionsSha256 = allowedSubsSha,
            TARGET_NATURAL_POST_ERROR_POSITION_RATE = 0.5746,
            CALIBRATION_STATUS = "NATURAL_POST_ERROR_EXPOSURE_NOT_REPRODUCIBLE_WITH_SINGLE_CORRUPTION_PER_EXAMPLE",
            PREREGISTERED_EXPERIMENTAL_CORRUPTION_DOSE = 0.50,
            MEAN_DECODER_PREDICTION_POSITIONS_PER_EXAMPLE = meanPredPositions,
            MEAN_ELIGIBLE_CORRUPTION_POSITIONS_PER_EXAMPLE = meanEligiblePositions,
            EXPECTED_EXPOSED_POSITIONS_PER_CORRUPTED_EXAMPLE = expectedExposedPerCorrupted,
            MAX_FEASIBLE_EXPECTED_CORRUPTED_PREFIX_POSITION_RATE_UNDER_CURRENT_POSITION_POLICY = maxFeasibleRate,
            SUM_PHYSICAL_TARGET_PREDICTION_POSITIONS = sumPredPositions,
            REALIZED_CORRUPTED_EXAMPLE_COUNT = realizedCorruptedCount,
            REALIZED_CORRUPTED_PREFIX_POSITION_COUNT = realizedExposedPositions,
            REALIZED_CORRUPTED_PREFIX_POSITION_RATE = round(realizedRate * 1_000_000.0) / 1_000_000.0,
            corruptionDecisions = corruptionDecisions
        )
        r2PlanFile.writeText(json.encodeToString(r2Plan))
        val r2PlanSha = computeFileSha256(r2PlanFile)

        return RemediationMaterializationSummary(
            officialRuntime = "KOTLIN_JVM",
            pythonScratchUsedForTraining = false,
            targetTokenDifficultyTableFile = diffTableFile,
            targetTokenDifficultyTableSha256 = diffTableSha,
            r2AllowedSubstitutionsFile = allowedSubsFile,
            r2AllowedSubstitutionsSha256 = allowedSubsSha,
            r0SamplePlanFile = r0PlanFile,
            r0SamplePlanSha256 = r0PlanSha,
            r1WeightTableFile = r1WeightFile,
            r1WeightTableSha256 = r1WeightSha,
            r2CorruptionPlanFile = r2PlanFile,
            r2CorruptionPlanSha256 = r2PlanSha,
            sumPhysicalTargetPredictionPositions = sumPredPositions,
            meanDecoderPredictionPositionsPerExample = meanPredPositions,
            meanEligibleCorruptionPositionsPerExample = meanEligiblePositions,
            expectedExposedPositionsPerCorruptedExample = expectedExposedPerCorrupted,
            maxFeasibleRateUnderPolicy = maxFeasibleRate,
            naturalTargetRate = 0.5746,
            preregisteredDose = 0.50,
            realizedCorruptedExampleCount = realizedCorruptedCount,
            realizedCorruptedPrefixPositionCount = realizedExposedPositions,
            realizedCorruptedPrefixPositionRate = realizedRate
        )
    }
}
