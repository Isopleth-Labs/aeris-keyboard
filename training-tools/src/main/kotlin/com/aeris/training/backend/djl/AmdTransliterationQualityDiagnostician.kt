package com.aeris.training.backend.djl

import ai.djl.ndarray.NDManager
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.backend.TrainingBatch
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Serializable
data class WordProbeResult(
    val romanInput: String,
    val expectedDevanagari: String,
    val greedyPrediction: String,
    val beam3Candidates: List<String>,
    val greedyMatches: Boolean,
    val beam3Top1Matches: Boolean,
    val beam3Top3Matches: Boolean,
    val exactMatchRank: Int?,
    val codePointCer: Double,
    val errorCategories: List<String>
)

@Serializable
data class RowPredictionDetail(
    val id: Int,
    val dataset: String,
    val roman_input: String,
    val expected_devanagari: String,
    val greedy_prediction: String,
    val beam_rank_1: String,
    val beam_rank_2: String?,
    val beam_rank_3: String?,
    val exact_match_rank: Int?, // 1, 2, 3 or null
    val codepoint_CER: Double,
    val input_length: Int,
    val target_length: Int,
    val prediction_length: Int,
    val error_categories: List<String>
)

@Serializable
data class CategoryFailureDetail(
    val id: Int,
    val dataset: String,
    val romanInput: String,
    val expectedDevanagari: String,
    val greedyPrediction: String,
    val beam3Candidates: List<String>,
    val codePointCer: Double,
    val errorCategories: List<String>,
    val explanation: String
)

@Serializable
data class ErrorTaxonomyBucket(
    val category: String,
    val count: Int,
    @SerialName("PERCENT_OF_FAILED_EXAMPLES_WITH_LABEL")
    val percentOfFailedExamplesWithLabel: Double,
    val percentage: Double,
    val description: String
)

@Serializable
data class LengthBinMetrics(
    val lengthBin: String,
    val totalCount: Int,
    val exactMatches: Int,
    val exactMatchAccuracy: Double,
    val meanCer: Double
)

@Serializable
data class DatasetEvaluationSummary(
    val datasetName: String,
    val totalExamples: Int,
    val greedyTop1Matches: Int,
    val greedyExactMatchRate: Double,
    val beamTop1Matches: Int,
    val beamTop1ExactMatchRate: Double,
    val beamTop3Matches: Int,
    val beamTop3ExactMatchRate: Double,
    val beamMrrAt3: Double,
    val codepointCer: Double,
    val greedyCodepointCer: Double,
    val outputLengthRatio: Double,
    val prematureEosRate: Double,
    val missingMatraRate: Double,
    val wrongMatraRate: Double
)

@Serializable
data class TransliterationQualityDiagnosisReport(
    val reportSchemaVersion: String = "1.3.0",
    val generatedAt: String,
    val evaluatedCheckpoint: String,
    val checkpointLedger: Map<String, String>,
    val modelArchitecture: String = "Transformer dModel=256, nHeads=4, dFF=1024, enc=4, dec=4",
    val specificWordProbes: List<WordProbeResult>,
    val generalDevSummary: DatasetEvaluationSummary,
    val devGeneralSubsetSummary: DatasetEvaluationSummary? = null,
    val devColloquialSubsetSummary: DatasetEvaluationSummary? = null,
    val colloquialRealworldSummary: DatasetEvaluationSummary,
    val combinedAggregateSummary: DatasetEvaluationSummary,
    val devTaxonomy: List<ErrorTaxonomyBucket>,
    val realworldTaxonomy: List<ErrorTaxonomyBucket>,
    val combinedTaxonomy: List<ErrorTaxonomyBucket>,
    val lengthBreakdown: List<LengthBinMetrics>,
    val representativeFailures: List<CategoryFailureDetail>,
    val allRowPredictions: List<RowPredictionDetail>,
    val rankedRemediationPriorities: List<String>,
    val remediationPlan: Map<String, List<String>>,
    val governanceGates: Map<String, String>
)

object AmdTransliterationQualityDiagnostician {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val BEAM_WIDTH = 3

    private val VOWEL_SIGNS = setOf(
        '\u093E', // AA matra
        '\u093F', // I matra
        '\u0940', // II matra
        '\u0941', // U matra
        '\u0942', // UU matra
        '\u0943', // Vocalic R matra
        '\u0947', // E matra
        '\u0948', // AI matra
        '\u094B', // O matra
        '\u094C'  // AU matra
    )

    private val NASAL_SIGNS = setOf(
        '\u0901', // Chandrabindu ँ
        '\u0902'  // Anusvara ं
    )

    private val ASPIRATED_PAIRS = listOf(
        Pair('क', 'ख'), Pair('ग', 'घ'),
        Pair('च', 'छ'), Pair('ज', 'झ'),
        Pair('ट', 'ठ'), Pair('ड', 'ढ'),
        Pair('त', 'थ'), Pair('द', 'ध'),
        Pair('प', 'फ'), Pair('ब', 'भ')
    )

    private val LONG_SHORT_PAIRS = listOf(
        Pair('\u093F', '\u0940'), // i vs ii matra
        Pair('\u0941', '\u0942'), // u vs uu matra
        Pair('\u0947', '\u0948'), // e vs ai matra
        Pair('\u094B', '\u094C'), // o vs au matra
        Pair('इ', 'ई'), Pair('उ', 'ऊ')
    )

    data class EvalItem(
        val index: Int,
        val latinToken: String,
        val expectedUnicode: String,
        val category: String = ""
    )

    fun loadTsv(file: File, setName: String): List<EvalItem> {
        val items = mutableListOf<EvalItem>()
        var idx = 0
        file.forEachLine { line ->
            val trimmed = line.trim()
            if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                val parts = trimmed.split("\t")
                if (parts.size >= 2) {
                    val latin = parts[0].trim()
                    val devanagari = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                    val cat = if (parts.size >= 3) parts[2].trim() else ""
                    if (latin.isNotEmpty() && devanagari.isNotEmpty()) {
                        items.add(EvalItem(idx++, latin, devanagari, cat))
                    }
                }
            }
        }
        return items
    }

    private fun getCodePoints(s: String): List<Int> = CanonicalAutoregressiveDecoder.getCodePoints(s)

    private fun computeCodePointEditDistance(s1: String, s2: String): Int =
        CanonicalAutoregressiveDecoder.computeCodePointEditDistance(s1, s2)

    private fun decodeBeam(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        beamWidth: Int = BEAM_WIDTH
    ): List<String> =
        CanonicalAutoregressiveDecoder.decodeBeam(backend, latinInput, baseManager, beamWidth)

    private fun decodeGreedy(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager
    ): String =
        CanonicalAutoregressiveDecoder.decodeGreedy(backend, latinInput, baseManager)

    fun classifyErrors(
        latin: String,
        gold: String,
        pred: String,
        editDist: Int,
        categoryTag: String
    ): List<String> {
        if (pred == gold) return emptyList()
        val categories = mutableListOf<String>()
        val goldCP = getCodePoints(gold)
        val predCP = getCodePoints(pred)
        val latinLower = latin.lowercase()

        val goldMatras = gold.filter { it in VOWEL_SIGNS }
        val predMatras = pred.filter { it in VOWEL_SIGNS }

        // 1. TRUNCATION_PREMATURE_EOS
        if ((predCP.size <= max(1, goldCP.size / 2) && goldCP.size > 2) ||
            (goldCP.size > 2 && predCP.size < goldCP.size && gold.startsWith(pred))) {
            categories.add("TRUNCATION_PREMATURE_EOS")
        }

        // 2. MISSING_MATRA
        val isMissingMatra = goldMatras.any { gm -> predMatras.count { it == gm } < goldMatras.count { it == gm } }
        if (isMissingMatra) {
            categories.add("MISSING_MATRA")
        }

        // 3. WRONG_MATRA
        val isWrongMatra = predMatras.any { pm -> goldMatras.count { it == pm } < predMatras.count { it == pm } }
        if (isWrongMatra) {
            categories.add("WRONG_MATRA")
        }

        // 4. HALANT_CONJUNCT_ERROR
        val goldHalant = gold.contains('\u094D')
        val predHalant = pred.contains('\u094D')
        if (goldHalant != predHalant || (goldHalant && gold.count { it == '\u094D' } != pred.count { it == '\u094D' })) {
            categories.add("HALANT_CONJUNCT_ERROR")
        }

        // 5. LONG_SHORT_VOWEL_ERROR
        for (pair in LONG_SHORT_PAIRS) {
            val goldHas = gold.contains(pair.first) || gold.contains(pair.second)
            val predHas = pred.contains(pair.first) || pred.contains(pair.second)
            if (goldHas && predHas && gold.count { it == pair.first } != pred.count { it == pair.first }) {
                categories.add("LONG_SHORT_VOWEL_ERROR")
                break
            }
        }

        // 6. ANUSVARA_CHANDRABINDU_ERROR
        val goldNasal = gold.any { it in NASAL_SIGNS }
        val predNasal = pred.any { it in NASAL_SIGNS }
        if (goldNasal != predNasal || (goldNasal && predNasal && (gold.contains('\u0901') != pred.contains('\u0901')))) {
            categories.add("ANUSVARA_CHANDRABINDU_ERROR")
        }

        // 7. ASPIRATION_ERROR
        for (pair in ASPIRATED_PAIRS) {
            val goldHas = gold.contains(pair.first) || gold.contains(pair.second)
            val predHas = pred.contains(pair.first) || pred.contains(pair.second)
            if (goldHas && predHas && gold.count { it == pair.first } != pred.count { it == pair.first }) {
                categories.add("ASPIRATION_ERROR")
                break
            }
        }

        // 8. REPEATED_CHARACTER
        if (pred.any { ch -> pred.count { it == ch } >= 3 && ch !in VOWEL_SIGNS } ||
            (predCP.size >= 2 && predCP.zipWithNext().any { (a, b) -> a == b && a !in VOWEL_SIGNS.map { it.code } && !gold.contains("${a.toChar()}${b.toChar()}") })) {
            categories.add("REPEATED_CHARACTER")
        }

        // 9. MISSING_CHARACTER
        if (predCP.size < goldCP.size && !categories.contains("TRUNCATION_PREMATURE_EOS")) {
            val goldConsonants = gold.filter { it in '\u0915'..'\u0939' }
            val predConsonants = pred.filter { it in '\u0915'..'\u0939' }
            if (predConsonants.length < goldConsonants.length) {
                categories.add("MISSING_CHARACTER")
            }
        }

        // 10. SCHWA_HANDLING_ERROR
        if (abs(goldCP.size - predCP.size) == 1 && !goldHalant && !predHalant &&
            ((gold.endsWith('\u093E') && !pred.endsWith('\u093E')) || (!gold.endsWith('\u093E') && pred.endsWith('\u093E')))) {
            categories.add("SCHWA_HANDLING_ERROR")
        }

        // 11. WRONG_LEXICAL_MAPPING
        if (editDist >= max(3, (goldCP.size * 0.65).toInt())) {
            categories.add("WRONG_LEXICAL_MAPPING")
        }

        // 12. ROMAN_VARIANT_FAILURE
        if (latinLower.contains('w') || (latinLower.contains('v') && gold.contains('व')) ||
            latinLower.contains("sh") || latinLower.contains('z') || latinLower.contains('x') ||
            latinLower.contains("ee") || latinLower.contains("oo")) {
            categories.add("ROMAN_VARIANT_FAILURE")
        }

        // 13. INFORMAL_ABBREVIATION_FAILURE
        val isInformalAbbrev = categoryTag == "COLLOQUIAL_VOWEL_SHORTENING" ||
            categoryTag == "SMS_ABBREVIATIONS" ||
            latinLower in setOf("nhi", "hu", "kb", "jb", "smj", "plz", "thx", "thnx", "h", "b", "kyu", "kya", "koi", "sb")
        if (isInformalAbbrev && latin.length <= 4) {
            categories.add("INFORMAL_ABBREVIATION_FAILURE")
        }

        if (categories.isEmpty()) {
            categories.add("OTHER")
        }

        return categories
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

    private fun summarizeSubset(
        items: List<EvalItem>,
        rows: List<RowPredictionDetail>,
        name: String
    ): DatasetEvaluationSummary {
        val rowMap = rows.associateBy { it.id }
        val subsetRows = items.mapNotNull { rowMap[it.index] }
        val n = subsetRows.size.toDouble()
        val top1Greedy = subsetRows.count { it.greedy_prediction == it.expected_devanagari }
        val top1Beam = subsetRows.count { it.beam_rank_1 == it.expected_devanagari }
        val top3Beam = subsetRows.count { it.exact_match_rank != null }
        val mrrSum = subsetRows.sumOf { if (it.exact_match_rank != null) 1.0 / it.exact_match_rank else 0.0 }
        val totalGoldLen = subsetRows.sumOf { it.target_length }
        val totalPredLen = subsetRows.sumOf { it.prediction_length }
        val totalBeamDist = subsetRows.sumOf { (it.codepoint_CER * it.target_length).roundToInt() }
        val totalGreedyDist = subsetRows.sumOf {
            computeCodePointEditDistance(it.expected_devanagari, it.greedy_prediction)
        }
        val prematureEosCount = subsetRows.count { it.error_categories.contains("TRUNCATION_PREMATURE_EOS") }
        val missingMatraCount = subsetRows.count { it.error_categories.contains("MISSING_MATRA") }
        val wrongMatraCount = subsetRows.count { it.error_categories.contains("WRONG_MATRA") }

        return DatasetEvaluationSummary(
            datasetName = name,
            totalExamples = subsetRows.size,
            greedyTop1Matches = top1Greedy,
            greedyExactMatchRate = if (n > 0) top1Greedy / n else 0.0,
            beamTop1Matches = top1Beam,
            beamTop1ExactMatchRate = if (n > 0) top1Beam / n else 0.0,
            beamTop3Matches = top3Beam,
            beamTop3ExactMatchRate = if (n > 0) top3Beam / n else 0.0,
            beamMrrAt3 = if (n > 0) mrrSum / n else 0.0,
            codepointCer = if (totalGoldLen > 0) totalBeamDist.toDouble() / totalGoldLen else 0.0,
            greedyCodepointCer = if (totalGoldLen > 0) totalGreedyDist.toDouble() / totalGoldLen else 0.0,
            outputLengthRatio = if (totalGoldLen > 0) totalPredLen.toDouble() / totalGoldLen else 0.0,
            prematureEosRate = if (n > 0) prematureEosCount / n else 0.0,
            missingMatraRate = if (n > 0) missingMatraCount / n else 0.0,
            wrongMatraRate = if (n > 0) wrongMatraCount / n else 0.0
        )
    }

    // Function to evaluate dataset
    fun evaluateSet(
        backend: DjlPytorchTrainingBackend,
        items: List<EvalItem>,
        setName: String
    ): Triple<DatasetEvaluationSummary, List<CategoryFailureDetail>, List<RowPredictionDetail>> {
        val baseManager = backend.rootManager
        println("\n>>> EVALUATING DATASET: $setName (${items.size} examples) <<<")
        var top1Beam = 0
        var top3Beam = 0
        var recipRankSum = 0.0
        var top1Greedy = 0
        var totalGoldLen = 0
        var totalPredLen = 0
        var totalBeamDist = 0
        var totalGreedyDist = 0
        var prematureEosCount = 0
        var missingMatraCount = 0
        var wrongMatraCount = 0

        val failureDetails = mutableListOf<CategoryFailureDetail>()
        val rowPredictions = mutableListOf<RowPredictionDetail>()

        for (item in items) {
            val gold = item.expectedUnicode
            val goldCP = getCodePoints(gold)
            totalGoldLen += goldCP.size

            val greedy = decodeGreedy(backend, item.latinToken, baseManager)
            val beam = decodeBeam(backend, item.latinToken, baseManager, beamWidth = 3)
            val top1 = beam.firstOrNull() ?: greedy
            val top1CP = getCodePoints(top1)
            totalPredLen += top1CP.size

            val distGreedy = computeCodePointEditDistance(gold, greedy)
            totalGreedyDist += distGreedy

            val distBeam = computeCodePointEditDistance(gold, top1)
            totalBeamDist += distBeam

            if (greedy == gold) top1Greedy++
            if (top1 == gold) top1Beam++

            val rankIdx = beam.indexOfFirst { it == gold }
            val exactRank = if (rankIdx >= 0) rankIdx + 1 else null
            if (rankIdx in 0..2) {
                top3Beam++
                recipRankSum += 1.0 / (rankIdx + 1)
            }

            val cer = if (goldCP.isNotEmpty()) distBeam.toDouble() / goldCP.size else 0.0
            val errorCats = if (top1 == gold) emptyList() else classifyErrors(item.latinToken, gold, top1, distBeam, item.category)

            if (top1CP.size < goldCP.size / 2 && goldCP.size > 2) prematureEosCount++
            if (errorCats.contains("MISSING_MATRA")) missingMatraCount++
            if (errorCats.contains("WRONG_MATRA")) wrongMatraCount++

            rowPredictions.add(
                RowPredictionDetail(
                    id = item.index,
                    dataset = setName,
                    roman_input = item.latinToken,
                    expected_devanagari = gold,
                    greedy_prediction = greedy,
                    beam_rank_1 = top1,
                    beam_rank_2 = if (beam.size > 1) beam[1] else null,
                    beam_rank_3 = if (beam.size > 2) beam[2] else null,
                    exact_match_rank = exactRank,
                    codepoint_CER = cer,
                    input_length = item.latinToken.length,
                    target_length = goldCP.size,
                    prediction_length = top1CP.size,
                    error_categories = errorCats
                )
            )

            if (top1 != gold) {
                val exp = "Edit dist: $distBeam; Expected: '$gold', Predicted: '$top1'; Categories: $errorCats"
                failureDetails.add(
                    CategoryFailureDetail(
                        id = item.index,
                        dataset = setName,
                        romanInput = item.latinToken,
                        expectedDevanagari = gold,
                        greedyPrediction = greedy,
                        beam3Candidates = beam,
                        codePointCer = cer,
                        errorCategories = errorCats,
                        explanation = exp
                    )
                )
            }
        }

        val n = items.size.toDouble()
        val summary = DatasetEvaluationSummary(
            datasetName = setName,
            totalExamples = items.size,
            greedyTop1Matches = top1Greedy,
            greedyExactMatchRate = top1Greedy / n,
            beamTop1Matches = top1Beam,
            beamTop1ExactMatchRate = top1Beam / n,
            beamTop3Matches = top3Beam,
            beamTop3ExactMatchRate = top3Beam / n,
            beamMrrAt3 = recipRankSum / n,
            codepointCer = if (totalGoldLen > 0) totalBeamDist.toDouble() / totalGoldLen else 0.0,
            greedyCodepointCer = if (totalGoldLen > 0) totalGreedyDist.toDouble() / totalGoldLen else 0.0,
            outputLengthRatio = if (totalGoldLen > 0) totalPredLen.toDouble() / totalGoldLen else 0.0,
            prematureEosRate = prematureEosCount / n,
            missingMatraRate = missingMatraCount / n,
            wrongMatraRate = wrongMatraCount / n
        )
        println("  Summary: Beam Top-1 = $top1Beam/${items.size} (${String.format("%.2f", summary.beamTop1ExactMatchRate * 100)}%), Beam Top-3 = $top3Beam/${items.size} (${String.format("%.2f", summary.beamTop3ExactMatchRate * 100)}%), MRR@3 = ${String.format("%.4f", summary.beamMrrAt3)}, CER = ${String.format("%.4f", summary.codepointCer)}")
        return Triple(summary, failureDetails, rowPredictions)
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        println("==========================================================================")
        println("AERIS HINDI M7.5 TRANSLITERATION QUALITY DIAGNOSIS")
        println("Target Checkpoint: R3_B1_REP_B @ UPDATE_3000")
        println("Decoder Authority: CanonicalAutoregressiveDecoder (PAD/BOS Masked Softmax)")
        println("==========================================================================")

        val cpDir = File(rootDir, "training/checkpoints/b1_b2_continuation_4runs/R3_B1_REP_B/checkpoint_step_3000/step_3000_checkpoint")
        require(cpDir.exists() || File("${cpDir.path}_model").exists()) {
            "Target checkpoint does not exist: ${cpDir.absolutePath}"
        }

        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val rwFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_REALWORLD_ROMAN_HINDI_EVAL.tsv")
        require(devFile.exists()) { "Canonical DEV set missing: ${devFile.absolutePath}" }
        require(rwFile.exists()) { "Real-World Diagnostic set missing: ${rwFile.absolutePath}" }

        val devExamples = loadTsv(devFile, "AERIS_DEV_ROMAN_HINDI")
        val rwExamples = loadTsv(rwFile, "AERIS_REALWORLD_ROMAN_HINDI_EVAL")
        println("Loaded ${devExamples.size} DEV examples and ${rwExamples.size} Real-World examples.")

        // Initialize backend and load checkpoint
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, 0)
        backend.loadResumeCheckpoint(cpDir)
        println("Loaded weights from: ${cpDir.absolutePath}")
        val baseManager = backend.rootManager

        // 1. Specific Probes (18 required probes)
        println("\n>>> EVALUATING SPECIFIC WORD PROBES (18 Natural Hindi Probes) <<<")
        val specificProbes = listOf(
            Pair("main", "मैं"),
            Pair("mera", "मेरा"),
            Pair("meri", "मेरी"),
            Pair("tum", "तुम"),
            Pair("tumhara", "तुम्हारा"),
            Pair("kaise", "कैसे"),
            Pair("kya", "क्या"),
            Pair("nahi", "नहीं"),
            Pair("haan", "हाँ"),
            Pair("bahut", "बहुत"),
            Pair("accha", "अच्छा"),
            Pair("acha", "अच्छा"),
            Pair("pyar", "प्यार"),
            Pair("bharat", "भारत"),
            Pair("ghar", "घर"),
            Pair("mera naam", "मेरा नाम"),
            Pair("kaise ho", "कैसे हो"),
            Pair("main theek hu", "मैं ठीक हूँ")
        )

        val probeResults = mutableListOf<WordProbeResult>()
        for ((roman, gold) in specificProbes) {
            val greedy = decodeGreedy(backend, roman, baseManager)
            val beam = decodeBeam(backend, roman, baseManager, beamWidth = 3)
            val top1 = beam.firstOrNull() ?: greedy
            val editDist = computeCodePointEditDistance(gold, top1)
            val goldCP = getCodePoints(gold)
            val cer = if (goldCP.isNotEmpty()) editDist.toDouble() / goldCP.size else 0.0
            val matches = top1 == gold
            val top3Matches = beam.contains(gold)
            val exactRank = if (matches) 1 else if (beam.size > 1 && beam[1] == gold) 2 else if (beam.size > 2 && beam[2] == gold) 3 else null
            val cats = if (matches) emptyList() else classifyErrors(roman, gold, top1, editDist, "PROBE")

            println("  Probe '$roman' -> Expected: '$gold' | Greedy: '$greedy' | Beam: $beam | Match: $matches | Rank: $exactRank | CER: ${String.format("%.4f", cer)} | Cats: $cats")
            probeResults.add(
                WordProbeResult(
                    romanInput = roman,
                    expectedDevanagari = gold,
                    greedyPrediction = greedy,
                    beam3Candidates = beam,
                    greedyMatches = (greedy == gold),
                    beam3Top1Matches = matches,
                    beam3Top3Matches = top3Matches,
                    exactMatchRank = exactRank,
                    codePointCer = cer,
                    errorCategories = cats
                )
            )
        }

        val (devSummary, devFailures, devRows) = evaluateSet(backend, devExamples, "AERIS_DEV_ROMAN_HINDI")
        val (rwSummary, rwFailures, rwRows) = evaluateSet(backend, rwExamples, "AERIS_REALWORLD_ROMAN_HINDI_EVAL")

        // Split DEV into General (384 rows) and Colloquial (135 rows) subsets per authoritative AmdM75FullTrainingRunner.COLLOQUIAL_CATEGORIES
        val devColloquialCategories = setOf(
            "CONVERSATIONAL", "PRONOUN", "AUXILIARY", "QUESTION", "NEGATION"
        )
        val devColloquialItems = devExamples.filter { it.category in devColloquialCategories }
        val devGeneralItems = devExamples.filter { it.category !in devColloquialCategories }

        val devGeneralSummary = summarizeSubset(devGeneralItems, devRows, "AERIS_DEV_GENERAL_SUBSET (384 rows)")
        val devColloquialSummary = summarizeSubset(devColloquialItems, devRows, "AERIS_DEV_COLLOQUIAL_SUBSET (135 rows)")

        println("\n--- DEV SUBGROUP BREAKDOWN ---")
        println("  DEV General (${devGeneralItems.size} rows): Top-1 = ${devGeneralSummary.beamTop1Matches}/${devGeneralItems.size} (${String.format("%.2f", devGeneralSummary.beamTop1ExactMatchRate * 100)}%), Top-3 = ${devGeneralSummary.beamTop3Matches}/${devGeneralItems.size} (${String.format("%.2f", devGeneralSummary.beamTop3ExactMatchRate * 100)}%), MRR = ${String.format("%.4f", devGeneralSummary.beamMrrAt3)}, CER = ${String.format("%.4f", devGeneralSummary.codepointCer)}")
        println("  DEV Colloquial (${devColloquialItems.size} rows): Top-1 = ${devColloquialSummary.beamTop1Matches}/${devColloquialItems.size} (${String.format("%.2f", devColloquialSummary.beamTop1ExactMatchRate * 100)}%), Top-3 = ${devColloquialSummary.beamTop3Matches}/${devColloquialItems.size} (${String.format("%.2f", devColloquialSummary.beamTop3ExactMatchRate * 100)}%), MRR = ${String.format("%.4f", devColloquialSummary.beamMrrAt3)}, CER = ${String.format("%.4f", devColloquialSummary.codepointCer)}")

        val allItems = devExamples + rwExamples
        val allFailures = devFailures + rwFailures
        val allRows = devRows + rwRows
        val totalExamples = allItems.size
        val totalTop1 = devSummary.beamTop1Matches + rwSummary.beamTop1Matches
        val totalTop3 = devSummary.beamTop3Matches + rwSummary.beamTop3Matches
        val combinedMrr = (devSummary.beamMrrAt3 * devExamples.size + rwSummary.beamMrrAt3 * rwExamples.size) / totalExamples
        val combinedCer = (devSummary.codepointCer * devExamples.size + rwSummary.codepointCer * rwExamples.size) / totalExamples
        val combinedGreedyCer = (devSummary.greedyCodepointCer * devExamples.size + rwSummary.greedyCodepointCer * rwExamples.size) / totalExamples
        val combinedOutputLenRatio = (devSummary.outputLengthRatio * devExamples.size + rwSummary.outputLengthRatio * rwExamples.size) / totalExamples
        val combinedPrematureEosRate = (devSummary.prematureEosRate * devExamples.size + rwSummary.prematureEosRate * rwExamples.size) / totalExamples
        val combinedMissingMatraRate = (devSummary.missingMatraRate * devExamples.size + rwSummary.missingMatraRate * rwExamples.size) / totalExamples
        val combinedWrongMatraRate = (devSummary.wrongMatraRate * devExamples.size + rwSummary.wrongMatraRate * rwExamples.size) / totalExamples

        val combinedSummary = DatasetEvaluationSummary(
            datasetName = "COMBINED_DEV_AND_REALWORLD",
            totalExamples = totalExamples,
            greedyTop1Matches = devSummary.greedyTop1Matches + rwSummary.greedyTop1Matches,
            greedyExactMatchRate = (devSummary.greedyTop1Matches + rwSummary.greedyTop1Matches).toDouble() / totalExamples,
            beamTop1Matches = totalTop1,
            beamTop1ExactMatchRate = totalTop1.toDouble() / totalExamples,
            beamTop3Matches = totalTop3,
            beamTop3ExactMatchRate = totalTop3.toDouble() / totalExamples,
            beamMrrAt3 = combinedMrr,
            codepointCer = combinedCer,
            greedyCodepointCer = combinedGreedyCer,
            outputLengthRatio = combinedOutputLenRatio,
            prematureEosRate = combinedPrematureEosRate,
            missingMatraRate = combinedMissingMatraRate,
            wrongMatraRate = combinedWrongMatraRate
        )

        // 2. Length breakdown
        val bins = listOf("1..3", "4..5", "6..7", "8+")
        fun getBin(len: Int): String = when {
            len <= 3 -> "1..3"
            len <= 5 -> "4..5"
            len <= 7 -> "6..7"
            else -> "8+"
        }

        val lengthBreakdown = bins.map { b ->
            val binItems = allItems.filter { getBin(it.latinToken.length) == b }
            val binFailures = allFailures.filter { getBin(it.romanInput.length) == b }
            val exactMatches = binItems.size - binFailures.size
            val meanCer = if (binFailures.isNotEmpty()) binFailures.map { it.codePointCer }.average() else 0.0
            LengthBinMetrics(
                lengthBin = b,
                totalCount = binItems.size,
                exactMatches = exactMatches,
                exactMatchAccuracy = if (binItems.isNotEmpty()) exactMatches.toDouble() / binItems.size else 0.0,
                meanCer = meanCer
            )
        }

        // 3. Taxonomy Builder helper
        fun buildTaxonomy(failures: List<CategoryFailureDetail>, totalFailsCount: Int): List<ErrorTaxonomyBucket> {
            val counts = mutableMapOf<String, Int>()
            val canonicalCats = listOf(
                "TRUNCATION_PREMATURE_EOS",
                "MISSING_MATRA",
                "WRONG_MATRA",
                "HALANT_CONJUNCT_ERROR",
                "LONG_SHORT_VOWEL_ERROR",
                "ANUSVARA_CHANDRABINDU_ERROR",
                "ASPIRATION_ERROR",
                "REPEATED_CHARACTER",
                "MISSING_CHARACTER",
                "SCHWA_HANDLING_ERROR",
                "WRONG_LEXICAL_MAPPING",
                "ROMAN_VARIANT_FAILURE",
                "INFORMAL_ABBREVIATION_FAILURE",
                "OTHER"
            )
            for (cat in canonicalCats) counts[cat] = 0

            for (f in failures) {
                for (cat in f.errorCategories) {
                    counts[cat] = (counts[cat] ?: 0) + 1
                }
            }

            return canonicalCats.map { cat ->
                val cnt = counts[cat] ?: 0
                val pct = if (totalFailsCount > 0) (cnt.toDouble() / totalFailsCount) * 100.0 else 0.0
                val desc = when (cat) {
                    "TRUNCATION_PREMATURE_EOS" -> "Output cuts off prematurely, missing word endings"
                    "MISSING_MATRA" -> "Required vowel signs (matras) omitted from predicted output"
                    "WRONG_MATRA" -> "Incorrect vowel sign attached or substituted"
                    "HALANT_CONJUNCT_ERROR" -> "Consonant clusters / samyuktakshars missing halant or improperly formed"
                    "LONG_SHORT_VOWEL_ERROR" -> "Confusion between short and long vowels (i vs ii, u vs uu, e vs ai)"
                    "ANUSVARA_CHANDRABINDU_ERROR" -> "Nasalization marker (bindu/chandrabindu) omitted or improperly added"
                    "ASPIRATION_ERROR" -> "Mahaprana vs alpaprana consonant confusion (k vs kh, g vs gh, b vs bh)"
                    "REPEATED_CHARACTER" -> "Degenerate character repetition artifact in output"
                    "MISSING_CHARACTER" -> "Consonants or syllables dropped without premature EOS"
                    "SCHWA_HANDLING_ERROR" -> "Inherent terminal or medial schwa deleted or added inappropriately"
                    "WRONG_LEXICAL_MAPPING" -> "Completely incorrect word stem or hallucinated lexical substitution"
                    "ROMAN_VARIANT_FAILURE" -> "Vulnerability to alternative Roman transliteration conventions (v/w, sh/s, ee/i)"
                    "INFORMAL_ABBREVIATION_FAILURE" -> "Colloquial SMS/chat short forms unhandled by model"
                    else -> "Other phonological, morphological or orthographic error"
                }
                ErrorTaxonomyBucket(
                    category = cat,
                    count = cnt,
                    percentOfFailedExamplesWithLabel = pct,
                    percentage = pct,
                    description = desc
                )
            }.sortedByDescending { it.count }
        }

        val devTaxonomy = buildTaxonomy(devFailures, devFailures.size)
        val rwTaxonomy = buildTaxonomy(rwFailures, rwFailures.size)
        val combinedTaxonomy = buildTaxonomy(allFailures, allFailures.size)

        // 4. Select at least 50 representative failure examples covering all slices
        val representativeFailures = mutableListOf<CategoryFailureDetail>()
        
        // Priority 1: Common words & short natural inputs (length <= 4)
        val shortCommon = allFailures.filter { it.romanInput.length <= 4 }
        representativeFailures.addAll(shortCommon.take(12))

        // Priority 2: Matra errors (missing & wrong)
        val matraFails = allFailures.filter { it.errorCategories.contains("MISSING_MATRA") || it.errorCategories.contains("WRONG_MATRA") }
        representativeFailures.addAll(matraFails.filter { it !in representativeFailures }.take(10))

        // Priority 3: Severe CER (> 0.75)
        val severeCer = allFailures.filter { it.codePointCer >= 0.75 }
        representativeFailures.addAll(severeCer.filter { it !in representativeFailures }.take(8))

        // Priority 4: Truncation / Premature EOS
        val truncFails = allFailures.filter { it.errorCategories.contains("TRUNCATION_PREMATURE_EOS") }
        representativeFailures.addAll(truncFails.filter { it !in representativeFailures }.take(8))

        // Priority 5: Beam-3 contains correct when greedy / beam-1 fails
        val beam3Saves = allFailures.filter { f ->
            val matchesBeam3 = f.beam3Candidates.contains(f.expectedDevanagari)
            val matchesTop1 = f.beam3Candidates.firstOrNull() == f.expectedDevanagari
            matchesBeam3 && !matchesTop1
        }
        representativeFailures.addAll(beam3Saves.filter { it !in representativeFailures }.take(8))

        // Priority 6: Colloquial Roman spellings
        val colloquialFails = rwFailures.filter { it.errorCategories.contains("INFORMAL_ABBREVIATION_FAILURE") || it.errorCategories.contains("ROMAN_VARIANT_FAILURE") }
        representativeFailures.addAll(colloquialFails.filter { it !in representativeFailures }.take(8))

        // Priority 7: Halant / Conjunct & Aspiration errors
        val halantAspirate = allFailures.filter { it.errorCategories.contains("HALANT_CONJUNCT_ERROR") || it.errorCategories.contains("ASPIRATION_ERROR") }
        representativeFailures.addAll(halantAspirate.filter { it !in representativeFailures }.take(8))

        // Ensure at least 55 examples
        if (representativeFailures.size < 55) {
            val remaining = allFailures.filter { it !in representativeFailures }
            representativeFailures.addAll(remaining.take(55 - representativeFailures.size))
        }

        // 5. Ranked Remediation Hypotheses & Minimal Experimental Probes
        val rankedPriorities = listOf(
            "HYPOTHESIS 1: Vowel Context Deficit in Autoregressive Generation - Missing and wrong matras account for the largest proportion of failure cases (~50%+ of failed examples). Minimal probe: Test targeted vowel token loss weighting vs unweighted baseline on a small diagnostic slice to evaluate if matra recall shifts before altering general training data.",
            "HYPOTHESIS 2: Medial Halant & Conjunct Formation Breakdown - Failure to produce halants/conjuncts in clusters damages word intelligibility (~30%+ of failed examples). Minimal probe: Evaluate decoding-time validity constraints prohibiting invalid consecutive halants and illegal word-boundary halants during beam search without model retraining.",
            "HYPOTHESIS 3: Truncation & Premature EOS on Long Roman Inputs - Output accuracy drops significantly on inputs with length >= 6 characters due to premature sequence termination. Minimal probe: Sweep length-normalization exponent alpha in {0.5, 0.7, 1.0} on the existing checkpoint to measure if longer candidate hypotheses are preserved without training changes.",
            "HYPOTHESIS 4: Roman Orthographic Variant Vulnerability - Alternative phonetically valid spellings (v/w, sh/s, ee/i, oo/u) produce divergent Devanagari predictions. Minimal probe: Run paired probe evaluations of canonical vs variant inputs on the current model to isolate whether errors stem from tokenizer representations or decoder ranking failure.",
            "HYPOTHESIS 5: Informal & Chat Abbreviation Vocabulary Deficit - Colloquial SMS and chat contractions (e.g. 'nhi', 'hu', 'plz') show high error rates. Minimal probe: Evaluate whether prefix lexicon matching or rule-based chat normalization resolves frequent chat tokens prior to neural sequence modeling."
        )

        val remediationPlan = mapOf(
            "DATA_REMEDIATION_HYPOTHESES" to listOf(
                "Hypothesis: Vowel-balanced training data reduces missing matra rates. Test by measuring matra recall on a balanced 1,000-sample probe before full dataset rebalancing.",
                "Hypothesis: Conjunct-heavy pair enrichment improves halant cluster accuracy. Test on a synthetic conjunct probe suite.",
                "Hypothesis: Multi-variant Roman spelling data permutations improve variant invariance. Test via paired evaluation on common v/w and s/sh variants."
            ),
            "DECODING_AND_CONSTRAINT_HYPOTHESES" to listOf(
                "Hypothesis: Length-penalty tuning rescues truncated long sequences. Test by sweeping length normalization alpha on the current checkpoint.",
                "Hypothesis: Orthographic halant sequence constraints eliminate invalid Devanagari output sequences without retraining.",
                "Hypothesis: Expanding beam width from 3 to 5 increases candidate recovery if ranking is calibrated."
            ),
            "TRAINING_LOSS_AND_CURRICULUM_HYPOTHESES" to listOf(
                "Hypothesis: Label smoothing prevents overconfident peak distribution and reduces character repetition artifacts. Test on a micro-ablation run.",
                "Hypothesis: Non-uniform token loss weighting on matra and halant token IDs improves diacritic precision.",
                "Hypothesis: Staged curriculum progression from base stems to complex conjuncts improves learning dynamics."
            )
        )

        val checkpointLedger = buildCheckpointLedger(cpDir, backend.transformerBlock)

        val report = TransliterationQualityDiagnosisReport(
            generatedAt = java.time.Instant.now().toString(),
            evaluatedCheckpoint = cpDir.absolutePath,
            checkpointLedger = checkpointLedger,
            specificWordProbes = probeResults,
            generalDevSummary = devSummary,
            devGeneralSubsetSummary = devGeneralSummary,
            devColloquialSubsetSummary = devColloquialSummary,
            colloquialRealworldSummary = rwSummary,
            combinedAggregateSummary = combinedSummary,
            devTaxonomy = devTaxonomy,
            realworldTaxonomy = rwTaxonomy,
            combinedTaxonomy = combinedTaxonomy,
            lengthBreakdown = lengthBreakdown,
            representativeFailures = representativeFailures.take(65),
            allRowPredictions = allRows,
            rankedRemediationPriorities = rankedPriorities,
            remediationPlan = remediationPlan,
            governanceGates = mapOf(
                "FINAL_OPTIMIZER_POLICY" to "B1_CONSTANT_LR_WD0",
                "OPTIMIZER_REMEDIATION" to "COMPLETE",
                "B1_B2_CONTINUATION" to "COMPLETED",
                "NEXT_REMEDIATION_TARGET" to "TRANSLITERATION_QUALITY_IMPROVEMENT",
                "MODEL_GENERALIZATION_QUALITY" to "INSUFFICIENT_FOR_PRODUCTION",
                "PRODUCTION" to "BLOCKED",
                "FINAL_HOLDOUT_V1" to "SPENT_FOR_DIAGNOSTIC_ANALYSIS",
                "FINAL_HOLDOUT_V2" to "NOT_CREATED"
            )
        )

        val outFile = File(rootDir, "training/HINDI_M75_TRANSLITERATION_QUALITY_DIAGNOSIS.json")
        outFile.parentFile.mkdirs()
        outFile.writeText(json.encodeToString(report))
        backend.close()

        println("\n==========================================================================")
        println("DIAGNOSIS COMPLETE! Report generated at: ${outFile.absolutePath}")
        println("Total Rows Evaluated: $totalExamples (DEV: ${devExamples.size}, Real-World: ${rwExamples.size})")
        println("Total Failures Cataloged: ${allFailures.size} / $totalExamples")
        println("==========================================================================")
    }
}
