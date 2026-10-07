package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import ai.djl.training.tracker.Tracker
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.backend.ArrowTrainingDataset
import com.aeris.training.backend.ResumeCheckpointMetadata
import com.aeris.training.backend.TrainingRecord
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant
import java.util.Random
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.sqrt


/**
 * Aeris Hindi M7.5 Post-Anchor Refinement Experiment (Updates 3751..4250).
 *
 * Two Arms Only:
 * 1. R0_LR2E4_CONTROL: Step-down to constant LR 2e-4, WD=0, Clamp=[-1,1], pure teacher forcing.
 * 2. R3_PREFIX10_SHORT: Same identical samples and hyperparams, gentle prefix corruption (10%) on short targets (L <= 4).
 *
 * Frozen Baseline:
 * NEW_DEVELOPMENT_ANCHOR: R0_H3750_REP_E @ UPDATE_3750
 * DEVELOPMENT_DECODER: BOS_VIRAMA_MASK + ALPHA_0_0
 *
 * Evaluation:
 * UPDATE_4000: TRAJECTORY_ONLY
 * UPDATE_4250: POLICY_SELECTION_CHECKPOINT + Full Mechanism Diagnostics
 */

@Serializable
data class GovernedR3PrefixCorruptionPlan(
    val planId: String,
    val runtime: String = "KOTLIN_JVM",
    val policy: String = "GENTLE_PREFIX_CORRUPTION_10PCT_SHORT",
    val seed: Long = 42L,
    val samplePlanSha256: String,
    val allowedSubstitutionsSha256: String,
    val targetScope: String = "TARGET_NON_SPECIAL_LENGTH_LE_4",
    val TOTAL_EXAMPLES: Int = 128000,
    val SHORT_EXAMPLES_COUNT: Int,
    val ELIGIBLE_EXAMPLES: Int,
    val CORRUPTED_EXAMPLES: Int,
    val REALIZED_CORRUPTION_RATE: Double,
    val REALIZED_OVERALL_CORRUPTION_RATE: Double,
    val TOTAL_EXPOSED_POSITIONS: Long,
    val CORRUPTED_PREFIX_POSITIONS_HISTOGRAM: Map<Int, Int>,
    val corruptionDecisions: List<GovernedR2CorruptionDecision>
)

@Serializable
data class PostAnchorMechanismDiagnostics(
    val goldContextTargetTop1: Double,
    val goldContextTargetTop3: Double,
    val prefixRescueImprovementRate: Double,
    val postErrorMatraRankDegradation: Double,
    val postErrorConsonantRankDegradation: Double,
    val firstMismatchConsonant: Int = 0,
    val firstMismatchVirama: Int = 0,
    val firstMismatchMatra: Int = 0,
    val firstMismatchNasal: Int = 0,
    val firstMismatchEos: Int = 0,
    val firstMismatchOther: Int = 0
)

@Serializable
data class PostAnchorRefinementMetrics(
    val runId: String,
    val armType: String,
    val update: Int,
    val devLoss: Float,
    val beamMrrAt3: Double,
    val beamTop1Matches: Int,
    val beamTop1Accuracy: Double,
    val beamTop3ExactMatches: Int,
    val beamTop3Accuracy: Double,
    val greedyCodePointCer: Double,
    val beamCodePointCer: Double,
    val greedyTop1Matches: Int,
    val greedyTop1Accuracy: Double,
    val isStable: Boolean,
    val checkpointPath: String,
    val mechanismDiagnostics: PostAnchorMechanismDiagnostics? = null
)

@Serializable
data class PostAnchorQualityKeyComparison(
    val comparatorName: String = "QUALITY_KEY = (BEAM_MRR_AT_3, BEAM_TOP1, BEAM_TOP3, -BEAM_CER, -DEV_LOSS)",
    val anchorBaseline3750: Map<String, Double>,
    val control4250: Map<String, Double>,
    val r3Prefix10Short4250: Map<String, Double>,
    val r3VsControlDeltas: Map<String, Double>,
    val r3VsBaselineDeltas: Map<String, Double>,
    val controlVsBaselineDeltas: Map<String, Double>,
    val lexicographicWinner: String,
    val screenVerdict: String
)

@Serializable
data class PostAnchorCorruptionAccounting(
    val totalSampleExposures: Int = 128000,
    val shortExamplesCount: Int,
    val eligibleExamplesCount: Int,
    val corruptedExamplesCount: Int,
    val realizedEligibleCorruptionRate: Double,
    val realizedOverallCorruptionRate: Double,
    val totalExposedPrefixPositions: Long,
    val corruptedPrefixPositionsHistogram: Map<Int, Int>,
    val sampleIdentityAssertion: String,
    val samplePlanSha256: String,
    val corruptionPlanSha256: String,
    val allowedSubstitutionsSha256: String
)

@Serializable
data class PostAnchorRefinementReport(
    val generatedAt: String,
    val baseAnchor: String = "R0_H3750_REP_E @ UPDATE_3750",
    val decoderPolicy: String = "BOS_VIRAMA_MASK + ALPHA_0_0",
    val trainingHorizon: String = "UPDATE_3751..4250 (500 updates / 128,000 examples)",
    val arms: List<String> = listOf("R0_LR2E4_CONTROL", "R3_PREFIX10_SHORT"),
    val corruptionAccounting: PostAnchorCorruptionAccounting,
    val runMetrics: Map<String, List<PostAnchorRefinementMetrics>>,
    val qualityKeyComparison: PostAnchorQualityKeyComparison,
    val screenVerdict: String,
    val executionSummary: Map<String, String>
)

object AmdPostAnchorRefinementOptimizerPolicy {
    const val POLICY_NAME: String = "CONSTANT_LR2E4_WD0"
    const val TARGET_LR: Float = 2e-4f
    const val TARGET_GLOBAL_WD: Float = 0.0f
    const val EXPECTED_CLIP_GRAD: Float = 1.0f

    fun applyPolicy(backend: DjlPytorchTrainingBackend) {
        backend.optimizer.overrideGlobalWeightDecay(TARGET_GLOBAL_WD)
        backend.optimizer.clearPerParameterWeightDecay()
        backend.optimizer.overrideLearningRateTracker(Tracker.fixed(TARGET_LR))
    }

    fun assertEffectiveOptimizerPolicyOrThrow(backend: DjlPytorchTrainingBackend) {
        val adam = backend.optimizer
        val sampleLr = adam.learningRateTracker.getNewValue("probe_param", 3751)
        val globalWd = adam.activeGlobalWeightDecay
        val perParamMap = adam.getAllParameterWeightDecays()
        val nonZeroParamWdCount = perParamMap.count { it.value != 0.0f }
        val clip = adam.activeClipGrad

        println("Optimizer Introspection (Post-Anchor Refinement):")
        println("  POLICY_NAME:                             $POLICY_NAME")
        println("  EFFECTIVE_LR:                            $sampleLr (TARGET: $TARGET_LR)")
        println("  EFFECTIVE_GLOBAL_WEIGHT_DECAY:           $globalWd (TARGET: $TARGET_GLOBAL_WD)")
        println("  PER_PARAMETER_WEIGHT_DECAY_NONZERO_COUNT: $nonZeroParamWdCount")
        println("  GRADIENT_CLAMP_MODE:                     COORDINATE_WISE")
        println("  GRADIENT_CLAMP_BOUNDS:                   [${-clip}, $clip]")

        require(sampleLr == TARGET_LR) {
            "EFFECTIVE_LR assertion failed: expected $TARGET_LR, got $sampleLr"
        }
        require(globalWd == TARGET_GLOBAL_WD) {
            "EFFECTIVE_GLOBAL_WEIGHT_DECAY assertion failed: expected $TARGET_GLOBAL_WD, got $globalWd"
        }
        require(nonZeroParamWdCount == 0) {
            "PER_PARAMETER_WEIGHT_DECAY_NONZERO_COUNT assertion failed: got $nonZeroParamWdCount"
        }
        require(clip == EXPECTED_CLIP_GRAD) {
            "GRADIENT_CLAMP assertion failed: expected $EXPECTED_CLIP_GRAD, got $clip"
        }
    }
}

object AmdPostAnchorRefinementRunner {

    private val json = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    const val START_UPDATE = 3751
    const val END_UPDATE = 4250
    const val TOTAL_UPDATES = 500
    const val BATCH_SIZE = 256
    const val TOTAL_SAMPLES = 128000 // 500 * 256
    const val PAD_TOKEN_ID = 0
    const val BOS_TOKEN_ID = 1
    const val EOS_TOKEN_ID = 2

    val CADENCE_UPDATES = listOf(4000, 4250)

    const val BASE_MODEL_SHA = "4ecf4362efce18afecf296205afeb661e8a5000146ffe5f7ef4963f2a5f4c5f1"
    const val BASE_MANIFEST_SHA = "0be835d4b0c67b9d2445f938fb7f92926dbac69e4fd63978e9c8a0192edbe1dd"
    const val BASE_TENSORS_SHA = "4a6335c6ca4c7a2e347d081652c7fdf6ca130436a1f3bbe49220df194e240412"
    const val BASE_META_SHA = "6af4cbfa12c9bcf528a82a084e1a70b3c7dcf6bc536be641b4bf4d5a8194d24f"

    fun sha256OfFile(file: File): String {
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

    // ─── 1. SAMPLE PLAN & CORRUPTION PLAN MATERIALIZATION ───

    fun materializePlans(rootDir: File): Triple<GovernedR0SamplePlan, GovernedR3PrefixCorruptionPlan, PostAnchorCorruptionAccounting> {
        val plansDir = File(rootDir, "training/plans")
        if (!plansDir.exists()) plansDir.mkdirs()

        // 1.1 Materialize R0 Sample Plan (Updates 3751..4250, exactly Batches 3750..4249)
        val fullPlanFile = File(rootDir, "training/HINDI_M75_FULL_TRAINING_PLAN.json")
        require(fullPlanFile.exists()) { "Missing full training plan: ${fullPlanFile.absolutePath}" }
        val fullPlan = json.decodeFromString<HindiM75FullTrainingPlan>(fullPlanFile.readText())

        val startIdx = 3750 * BATCH_SIZE // 960,000
        val endIdx = 4250 * BATCH_SIZE   // 1,088,000
        val sliceSamples = fullPlan.samples.subList(startIdx, endIdx)
        require(sliceSamples.size == TOTAL_SAMPLES) { "Expected $TOTAL_SAMPLES samples, got ${sliceSamples.size}" }

        val r0PlanFile = File(plansDir, "R0_SAMPLE_PLAN_UPDATES_3751_4250.json")
        val r0Plan = GovernedR0SamplePlan(
            planId = "R0_SAMPLE_PLAN_UPDATES_3751_4250",
            runtime = "KOTLIN_JVM",
            basePlanSha256 = fullPlan.scalingPlan256kSha256,
            startBatchIndex = 3750,
            endBatchIndex = 4249,
            startUpdate = START_UPDATE,
            endUpdate = END_UPDATE,
            batchSize = BATCH_SIZE,
            totalBatches = TOTAL_UPDATES,
            totalSamples = TOTAL_SAMPLES,
            samples = sliceSamples
        )
        r0PlanFile.writeText(json.encodeToString(r0Plan))
        val r0PlanSha = sha256OfFile(r0PlanFile)
        println("Materialized R0 Sample Plan: ${r0PlanFile.name} (SHA: $r0PlanSha)")

        // 1.2 Load Allowed Substitutions Map
        val allowedSubsFile = File(plansDir, "R2_ALLOWED_SUBSTITUTIONS.json")
        require(allowedSubsFile.exists()) { "Missing allowed substitutions file: ${allowedSubsFile.absolutePath}" }
        val allowedSubsSha = sha256OfFile(allowedSubsFile)
        val subsObj = json.decodeFromString<R2AllowedSubstitutionsMap>(allowedSubsFile.readText())

        val allAllowedTokens = mutableMapOf<Int, List<Int>>()
        for ((k, v) in subsObj.R2_ALLOWED_MATRA_SUBSTITUTIONS) allAllowedTokens[k.toInt()] = v
        for ((k, v) in subsObj.R2_ALLOWED_CONSONANT_SUBSTITUTIONS) allAllowedTokens[k.toInt()] = v
        for ((k, v) in subsObj.R2_ALLOWED_NASAL_SUBSTITUTIONS) allAllowedTokens[k.toInt()] = v

        // 1.3 Build Record Map from Balanced Arrow Union
        val arrowDir = File(rootDir, "language-packs/hindi/transliteration/arrow")
        val recordMap = AmdRemediation6RunsRunner.buildRecordMap(sliceSamples, arrowDir)
        println("Resolved all ${sliceSamples.size} records from Arrow datasets")

        // 1.4 Identify Eligible Examples (target non-special length <= 4)
        // target non-special length = targetLength - 2 <= 4
        val eligibleSampleIndices = mutableListOf<Int>()
        var shortExamplesCount = 0

        for (i in sliceSamples.indices) {
            val s = sliceSamples[i]
            val rec = recordMap[s.pairId] ?: error("Missing record for ${s.pairId}")
            val tLen = rec.targetLength
            val tgts = rec.targetTokenIds
            val nonSpecialLen = tLen - 2

            if (nonSpecialLen <= 4) {
                shortExamplesCount++
                val hasAllowedSub = (1 until (tLen - 1)).any { j -> allAllowedTokens.containsKey(tgts[j]) }
                if (hasAllowedSub) {
                    eligibleSampleIndices.add(i)
                }
            }
        }

        println("Short Examples (non-special len <= 4): $shortExamplesCount")
        println("Eligible Examples (with valid substitution): ${eligibleSampleIndices.size}")

        // 1.5 Deterministic Selection of Exactly 10%
        // Target: round(eligibleCount * 0.10)
        val targetCorruptCount = Math.round(eligibleSampleIndices.size * 0.10).toInt()
        val rng = Random(42L)
        val shuffledIndices = eligibleSampleIndices.toMutableList()
        // Deterministic Fisher-Yates shuffle
        for (i in shuffledIndices.indices.reversed()) {
            val j = rng.nextInt(i + 1)
            val tmp = shuffledIndices[i]
            shuffledIndices[i] = shuffledIndices[j]
            shuffledIndices[j] = tmp
        }

        val selectedSet = shuffledIndices.take(targetCorruptCount).toSet()
        require(selectedSet.size == targetCorruptCount) { "Selected count mismatch: ${selectedSet.size} vs $targetCorruptCount" }

        // Use independent seed for position and replacement selection to ensure strict reproducibility
        val rngChoice = Random(42L + 1)
        val corruptionDecisions = mutableListOf<GovernedR2CorruptionDecision>()
        var totalExposedPositions = 0L
        val positionHistogram = mutableMapOf<Int, Int>()

        for (i in sliceSamples.indices) {
            val s = sliceSamples[i]
            val rec = recordMap[s.pairId]!!
            val tLen = rec.targetLength
            val tgts = rec.targetTokenIds

            if (selectedSet.contains(i)) {
                val eligiblePositions = (1 until (tLen - 1)).filter { j -> allAllowedTokens.containsKey(tgts[j]) }
                require(eligiblePositions.isNotEmpty()) { "Selected sample $i has no eligible positions!" }

                val pos = if (eligiblePositions.size == 1) eligiblePositions[0] else eligiblePositions[rngChoice.nextInt(eligiblePositions.size)]
                val origTok = tgts[pos]
                val allowedReplacements = allAllowedTokens[origTok] ?: error("Missing replacements for $origTok")
                val repTok = if (allowedReplacements.size == 1) allowedReplacements[0] else allowedReplacements[rngChoice.nextInt(allowedReplacements.size)]

                val exposed = (tLen - 1) - pos
                totalExposedPositions += exposed
                positionHistogram[pos] = (positionHistogram[pos] ?: 0) + 1

                corruptionDecisions.add(
                    GovernedR2CorruptionDecision(
                        sampleIndex = i,
                        corrupted = true,
                        tokenPosition = pos,
                        originalTokenId = origTok,
                        corruptedTokenId = repTok,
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

        require(corruptionDecisions.size == TOTAL_SAMPLES) { "Decisions size mismatch" }
        val realizedCorruptedCount = corruptionDecisions.count { it.corrupted }
        require(realizedCorruptedCount == targetCorruptCount) { "Corrupted count mismatch: $realizedCorruptedCount vs $targetCorruptCount" }

        val realizedRate = realizedCorruptedCount.toDouble() / eligibleSampleIndices.size
        val overallRate = realizedCorruptedCount.toDouble() / TOTAL_SAMPLES

        val r3PlanFile = File(plansDir, "R3_PREFIX10_SHORT_CORRUPTION_PLAN_UPDATES_3751_4250.json")
        val r3Plan = GovernedR3PrefixCorruptionPlan(
            planId = "R3_PREFIX10_SHORT_CORRUPTION_PLAN_UPDATES_3751_4250",
            runtime = "KOTLIN_JVM",
            policy = "GENTLE_PREFIX_CORRUPTION_10PCT_SHORT",
            seed = 42L,
            samplePlanSha256 = r0PlanSha,
            allowedSubstitutionsSha256 = allowedSubsSha,
            targetScope = "TARGET_NON_SPECIAL_LENGTH_LE_4",
            TOTAL_EXAMPLES = TOTAL_SAMPLES,
            SHORT_EXAMPLES_COUNT = shortExamplesCount,
            ELIGIBLE_EXAMPLES = eligibleSampleIndices.size,
            CORRUPTED_EXAMPLES = realizedCorruptedCount,
            REALIZED_CORRUPTION_RATE = realizedRate,
            REALIZED_OVERALL_CORRUPTION_RATE = overallRate,
            TOTAL_EXPOSED_POSITIONS = totalExposedPositions,
            CORRUPTED_PREFIX_POSITIONS_HISTOGRAM = positionHistogram,
            corruptionDecisions = corruptionDecisions
        )
        r3PlanFile.writeText(json.encodeToString(r3Plan))
        val r3PlanSha = sha256OfFile(r3PlanFile)
        println("Materialized R3 Corruption Plan: ${r3PlanFile.name} (SHA: $r3PlanSha)")

        val accounting = PostAnchorCorruptionAccounting(
            totalSampleExposures = TOTAL_SAMPLES,
            shortExamplesCount = shortExamplesCount,
            eligibleExamplesCount = eligibleSampleIndices.size,
            corruptedExamplesCount = realizedCorruptedCount,
            realizedEligibleCorruptionRate = realizedRate,
            realizedOverallCorruptionRate = overallRate,
            totalExposedPrefixPositions = totalExposedPositions,
            corruptedPrefixPositionsHistogram = positionHistogram,
            sampleIdentityAssertion = "CONTROL_SAMPLE_PLAN == INTERVENTION_SAMPLE_PLAN = PASS",
            samplePlanSha256 = r0PlanSha,
            corruptionPlanSha256 = r3PlanSha,
            allowedSubstitutionsSha256 = allowedSubsSha
        )

        return Triple(r0Plan, r3Plan, accounting)
    }

    // ─── 2. PREFLIGHT VERIFICATION ───

    fun runPreflightVerification(rootDir: File, includeSmokeTest: Boolean = true) {
        println("==========================================================================")
        println("POST-ANCHOR REFINEMENT PREFLIGHT INTEGRITY ASSERTION (UPDATES 3751..4250)")
        println("Base Checkpoint: R0_H3750_REP_E @ UPDATE_3750")
        println("Optimizer: CONSTANT_LR2E4_WD0 (LR=2e-4, WD=0, Clamp=[-1, 1])")
        println("Plumbing: OPTIMIZED_V1 (Prefetch Workers: 1)")
        println("==========================================================================")

        val cpDir = File(rootDir, "training/checkpoints/horizon_3750_confirmation/R0_H3750_REP_E/checkpoint_step_3750")
        val modelFile = File(cpDir, "step_3750_checkpoint_model/model-0000.params")
        val manifestFile = File(cpDir, "step_3750_checkpoint_optimizer_manifest.json")
        val tensorsFile = File(cpDir, "step_3750_checkpoint_optimizer_tensors.ndlist")
        val metaFile = File(cpDir, "step_3750_checkpoint_meta.json")

        require(modelFile.exists()) { "Missing model file: ${modelFile.absolutePath}" }
        require(manifestFile.exists()) { "Missing manifest file: ${manifestFile.absolutePath}" }
        require(tensorsFile.exists()) { "Missing tensors file: ${tensorsFile.absolutePath}" }
        require(metaFile.exists()) { "Missing meta file: ${metaFile.absolutePath}" }

        val modelSha = sha256OfFile(modelFile)
        val manifestSha = sha256OfFile(manifestFile)
        val tensorsSha = sha256OfFile(tensorsFile)
        val metaSha = sha256OfFile(metaFile)

        require(modelSha == BASE_MODEL_SHA) { "Model SHA mismatch: expected $BASE_MODEL_SHA, got $modelSha" }
        require(manifestSha == BASE_MANIFEST_SHA) { "Manifest SHA mismatch: expected $BASE_MANIFEST_SHA, got $manifestSha" }
        require(tensorsSha == BASE_TENSORS_SHA) { "Tensors SHA mismatch: expected $BASE_TENSORS_SHA, got $tensorsSha" }
        require(metaSha == BASE_META_SHA) { "Meta SHA mismatch: expected $BASE_META_SHA, got $metaSha" }

        println("  Base Checkpoint Authority Hashes: 100% MATCH")
        println("    MODEL_SHA:    $modelSha")
        println("    MANIFEST_SHA: $manifestSha")
        println("    TENSORS_SHA:  $tensorsSha")
        println("    META_SHA:     $metaSha")

        // Materialize plans and assert sample identity
        val (samplePlan, corruptionPlan, accounting) = materializePlans(rootDir)
        require(samplePlan.totalSamples == TOTAL_SAMPLES) { "Total samples assertion failed: ${samplePlan.totalSamples}" }
        require(corruptionPlan.corruptionDecisions.size == TOTAL_SAMPLES) { "Corruption decisions size mismatch" }
        println("  SAMPLE_IDENTITY_ASSERTION: CONTROL_SAMPLE_PLAN == INTERVENTION_SAMPLE_PLAN = PASS")

        // Introspect optimizer configuration on CPU
        println("\nAsserting optimizer policy on CPU instance...")
        val backendCpu = DjlPytorchTrainingBackend()
        backendCpu.initialize(TransformerConfig.STUDENT_M75_BASELINE, "cpu", 42L, 2e-4, PAD_TOKEN_ID)
        backendCpu.loadResumeCheckpoint(File(cpDir, "step_3750_checkpoint"))
        AmdPostAnchorRefinementOptimizerPolicy.applyPolicy(backendCpu)
        AmdPostAnchorRefinementOptimizerPolicy.assertEffectiveOptimizerPolicyOrThrow(backendCpu)
        backendCpu.close()

        // Bounded 5-update optimizer smoke test on GPU (integrity only)
        if (includeSmokeTest) {
            println("\nRunning 5-update optimizer smoke test on GPU...")
            val backendSmoke = DjlPytorchTrainingBackend()
            backendSmoke.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 2e-4, PAD_TOKEN_ID)
            backendSmoke.loadResumeCheckpoint(File(cpDir, "step_3750_checkpoint"))
            AmdPostAnchorRefinementOptimizerPolicy.applyPolicy(backendSmoke)
            AmdPostAnchorRefinementOptimizerPolicy.assertEffectiveOptimizerPolicyOrThrow(backendSmoke)

            val arrowDir = File(rootDir, "language-packs/hindi/transliteration/arrow")
            val smokeSamples = samplePlan.samples.subList(0, 5 * BATCH_SIZE)
            val recordMap = AmdRemediation6RunsRunner.buildRecordMap(smokeSamples, arrowDir)
            val smokeRecords = Array(smokeSamples.size) { i ->
                recordMap[smokeSamples[i].pairId] ?: error("Missing record for ${smokeSamples[i].pairId}")
            }

            val startBackendStep = backendSmoke.globalStep
            val probeParam = backendSmoke.getCanonicalParameters().first()
            val startOptimizerStep = backendSmoke.optimizer.getUpdateCount(probeParam)
            require(startBackendStep == 3750L) { "Expected start backend step 3750, got $startBackendStep" }
            require(startOptimizerStep == 3750) { "Expected start optimizer step 3750, got $startOptimizerStep" }

            for (step in 0 until 5) {
                val prepared = AmdOptimizedExecutionPlumbing.formatBatchDirect(
                    step, smokeRecords, null, null
                )
                val loss = AmdOptimizedExecutionPlumbing.trainPreparedBatch(backendSmoke, prepared, syncLoss = true)
                require(loss != null && !loss.isNaN() && !loss.isInfinite()) { "Non-finite smoke loss: $loss" }
            }

            val endBackendStep = backendSmoke.globalStep
            val endOptimizerStep = backendSmoke.optimizer.getUpdateCount(probeParam)
            require(endBackendStep == 3755L) { "Expected end backend step 3755, got $endBackendStep" }
            require(endOptimizerStep == 3755) { "Expected end optimizer step 3755, got $endOptimizerStep" }

            backendSmoke.close()
            println("  BACKEND_GLOBAL_STEP: 3750 -> 3755 (PASS)")
            println("  OPTIMIZER_STEP:      3750 -> 3755 (PASS)")
            println("  BACKEND_OPTIMIZER_STEP_LOCKSTEP = PASS")
            println("  DOUBLE_STEP_INCREMENT_DETECTED = FALSE")
        }

        println("==========================================================================")
        println("PREFLIGHT STATUS: 100% PASS - READY FOR SEQUENTIAL ARM EXECUTION")
        println("==========================================================================")
    }

    // ─── 3. SINGLE ARM EXECUTION WORKER ───

    fun executeArmWorker(
        rootDir: File,
        runId: String,
        outDir: File,
        isIntervention: Boolean
    ) {
        println("==========================================================================")
        println("AERIS POST-ANCHOR WORKER: $runId")
        println("Horizon: $START_UPDATE..$END_UPDATE (500 updates) | Intervention: $isIntervention")
        println("PID: ${ProcessHandle.current().pid()}")
        println("==========================================================================")

        val baseCpDir = File(rootDir, "training/checkpoints/horizon_3750_confirmation/R0_H3750_REP_E/checkpoint_step_3750")
        val basePrefix = File(baseCpDir, "step_3750_checkpoint")

        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 2e-4, PAD_TOKEN_ID)
        backend.loadResumeCheckpoint(basePrefix)
        AmdPostAnchorRefinementOptimizerPolicy.applyPolicy(backend)
        AmdPostAnchorRefinementOptimizerPolicy.assertEffectiveOptimizerPolicyOrThrow(backend)

        val loadedStep = backend.globalStep
        require(loadedStep == 3750L) { "Expected loaded step 3750, got $loadedStep" }
        println("  Loaded base checkpoint state @ step $loadedStep")

        // Load authoritative sample plan (same for both arms)
        val plansDir = File(rootDir, "training/plans")
        val r0PlanFile = File(plansDir, "R0_SAMPLE_PLAN_UPDATES_3751_4250.json")
        val samplePlan = json.decodeFromString<GovernedR0SamplePlan>(r0PlanFile.readText())
        require(samplePlan.totalSamples == TOTAL_SAMPLES) { "Sample plan totalSamples mismatch" }

        // If intervention, load R3 corruption plan
        val corruptionDecisions: List<GovernedR2CorruptionDecision>? = if (isIntervention) {
            val r3File = File(plansDir, "R3_PREFIX10_SHORT_CORRUPTION_PLAN_UPDATES_3751_4250.json")
            val r3Plan = json.decodeFromString<GovernedR3PrefixCorruptionPlan>(r3File.readText())
            require(r3Plan.corruptionDecisions.size == TOTAL_SAMPLES) { "Corruption decisions size mismatch" }
            println("  Loaded R3 corruption decisions: ${r3Plan.CORRUPTED_EXAMPLES} corrupted examples")
            r3Plan.corruptionDecisions
        } else {
            null
        }

        // Pre-resolve Arrow records
        val arrowDir = File(rootDir, "language-packs/hindi/transliteration/arrow")
        val recordMap = AmdRemediation6RunsRunner.buildRecordMap(samplePlan.samples, arrowDir)
        println("  Pre-resolving $TOTAL_SAMPLES sample plan records into contiguous array...")
        val resolvedRecords = Array(TOTAL_SAMPLES) { i ->
            recordMap[samplePlan.samples[i].pairId] ?: error("Missing record for ${samplePlan.samples[i].pairId}")
        }

        // Bounded asynchronous prefetch queue
        val queue = ArrayBlockingQueue<PreparedBatch>(AmdOptimizedExecutionPlumbing.PREFETCH_QUEUE_CAPACITY)
        val stopSignal = AtomicBoolean(false)
        val prefetchWorker = thread(start = true, name = "AmdPrefetchWorker-$runId", isDaemon = true) {
            var bIdx = 0
            while (!stopSignal.get() && bIdx < TOTAL_UPDATES) {
                val prepared = AmdOptimizedExecutionPlumbing.formatBatchDirect(
                    bIdx, resolvedRecords, null, corruptionDecisions
                )
                try {
                    while (!stopSignal.get() && !queue.offer(prepared, 100, TimeUnit.MILLISECONDS)) {
                        // wait
                    }
                } catch (e: InterruptedException) {
                    break
                }
                bIdx++
            }
        }

        val cadenceMetricsList = mutableListOf<PostAnchorRefinementMetrics>()
        var lastSyncedLoss = 0.0f
        val tTrainStart = System.currentTimeMillis()

        try {
            for (update in START_UPDATE..END_UPDATE) {
                val syncThisStep = (update == START_UPDATE) || (update % 50 == 0) || CADENCE_UPDATES.contains(update)

                val prepared = queue.poll(10, TimeUnit.SECONDS)
                    ?: error("[$runId] Prefetch queue starved at update $update")

                val batchLoss = AmdOptimizedExecutionPlumbing.trainPreparedBatch(
                    backend, prepared, syncLoss = syncThisStep
                )

                if (syncThisStep) {
                    require(batchLoss != null && !batchLoss.isNaN() && !batchLoss.isInfinite()) {
                        "[$runId] CRITICAL HARD FAILURE: Non-finite loss at update $update: $batchLoss"
                    }
                    lastSyncedLoss = batchLoss
                    if (update % 50 == 0 || update == START_UPDATE) {
                        println("  [$runId] Update $update/$END_UPDATE | Loss=${"%.4f".format(batchLoss)}")
                    }
                }

                if (CADENCE_UPDATES.contains(update)) {
                    val cpDir = File(outDir, "checkpoint_step_$update")
                    cpDir.mkdirs()
                    val cpPrefix = File(cpDir, "step_${update}_checkpoint")

                    val meta = ResumeCheckpointMetadata(
                        globalStep = update.toLong(),
                        epoch = 1,
                        randomSeed = 42L,
                        mixtureSamplerState = "{}",
                        learningRate = 2e-4,
                        trainingConfigHash = "aeris_hindi_student_m75_post_anchor_refinement",
                        datasetHashes = mapOf("r0PlanSha" to sha256OfFile(r0PlanFile)),
                        tokenizerHash = "tok_hindi"
                    )

                    backend.saveResumeCheckpoint(cpPrefix, meta)

                    val includeDiag = (update == 4250)
                    println("  [$runId] Update $update serialized. Evaluating on CANONICAL_DEV_519_ONLY (includeDiagnostics=$includeDiag)...")
                    val evalOutFile = File(outDir, "eval_${update}.json")
                    val exitCode = spawnSubprocess(
                        rootDir,
                        "--run-eval",
                        listOf(cpPrefix.absolutePath, "$runId@$update", evalOutFile.absolutePath, if (isIntervention) "R3_PREFIX10_SHORT" else "R0_LR2E4_CONTROL", includeDiag.toString())
                    )
                    require(exitCode == 0) { "Evaluator subprocess failed for $runId at update $update" }

                    val evalMetrics = json.decodeFromString<PostAnchorRefinementMetrics>(evalOutFile.readText())
                    cadenceMetricsList.add(evalMetrics)

                    val diagStr = if (evalMetrics.mechanismDiagnostics != null) {
                        val d = evalMetrics.mechanismDiagnostics
                        " | FirstMisCons=${d.firstMismatchConsonant} | FirstMisVir=${d.firstMismatchVirama} | FirstMisMat=${d.firstMismatchMatra} | RescueRate=${"%.3f".format(d.prefixRescueImprovementRate)}"
                    } else ""
                    val curLoss = batchLoss ?: lastSyncedLoss
                    println("  [$runId] Update $update | Loss=${"%.4f".format(curLoss)} | DEV_LOSS=${"%.4f".format(evalMetrics.devLoss)} | BEAM_MRR_AT_3=${"%.4f".format(evalMetrics.beamMrrAt3)} | BEAM_TOP1=${evalMetrics.beamTop1Matches}/519 | BEAM_TOP3=${evalMetrics.beamTop3ExactMatches}/519 | GREEDY_TOP1=${evalMetrics.greedyTop1Matches}/519 | BEAM_CER=${"%.4f".format(evalMetrics.beamCodePointCer)}$diagStr")
                }
            }
        } finally {
            stopSignal.set(true)
            prefetchWorker.join(1500)
        }

        backend.close()
        val totalSecs = (System.currentTimeMillis() - tTrainStart) / 1000.0
        val resultFile = File(outDir, "${runId}_metrics.json")
        resultFile.writeText(json.encodeToString(cadenceMetricsList))
        println("[$runId] COMPLETED in ${"%.1f".format(totalSecs)}s. Saved: ${resultFile.absolutePath}")
    }

    // ─── 4. EVALUATOR SUBPROCESS ───

    fun executeExternalDevEvaluation(
        rootDir: File,
        checkpointPath: String,
        evalId: String,
        outJsonPath: String,
        armType: String,
        includeDiagnostics: Boolean
    ) {
        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val devExamples = AmdDevEvaluator.loadDevSet(devFile)
        require(devExamples.size == 519) { "Expected 519 DEV examples, got ${devExamples.size}" }

        val cpPrefix = File(checkpointPath)
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 2e-4, PAD_TOKEN_ID)
        backend.loadResumeCheckpoint(cpPrefix)

        val devLoss = AmdGeneralizationFailureAuditor.computeDevLoss(backend, devExamples)
        // Note: evaluateDecoding uses CanonicalAutoregressiveDecoder defaults: maskBosVirama=true, lengthPenaltyAlpha=0.0
        val greedySummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, backend.rootManager, devExamples, "GREEDY")
        val beamSummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, backend.rootManager, devExamples, "BEAM_WIDTH_3")

        val diagMetrics = if (includeDiagnostics) {
            computeDetailedMechanismDiagnostics(backend, devExamples, backend.rootManager)
        } else null

        backend.close()

        val parts = evalId.split("@")
        val updateNum = if (parts.size >= 2) parts[1].toIntOrNull() ?: 4250 else 4250
        val isStable = !devLoss.isNaN() && !devLoss.isInfinite() && devLoss <= 2.500f && beamSummary.top1Matches > 0 && beamSummary.mrrAt3 > 0.0

        val record = PostAnchorRefinementMetrics(
            runId = parts[0],
            armType = armType,
            update = updateNum,
            devLoss = devLoss,
            beamMrrAt3 = beamSummary.mrrAt3,
            beamTop1Matches = beamSummary.top1Matches,
            beamTop1Accuracy = beamSummary.top1Accuracy,
            beamTop3ExactMatches = beamSummary.top3ExactMatches,
            beamTop3Accuracy = beamSummary.top3Accuracy,
            greedyCodePointCer = greedySummary.codePointCer,
            beamCodePointCer = beamSummary.codePointCer,
            greedyTop1Matches = greedySummary.top1Matches,
            greedyTop1Accuracy = greedySummary.top1Accuracy,
            isStable = isStable,
            checkpointPath = checkpointPath,
            mechanismDiagnostics = diagMetrics
        )

        val outFile = File(outJsonPath)
        outFile.parentFile.mkdirs()
        outFile.writeText(json.encodeToString(record))
    }

    /**
     * Computes full mechanism diagnostics + first-mismatch taxonomy on CANONICAL_DEV_519_ONLY.
     */
    fun computeDetailedMechanismDiagnostics(
        backend: DjlPytorchTrainingBackend,
        devExamples: List<DevExample>,
        manager: NDManager
    ): PostAnchorMechanismDiagnostics {
        val targetVocab = CanonicalStudentTokenizer.targetVocab
        val targetMap = targetVocab.mapIndexed { idx, tok -> tok to idx }.toMap()
        val matraChars = setOf('ा', 'ि', 'ी', 'ु', 'ू', 'ृ', 'े', 'ै', 'ो', 'ौ', 'ॉ', 'ॅ', 'ॊ')
        val matraTokenIds = matraChars.mapNotNull { targetMap[it.toString()] }.toSet()

        fun isDevanagariConsonant(c: Char): Boolean = (c in '\u0915'..'\u0939') || (c in '\u0958'..'\u095F') || c == '\u0929' || c == '\u0931' || c == '\u0933' || c == '\u0934'
        fun isDevanagariConsonantStr(s: String): Boolean = s.length == 1 && isDevanagariConsonant(s[0])

        var totalGoldTargetTokens = 0
        var totalGoldTargetTop1 = 0
        var totalGoldTargetTop3 = 0

        var failedRows = 0
        var rescueImprovedCount = 0

        val postErrorMatraDegradations = mutableListOf<Double>()
        val postErrorConsonantDegradations = mutableListOf<Double>()

        var misConsonant = 0
        var misVirama = 0
        var misMatra = 0
        var misNasal = 0
        var misEos = 0
        var misOther = 0

        for (ex in devExamples) {
            val srcSeq = CanonicalStudentTokenizer.encodeSource(ex.latinToken, 64)
            val tgtSeq = CanonicalStudentTokenizer.encodeTarget(ex.expectedUnicode, 64)
            val srcIds = srcSeq.tokenIds.toIntArray()
            val srcMask = BooleanArray(64) { i -> srcSeq.paddingMask[i] != 0.toByte() }
            val goldLen = tgtSeq.length
            val goldTokens = tgtSeq.tokenIds.take(goldLen)

            // 1. Teacher-forced gold prefix next-token prediction
            for (pos in 1 until goldLen) {
                val targetTokenId = goldTokens[pos]
                val prefix = goldTokens.subList(0, pos)
                val logits = AmdMatraCausalReconciliationDiagnostician.evaluatePrefixLogits(
                    backend, srcIds, srcMask, prefix, manager
                )
                val targetLogit = logits[targetTokenId]
                var rank = 1
                for (v in 2 until 128) {
                    if (v != targetTokenId) {
                        if (logits[v] > targetLogit || (logits[v] == targetLogit && v < targetTokenId)) {
                            rank++
                        }
                    }
                }
                totalGoldTargetTokens++
                if (rank == 1) totalGoldTargetTop1++
                if (rank <= 3) totalGoldTargetTop3++
            }

            // 2. Greedy decoding and first-error mismatch
            val predTokens = CanonicalAutoregressiveDecoder.decodeGreedyTokens(backend, ex.latinToken, manager)
            val greedyPred = CanonicalAutoregressiveDecoder.decodeTokensToString(predTokens)
            val isExact = (greedyPred == ex.expectedUnicode)

            if (!isExact) {
                failedRows++
                val cerBefore = AmdMatraCausalReconciliationDiagnostician.levenshteinDistance(greedyPred, ex.expectedUnicode).toDouble() / maxOf(1, ex.expectedUnicode.length)

                var pMismatch = -1
                val maxLen = maxOf(goldTokens.size, predTokens.size)
                for (step in 1 until maxLen) {
                    if (goldTokens.getOrNull(step) != predTokens.getOrNull(step)) {
                        pMismatch = step
                        break
                    }
                }

                val pGoldToken = goldTokens.getOrNull(pMismatch)
                val pPredToken = predTokens.getOrNull(pMismatch)

                // Classify mismatch category
                val cat = AmdNewAnchorQualityAuditRunner.classifyFirstMismatch(pGoldToken, pPredToken, targetVocab)
                when (cat) {
                    "CONSONANT" -> misConsonant++
                    "VIRAMA" -> misVirama++
                    "MATRA" -> misMatra++
                    "NASAL" -> misNasal++
                    "EOS" -> misEos++
                    else -> misOther++
                }

                if (pGoldToken != null && pMismatch > 0) {
                    // One-token natural rescue
                    val correctedPrefix = predTokens.subList(0, pMismatch) + pGoldToken
                    val rescuedTokens = CanonicalAutoregressiveDecoder.decodeGreedyTokens(
                        backend, ex.latinToken, manager, correctedPrefix
                    )
                    val rescuedPred = CanonicalAutoregressiveDecoder.decodeTokensToString(rescuedTokens)
                    val cerAfter = AmdMatraCausalReconciliationDiagnostician.levenshteinDistance(rescuedPred, ex.expectedUnicode).toDouble() / maxOf(1, ex.expectedUnicode.length)
                    if (cerAfter < cerBefore) {
                        rescueImprovedCount++
                    }

                    // Post-error later target positions Q = P+1, P+2, ...
                    if (pMismatch + 1 < goldTokens.size) {
                        val eosPosInPred = predTokens.indexOf(CanonicalAutoregressiveDecoder.EOS_TOKEN_ID)
                        for (q in pMismatch + 1 until goldTokens.size) {
                            if (eosPosInPred != -1 && eosPosInPred < q) continue
                            if (q >= predTokens.size) continue

                            val targetTokId = goldTokens[q]
                            val isMatra = targetTokId in matraTokenIds
                            val isConsonant = isDevanagariConsonantStr(targetVocab.getOrElse(targetTokId) { "" })

                            if (isMatra || isConsonant) {
                                val goldPrefix = goldTokens.subList(0, q)
                                val goldLogits = AmdMatraCausalReconciliationDiagnostician.evaluatePrefixLogits(
                                    backend, srcIds, srcMask, goldPrefix, manager
                                )
                                val goldTargetLogit = goldLogits[targetTokId]
                                var goldRank = 1
                                for (v in 2 until 128) {
                                    if (v != targetTokId) {
                                        if (goldLogits[v] > goldTargetLogit || (goldLogits[v] == goldTargetLogit && v < targetTokId)) {
                                            goldRank++
                                        }
                                    }
                                }

                                val selfPrefix = predTokens.subList(0, q)
                                val selfLogits = AmdMatraCausalReconciliationDiagnostician.evaluatePrefixLogits(
                                    backend, srcIds, srcMask, selfPrefix, manager
                                )
                                val selfTargetLogit = selfLogits[targetTokId]
                                var selfRank = 1
                                for (v in 2 until 128) {
                                    if (v != targetTokId) {
                                        if (selfLogits[v] > selfTargetLogit || (selfLogits[v] == selfTargetLogit && v < targetTokId)) {
                                            selfRank++
                                        }
                                    }
                                }

                                val rankDegradation = (selfRank - goldRank).toDouble()
                                if (isMatra) postErrorMatraDegradations.add(rankDegradation)
                                if (isConsonant) postErrorConsonantDegradations.add(rankDegradation)
                            }
                        }
                    }
                }
            }
        }

        val goldTop1Rate = if (totalGoldTargetTokens > 0) totalGoldTargetTop1.toDouble() / totalGoldTargetTokens else 0.0
        val goldTop3Rate = if (totalGoldTargetTokens > 0) totalGoldTargetTop3.toDouble() / totalGoldTargetTokens else 0.0
        val rescueRate = if (failedRows > 0) rescueImprovedCount.toDouble() / failedRows else 0.0
        val matraDeg = if (postErrorMatraDegradations.isNotEmpty()) postErrorMatraDegradations.average() else 0.0
        val consonantDeg = if (postErrorConsonantDegradations.isNotEmpty()) postErrorConsonantDegradations.average() else 0.0

        return PostAnchorMechanismDiagnostics(
            goldContextTargetTop1 = goldTop1Rate,
            goldContextTargetTop3 = goldTop3Rate,
            prefixRescueImprovementRate = rescueRate,
            postErrorMatraRankDegradation = matraDeg,
            postErrorConsonantRankDegradation = consonantDeg,
            firstMismatchConsonant = misConsonant,
            firstMismatchVirama = misVirama,
            firstMismatchMatra = misMatra,
            firstMismatchNasal = misNasal,
            firstMismatchEos = misEos,
            firstMismatchOther = misOther
        )
    }

    // ─── 5. QUALITY KEY COMPARATOR ───

    /**
     * Primary quality comparator:
     * QUALITY_KEY = (BEAM_MRR_AT_3, BEAM_TOP1, BEAM_TOP3, -BEAM_CER, -DEV_LOSS)
     *
     * Returns:
     *   > 0 if a strictly outranks b
     *   < 0 if b strictly outranks a
     *   0 if identical
     */
    fun compareQualityKey(
        mrrA: Double, top1A: Int, top3A: Int, cerA: Double, lossA: Float,
        mrrB: Double, top1B: Int, top3B: Int, cerB: Double, lossB: Float
    ): Int {
        val mrrDiff = mrrA - mrrB
        if (abs(mrrDiff) > 1e-4) return if (mrrDiff > 0) 1 else -1

        if (top1A != top1B) return if (top1A > top1B) 1 else -1

        if (top3A != top3B) return if (top3A > top3B) 1 else -1

        val cerDiff = cerB - cerA // lower is better
        if (abs(cerDiff) > 1e-4) return if (cerDiff > 0) 1 else -1

        val lossDiff = lossB - lossA // lower is better
        if (abs(lossDiff) > 1e-4f) return if (lossDiff > 0) 1 else -1

        return 0
    }

    // ─── 6. FULL SEQUENTIAL EXPERIMENT ORCHESTRATION ───

    fun executePostAnchorRefinementExperiment(rootDir: File) {
        println("==========================================================================")
        println("AERIS HINDI M7.5 TWO-ARM POST-ANCHOR REFINEMENT SCREENING EXPERIMENT")
        println("Base Anchor: R0_H3750_REP_E @ UPDATE_3750")
        println("Decoder: BOS_VIRAMA_MASK + ALPHA_0_0 (Frozen Baseline: Top1=61, Top3=108, MRR=0.1564, CER=0.4934)")
        println("Arms: R0_LR2E4_CONTROL -> R3_PREFIX10_SHORT")
        println("Horizon: 3751..4250 (500 updates / 128,000 examples)")
        println("Orchestrator PID: ${ProcessHandle.current().pid()}")
        println("==========================================================================")

        runPreflightVerification(rootDir)

        val baseOutDir = File(rootDir, "training/checkpoints/post_anchor_refinement_4250")
        baseOutDir.mkdirs()

        val armConfigs = listOf(
            Pair("R0_LR2E4_CONTROL", false),
            Pair("R3_PREFIX10_SHORT", true)
        )

        val runMetricsMap = mutableMapOf<String, List<PostAnchorRefinementMetrics>>()
        val tGlobalStart = System.currentTimeMillis()

        for ((runId, isIntervention) in armConfigs) {
            println("\n" + "=".repeat(74))
            println(">>> LAUNCHING ARM: $runId (Intervention: $isIntervention) <<<")
            println("=".repeat(74))

            val runOutDir = File(baseOutDir, runId)
            runOutDir.mkdirs()

            val exitCode = spawnSubprocess(
                rootDir,
                "--run-worker",
                listOf(runId, runOutDir.absolutePath, isIntervention.toString())
            )
            require(exitCode == 0) { "Arm execution failed for $runId with exit code $exitCode" }

            val metricsFile = File(runOutDir, "${runId}_metrics.json")
            require(metricsFile.exists()) { "Missing metrics file: ${metricsFile.absolutePath}" }
            val metrics = json.decodeFromString<List<PostAnchorRefinementMetrics>>(metricsFile.readText())
            runMetricsMap[runId] = metrics
        }

        val totalComputeMinutes = (System.currentTimeMillis() - tGlobalStart) / 60000.0
        println("\nBoth arms completed in ${"%.2f".format(totalComputeMinutes)} minutes.")

        // 7. Quality Key Comparison & Decision
        val controlMetrics4250 = runMetricsMap["R0_LR2E4_CONTROL"]!!.first { it.update == 4250 }
        val r3Metrics4250 = runMetricsMap["R3_PREFIX10_SHORT"]!!.first { it.update == 4250 }

        val baselineMap = mapOf(
            "BEAM_MRR_AT_3" to 0.1564,
            "BEAM_TOP1" to 61.0,
            "BEAM_TOP3" to 108.0,
            "BEAM_CER" to 0.4934,
            "DEV_LOSS" to 1.7058 // Dev loss at 3750 anchor baseline
        )

        val controlMap = mapOf(
            "BEAM_MRR_AT_3" to controlMetrics4250.beamMrrAt3,
            "BEAM_TOP1" to controlMetrics4250.beamTop1Matches.toDouble(),
            "BEAM_TOP3" to controlMetrics4250.beamTop3ExactMatches.toDouble(),
            "BEAM_CER" to controlMetrics4250.beamCodePointCer,
            "DEV_LOSS" to controlMetrics4250.devLoss.toDouble()
        )

        val r3Map = mapOf(
            "BEAM_MRR_AT_3" to r3Metrics4250.beamMrrAt3,
            "BEAM_TOP1" to r3Metrics4250.beamTop1Matches.toDouble(),
            "BEAM_TOP3" to r3Metrics4250.beamTop3ExactMatches.toDouble(),
            "BEAM_CER" to r3Metrics4250.beamCodePointCer,
            "DEV_LOSS" to r3Metrics4250.devLoss.toDouble()
        )

        val r3VsControlDeltas = mapOf(
            "DELTA_BEAM_MRR_AT_3" to (r3Metrics4250.beamMrrAt3 - controlMetrics4250.beamMrrAt3),
            "DELTA_BEAM_TOP1" to (r3Metrics4250.beamTop1Matches - controlMetrics4250.beamTop1Matches).toDouble(),
            "DELTA_BEAM_TOP3" to (r3Metrics4250.beamTop3ExactMatches - controlMetrics4250.beamTop3ExactMatches).toDouble(),
            "DELTA_BEAM_CER" to (r3Metrics4250.beamCodePointCer - controlMetrics4250.beamCodePointCer), // negative is better
            "DELTA_DEV_LOSS" to (r3Metrics4250.devLoss - controlMetrics4250.devLoss).toDouble() // negative is better
        )

        val r3VsBaselineDeltas = mapOf(
            "DELTA_BEAM_MRR_AT_3" to (r3Metrics4250.beamMrrAt3 - baselineMap["BEAM_MRR_AT_3"]!!),
            "DELTA_BEAM_TOP1" to (r3Metrics4250.beamTop1Matches - baselineMap["BEAM_TOP1"]!!),
            "DELTA_BEAM_TOP3" to (r3Metrics4250.beamTop3ExactMatches - baselineMap["BEAM_TOP3"]!!),
            "DELTA_BEAM_CER" to (r3Metrics4250.beamCodePointCer - baselineMap["BEAM_CER"]!!),
            "DELTA_DEV_LOSS" to (r3Metrics4250.devLoss - baselineMap["DEV_LOSS"]!!)
        )

        val controlVsBaselineDeltas = mapOf(
            "DELTA_BEAM_MRR_AT_3" to (controlMetrics4250.beamMrrAt3 - baselineMap["BEAM_MRR_AT_3"]!!),
            "DELTA_BEAM_TOP1" to (controlMetrics4250.beamTop1Matches - baselineMap["BEAM_TOP1"]!!),
            "DELTA_BEAM_TOP3" to (controlMetrics4250.beamTop3ExactMatches - baselineMap["BEAM_TOP3"]!!),
            "DELTA_BEAM_CER" to (controlMetrics4250.beamCodePointCer - baselineMap["BEAM_CER"]!!),
            "DELTA_DEV_LOSS" to (controlMetrics4250.devLoss - baselineMap["DEV_LOSS"]!!)
        )

        val r3OutranksControl = compareQualityKey(
            r3Metrics4250.beamMrrAt3, r3Metrics4250.beamTop1Matches, r3Metrics4250.beamTop3ExactMatches, r3Metrics4250.beamCodePointCer, r3Metrics4250.devLoss,
            controlMetrics4250.beamMrrAt3, controlMetrics4250.beamTop1Matches, controlMetrics4250.beamTop3ExactMatches, controlMetrics4250.beamCodePointCer, controlMetrics4250.devLoss
        )

        val winner = when {
            r3OutranksControl > 0 -> "R3_PREFIX10_SHORT"
            r3OutranksControl < 0 -> "R0_LR2E4_CONTROL"
            else -> "TIE"
        }

        // Decision rule:
        // If R3 clearly beats control: PROMISING
        // If control wins: REJECTED
        // If mixed: INCONCLUSIVE
        val screenVerdict = when {
            r3OutranksControl > 0 && (r3Metrics4250.beamTop1Matches > controlMetrics4250.beamTop1Matches || r3Metrics4250.beamMrrAt3 > controlMetrics4250.beamMrrAt3) -> "PROMISING"
            r3OutranksControl < 0 && (controlMetrics4250.beamTop1Matches > r3Metrics4250.beamTop1Matches || controlMetrics4250.beamMrrAt3 > r3Metrics4250.beamMrrAt3) -> "REJECTED"
            else -> "INCONCLUSIVE"
        }

        val qualityKeyComparison = PostAnchorQualityKeyComparison(
            anchorBaseline3750 = baselineMap,
            control4250 = controlMap,
            r3Prefix10Short4250 = r3Map,
            r3VsControlDeltas = r3VsControlDeltas,
            r3VsBaselineDeltas = r3VsBaselineDeltas,
            controlVsBaselineDeltas = controlVsBaselineDeltas,
            lexicographicWinner = winner,
            screenVerdict = screenVerdict
        )

        // Read accounting from materialization
        val (_, _, accounting) = materializePlans(rootDir)

        val report = PostAnchorRefinementReport(
            generatedAt = Instant.now().toString(),
            baseAnchor = "R0_H3750_REP_E @ UPDATE_3750",
            decoderPolicy = "BOS_VIRAMA_MASK + ALPHA_0_0",
            trainingHorizon = "UPDATE_3751..4250 (500 updates / 128,000 examples)",
            arms = listOf("R0_LR2E4_CONTROL", "R3_PREFIX10_SHORT"),
            corruptionAccounting = accounting,
            runMetrics = runMetricsMap,
            qualityKeyComparison = qualityKeyComparison,
            screenVerdict = screenVerdict,
            executionSummary = mapOf(
                "TOTAL_COMPUTE_TIME_MINUTES" to "%.2f".format(totalComputeMinutes),
                "STATUS" to "COMPLETE",
                "OFFICIAL_EXECUTION_PLUMBING" to "OPTIMIZED_V1",
                "PREFETCH_WORKERS" to "1"
            )
        )

        val reportFile = File(rootDir, "training/HINDI_M75_POST_ANCHOR_REFINEMENT_SCREEN.json")
        reportFile.writeText(json.encodeToString(report))

        println("\n" + "=".repeat(74))
        println("AERIS HINDI M7.5 POST-ANCHOR REFINEMENT SCREENING EXPERIMENT COMPLETE")
        println("Report written to: ${reportFile.absolutePath}")
        println("PREFIX10_SHORT_SCREEN: $screenVerdict")
        println("=".repeat(74))
    }

    // ─── CHILD PROCESS SPAWNER ───

    fun spawnSubprocess(
        rootDir: File,
        flag: String,
        extraArgs: List<String> = emptyList()
    ): Int {
        val javaBin = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java"
        val classpath = System.getProperty("java.class.path")
        val runtimeBin = File(rootDir, "training/spike/runtime/bin").absolutePath
        val currentPath = System.getenv("PATH") ?: ""

        val cmd = mutableListOf(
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
            "com.aeris.training.backend.djl.AmdPostAnchorRefinementRunner",
            rootDir.absolutePath,
            flag
        )
        cmd.addAll(extraArgs)

        val pb = ProcessBuilder(cmd)
        pb.directory(rootDir)
        pb.environment()["PATH"] = "$runtimeBin;$currentPath"
        pb.environment()["PYTORCH_PRECXX11"] = "true"
        pb.environment()["PYTORCH_LIBRARY_PATH"] = runtimeBin
        pb.inheritIO()
        val proc = pb.start()
        return proc.waitFor()
    }

    // ─── MAIN ENTRYPOINT ───

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")

        if (args.contains("--preflight-only") || System.getProperty("aeris.preflight.only", "false") == "true") {
            runPreflightVerification(rootDir)
            return
        }

        if (args.contains("--run-worker")) {
            val idx = args.indexOf("--run-worker")
            val runId = args[idx + 1]
            val outDir = File(args[idx + 2])
            val isIntervention = args[idx + 3].toBoolean()
            executeArmWorker(rootDir, runId, outDir, isIntervention)
            return
        }

        if (args.contains("--run-eval")) {
            val idx = args.indexOf("--run-eval")
            val cpPath = args[idx + 1]
            val evalId = args[idx + 2]
            val outJson = args[idx + 3]
            val armType = args[idx + 4]
            val includeDiag = args[idx + 5].toBoolean()
            executeExternalDevEvaluation(rootDir, cpPath, evalId, outJson, armType, includeDiag)
            return
        }

        executePostAnchorRefinementExperiment(rootDir)
    }
}
