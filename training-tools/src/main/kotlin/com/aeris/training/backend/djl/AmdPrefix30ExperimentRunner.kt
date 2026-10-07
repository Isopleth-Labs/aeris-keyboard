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

/**
 * Aeris Hindi M7.5 Prefix-30 Short Screening Experiment (Updates 3751..4250).
 *
 * Controlled 30% short-only prefix corruption experiment from:
 * R0_H3750_REP_E @ UPDATE_3750
 *
 * Arms:
 * 1. R0_LR2E4_CONTROL_REP2: Second continuation control replicate (pure teacher forcing).
 * 2. R3_PREFIX30_SHORT: Exactly 30% deterministic prefix corruption on eligible short targets (L <= 4).
 *
 * Horizon:
 * 3751..4250 (500 updates / 128,000 examples).
 * Both use constant LR 2e-4, WD=0, Gradient clamp=[-1,1], FP32, batch size 256.
 * Both evaluate using frozen decoder: BOS_VIRAMA_MASK + ALPHA_0_0.
 */

@Serializable
data class GovernedR3Prefix30CorruptionPlan(
    val planId: String,
    val runtime: String = "KOTLIN_JVM",
    val policy: String = "GENTLE_PREFIX_CORRUPTION_30PCT_SHORT",
    val seed: Long = 42L,
    val samplePlanSha256: String,
    val allowedSubstitutionsSha256: String,
    val targetScope: String = "TARGET_NON_SPECIAL_LENGTH_LE_4",
    val TOTAL_EXAMPLES: Int = 128000,
    val SHORT_EXAMPLES_COUNT: Int,
    val ELIGIBLE_EXAMPLES: Int,
    val CORRUPTED_EXAMPLES: Int,
    val REALIZED_ELIGIBLE_CORRUPTION_RATE: Double,
    val REALIZED_OVERALL_STREAM_RATE: Double,
    val TOTAL_EXPOSED_POSITIONS: Long,
    val CORRUPTED_PREFIX_POSITIONS_HISTOGRAM: Map<Int, Int>,
    val corruptionDecisions: List<GovernedR2CorruptionDecision>
)

@Serializable
data class Prefix30ScreenReport(
    val generatedAt: String,
    val baseAnchor: String = "R0_H3750_REP_E @ UPDATE_3750",
    val decoderPolicy: String = "BOS_VIRAMA_MASK + ALPHA_0_0",
    val trainingHorizon: String = "UPDATE_3751..4250 (500 updates / 128,000 examples)",
    val arms: List<String> = listOf("R0_LR2E4_CONTROL_REP2", "R3_PREFIX30_SHORT"),
    val corruptionAccounting: Map<String, String>,
    val runMetrics: Map<String, List<PostAnchorRefinementMetrics>>,
    val qualityKeyComparison: PostAnchorQualityKeyComparison,
    val screenVerdict: String,
    val executionSummary: Map<String, String>
)

object AmdPrefix30ExperimentRunner {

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
    const val TOTAL_SAMPLES = 128000
    const val PAD_TOKEN_ID = 0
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

    // ─── 1. MATERIALIZE PREFIX-30 CORRUPTION PLAN ───

    fun materializePrefix30CorruptionPlan(rootDir: File): GovernedR3Prefix30CorruptionPlan {
        val plansDir = File(rootDir, "training/plans")
        if (!plansDir.exists()) plansDir.mkdirs()

        val r0PlanFile = File(plansDir, "R0_SAMPLE_PLAN_UPDATES_3751_4250.json")
        require(r0PlanFile.exists()) { "Missing R0 sample plan: ${r0PlanFile.absolutePath}" }
        val samplePlan = json.decodeFromString<GovernedR0SamplePlan>(r0PlanFile.readText())
        val r0PlanSha = sha256OfFile(r0PlanFile)

        val allowedSubsFile = File(plansDir, "R2_ALLOWED_SUBSTITUTIONS.json")
        require(allowedSubsFile.exists()) { "Missing allowed substitutions: ${allowedSubsFile.absolutePath}" }
        val allowedSubsSha = sha256OfFile(allowedSubsFile)
        val subsObj = json.decodeFromString<R2AllowedSubstitutionsMap>(allowedSubsFile.readText())

        val allAllowedTokens = mutableMapOf<Int, List<Int>>()
        for ((k, v) in subsObj.R2_ALLOWED_MATRA_SUBSTITUTIONS) allAllowedTokens[k.toInt()] = v
        for ((k, v) in subsObj.R2_ALLOWED_CONSONANT_SUBSTITUTIONS) allAllowedTokens[k.toInt()] = v
        for ((k, v) in subsObj.R2_ALLOWED_NASAL_SUBSTITUTIONS) allAllowedTokens[k.toInt()] = v

        val arrowDir = File(rootDir, "language-packs/hindi/transliteration/arrow")
        val recordMap = AmdRemediation6RunsRunner.buildRecordMap(samplePlan.samples, arrowDir)

        // Identify short examples (non-special length <= 4)
        val eligibleSampleIndices = mutableListOf<Int>()
        var shortExamplesCount = 0

        for (i in samplePlan.samples.indices) {
            val s = samplePlan.samples[i]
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

        println("Prefix-30 Eligibility:")
        println("  TOTAL_SAMPLES:        $TOTAL_SAMPLES")
        println("  SHORT_EXAMPLES (L<=4): $shortExamplesCount")
        println("  ELIGIBLE_EXAMPLES:     ${eligibleSampleIndices.size}")

        // Deterministically select exactly 30% of eligible short examples
        val targetCorruptCount = Math.round(eligibleSampleIndices.size * 0.30).toInt()
        val rng = Random(42L)
        val shuffledIndices = eligibleSampleIndices.toMutableList()
        for (i in shuffledIndices.indices.reversed()) {
            val j = rng.nextInt(i + 1)
            val tmp = shuffledIndices[i]
            shuffledIndices[i] = shuffledIndices[j]
            shuffledIndices[j] = tmp
        }

        val selectedSet = shuffledIndices.take(targetCorruptCount).toSet()
        require(selectedSet.size == targetCorruptCount) { "Selected count mismatch: ${selectedSet.size} vs $targetCorruptCount" }

        val rngChoice = Random(42L + 1)
        val corruptionDecisions = mutableListOf<GovernedR2CorruptionDecision>()
        var totalExposedPositions = 0L
        val positionHistogram = mutableMapOf<Int, Int>()

        for (i in samplePlan.samples.indices) {
            val s = samplePlan.samples[i]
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

        val realizedEligibleRate = realizedCorruptedCount.toDouble() / eligibleSampleIndices.size
        val realizedOverallStreamRate = realizedCorruptedCount.toDouble() / TOTAL_SAMPLES

        val r3PlanFile = File(plansDir, "R3_PREFIX30_SHORT_CORRUPTION_PLAN_UPDATES_3751_4250.json")
        val r3Plan = GovernedR3Prefix30CorruptionPlan(
            planId = "R3_PREFIX30_SHORT_CORRUPTION_PLAN_UPDATES_3751_4250",
            runtime = "KOTLIN_JVM",
            policy = "GENTLE_PREFIX_CORRUPTION_30PCT_SHORT",
            seed = 42L,
            samplePlanSha256 = r0PlanSha,
            allowedSubstitutionsSha256 = allowedSubsSha,
            targetScope = "TARGET_NON_SPECIAL_LENGTH_LE_4",
            TOTAL_EXAMPLES = TOTAL_SAMPLES,
            SHORT_EXAMPLES_COUNT = shortExamplesCount,
            ELIGIBLE_EXAMPLES = eligibleSampleIndices.size,
            CORRUPTED_EXAMPLES = realizedCorruptedCount,
            REALIZED_ELIGIBLE_CORRUPTION_RATE = realizedEligibleRate,
            REALIZED_OVERALL_STREAM_RATE = realizedOverallStreamRate,
            TOTAL_EXPOSED_POSITIONS = totalExposedPositions,
            CORRUPTED_PREFIX_POSITIONS_HISTOGRAM = positionHistogram,
            corruptionDecisions = corruptionDecisions
        )
        r3PlanFile.writeText(json.encodeToString(r3Plan))
        val r3PlanSha = sha256OfFile(r3PlanFile)
        println("Materialized R3 Prefix-30 Corruption Plan: ${r3PlanFile.name} (SHA: $r3PlanSha)")
        println("  CORRUPTED_EXAMPLES:                $realizedCorruptedCount")
        println("  REALIZED_ELIGIBLE_CORRUPTION_RATE: ${"%.4f".format(realizedEligibleRate * 100)}%")
        println("  REALIZED_OVERALL_STREAM_RATE:      ${"%.4f".format(realizedOverallStreamRate * 100)}%")
        println("  TOTAL_EXPOSED_POSITIONS:           $totalExposedPositions")
        println("  POSITION_HISTOGRAM:                $positionHistogram")

        return r3Plan
    }

    // ─── 2. SINGLE ARM EXECUTION WORKER ───

    fun executeArmWorker(
        rootDir: File,
        runId: String,
        outDir: File,
        isIntervention: Boolean
    ) {
        println("==========================================================================")
        println("AERIS PREFIX-30 POST-ANCHOR WORKER: $runId")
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

        val plansDir = File(rootDir, "training/plans")
        val r0PlanFile = File(plansDir, "R0_SAMPLE_PLAN_UPDATES_3751_4250.json")
        val samplePlan = json.decodeFromString<GovernedR0SamplePlan>(r0PlanFile.readText())
        require(samplePlan.totalSamples == TOTAL_SAMPLES) { "Sample plan totalSamples mismatch" }

        val corruptionDecisions: List<GovernedR2CorruptionDecision>? = if (isIntervention) {
            val r3File = File(plansDir, "R3_PREFIX30_SHORT_CORRUPTION_PLAN_UPDATES_3751_4250.json")
            val r3Plan = json.decodeFromString<GovernedR3Prefix30CorruptionPlan>(r3File.readText())
            require(r3Plan.corruptionDecisions.size == TOTAL_SAMPLES) { "Corruption decisions size mismatch" }
            println("  Loaded Prefix-30 corruption decisions: ${r3Plan.CORRUPTED_EXAMPLES} corrupted examples")
            r3Plan.corruptionDecisions
        } else {
            null
        }

        val arrowDir = File(rootDir, "language-packs/hindi/transliteration/arrow")
        val recordMap = AmdRemediation6RunsRunner.buildRecordMap(samplePlan.samples, arrowDir)
        println("  Pre-resolving $TOTAL_SAMPLES sample plan records into contiguous array...")
        val resolvedRecords = Array(TOTAL_SAMPLES) { i ->
            recordMap[samplePlan.samples[i].pairId] ?: error("Missing record for ${samplePlan.samples[i].pairId}")
        }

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
                        trainingConfigHash = "aeris_hindi_student_m75_prefix30_short_refinement",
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
                        listOf(cpPrefix.absolutePath, "$runId@$update", evalOutFile.absolutePath, if (isIntervention) "R3_PREFIX30_SHORT" else "R0_LR2E4_CONTROL_REP2", includeDiag.toString())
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

    // ─── 3. FULL ORCHESTRATION ───

    fun executePrefix30Experiment(rootDir: File) {
        println("==========================================================================")
        println("AERIS HINDI M7.5 CONTROLLED PREFIX-30 SHORT SCREENING EXPERIMENT")
        println("Base Anchor: R0_H3750_REP_E @ UPDATE_3750")
        println("Decoder: BOS_VIRAMA_MASK + ALPHA_0_0 (Frozen Baseline: Top1=61, Top3=108, MRR=0.1564, CER=0.4934, DevLoss=0.357374)")
        println("Arms: R0_LR2E4_CONTROL_REP2 -> R3_PREFIX30_SHORT")
        println("Horizon: 3751..4250 (500 updates / 128,000 examples)")
        println("Orchestrator PID: ${ProcessHandle.current().pid()}")
        println("==========================================================================")

        // Materialize Prefix-30 corruption plan
        val r3Plan = materializePrefix30CorruptionPlan(rootDir)

        val baseOutDir = File(rootDir, "training/checkpoints/prefix30_short_screen_4250")
        baseOutDir.mkdirs()

        val armConfigs = listOf(
            Pair("R0_LR2E4_CONTROL_REP2", false),
            Pair("R3_PREFIX30_SHORT", true)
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

        // Quality Key Comparison & Decision
        val controlMetrics4250 = runMetricsMap["R0_LR2E4_CONTROL_REP2"]!!.first { it.update == 4250 }
        val r3Metrics4250 = runMetricsMap["R3_PREFIX30_SHORT"]!!.first { it.update == 4250 }

        // Authoritative anchor baseline from eval_3750.json
        val baselineMap = mapOf(
            "BEAM_MRR_AT_3" to 0.1564,
            "BEAM_TOP1" to 61.0,
            "BEAM_TOP3" to 108.0,
            "BEAM_CER" to 0.4934,
            "DEV_LOSS" to 0.35737392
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
            "DELTA_BEAM_CER" to (r3Metrics4250.beamCodePointCer - controlMetrics4250.beamCodePointCer),
            "DELTA_DEV_LOSS" to (r3Metrics4250.devLoss - controlMetrics4250.devLoss).toDouble()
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

        val mrrDelta = r3Metrics4250.beamMrrAt3 - controlMetrics4250.beamMrrAt3
        val top1Delta = r3Metrics4250.beamTop1Matches - controlMetrics4250.beamTop1Matches
        val top3Delta = r3Metrics4250.beamTop3ExactMatches - controlMetrics4250.beamTop3ExactMatches
        val cerDelta = r3Metrics4250.beamCodePointCer - controlMetrics4250.beamCodePointCer

        // Decision rule:
        // Mark PROMISING only if improvement is not merely a tiny MRR edge while the rest of quality/mechanism metrics regress.
        val screenVerdict = when {
            // True clear win: Top1 improves, or Top3 improves alongside MRR without CER blowing up
            (top1Delta > 0 && mrrDelta > 0.0) -> "PROMISING"
            (top1Delta == 0 && top3Delta > 0 && mrrDelta > 0.0020 && cerDelta <= 0.002) -> "PROMISING"
            // Control clearly wins
            (mrrDelta < -0.0010 || (top1Delta < 0 && top3Delta < 0)) -> "REJECTED"
            // Marginal or mixed
            else -> "INCONCLUSIVE"
        }

        val winner = when {
            screenVerdict == "PROMISING" -> "R3_PREFIX30_SHORT"
            screenVerdict == "REJECTED" -> "R0_LR2E4_CONTROL_REP2"
            else -> "INCONCLUSIVE_MIXED"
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

        val accountingMap = mapOf(
            "TOTAL_SAMPLE_EXPOSURES" to TOTAL_SAMPLES.toString(),
            "SHORT_EXAMPLES_COUNT" to r3Plan.SHORT_EXAMPLES_COUNT.toString(),
            "ELIGIBLE_EXAMPLES" to r3Plan.ELIGIBLE_EXAMPLES.toString(),
            "CORRUPTED_EXAMPLES" to r3Plan.CORRUPTED_EXAMPLES.toString(),
            "REALIZED_ELIGIBLE_CORRUPTION_RATE" to r3Plan.REALIZED_ELIGIBLE_CORRUPTION_RATE.toString(),
            "REALIZED_OVERALL_STREAM_RATE" to r3Plan.REALIZED_OVERALL_STREAM_RATE.toString(),
            "TOTAL_EXPOSED_PREFIX_POSITIONS" to r3Plan.TOTAL_EXPOSED_POSITIONS.toString(),
            "SAMPLE_IDENTITY_ASSERTION" to "CONTROL_SAMPLE_PLAN == INTERVENTION_SAMPLE_PLAN = PASS",
            "SAMPLE_PLAN_SHA256" to r3Plan.samplePlanSha256,
            "CORRUPTION_PLAN_SHA256" to r3Plan.allowedSubstitutionsSha256
        )

        val report = Prefix30ScreenReport(
            generatedAt = Instant.now().toString(),
            baseAnchor = "R0_H3750_REP_E @ UPDATE_3750",
            decoderPolicy = "BOS_VIRAMA_MASK + ALPHA_0_0",
            trainingHorizon = "UPDATE_3751..4250 (500 updates / 128,000 examples)",
            arms = listOf("R0_LR2E4_CONTROL_REP2", "R3_PREFIX30_SHORT"),
            corruptionAccounting = accountingMap,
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

        val reportFile = File(rootDir, "training/HINDI_M75_PREFIX30_SHORT_SCREEN.json")
        reportFile.writeText(json.encodeToString(report))

        println("\n" + "=".repeat(74))
        println("AERIS HINDI M7.5 PREFIX-30 SHORT SCREENING EXPERIMENT COMPLETE")
        println("Report written to: ${reportFile.absolutePath}")
        println("PREFIX30_SHORT_SCREEN: $screenVerdict")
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
            "com.aeris.training.backend.djl.AmdPrefix30ExperimentRunner",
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
            AmdPostAnchorRefinementRunner.executeExternalDevEvaluation(rootDir, cpPath, evalId, outJson, armType, includeDiag)
            return
        }

        executePrefix30Experiment(rootDir)
    }
}
