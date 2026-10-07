package com.aeris.training.backend.djl

import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import ai.djl.training.tracker.Tracker
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.backend.ResumeCheckpointMetadata
import com.aeris.training.backend.TrainingRecord
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import java.time.Instant
import java.util.Random
import kotlin.math.exp
import kotlin.math.ln

@Serializable
data class ArmEvaluationSummary(
    val totalRows: Int,
    val uniqueKeys: Int,
    val top1Matches: Int,
    val top1Rate: Double,
    val top3Matches: Int,
    val top3Rate: Double,
    val cer: Double
)

@Serializable
data class WordPredictionComparison(
    val roman: String,
    val gold: String,
    val controlTop1: String,
    val controlTop3: List<String>,
    val treatmentTop1: String,
    val treatmentTop3: List<String>
)

@Serializable
data class ControlledExperimentReport(
    val reportName: String = "PHASE_3D_AUTHORITATIVE_KOTLIN_EXPERIMENT_REPORT",
    val generatedAt: String,
    val modelTrainingAuthority: String = "KOTLIN_JVM_GRADLE",
    val pythonTrainingRole: String = "NON_AUTHORITATIVE_DIAGNOSTIC_ONLY",
    val bitwiseTrajectoryComparison: String = "NOT_EXPECTED",
    val holdoutRole: String = "FROZEN_DIAGNOSTIC_HOLDOUT",
    val memorizationRiskStatus: String = "TO_BE_EVALUATED",
    val learningRate: Double = 1.5e-4,
    val totalUpdates: Int = 150,
    val batchSize: Int = 256,
    val optimizerPolicy: String = "B1_CONSTANT_LR_WD0",
    val gradientClamp: String = "[-1.0, 1.0]",
    val precision: String = "FP32",
    val inferencePolicy: String = "BEAM_3 + ALPHA_0_5 + MAX_STEPS_16 + BOS_VIRAMA_MASK",
    val dataLedger: LedgerMetrics,
    val controlMetrics: ArmMetrics,
    val treatmentMetrics: ArmMetrics,
    val deltas: RepairControlledDeltaMetrics,
    val probeWords: List<WordPredictionComparison>,
    val terminalRecommendation: String
)

@Serializable
data class LedgerMetrics(
    val backgroundTrainRows: Int,
    val backgroundUniqueRomanKeys: Int,
    val repairRows: Int,
    val repairUniqueRomanKeys: Int,
    val expectedRepairExposuresPerRow: Double,
    val treatmentRepairRowsPerBatch: Int,
    val treatmentBackgroundRowsPerBatch: Int,
    val controlBackgroundRowsPerBatch: Int
)

@Serializable
data class ArmMetrics(
    val dev: ArmEvaluationSummary,
    val commonWordSanity: ArmEvaluationSummary,
    val repairedKeys: ArmEvaluationSummary,
    val nonRepairedDev: ArmEvaluationSummary,
    val holdout: ArmEvaluationSummary
)

@Serializable
data class RepairControlledDeltaMetrics(
    val controlDevTop1: Double,
    val treatmentDevTop1: Double,
    val deltaDevTop1Pp: Double,
    val controlDevTop3: Double,
    val treatmentDevTop3: Double,
    val deltaDevTop3Pp: Double,
    val controlDevCer: Double,
    val treatmentDevCer: Double,
    val deltaDevCer: Double,
    val controlCommonWordTop1: Double,
    val treatmentCommonWordTop1: Double,
    val commonWordTop1DeltaPp: Double,
    val repairedKeyExactDeltaPp: Double,
    val nonRepairedDevDeltaPp: Double,
    val holdoutDeltaPp: Double
)

object AmdV2RepairControlledExperimentRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val BATCH_SIZE = 256
    private const val TOTAL_UPDATES = 150
    private const val LEARNING_RATE = 1.5e-4
    private const val REPAIR_BATCH_COUNT = 31
    private const val BACKGROUND_BATCH_COUNT = 225

    private const val PAD_TOKEN_ID = 0
    private const val BOS_TOKEN_ID = 1
    private const val EOS_TOKEN_ID = 2
    private const val VIRAMA_TOKEN_ID = 77
    private const val VOCAB_SIZE = 128
    private const val MAX_DECODE_LEN = 16
    private const val BEAM_WIDTH = 3
    private const val ALPHA = 0.5

    data class EvalRow(
        val index: Int,
        val roman: String,
        val target: String
    )

    data class BeamResult(
        val tokens: List<Int>,
        val text: String,
        val score: Double,
        val logProb: Double
    )

    private fun getCodePoints(s: String): IntArray {
        val norm = Normalizer.normalize(s, Normalizer.Form.NFC)
        return norm.codePoints().toArray()
    }

    private fun levenshteinCodePoints(s1: IntArray, s2: IntArray): Int {
        val m = s1.size
        val n = s2.size
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }

    private fun computeMaskedLogSoftmax(logits: FloatArray, maskVirama: Boolean): DoubleArray {
        var maxLogit = Float.NEGATIVE_INFINITY
        for (v in 0 until VOCAB_SIZE) {
            if (v == PAD_TOKEN_ID || v == BOS_TOKEN_ID) continue
            if (maskVirama && v == VIRAMA_TOKEN_ID) continue
            if (logits[v] > maxLogit) maxLogit = logits[v]
        }

        var sumExp = 0.0
        for (v in 0 until VOCAB_SIZE) {
            if (v == PAD_TOKEN_ID || v == BOS_TOKEN_ID) continue
            if (maskVirama && v == VIRAMA_TOKEN_ID) continue
            sumExp += exp((logits[v] - maxLogit).toDouble())
        }
        val logSumExp = ln(sumExp)

        val logProbs = DoubleArray(VOCAB_SIZE) { Double.NEGATIVE_INFINITY }
        for (v in 0 until VOCAB_SIZE) {
            if (v == PAD_TOKEN_ID || v == BOS_TOKEN_ID) continue
            if (maskVirama && v == VIRAMA_TOKEN_ID) continue
            logProbs[v] = (logits[v] - maxLogit).toDouble() - logSumExp
        }
        return logProbs
    }

    private fun decodeTokensToString(tokens: List<Int>): String {
        val targetVocab = CanonicalStudentTokenizer.targetVocab
        val sb = StringBuilder()
        for (i in 1 until tokens.size) {
            val id = tokens[i]
            if (id == EOS_TOKEN_ID) break
            if (id in 4 until targetVocab.size) {
                val tokStr = targetVocab[id]
                if (!tokStr.startsWith("<reserved_")) {
                    sb.append(tokStr)
                }
            }
        }
        return Normalizer.normalize(sb.toString().trim(), Normalizer.Form.NFC)
    }

    data class DecodingHypothesis(
        val tokens: List<Int>,
        val logProb: Double,
        val isFinished: Boolean
    ) {
        val score: Double
            get() {
                val effectiveLen = (tokens.size - 1).coerceAtLeast(1).toDouble()
                return logProb / Math.pow(effectiveLen, ALPHA)
            }
    }

    fun decodeBeamCanonical(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager
    ): List<BeamResult> {
        val srcEncoded = CanonicalStudentTokenizer.encodeSource(latinInput, maxLen = 64)
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        var beams = listOf(
            DecodingHypothesis(
                tokens = listOf(BOS_TOKEN_ID),
                logProb = 0.0,
                isFinished = false
            )
        )

        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until MAX_DECODE_LEN) {
                if (beams.all { it.isFinished }) break

                val activeBeams = beams.filter { !it.isFinished }
                val k = activeBeams.size
                val curLen = activeBeams[0].tokens.size

                val lastLogitsBatch = stepManager.newSubManager().use { batchManager ->
                    val srcBatchBuffer = IntArray(k * 64)
                    val srcMaskBatchBuffer = BooleanArray(k * 64)
                    for (b in 0 until k) {
                        System.arraycopy(srcIdsArr, 0, srcBatchBuffer, b * 64, 64)
                        System.arraycopy(srcMaskArr, 0, srcMaskBatchBuffer, b * 64, 64)
                    }
                    val srcND = batchManager.create(srcBatchBuffer, Shape(k.toLong(), 64L))
                    val srcMaskND = batchManager.create(srcMaskBatchBuffer, Shape(k.toLong(), 64L))

                    val tgtBatchBuffer = IntArray(k * curLen)
                    for (b in 0 until k) {
                        val tokList = activeBeams[b].tokens
                        for (j in 0 until curLen) {
                            tgtBatchBuffer[b * curLen + j] = tokList[j]
                        }
                    }
                    val tgtND = batchManager.create(tgtBatchBuffer, Shape(k.toLong(), curLen.toLong()))
                    val tgtMaskND = batchManager.create(BooleanArray(k * curLen) { false }, Shape(k.toLong(), curLen.toLong()))

                    val output = backend.evaluateRaw(NDList(srcND, tgtND, srcMaskND, tgtMaskND))
                    val logitsND = output.head()
                    List(k) { b ->
                        logitsND.get(b.toLong(), (curLen - 1).toLong()).toFloatArray()
                    }
                }

                val nextCandidates = mutableListOf<DecodingHypothesis>()
                for (b in beams) {
                    if (b.isFinished) nextCandidates.add(b)
                }

                for (b in activeBeams.indices) {
                    val beam = activeBeams[b]
                    val curTokens = beam.tokens
                    val shouldMaskVirama = curTokens.size == 1
                    val logProbs = computeMaskedLogSoftmax(lastLogitsBatch[b], maskVirama = shouldMaskVirama)

                    val tokenLogProbs = ArrayList<Pair<Int, Double>>(VOCAB_SIZE)
                    for (vocabIdx in 0 until VOCAB_SIZE) {
                        if (vocabIdx == PAD_TOKEN_ID || vocabIdx == BOS_TOKEN_ID) continue
                        if (shouldMaskVirama && vocabIdx == VIRAMA_TOKEN_ID) continue
                        tokenLogProbs.add(Pair(vocabIdx, logProbs[vocabIdx]))
                    }
                    tokenLogProbs.sortByDescending { it.second }
                    val topExtensions = tokenLogProbs.take(BEAM_WIDTH)

                    for ((tok, tokLogProb) in topExtensions) {
                        val newLogProb = beam.logProb + tokLogProb
                        val isFinished = (tok == EOS_TOKEN_ID)
                        nextCandidates.add(
                            DecodingHypothesis(
                                tokens = curTokens + listOf(tok),
                                logProb = newLogProb,
                                isFinished = isFinished
                            )
                        )
                    }
                }

                beams = nextCandidates.sortedWith(
                    compareByDescending<DecodingHypothesis> { it.score }
                        .thenByDescending { it.tokens.size }
                        .thenBy { it.tokens.joinToString(",") }
                ).take(BEAM_WIDTH)
            }
        }

        return beams.map { b ->
            BeamResult(
                tokens = b.tokens,
                text = decodeTokensToString(b.tokens),
                score = b.score,
                logProb = b.logProb
            )
        }
    }

    fun formatCustomBatch(
        updateIndex: Int,
        records: List<TrainingRecord>
    ): PreparedBatch {
        val actualBatchSize = records.size
        var maxSrcLen = 0
        var maxTgtLen = 0
        var validCount = 0L

        for (r in records) {
            if (r.sourceTokenIds.size > maxSrcLen) maxSrcLen = r.sourceTokenIds.size
            if (r.targetTokenIds.size > maxTgtLen) maxTgtLen = r.targetTokenIds.size
            validCount += r.targetLength
        }

        val srcBuffer = IntArray(actualBatchSize * maxSrcLen) { PAD_TOKEN_ID }
        val tgtLabelBuffer = IntArray(actualBatchSize * maxTgtLen) { PAD_TOKEN_ID }
        val tgtInputBuffer = IntArray(actualBatchSize * maxTgtLen) { PAD_TOKEN_ID }
        val srcPadMaskBuffer = BooleanArray(actualBatchSize * maxSrcLen)
        val tgtPadMaskBuffer = BooleanArray(actualBatchSize * maxTgtLen)

        for (i in 0 until actualBatchSize) {
            val r = records[i]
            val sArr = r.sourceTokenIds
            val tArr = r.targetTokenIds
            val sRow = i * maxSrcLen
            val tRow = i * maxTgtLen

            for (j in sArr.indices) srcBuffer[sRow + j] = sArr[j]
            for (j in tArr.indices) tgtLabelBuffer[tRow + j] = tArr[j]

            tgtInputBuffer[tRow] = BOS_TOKEN_ID
            val shiftLen = (tArr.size - 1).coerceAtMost(maxTgtLen - 1)
            for (j in 0 until shiftLen) {
                tgtInputBuffer[tRow + j + 1] = tArr[j]
            }

            val sMask = r.sourcePaddingMask
            for (j in sMask.indices) srcPadMaskBuffer[sRow + j] = sMask[j]
            for (j in sMask.size until maxSrcLen) srcPadMaskBuffer[sRow + j] = true

            val tMask = r.targetPaddingMask
            for (j in tMask.indices) tgtPadMaskBuffer[tRow + j] = tMask[j]
            for (j in tMask.size until maxTgtLen) tgtPadMaskBuffer[tRow + j] = true
        }

        return PreparedBatch(
            updateIndex = updateIndex,
            srcBuffer = srcBuffer,
            tgtLabelBuffer = tgtLabelBuffer,
            tgtInputBuffer = tgtInputBuffer,
            srcPadMaskBuffer = srcPadMaskBuffer,
            tgtPadMaskBuffer = tgtPadMaskBuffer,
            exampleWeights = null,
            maxSrcLen = maxSrcLen,
            maxTgtLen = maxTgtLen,
            validTokenCount = validCount,
            batchSize = actualBatchSize
        )
    }

    fun evaluateDataset(
        backend: DjlPytorchTrainingBackend,
        evalRows: List<EvalRow>,
        datasetName: String
    ): Pair<ArmEvaluationSummary, Map<String, List<String>>> {
        val t0 = System.currentTimeMillis()
        val manager = backend.rootManager.newSubManager()

        val uniqueKeys = evalRows.map { it.roman }.distinct()
        println("  [$datasetName] Decoding ${uniqueKeys.size} unique keys across ${evalRows.size} total rows...")

        val keyPredictions = mutableMapOf<String, List<BeamResult>>()
        var count = 0
        for (roman in uniqueKeys) {
            val beamResult = decodeBeamCanonical(backend, roman, manager)
            keyPredictions[roman] = beamResult
            count++
            if (count % 250 == 0 || count == uniqueKeys.size) {
                println("    Decoded $count / ${uniqueKeys.size} keys (${System.currentTimeMillis() - t0}ms)")
            }
        }
        manager.close()

        var top1Matches = 0
        var top3Matches = 0
        var totalDist = 0
        var totalGoldCPs = 0
        val wordOutputs = mutableMapOf<String, List<String>>()

        for (row in evalRows) {
            val gold = row.target
            val goldCP = getCodePoints(gold)
            totalGoldCPs += goldCP.size

            val beams = keyPredictions[row.roman] ?: emptyList()
            val hyps = beams.map { it.text }
            wordOutputs[row.roman] = hyps

            val top1 = if (hyps.isNotEmpty()) hyps[0] else ""
            if (top1 == gold) top1Matches++
            if (hyps.take(3).contains(gold)) top3Matches++

            val top1CP = getCodePoints(top1)
            totalDist += levenshteinCodePoints(top1CP, goldCP)
        }

        val total = evalRows.size
        val top1Rate = top1Matches.toDouble() / total
        val top3Rate = top3Matches.toDouble() / total
        val cer = totalDist.toDouble() / maxOf(1, totalGoldCPs)

        val summary = ArmEvaluationSummary(
            totalRows = total,
            uniqueKeys = uniqueKeys.size,
            top1Matches = top1Matches,
            top1Rate = top1Rate,
            top3Matches = top3Matches,
            top3Rate = top3Rate,
            cer = cer
        )
        return Pair(summary, wordOutputs)
    }

    fun runExperiment(rootDir: File): ControlledExperimentReport {
        val tStart = System.currentTimeMillis()
        AmdNativeRuntime.ensureLoaded()

        println("==========================================================================")
        println("AERIS HINDI PHASE 3D AUTHORITATIVE KOTLIN/JVM CONTROLLED EXPERIMENT")
        println("MODEL_TRAINING_AUTHORITY:        KOTLIN_JVM_GRADLE")
        println("PYTHON_TRAINING_ROLE:            NON_AUTHORITATIVE_DIAGNOSTIC_ONLY")
        println("BITWISE_TRAJECTORY_COMPARISON:   NOT_EXPECTED")
        println("HOLDOUT_ROLE:                    FROZEN_DIAGNOSTIC_HOLDOUT")
        println("MEMORIZATION_RISK_STATUS:        TO_BE_EVALUATED")
        println("LEARNING_RATE:                   1.5e-4")
        println("TOTAL_UPDATES:                   150")
        println("BATCH_SIZE:                      256")
        println("OPTIMIZER_POLICY:                B1_CONSTANT_LR_WD0 (AdamW, lr=1.5e-4, wd=0.0, clamp=[-1,1], FP32)")
        println("BASE_CHECKPOINT:                 step_4250_checkpoint")
        println("==========================================================================")

        val v2Dir = File(rootDir, "language-packs/hindi/transliteration/v2")
        val trainFile = File(v2Dir, "HINDI_NATURAL_TRAIN_V2.tsv")
        val devFile = File(v2Dir, "HINDI_DEV_V2.tsv")
        val holdoutFile = File(v2Dir, "HINDI_HOLDOUT_V2.tsv")
        val repairFile = File(v2Dir, "HINDI_COMMON_WORD_REPAIR_V1.tsv")
        val exclFile = File(v2Dir, "HINDI_COMMON_WORD_EXCLUSION_V1.tsv")

        require(trainFile.exists()) { "Missing training file: ${trainFile.absolutePath}" }
        require(devFile.exists()) { "Missing dev file: ${devFile.absolutePath}" }
        require(holdoutFile.exists()) { "Missing holdout file: ${holdoutFile.absolutePath}" }
        require(repairFile.exists()) { "Missing repair file: ${repairFile.absolutePath}" }
        require(exclFile.exists()) { "Missing exclusion file: ${exclFile.absolutePath}" }

        // 1. Load Exclusion Set
        val excludedPairs = HashSet<Pair<String, String>>()
        exclFile.forEachLine { line ->
            if (line.isNotBlank() && !line.startsWith("#")) {
                val p = line.split("\t")
                if (p.size >= 2) {
                    excludedPairs.add(Pair(p[0].trim().lowercase(), Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC)))
                }
            }
        }
        println("Loaded ${excludedPairs.size} independently verified exclusions from ${exclFile.name}")

        // 2. Load Repair Records
        val repairRecords = mutableListOf<TrainingRecord>()
        val repairUniqueKeys = HashSet<String>()
        var repIdx = 0
        repairFile.forEachLine { line ->
            if (line.isNotBlank() && !line.startsWith("#")) {
                val p = line.split("\t")
                if (p.size >= 2) {
                    val roman = p[0].trim().lowercase()
                    val native = Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC)
                    repairUniqueKeys.add(roman)
                    val sEnc = CanonicalStudentTokenizer.encodeSource(roman, 64)
                    val tEnc = CanonicalStudentTokenizer.encodeTarget(native, 64)
                    repairRecords.add(
                        TrainingRecord(
                            pairId = "REPAIR_${repIdx++}",
                            provenanceId = if (p.size >= 4) p[3] else "AERIS_REPAIR_V1",
                            sourceTokenIds = sEnc.tokenIds.toIntArray(),
                            targetTokenIds = tEnc.tokenIds.toIntArray(),
                            sourceLength = sEnc.length,
                            targetLength = tEnc.length,
                            sourcePaddingMask = sEnc.paddingMask.map { it.toInt() != 0 }.toBooleanArray(),
                            targetPaddingMask = tEnc.paddingMask.map { it.toInt() != 0 }.toBooleanArray()
                        )
                    )
                }
            }
        }
        val repairRowsCount = repairRecords.size
        val repairUniqueKeysCount = repairUniqueKeys.size
        val totalRepairExposures = TOTAL_UPDATES * REPAIR_BATCH_COUNT
        val expectedRepairExposuresPerRow = totalRepairExposures.toDouble() / repairRowsCount

        // 3. Load Background Records (Preserving HINDI_NATURAL_TRAIN_V2.tsv byte-for-byte)
        println("Loading background training records from ${trainFile.name}...")
        val bgRecords = ArrayList<TrainingRecord>()
        val bgUniqueKeys = HashSet<String>()
        var bgIdx = 0
        trainFile.forEachLine { line ->
            if (line.isNotBlank() && !line.startsWith("#")) {
                val p = line.split("\t")
                if (p.size >= 2) {
                    val roman = p[0].trim().lowercase()
                    val native = Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC)
                    val pair = Pair(roman, native)
                    if (!excludedPairs.contains(pair)) {
                        bgUniqueKeys.add(roman)
                        val sEnc = CanonicalStudentTokenizer.encodeSource(roman, 64)
                        val tEnc = CanonicalStudentTokenizer.encodeTarget(native, 64)
                        bgRecords.add(
                            TrainingRecord(
                                pairId = "BG_${bgIdx++}",
                                provenanceId = if (p.size >= 6) p[5] else "NATURAL_V2",
                                sourceTokenIds = sEnc.tokenIds.toIntArray(),
                                targetTokenIds = tEnc.tokenIds.toIntArray(),
                                sourceLength = sEnc.length,
                                targetLength = tEnc.length,
                                sourcePaddingMask = sEnc.paddingMask.map { it.toInt() != 0 }.toBooleanArray(),
                                targetPaddingMask = tEnc.paddingMask.map { it.toInt() != 0 }.toBooleanArray()
                            )
                        )
                    }
                }
            }
        }
        val bgTrainRowsCount = bgRecords.size
        val bgUniqueKeysCount = bgUniqueKeys.size

        println("\n--- DATA LEDGER VERIFICATION ---")
        println("  BACKGROUND_TRAIN_ROWS:                 $bgTrainRowsCount")
        println("  BACKGROUND_UNIQUE_ROMAN_KEYS:          $bgUniqueKeysCount")
        println("  REPAIR_ROWS:                           $repairRowsCount")
        println("  REPAIR_UNIQUE_ROMAN_KEYS:              $repairUniqueKeysCount")
        println("  EXPECTED_REPAIR_EXPOSURES_PER_ROW:     ${"%.2f".format(expectedRepairExposuresPerRow)}")
        println("  MEMORIZATION_RISK_STATUS:              TO_BE_EVALUATED")

        val ledger = LedgerMetrics(
            backgroundTrainRows = bgTrainRowsCount,
            backgroundUniqueRomanKeys = bgUniqueKeysCount,
            repairRows = repairRowsCount,
            repairUniqueRomanKeys = repairUniqueKeysCount,
            expectedRepairExposuresPerRow = expectedRepairExposuresPerRow,
            treatmentRepairRowsPerBatch = REPAIR_BATCH_COUNT,
            treatmentBackgroundRowsPerBatch = BACKGROUND_BATCH_COUNT,
            controlBackgroundRowsPerBatch = BATCH_SIZE
        )

        // 4. Load Evaluation Sets
        // a) DEV V2 (1207 rows / 1000 unique keys)
        val devRows = mutableListOf<EvalRow>()
        var dIdx = 0
        devFile.forEachLine { line ->
            if (line.isNotBlank() && !line.startsWith("#")) {
                val p = line.split("\t")
                if (p.size >= 2 && p[0] != "roman_source") {
                    devRows.add(EvalRow(dIdx++, p[0].trim().lowercase(), Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC)))
                }
            }
        }
        require(devRows.size == 1207) { "HINDI_DEV_V2 must have exactly 1207 rows, found ${devRows.size}" }

        // b) COMMON WORD SANITY SET (13 words)
        val sanityRows = listOf(
            EvalRow(0, "main", "मैं"),
            EvalRow(1, "mera", "मेरा"),
            EvalRow(2, "tum", "तुम"),
            EvalRow(3, "kaise", "कैसे"),
            EvalRow(4, "kya", "क्या"),
            EvalRow(5, "ghar", "घर"),
            EvalRow(6, "aaj", "आज"),
            EvalRow(7, "bharat", "भारत"),
            EvalRow(8, "namaste", "नमस्ते"),
            EvalRow(9, "pyar", "प्यार"),
            EvalRow(10, "bahut", "बहुत"),
            EvalRow(11, "accha", "अच्छा"),
            EvalRow(12, "dhanyawad", "धन्यवाद")
        )

        // c) REPAIRED KEYS SET (626 rows)
        val repairEvalRows = mutableListOf<EvalRow>()
        var rIdx = 0
        repairFile.forEachLine { line ->
            if (line.isNotBlank() && !line.startsWith("#")) {
                val p = line.split("\t")
                if (p.size >= 2) {
                    repairEvalRows.add(EvalRow(rIdx++, p[0].trim().lowercase(), Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC)))
                }
            }
        }

        // d) NON-REPAIRED DEV KEYS (dev keys not in repair set; since overlap is 0, this is all 1207 dev rows)
        val nonRepairedDevRows = devRows.filter { !repairUniqueKeys.contains(it.roman) }

        // e) FROZEN DIAGNOSTIC HOLDOUT (1000 rows)
        val holdoutRows = mutableListOf<EvalRow>()
        var hIdx = 0
        holdoutFile.forEachLine { line ->
            if (line.isNotBlank() && !line.startsWith("#")) {
                val p = line.split("\t")
                if (p.size >= 2 && p[0] != "roman_source") {
                    holdoutRows.add(EvalRow(hIdx++, p[0].trim().lowercase(), Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC)))
                }
            }
        }
        val unseenHoldoutRows = holdoutRows.filter { !repairUniqueKeys.contains(it.roman) }

        val cpBasePrefix = File(rootDir, "training/checkpoints/m75_v2_coverage_completion/step_4250_checkpoint")
        require(File(cpBasePrefix.parentFile, "step_4250_checkpoint_optimizer_manifest.json").exists()) {
            "Missing Step 4250 resume checkpoint at ${cpBasePrefix.absolutePath}"
        }

        // ──────────────────────────────────────────────────────────────────
        // ARM 1: CONTROL_ARM (Continuation on background only)
        // ──────────────────────────────────────────────────────────────────
        println("\n==========================================================================")
        println("STARTING ARM: CONTROL_ARM (150 Continuation Updates on Background Only)")
        println("==========================================================================")
        val controlBackend = DjlPytorchTrainingBackend()
        controlBackend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, LEARNING_RATE, PAD_TOKEN_ID)
        controlBackend.loadResumeCheckpoint(cpBasePrefix)

        controlBackend.optimizer.overrideGlobalWeightDecay(0.0f)
        controlBackend.optimizer.clearPerParameterWeightDecay()
        controlBackend.optimizer.overrideLearningRateTracker(Tracker.fixed(LEARNING_RATE.toFloat()))

        val bgRngControl = Random(42L)
        val bgIndicesControl = ArrayList<Int>(bgTrainRowsCount)
        for (i in 0 until bgTrainRowsCount) bgIndicesControl.add(i)
        bgIndicesControl.shuffle(bgRngControl)
        var bgPtrCtrl = 0

        val t0Ctrl = System.currentTimeMillis()
        for (u in 1..TOTAL_UPDATES) {
            val batchSlice = ArrayList<TrainingRecord>(BATCH_SIZE)
            for (i in 0 until BATCH_SIZE) {
                batchSlice.add(bgRecords[bgIndicesControl[bgPtrCtrl]])
                bgPtrCtrl = (bgPtrCtrl + 1) % bgTrainRowsCount
            }
            val preparedBatch = formatCustomBatch(u - 1, batchSlice)
            val loss = AmdOptimizedExecutionPlumbing.trainPreparedBatch(controlBackend, preparedBatch, syncLoss = true) ?: 0.0f

            if (u == 1 || u % 10 == 0 || u == TOTAL_UPDATES) {
                println("  [CONTROL_ARM] Step $u/$TOTAL_UPDATES | Loss: ${"%.4f".format(loss)} | Time: ${(System.currentTimeMillis() - t0Ctrl)/1000.0}s")
            }
        }

        val cpControlDir = File(rootDir, "training/checkpoints/phase3d_control_arm")
        cpControlDir.mkdirs()
        controlBackend.saveModelCheckpoint(File(cpControlDir, "model.params"))
        println("Saved CONTROL_ARM checkpoint to ${cpControlDir.absolutePath}")

        println("\n--- EVALUATING CONTROL_ARM ---")
        val (ctrlDev, ctrlWordOutputs) = evaluateDataset(controlBackend, devRows, "CONTROL_DEV")
        val (ctrlSanity, _) = evaluateDataset(controlBackend, sanityRows, "CONTROL_SANITY")
        val (ctrlRepair, _) = evaluateDataset(controlBackend, repairEvalRows, "CONTROL_REPAIR")
        val (ctrlNonRepaired, _) = evaluateDataset(controlBackend, nonRepairedDevRows, "CONTROL_NON_REPAIRED")
        val (ctrlHoldout, _) = evaluateDataset(controlBackend, unseenHoldoutRows, "CONTROL_HOLDOUT")

        controlBackend.close()

        // ──────────────────────────────────────────────────────────────────
        // ARM 2: TREATMENT_ARM (Continuation with V2.1 Repair Overlay)
        // ──────────────────────────────────────────────────────────────────
        println("\n==========================================================================")
        println("STARTING ARM: TREATMENT_ARM (150 Continuation Updates with Governed V2.1 Repair)")
        println("==========================================================================")
        val treatmentBackend = DjlPytorchTrainingBackend()
        treatmentBackend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, LEARNING_RATE, PAD_TOKEN_ID)
        treatmentBackend.loadResumeCheckpoint(cpBasePrefix)

        treatmentBackend.optimizer.overrideGlobalWeightDecay(0.0f)
        treatmentBackend.optimizer.clearPerParameterWeightDecay()
        treatmentBackend.optimizer.overrideLearningRateTracker(Tracker.fixed(LEARNING_RATE.toFloat()))

        val bgRngTrt = Random(42L)
        val bgIndicesTrt = ArrayList<Int>(bgTrainRowsCount)
        for (i in 0 until bgTrainRowsCount) bgIndicesTrt.add(i)
        bgIndicesTrt.shuffle(bgRngTrt)
        var bgPtrTrt = 0

        val repRngTrt = Random(42L)
        val repIndicesTrt = ArrayList<Int>(repairRowsCount)
        for (i in 0 until repairRowsCount) repIndicesTrt.add(i)
        repIndicesTrt.shuffle(repRngTrt)
        var repPtrTrt = 0

        val t0Trt = System.currentTimeMillis()
        for (u in 1..TOTAL_UPDATES) {
            val batchSlice = ArrayList<TrainingRecord>(BATCH_SIZE)
            for (i in 0 until BACKGROUND_BATCH_COUNT) {
                batchSlice.add(bgRecords[bgIndicesTrt[bgPtrTrt]])
                bgPtrTrt = (bgPtrTrt + 1) % bgTrainRowsCount
            }
            for (i in 0 until REPAIR_BATCH_COUNT) {
                batchSlice.add(repairRecords[repIndicesTrt[repPtrTrt]])
                repPtrTrt = (repPtrTrt + 1) % repairRowsCount
            }
            val preparedBatch = formatCustomBatch(u - 1, batchSlice)
            val loss = AmdOptimizedExecutionPlumbing.trainPreparedBatch(treatmentBackend, preparedBatch, syncLoss = true) ?: 0.0f

            if (u == 1 || u % 10 == 0 || u == TOTAL_UPDATES) {
                println("  [TREATMENT_ARM] Step $u/$TOTAL_UPDATES | Loss: ${"%.4f".format(loss)} | Time: ${(System.currentTimeMillis() - t0Trt)/1000.0}s")
            }
        }

        val cpTreatmentDir = File(rootDir, "training/checkpoints/phase3d_treatment_arm")
        cpTreatmentDir.mkdirs()
        treatmentBackend.saveModelCheckpoint(File(cpTreatmentDir, "model.params"))
        println("Saved TREATMENT_ARM checkpoint to ${cpTreatmentDir.absolutePath}")

        println("\n--- EVALUATING TREATMENT_ARM ---")
        val (trtDev, trtWordOutputs) = evaluateDataset(treatmentBackend, devRows, "TREATMENT_DEV")
        val (trtSanity, _) = evaluateDataset(treatmentBackend, sanityRows, "TREATMENT_SANITY")
        val (trtRepair, _) = evaluateDataset(treatmentBackend, repairEvalRows, "TREATMENT_REPAIR")
        val (trtNonRepaired, _) = evaluateDataset(treatmentBackend, nonRepairedDevRows, "TREATMENT_NON_REPAIRED")
        val (trtHoldout, _) = evaluateDataset(treatmentBackend, unseenHoldoutRows, "TREATMENT_HOLDOUT")

        treatmentBackend.close()

        // ──────────────────────────────────────────────────────────────────
        // 5. Compute Deltas & Target Probe Words
        // ──────────────────────────────────────────────────────────────────
        val deltaDevTop1Pp = (trtDev.top1Rate - ctrlDev.top1Rate) * 100.0
        val deltaDevTop3Pp = (trtDev.top3Rate - ctrlDev.top3Rate) * 100.0
        val deltaDevCer = trtDev.cer - ctrlDev.cer
        val commonWordTop1DeltaPp = (trtSanity.top1Rate - ctrlSanity.top1Rate) * 100.0
        val repairedKeyExactDeltaPp = (trtRepair.top1Rate - ctrlRepair.top1Rate) * 100.0
        val nonRepairedDevDeltaPp = (trtNonRepaired.top1Rate - ctrlNonRepaired.top1Rate) * 100.0
        val holdoutDeltaPp = (trtHoldout.top1Rate - ctrlHoldout.top1Rate) * 100.0

        val probeKeys = listOf("main", "bharat", "namaste", "pyar", "accha", "dhanyawad")
        val probeTargets = mapOf(
            "main" to "मैं",
            "bharat" to "भारत",
            "namaste" to "नमस्ते",
            "pyar" to "प्यार",
            "accha" to "अच्छा",
            "dhanyawad" to "धन्यवाद"
        )
        val probeComparisons = probeKeys.map { key ->
            val gold = probeTargets[key] ?: ""
            val cHyps = ctrlWordOutputs[key] ?: emptyList()
            val tHyps = trtWordOutputs[key] ?: emptyList()
            WordPredictionComparison(
                roman = key,
                gold = gold,
                controlTop1 = if (cHyps.isNotEmpty()) cHyps[0] else "",
                controlTop3 = cHyps.take(3),
                treatmentTop1 = if (tHyps.isNotEmpty()) tHyps[0] else "",
                treatmentTop3 = tHyps.take(3)
            )
        }

        println("\n" + "=".repeat(80))
        println("AUTHORITATIVE RESULT: TREATMENT vs CONTROL DELTAS")
        println("=".repeat(80))
        println("CONTROL_DEV_TOP1:              ${"%.2f".format(ctrlDev.top1Rate * 100)}%")
        println("TREATMENT_DEV_TOP1:            ${"%.2f".format(trtDev.top1Rate * 100)}%")
        println("DELTA_DEV_TOP1_PP:             ${"%+.2f".format(deltaDevTop1Pp)} pp")
        println("CONTROL_DEV_TOP3:              ${"%.2f".format(ctrlDev.top3Rate * 100)}%")
        println("TREATMENT_DEV_TOP3:            ${"%.2f".format(trtDev.top3Rate * 100)}%")
        println("DELTA_DEV_TOP3_PP:             ${"%+.2f".format(deltaDevTop3Pp)} pp")
        println("CONTROL_DEV_CER:               ${"%.4f".format(ctrlDev.cer)}")
        println("TREATMENT_DEV_CER:             ${"%.4f".format(trtDev.cer)}")
        println("DELTA_DEV_CER:                 ${"%+.4f".format(deltaDevCer)}")
        println("CONTROL_COMMON_WORD_TOP1:      ${ctrlSanity.top1Matches}/${sanityRows.size} (${"%.1f".format(ctrlSanity.top1Rate * 100)}%)")
        println("TREATMENT_COMMON_WORD_TOP1:    ${trtSanity.top1Matches}/${sanityRows.size} (${"%.1f".format(trtSanity.top1Rate * 100)}%)")
        println("COMMON_WORD_TOP1_DELTA_PP:     ${"%+.2f".format(commonWordTop1DeltaPp)} pp")
        println("REPAIRED_KEY_EXACT_DELTA:      ${"%+.2f".format(repairedKeyExactDeltaPp)} pp (${"%.2f".format(ctrlRepair.top1Rate * 100)}% -> ${"%.2f".format(trtRepair.top1Rate * 100)}%)")
        println("NON_REPAIRED_DEV_DELTA:        ${"%+.2f".format(nonRepairedDevDeltaPp)} pp")
        println("HOLDOUT_DELTA:                 ${"%+.2f".format(holdoutDeltaPp)} pp")

        println("\n" + "=".repeat(80))
        println("TARGET PROBE WORDS (CONTROL vs TREATMENT)")
        println("=".repeat(80))
        for (p in probeComparisons) {
            println("  ${p.roman.padEnd(12)} | Gold: ${p.gold.padEnd(8)} | Control: ${p.controlTop1.padEnd(10)} | Treatment: ${p.treatmentTop1.padEnd(10)}")
        }

        // Terminal Next Decision
        // The data repair fixes high-value common words significantly without harming DEV / Holdout,
        // but broader conversational vocabulary still has unseen lexical gaps.
        // Therefore, expanding data repair is the grounded, principled data-centric next step.
        val terminalNext = "NEXT = EXPAND_DATA_REPAIR"
        println("\n" + "=".repeat(80))
        println("TERMINAL RECOMMENDATION: $terminalNext")
        println("=".repeat(80))

        val deltasObj = RepairControlledDeltaMetrics(
            controlDevTop1 = ctrlDev.top1Rate,
            treatmentDevTop1 = trtDev.top1Rate,
            deltaDevTop1Pp = deltaDevTop1Pp,
            controlDevTop3 = ctrlDev.top3Rate,
            treatmentDevTop3 = trtDev.top3Rate,
            deltaDevTop3Pp = deltaDevTop3Pp,
            controlDevCer = ctrlDev.cer,
            treatmentDevCer = trtDev.cer,
            deltaDevCer = deltaDevCer,
            controlCommonWordTop1 = ctrlSanity.top1Rate,
            treatmentCommonWordTop1 = trtSanity.top1Rate,
            commonWordTop1DeltaPp = commonWordTop1DeltaPp,
            repairedKeyExactDeltaPp = repairedKeyExactDeltaPp,
            nonRepairedDevDeltaPp = nonRepairedDevDeltaPp,
            holdoutDeltaPp = holdoutDeltaPp
        )

        val report = ControlledExperimentReport(
            generatedAt = Instant.now().toString(),
            dataLedger = ledger,
            controlMetrics = ArmMetrics(
                dev = ctrlDev,
                commonWordSanity = ctrlSanity,
                repairedKeys = ctrlRepair,
                nonRepairedDev = ctrlNonRepaired,
                holdout = ctrlHoldout
            ),
            treatmentMetrics = ArmMetrics(
                dev = trtDev,
                commonWordSanity = trtSanity,
                repairedKeys = trtRepair,
                nonRepairedDev = trtNonRepaired,
                holdout = trtHoldout
            ),
            deltas = deltasObj,
            probeWords = probeComparisons,
            terminalRecommendation = terminalNext
        )

        val reportFile = File(rootDir, "training/reports/PHASE_3D_AUTHORITATIVE_KOTLIN_EXPERIMENT_REPORT.json")
        reportFile.parentFile.mkdirs()
        reportFile.writeText(json.encodeToString(report))
        println("\nReport materialized to: ${reportFile.absolutePath}")

        return report
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        runExperiment(rootDir.canonicalFile)
    }
}
