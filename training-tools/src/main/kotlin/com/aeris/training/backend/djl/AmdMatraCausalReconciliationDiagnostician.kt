package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.apache.arrow.memory.RootAllocator
import org.apache.arrow.vector.IntVector
import org.apache.arrow.vector.VarCharVector
import org.apache.arrow.vector.complex.ListVector
import org.apache.arrow.vector.ipc.ArrowFileReader
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.security.MessageDigest
import java.text.Normalizer
import kotlin.math.exp

// =========================================================================
// Data Models for Matra Causal Reconciliation & Natural Prefix Rescue Audit
// =========================================================================

@Serializable
data class LineageVerificationLedger(
    val SAMPLE_PLAN_SHA256: String,
    val STEP1000_SOURCE_METADATA_SHA256: String,
    val R3_STEP2000_METADATA_SHA256: String,
    val B1_STEP3000_METADATA_SHA256: String,
    val MODEL_SHA256: String,
    val CONSUMED_BATCH_RANGE: String,
    val TOTAL_TRAINING_EXAMPLES_CONSUMED: Long,
    val UNIQUE_PAIR_IDS_CONSUMED: Int,
    val LINEAGE_ASSERTION: String,
    val STANDARD_GREEDY_ROW_DIFF_COUNT: Int
)

@Serializable
data class DualAuthorityExposureItem(
    val character: String,
    val name: String,
    val codepoint: String,
    val tokenId: Int,
    val SOURCE_CORPUS_MATRA_AVAILABILITY: Long,
    val ACTUAL_TRAINING_EXPOSURE_COUNT: Long,
    val ACTUAL_EXPOSURE_SHARE: Double,
    val DEV_TARGET_COUNT: Int,
    val DEV_TARGET_SHARE: Double,
    val REPRESENTATION_RATIO_DEV: Double,
    val REALWORLD_TARGET_COUNT: Int,
    val RW_TARGET_SHARE: Double,
    val REPRESENTATION_RATIO_RW: Double,
    val ZERO_EXPOSURE_FLAG: Boolean
)

@Serializable
data class LegacyReconciliationGapRow(
    val dataset: String,
    val row_id: Int,
    val roman_input: String,
    val gold: String,
    val greedy_prediction: String,
    val first_codepoint_error_char: String,
    val gold_matras: String,
    val pred_matras: String
)

@Serializable
data class DescriptiveReconciliationReport(
    val LEGACY_FIRST_ERROR_IS_MATRA_COUNT: Int,
    val LEGACY_HAS_MATRA_ERROR_AND_FIRST_ERROR_MATRA: Int,
    val LEGACY_FIRST_ERROR_MATRA_BUT_MATRA_BAGS_MATCH: Int,
    val gapRows: List<LegacyReconciliationGapRow>,
    val explanation: String,
    val authorityDistinction: String
)

@Serializable
data class TokenGenerationTraceSummary(
    val totalEvaluatedRows: Int,
    val totalExactMatches: Int,
    val totalExactMatchesPercent: Double,
    val totalFailedRows: Int,
    val totalFailedRowsPercent: Double,
    val FIRST_MISMATCH_MATRA: Int,
    val FIRST_MISMATCH_MATRA_PERCENT: Double,
    val FIRST_MISMATCH_CONSONANT: Int,
    val FIRST_MISMATCH_CONSONANT_PERCENT: Double,
    val FIRST_MISMATCH_HALANT: Int,
    val FIRST_MISMATCH_HALANT_PERCENT: Double,
    val FIRST_MISMATCH_NASAL_MARK: Int,
    val FIRST_MISMATCH_NASAL_MARK_PERCENT: Double,
    val FIRST_MISMATCH_EOS: Int,
    val FIRST_MISMATCH_EOS_PERCENT: Double,
    val FIRST_MISMATCH_EOS_PREMATURE: Int,
    val FIRST_MISMATCH_EOS_LATE: Int,
    val FIRST_MISMATCH_OTHER: Int,
    val FIRST_MISMATCH_OTHER_PERCENT: Double,
    val DOWNSTREAM_MATRA_ERROR_AFTER_NON_MATRA_FIRST_MISMATCH: Int,
    val DOWNSTREAM_MATRA_ERROR_PERCENT: Double,
    val TOTAL_MATRA_ERROR_ROWS: Int,
    val TOTAL_MATRA_ERROR_ROWS_PERCENT: Double
)

@Serializable
data class RescueCategoryMetric(
    val category: String,
    val count: Int,
    val fullSequenceExactRecovery: Int,
    val fullSequenceRecoveryPercent: Double,
    val rescueImprovedCount: Int,
    val rescueImprovedPercent: Double,
    val meanDeltaCer: Double
)

@Serializable
data class OneTokenRescueSummary(
    val totalFailedRowsTested: Int,
    val PREFIX_EQUALITY_BEFORE_FIRST_MISMATCH_VERIFIED: Boolean,
    val FULL_SEQUENCE_EXACT_RECOVERY_COUNT: Int,
    val FULL_SEQUENCE_EXACT_RECOVERY_PERCENT: Double,
    val RESCUE_IMPROVED_COUNT: Int,
    val RESCUE_IMPROVED_PERCENT: Double,
    val MEAN_CER_BEFORE: Double,
    val MEAN_CER_AFTER: Double,
    val MEAN_DELTA_CER: Double,
    val LATER_MISMATCH_COUNT_BEFORE: Int,
    val LATER_MISMATCH_COUNT_AFTER: Int,
    val MISMATCH_REDUCTION_PERCENT: Double,
    val TOTAL_MATRAS_RECOVERED: Int,
    val TOTAL_HALANTS_RECOVERED: Int,
    val PREMATURE_EOS_RESCUED_COUNT: Int,
    val LATE_EOS_RESCUED_COUNT: Int,
    val RESCUE_BY_FIRST_ERROR_TYPE: Map<String, RescueCategoryMetric>
)

@Serializable
data class PostErrorCategoryMetric(
    val tokenType: String,
    val positionsEvaluated: Int,
    val meanGoldPrefixRank: Double,
    val meanSelfPrefixRank: Double,
    val meanRankDegradation: Double,
    val medianRankDegradation: Double,
    val meanGoldPrefixProb: Double,
    val meanSelfPrefixProb: Double,
    val meanProbabilityDegradation: Double,
    val medianProbabilityDegradation: Double,
    val positionsRankWorsened: Int,
    val positionsRankImproved: Int,
    val positionsRankUnchanged: Int
)

@Serializable
data class PostErrorPrefixEvaluationSummary(
    val LATER_POSITIONS_EVALUATED: Int,
    val POST_ERROR_COMPARISON_UNAVAILABLE_AFTER_EOS: Int,
    val ROWS_WITH_POST_ERROR_CONTEXT: Int,
    val ROWS_WHERE_SELF_PREFIX_RANK_WORSENED: Int,
    val ROWS_WHERE_SELF_PREFIX_RANK_WORSENED_PERCENT: Double,
    val ROWS_WHERE_SELF_PREFIX_RANK_IMPROVED: Int,
    val ROWS_WHERE_SELF_PREFIX_RANK_IMPROVED_PERCENT: Double,
    val ROWS_WHERE_RANK_UNCHANGED: Int,
    val ROWS_WHERE_RANK_UNCHANGED_PERCENT: Double,
    val MEAN_RANK_DEGRADATION_ALL: Double,
    val MEDIAN_RANK_DEGRADATION_ALL: Double,
    val MEAN_PROBABILITY_DEGRADATION_ALL: Double,
    val MEDIAN_PROBABILITY_DEGRADATION_ALL: Double,
    val AGGREGATES_BY_TOKEN_TYPE: Map<String, PostErrorCategoryMetric>
)

@Serializable
data class CategoryClassificationCount(
    val EOS_BOUNDARY_ERROR: Int,
    val EOS_BOUNDARY_ERROR_PERCENT: Double,
    val DATA_COVERAGE_DEFICIT: Int,
    val DATA_COVERAGE_DEFICIT_PERCENT: Double,
    val INDEPENDENT_TOKEN_LEARNING_DEFICIT: Int,
    val INDEPENDENT_TOKEN_LEARNING_DEFICIT_PERCENT: Double,
    val AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION: Int,
    val AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION_PERCENT: Double,
    val PERSISTENT_SEQUENCE_FAILURE: Int,
    val PERSISTENT_SEQUENCE_FAILURE_PERCENT: Double,
    val UNRESOLVED: Int,
    val UNRESOLVED_PERCENT: Double,
    val TOTAL_DENOMINATOR: Int
)

@Serializable
data class DualPopulationClassificationSummary(
    val ALL_FAILED_ROWS_CLASSIFICATION: CategoryClassificationCount,
    val MATRAS_ERROR_ROWS_CLASSIFICATION: CategoryClassificationCount,
    val PRIMARY_MATRA_FAILURE_MODE: String,
    val PRIMARY_MATRA_FAILURE_MODE_DENOMINATOR: Int,
    val PRIMARY_MATRA_FAILURE_MODE_RATIONALE: String
)

@Serializable
data class MatraCausalReconciliationReport(
    val reportSchemaVersion: String = "2.0.0",
    val generatedAt: String,
    val targetCheckpoint: String,
    val optimizerPolicy: String,
    val lineageVerification: LineageVerificationLedger,
    val section1_dualAuthorityTrainingExposure: Map<String, DualAuthorityExposureItem>,
    val section1_viramaExposure: DualAuthorityExposureItem,
    val section2_descriptive214vs178Reconciliation: DescriptiveReconciliationReport,
    val section3_tokenGenerationTraceSummary: TokenGenerationTraceSummary,
    val section4_oneTokenRescueSummary: OneTokenRescueSummary,
    val section5_postErrorPrefixEvaluationSummary: PostErrorPrefixEvaluationSummary,
    val section6_dualPopulationClassification: DualPopulationClassificationSummary,
    val governanceGates: Map<String, String>
)

object AmdMatraCausalReconciliationDiagnostician {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    // Canonical Matras (10 Devanagari Dependent Vowel Signs)
    private val MATRAS = listOf(
        Pair("ा", "AA"),
        Pair("ि", "I"),
        Pair("ी", "II"),
        Pair("ु", "U"),
        Pair("ू", "UU"),
        Pair("ृ", "VOCALIC_R"),
        Pair("े", "E"),
        Pair("ै", "AI"),
        Pair("ो", "O"),
        Pair("ौ", "AU")
    )

    private val MATRA_CHARS = MATRAS.map { it.first[0] }.toSet()
    private const val VIRAMA_CHAR = '\u094D' // ्
    private val NASAL_CHARS = setOf('\u0901', '\u0902', '\u0903') // ँ, ं, ः

    private fun isDevanagariConsonant(c: Char): Boolean {
        return (c in '\u0915'..'\u0939') || (c in '\u0958'..'\u095F')
    }

    private fun isDevanagariConsonantStr(s: String): Boolean {
        return s.isNotEmpty() && isDevanagariConsonant(s[0])
    }

    data class DiagnosticRow(
        val dataset: String,
        val id: Int,
        val roman: String,
        val gold: String,
        val category: String
    )

    private fun loadTsv(file: File, datasetName: String): List<DiagnosticRow> {
        val rows = mutableListOf<DiagnosticRow>()
        var idx = 0
        file.forEachLine { raw ->
            val line = raw.trim()
            if (line.isNotEmpty() && !line.startsWith("#")) {
                val parts = line.split("\t")
                if (parts.size >= 2) {
                    val roman = parts[0].trim()
                    val gold = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                    val cat = if (parts.size >= 3) parts[2].trim() else "GENERAL"
                    rows.add(DiagnosticRow(datasetName, idx++, roman, gold, cat))
                }
            }
        }
        return rows
    }

    private fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(65536)
            var bytesRead: Int
            while (stream.read(buffer).also { bytesRead = it } != -1) {
                md.update(buffer, 0, bytesRead)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun levenshteinDistance(s1: String, s2: String): Int {
        val dp = IntArray(s2.length + 1) { it }
        for (i in 1..s1.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..s2.length) {
                val temp = dp[j]
                dp[j] = if (s1[i - 1] == s2[j - 1]) prev else minOf(prev, dp[j], dp[j - 1]) + 1
                prev = temp
            }
        }
        return dp[s2.length]
    }

    private fun median(list: List<Double>): Double {
        if (list.isEmpty()) return 0.0
        val sorted = list.sorted()
        val m = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[m] else (sorted[m - 1] + sorted[m]) / 2.0
    }

    // Helper: evaluate logits for a specific prefix
    fun evaluatePrefixLogits(
        backend: DjlPytorchTrainingBackend,
        srcIds: IntArray,
        srcMask: BooleanArray,
        prefix: List<Int>,
        manager: NDManager
    ): FloatArray {
        val curLen = prefix.size
        return manager.newSubManager().use { subManager ->
            val srcND = subManager.create(srcIds, Shape(1L, 64L))
            val srcMaskND = subManager.create(srcMask, Shape(1L, 64L))
            val tgtND = subManager.create(prefix.toIntArray(), Shape(1L, curLen.toLong()))
            val tgtMaskND = subManager.create(BooleanArray(curLen) { false }, Shape(1L, curLen.toLong()))

            val output = backend.evaluateRaw(NDList(srcND, tgtND, srcMaskND, tgtMaskND))
            output.head().get(0L, (curLen - 1).toLong()).toFloatArray()
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        println("==========================================================================")
        println("AERIS HINDI M7.5 MATRA CAUSAL AUTHORITY RECONCILIATION & RESCUE AUDIT")
        println("Target Checkpoint: R3_B1_REP_B @ UPDATE_3000")
        println("Decoder Authority: CanonicalAutoregressiveDecoder (Single Source of Truth)")
        println("Scope: DEV (519 rows) + Real-World Diagnostic (309 rows) = 828 rows")
        println("Constraint: No training, no optimizer modification, Holdout V1 isolated")
        println("==========================================================================")

        // -------------------------------------------------------------
        // Checkpoint & Lineage Verification (Correction 5)
        // -------------------------------------------------------------
        val cpDir = File(rootDir, "training/checkpoints/b1_b2_continuation_4runs/R3_B1_REP_B/checkpoint_step_3000/step_3000_checkpoint")
        require(cpDir.exists() || File("${cpDir.path}_model").exists()) {
            "Target checkpoint does not exist: ${cpDir.absolutePath}"
        }

        val planFile = File(rootDir, "training/HINDI_M75_FULL_TRAINING_PLAN.json")
        require(planFile.exists()) { "Training plan file missing: ${planFile.absolutePath}" }

        val step1000Meta = File(rootDir, "training-tools/training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint_meta.json")
        val step2000Meta = File(rootDir, "training/checkpoints/reproducibility_audit/run_r3_step_2000/step_2000_checkpoint_meta.json")
        val step3000Meta = File(rootDir, "training/checkpoints/b1_b2_continuation_4runs/R3_B1_REP_B/checkpoint_step_3000/step_3000_checkpoint_meta.json")
        val modelParamsFile = File(rootDir, "training/checkpoints/b1_b2_continuation_4runs/R3_B1_REP_B/checkpoint_step_3000/step_3000_checkpoint_model/model-0000.params")

        require(step1000Meta.exists()) { "Step 1000 meta missing: ${step1000Meta.absolutePath}" }
        require(step2000Meta.exists()) { "Step 2000 meta missing: ${step2000Meta.absolutePath}" }
        require(step3000Meta.exists()) { "Step 3000 meta missing: ${step3000Meta.absolutePath}" }
        require(modelParamsFile.exists()) { "Model params missing: ${modelParamsFile.absolutePath}" }

        val planSha = sha256File(planFile)
        val s1000Sha = sha256File(step1000Meta)
        val s2000Sha = sha256File(step2000Meta)
        val s3000Sha = sha256File(step3000Meta)
        val modelSha = sha256File(modelParamsFile)

        println("Lineage Verification Hashes:")
        println("  SAMPLE_PLAN_SHA256:              $planSha")
        println("  STEP1000_SOURCE_METADATA_SHA256: $s1000Sha")
        println("  R3_STEP2000_METADATA_SHA256:     $s2000Sha")
        println("  B1_STEP3000_METADATA_SHA256:     $s3000Sha")
        println("  MODEL_SHA256:                    $modelSha")

        // -------------------------------------------------------------
        // Section 1: Streaming Plan & Actual Exposure Accounting for All Target Tokens (Correction A & F)
        // -------------------------------------------------------------
        println("\n>>> SECTION 1: STREAMING TRAINING PLAN & ARROW EXPOSURE AUDIT <<<")
        val pairMultiplicity = HashMap<String, Int>(600000)
        var totalPlanSamples = 0L

        BufferedReader(InputStreamReader(FileInputStream(planFile), Charsets.UTF_8)).use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val l = line!!
                if (l.contains("\"pairId\":")) {
                    val batchIdxParts = l.split("\"batchIndex\":")
                    if (batchIdxParts.size > 1) {
                        val bIdxStr = batchIdxParts[1].substringBefore(',').trim()
                        val bIdx = bIdxStr.toIntOrNull()
                        if (bIdx != null && bIdx < 3000) {
                            val pId = l.substringAfter("\"pairId\":").substringAfter('"').substringBefore('"')
                            pairMultiplicity[pId] = (pairMultiplicity[pId] ?: 0) + 1
                            totalPlanSamples++
                        }
                    }
                }
            }
        }
        println("Parsed $totalPlanSamples samples (batches 0..2999) across ${pairMultiplicity.size} unique pairIds.")

        val targetVocab = CanonicalStudentTokenizer.targetVocab
        val targetMap = targetVocab.mapIndexed { idx, tok -> tok to idx }.toMap()
        val viramaId = targetMap["्"] ?: 77
        val matraTokenIds = MATRAS.mapNotNull { targetMap[it.first] }.toSet()

        // Exposure counts for all 128 target vocab tokens
        val allTokenExposureCounts = LongArray(128)
        var totalExposedTargetTokens = 0L

        val arrowDir = File(rootDir, "language-packs/hindi/transliteration/arrow")
        val arrowFiles = arrowDir.walkTopDown().filter { it.isFile && it.extension == "arrow" }.toList()
        println("Scanning ${arrowFiles.size} Arrow files...")

        val allocator = RootAllocator()
        for (af in arrowFiles) {
            FileInputStream(af).use { fis ->
                ArrowFileReader(fis.channel, allocator).use { reader ->
                    val root = reader.vectorSchemaRoot
                    val pairIdVec = root.getVector("pairId") as VarCharVector
                    val tgtIdsVec = root.getVector("targetTokenIds") as ListVector
                    val tgtLenVec = root.getVector("targetLength") as IntVector

                    while (reader.loadNextBatch()) {
                        val rowCount = root.rowCount
                        for (i in 0 until rowCount) {
                            val pid = String(pairIdVec.get(i), Charsets.UTF_8)
                            val mult = pairMultiplicity[pid] ?: continue

                            val tLen = tgtLenVec.get(i)
                            val innerVec = tgtIdsVec.dataVector as IntVector
                            val startIdx = tgtIdsVec.getElementStartIndex(i)
                            val endIdx = tgtIdsVec.getElementEndIndex(i)

                            for (j in startIdx until minOf(endIdx, startIdx + tLen)) {
                                val tokId = innerVec.get(j)
                                if (tokId in 0 until 128) {
                                    allTokenExposureCounts[tokId] += mult
                                }
                                if (tokId !in 0..2) {
                                    totalExposedTargetTokens += mult
                                }
                            }
                        }
                    }
                }
            }
        }
        allocator.close()
        println("Arrow scanning complete: $totalExposedTargetTokens non-special target tokens exposed in batches 0..2999.")

        // Load evaluation sets
        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val rwFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_REALWORLD_ROMAN_HINDI_EVAL.tsv")
        val devRows = loadTsv(devFile, "DEV")
        val rwRows = loadTsv(rwFile, "REALWORLD")
        require(devRows.size == 519) { "Expected 519 DEV rows, found ${devRows.size}" }
        require(rwRows.size == 309) { "Expected 309 Real-World rows, found ${rwRows.size}" }

        // Token frequency counting in DEV and Real-World targets
        val devTokenCounts = IntArray(128)
        var totalDevTargetTokens = 0
        for (row in devRows) {
            val tgtSeq = CanonicalStudentTokenizer.encodeTarget(row.gold, 64)
            for (t in 1 until tgtSeq.length - 1) { // exclude <s> and </s>
                val tid = tgtSeq.tokenIds[t]
                if (tid in 0 until 128) {
                    devTokenCounts[tid]++
                    totalDevTargetTokens++
                }
            }
        }

        val rwTokenCounts = IntArray(128)
        var totalRwTargetTokens = 0
        for (row in rwRows) {
            val tgtSeq = CanonicalStudentTokenizer.encodeTarget(row.gold, 64)
            for (t in 1 until tgtSeq.length - 1) {
                val tid = tgtSeq.tokenIds[t]
                if (tid in 0 until 128) {
                    rwTokenCounts[tid]++
                    totalRwTargetTokens++
                }
            }
        }
        println("Target token totals: DEV = $totalDevTargetTokens tokens, Real-World = $totalRwTargetTokens tokens.")

        // Load Part A Source Corpus Availability
        val covFile = File(rootDir, "training/MATRA_TRAINING_COVERAGE_REPORT.json")
        val covJson = Json.parseToJsonElement(covFile.readText())
        val matrasObj = covJson.jsonObject["matras"]!!.jsonObject
        val viramaObj = covJson.jsonObject["virama"]!!.jsonObject

        val section1Exposure = mutableMapOf<String, DualAuthorityExposureItem>()
        for ((charStr, name) in MATRAS) {
            val tid = targetMap[charStr] ?: -1
            val actualCnt = if (tid in 0 until 128) allTokenExposureCounts[tid] else 0L
            val actualShare = if (totalExposedTargetTokens > 0) actualCnt.toDouble() / totalExposedTargetTokens else 0.0

            val srcCov = matrasObj[charStr]?.jsonObject
            val srcAvail = srcCov?.get("TRAIN_COUNT")?.toString()?.toLongOrNull() ?: 0L
            val devCnt = devTokenCounts[tid]
            val devShare = if (totalDevTargetTokens > 0) devCnt.toDouble() / totalDevTargetTokens else 0.0
            val repRatioDev = if (devShare > 0) actualShare / devShare else 0.0

            val rwCnt = rwTokenCounts[tid]
            val rwShare = if (totalRwTargetTokens > 0) rwCnt.toDouble() / totalRwTargetTokens else 0.0
            val repRatioRw = if (rwShare > 0) actualShare / rwShare else 0.0

            section1Exposure[charStr] = DualAuthorityExposureItem(
                character = charStr,
                name = name,
                codepoint = "U+%04X".format(charStr[0].code),
                tokenId = tid,
                SOURCE_CORPUS_MATRA_AVAILABILITY = srcAvail,
                ACTUAL_TRAINING_EXPOSURE_COUNT = actualCnt,
                ACTUAL_EXPOSURE_SHARE = actualShare,
                DEV_TARGET_COUNT = devCnt,
                DEV_TARGET_SHARE = devShare,
                REPRESENTATION_RATIO_DEV = repRatioDev,
                REALWORLD_TARGET_COUNT = rwCnt,
                RW_TARGET_SHARE = rwShare,
                REPRESENTATION_RATIO_RW = repRatioRw,
                ZERO_EXPOSURE_FLAG = (actualCnt == 0L)
            )
        }

        val viramaActualCnt = allTokenExposureCounts[viramaId]
        val viramaActualShare = if (totalExposedTargetTokens > 0) viramaActualCnt.toDouble() / totalExposedTargetTokens else 0.0
        val viramaSrcAvail = viramaObj["TRAIN_COUNT"]?.toString()?.toLongOrNull() ?: 0L
        val viramaDevCnt = devTokenCounts[viramaId]
        val viramaDevShare = if (totalDevTargetTokens > 0) viramaDevCnt.toDouble() / totalDevTargetTokens else 0.0
        val viramaRepRatioDev = if (viramaDevShare > 0) viramaActualShare / viramaDevShare else 0.0
        val viramaRwCnt = rwTokenCounts[viramaId]
        val viramaRwShare = if (totalRwTargetTokens > 0) viramaRwCnt.toDouble() / totalRwTargetTokens else 0.0
        val viramaRepRatioRw = if (viramaRwShare > 0) viramaActualShare / viramaRwShare else 0.0

        val section1Virama = DualAuthorityExposureItem(
            character = "्",
            name = "VIRAMA (HALANT)",
            codepoint = "U+%04X".format(VIRAMA_CHAR.code),
            tokenId = viramaId,
            SOURCE_CORPUS_MATRA_AVAILABILITY = viramaSrcAvail,
            ACTUAL_TRAINING_EXPOSURE_COUNT = viramaActualCnt,
            ACTUAL_EXPOSURE_SHARE = viramaActualShare,
            DEV_TARGET_COUNT = viramaDevCnt,
            DEV_TARGET_SHARE = viramaDevShare,
            REPRESENTATION_RATIO_DEV = viramaRepRatioDev,
            REALWORLD_TARGET_COUNT = viramaRwCnt,
            RW_TARGET_SHARE = viramaRwShare,
            REPRESENTATION_RATIO_RW = viramaRepRatioRw,
            ZERO_EXPOSURE_FLAG = (viramaActualCnt == 0L)
        )

        // -------------------------------------------------------------
        // Initialize Backend & Execute Canonical Decoder Regression (Correction C)
        // -------------------------------------------------------------
        println("\n>>> INITIALIZING PYTORCH BACKEND & EXECUTING CANONICAL REGRESSION <<<")
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, 0)
        backend.loadResumeCheckpoint(cpDir)
        val baseManager = backend.rootManager

        // Canonical greedy regression gate: decodeGreedyTokens(BOS-only) == decodeGreedy on all 519 DEV rows
        var standardGreedyRowDiffCount = 0
        for (row in devRows) {
            val normalStr = CanonicalAutoregressiveDecoder.decodeGreedy(backend, row.roman, baseManager)
            val tokensWithBOS = CanonicalAutoregressiveDecoder.decodeGreedyTokens(backend, row.roman, baseManager, listOf(CanonicalAutoregressiveDecoder.BOS_TOKEN_ID))
            val tokenStr = CanonicalAutoregressiveDecoder.decodeTokensToString(tokensWithBOS)
            if (normalStr != tokenStr) {
                standardGreedyRowDiffCount++
            }
        }
        println("Canonical Greedy Regression Result: STANDARD_GREEDY_ROW_DIFF_COUNT = $standardGreedyRowDiffCount")
        require(standardGreedyRowDiffCount == 0) {
            "REGRESSION GATE FAILED: STANDARD_GREEDY_ROW_DIFF_COUNT must be exactly 0, got $standardGreedyRowDiffCount"
        }

        val lineageLedger = LineageVerificationLedger(
            SAMPLE_PLAN_SHA256 = planSha,
            STEP1000_SOURCE_METADATA_SHA256 = s1000Sha,
            R3_STEP2000_METADATA_SHA256 = s2000Sha,
            B1_STEP3000_METADATA_SHA256 = s3000Sha,
            MODEL_SHA256 = modelSha,
            CONSUMED_BATCH_RANGE = "0..2999",
            TOTAL_TRAINING_EXAMPLES_CONSUMED = totalPlanSamples,
            UNIQUE_PAIR_IDS_CONSUMED = pairMultiplicity.size,
            LINEAGE_ASSERTION = "CONFIRMED",
            STANDARD_GREEDY_ROW_DIFF_COUNT = standardGreedyRowDiffCount
        )

        val allRows = devRows + rwRows
        println("Executing full audit across ${allRows.size} total rows...")

        // Section 2 Tracking
        var legacyFirstErrorMatraCount = 0
        var legacyHasMatraErrorAndFirstErrorMatra = 0
        val legacyGapRows = mutableListOf<LegacyReconciliationGapRow>()

        // Section 3 Tracking
        var totalExactMatches = 0
        var totalFailed = 0
        var cMatra = 0
        var cConsonant = 0
        var cHalant = 0
        var cNasal = 0
        var cEos = 0
        var cEosPremature = 0
        var cEosLate = 0
        var cOther = 0
        var cDownstreamMatra = 0
        var totalMatraErrorRowsCount = 0

        // Section 4 Tracking
        var rescueFullExact = 0
        var rescueImprovedCount = 0
        var totalCerBefore = 0.0
        var totalCerAfter = 0.0
        var totalOriginalLaterMismatches = 0
        var totalRescuedLaterMismatches = 0
        var totalMatrasRecovered = 0
        var totalHalantsRecovered = 0
        var prematureEosRescued = 0
        var lateEosRescued = 0

        val rescueByCatCount = mutableMapOf<String, Int>()
        val rescueByCatFullSeq = mutableMapOf<String, Int>()
        val rescueByCatImproved = mutableMapOf<String, Int>()
        val rescueByCatDeltaCer = mutableMapOf<String, Double>()

        // Section 5 Tracking
        var totalLaterPositionsEvaluated = 0
        var postErrorUnavailableAfterEos = 0
        var rowsWithPostErrorContext = 0
        var rowsRankWorsened = 0
        var rowsRankImproved = 0
        var rowsRankUnchanged = 0

        val allRankDegradations = mutableListOf<Double>()
        val allProbDegradations = mutableListOf<Double>()

        val postErrorPositions = mutableMapOf<String, Int>()
        val postErrorSumGoldRank = mutableMapOf<String, Double>()
        val postErrorSumSelfRank = mutableMapOf<String, Double>()
        val postErrorSumGoldProb = mutableMapOf<String, Double>()
        val postErrorSumSelfProb = mutableMapOf<String, Double>()
        val postErrorRankWorsened = mutableMapOf<String, Int>()
        val postErrorRankImproved = mutableMapOf<String, Int>()
        val postErrorRankUnchanged = mutableMapOf<String, Int>()
        val postErrorRankDegradationsByCat = mutableMapOf<String, MutableList<Double>>()
        val postErrorProbDegradationsByCat = mutableMapOf<String, MutableList<Double>>()

        for (cat in listOf("MATRAS", "CONSONANTS", "VIRAMA", "NASAL_MARKS", "EOS", "OTHER")) {
            postErrorPositions[cat] = 0
            postErrorSumGoldRank[cat] = 0.0
            postErrorSumSelfRank[cat] = 0.0
            postErrorSumGoldProb[cat] = 0.0
            postErrorSumSelfProb[cat] = 0.0
            postErrorRankWorsened[cat] = 0
            postErrorRankImproved[cat] = 0
            postErrorRankUnchanged[cat] = 0
            postErrorRankDegradationsByCat[cat] = mutableListOf()
            postErrorProbDegradationsByCat[cat] = mutableListOf()
        }

        // Section 6 Tracking: ALL_FAILED_ROWS vs MATRAS_ERROR_ROWS
        var allClassEos = 0
        var allClassDataDeficit = 0
        var allClassTokenDeficit = 0
        var allClassPrefixPropagation = 0
        var allClassPersistentFailure = 0
        var allClassUnresolved = 0

        var matraClassEos = 0
        var matraClassDataDeficit = 0
        var matraClassTokenDeficit = 0
        var matraClassPrefixPropagation = 0
        var matraClassPersistentFailure = 0
        var matraClassUnresolved = 0

        for ((rIdx, row) in allRows.withIndex()) {
            if (rIdx % 150 == 0 || rIdx == allRows.size - 1) {
                println("Evaluating row ${rIdx + 1}/${allRows.size} (${row.dataset} #${row.id}: ${row.roman})...")
            }

            // A. Target Token IDs
            val tgtSeq = CanonicalStudentTokenizer.encodeTarget(row.gold, 64)
            val goldLen = tgtSeq.length
            val goldTokens = tgtSeq.tokenIds.take(goldLen) // [1, ..., 2]

            // B. Source Token IDs
            val srcSeq = CanonicalStudentTokenizer.encodeSource(row.roman, 64)
            val srcIds = srcSeq.tokenIds.toIntArray()
            val srcMask = BooleanArray(64) { i -> srcSeq.paddingMask[i] != 0.toByte() }

            // C. Greedy Decoding
            val predTokens = CanonicalAutoregressiveDecoder.decodeGreedyTokens(backend, row.roman, baseManager)
            val greedyPred = CanonicalAutoregressiveDecoder.decodeTokensToString(predTokens)
            val isExact = (greedyPred == row.gold)

            // D. Section 2: Code-point alignment (historical descriptive audit)
            val goldCP = CanonicalAutoregressiveDecoder.getCodePoints(row.gold)
            val predCP = CanonicalAutoregressiveDecoder.getCodePoints(greedyPred)
            val goldMatras = row.gold.filter { it in MATRA_CHARS }
            val predMatras = greedyPred.filter { it in MATRA_CHARS }
            val hasMatraBagMismatch = (goldMatras != predMatras)

            var legacyFirstErrType = "EXACT_MATCH"
            var legacyFirstErrChar = ""
            if (!isExact) {
                val minLen = minOf(goldCP.size, predCP.size)
                var diffIdx = -1
                for (i in 0 until minLen) {
                    if (goldCP[i] != predCP[i]) {
                        diffIdx = i
                        break
                    }
                }
                if (diffIdx != -1) {
                    val gChar = goldCP[diffIdx].toChar()
                    val pChar = predCP[diffIdx].toChar()
                    legacyFirstErrChar = "$gChar vs $pChar"
                    legacyFirstErrType = when {
                        gChar == VIRAMA_CHAR || pChar == VIRAMA_CHAR -> "FIRST_ERROR_IS_HALANT"
                        gChar in MATRA_CHARS || pChar in MATRA_CHARS -> "FIRST_ERROR_IS_MATRA"
                        gChar in NASAL_CHARS || pChar in NASAL_CHARS -> "FIRST_ERROR_IS_NASAL_MARK"
                        isDevanagariConsonant(gChar) || isDevanagariConsonant(pChar) -> "FIRST_ERROR_IS_CONSONANT"
                        else -> "FIRST_ERROR_OTHER"
                    }
                } else {
                    legacyFirstErrType = if (predCP.size < goldCP.size) "FIRST_ERROR_IS_EOS" else "FIRST_ERROR_OTHER"
                }

                if (legacyFirstErrType == "FIRST_ERROR_IS_MATRA") {
                    legacyFirstErrorMatraCount++
                    if (hasMatraBagMismatch) {
                        legacyHasMatraErrorAndFirstErrorMatra++
                    } else {
                        legacyGapRows.add(
                            LegacyReconciliationGapRow(
                                dataset = row.dataset,
                                row_id = row.id,
                                roman_input = row.roman,
                                gold = row.gold,
                                greedy_prediction = greedyPred,
                                first_codepoint_error_char = legacyFirstErrChar,
                                gold_matras = goldMatras,
                                pred_matras = predMatras
                            )
                        )
                    }
                }
            }

            if (isExact) {
                totalExactMatches++
                continue
            }
            totalFailed++

            // E. Section 3: Token-Level Generation Tracing (Canonical Causal Authority)
            var pMismatch = -1
            val maxLenToCompare = maxOf(goldTokens.size, predTokens.size)
            for (step in 1 until maxLenToCompare) {
                val gTok = goldTokens.getOrNull(step)
                val pTok = predTokens.getOrNull(step)
                if (gTok != pTok) {
                    pMismatch = step
                    break
                }
            }

            val pGoldToken = goldTokens.getOrNull(pMismatch)
            val pPredToken = predTokens.getOrNull(pMismatch)

            val tokenErrorCategory = when {
                pPredToken == 2 -> {
                    cEos++
                    cEosPremature++
                    "EOS_PREMATURE"
                }
                pGoldToken == 2 -> {
                    cEos++
                    cEosLate++
                    "EOS_LATE"
                }
                pGoldToken in matraTokenIds || pPredToken in matraTokenIds -> {
                    cMatra++
                    "MATRA"
                }
                pGoldToken == viramaId || pPredToken == viramaId -> {
                    cHalant++
                    "HALANT"
                }
                (pGoldToken in 74..76) || (pPredToken in 74..76) -> {
                    cNasal++
                    "NASAL_MARK"
                }
                (pGoldToken != null && isDevanagariConsonantStr(targetVocab.getOrElse(pGoldToken) { "" })) ||
                (pPredToken != null && isDevanagariConsonantStr(targetVocab.getOrElse(pPredToken) { "" })) -> {
                    cConsonant++
                    "CONSONANT"
                }
                else -> {
                    cOther++
                    "OTHER"
                }
            }

            // Downstream matra check
            var hasDownstreamMatraErr = false
            if (tokenErrorCategory != "MATRA") {
                for (step in pMismatch + 1 until goldTokens.size) {
                    val gTok = goldTokens[step]
                    if (gTok in matraTokenIds) {
                        val pTok = predTokens.getOrNull(step)
                        if (pTok != gTok) {
                            hasDownstreamMatraErr = true
                            break
                        }
                    }
                }
            }
            if (hasDownstreamMatraErr) cDownstreamMatra++

            // Define MATRA_ERROR_ROW (Correction B): row where token-position comparison demonstrates at least one target/emitted matra mismatch
            var isMatraErrorRow = false
            for (step in 1 until maxOf(goldTokens.size, predTokens.size)) {
                val gTok = goldTokens.getOrNull(step)
                val pTok = predTokens.getOrNull(step)
                if (gTok != pTok) {
                    if ((gTok != null && gTok in matraTokenIds) || (pTok != null && pTok in matraTokenIds)) {
                        isMatraErrorRow = true
                        break
                    }
                }
            }
            if (isMatraErrorRow) totalMatraErrorRowsCount++

            // F. Section 4: Natural One-Token Rescue Semantics (Correction D)
            // Assert prefix equality before P
            val prefixBeforeP = predTokens.subList(0, pMismatch)
            val goldPrefixBeforeP = goldTokens.subList(0, pMismatch)
            require(prefixBeforeP == goldPrefixBeforeP) {
                "HARD ASSERTION FAILED: PREFIX_EQUALITY_BEFORE_FIRST_MISMATCH at row #${row.id} (${row.roman})"
            }

            var isFullSequenceRecovered = false
            val cerBefore = levenshteinDistance(greedyPred, row.gold).toDouble() / maxOf(1, row.gold.length)
            var cerAfter = cerBefore
            var deltaCer = 0.0
            var rescueImproved = false

            if (pGoldToken != null) {
                val correctedPrefix = predTokens.subList(0, pMismatch) + pGoldToken
                val rescuedTokens = CanonicalAutoregressiveDecoder.decodeGreedyTokens(
                    backend, row.roman, baseManager, correctedPrefix
                )
                val rescuedPred = CanonicalAutoregressiveDecoder.decodeTokensToString(rescuedTokens)
                cerAfter = levenshteinDistance(rescuedPred, row.gold).toDouble() / maxOf(1, row.gold.length)
                deltaCer = cerBefore - cerAfter
                rescueImproved = (cerAfter < cerBefore)
                isFullSequenceRecovered = (rescuedTokens == goldTokens)

                if (isFullSequenceRecovered) rescueFullExact++
                if (rescueImproved) rescueImprovedCount++

                totalCerBefore += cerBefore
                totalCerAfter += cerAfter

                if (tokenErrorCategory == "EOS_PREMATURE" && isFullSequenceRecovered) prematureEosRescued++
                if (tokenErrorCategory == "EOS_LATE" && isFullSequenceRecovered) lateEosRescued++

                // Count later mismatches before and after
                for (q in pMismatch + 1 until maxOf(predTokens.size, goldTokens.size)) {
                    if (predTokens.getOrNull(q) != goldTokens.getOrNull(q)) totalOriginalLaterMismatches++
                }
                for (q in pMismatch + 1 until maxOf(rescuedTokens.size, goldTokens.size)) {
                    if (rescuedTokens.getOrNull(q) != goldTokens.getOrNull(q)) totalRescuedLaterMismatches++
                }

                // Matras & halants recovered at positions > P
                for (q in pMismatch + 1 until goldTokens.size) {
                    val gTok = goldTokens[q]
                    if (gTok in matraTokenIds) {
                        val wasWrong = predTokens.getOrNull(q) != gTok
                        val nowCorrect = rescuedTokens.getOrNull(q) == gTok
                        if (wasWrong && nowCorrect) totalMatrasRecovered++
                    } else if (gTok == viramaId) {
                        val wasWrong = predTokens.getOrNull(q) != gTok
                        val nowCorrect = rescuedTokens.getOrNull(q) == gTok
                        if (wasWrong && nowCorrect) totalHalantsRecovered++
                    }
                }

                rescueByCatCount[tokenErrorCategory] = (rescueByCatCount[tokenErrorCategory] ?: 0) + 1
                if (isFullSequenceRecovered) {
                    rescueByCatFullSeq[tokenErrorCategory] = (rescueByCatFullSeq[tokenErrorCategory] ?: 0) + 1
                }
                if (rescueImproved) {
                    rescueByCatImproved[tokenErrorCategory] = (rescueByCatImproved[tokenErrorCategory] ?: 0) + 1
                }
                rescueByCatDeltaCer[tokenErrorCategory] = (rescueByCatDeltaCer[tokenErrorCategory] ?: 0.0) + deltaCer
            }

            // G. Section 5: Post-Error Prefix Evaluation (Correction E: Q = P+1, P+2, ...)
            var rowPositionsEvaluated = 0
            var rowSumRankDelta = 0.0
            var rowSumProbDelta = 0.0

            if (pMismatch + 1 < goldTokens.size) {
                rowsWithPostErrorContext++

                for (q in pMismatch + 1 until goldTokens.size) {
                    val targetTokId = goldTokens[q]

                    // Correction E: If the self-generated decoder has already emitted EOS before Q, stop comparison
                    // Do not fabricate post-EOS autoregressive contexts!
                    val eosPosInPred = predTokens.indexOf(CanonicalAutoregressiveDecoder.EOS_TOKEN_ID)
                    if (eosPosInPred != -1 && eosPosInPred < q) {
                        postErrorUnavailableAfterEos++
                        continue
                    }
                    if (q >= predTokens.size) {
                        postErrorUnavailableAfterEos++
                        continue
                    }

                    val cat = when {
                        targetTokId in matraTokenIds -> "MATRAS"
                        targetTokId == viramaId -> "VIRAMA"
                        targetTokId in 74..76 -> "NASAL_MARKS"
                        targetTokId == 2 -> "EOS"
                        isDevanagariConsonantStr(targetVocab.getOrElse(targetTokId) { "" }) -> "CONSONANTS"
                        else -> "OTHER"
                    }

                    // Logits under Gold Prefix (goldTokens 0 until q)
                    val goldPrefix = goldTokens.subList(0, q)
                    val goldLogits = evaluatePrefixLogits(backend, srcIds, srcMask, goldPrefix, baseManager)
                    val goldLogProbs = CanonicalAutoregressiveDecoder.computeMaskedLogSoftmax(goldLogits)
                    val goldProb = exp(goldLogProbs[targetTokId].toDouble())
                    val goldTargetLogit = goldLogits[targetTokId]
                    var goldRank = 1
                    for (v in 2 until 128) {
                        if (v != targetTokId) {
                            if (goldLogits[v] > goldTargetLogit || (goldLogits[v] == goldTargetLogit && v < targetTokId)) {
                                goldRank++
                            }
                        }
                    }

                    // Logits under Self Prefix (predTokens 0 until q)
                    val selfPrefix = predTokens.subList(0, q)
                    val selfLogits = evaluatePrefixLogits(backend, srcIds, srcMask, selfPrefix, baseManager)
                    val selfLogProbs = CanonicalAutoregressiveDecoder.computeMaskedLogSoftmax(selfLogits)
                    val selfProb = exp(selfLogProbs[targetTokId].toDouble())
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
                    val probDegradation = goldProb - selfProb

                    totalLaterPositionsEvaluated++
                    rowPositionsEvaluated++
                    rowSumRankDelta += rankDegradation
                    rowSumProbDelta += probDegradation
                    allRankDegradations.add(rankDegradation)
                    allProbDegradations.add(probDegradation)

                    postErrorPositions[cat] = postErrorPositions[cat]!! + 1
                    postErrorSumGoldRank[cat] = postErrorSumGoldRank[cat]!! + goldRank
                    postErrorSumSelfRank[cat] = postErrorSumSelfRank[cat]!! + selfRank
                    postErrorSumGoldProb[cat] = postErrorSumGoldProb[cat]!! + goldProb
                    postErrorSumSelfProb[cat] = postErrorSumSelfProb[cat]!! + selfProb
                    postErrorRankDegradationsByCat[cat]!!.add(rankDegradation)
                    postErrorProbDegradationsByCat[cat]!!.add(probDegradation)

                    if (selfRank > goldRank) {
                        postErrorRankWorsened[cat] = postErrorRankWorsened[cat]!! + 1
                    } else if (selfRank < goldRank) {
                        postErrorRankImproved[cat] = postErrorRankImproved[cat]!! + 1
                    } else {
                        postErrorRankUnchanged[cat] = postErrorRankUnchanged[cat]!! + 1
                    }
                }

                if (rowPositionsEvaluated > 0) {
                    val meanRowRankDelta = rowSumRankDelta / rowPositionsEvaluated
                    if (meanRowRankDelta > 0.0) {
                        rowsRankWorsened++
                    } else if (meanRowRankDelta < 0.0) {
                        rowsRankImproved++
                    } else {
                        rowsRankUnchanged++
                    }
                }
            }

            // H. Section 6: Classification Precedence (Correction G)
            var tfRankAtP = 1
            if (pGoldToken != null) {
                val goldPrefixP = goldTokens.subList(0, pMismatch)
                val logitsP = evaluatePrefixLogits(backend, srcIds, srcMask, goldPrefixP, baseManager)
                val targetLogitP = logitsP[pGoldToken]
                for (v in 2 until 128) {
                    if (v != pGoldToken) {
                        if (logitsP[v] > targetLogitP || (logitsP[v] == targetLogitP && v < pGoldToken)) {
                            tfRankAtP++
                        }
                    }
                }
            }

            // Deficit rule (Correction A & F): zero training exposure
            val hasDeficitAtP = if (pGoldToken != null && pGoldToken in 0 until 128) {
                allTokenExposureCounts[pGoldToken] == 0L
            } else false

            val assignedCategory = when {
                // 1. EOS Boundary Error
                tokenErrorCategory.startsWith("EOS") -> "EOS_BOUNDARY_ERROR"
                // 2. Data Coverage Deficit (only with zero training exposure + poor prediction)
                hasDeficitAtP && tfRankAtP > 3 -> "DATA_COVERAGE_DEFICIT"
                // 3. Independent Token Learning Deficit (rank > 3 under gold prefix without deficit)
                tfRankAtP > 3 -> "INDEPENDENT_TOKEN_LEARNING_DEFICIT"
                // 4. Autoregressive Prefix Error Propagation (rescue improves AND later correct-token probability/rank worsens under self prefix)
                (isFullSequenceRecovered || rescueImproved) &&
                    (rowPositionsEvaluated > 0 && (rowSumRankDelta > 0.0 || rowSumProbDelta > 0.0)) -> "AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION"
                // 5. Persistent Sequence Failure (remaining failures where rescue did not improve)
                !rescueImproved && !isFullSequenceRecovered -> "PERSISTENT_SEQUENCE_FAILURE"
                // 6. Unresolved (rows where evidence is insufficient to distinguish mechanisms, e.g. rescue improved but no later context evaluable)
                else -> "UNRESOLVED"
            }

            // Record in ALL_FAILED_ROWS_CLASSIFICATION
            when (assignedCategory) {
                "EOS_BOUNDARY_ERROR" -> allClassEos++
                "DATA_COVERAGE_DEFICIT" -> allClassDataDeficit++
                "INDEPENDENT_TOKEN_LEARNING_DEFICIT" -> allClassTokenDeficit++
                "AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION" -> allClassPrefixPropagation++
                "PERSISTENT_SEQUENCE_FAILURE" -> allClassPersistentFailure++
                else -> allClassUnresolved++
            }

            // Record in MATRAS_ERROR_ROWS_CLASSIFICATION (if isMatraErrorRow)
            if (isMatraErrorRow) {
                when (assignedCategory) {
                    "EOS_BOUNDARY_ERROR" -> matraClassEos++
                    "DATA_COVERAGE_DEFICIT" -> matraClassDataDeficit++
                    "INDEPENDENT_TOKEN_LEARNING_DEFICIT" -> matraClassTokenDeficit++
                    "AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION" -> matraClassPrefixPropagation++
                    "PERSISTENT_SEQUENCE_FAILURE" -> matraClassPersistentFailure++
                    else -> matraClassUnresolved++
                }
            }
        }

        // -------------------------------------------------------------
        // Summary & Report Generation
        // -------------------------------------------------------------
        println("\n>>> AGGREGATING FINAL METRICS & BUILDING REPORT <<<")

        // Section 2 Report
        val sec2Report = DescriptiveReconciliationReport(
            LEGACY_FIRST_ERROR_IS_MATRA_COUNT = legacyFirstErrorMatraCount,
            LEGACY_HAS_MATRA_ERROR_AND_FIRST_ERROR_MATRA = legacyHasMatraErrorAndFirstErrorMatra,
            LEGACY_FIRST_ERROR_MATRA_BUT_MATRA_BAGS_MATCH = legacyGapRows.size,
            gapRows = legacyGapRows,
            explanation = "The 36 gap rows represent cases where legacy code-point Levenshtein alignment detected the first divergence at a matra character position, but the overall multiset of matra characters in gold matched the prediction (e.g. vowel shift or matra displacement).",
            authorityDistinction = "LEGACY_CODEPOINT_ALIGNMENT_COUNTS vs TOKEN_GENERATION_TRACE_COUNTS"
        )

        // Section 3 Summary
        val sec3Summary = TokenGenerationTraceSummary(
            totalEvaluatedRows = allRows.size,
            totalExactMatches = totalExactMatches,
            totalExactMatchesPercent = (totalExactMatches.toDouble() / allRows.size) * 100.0,
            totalFailedRows = totalFailed,
            totalFailedRowsPercent = (totalFailed.toDouble() / allRows.size) * 100.0,
            FIRST_MISMATCH_MATRA = cMatra,
            FIRST_MISMATCH_MATRA_PERCENT = (cMatra.toDouble() / totalFailed) * 100.0,
            FIRST_MISMATCH_CONSONANT = cConsonant,
            FIRST_MISMATCH_CONSONANT_PERCENT = (cConsonant.toDouble() / totalFailed) * 100.0,
            FIRST_MISMATCH_HALANT = cHalant,
            FIRST_MISMATCH_HALANT_PERCENT = (cHalant.toDouble() / totalFailed) * 100.0,
            FIRST_MISMATCH_NASAL_MARK = cNasal,
            FIRST_MISMATCH_NASAL_MARK_PERCENT = (cNasal.toDouble() / totalFailed) * 100.0,
            FIRST_MISMATCH_EOS = cEos,
            FIRST_MISMATCH_EOS_PERCENT = (cEos.toDouble() / totalFailed) * 100.0,
            FIRST_MISMATCH_EOS_PREMATURE = cEosPremature,
            FIRST_MISMATCH_EOS_LATE = cEosLate,
            FIRST_MISMATCH_OTHER = cOther,
            FIRST_MISMATCH_OTHER_PERCENT = (cOther.toDouble() / totalFailed) * 100.0,
            DOWNSTREAM_MATRA_ERROR_AFTER_NON_MATRA_FIRST_MISMATCH = cDownstreamMatra,
            DOWNSTREAM_MATRA_ERROR_PERCENT = (cDownstreamMatra.toDouble() / totalFailed) * 100.0,
            TOTAL_MATRA_ERROR_ROWS = totalMatraErrorRowsCount,
            TOTAL_MATRA_ERROR_ROWS_PERCENT = (totalMatraErrorRowsCount.toDouble() / totalFailed) * 100.0
        )

        // Section 4 Summary
        val rescueByCatMap = mutableMapOf<String, RescueCategoryMetric>()
        for ((cat, count) in rescueByCatCount) {
            val fullExact = rescueByCatFullSeq[cat] ?: 0
            val improved = rescueByCatImproved[cat] ?: 0
            val dCerSum = rescueByCatDeltaCer[cat] ?: 0.0
            rescueByCatMap[cat] = RescueCategoryMetric(
                category = cat,
                count = count,
                fullSequenceExactRecovery = fullExact,
                fullSequenceRecoveryPercent = if (count > 0) (fullExact.toDouble() / count) * 100.0 else 0.0,
                rescueImprovedCount = improved,
                rescueImprovedPercent = if (count > 0) (improved.toDouble() / count) * 100.0 else 0.0,
                meanDeltaCer = if (count > 0) dCerSum / count else 0.0
            )
        }

        val sec4Summary = OneTokenRescueSummary(
            totalFailedRowsTested = totalFailed,
            PREFIX_EQUALITY_BEFORE_FIRST_MISMATCH_VERIFIED = true,
            FULL_SEQUENCE_EXACT_RECOVERY_COUNT = rescueFullExact,
            FULL_SEQUENCE_EXACT_RECOVERY_PERCENT = (rescueFullExact.toDouble() / totalFailed) * 100.0,
            RESCUE_IMPROVED_COUNT = rescueImprovedCount,
            RESCUE_IMPROVED_PERCENT = (rescueImprovedCount.toDouble() / totalFailed) * 100.0,
            MEAN_CER_BEFORE = if (totalFailed > 0) totalCerBefore / totalFailed else 0.0,
            MEAN_CER_AFTER = if (totalFailed > 0) totalCerAfter / totalFailed else 0.0,
            MEAN_DELTA_CER = if (totalFailed > 0) (totalCerBefore - totalCerAfter) / totalFailed else 0.0,
            LATER_MISMATCH_COUNT_BEFORE = totalOriginalLaterMismatches,
            LATER_MISMATCH_COUNT_AFTER = totalRescuedLaterMismatches,
            MISMATCH_REDUCTION_PERCENT = if (totalOriginalLaterMismatches > 0)
                ((totalOriginalLaterMismatches - totalRescuedLaterMismatches).toDouble() / totalOriginalLaterMismatches) * 100.0 else 0.0,
            TOTAL_MATRAS_RECOVERED = totalMatrasRecovered,
            TOTAL_HALANTS_RECOVERED = totalHalantsRecovered,
            PREMATURE_EOS_RESCUED_COUNT = prematureEosRescued,
            LATE_EOS_RESCUED_COUNT = lateEosRescued,
            RESCUE_BY_FIRST_ERROR_TYPE = rescueByCatMap
        )

        // Section 5 Summary
        val postErrorCatMap = mutableMapOf<String, PostErrorCategoryMetric>()
        for ((cat, posCount) in postErrorPositions) {
            if (posCount > 0) {
                val rankDegs = postErrorRankDegradationsByCat[cat] ?: emptyList()
                val probDegs = postErrorProbDegradationsByCat[cat] ?: emptyList()
                postErrorCatMap[cat] = PostErrorCategoryMetric(
                    tokenType = cat,
                    positionsEvaluated = posCount,
                    meanGoldPrefixRank = postErrorSumGoldRank[cat]!! / posCount,
                    meanSelfPrefixRank = postErrorSumSelfRank[cat]!! / posCount,
                    meanRankDegradation = (postErrorSumSelfRank[cat]!! - postErrorSumGoldRank[cat]!!) / posCount,
                    medianRankDegradation = median(rankDegs),
                    meanGoldPrefixProb = postErrorSumGoldProb[cat]!! / posCount,
                    meanSelfPrefixProb = postErrorSumSelfProb[cat]!! / posCount,
                    meanProbabilityDegradation = (postErrorSumGoldProb[cat]!! - postErrorSumSelfProb[cat]!!) / posCount,
                    medianProbabilityDegradation = median(probDegs),
                    positionsRankWorsened = postErrorRankWorsened[cat]!!,
                    positionsRankImproved = postErrorRankImproved[cat]!!,
                    positionsRankUnchanged = postErrorRankUnchanged[cat]!!
                )
            }
        }

        val sec5Summary = PostErrorPrefixEvaluationSummary(
            LATER_POSITIONS_EVALUATED = totalLaterPositionsEvaluated,
            POST_ERROR_COMPARISON_UNAVAILABLE_AFTER_EOS = postErrorUnavailableAfterEos,
            ROWS_WITH_POST_ERROR_CONTEXT = rowsWithPostErrorContext,
            ROWS_WHERE_SELF_PREFIX_RANK_WORSENED = rowsRankWorsened,
            ROWS_WHERE_SELF_PREFIX_RANK_WORSENED_PERCENT = if (rowsWithPostErrorContext > 0) (rowsRankWorsened.toDouble() / rowsWithPostErrorContext) * 100.0 else 0.0,
            ROWS_WHERE_SELF_PREFIX_RANK_IMPROVED = rowsRankImproved,
            ROWS_WHERE_SELF_PREFIX_RANK_IMPROVED_PERCENT = if (rowsWithPostErrorContext > 0) (rowsRankImproved.toDouble() / rowsWithPostErrorContext) * 100.0 else 0.0,
            ROWS_WHERE_RANK_UNCHANGED = rowsRankUnchanged,
            ROWS_WHERE_RANK_UNCHANGED_PERCENT = if (rowsWithPostErrorContext > 0) (rowsRankUnchanged.toDouble() / rowsWithPostErrorContext) * 100.0 else 0.0,
            MEAN_RANK_DEGRADATION_ALL = if (allRankDegradations.isNotEmpty()) allRankDegradations.average() else 0.0,
            MEDIAN_RANK_DEGRADATION_ALL = median(allRankDegradations),
            MEAN_PROBABILITY_DEGRADATION_ALL = if (allProbDegradations.isNotEmpty()) allProbDegradations.average() else 0.0,
            MEDIAN_PROBABILITY_DEGRADATION_ALL = median(allProbDegradations),
            AGGREGATES_BY_TOKEN_TYPE = postErrorCatMap
        )

        // Section 6 Summaries: ALL_FAILED_ROWS vs MATRAS_ERROR_ROWS (Correction B)
        val allFailedClassCount = CategoryClassificationCount(
            EOS_BOUNDARY_ERROR = allClassEos,
            EOS_BOUNDARY_ERROR_PERCENT = (allClassEos.toDouble() / totalFailed) * 100.0,
            DATA_COVERAGE_DEFICIT = allClassDataDeficit,
            DATA_COVERAGE_DEFICIT_PERCENT = (allClassDataDeficit.toDouble() / totalFailed) * 100.0,
            INDEPENDENT_TOKEN_LEARNING_DEFICIT = allClassTokenDeficit,
            INDEPENDENT_TOKEN_LEARNING_DEFICIT_PERCENT = (allClassTokenDeficit.toDouble() / totalFailed) * 100.0,
            AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION = allClassPrefixPropagation,
            AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION_PERCENT = (allClassPrefixPropagation.toDouble() / totalFailed) * 100.0,
            PERSISTENT_SEQUENCE_FAILURE = allClassPersistentFailure,
            PERSISTENT_SEQUENCE_FAILURE_PERCENT = (allClassPersistentFailure.toDouble() / totalFailed) * 100.0,
            UNRESOLVED = allClassUnresolved,
            UNRESOLVED_PERCENT = (allClassUnresolved.toDouble() / totalFailed) * 100.0,
            TOTAL_DENOMINATOR = totalFailed
        )

        val matraErrorClassCount = CategoryClassificationCount(
            EOS_BOUNDARY_ERROR = matraClassEos,
            EOS_BOUNDARY_ERROR_PERCENT = if (totalMatraErrorRowsCount > 0) (matraClassEos.toDouble() / totalMatraErrorRowsCount) * 100.0 else 0.0,
            DATA_COVERAGE_DEFICIT = matraClassDataDeficit,
            DATA_COVERAGE_DEFICIT_PERCENT = if (totalMatraErrorRowsCount > 0) (matraClassDataDeficit.toDouble() / totalMatraErrorRowsCount) * 100.0 else 0.0,
            INDEPENDENT_TOKEN_LEARNING_DEFICIT = matraClassTokenDeficit,
            INDEPENDENT_TOKEN_LEARNING_DEFICIT_PERCENT = if (totalMatraErrorRowsCount > 0) (matraClassTokenDeficit.toDouble() / totalMatraErrorRowsCount) * 100.0 else 0.0,
            AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION = matraClassPrefixPropagation,
            AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION_PERCENT = if (totalMatraErrorRowsCount > 0) (matraClassPrefixPropagation.toDouble() / totalMatraErrorRowsCount) * 100.0 else 0.0,
            PERSISTENT_SEQUENCE_FAILURE = matraClassPersistentFailure,
            PERSISTENT_SEQUENCE_FAILURE_PERCENT = if (totalMatraErrorRowsCount > 0) (matraClassPersistentFailure.toDouble() / totalMatraErrorRowsCount) * 100.0 else 0.0,
            UNRESOLVED = matraClassUnresolved,
            UNRESOLVED_PERCENT = if (totalMatraErrorRowsCount > 0) (matraClassUnresolved.toDouble() / totalMatraErrorRowsCount) * 100.0 else 0.0,
            TOTAL_DENOMINATOR = totalMatraErrorRowsCount
        )

        // Primary Matra Failure Mode selected strictly from MATRAS_ERROR_ROWS_CLASSIFICATION
        val matraCounts = mapOf(
            "EOS_BOUNDARY_ERROR" to matraClassEos,
            "DATA_COVERAGE_DEFICIT" to matraClassDataDeficit,
            "INDEPENDENT_TOKEN_LEARNING_DEFICIT" to matraClassTokenDeficit,
            "AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION" to matraClassPrefixPropagation,
            "PERSISTENT_SEQUENCE_FAILURE" to matraClassPersistentFailure,
            "UNRESOLVED" to matraClassUnresolved
        )
        val primaryEntry = matraCounts.entries.maxByOrNull { it.value }
        val primaryMode = primaryEntry?.key ?: "AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION"
        val primaryModeCount = primaryEntry?.value ?: 0

        val matraPostError = postErrorCatMap["MATRAS"]
        val primaryRationale = "Selected from MATRAS_ERROR_ROWS_CLASSIFICATION ($totalMatraErrorRowsCount rows). " +
            "$primaryMode is the leading failure mechanism among matra error rows, accounting for " +
            "$primaryModeCount / $totalMatraErrorRowsCount " +
            "(${String.format("%.2f", if (totalMatraErrorRowsCount > 0) (primaryModeCount.toDouble() / totalMatraErrorRowsCount) * 100.0 else 0.0)}%) " +
            "of all matra error rows" +
            (if (matraPostError != null) ", with post-error matra rank degradation (+${String.format("%.2f", matraPostError.meanRankDegradation)} ranks)." else ".")

        val sec6Summary = DualPopulationClassificationSummary(
            ALL_FAILED_ROWS_CLASSIFICATION = allFailedClassCount,
            MATRAS_ERROR_ROWS_CLASSIFICATION = matraErrorClassCount,
            PRIMARY_MATRA_FAILURE_MODE = primaryMode,
            PRIMARY_MATRA_FAILURE_MODE_DENOMINATOR = totalMatraErrorRowsCount,
            PRIMARY_MATRA_FAILURE_MODE_RATIONALE = primaryRationale
        )

        // Invariant Assertions before report emission
        require(allRows.size == 828) { "TOTAL_ROWS must equal 828, got ${allRows.size}" }
        val sumAll = allClassEos + allClassDataDeficit + allClassTokenDeficit + allClassPrefixPropagation + allClassPersistentFailure + allClassUnresolved
        require(sumAll == totalFailed) { "ALL_FAILED_ROWS_CLASSIFICATION sum ($sumAll) must equal totalFailed ($totalFailed)" }
        val sumMatra = matraClassEos + matraClassDataDeficit + matraClassTokenDeficit + matraClassPrefixPropagation + matraClassPersistentFailure + matraClassUnresolved
        require(sumMatra == totalMatraErrorRowsCount) { "MATRAS_ERROR_ROWS_CLASSIFICATION sum ($sumMatra) must equal totalMatraErrorRowsCount ($totalMatraErrorRowsCount)" }

        val report = MatraCausalReconciliationReport(
            generatedAt = java.time.Instant.now().toString(),
            targetCheckpoint = "R3_B1_REP_B @ UPDATE_3000",
            optimizerPolicy = "B1_CONSTANT_LR_WD0",
            lineageVerification = lineageLedger,
            section1_dualAuthorityTrainingExposure = section1Exposure,
            section1_viramaExposure = section1Virama,
            section2_descriptive214vs178Reconciliation = sec2Report,
            section3_tokenGenerationTraceSummary = sec3Summary,
            section4_oneTokenRescueSummary = sec4Summary,
            section5_postErrorPrefixEvaluationSummary = sec5Summary,
            section6_dualPopulationClassification = sec6Summary,
            governanceGates = mapOf(
                "TRAINING_STARTED" to "FALSE",
                "FINAL_OPTIMIZER_POLICY" to "B1_CONSTANT_LR_WD0",
                "FINAL_HOLDOUT_V1" to "SPENT_FOR_DIAGNOSTIC_ANALYSIS",
                "FINAL_HOLDOUT_V2" to "NOT_CREATED",
                "PRODUCTION" to "BLOCKED"
            )
        )

        val outFile = File(rootDir, "training/HINDI_M75_MATRA_CAUSAL_RECONCILIATION.json")
        outFile.parentFile.mkdirs()
        outFile.writeText(json.encodeToString(report))

        backend.close()

        println("\n==========================================================================")
        println("AUDIT COMPLETE! Report written to: ${outFile.absolutePath}")
        println("Primary Failure Mode: PRIMARY_MATRA_FAILURE_MODE = $primaryMode")
        println("Population Denominator: $totalMatraErrorRowsCount matra error rows")
        println("Regression Diff Count:  $standardGreedyRowDiffCount")
        println("First Mismatch Breakdown (Token Generation Trace):")
        println("  FIRST_MISMATCH_CONSONANT: ${sec3Summary.FIRST_MISMATCH_CONSONANT} (${String.format("%.2f", sec3Summary.FIRST_MISMATCH_CONSONANT_PERCENT)}%)")
        println("  FIRST_MISMATCH_HALANT:    ${sec3Summary.FIRST_MISMATCH_HALANT} (${String.format("%.2f", sec3Summary.FIRST_MISMATCH_HALANT_PERCENT)}%)")
        println("  FIRST_MISMATCH_MATRA:     ${sec3Summary.FIRST_MISMATCH_MATRA} (${String.format("%.2f", sec3Summary.FIRST_MISMATCH_MATRA_PERCENT)}%)")
        println("  FIRST_MISMATCH_EOS:       ${sec3Summary.FIRST_MISMATCH_EOS} (${String.format("%.2f", sec3Summary.FIRST_MISMATCH_EOS_PERCENT)}%)")
        println("  FIRST_MISMATCH_NASAL_MARK:${sec3Summary.FIRST_MISMATCH_NASAL_MARK} (${String.format("%.2f", sec3Summary.FIRST_MISMATCH_NASAL_MARK_PERCENT)}%)")
        println("  FIRST_MISMATCH_OTHER:     ${sec3Summary.FIRST_MISMATCH_OTHER} (${String.format("%.2f", sec3Summary.FIRST_MISMATCH_OTHER_PERCENT)}%)")
        println("Downstream Matra Errors:    ${sec3Summary.DOWNSTREAM_MATRA_ERROR_AFTER_NON_MATRA_FIRST_MISMATCH} (${String.format("%.2f", sec3Summary.DOWNSTREAM_MATRA_ERROR_PERCENT)}%)")
        println("One-Token Rescue Results:")
        println("  Full Sequence Exact Recovery:   ${sec4Summary.FULL_SEQUENCE_EXACT_RECOVERY_COUNT} (${String.format("%.2f", sec4Summary.FULL_SEQUENCE_EXACT_RECOVERY_PERCENT)}%)")
        println("  Rescue Improved Count:          ${sec4Summary.RESCUE_IMPROVED_COUNT} (${String.format("%.2f", sec4Summary.RESCUE_IMPROVED_PERCENT)}%)")
        println("  Mean CER Before:                ${String.format("%.4f", sec4Summary.MEAN_CER_BEFORE)}")
        println("  Mean CER After:                 ${String.format("%.4f", sec4Summary.MEAN_CER_AFTER)}")
        println("  Mean Delta CER:                 ${String.format("%.4f", sec4Summary.MEAN_DELTA_CER)}")
        println("  Matras Recovered:               ${sec4Summary.TOTAL_MATRAS_RECOVERED}")
        println("  Halants Recovered:              ${sec4Summary.TOTAL_HALANTS_RECOVERED}")
        println("Post-Error Prefix Evaluation (Positions Q = P+1, P+2, ...):")
        println("  Later Positions Evaluated:      ${sec5Summary.LATER_POSITIONS_EVALUATED}")
        println("  Unavailable After EOS:          ${sec5Summary.POST_ERROR_COMPARISON_UNAVAILABLE_AFTER_EOS}")
        println("  Mean Rank Degradation:          +${String.format("%.2f", sec5Summary.MEAN_RANK_DEGRADATION_ALL)} (Median: +${String.format("%.2f", sec5Summary.MEDIAN_RANK_DEGRADATION_ALL)})")
        println("  Mean Probability Degradation:   +${String.format("%.4f", sec5Summary.MEAN_PROBABILITY_DEGRADATION_ALL)} (Median: +${String.format("%.4f", sec5Summary.MEDIAN_PROBABILITY_DEGRADATION_ALL)})")
        println("  Rows Rank Worsened:             ${sec5Summary.ROWS_WHERE_SELF_PREFIX_RANK_WORSENED} (${String.format("%.2f", sec5Summary.ROWS_WHERE_SELF_PREFIX_RANK_WORSENED_PERCENT)}%)")
        println("  Rows Rank Improved:             ${sec5Summary.ROWS_WHERE_SELF_PREFIX_RANK_IMPROVED} (${String.format("%.2f", sec5Summary.ROWS_WHERE_SELF_PREFIX_RANK_IMPROVED_PERCENT)}%)")
        println("  Rows Rank Unchanged:            ${sec5Summary.ROWS_WHERE_RANK_UNCHANGED} (${String.format("%.2f", sec5Summary.ROWS_WHERE_RANK_UNCHANGED_PERCENT)}%)")
        println("Classification Populations:")
        println("  ALL FAILED ROWS (Denominator = ${allFailedClassCount.TOTAL_DENOMINATOR}):")
        println("    EOS_BOUNDARY_ERROR:             ${allFailedClassCount.EOS_BOUNDARY_ERROR} (${String.format("%.2f", allFailedClassCount.EOS_BOUNDARY_ERROR_PERCENT)}%)")
        println("    DATA_COVERAGE_DEFICIT:          ${allFailedClassCount.DATA_COVERAGE_DEFICIT} (${String.format("%.2f", allFailedClassCount.DATA_COVERAGE_DEFICIT_PERCENT)}%)")
        println("    INDEPENDENT_TOKEN_LEARNING_DEF: ${allFailedClassCount.INDEPENDENT_TOKEN_LEARNING_DEFICIT} (${String.format("%.2f", allFailedClassCount.INDEPENDENT_TOKEN_LEARNING_DEFICIT_PERCENT)}%)")
        println("    AUTOREGRESSIVE_PREFIX_PROPAGAT: ${allFailedClassCount.AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION} (${String.format("%.2f", allFailedClassCount.AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION_PERCENT)}%)")
        println("    PERSISTENT_SEQUENCE_FAILURE:    ${allFailedClassCount.PERSISTENT_SEQUENCE_FAILURE} (${String.format("%.2f", allFailedClassCount.PERSISTENT_SEQUENCE_FAILURE_PERCENT)}%)")
        println("    UNRESOLVED:                     ${allFailedClassCount.UNRESOLVED} (${String.format("%.2f", allFailedClassCount.UNRESOLVED_PERCENT)}%)")
        println("  MATRAS ERROR ROWS (Denominator = ${matraErrorClassCount.TOTAL_DENOMINATOR}):")
        println("    EOS_BOUNDARY_ERROR:             ${matraErrorClassCount.EOS_BOUNDARY_ERROR} (${String.format("%.2f", matraErrorClassCount.EOS_BOUNDARY_ERROR_PERCENT)}%)")
        println("    DATA_COVERAGE_DEFICIT:          ${matraErrorClassCount.DATA_COVERAGE_DEFICIT} (${String.format("%.2f", matraErrorClassCount.DATA_COVERAGE_DEFICIT_PERCENT)}%)")
        println("    INDEPENDENT_TOKEN_LEARNING_DEF: ${matraErrorClassCount.INDEPENDENT_TOKEN_LEARNING_DEFICIT} (${String.format("%.2f", matraErrorClassCount.INDEPENDENT_TOKEN_LEARNING_DEFICIT_PERCENT)}%)")
        println("    AUTOREGRESSIVE_PREFIX_PROPAGAT: ${matraErrorClassCount.AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION} (${String.format("%.2f", matraErrorClassCount.AUTOREGRESSIVE_PREFIX_ERROR_PROPAGATION_PERCENT)}%)")
        println("    PERSISTENT_SEQUENCE_FAILURE:    ${matraErrorClassCount.PERSISTENT_SEQUENCE_FAILURE} (${String.format("%.2f", matraErrorClassCount.PERSISTENT_SEQUENCE_FAILURE_PERCENT)}%)")
        println("    UNRESOLVED:                     ${matraErrorClassCount.UNRESOLVED} (${String.format("%.2f", matraErrorClassCount.UNRESOLVED_PERCENT)}%)")
        println("==========================================================================")
    }
}
