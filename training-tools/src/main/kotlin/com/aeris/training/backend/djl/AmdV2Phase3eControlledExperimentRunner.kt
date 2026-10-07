package com.aeris.training.backend.djl

import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import ai.djl.training.tracker.Tracker
import com.aeris.tools.storage.CanonicalStudentTokenizer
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
data class Phase3eArmEvaluationSummary(
    val totalRows: Int,
    val uniqueKeys: Int,
    val top1Matches: Int,
    val top1Rate: Double,
    val top3Matches: Int,
    val top3Rate: Double,
    val cer: Double
)

@Serializable
data class Phase3eWordPredictionComparison(
    val roman: String,
    val gold: String,
    val controlTop1: String,
    val controlTop3: List<String>,
    val treatmentTop1: String,
    val treatmentTop3: List<String>
)

@Serializable
data class PatternFamilyTransferEvaluation(
    val patternHypothesis: String,
    val trainedKeyCount: Int,
    val controlTrainedAccuracy: Double,
    val treatmentTrainedAccuracy: Double,
    val trainedPatternDeltaPp: Double,
    val trueHeldOutSampleCount: Int,
    val controlTrueHeldOutAccuracy: Double,
    val treatmentTrueHeldOutAccuracy: Double,
    val trueHeldOutTransferDeltaPp: Double,
    val transferEvidence: String, // "SUFFICIENT_SAMPLE" or "INSUFFICIENT_SAMPLE"
    val baseSeenHeldOutCount: Int,
    val controlBaseSeenAccuracy: Double,
    val treatmentBaseSeenAccuracy: Double,
    val baseSeenDiagnosticDeltaPp: Double
)

@Serializable
data class Phase3eArmMetrics(
    val dev: Phase3eArmEvaluationSummary,
    val commonWordSanity: Phase3eArmEvaluationSummary,
    val repairedKeys: Phase3eArmEvaluationSummary,
    val nonRepairedDev: Phase3eArmEvaluationSummary,
    val holdout: Phase3eArmEvaluationSummary,
    val trainedPatternKeysMaster: Phase3eArmEvaluationSummary,
    val trueHeldOutTransferMaster: Phase3eArmEvaluationSummary,
    val baseSeenHeldOutDiagnosticMaster: Phase3eArmEvaluationSummary
)

@Serializable
data class Phase3eDeltaMetrics(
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
    val holdoutDeltaPp: Double,
    val trainedPatternKeysDeltaPp: Double,
    val trueHeldOutTransferDeltaPp: Double,
    val baseSeenHeldOutDiagnosticDeltaPp: Double
)

@Serializable
data class Phase3dHistoricalReference(
    val phase: String = "PHASE_3D_TREATMENT",
    val updates: Int = 150,
    val phase3dRepairRows: Int = 626,
    val phase3dRepairUniqueRomanKeys: Int = 609,
    val phase3dKeyCountReconciliation: String = "Confirmed 626 rows across 609 unique Roman keys from frozen Phase 3D artifact (17 homographic keys). 563 was an intermediate draft metric for non-overlapping keys.",
    val meanRepairExposuresPerRow: Double = 7.43,
    val devTop1Rate: Double = 0.2154,
    val devTop3Rate: Double = 0.3612,
    val devCer: Double = 0.3551,
    val repairedKeysTop1Rate: Double = 0.3514,
    val repairedKeysTop3Rate: Double = 0.5639,
    val holdoutTop1Rate: Double = 0.1980,
    val holdoutTop3Rate: Double = 0.3270,
    val commonWordSanityScore: String = "4/13"
)

@Serializable
data class RealizedSamplingMetrics(
    val totalUpdates: Int,
    val repairBatchFraction: String,
    val targetMeanExposuresPerRow: Double,
    val realizedMeanRowExposures: Double,
    val minRepairRowExposures: Int,
    val medianRepairRowExposures: Int,
    val p95RepairRowExposures: Int,
    val maxRepairRowExposures: Int,
    val zeroExposureRepairRows: Int,
    val meanRepairKeyExposures: Double
)

@Serializable
data class Phase3eLedgerMetrics(
    val backgroundTrainRows: Int,
    val backgroundUniqueRomanKeys: Int,
    val repairRows: Int,
    val repairUniqueRomanKeys: Int,
    val totalUpdates: Int,
    val totalRepairExposures: Int,
    val meanRepairExposuresPerRow: Double,
    val controlTotalBackgroundExposures: Int,
    val treatmentTotalBackgroundExposures: Int,
    val treatmentRepairRowsPerBatch: Int,
    val treatmentBackgroundRowsPerBatch: Int,
    val controlBackgroundRowsPerBatch: Int,
    val realizedSampling: RealizedSamplingMetrics
)

@Serializable
data class Phase3eDecisionGates(
    val devTop1RegressionFloor: Double = -0.50,
    val devCerRegressionCeiling: Double = 0.010,
    val holdoutTop1RegressionFloor: Double = -0.50,
    val devTop1DeltaPp: Double,
    val devCerDelta: Double,
    val holdoutTop1DeltaPp: Double,
    val devTop1Passed: Boolean,
    val devCerPassed: Boolean,
    val holdoutTop1Passed: Boolean,
    val strictMinus020PpDevTargetMet: Boolean,
    val strictMinus020PpHoldoutTargetMet: Boolean,
    val allDecisionGatesPassed: Boolean
)

@Serializable
data class Phase3eControlledExperimentReport(
    val reportName: String = "PHASE_3E_AUTHORITATIVE_KOTLIN_EXPERIMENT_REPORT",
    val generatedAt: String,
    val modelTrainingAuthority: String = "KOTLIN_JVM_GRADLE",
    val pythonTrainingRole: String = "NON_AUTHORITATIVE_DIAGNOSTIC_ONLY",
    val holdoutRole: String = "FROZEN_DIAGNOSTIC_HOLDOUT",
    val controlBatch: String = "256_BACKGROUND",
    val treatmentBatch: String = "225_BACKGROUND_PLUS_31_REPAIR",
    val treatmentVsControlEffect: String = "REPAIR_SUBSTITUTION_POLICY_EFFECT",
    val learningRate: Double = 1.5e-4,
    val totalUpdates: Int = 327,
    val batchSize: Int = 256,
    val optimizerPolicy: String = "B1_CONSTANT_LR_WD0",
    val gradientClamp: String = "[-1.0, 1.0]",
    val precision: String = "FP32",
    val inferencePolicy: String = "BEAM_3 + ALPHA_0_5 + MAX_STEPS_16 + BOS_VIRAMA_MASK",
    val dataLedger: Phase3eLedgerMetrics,
    val historicalPhase3dReference: Phase3dHistoricalReference = Phase3dHistoricalReference(),
    val decisionGates: Phase3eDecisionGates,
    val controlMetrics: Phase3eArmMetrics,
    val treatmentMetrics: Phase3eArmMetrics,
    val deltas: Phase3eDeltaMetrics,
    val patternFamilyEvaluations: List<PatternFamilyTransferEvaluation>,
    val probeWords: List<Phase3eWordPredictionComparison>,
    val terminalRecommendation: String
)

object AmdV2Phase3eControlledExperimentRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val BATCH_SIZE = 256
    private const val TOTAL_UPDATES = 327 // Frozen formula: ceil(1362 * 7.43 / 31)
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
        val target: String,
        val category: String = "",
        val exposureClass: String = ""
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

    fun computeSummaryFromPredictions(
        evalRows: List<EvalRow>,
        keyPredictions: Map<String, List<BeamResult>>
    ): Pair<Phase3eArmEvaluationSummary, Map<String, List<String>>> {
        val uniqueKeys = evalRows.map { it.roman }.distinct()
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
        val top1Rate = if (total > 0) top1Matches.toDouble() / total else 0.0
        val top3Rate = if (total > 0) top3Matches.toDouble() / total else 0.0
        val cer = if (totalGoldCPs > 0) totalDist.toDouble() / totalGoldCPs else 0.0

        val summary = Phase3eArmEvaluationSummary(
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

    fun evaluateDataset(
        backend: DjlPytorchTrainingBackend,
        evalRows: List<EvalRow>,
        datasetName: String,
        cachedPredictions: MutableMap<String, List<BeamResult>>? = null
    ): Pair<Phase3eArmEvaluationSummary, Map<String, List<String>>> {
        val t0 = System.currentTimeMillis()
        val uniqueKeys = evalRows.map { it.roman }.distinct()
        val keyPredictions = cachedPredictions ?: mutableMapOf()

        val keysToDecode = uniqueKeys.filter { !keyPredictions.containsKey(it) }
        if (keysToDecode.isNotEmpty()) {
            println("  [$datasetName] Decoding ${keysToDecode.size} unique keys across ${evalRows.size} total rows...")
            val manager = backend.rootManager.newSubManager()
            try {
                var count = 0
                for (roman in keysToDecode) {
                    val beamResult = decodeBeamCanonical(backend, roman, manager)
                    keyPredictions[roman] = beamResult
                    count++
                    if (count % 250 == 0 || count == keysToDecode.size) {
                        println("    Decoded $count / ${keysToDecode.size} keys (${System.currentTimeMillis() - t0}ms)")
                    }
                }
            } finally {
                manager.close()
            }
        }

        return computeSummaryFromPredictions(evalRows, keyPredictions)
    }

    fun runExperiment(rootDir: File): Phase3eControlledExperimentReport {
        val tStart = System.currentTimeMillis()
        AmdNativeRuntime.ensureLoaded()

        println("==========================================================================")
        println("AERIS HINDI PHASE 3E AUTHORITATIVE KOTLIN/JVM CONTROLLED EXPERIMENT")
        println("MODEL_TRAINING_AUTHORITY:        KOTLIN_JVM_GRADLE")
        println("PYTHON_TRAINING_ROLE:            NON_AUTHORITATIVE_DIAGNOSTIC_ONLY")
        println("HOLDOUT_ROLE:                    FROZEN_DIAGNOSTIC_HOLDOUT")
        println("CONTROL_BATCH:                   256_BACKGROUND")
        println("TREATMENT_BATCH:                 225_BACKGROUND_PLUS_31_REPAIR")
        println("TREATMENT_VS_CONTROL_EFFECT:     REPAIR_SUBSTITUTION_POLICY_EFFECT")
        println("TOTAL_UPDATES:                   $TOTAL_UPDATES (Frozen exposure equivalence)")
        println("==========================================================================")

        val v2Dir = File(rootDir, "language-packs/hindi/transliteration/v2")
        val trainFile = File(v2Dir, "HINDI_NATURAL_TRAIN_V2.tsv")
        val exclFile = File(v2Dir, "HINDI_COMMON_WORD_EXCLUSION_V2.tsv")
        val repairFile = File(v2Dir, "HINDI_COMMON_WORD_REPAIR_V2.tsv")
        val devFile = File(v2Dir, "HINDI_DEV_V2.tsv")
        val holdoutFile = File(v2Dir, "HINDI_HOLDOUT_V2.tsv")
        val diagDir = File(v2Dir, "diagnostics")

        require(trainFile.exists()) { "Missing base train file: ${trainFile.absolutePath}" }
        require(exclFile.exists()) { "Missing exclusions file: ${exclFile.absolutePath}" }
        require(repairFile.exists()) { "Missing repair file: ${repairFile.absolutePath}" }
        require(devFile.exists()) { "Missing dev file: ${devFile.absolutePath}" }
        require(holdoutFile.exists()) { "Missing holdout file: ${holdoutFile.absolutePath}" }

        // 1. Load Exclusions (symmetric for both arms)
        val excludedPairs = HashSet<Pair<String, String>>()
        exclFile.forEachLine { line ->
            if (line.isNotBlank() && !line.startsWith("#")) {
                val p = line.split("\t")
                if (p.size >= 2) {
                    excludedPairs.add(Pair(p[0].trim().lowercase(), Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC)))
                }
            }
        }
        println("Loaded ${excludedPairs.size} symmetric exclusions from ${exclFile.name}.")

        // 2. Load Repair V2 Records
        val repairRecords = ArrayList<TrainingRecord>()
        val repairUniqueKeys = HashSet<String>()
        val repairKeyByIndex = ArrayList<String>()
        var rIdx = 0
        repairFile.forEachLine { line ->
            if (line.isNotBlank() && !line.startsWith("#")) {
                val p = line.split("\t")
                if (p.size >= 2) {
                    val roman = p[0].trim().lowercase()
                    val native = Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC)
                    repairUniqueKeys.add(roman)
                    repairKeyByIndex.add(roman)
                    val sEnc = CanonicalStudentTokenizer.encodeSource(roman, 64)
                    val tEnc = CanonicalStudentTokenizer.encodeTarget(native, 64)
                    repairRecords.add(
                        TrainingRecord(
                            pairId = "REP_${rIdx++}",
                            provenanceId = if (p.size >= 4) p[3] else "AERIS_REPAIR_V2",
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
        val meanRepairExposuresPerRow = totalRepairExposures.toDouble() / repairRowsCount
        val controlTotalBgExposures = TOTAL_UPDATES * BATCH_SIZE
        val treatmentTotalBgExposures = TOTAL_UPDATES * BACKGROUND_BATCH_COUNT

        // 3. Load Background Records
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

        // 4. Load Evaluation Suites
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

        // c) REPAIRED KEYS SET (all repair rows)
        val repairEvalRows = mutableListOf<EvalRow>()
        var reIdx = 0
        repairFile.forEachLine { line ->
            if (line.isNotBlank() && !line.startsWith("#")) {
                val p = line.split("\t")
                if (p.size >= 2) {
                    repairEvalRows.add(EvalRow(reIdx++, p[0].trim().lowercase(), Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC)))
                }
            }
        }

        // d) NON-REPAIRED DEV KEYS
        val nonRepairedDevRows = devRows.filter { !repairUniqueKeys.contains(it.roman) }

        // e) FROZEN DIAGNOSTIC HOLDOUT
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

        // f) DISJOINT PATTERN DIAGNOSTICS WITH EXPOSURE ANNOTATION
        val patternHypotheses = listOf(
            "A_VS_AA_AMBIGUITY",
            "CONJUNCT_CCH_GEMINATE",
            "CONJUNCT_NY_NASAL",
            "CONJUNCT_ST_SHT",
            "GLIDE_SEMI_VOWEL_PY",
            "NASALIZATION_AIN_DIPHTHONG"
        )

        val masterTrainFile = File(diagDir, "PATTERN_TRAIN_EXAMPLES.tsv")
        val masterHeldoutFile = File(diagDir, "PATTERN_HELD_OUT_DIAGNOSTIC.tsv")

        val masterTrainRows = mutableListOf<EvalRow>()
        var mtrIdx = 0
        masterTrainFile.forEachLine { line ->
            if (line.isNotBlank() && !line.startsWith("#")) {
                val p = line.split("\t")
                if (p.size >= 3 && p[0] != "roman_form") {
                    masterTrainRows.add(EvalRow(mtrIdx++, p[0].trim().lowercase(), Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC), p[2].trim()))
                }
            }
        }

        val masterHeldoutRows = mutableListOf<EvalRow>()
        var mhoIdx = 0
        masterHeldoutFile.forEachLine { line ->
            if (line.isNotBlank() && !line.startsWith("#")) {
                val p = line.split("\t")
                if (p.size >= 3 && p[0] != "roman_form") {
                    val expClass = if (p.size >= 4) p[3].trim() else "BASE_UNSEEN_TRANSFER_KEY"
                    masterHeldoutRows.add(EvalRow(mhoIdx++, p[0].trim().lowercase(), Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC), p[2].trim(), expClass))
                }
            }
        }

        val masterTrueHeldoutRows = masterHeldoutRows.filter { it.exposureClass == "BASE_UNSEEN_TRANSFER_KEY" }
        val masterBaseSeenHeldoutRows = masterHeldoutRows.filter { it.exposureClass == "REPAIR_HELD_OUT_BUT_BASE_SEEN_KEY" }

        println("Loaded ${masterTrainRows.size} pattern train rows.")
        println("Loaded ${masterHeldoutRows.size} held-out diagnostic rows (${masterTrueHeldoutRows.size} TRUE_UNSEEN, ${masterBaseSeenHeldoutRows.size} BASE_SEEN).")

        val cpBasePrefix = File(rootDir, "training/checkpoints/m75_v2_coverage_completion/step_4250_checkpoint")
        require(File(cpBasePrefix.parentFile, "step_4250_checkpoint_optimizer_manifest.json").exists()) {
            "Missing Step 4250 resume checkpoint at ${cpBasePrefix.absolutePath}"
        }

        // ──────────────────────────────────────────────────────────────────
        // ARM 1: CONTROL_ARM (Continuation on background only)
        // ──────────────────────────────────────────────────────────────────
        println("\n==========================================================================")
        println("STARTING ARM: CONTROL_ARM ($TOTAL_UPDATES Continuation Updates on Background Only)")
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

            if (u == 1 || u % 50 == 0 || u == TOTAL_UPDATES) {
                println("  [CONTROL_ARM] Step $u/$TOTAL_UPDATES | Loss: ${"%.4f".format(loss)} | Time: ${(System.currentTimeMillis() - t0Ctrl)/1000.0}s")
            }
        }

        val controlCheckpointDir = File(rootDir, "training/checkpoints/phase3e_control_arm")
        controlCheckpointDir.mkdirs()
        controlBackend.saveModelCheckpoint(File(controlCheckpointDir, "model.params"))
        println("Saved CONTROL_ARM checkpoint to ${controlCheckpointDir.absolutePath}")

        println("\n--- EVALUATING CONTROL ARM ---")
        val controlCachedPredictions = mutableMapOf<String, List<BeamResult>>()
        val (controlDevMetrics, _) = evaluateDataset(controlBackend, devRows, "CONTROL_DEV", controlCachedPredictions)
        val (controlSanityMetrics, controlSanityOutputs) = evaluateDataset(controlBackend, sanityRows, "CONTROL_SANITY", controlCachedPredictions)
        val (controlRepairMetrics, _) = evaluateDataset(controlBackend, repairEvalRows, "CONTROL_REPAIRED_KEYS", controlCachedPredictions)
        val (controlNonRepairedDevMetrics, _) = evaluateDataset(controlBackend, nonRepairedDevRows, "CONTROL_NON_REPAIRED_DEV", controlCachedPredictions)
        val (controlHoldoutMetrics, _) = evaluateDataset(controlBackend, holdoutRows, "CONTROL_HOLDOUT", controlCachedPredictions)

        val (controlMasterTrainMetrics, _) = evaluateDataset(controlBackend, masterTrainRows, "CONTROL_PATTERN_TRAIN_MASTER", controlCachedPredictions)
        val (controlMasterTrueHeldoutMetrics, _) = evaluateDataset(controlBackend, masterTrueHeldoutRows, "CONTROL_TRUE_HELDOUT_MASTER", controlCachedPredictions)
        val (controlMasterBaseSeenMetrics, _) = evaluateDataset(controlBackend, masterBaseSeenHeldoutRows, "CONTROL_BASE_SEEN_MASTER", controlCachedPredictions)

        controlBackend.close()

        // ──────────────────────────────────────────────────────────────────
        // ARM 2: TREATMENT_ARM (31 Repair Rows + 225 Background Rows)
        // ──────────────────────────────────────────────────────────────────
        println("\n==========================================================================")
        println("STARTING ARM: TREATMENT_ARM ($TOTAL_UPDATES Updates: 31 Repair + 225 Background)")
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

        // Realized sampling verification counters
        val repRowExposureCounts = IntArray(repairRowsCount)
        val repKeyExposureCounts = mutableMapOf<String, Int>()
        for (k in repairUniqueKeys) repKeyExposureCounts[k] = 0

        val t0Trt = System.currentTimeMillis()
        for (u in 1..TOTAL_UPDATES) {
            val batchSlice = ArrayList<TrainingRecord>(BATCH_SIZE)
            for (i in 0 until BACKGROUND_BATCH_COUNT) {
                batchSlice.add(bgRecords[bgIndicesTrt[bgPtrTrt]])
                bgPtrTrt = (bgPtrTrt + 1) % bgTrainRowsCount
            }
            for (i in 0 until REPAIR_BATCH_COUNT) {
                val chosenIdx = repIndicesTrt[repPtrTrt]
                val record = repairRecords[chosenIdx]
                batchSlice.add(record)
                repRowExposureCounts[chosenIdx]++
                val rmKey = repairKeyByIndex[chosenIdx]
                repKeyExposureCounts[rmKey] = (repKeyExposureCounts[rmKey] ?: 0) + 1
                repPtrTrt = (repPtrTrt + 1) % repairRowsCount
            }
            val preparedBatch = formatCustomBatch(u - 1, batchSlice)
            val loss = AmdOptimizedExecutionPlumbing.trainPreparedBatch(treatmentBackend, preparedBatch, syncLoss = true) ?: 0.0f

            if (u == 1 || u % 50 == 0 || u == TOTAL_UPDATES) {
                println("  [TREATMENT_ARM] Step $u/$TOTAL_UPDATES | Loss: ${"%.4f".format(loss)} | Time: ${(System.currentTimeMillis() - t0Trt)/1000.0}s")
            }
        }

        val treatmentCheckpointDir = File(rootDir, "training/checkpoints/phase3e_treatment_arm")
        treatmentCheckpointDir.mkdirs()
        treatmentBackend.saveModelCheckpoint(File(treatmentCheckpointDir, "model.params"))
        println("Saved TREATMENT_ARM checkpoint to ${treatmentCheckpointDir.absolutePath}")

        // Compute realized sampling metrics
        val sortedRowCounts = repRowExposureCounts.sorted()
        val minRowExp = sortedRowCounts.first()
        val maxRowExp = sortedRowCounts.last()
        val medianRowExp = sortedRowCounts[repairRowsCount / 2]
        val p95RowExp = sortedRowCounts[(repairRowsCount * 0.95).toInt()]
        val zeroRowExp = repRowExposureCounts.count { it == 0 }
        val meanRowExp = repRowExposureCounts.average()
        val meanKeyExp = repKeyExposureCounts.values.average()

        val realizedSampling = RealizedSamplingMetrics(
            totalUpdates = TOTAL_UPDATES,
            repairBatchFraction = "31/256",
            targetMeanExposuresPerRow = 7.43,
            realizedMeanRowExposures = meanRowExp,
            minRepairRowExposures = minRowExp,
            medianRepairRowExposures = medianRowExp,
            p95RepairRowExposures = p95RowExp,
            maxRepairRowExposures = maxRowExp,
            zeroExposureRepairRows = zeroRowExp,
            meanRepairKeyExposures = meanKeyExp
        )

        println("\n--- REALIZED REPAIR SAMPLING VERIFICATION ---")
        println("  TARGET_MEAN_EXPOSURES_PER_ROW:   7.43")
        println("  REALIZED_MEAN_ROW_EXPOSURES:     ${"%.4f".format(meanRowExp)}")
        println("  MIN_REPAIR_ROW_EXPOSURES:        $minRowExp")
        println("  MEDIAN_REPAIR_ROW_EXPOSURES:     $medianRowExp")
        println("  P95_REPAIR_ROW_EXPOSURES:        $p95RowExp")
        println("  MAX_REPAIR_ROW_EXPOSURES:        $maxRowExp")
        println("  ZERO_EXPOSURE_REPAIR_ROWS:       $zeroRowExp")
        println("  MEAN_REPAIR_KEY_EXPOSURES:       ${"%.4f".format(meanKeyExp)}")

        val ledger = Phase3eLedgerMetrics(
            backgroundTrainRows = bgTrainRowsCount,
            backgroundUniqueRomanKeys = bgUniqueKeysCount,
            repairRows = repairRowsCount,
            repairUniqueRomanKeys = repairUniqueKeysCount,
            totalUpdates = TOTAL_UPDATES,
            totalRepairExposures = totalRepairExposures,
            meanRepairExposuresPerRow = meanRepairExposuresPerRow,
            controlTotalBackgroundExposures = controlTotalBgExposures,
            treatmentTotalBackgroundExposures = treatmentTotalBgExposures,
            treatmentRepairRowsPerBatch = REPAIR_BATCH_COUNT,
            treatmentBackgroundRowsPerBatch = BACKGROUND_BATCH_COUNT,
            controlBackgroundRowsPerBatch = BATCH_SIZE,
            realizedSampling = realizedSampling
        )

        println("\n--- EVALUATING TREATMENT ARM ---")
        val treatmentCachedPredictions = mutableMapOf<String, List<BeamResult>>()
        val (treatmentDevMetrics, _) = evaluateDataset(treatmentBackend, devRows, "TREATMENT_DEV", treatmentCachedPredictions)
        val (treatmentSanityMetrics, treatmentSanityOutputs) = evaluateDataset(treatmentBackend, sanityRows, "TREATMENT_SANITY", treatmentCachedPredictions)
        val (treatmentRepairMetrics, _) = evaluateDataset(treatmentBackend, repairEvalRows, "TREATMENT_REPAIRED_KEYS", treatmentCachedPredictions)
        val (treatmentNonRepairedDevMetrics, _) = evaluateDataset(treatmentBackend, nonRepairedDevRows, "TREATMENT_NON_REPAIRED_DEV", treatmentCachedPredictions)
        val (treatmentHoldoutMetrics, _) = evaluateDataset(treatmentBackend, holdoutRows, "TREATMENT_HOLDOUT", treatmentCachedPredictions)

        val (treatmentMasterTrainMetrics, _) = evaluateDataset(treatmentBackend, masterTrainRows, "TREATMENT_PATTERN_TRAIN_MASTER", treatmentCachedPredictions)
        val (treatmentMasterTrueHeldoutMetrics, _) = evaluateDataset(treatmentBackend, masterTrueHeldoutRows, "TREATMENT_TRUE_HELDOUT_MASTER", treatmentCachedPredictions)
        val (treatmentMasterBaseSeenMetrics, _) = evaluateDataset(treatmentBackend, masterBaseSeenHeldoutRows, "TREATMENT_BASE_SEEN_MASTER", treatmentCachedPredictions)

        // Per-family evaluations
        val patternFamilyEvals = mutableListOf<PatternFamilyTransferEvaluation>()
        for (fam in patternHypotheses) {
            val famTrainRows = masterTrainRows.filter { it.category == fam }
            val famTrueHeldoutRows = masterTrueHeldoutRows.filter { it.category == fam }
            val famBaseSeenRows = masterBaseSeenHeldoutRows.filter { it.category == fam }

            val (ctrlTrain, _) = computeSummaryFromPredictions(famTrainRows, controlCachedPredictions)
            val (trtTrain, _) = computeSummaryFromPredictions(famTrainRows, treatmentCachedPredictions)
            val trainedDeltaPp = (trtTrain.top1Rate - ctrlTrain.top1Rate) * 100.0

            val (ctrlTrueHeldout, _) = computeSummaryFromPredictions(famTrueHeldoutRows, controlCachedPredictions)
            val (trtTrueHeldout, _) = computeSummaryFromPredictions(famTrueHeldoutRows, treatmentCachedPredictions)
            val trueHeldoutDeltaPp = (trtTrueHeldout.top1Rate - ctrlTrueHeldout.top1Rate) * 100.0

            val (ctrlBaseSeen, _) = computeSummaryFromPredictions(famBaseSeenRows, controlCachedPredictions)
            val (trtBaseSeen, _) = computeSummaryFromPredictions(famBaseSeenRows, treatmentCachedPredictions)
            val baseSeenDeltaPp = (trtBaseSeen.top1Rate - ctrlBaseSeen.top1Rate) * 100.0

            val evidenceStatus = if (famTrueHeldoutRows.size >= 5) "SUFFICIENT_SAMPLE" else "INSUFFICIENT_SAMPLE"

            patternFamilyEvals.add(
                PatternFamilyTransferEvaluation(
                    patternHypothesis = fam,
                    trainedKeyCount = famTrainRows.size,
                    controlTrainedAccuracy = ctrlTrain.top1Rate,
                    treatmentTrainedAccuracy = trtTrain.top1Rate,
                    trainedPatternDeltaPp = trainedDeltaPp,
                    trueHeldOutSampleCount = famTrueHeldoutRows.size,
                    controlTrueHeldOutAccuracy = ctrlTrueHeldout.top1Rate,
                    treatmentTrueHeldOutAccuracy = trtTrueHeldout.top1Rate,
                    trueHeldOutTransferDeltaPp = trueHeldoutDeltaPp,
                    transferEvidence = evidenceStatus,
                    baseSeenHeldOutCount = famBaseSeenRows.size,
                    controlBaseSeenAccuracy = ctrlBaseSeen.top1Rate,
                    treatmentBaseSeenAccuracy = trtBaseSeen.top1Rate,
                    baseSeenDiagnosticDeltaPp = baseSeenDeltaPp
                )
            )
        }

        treatmentBackend.close()

        // ──────────────────────────────────────────────────────────────────
        // COMPOSE COMPARISONS AND DELTAS
        // ──────────────────────────────────────────────────────────────────
        val deltaDevTop1Pp = (treatmentDevMetrics.top1Rate - controlDevMetrics.top1Rate) * 100.0
        val deltaDevTop3Pp = (treatmentDevMetrics.top3Rate - controlDevMetrics.top3Rate) * 100.0
        val deltaDevCer = treatmentDevMetrics.cer - controlDevMetrics.cer
        val deltaSanityTop1Pp = (treatmentSanityMetrics.top1Rate - controlSanityMetrics.top1Rate) * 100.0
        val deltaRepairTop1Pp = (treatmentRepairMetrics.top1Rate - controlRepairMetrics.top1Rate) * 100.0
        val deltaNonRepairedDevTop1Pp = (treatmentNonRepairedDevMetrics.top1Rate - controlNonRepairedDevMetrics.top1Rate) * 100.0
        val deltaHoldoutTop1Pp = (treatmentHoldoutMetrics.top1Rate - controlHoldoutMetrics.top1Rate) * 100.0
        val deltaTrainedPatternKeysPp = (treatmentMasterTrainMetrics.top1Rate - controlMasterTrainMetrics.top1Rate) * 100.0
        val deltaTrueHeldOutTransferPp = (treatmentMasterTrueHeldoutMetrics.top1Rate - controlMasterTrueHeldoutMetrics.top1Rate) * 100.0
        val deltaBaseSeenHeldOutPp = (treatmentMasterBaseSeenMetrics.top1Rate - controlMasterBaseSeenMetrics.top1Rate) * 100.0

        val probeComparisons = sanityRows.map { row ->
            val cHyps = controlSanityOutputs[row.roman] ?: emptyList()
            val tHyps = treatmentSanityOutputs[row.roman] ?: emptyList()
            Phase3eWordPredictionComparison(
                roman = row.roman,
                gold = row.target,
                controlTop1 = if (cHyps.isNotEmpty()) cHyps[0] else "",
                controlTop3 = cHyps.take(3),
                treatmentTop1 = if (tHyps.isNotEmpty()) tHyps[0] else "",
                treatmentTop3 = tHyps.take(3)
            )
        }

        // Regression Decision Gates (Rule 3)
        val devTop1Passed = deltaDevTop1Pp >= -0.50
        val devCerPassed = deltaDevCer <= 0.010
        val holdoutTop1Passed = deltaHoldoutTop1Pp >= -0.50
        val strictMinus020PpDev = deltaDevTop1Pp >= -0.20
        val strictMinus020PpHoldout = deltaHoldoutTop1Pp >= -0.20
        val allDecisionGatesPassed = devTop1Passed && devCerPassed && holdoutTop1Passed

        val decisionGates = Phase3eDecisionGates(
            devTop1RegressionFloor = -0.50,
            devCerRegressionCeiling = 0.010,
            holdoutTop1RegressionFloor = -0.50,
            devTop1DeltaPp = deltaDevTop1Pp,
            devCerDelta = deltaDevCer,
            holdoutTop1DeltaPp = deltaHoldoutTop1Pp,
            devTop1Passed = devTop1Passed,
            devCerPassed = devCerPassed,
            holdoutTop1Passed = holdoutTop1Passed,
            strictMinus020PpDevTargetMet = strictMinus020PpDev,
            strictMinus020PpHoldoutTargetMet = strictMinus020PpHoldout,
            allDecisionGatesPassed = allDecisionGatesPassed
        )

        // Terminal Decision Policy
        val meetsDevCriteria = devTop1Passed && devCerPassed
        val meetsHoldoutCriteria = holdoutTop1Passed
        val meetsRepairCriteria = deltaRepairTop1Pp > 0.0
        val meetsSanityCriteria = treatmentSanityMetrics.top1Matches >= controlSanityMetrics.top1Matches
        val hasTransferEvidence = deltaTrueHeldOutTransferPp > 0.0

        val terminalDecision = if (meetsDevCriteria && meetsHoldoutCriteria && meetsRepairCriteria && meetsSanityCriteria && hasTransferEvidence) {
            "NEXT = ADOPT_BROADER_DATA_REPAIR"
        } else if (meetsDevCriteria && meetsRepairCriteria && !hasTransferEvidence) {
            "NEXT = ADD_LOCAL_LEXICON_LAYER"
        } else {
            "NEXT = MODEL_ARCHITECTURE_INTERVENTION"
        }

        val controlArmMetrics = Phase3eArmMetrics(
            dev = controlDevMetrics,
            commonWordSanity = controlSanityMetrics,
            repairedKeys = controlRepairMetrics,
            nonRepairedDev = controlNonRepairedDevMetrics,
            holdout = controlHoldoutMetrics,
            trainedPatternKeysMaster = controlMasterTrainMetrics,
            trueHeldOutTransferMaster = controlMasterTrueHeldoutMetrics,
            baseSeenHeldOutDiagnosticMaster = controlMasterBaseSeenMetrics
        )

        val treatmentArmMetrics = Phase3eArmMetrics(
            dev = treatmentDevMetrics,
            commonWordSanity = treatmentSanityMetrics,
            repairedKeys = treatmentRepairMetrics,
            nonRepairedDev = treatmentNonRepairedDevMetrics,
            holdout = treatmentHoldoutMetrics,
            trainedPatternKeysMaster = treatmentMasterTrainMetrics,
            trueHeldOutTransferMaster = treatmentMasterTrueHeldoutMetrics,
            baseSeenHeldOutDiagnosticMaster = treatmentMasterBaseSeenMetrics
        )

        val deltaMetrics = Phase3eDeltaMetrics(
            controlDevTop1 = controlDevMetrics.top1Rate,
            treatmentDevTop1 = treatmentDevMetrics.top1Rate,
            deltaDevTop1Pp = deltaDevTop1Pp,
            controlDevTop3 = controlDevMetrics.top3Rate,
            treatmentDevTop3 = treatmentDevMetrics.top3Rate,
            deltaDevTop3Pp = deltaDevTop3Pp,
            controlDevCer = controlDevMetrics.cer,
            treatmentDevCer = treatmentDevMetrics.cer,
            deltaDevCer = deltaDevCer,
            controlCommonWordTop1 = controlSanityMetrics.top1Rate,
            treatmentCommonWordTop1 = treatmentSanityMetrics.top1Rate,
            commonWordTop1DeltaPp = deltaSanityTop1Pp,
            repairedKeyExactDeltaPp = deltaRepairTop1Pp,
            nonRepairedDevDeltaPp = deltaNonRepairedDevTop1Pp,
            holdoutDeltaPp = deltaHoldoutTop1Pp,
            trainedPatternKeysDeltaPp = deltaTrainedPatternKeysPp,
            trueHeldOutTransferDeltaPp = deltaTrueHeldOutTransferPp,
            baseSeenHeldOutDiagnosticDeltaPp = deltaBaseSeenHeldOutPp
        )

        val report = Phase3eControlledExperimentReport(
            generatedAt = Instant.now().toString(),
            totalUpdates = TOTAL_UPDATES,
            dataLedger = ledger,
            decisionGates = decisionGates,
            controlMetrics = controlArmMetrics,
            treatmentMetrics = treatmentArmMetrics,
            deltas = deltaMetrics,
            patternFamilyEvaluations = patternFamilyEvals,
            probeWords = probeComparisons,
            terminalRecommendation = terminalDecision
        )

        val reportDir = File(rootDir, "training/reports")
        reportDir.mkdirs()
        val reportFile = File(reportDir, "PHASE_3E_AUTHORITATIVE_KOTLIN_EXPERIMENT_REPORT.json")
        reportFile.writeText(json.encodeToString(report))
        println("\nSaved authoritative report to ${reportFile.absolutePath}")

        println("\n==========================================================================")
        println("PHASE 3E CONTROLLED EXPERIMENT EXECUTION COMPLETED (${(System.currentTimeMillis() - tStart) / 1000}s)")
        println("==========================================================================")
        return report
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        runExperiment(rootDir)
    }
}
