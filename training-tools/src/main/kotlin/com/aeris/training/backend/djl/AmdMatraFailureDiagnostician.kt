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
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln

@Serializable
data class MatraCoverageItem(
    val character: String,
    val name: String,
    val codepoint: String,
    val TRAIN_COUNT: Long,
    val TRAIN_PERCENT: Double,
    val DEV_COUNT: Int,
    val DEV_PERCENT: Double,
    val REALWORLD_COUNT: Int,
    val REALWORLD_PERCENT: Double,
    val UNIQUE_PRECEDING_CONSONANTS_TRAIN: Int,
    val UNIQUE_PRECEDING_CONSONANTS_DEV: Int,
    val UNIQUE_PRECEDING_CONSONANTS_RW: Int,
    val TOP_ROMAN_INPUT_PATTERNS: List<String>,
    val TRAIN_TO_DEV_FREQUENCY_RATIO: Double
)

@Serializable
data class TeacherForcedMatraMetric(
    val character: String,
    val name: String,
    val tokenId: Int,
    val TARGET_OCCURRENCES: Int,
    val TOP1_CORRECT: Int,
    val TOP1_PERCENTAGE: Double,
    val TOP3_CORRECT: Int,
    val TOP3_PERCENTAGE: Double,
    val MEAN_TARGET_RANK: Double,
    val MEAN_TARGET_PROBABILITY: Double,
    val MEAN_TOKEN_NLL: Double
)

@Serializable
data class TeacherForcedAggregateBaseline(
    val groupName: String,
    val TARGET_OCCURRENCES: Int,
    val TOP1_CORRECT: Int,
    val TOP1_PERCENTAGE: Double,
    val TOP3_CORRECT: Int,
    val TOP3_PERCENTAGE: Double,
    val MEAN_TARGET_RANK: Double,
    val MEAN_TARGET_PROBABILITY: Double,
    val MEAN_TOKEN_NLL: Double
)

@Serializable
data class AutoregressiveFirstErrorAnalysis(
    val totalEvaluatedRows: Int,
    val totalExactMatches: Int,
    val totalFailedRows: Int,
    val FIRST_ERROR_IS_MATRA: Int,
    val FIRST_ERROR_IS_MATRA_PERCENT: Double,
    val FIRST_ERROR_IS_CONSONANT: Int,
    val FIRST_ERROR_IS_CONSONANT_PERCENT: Double,
    val FIRST_ERROR_IS_HALANT: Int,
    val FIRST_ERROR_IS_HALANT_PERCENT: Double,
    val FIRST_ERROR_IS_NASAL_MARK: Int,
    val FIRST_ERROR_IS_NASAL_MARK_PERCENT: Double,
    val FIRST_ERROR_IS_EOS: Int,
    val FIRST_ERROR_IS_EOS_PERCENT: Double,
    val FIRST_ERROR_OTHER: Int,
    val FIRST_ERROR_OTHER_PERCENT: Double,
    val TOTAL_FAILED_ROWS_WITH_MATRA_ERROR: Int,
    val LATER_MATRA_ERRORS_AFTER_EARLIER_NON_MATRA_MISTAKE: Int,
    val LATER_MATRA_ERRORS_AFTER_EARLIER_NON_MATRA_MISTAKE_PERCENT: Double,
    val INDEPENDENT_PRIMARY_MATRA_ERRORS: Int,
    val INDEPENDENT_PRIMARY_MATRA_ERRORS_PERCENT: Double
)

@Serializable
data class MatraGovernanceClassification(
    val categoryName: String,
    val positionCount: Int,
    val positionPercent: Double,
    val exampleCount: Int,
    val examplePercent: Double,
    val description: String
)

@Serializable
data class RepresentativeMatraExample(
    val dataset: String,
    val row_id: Int,
    val roman_input: String,
    val gold: String,
    val greedy_prediction: String,
    val first_error_position: Int?,
    val first_error_type: String,
    val target_matra: String,
    val teacher_forced_correct_rank: List<Int>,
    val teacher_forced_top1: Boolean,
    val autoregressive_result: String
)

@Serializable
data class MatraFailureDiagnosticReport(
    val reportSchemaVersion: String = "1.0.0",
    val generatedAt: String,
    val evaluatedCheckpoint: String,
    val checkpointLedger: Map<String, String>,
    val sectionA_trainingCoverage: Map<String, MatraCoverageItem>,
    val sectionA_viramaCoverage: MatraCoverageItem,
    val sectionB_teacherForcedMatras: List<TeacherForcedMatraMetric>,
    val sectionB_viramaMetric: TeacherForcedMatraMetric,
    val sectionB_baselineAggregates: List<TeacherForcedAggregateBaseline>,
    val sectionC_firstErrorAnalysis: AutoregressiveFirstErrorAnalysis,
    val sectionD_governingCasesPositions: List<MatraGovernanceClassification>,
    val sectionD_governingCasesExamples: List<MatraGovernanceClassification>,
    val sectionE_representativeExamples: List<RepresentativeMatraExample>,
    val finalClassification: String,
    val top3SmallestDiscriminatingExperiments: List<String>,
    val governanceGates: Map<String, String>
)

object AmdMatraFailureDiagnostician {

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

    fun buildCheckpointLedger(cpDir: File, block: DjlAerisTransformerBlock): Map<String, String> {
        val ledger = mutableMapOf<String, String>()
        ledger["CANDIDATE_NAME"] = "R3_B1_REP_B @ UPDATE_3000"
        ledger["PHYSICAL_PATH"] = cpDir.absolutePath

        val parent = cpDir.parentFile ?: File(".")
        val prefix = cpDir.name

        // 1. Model params
        val modelDir = File(cpDir.path + "_model")
        val modelParamsFile = if (modelDir.exists()) {
            File(modelDir, "model-0000.params")
        } else {
            File(cpDir, "model-0000.params")
        }
        require(modelParamsFile.exists()) { "model-0000.params not found at ${modelParamsFile.absolutePath}" }
        ledger["MODEL_FILENAME"] = modelParamsFile.name
        ledger["MODEL_SHA256"] = sha256File(modelParamsFile)

        // 2. Optimizer manifest
        val optManifest = File(parent, "${prefix}_optimizer_manifest.json").takeIf { it.exists() }
            ?: File(cpDir, "optimizer_manifest.json").takeIf { it.exists() }
            ?: error("optimizer_manifest.json not found for prefix $prefix in ${parent.absolutePath}")
        ledger["OPTIMIZER_MANIFEST_FILENAME"] = optManifest.name
        ledger["OPTIMIZER_MANIFEST_SHA256"] = sha256File(optManifest)

        // 3. Optimizer tensors
        val optTensors = File(parent, "${prefix}_optimizer_tensors.ndlist").takeIf { it.exists() }
            ?: File(cpDir, "optimizer_tensors.ndlist").takeIf { it.exists() }
            ?: error("optimizer_tensors.ndlist not found for prefix $prefix in ${parent.absolutePath}")
        ledger["OPTIMIZER_TENSORS_FILENAME"] = optTensors.name
        ledger["OPTIMIZER_TENSORS_SHA256"] = sha256File(optTensors)

        // 4. Meta JSON
        val metaFile = File(parent, "${prefix}_meta.json").takeIf { it.exists() }
            ?: File(cpDir, "meta.json").takeIf { it.exists() }
            ?: error("meta.json not found for prefix $prefix in ${parent.absolutePath}")
        ledger["META_FILENAME"] = metaFile.name
        ledger["META_SHA256"] = sha256File(metaFile)

        // 5. In-Memory Canonical Model Fingerprint
        ledger["CANONICAL_MODEL_FP"] = CanonicalModelFingerprint.compute(block)

        return ledger
    }

    data class TokenPositionEval(
        val positionInTarget: Int,
        val targetCharOrToken: String,
        val tokenId: Int,
        val isMatra: Boolean,
        val isVirama: Boolean,
        val isConsonant: Boolean,
        val rank: Int,
        val probability: Double,
        val nll: Double,
        val top1Correct: Boolean,
        val top3Correct: Boolean
    )

    data class RowEvaluationResult(
        val row: DiagnosticRow,
        val greedyPrediction: String,
        val tokenEvals: List<TokenPositionEval>,
        val firstErrorPos: Int?,
        val firstErrorType: String,
        val isExactMatch: Boolean,
        val hasMatraErrorInGreedy: Boolean,
        val matraErrorIsDownstream: Boolean
    )

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        println("==========================================================================")
        println("AERIS HINDI M7.5 MATRA FAILURE DIAGNOSTIC")
        println("Target Checkpoint: R3_B1_REP_B @ UPDATE_3000")
        println("Decoder Authority: CanonicalAutoregressiveDecoder (PAD/BOS Masked Softmax)")
        println("Scope: DEV (519 rows) + Real-World Diagnostic (309 rows)")
        println("Constraint: No training, no optimizer modification, Holdout V1 strictly isolated")
        println("==========================================================================")

        val cpDir = File(rootDir, "training/checkpoints/b1_b2_continuation_4runs/R3_B1_REP_B/checkpoint_step_3000/step_3000_checkpoint")
        require(cpDir.exists() || File("${cpDir.path}_model").exists()) {
            "Target checkpoint does not exist: ${cpDir.absolutePath}"
        }

        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val rwFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_REALWORLD_ROMAN_HINDI_EVAL.tsv")
        require(devFile.exists()) { "Canonical DEV set missing: ${devFile.absolutePath}" }
        require(rwFile.exists()) { "Real-World Diagnostic set missing: ${rwFile.absolutePath}" }

        val devRows = loadTsv(devFile, "DEV")
        val rwRows = loadTsv(rwFile, "REALWORLD")
        require(devRows.size == 519) { "Expected 519 DEV rows, found ${devRows.size}" }
        require(rwRows.size == 309) { "Expected 309 Real-World rows, found ${rwRows.size}" }
        println("Loaded ${devRows.size} DEV rows and ${rwRows.size} Real-World rows.")

        // Section A: Load precomputed training coverage
        val covFile = File(rootDir, "training/MATRA_TRAINING_COVERAGE_REPORT.json")
        require(covFile.exists()) { "Part A Matra Training Coverage report missing: ${covFile.absolutePath}" }
        val covJson = Json.parseToJsonElement(covFile.readText()).jsonObject
        val matrasObj = covJson["matras"]!!.jsonObject
        val viramaObj = covJson["virama"]!!.jsonObject

        val sectionACoverage = mutableMapOf<String, MatraCoverageItem>()
        for ((k, v) in matrasObj) {
            val item = json.decodeFromString<MatraCoverageItem>(v.toString())
            sectionACoverage[k] = item
        }
        val sectionAVirama = json.decodeFromString<MatraCoverageItem>(viramaObj.toString())
        println("Section A: Training coverage loaded successfully for 10 matras and virama.")

        // Initialize backend and load checkpoint
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, 0)
        backend.loadResumeCheckpoint(cpDir)
        println("Loaded model checkpoint from: ${cpDir.absolutePath}")
        val baseManager = backend.rootManager
        val ledger = buildCheckpointLedger(cpDir, backend.transformerBlock)

        val targetVocab = CanonicalStudentTokenizer.targetVocab
        val targetMap = targetVocab.mapIndexed { idx, tok -> tok to idx }.toMap()

        val allRows = devRows + rwRows
        val evaluatedResults = mutableListOf<RowEvaluationResult>()

        println("\n>>> EXECUTING TEACHER-FORCED & AUTOREGRESSIVE EVALUATION (${allRows.size} ROWS) <<<")
        val startTime = System.currentTimeMillis()

        for ((rIdx, row) in allRows.withIndex()) {
            if (rIdx % 150 == 0 || rIdx == allRows.size - 1) {
                println("Processing row ${rIdx + 1}/${allRows.size} (${row.dataset} #${row.id}: ${row.roman})...")
            }

            // 1. Autoregressive greedy prediction
            val greedyPred = CanonicalAutoregressiveDecoder.decodeGreedy(backend, row.roman, baseManager)

            // 2. Tokenize source and target for Teacher-Forced evaluation
            val srcSeq = CanonicalStudentTokenizer.encodeSource(row.roman, 64)
            val tgtSeq = CanonicalStudentTokenizer.encodeTarget(row.gold, 64)

            val srcIds = srcSeq.tokenIds.toIntArray()
            val srcMask = BooleanArray(64) { i -> srcSeq.paddingMask[i] != 0.toByte() }

            val goldLen = tgtSeq.length
            val goldTokens = tgtSeq.tokenIds.take(goldLen) // includes <s> (1) at index 0 and </s> (2) at index goldLen - 1

            // 3. Teacher-forced next-token evaluation for every target position
            val tokenEvals = mutableListOf<TokenPositionEval>()

            baseManager.newSubManager().use { rowManager ->
                val srcND = rowManager.create(srcIds, Shape(1L, 64L))
                val srcMaskND = rowManager.create(srcMask, Shape(1L, 64L))

                // For each position pos in 1 until goldLen: prefix is goldTokens[0 until pos]
                for (pos in 1 until goldLen) {
                    val targetTokenId = goldTokens[pos]
                    val targetTokenStr = if (targetTokenId in targetVocab.indices) targetVocab[targetTokenId] else "<unk>"
                    val prefix = goldTokens.subList(0, pos)
                    val curLen = prefix.size

                    val logits = rowManager.newSubManager().use { stepManager ->
                        val tgtND = stepManager.create(prefix.toIntArray(), Shape(1L, curLen.toLong()))
                        val tgtMaskND = stepManager.create(BooleanArray(curLen) { false }, Shape(1L, curLen.toLong()))
                        val output = backend.evaluateRaw(NDList(srcND, tgtND, srcMaskND, tgtMaskND))
                        output.head().get(0L, (curLen - 1).toLong()).toFloatArray()
                    }

                    // Masked log-softmax excluding PAD (0) and BOS (1)
                    val logProbs = CanonicalAutoregressiveDecoder.computeMaskedLogSoftmax(logits)
                    val targetLogit = logits[targetTokenId]

                    // Rank: count valid tokens with strictly higher logit, with deterministic tie-break
                    var rank = 1
                    for (v in 2 until 128) {
                        if (v != targetTokenId) {
                            if (logits[v] > targetLogit) {
                                rank++
                            } else if (logits[v] == targetLogit && v < targetTokenId) {
                                rank++
                            }
                        }
                    }

                    val prob = exp(logProbs[targetTokenId])
                    val nll = -logProbs[targetTokenId]

                    val isMatra = targetTokenStr in MATRAS.map { it.first }
                    val isVirama = targetTokenStr == "्"
                    val isConsonant = targetTokenStr.length == 1 && isDevanagariConsonant(targetTokenStr[0])

                    tokenEvals.add(
                        TokenPositionEval(
                            positionInTarget = pos - 1, // 0-based index in gold string characters
                            targetCharOrToken = targetTokenStr,
                            tokenId = targetTokenId,
                            isMatra = isMatra,
                            isVirama = isVirama,
                            isConsonant = isConsonant,
                            rank = rank,
                            probability = prob,
                            nll = nll,
                            top1Correct = (rank == 1),
                            top3Correct = (rank <= 3)
                        )
                    )
                }
            }

            // 4. Autoregressive code-point level alignment & first-error analysis
            val goldCP = CanonicalAutoregressiveDecoder.getCodePoints(row.gold)
            val predCP = CanonicalAutoregressiveDecoder.getCodePoints(greedyPred)
            val isExactMatch = (greedyPred == row.gold)

            var firstErrPos: Int? = null
            var firstErrType = "EXACT_MATCH"

            if (!isExactMatch) {
                val minLen = minOf(goldCP.size, predCP.size)
                var diffIdx = -1
                for (i in 0 until minLen) {
                    if (goldCP[i] != predCP[i]) {
                        diffIdx = i
                        break
                    }
                }

                if (diffIdx != -1) {
                    firstErrPos = diffIdx
                    val gChar = goldCP[diffIdx].toChar()
                    val pChar = predCP[diffIdx].toChar()

                    firstErrType = when {
                        gChar == VIRAMA_CHAR || pChar == VIRAMA_CHAR -> "FIRST_ERROR_IS_HALANT"
                        gChar in MATRA_CHARS || pChar in MATRA_CHARS -> "FIRST_ERROR_IS_MATRA"
                        gChar in NASAL_CHARS || pChar in NASAL_CHARS -> "FIRST_ERROR_IS_NASAL_MARK"
                        isDevanagariConsonant(gChar) || isDevanagariConsonant(pChar) -> "FIRST_ERROR_IS_CONSONANT"
                        else -> "FIRST_ERROR_OTHER"
                    }
                } else {
                    // Length difference where common prefix matched perfectly
                    firstErrPos = minLen
                    firstErrType = if (predCP.size < goldCP.size) {
                        "FIRST_ERROR_IS_EOS"
                    } else {
                        "FIRST_ERROR_OTHER"
                    }
                }
            }

            // Check if greedy prediction has a matra error
            val goldMatras = row.gold.filter { it in MATRA_CHARS }
            val predMatras = greedyPred.filter { it in MATRA_CHARS }
            val hasMatraError = (goldMatras != predMatras)
            val matraDownstream = (hasMatraError && firstErrType != "FIRST_ERROR_IS_MATRA" && !isExactMatch)

            evaluatedResults.add(
                RowEvaluationResult(
                    row = row,
                    greedyPrediction = greedyPred,
                    tokenEvals = tokenEvals,
                    firstErrorPos = firstErrPos,
                    firstErrorType = firstErrType,
                    isExactMatch = isExactMatch,
                    hasMatraErrorInGreedy = hasMatraError,
                    matraErrorIsDownstream = matraDownstream
                )
            )
        }

        val elapsed = (System.currentTimeMillis() - startTime) / 1000.0
        println("Inference complete in ${String.format("%.1f", elapsed)}s.")

        // -------------------------------------------------------------
        // Section B: Aggregate Teacher-Forced Matra Metrics
        // -------------------------------------------------------------
        val allTokenEvals = evaluatedResults.flatMap { it.tokenEvals }

        val sectionBMatras = mutableListOf<TeacherForcedMatraMetric>()
        for ((mChar, mName) in MATRAS) {
            val tId = targetMap[mChar] ?: error("Matra $mChar not in targetMap")
            val evals = allTokenEvals.filter { it.tokenId == tId }
            val occ = evals.size
            val top1 = evals.count { it.top1Correct }
            val top3 = evals.count { it.top3Correct }
            val meanRank = if (occ > 0) evals.map { it.rank }.average() else 0.0
            val meanProb = if (occ > 0) evals.map { it.probability }.average() else 0.0
            val meanNll = if (occ > 0) evals.map { it.nll }.average() else 0.0

            sectionBMatras.add(
                TeacherForcedMatraMetric(
                    character = mChar,
                    name = mName,
                    tokenId = tId,
                    TARGET_OCCURRENCES = occ,
                    TOP1_CORRECT = top1,
                    TOP1_PERCENTAGE = if (occ > 0) (top1.toDouble() / occ) * 100.0 else 0.0,
                    TOP3_CORRECT = top3,
                    TOP3_PERCENTAGE = if (occ > 0) (top3.toDouble() / occ) * 100.0 else 0.0,
                    MEAN_TARGET_RANK = meanRank,
                    MEAN_TARGET_PROBABILITY = meanProb,
                    MEAN_TOKEN_NLL = meanNll
                )
            )
        }

        // Virama metric
        val viramaId = targetMap["्"] ?: 77
        val viramaEvals = allTokenEvals.filter { it.tokenId == viramaId }
        val vOcc = viramaEvals.size
        val vTop1 = viramaEvals.count { it.top1Correct }
        val vTop3 = viramaEvals.count { it.top3Correct }
        val sectionBVirama = TeacherForcedMatraMetric(
            character = "्",
            name = "VIRAMA (HALANT)",
            tokenId = viramaId,
            TARGET_OCCURRENCES = vOcc,
            TOP1_CORRECT = vTop1,
            TOP1_PERCENTAGE = if (vOcc > 0) (vTop1.toDouble() / vOcc) * 100.0 else 0.0,
            TOP3_CORRECT = vTop3,
            TOP3_PERCENTAGE = if (vOcc > 0) (vTop3.toDouble() / vOcc) * 100.0 else 0.0,
            MEAN_TARGET_RANK = if (vOcc > 0) viramaEvals.map { it.rank }.average() else 0.0,
            MEAN_TARGET_PROBABILITY = if (vOcc > 0) viramaEvals.map { it.probability }.average() else 0.0,
            MEAN_TOKEN_NLL = if (vOcc > 0) viramaEvals.map { it.nll }.average() else 0.0
        )

        // Non-matra baseline aggregates
        val matraTokenIds = MATRAS.mapNotNull { targetMap[it.first] }.toSet()
        val nonMatraEvals = allTokenEvals.filter { it.tokenId !in matraTokenIds && it.tokenId != viramaId }
        val consonantEvals = allTokenEvals.filter { it.isConsonant }
        val eosEvals = allTokenEvals.filter { it.tokenId == 2 }

        fun makeBaseline(name: String, evals: List<TokenPositionEval>): TeacherForcedAggregateBaseline {
            val occ = evals.size
            val top1 = evals.count { it.top1Correct }
            val top3 = evals.count { it.top3Correct }
            return TeacherForcedAggregateBaseline(
                groupName = name,
                TARGET_OCCURRENCES = occ,
                TOP1_CORRECT = top1,
                TOP1_PERCENTAGE = if (occ > 0) (top1.toDouble() / occ) * 100.0 else 0.0,
                TOP3_CORRECT = top3,
                TOP3_PERCENTAGE = if (occ > 0) (top3.toDouble() / occ) * 100.0 else 0.0,
                MEAN_TARGET_RANK = if (occ > 0) evals.map { it.rank }.average() else 0.0,
                MEAN_TARGET_PROBABILITY = if (occ > 0) evals.map { it.probability }.average() else 0.0,
                MEAN_TOKEN_NLL = if (occ > 0) evals.map { it.nll }.average() else 0.0
            )
        }

        val allMatrasCombined = allTokenEvals.filter { it.tokenId in matraTokenIds }
        val sectionBBaselines = listOf(
            makeBaseline("ALL_MATRAS_AGGREGATE", allMatrasCombined),
            makeBaseline("ALL_NON_MATRA_TOKENS_BASELINE", nonMatraEvals),
            makeBaseline("CONSONANTS_ONLY_BASELINE", consonantEvals),
            makeBaseline("EOS_ONLY_BASELINE", eosEvals)
        )

        // -------------------------------------------------------------
        // Section C: Autoregressive First-Error Analysis
        // -------------------------------------------------------------
        val failedRows = evaluatedResults.filter { !it.isExactMatch }
        val exactMatchesCount = evaluatedResults.count { it.isExactMatch }
        val totalFailed = failedRows.size

        val cMatra = failedRows.count { it.firstErrorType == "FIRST_ERROR_IS_MATRA" }
        val cConsonant = failedRows.count { it.firstErrorType == "FIRST_ERROR_IS_CONSONANT" }
        val cHalant = failedRows.count { it.firstErrorType == "FIRST_ERROR_IS_HALANT" }
        val cNasal = failedRows.count { it.firstErrorType == "FIRST_ERROR_IS_NASAL_MARK" }
        val cEos = failedRows.count { it.firstErrorType == "FIRST_ERROR_IS_EOS" }
        val cOther = failedRows.count { it.firstErrorType == "FIRST_ERROR_OTHER" }

        val totalWithMatraErr = failedRows.count { it.hasMatraErrorInGreedy }
        val downstreamMatraErr = failedRows.count { it.matraErrorIsDownstream }
        val primaryMatraErr = failedRows.count { it.hasMatraErrorInGreedy && it.firstErrorType == "FIRST_ERROR_IS_MATRA" }

        val sectionCAnalysis = AutoregressiveFirstErrorAnalysis(
            totalEvaluatedRows = evaluatedResults.size,
            totalExactMatches = exactMatchesCount,
            totalFailedRows = totalFailed,
            FIRST_ERROR_IS_MATRA = cMatra,
            FIRST_ERROR_IS_MATRA_PERCENT = (cMatra.toDouble() / totalFailed) * 100.0,
            FIRST_ERROR_IS_CONSONANT = cConsonant,
            FIRST_ERROR_IS_CONSONANT_PERCENT = (cConsonant.toDouble() / totalFailed) * 100.0,
            FIRST_ERROR_IS_HALANT = cHalant,
            FIRST_ERROR_IS_HALANT_PERCENT = (cHalant.toDouble() / totalFailed) * 100.0,
            FIRST_ERROR_IS_NASAL_MARK = cNasal,
            FIRST_ERROR_IS_NASAL_MARK_PERCENT = (cNasal.toDouble() / totalFailed) * 100.0,
            FIRST_ERROR_IS_EOS = cEos,
            FIRST_ERROR_IS_EOS_PERCENT = (cEos.toDouble() / totalFailed) * 100.0,
            FIRST_ERROR_OTHER = cOther,
            FIRST_ERROR_OTHER_PERCENT = (cOther.toDouble() / totalFailed) * 100.0,
            TOTAL_FAILED_ROWS_WITH_MATRA_ERROR = totalWithMatraErr,
            LATER_MATRA_ERRORS_AFTER_EARLIER_NON_MATRA_MISTAKE = downstreamMatraErr,
            LATER_MATRA_ERRORS_AFTER_EARLIER_NON_MATRA_MISTAKE_PERCENT = if (totalWithMatraErr > 0) (downstreamMatraErr.toDouble() / totalWithMatraErr) * 100.0 else 0.0,
            INDEPENDENT_PRIMARY_MATRA_ERRORS = primaryMatraErr,
            INDEPENDENT_PRIMARY_MATRA_ERRORS_PERCENT = if (totalWithMatraErr > 0) (primaryMatraErr.toDouble() / totalWithMatraErr) * 100.0 else 0.0
        )

        // -------------------------------------------------------------
        // Section D: Teacher-Forcing vs Autoregressive Comparison
        // -------------------------------------------------------------
        // Definition of low training coverage: < 50,000 instances in training corpus (e.g. vocalic R ृ, AU ौ)
        val lowCoverageMatraIds = setOfNotNull(targetMap["ृ"], targetMap["ौ"])

        // 1. Matra Position Level
        var countCase1 = 0 // TF_MATRA_STRONG + AR_MATRA_WEAK
        var countCase2 = 0 // TF_MATRA_WEAK + TRAIN_COVERAGE_LOW
        var countCase3 = 0 // TF_MATRA_WEAK + TRAIN_COVERAGE_ADEQUATE
        var countCase4 = 0 // TF_AND_AUTOREGRESSIVE_BOTH_STRONG
        var countOther = 0

        for (res in evaluatedResults) {
            val goldCP = CanonicalAutoregressiveDecoder.getCodePoints(res.row.gold)
            val predCP = CanonicalAutoregressiveDecoder.getCodePoints(res.greedyPrediction)

            for (te in res.tokenEvals) {
                if (te.isMatra) {
                    val tfStrong = te.top1Correct
                    // Check if greedy prediction contains this matra correctly aligned
                    val pos = te.positionInTarget
                    val arStrong = (pos < predCP.size && predCP[pos] == goldCP[pos] && (res.firstErrorPos == null || res.firstErrorPos > pos))
                    val covLow = te.tokenId in lowCoverageMatraIds

                    when {
                        tfStrong && !arStrong -> countCase1++
                        !tfStrong && covLow -> countCase2++
                        !tfStrong && !covLow -> countCase3++
                        tfStrong && arStrong -> countCase4++
                        else -> countOther++
                    }
                }
            }
        }

        val totalMatraPositions = countCase1 + countCase2 + countCase3 + countCase4 + countOther

        val sectionDPositions = listOf(
            MatraGovernanceClassification(
                categoryName = "TF_MATRA_STRONG + AUTOREGRESSIVE_MATRA_WEAK",
                positionCount = countCase1,
                positionPercent = (countCase1.toDouble() / totalMatraPositions) * 100.0,
                exampleCount = 0,
                examplePercent = 0.0,
                description = "Target matra is correctly predicted (Rank 1) when conditioned on gold prefix, but fails during autoregressive greedy generation due to earlier errors or exposure bias."
            ),
            MatraGovernanceClassification(
                categoryName = "TF_MATRA_WEAK + TRAIN_COVERAGE_LOW",
                positionCount = countCase2,
                positionPercent = (countCase2.toDouble() / totalMatraPositions) * 100.0,
                exampleCount = 0,
                examplePercent = 0.0,
                description = "Teacher-forced next-token prediction fails on rare matras with < 50k training instances (e.g. vocalic R ृ, AU ौ)."
            ),
            MatraGovernanceClassification(
                categoryName = "TF_MATRA_WEAK + TRAIN_COVERAGE_ADEQUATE",
                positionCount = countCase3,
                positionPercent = (countCase3.toDouble() / totalMatraPositions) * 100.0,
                exampleCount = 0,
                examplePercent = 0.0,
                description = "Teacher-forced next-token prediction fails on matras despite abundant training data (>50k instances), indicating local token confusion or competing representations."
            ),
            MatraGovernanceClassification(
                categoryName = "TF_AND_AUTOREGRESSIVE_BOTH_STRONG",
                positionCount = countCase4,
                positionPercent = (countCase4.toDouble() / totalMatraPositions) * 100.0,
                exampleCount = 0,
                examplePercent = 0.0,
                description = "Both teacher-forcing and autoregressive generation correctly produce the target matra at this position."
            )
        )

        // 2. Example Level (Rows containing at least one matra)
        var exCase1 = 0
        var exCase2 = 0
        var exCase3 = 0
        var exCase4 = 0
        var totalMatraExamples = 0

        for (res in evaluatedResults) {
            val matraEvals = res.tokenEvals.filter { it.isMatra }
            if (matraEvals.isEmpty()) continue
            totalMatraExamples++

            val allTfStrong = matraEvals.all { it.top1Correct }
            val hasLowCovWeak = matraEvals.any { !it.top1Correct && it.tokenId in lowCoverageMatraIds }
            val hasAdequateCovWeak = matraEvals.any { !it.top1Correct && it.tokenId !in lowCoverageMatraIds }
            val arMatraMatch = !res.hasMatraErrorInGreedy

            when {
                allTfStrong && !arMatraMatch -> exCase1++
                hasLowCovWeak -> exCase2++
                hasAdequateCovWeak -> exCase3++
                allTfStrong && arMatraMatch -> exCase4++
                else -> exCase1++
            }
        }

        val sectionDExamples = listOf(
            MatraGovernanceClassification(
                categoryName = "TF_MATRA_STRONG + AUTOREGRESSIVE_MATRA_WEAK",
                positionCount = 0,
                positionPercent = 0.0,
                exampleCount = exCase1,
                examplePercent = (exCase1.toDouble() / totalMatraExamples) * 100.0,
                description = "All target matras in the word are learned strongly under teacher forcing (Top-1), but autoregressive greedy output corrupted or dropped matras."
            ),
            MatraGovernanceClassification(
                categoryName = "TF_MATRA_WEAK + TRAIN_COVERAGE_LOW",
                positionCount = 0,
                positionPercent = 0.0,
                exampleCount = exCase2,
                examplePercent = (exCase2.toDouble() / totalMatraExamples) * 100.0,
                description = "Example contains at least one weak teacher-forced matra with low training coverage."
            ),
            MatraGovernanceClassification(
                categoryName = "TF_MATRA_WEAK + TRAIN_COVERAGE_ADEQUATE",
                positionCount = 0,
                positionPercent = 0.0,
                exampleCount = exCase3,
                examplePercent = (exCase3.toDouble() / totalMatraExamples) * 100.0,
                description = "Example contains at least one weak teacher-forced matra despite adequate training coverage."
            ),
            MatraGovernanceClassification(
                categoryName = "TF_AND_AUTOREGRESSIVE_BOTH_STRONG",
                positionCount = 0,
                positionPercent = 0.0,
                exampleCount = exCase4,
                examplePercent = (exCase4.toDouble() / totalMatraExamples) * 100.0,
                description = "All target matras in the word are correctly predicted both under teacher forcing and in greedy generation."
            )
        )

        // -------------------------------------------------------------
        // Section E: Representative Examples (>= 30 examples)
        // -------------------------------------------------------------
        val repExamples = mutableListOf<RepresentativeMatraExample>()

        // 1. Mandatory probes: main, mera, tum, kaise, nahi, bahut, pyar
        val mandatoryProbeWords = setOf("main", "mera", "tum", "kaise", "nahi", "bahut", "pyar")
        val probeResults = evaluatedResults.filter { it.row.roman.lowercase() in mandatoryProbeWords }

        for (res in probeResults) {
            val matraEvals = res.tokenEvals.filter { it.isMatra }
            val matraStr = matraEvals.joinToString(", ") { it.targetCharOrToken }
            val ranks = matraEvals.map { it.rank }
            val allTop1 = matraEvals.isNotEmpty() && matraEvals.all { it.top1Correct }

            val arRes = when {
                res.isExactMatch -> "EXACT_MATCH"
                res.firstErrorType == "FIRST_ERROR_IS_MATRA" -> "INDEPENDENT_MATRA_FAILURE"
                res.matraErrorIsDownstream -> "DOWNSTREAM_MATRA_FAILURE_AFTER_${res.firstErrorType}"
                else -> "NON_MATRA_FAILURE_${res.firstErrorType}"
            }

            repExamples.add(
                RepresentativeMatraExample(
                    dataset = res.row.dataset,
                    row_id = res.row.id,
                    roman_input = res.row.roman,
                    gold = res.row.gold,
                    greedy_prediction = res.greedyPrediction,
                    first_error_position = res.firstErrorPos,
                    first_error_type = res.firstErrorType,
                    target_matra = if (matraStr.isEmpty()) "NONE" else matraStr,
                    teacher_forced_correct_rank = ranks,
                    teacher_forced_top1 = allTop1,
                    autoregressive_result = arRes
                )
            )
        }

        // 2. Select diverse failed examples containing matras
        val failurePool = evaluatedResults.filter { !it.isExactMatch && it.tokenEvals.any { te -> te.isMatra } }

        val matraFirstErrors = failurePool.filter { it.firstErrorType == "FIRST_ERROR_IS_MATRA" }
        val consonantFirstErrors = failurePool.filter { it.firstErrorType == "FIRST_ERROR_IS_CONSONANT" }
        val halantFirstErrors = failurePool.filter { it.firstErrorType == "FIRST_ERROR_IS_HALANT" }
        val eosFirstErrors = failurePool.filter { it.firstErrorType == "FIRST_ERROR_IS_EOS" }
        val nasalFirstErrors = failurePool.filter { it.firstErrorType == "FIRST_ERROR_IS_NASAL_MARK" }

        fun addFromPool(pool: List<RowEvaluationResult>, limit: Int) {
            var added = 0
            for (res in pool) {
                if (repExamples.none { it.dataset == res.row.dataset && it.row_id == res.row.id }) {
                    val matraEvals = res.tokenEvals.filter { it.isMatra }
                    val matraStr = matraEvals.joinToString(", ") { it.targetCharOrToken }
                    val ranks = matraEvals.map { it.rank }
                    val allTop1 = matraEvals.isNotEmpty() && matraEvals.all { it.top1Correct }

                    val arRes = when {
                        res.isExactMatch -> "EXACT_MATCH"
                        res.firstErrorType == "FIRST_ERROR_IS_MATRA" -> "INDEPENDENT_MATRA_FAILURE"
                        res.matraErrorIsDownstream -> "DOWNSTREAM_MATRA_FAILURE_AFTER_${res.firstErrorType}"
                        else -> "NON_MATRA_FAILURE_${res.firstErrorType}"
                    }

                    repExamples.add(
                        RepresentativeMatraExample(
                            dataset = res.row.dataset,
                            row_id = res.row.id,
                            roman_input = res.row.roman,
                            gold = res.row.gold,
                            greedy_prediction = res.greedyPrediction,
                            first_error_position = res.firstErrorPos,
                            first_error_type = res.firstErrorType,
                            target_matra = if (matraStr.isEmpty()) "NONE" else matraStr,
                            teacher_forced_correct_rank = ranks,
                            teacher_forced_top1 = allTop1,
                            autoregressive_result = arRes
                        )
                    )
                    added++
                    if (added >= limit) break
                }
            }
        }

        addFromPool(matraFirstErrors, 8)
        addFromPool(consonantFirstErrors, 8)
        addFromPool(halantFirstErrors, 8)
        addFromPool(eosFirstErrors, 8)
        addFromPool(nasalFirstErrors, 5)

        if (repExamples.size < 35) {
            addFromPool(failurePool, 35 - repExamples.size)
        }

        // -------------------------------------------------------------
        // Final Classification & Ranked Discriminating Experiments
        // -------------------------------------------------------------
        val primaryMode = when {
            sectionCAnalysis.LATER_MATRA_ERRORS_AFTER_EARLIER_NON_MATRA_MISTAKE_PERCENT > 50.0 &&
                countCase1 > (countCase2 + countCase3) -> "AUTOREGRESSIVE_ERROR_PROPAGATION"
            countCase2 > (countCase1 + countCase3) -> "DATA_COVERAGE_DEFICIT"
            countCase3 > (countCase1 + countCase2) -> "TOKEN_LEARNING_DEFICIT"
            else -> "MIXED"
        }

        val top3Experiments = listOf(
            "EXPERIMENT 1: Teacher-Forced Prefix-Length Perturbation Micro-Probe. Feed partially corrupted prefixes (e.g. 1 wrong consonant) to the decoder and measure whether matra prediction accuracy collapses immediately vs gracefully degrades. Directly discriminates pure exposure bias (autoregressive error propagation) from internal representation instability without modifying training data.",
            "EXPERIMENT 2: Devanagari Matra Orthographic Masking & Infill Probe. Evaluate decoder top-k ranking when the vowel sign position is masked while preceding and succeeding consonants are held fixed. Discriminates whether the model has learned Roman-to-Devanagari phonological vowel mappings vs relying entirely on left-to-right n-gram memorization.",
            "EXPERIMENT 3: Non-Uniform Diacritic Loss-Weighting Micro-Ablation (1,000-Step Diagnostic Run). Apply a 2.0x loss weight exclusively on matra token IDs (61..70) on a frozen data slice using B1_CONSTANT_LR_WD0. Discriminates whether matra errors stem from optimization gradient starvation (token learning deficit) or structural autoregressive exposure bias."
        )

        val report = MatraFailureDiagnosticReport(
            generatedAt = java.time.Instant.now().toString(),
            evaluatedCheckpoint = cpDir.absolutePath,
            checkpointLedger = ledger,
            sectionA_trainingCoverage = sectionACoverage,
            sectionA_viramaCoverage = sectionAVirama,
            sectionB_teacherForcedMatras = sectionBMatras,
            sectionB_viramaMetric = sectionBVirama,
            sectionB_baselineAggregates = sectionBBaselines,
            sectionC_firstErrorAnalysis = sectionCAnalysis,
            sectionD_governingCasesPositions = sectionDPositions,
            sectionD_governingCasesExamples = sectionDExamples,
            sectionE_representativeExamples = repExamples,
            finalClassification = "PRIMARY_MATRA_FAILURE_MODE = $primaryMode",
            top3SmallestDiscriminatingExperiments = top3Experiments,
            governanceGates = mapOf(
                "FINAL_OPTIMIZER_POLICY" to "B1_CONSTANT_LR_WD0",
                "TRAINING_STARTED" to "FALSE",
                "PRODUCTION" to "BLOCKED",
                "FINAL_HOLDOUT_V1" to "SPENT_FOR_DIAGNOSTIC_ANALYSIS",
                "FINAL_HOLDOUT_V2" to "NOT_CREATED"
            )
        )

        val outFile = File(rootDir, "training/HINDI_M75_MATRA_FAILURE_DIAGNOSIS.json")
        outFile.parentFile.mkdirs()
        outFile.writeText(json.encodeToString(report))

        backend.close()

        println("\n==========================================================================")
        println("DIAGNOSTIC COMPLETE!")
        println("Report written to: ${outFile.absolutePath}")
        println("Primary Failure Mode: PRIMARY_MATRA_FAILURE_MODE = $primaryMode")
        println("First Error Breakdown:")
        println("  FIRST_ERROR_IS_CONSONANT: ${sectionCAnalysis.FIRST_ERROR_IS_CONSONANT} (${String.format("%.2f", sectionCAnalysis.FIRST_ERROR_IS_CONSONANT_PERCENT)}%)")
        println("  FIRST_ERROR_IS_HALANT: ${sectionCAnalysis.FIRST_ERROR_IS_HALANT} (${String.format("%.2f", sectionCAnalysis.FIRST_ERROR_IS_HALANT_PERCENT)}%)")
        println("  FIRST_ERROR_IS_MATRA: ${sectionCAnalysis.FIRST_ERROR_IS_MATRA} (${String.format("%.2f", sectionCAnalysis.FIRST_ERROR_IS_MATRA_PERCENT)}%)")
        println("  FIRST_ERROR_IS_EOS: ${sectionCAnalysis.FIRST_ERROR_IS_EOS} (${String.format("%.2f", sectionCAnalysis.FIRST_ERROR_IS_EOS_PERCENT)}%)")
        println("  FIRST_ERROR_IS_NASAL_MARK: ${sectionCAnalysis.FIRST_ERROR_IS_NASAL_MARK} (${String.format("%.2f", sectionCAnalysis.FIRST_ERROR_IS_NASAL_MARK_PERCENT)}%)")
        println("  FIRST_ERROR_OTHER: ${sectionCAnalysis.FIRST_ERROR_OTHER} (${String.format("%.2f", sectionCAnalysis.FIRST_ERROR_OTHER_PERCENT)}%)")
        println("Downstream Matra Errors:")
        println("  Total Failed Rows with Matra Error: ${sectionCAnalysis.TOTAL_FAILED_ROWS_WITH_MATRA_ERROR}")
        println("  Later Matra Errors (only after earlier non-matra mistake): ${sectionCAnalysis.LATER_MATRA_ERRORS_AFTER_EARLIER_NON_MATRA_MISTAKE} (${String.format("%.2f", sectionCAnalysis.LATER_MATRA_ERRORS_AFTER_EARLIER_NON_MATRA_MISTAKE_PERCENT)}%)")
        println("  Independent Primary Matra Errors: ${sectionCAnalysis.INDEPENDENT_PRIMARY_MATRA_ERRORS} (${String.format("%.2f", sectionCAnalysis.INDEPENDENT_PRIMARY_MATRA_ERRORS_PERCENT)}%)")
        println("Teacher-Forced vs Autoregressive Governing Cases (Positions):")
        for (gc in sectionDPositions) {
            println("  ${gc.categoryName}: ${gc.positionCount} (${String.format("%.2f", gc.positionPercent)}%)")
        }
        println("==========================================================================")
    }
}
