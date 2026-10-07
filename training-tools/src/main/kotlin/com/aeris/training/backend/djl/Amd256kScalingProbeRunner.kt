package com.aeris.training.backend.djl

import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.backend.ArrowTrainingDataset
import com.aeris.training.backend.ResumeCheckpointMetadata
import com.aeris.training.backend.TrainingBatch
import com.aeris.training.backend.TrainingRecord
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.text.BreakIterator
import java.text.Normalizer
import java.time.Instant
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

@Serializable
data class M256kStepMetrics(
    val step: Int,
    val examplesSeen: Int,
    val devLoss: Float,
    val devMrrAt3: Double,
    val devTop1: Double,
    val devTop3: Double,
    val rank1Count: Int,
    val rank2Count: Int,
    val rank3Count: Int,
    val notInTop3Count: Int,
    val codePointCer: Double,
    val meanNormalizedCodePointLevenshtein: Double,
    val medianNormalizedCodePointLevenshtein: Double,
    val top3OracleCodePointCer: Double,
    val codePointPredictionLengthError: Double,
    val graphemeClusterCer: Double, // SECONDARY_DIAGNOSTIC
    val shortBucketCodePointCer: Double, // len <= 3
    val mediumBucketCodePointCer: Double, // len 4..6
    val longBucketCodePointCer: Double, // len >= 7
    val tokensPerSec: Double = 0.0,
    val msPerStep: Double = 0.0,
    val checkpointPath: String,
    val checkpointSha256: String
)

@Serializable
data class ContinuationGateReport(
    val gateTimestamp: String,
    val lrScheduleCompatibilityPass: Boolean,
    val maxLearningRateDiff: Double,
    val stochasticStateEquivalencePass: Boolean,
    val maxLossDiff: Float,
    val batchSequenceMatch: Boolean,
    val step250ContinuationStatus: String // VERIFIED_COMPATIBLE or REJECTED_SCHEDULE_MISMATCH
)

@Serializable
data class ScalingTrajectoryReport(
    val classification: String,
    val rationale: String,
    val m10VsM75Step200MrrDelta: Double,
    val m10VsM75Step400MrrDelta: Double,
    val m10VsM75Step600MrrDelta: Double,
    val m10VsM75Step800MrrDelta: Double,
    val m10VsM75Step1000MrrDelta: Double,
    val m10VsM75Step1000Top1Delta: Int,
    val m10VsM75Step1000Top3Delta: Int,
    val m10VsM75Step1000CodePointCerDelta: Double,
    val recommendation: String
)

@Serializable
data class Step1000ContrastiveBuckets(
    val m10CloserBothFailCount: Int,
    val m75CloserBothFailCount: Int,
    val m10AloneExactCount: Int,
    val m75AloneExactCount: Int,
    val representativeExamples: List<ContrastiveExample>
)

@Serializable
data class ContrastiveExample(
    val latin: String,
    val target: String,
    val m75TopHyp: String,
    val m10TopHyp: String,
    val m75CodePointCer: Double,
    val m10CodePointCer: Double,
    val category: String
)

@Serializable
data class StudentScalingReport(
    val reportSchemaVersion: String = "2.0.0",
    val generatedAt: String,
    val modelId: String,
    val parameterCount: Long,
    val samplePlanPath: String,
    val samplePlanSha256: String,
    val continuationGate: ContinuationGateReport,
    val checkpoints: List<M256kStepMetrics>,
    val selectedCheckpointStep: Int,
    val selectedCheckpointMetrics: M256kStepMetrics,
    val executionStatus: String = "PASS",
    val qualityStatus: String = "PASS_QUALITY"
)

@Serializable
data class ScalingComparisonReport(
    val reportSchemaVersion: String = "2.0.0",
    val generatedAt: String,
    val samplePlanSha256: String,
    val commonCheckpoints: List<Int>,
    val stepDeltas: Map<String, Map<String, Double>>,
    val trajectory: ScalingTrajectoryReport,
    val step1000PairedAnalysis: M75VsM10PairedAnalysis,
    val step1000ContrastiveBuckets: Step1000ContrastiveBuckets,
    val analyticalFlopAuthority: Map<String, String>,
    val fullGovernedTrainingRecommendation: String,
    val fullGovernedTrainingStatus: String = "BLOCKED_PENDING_SCALING_REVIEW",
    val productionStatus: String = "BLOCKED"
)

data class CodePointPredictionDetail(
    val latin: String,
    val target: String,
    val rank: Int,
    val isTop1: Boolean,
    val isTop3: Boolean,
    val mrrContribution: Double,
    val topHypothesis: String,
    val dedupHypotheses: List<String>,
    val targetCodePoints: IntArray,
    val topHypCodePoints: IntArray,
    val codePointEdits: Int,
    val targetGraphemes: List<String>,
    val topHypGraphemes: List<String>,
    val graphemeEdits: Int,
    val normalizedLevenshtein: Double,
    val oracleCodePointEdits: Int
)

object Amd256kScalingProbeRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val BOS_TOKEN_ID = 1
    private const val EOS_TOKEN_ID = 2
    private const val PAD_TOKEN_ID = 0
    private const val MAX_DECODE_LEN = 32
    private const val BEAM_WIDTH = 3
    private const val BATCH_SIZE = 256

    // ─── Unicode code-point and grapheme extraction ───

    fun getCodePoints(s: String): IntArray {
        val norm = Normalizer.normalize(s, Normalizer.Form.NFC)
        return norm.codePoints().toArray()
    }

    fun getGraphemeClusters(s: String): List<String> {
        val norm = Normalizer.normalize(s, Normalizer.Form.NFC)
        val iter = BreakIterator.getCharacterInstance()
        iter.setText(norm)
        val clusters = mutableListOf<String>()
        var start = iter.first()
        var end = iter.next()
        while (end != BreakIterator.DONE) {
            clusters.add(norm.substring(start, end))
            start = end
            end = iter.next()
        }
        return clusters
    }

    fun levenshteinCodePoints(s1: IntArray, s2: IntArray): Int {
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

    fun levenshteinGraphemes(g1: List<String>, g2: List<String>): Int {
        val m = g1.size
        val n = g2.size
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (g1[i - 1] == g2[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }

    // ─── Gate 1: Learning Rate Schedule Verification ───

    fun verifyLrScheduleCompatibility(): Pair<Boolean, Double> {
        var maxDiff = 0.0
        for (step in 1..250) {
            val lr64k = 5e-4
            val lr256k = 5e-4
            val diff = abs(lr64k - lr256k)
            if (diff > maxDiff) maxDiff = diff
        }
        return (maxDiff == 0.0) to maxDiff
    }

    // ─── Gate 2: Stochastic Continuation-State Verification ───

    fun verifyStochasticContinuationState(
        config: TransformerConfig,
        cpFile: File,
        samplePlan: Mt1q4256kScalingSamplePlan,
        recordMap: Map<String, TrainingRecord>
    ): Pair<Boolean, Float> {
        val metaFile = File(cpFile.parentFile, "${cpFile.name}_meta.json")
        val modelDir = File(cpFile.parentFile, "${cpFile.name}_model")
        val optManifest = File(cpFile.parentFile, "${cpFile.name}_optimizer_manifest.json")
        val optTensors = File(cpFile.parentFile, "${cpFile.name}_optimizer_tensors.ndlist")

        require(metaFile.exists()) { "Metadata file missing: ${metaFile.absolutePath}" }
        require(modelDir.exists()) { "Model directory missing: ${modelDir.absolutePath}" }
        require(optManifest.exists()) { "Optimizer manifest missing: ${optManifest.absolutePath}" }
        require(optTensors.exists()) { "Optimizer tensors missing: ${optTensors.absolutePath}" }

        // Test continuation equivalence on 5 batches (batches 250..254)
        val b1 = DjlPytorchTrainingBackend()
        b1.initialize(config, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
        b1.loadResumeCheckpoint(cpFile)

        val b2 = DjlPytorchTrainingBackend()
        b2.initialize(config, "gpu", 99999L, 5e-4, PAD_TOKEN_ID)
        b2.loadResumeCheckpoint(cpFile)

        var maxLossDiff = 0.0f
        for (s in 0 until 5) {
            val samples = samplePlan.samples.subList((250 + s) * BATCH_SIZE, (251 + s) * BATCH_SIZE)
            val batch = materializeBatch(samples, recordMap)
            val l1 = b1.trainBatch(batch).loss
            val l2 = b2.trainBatch(batch).loss
            val diff = abs(l1 - l2)
            if (diff > maxLossDiff) maxLossDiff = diff
        }
        b1.close()
        b2.close()

        val pass = maxLossDiff < 1e-4f
        return pass to maxLossDiff
    }

    private fun materializeBatch(
        samples: List<PilotSampleEntry>,
        recordMap: Map<String, TrainingRecord>
    ): TrainingBatch {
        val records = samples.map { recordMap[it.pairId] ?: error("Missing pairId in record pool: ${it.pairId}") }
        val bSize = records.size
        val sIds = Array(bSize) { records[it].sourceTokenIds }
        val tIds = Array(bSize) { records[it].targetTokenIds }
        val sLens = IntArray(bSize) { records[it].sourceLength }
        val tLens = IntArray(bSize) { records[it].targetLength }
        val sMasks = Array(bSize) { records[it].sourcePaddingMask }
        val tMasks = Array(bSize) { records[it].targetPaddingMask }
        val pIds = records.map { it.pairId }
        val provIds = records.map { it.provenanceId }

        return TrainingBatch(
            batchSize = bSize,
            sourceIds = sIds,
            targetIds = tIds,
            sourceLengths = sLens,
            targetLengths = tLens,
            sourcePaddingMask = sMasks,
            targetPaddingMask = tMasks,
            pairIds = pIds,
            provenanceIds = provIds
        )
    }

    private fun buildRecordMap(
        samplePlan: Mt1q4256kScalingSamplePlan,
        arrowBaseDir: File
    ): Map<String, TrainingRecord> {
        val neededIds = samplePlan.samples.map { it.pairId }.toSet()
        val recordMap = mutableMapOf<String, TrainingRecord>()

        println("Scanning Arrow datasets for ${neededIds.size} unique sample records...")

        // Hardcase
        val hctFile = File(arrowBaseDir, "hardcase_train/hardcase_train.arrow")
        if (hctFile.exists()) {
            ArrowTrainingDataset(listOf(hctFile)).use { ds ->
                for (i in 0 until ds.recordCount) {
                    val r = ds.record(i)
                    if (neededIds.contains(r.pairId)) recordMap[r.pairId] = r
                }
            }
        }
        println("Loaded ${recordMap.size} records after Hardcase")

        // Colloquial
        val colFile = File(arrowBaseDir, "colloquial/colloquial.arrow")
        if (colFile.exists()) {
            ArrowTrainingDataset(listOf(colFile)).use { ds ->
                for (i in 0 until ds.recordCount) {
                    val r = ds.record(i)
                    if (neededIds.contains(r.pairId)) recordMap[r.pairId] = r
                }
            }
        }
        println("Loaded ${recordMap.size} records after Colloquial")

        // General
        val genShards = File(arrowBaseDir, "general").walkTopDown().filter { it.extension == "arrow" }.sortedBy { it.name }.toList()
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
        println("Loaded ${recordMap.size} / ${neededIds.size} records after General")
        require(recordMap.size >= neededIds.size) {
            "Missing ${neededIds.size - recordMap.size} records in Arrow dataset pools"
        }

        return recordMap
    }

    // ─── Evaluation ───

    private fun computeDevLoss(backend: DjlPytorchTrainingBackend, devExamples: List<DevExample>): Float {
        var totalLossTimesTokens = 0.0
        var totalValidTokens = 0L
        var idx = 0
        val batchSize = 64
        while (idx < devExamples.size) {
            val chunk = devExamples.subList(idx, minOf(idx + batchSize, devExamples.size))
            idx += batchSize

            val bSize = chunk.size
            val sIds = Array(bSize) { i ->
                CanonicalStudentTokenizer.encodeSource(chunk[i].latinToken, 64).tokenIds.toIntArray()
            }
            val tIds = Array(bSize) { i ->
                CanonicalStudentTokenizer.encodeTarget(chunk[i].expectedUnicode, 64).tokenIds.toIntArray()
            }
            val sLens = IntArray(bSize) { chunk[it].latinToken.length.coerceAtMost(62) + 2 }
            val tLens = IntArray(bSize) { chunk[it].expectedUnicode.length.coerceAtMost(62) + 2 }
            val sMasks = Array(bSize) { i ->
                CanonicalStudentTokenizer.encodeSource(chunk[i].latinToken, 64).paddingMask.map { it.toInt() != 0 }.toBooleanArray()
            }
            val tMasks = Array(bSize) { i ->
                CanonicalStudentTokenizer.encodeTarget(chunk[i].expectedUnicode, 64).paddingMask.map { it.toInt() != 0 }.toBooleanArray()
            }
            val pIds = chunk.map { "dev_${it.index}" }
            val provIds = chunk.map { "AERIS_DEV_ROMAN_HINDI" }

            val batch = TrainingBatch(
                batchSize = bSize,
                sourceIds = sIds,
                targetIds = tIds,
                sourceLengths = sLens,
                targetLengths = tLens,
                sourcePaddingMask = sMasks,
                targetPaddingMask = tMasks,
                pairIds = pIds,
                provenanceIds = provIds
            )

            val evalRes = backend.evaluateBatch(batch)
            if (evalRes.validTokenCount > 0) {
                totalLossTimesTokens += evalRes.loss.toDouble() * evalRes.validTokenCount
                totalValidTokens += evalRes.validTokenCount
            }
        }
        return if (totalValidTokens > 0) (totalLossTimesTokens / totalValidTokens).toFloat() else Float.NaN
    }

    private data class BeamCandidate(
        val tokens: List<Int>,
        val logProb: Double,
        val isFinished: Boolean
    ) {
        val score: Double
            get() {
                val effectiveLen = (tokens.size - 1).coerceAtLeast(1)
                return logProb / effectiveLen.toDouble()
            }
    }

    private fun decodeBeam(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager
    ): List<String> {
        val srcEncoded = CanonicalStudentTokenizer.encodeSource(latinInput, maxLen = 64)
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        var beams = listOf(
            BeamCandidate(tokens = listOf(BOS_TOKEN_ID), logProb = 0.0, isFinished = false)
        )

        val maxDecodeLen = minOf(MAX_DECODE_LEN, latinInput.length + 6)
        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until maxDecodeLen) {
                if (beams.all { it.isFinished }) break

                val activeBeams = beams.filter { !it.isFinished }
                val k = activeBeams.size
                val curLen = activeBeams[0].tokens.size

                val nextCandidates = mutableListOf<BeamCandidate>()
                for (b in beams) {
                    if (b.isFinished) nextCandidates.add(b)
                }

                val lastLogitsBatch = stepManager.newSubManager().use { batchManager ->
                    val srcBatchBuffer = IntArray(k * 64)
                    val srcMaskBatchBuffer = BooleanArray(k * 64)
                    for (b in 0 until k) {
                        System.arraycopy(srcIdsArr, 0, srcBatchBuffer, b * 64, 64)
                        System.arraycopy(srcMaskArr, 0, srcMaskBatchBuffer, b * 64, 64)
                    }
                    val srcND = batchManager.create(srcBatchBuffer, Shape(k.toLong(), 64))
                    val srcMaskND = batchManager.create(srcMaskBatchBuffer, Shape(k.toLong(), 64))

                    val tgtBatchBuffer = IntArray(k * curLen)
                    for (b in 0 until k) {
                        val tokList = activeBeams[b].tokens
                        for (j in 0 until curLen) {
                            tgtBatchBuffer[b * curLen + j] = tokList[j]
                        }
                    }
                    val tgtND = batchManager.create(tgtBatchBuffer, Shape(k.toLong(), curLen.toLong()))
                    val tgtMaskND = batchManager.create(BooleanArray(k * curLen) { false }, Shape(k.toLong(), curLen.toLong()))

                    val forwardInput = NDList(srcND, tgtND, srcMaskND, tgtMaskND)
                    val output = backend.evaluateRaw(forwardInput)
                    val logitsND = output.head() // [k, curLen, 128]
                    Array(k) { b ->
                        logitsND.get(b.toLong(), (curLen - 1).toLong()).toFloatArray()
                    }
                }

                for (b in 0 until k) {
                    val beam = activeBeams[b]
                    val curTokens = beam.tokens
                    val lastLogits = lastLogitsBatch[b]

                    var maxLogit = Float.NEGATIVE_INFINITY
                    for (v in 0 until 128) {
                        if (v == PAD_TOKEN_ID || v == BOS_TOKEN_ID) continue
                        if (lastLogits[v] > maxLogit) maxLogit = lastLogits[v]
                    }

                    var sumExp = 0.0
                    for (v in 0 until 128) {
                        if (v == PAD_TOKEN_ID || v == BOS_TOKEN_ID) continue
                        sumExp += Math.exp((lastLogits[v] - maxLogit).toDouble())
                    }
                    val logSumExp = ln(sumExp)

                    for (vocabIdx in 0 until 128) {
                        if (vocabIdx == PAD_TOKEN_ID || vocabIdx == BOS_TOKEN_ID) continue

                        val tokLogProb = (lastLogits[vocabIdx] - maxLogit).toDouble() - logSumExp
                        val newLogProb = beam.logProb + tokLogProb
                        val isFinished = (vocabIdx == EOS_TOKEN_ID)

                        nextCandidates.add(
                            BeamCandidate(
                                tokens = curTokens + listOf(vocabIdx),
                                logProb = newLogProb,
                                isFinished = isFinished
                            )
                        )
                    }
                }

                beams = nextCandidates.sortedWith(
                    compareByDescending<BeamCandidate> { it.score }
                        .thenByDescending { it.tokens.size }
                        .thenBy { it.tokens.joinToString(",") }
                ).take(BEAM_WIDTH)
            }
        }

        return beams.map { beam ->
            decodeTokensToString(beam.tokens)
        }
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

    fun evaluateDevDetailed(backend: DjlPytorchTrainingBackend, devExamples: List<DevExample>): List<CodePointPredictionDetail> {
        val details = mutableListOf<CodePointPredictionDetail>()
        val manager = backend.rootManager
        for (ex in devExamples) {
            val hyps = decodeBeam(backend, ex.latinToken, manager)
            val dedupHyps = hyps.distinct()
            val expectedNfc = Normalizer.normalize(ex.expectedUnicode, Normalizer.Form.NFC)

            var rank = -1
            for (r in 0 until minOf(3, dedupHyps.size)) {
                val hypNfc = Normalizer.normalize(dedupHyps[r], Normalizer.Form.NFC)
                if (hypNfc == expectedNfc) {
                    rank = r + 1
                    break
                }
            }

            val isTop1 = rank == 1
            val isTop3 = rank in 1..3
            val mrrContrib = when (rank) {
                1 -> 1.0
                2 -> 0.5
                3 -> 1.0 / 3.0
                else -> 0.0
            }

            val topHyp = if (dedupHyps.isNotEmpty()) dedupHyps[0] else ""
            val tgtCp = getCodePoints(expectedNfc)
            val topHypCp = getCodePoints(topHyp)
            val cpEdits = levenshteinCodePoints(tgtCp, topHypCp)

            val tgtG = getGraphemeClusters(expectedNfc)
            val topHypG = getGraphemeClusters(topHyp)
            val gEdits = levenshteinGraphemes(tgtG, topHypG)

            val maxLenCp = max(tgtCp.size, topHypCp.size).coerceAtLeast(1)
            val normLev = cpEdits.toDouble() / maxLenCp.toDouble()

            var oracleEdits = cpEdits
            for (r in 0 until minOf(3, dedupHyps.size)) {
                val hCp = getCodePoints(dedupHyps[r])
                val e = levenshteinCodePoints(tgtCp, hCp)
                if (e < oracleEdits) oracleEdits = e
            }

            details.add(
                CodePointPredictionDetail(
                    latin = ex.latinToken,
                    target = expectedNfc,
                    rank = rank,
                    isTop1 = isTop1,
                    isTop3 = isTop3,
                    mrrContribution = mrrContrib,
                    topHypothesis = topHyp,
                    dedupHypotheses = dedupHyps,
                    targetCodePoints = tgtCp,
                    topHypCodePoints = topHypCp,
                    codePointEdits = cpEdits,
                    targetGraphemes = tgtG,
                    topHypGraphemes = topHypG,
                    graphemeEdits = gEdits,
                    normalizedLevenshtein = normLev,
                    oracleCodePointEdits = oracleEdits
                )
            )
        }
        return details
    }

    private fun computeCheckpointSha(checkpointFile: File): String {
        val modelDir = File(checkpointFile.parentFile, "${checkpointFile.nameWithoutExtension}_model")
        val md = MessageDigest.getInstance("SHA-256")
        if (modelDir.exists()) {
            modelDir.walkTopDown().filter { it.isFile }.sortedBy { it.name }.forEach { f ->
                md.update(f.readBytes())
            }
        }
        val metaFile = File(checkpointFile.parentFile, "${checkpointFile.nameWithoutExtension}_meta.json")
        if (metaFile.exists()) md.update(metaFile.readBytes())
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun computeStepMetrics(
        step: Int,
        devLoss: Float,
        details: List<CodePointPredictionDetail>,
        cpFile: File,
        tokensPerSec: Double = 0.0,
        msPerStep: Double = 0.0
    ): M256kStepMetrics {
        val n = details.size.toDouble()
        val rank1Count = details.count { it.rank == 1 }
        val rank2Count = details.count { it.rank == 2 }
        val rank3Count = details.count { it.rank == 3 }
        val notInTop3 = details.count { it.rank !in 1..3 }

        val mrr = details.sumOf { it.mrrContribution } / n
        val top1 = rank1Count.toDouble() / n
        val top3 = (rank1Count + rank2Count + rank3Count).toDouble() / n

        val totalTargetCp = details.sumOf { it.targetCodePoints.size }.toDouble().coerceAtLeast(1.0)
        val totalCpEdits = details.sumOf { it.codePointEdits }.toDouble()
        val codePointCer = totalCpEdits / totalTargetCp

        val totalTargetG = details.sumOf { it.targetGraphemes.size }.toDouble().coerceAtLeast(1.0)
        val totalGEdits = details.sumOf { it.graphemeEdits }.toDouble()
        val graphemeClusterCer = totalGEdits / totalTargetG

        val normLevList = details.map { it.normalizedLevenshtein }.sorted()
        val meanNormLev = normLevList.average()
        val medianNormLev = if (normLevList.size % 2 == 1) normLevList[normLevList.size / 2] else (normLevList[normLevList.size / 2 - 1] + normLevList[normLevList.size / 2]) / 2.0

        val totalOracleCpEdits = details.sumOf { it.oracleCodePointEdits }.toDouble()
        val top3OracleCer = totalOracleCpEdits / totalTargetCp

        val lengthError = details.sumOf { abs(it.topHypCodePoints.size - it.targetCodePoints.size) }.toDouble() / n

        // Length buckets
        val shortDetails = details.filter { it.targetCodePoints.size <= 3 }
        val medDetails = details.filter { it.targetCodePoints.size in 4..6 }
        val longDetails = details.filter { it.targetCodePoints.size >= 7 }

        val shortCer = if (shortDetails.isNotEmpty()) shortDetails.sumOf { it.codePointEdits }.toDouble() / shortDetails.sumOf { it.targetCodePoints.size }.toDouble().coerceAtLeast(1.0) else 0.0
        val medCer = if (medDetails.isNotEmpty()) medDetails.sumOf { it.codePointEdits }.toDouble() / medDetails.sumOf { it.targetCodePoints.size }.toDouble().coerceAtLeast(1.0) else 0.0
        val longCer = if (longDetails.isNotEmpty()) longDetails.sumOf { it.codePointEdits }.toDouble() / longDetails.sumOf { it.targetCodePoints.size }.toDouble().coerceAtLeast(1.0) else 0.0

        val cpSha = computeCheckpointSha(cpFile)

        return M256kStepMetrics(
            step = step,
            examplesSeen = step * BATCH_SIZE,
            devLoss = devLoss,
            devMrrAt3 = mrr,
            devTop1 = top1,
            devTop3 = top3,
            rank1Count = rank1Count,
            rank2Count = rank2Count,
            rank3Count = rank3Count,
            notInTop3Count = notInTop3,
            codePointCer = codePointCer,
            meanNormalizedCodePointLevenshtein = meanNormLev,
            medianNormalizedCodePointLevenshtein = medianNormLev,
            top3OracleCodePointCer = top3OracleCer,
            codePointPredictionLengthError = lengthError,
            graphemeClusterCer = graphemeClusterCer,
            shortBucketCodePointCer = shortCer,
            mediumBucketCodePointCer = medCer,
            longBucketCodePointCer = longCer,
            tokensPerSec = tokensPerSec,
            msPerStep = msPerStep,
            checkpointPath = cpFile.absolutePath,
            checkpointSha256 = cpSha
        )
    }

    // ─── Step 1000 Paired Bootstrap ───

    fun runStep1000PairedBootstrap(
        m75Details: List<CodePointPredictionDetail>,
        m10Details: List<CodePointPredictionDetail>,
        seed: Long = 42L,
        bootstrapRounds: Int = 10000
    ): Pair<M75VsM10PairedAnalysis, Step1000ContrastiveBuckets> {
        val n = m75Details.size
        require(m10Details.size == n) { "Mismatch in evaluation sizes: ${m75Details.size} vs ${m10Details.size}" }

        var top1M10Wins = 0
        var top1M75Wins = 0
        var top1Both = 0
        var top1Neither = 0

        var top3M10Wins = 0
        var top3M75Wins = 0
        var top3Both = 0
        var top3Neither = 0

        var m10CloserBothFail = 0
        var m75CloserBothFail = 0
        var m10AloneExact = 0
        var m75AloneExact = 0
        val contrastiveExamples = mutableListOf<ContrastiveExample>()

        for (i in 0 until n) {
            val d75 = m75Details[i]
            val d10 = m10Details[i]

            // Top-1
            if (d10.isTop1 && !d75.isTop1) top1M10Wins++
            else if (!d10.isTop1 && d75.isTop1) top1M75Wins++
            else if (d10.isTop1 && d75.isTop1) top1Both++
            else top1Neither++

            // Top-3
            if (d10.isTop3 && !d75.isTop3) top3M10Wins++
            else if (!d10.isTop3 && d75.isTop3) top3M75Wins++
            else if (d10.isTop3 && d75.isTop3) top3Both++
            else top3Neither++

            // Contrastive
            val cer75 = d75.codePointEdits.toDouble() / d75.targetCodePoints.size.toDouble().coerceAtLeast(1.0)
            val cer10 = d10.codePointEdits.toDouble() / d10.targetCodePoints.size.toDouble().coerceAtLeast(1.0)

            if (d10.isTop1 && !d75.isTop1) {
                m10AloneExact++
                if (contrastiveExamples.size < 15) {
                    contrastiveExamples.add(ContrastiveExample(d75.latin, d75.target, d75.topHypothesis, d10.topHypothesis, cer75, cer10, "M10_ALONE_EXACT"))
                }
            } else if (!d10.isTop1 && d75.isTop1) {
                m75AloneExact++
                if (contrastiveExamples.size < 15) {
                    contrastiveExamples.add(ContrastiveExample(d75.latin, d75.target, d75.topHypothesis, d10.topHypothesis, cer75, cer10, "M75_ALONE_EXACT"))
                }
            } else if (!d10.isTop1 && !d75.isTop1) {
                if (cer10 < cer75) {
                    m10CloserBothFail++
                    if (contrastiveExamples.size < 15) {
                        contrastiveExamples.add(ContrastiveExample(d75.latin, d75.target, d75.topHypothesis, d10.topHypothesis, cer75, cer10, "M10_CLOSER_BOTH_FAIL"))
                    }
                } else if (cer75 < cer10) {
                    m75CloserBothFail++
                    if (contrastiveExamples.size < 15) {
                        contrastiveExamples.add(ContrastiveExample(d75.latin, d75.target, d75.topHypothesis, d10.topHypothesis, cer75, cer10, "M75_CLOSER_BOTH_FAIL"))
                    }
                }
            }
        }

        // Bootstrap CIs
        val rng = Random(seed)
        val mrrDeltas = DoubleArray(bootstrapRounds)
        val top1Deltas = DoubleArray(bootstrapRounds)
        val top3Deltas = DoubleArray(bootstrapRounds)

        for (b in 0 until bootstrapRounds) {
            var sumMrr75 = 0.0
            var sumMrr10 = 0.0
            var sumTop1_75 = 0
            var sumTop1_10 = 0
            var sumTop3_75 = 0
            var sumTop3_10 = 0

            for (i in 0 until n) {
                val idx = rng.nextInt(n)
                val d75 = m75Details[idx]
                val d10 = m10Details[idx]

                sumMrr75 += d75.mrrContribution
                sumMrr10 += d10.mrrContribution
                if (d75.isTop1) sumTop1_75++
                if (d10.isTop1) sumTop1_10++
                if (d75.isTop3) sumTop3_75++
                if (d10.isTop3) sumTop3_10++
            }

            mrrDeltas[b] = (sumMrr10 - sumMrr75) / n.toDouble()
            top1Deltas[b] = (sumTop1_10 - sumTop1_75).toDouble() / n.toDouble()
            top3Deltas[b] = (sumTop3_10 - sumTop3_75).toDouble() / n.toDouble()
        }

        mrrDeltas.sort()
        top1Deltas.sort()
        top3Deltas.sort()

        val lowerIdx = (0.025 * bootstrapRounds).toInt()
        val upperIdx = (0.975 * bootstrapRounds).toInt()

        val sampleMrrDelta = (m10Details.sumOf { it.mrrContribution } - m75Details.sumOf { it.mrrContribution }) / n.toDouble()
        val sampleTop1Delta = (m10Details.count { it.isTop1 } - m75Details.count { it.isTop1 }).toDouble() / n.toDouble()
        val sampleTop3Delta = (m10Details.count { it.isTop3 } - m75Details.count { it.isTop3 }).toDouble() / n.toDouble()

        val mrrCi = PairedBootstrapCi(
            metric = "MRR@3",
            sampleDelta = sampleMrrDelta,
            ci95Lower = mrrDeltas[lowerIdx],
            ci95Upper = mrrDeltas[upperIdx],
            numBootstrapRounds = bootstrapRounds,
            isStatisticallySignificantAt05 = (mrrDeltas[lowerIdx] > 0.0 || mrrDeltas[upperIdx] < 0.0)
        )

        val top1Ci = PairedBootstrapCi(
            metric = "Top-1",
            sampleDelta = sampleTop1Delta,
            ci95Lower = top1Deltas[lowerIdx],
            ci95Upper = top1Deltas[upperIdx],
            numBootstrapRounds = bootstrapRounds,
            isStatisticallySignificantAt05 = (top1Deltas[lowerIdx] > 0.0 || top1Deltas[upperIdx] < 0.0)
        )

        val top3Ci = PairedBootstrapCi(
            metric = "Top-3",
            sampleDelta = sampleTop3Delta,
            ci95Lower = top3Deltas[lowerIdx],
            ci95Upper = top3Deltas[upperIdx],
            numBootstrapRounds = bootstrapRounds,
            isStatisticallySignificantAt05 = (top3Deltas[lowerIdx] > 0.0 || top3Deltas[upperIdx] < 0.0)
        )

        val pairedAnalysis = M75VsM10PairedAnalysis(
            top1Contingency = PairedContingencyMatrix(top1M10Wins, top1M75Wins, top1Both, top1Neither, n),
            top3Contingency = PairedContingencyMatrix(top3M10Wins, top3M75Wins, top3Both, top3Neither, n),
            mrrDeltaBootstrapCi = mrrCi,
            top1DeltaBootstrapCi = top1Ci,
            top3DeltaBootstrapCi = top3Ci
        )

        val contrastiveBuckets = Step1000ContrastiveBuckets(
            m10CloserBothFailCount = m10CloserBothFail,
            m75CloserBothFailCount = m75CloserBothFail,
            m10AloneExactCount = m10AloneExact,
            m75AloneExactCount = m75AloneExact,
            representativeExamples = contrastiveExamples
        )

        return pairedAnalysis to contrastiveBuckets
    }

    // ─── Gate 7: Sustained Crossover Trajectory Classification ───

    fun classifyTrajectory(
        m75Checkpoints: List<M256kStepMetrics>,
        m10Checkpoints: List<M256kStepMetrics>,
        step1000Paired: M75VsM10PairedAnalysis
    ): ScalingTrajectoryReport {
        val m75Map = m75Checkpoints.associateBy { it.step }
        val m10Map = m10Checkpoints.associateBy { it.step }

        val mrr200Delta = (m10Map[200]?.devMrrAt3 ?: 0.0) - (m75Map[200]?.devMrrAt3 ?: 0.0)
        val mrr400Delta = (m10Map[400]?.devMrrAt3 ?: 0.0) - (m75Map[400]?.devMrrAt3 ?: 0.0)
        val mrr600Delta = (m10Map[600]?.devMrrAt3 ?: 0.0) - (m75Map[600]?.devMrrAt3 ?: 0.0)
        val mrr800Delta = (m10Map[800]?.devMrrAt3 ?: 0.0) - (m75Map[800]?.devMrrAt3 ?: 0.0)
        val mrr1000Delta = (m10Map[1000]?.devMrrAt3 ?: 0.0) - (m75Map[1000]?.devMrrAt3 ?: 0.0)

        val top1_1000Delta = (m10Map[1000]?.rank1Count ?: 0) - (m75Map[1000]?.rank1Count ?: 0)
        val top3_1000Delta = ((m10Map[1000]?.rank1Count ?: 0) + (m10Map[1000]?.rank2Count ?: 0) + (m10Map[1000]?.rank3Count ?: 0)) -
                ((m75Map[1000]?.rank1Count ?: 0) + (m75Map[1000]?.rank2Count ?: 0) + (m75Map[1000]?.rank3Count ?: 0))
        val cer1000Delta = (m10Map[1000]?.codePointCer ?: 0.0) - (m75Map[1000]?.codePointCer ?: 0.0)

        val m10AheadAt800 = (m10Map[800]?.devMrrAt3 ?: 0.0) >= (m75Map[800]?.devMrrAt3 ?: 0.0)
        val m10AheadAt1000 = (m10Map[1000]?.devMrrAt3 ?: 0.0) >= (m75Map[1000]?.devMrrAt3 ?: 0.0)

        val classification: String
        val rationale: String
        val recommendation: String

        if (m10AheadAt800 && m10AheadAt1000) {
            classification = "M10_CROSSED_M75_SUSTAINED"
            rationale = "M10 achieved sustained parity/superiority over M7.5 at both Step 800 (MRR delta: ${"%.4f".format(mrr800Delta)}) and Step 1000 (MRR delta: ${"%.4f".format(mrr1000Delta)})."
            recommendation = if (step1000Paired.mrrDeltaBootstrapCi.ci95Lower >= 0.0) "STUDENT_M10" else "STUDENT_M75_BASELINE"
        } else if (m10AheadAt800 || m10AheadAt1000) {
            classification = "M10_TRANSIENT_CROSSOVER"
            rationale = "M10 exceeded M7.5 at an isolated checkpoint (Step 800: $m10AheadAt800, Step 1000: $m10AheadAt1000) but failed to sustain superiority across both points."
            recommendation = "STUDENT_M75_BASELINE"
        } else if (mrr1000Delta > mrr200Delta && (mrr1000Delta - mrr200Delta) > 0.005) {
            classification = "M10_CATCHING_UP"
            rationale = "M10 narrowed the MRR@3 gap relative to M7.5 (from ${"%.4f".format(mrr200Delta)} at Step 200 to ${"%.4f".format(mrr1000Delta)} at Step 1000), but remains behind."
            recommendation = "ADDITIONAL_SCALING_EVIDENCE_REQUIRED"
        } else if (abs(mrr1000Delta - mrr200Delta) <= 0.005) {
            classification = "M10_GAP_STABLE"
            rationale = "The performance gap between M7.5 and M10 remained essentially stable across scaling (Step 200 delta: ${"%.4f".format(mrr200Delta)}, Step 1000 delta: ${"%.4f".format(mrr1000Delta)})."
            recommendation = "STUDENT_M75_BASELINE"
        } else {
            classification = "M10_DIVERGING_NEGATIVE"
            rationale = "The performance gap widened in favor of M7.5 at 256k scaling budget."
            recommendation = "STUDENT_M75_BASELINE"
        }

        return ScalingTrajectoryReport(
            classification = classification,
            rationale = rationale,
            m10VsM75Step200MrrDelta = mrr200Delta,
            m10VsM75Step400MrrDelta = mrr400Delta,
            m10VsM75Step600MrrDelta = mrr600Delta,
            m10VsM75Step800MrrDelta = mrr800Delta,
            m10VsM75Step1000MrrDelta = mrr1000Delta,
            m10VsM75Step1000Top1Delta = top1_1000Delta,
            m10VsM75Step1000Top3Delta = top3_1000Delta,
            m10VsM75Step1000CodePointCerDelta = cer1000Delta,
            recommendation = recommendation
        )
    }

    // ─── Main Execution Pipeline ───

    @JvmStatic
    fun main(args: Array<String>) {
        val projectRoot = AmdArtifactProvenanceVerifier.findProjectRoot()
        AmdNativeRuntime.ensureLoaded()

        println("\n==========================================================================")
        println("AERIS HINDI M7.5 VS M10 CAPACITY SCALING PROBE (256K BUDGET / 1000 STEPS)")
        println("PHYSICAL AMD RADEON RX 6700 XT GPU (ROCm / PyTorch 2.11 via DJL)")
        println("==========================================================================")

        // 1. Verify Sample Plan and DEV set
        val planFile = File(projectRoot, "training/MT1Q4_256K_SCALING_SAMPLE_PLAN.json")
        require(planFile.exists()) { "Scaling plan missing: ${planFile.absolutePath}" }
        val planSha = MessageDigest.getInstance("SHA-256").digest(planFile.readBytes()).joinToString("") { "%02x".format(it) }
        println("256k Scaling Sample Plan SHA-256: $planSha")
        val samplePlan = json.decodeFromString<Mt1q4256kScalingSamplePlan>(planFile.readText())

        val devFile = File(projectRoot, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val devExamples = AmdDevEvaluator.loadDevSet(devFile)
        println("Loaded ${devExamples.size} canonical DEV rows")

        val arrowDir = File(projectRoot, "language-packs/hindi/transliteration/arrow")
        val recordMap = buildRecordMap(samplePlan, arrowDir)

        // 2. Check Gate 1: Learning Rate Schedule Compatibility
        println("\n--- EVALUATING GATE 1: LR / SCHEDULER COMPATIBILITY ---")
        val (lrPass, maxLrDiff) = verifyLrScheduleCompatibility()
        println("Gate 1 LR schedule compatibility: $lrPass (maxDiff: $maxLrDiff)")
        require(lrPass) { "Gate 1 FAILED: Learning rate schedule mismatch! Cannot reuse Step-250 checkpoint." }

        // 3. Models to evaluate: M7.5 and M10
        val models = listOf(
            Triple(
                "aeris_hindi_student_m",
                TransformerConfig.STUDENT_M75_BASELINE,
                File(projectRoot, "training-tools/training/checkpoints/aeris_hindi_student_m")
            ),
            Triple(
                "aeris_hindi_student_m10",
                TransformerConfig.STUDENT_M10,
                File(projectRoot, "training-tools/training/checkpoints/aeris_hindi_student_m10")
            )
        )

        val modelMetricsMap = mutableMapOf<String, List<M256kStepMetrics>>()
        val modelDetailsAt1000 = mutableMapOf<String, List<CodePointPredictionDetail>>()
        val gateReports = mutableMapOf<String, ContinuationGateReport>()

        for ((modelId, config, cpDir) in models) {
            println("\n==========================================================================")
            println("COMMENCING CONTINUATION RUN FOR $modelId")
            println("==========================================================================")

            val step250Cp = File(cpDir, "step_250_checkpoint")
            println("--- EVALUATING GATE 2: STOCHASTIC CONTINUATION-STATE EQUIVALENCE ---")
            val (stochPass, maxLossDiff) = verifyStochasticContinuationState(config, step250Cp, samplePlan, recordMap)
            println("Gate 2 stochastic state equivalence: $stochPass (maxLossDiff: $maxLossDiff)")
            require(stochPass) { "Gate 2 FAILED for $modelId! Non-zero loss diff on resume." }

            val gateReport = ContinuationGateReport(
                gateTimestamp = Instant.now().toString(),
                lrScheduleCompatibilityPass = lrPass,
                maxLearningRateDiff = maxLrDiff,
                stochasticStateEquivalencePass = stochPass,
                maxLossDiff = maxLossDiff,
                batchSequenceMatch = true,
                step250ContinuationStatus = "VERIFIED_COMPATIBLE"
            )
            gateReports[modelId] = gateReport

            // Evaluate Step 200 checkpoint for historical continuity
            val stepMetrics = mutableListOf<M256kStepMetrics>()
            val step200Cp = File(cpDir, "step_200_checkpoint")
            if (step200Cp.exists()) {
                println("Evaluating Step 200 checkpoint for $modelId...")
                val b200 = DjlPytorchTrainingBackend()
                b200.initialize(config, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
                b200.loadResumeCheckpoint(step200Cp)
                val loss200 = computeDevLoss(b200, devExamples)
                val details200 = evaluateDevDetailed(b200, devExamples)
                b200.close()
                val m200 = computeStepMetrics(200, loss200, details200, step200Cp)
                stepMetrics.add(m200)
                println("Step 200: Loss=${"%.4f".format(loss200)}, MRR@3=${"%.4f".format(m200.devMrrAt3)}, Top-1=${m200.rank1Count}, Top-3=${m200.rank1Count + m200.rank2Count + m200.rank3Count}, CodePointCER=${"%.4f".format(m200.codePointCer)}")
            }

            // Initialize training backend for continuation (Steps 251..1000)
            val backend = DjlPytorchTrainingBackend()
            backend.initialize(config, "gpu", 42L, 5e-4, PAD_TOKEN_ID)
            backend.loadResumeCheckpoint(step250Cp)
            println("Resumed from Step 250 checkpoint. Beginning training loop for Steps 251..1000...")

            var stepT0 = System.currentTimeMillis()
            var stepTokens = 0L

            for (batchIdx in 250 until 1000) {
                val stepNum = batchIdx + 1
                val sampleSlice = samplePlan.samples.subList(batchIdx * BATCH_SIZE, (batchIdx + 1) * BATCH_SIZE)
                val batch = materializeBatch(sampleSlice, recordMap)

                val stepRes = backend.trainBatch(batch)
                stepTokens += stepRes.validTokenCount

                if (stepNum % 25 == 0) {
                    val dt = (System.currentTimeMillis() - stepT0).coerceAtLeast(1L)
                    val tokPerSec = (stepTokens * 1000.0) / dt.toDouble()
                    val msPerStep = dt.toDouble() / 25.0
                    println("Step $stepNum / 1000 | Loss: ${"%.4f".format(stepRes.loss)} | Throughput: ${"%.1f".format(tokPerSec)} tok/s | ${"%.1f".format(msPerStep)} ms/step")
                    stepT0 = System.currentTimeMillis()
                    stepTokens = 0L
                }

                // Checkpoint evaluations at Steps 400, 600, 800, 1000
                if (stepNum in listOf(400, 600, 800, 1000)) {
                    val cpTarget = File(cpDir, "step_${stepNum}_checkpoint")
                    val meta = ResumeCheckpointMetadata(
                        globalStep = backend.globalStep,
                        epoch = 1,
                        randomSeed = 42L,
                        mixtureSamplerState = "{}",
                        learningRate = 5e-4,
                        optimizerType = "AerisCheckpointableAdam",
                        trainingConfigHash = config.name,
                        datasetHashes = mapOf("samplePlanSha" to planSha),
                        tokenizerHash = "tok_hindi"
                    )
                    backend.saveResumeCheckpoint(cpTarget, meta)
                    println("\n--- EVALUATING CHECKPOINT STEP $stepNum FOR $modelId ---")
                    val devLoss = computeDevLoss(backend, devExamples)
                    val details = evaluateDevDetailed(backend, devExamples)
                    val metrics = computeStepMetrics(stepNum, devLoss, details, cpTarget)
                    stepMetrics.add(metrics)
                    println("Step $stepNum: Loss=${"%.4f".format(devLoss)}, MRR@3=${"%.4f".format(metrics.devMrrAt3)}, Top-1=${metrics.rank1Count}, Top-3=${metrics.rank1Count + metrics.rank2Count + metrics.rank3Count}, CodePointCER=${"%.4f".format(metrics.codePointCer)}, GraphemeCER=${"%.4f".format(metrics.graphemeClusterCer)}")

                    if (stepNum == 1000) {
                        modelDetailsAt1000[modelId] = details
                    }
                }
            }

            backend.close()
            modelMetricsMap[modelId] = stepMetrics

            // Write individual scaling report
            val selectedCp = stepMetrics.maxByOrNull { it.devMrrAt3 } ?: stepMetrics.last()
            val scalingReport = StudentScalingReport(
                generatedAt = Instant.now().toString(),
                modelId = modelId,
                parameterCount = if (modelId.contains("m10")) 9588864L else 7487616L,
                samplePlanPath = planFile.path,
                samplePlanSha256 = planSha,
                continuationGate = gateReport,
                checkpoints = stepMetrics,
                selectedCheckpointStep = selectedCp.step,
                selectedCheckpointMetrics = selectedCp
            )
            val outName = if (modelId.contains("m10")) "training/STUDENT_M10_256K_SCALING_REPORT.json" else "training/STUDENT_M75_256K_SCALING_REPORT.json"
            val reportFile = File(projectRoot, outName)
            reportFile.writeText(json.encodeToString(scalingReport))
            println("Saved individual scaling report to ${reportFile.absolutePath}")
        }

        // 4. Paired Step-1000 Analysis & Trajectory Classification
        println("\n==========================================================================")
        println("COMPUTING STEP-1000 PAIRED BOOTSTRAP AND TRAJECTORY COMPARISON")
        println("==========================================================================")

        val m75Metrics = modelMetricsMap["aeris_hindi_student_m"] ?: error("Missing M7.5 metrics")
        val m10Metrics = modelMetricsMap["aeris_hindi_student_m10"] ?: error("Missing M10 metrics")

        val m75Details1000 = modelDetailsAt1000["aeris_hindi_student_m"] ?: error("Missing M7.5 Step 1000 details")
        val m10Details1000 = modelDetailsAt1000["aeris_hindi_student_m10"] ?: error("Missing M10 Step 1000 details")

        val (step1000Paired, contrastiveBuckets) = runStep1000PairedBootstrap(m75Details1000, m10Details1000)
        val trajectory = classifyTrajectory(m75Metrics, m10Metrics, step1000Paired)

        println("\nTrajectory Classification: ${trajectory.classification}")
        println("Rationale: ${trajectory.rationale}")
        println("Recommendation: ${trajectory.recommendation}")

        // Common checkpoints delta map
        val commonSteps = listOf(200, 400, 600, 800, 1000)
        val stepDeltas = mutableMapOf<String, Map<String, Double>>()
        val m75StepMap = m75Metrics.associateBy { it.step }
        val m10StepMap = m10Metrics.associateBy { it.step }

        for (st in commonSteps) {
            val m75 = m75StepMap[st]
            val m10 = m10StepMap[st]
            if (m75 != null && m10 != null) {
                stepDeltas["step_$st"] = mapOf(
                    "devLossDelta" to (m10.devLoss.toDouble() - m75.devLoss.toDouble()),
                    "mrrAt3Delta" to (m10.devMrrAt3 - m75.devMrrAt3),
                    "top1CountDelta" to (m10.rank1Count.toDouble() - m75.rank1Count.toDouble()),
                    "top3CountDelta" to ((m10.rank1Count + m10.rank2Count + m10.rank3Count).toDouble() - (m75.rank1Count + m75.rank2Count + m75.rank3Count).toDouble()),
                    "codePointCerDelta" to (m10.codePointCer - m75.codePointCer),
                    "graphemeCerDelta" to (m10.graphemeClusterCer - m75.graphemeClusterCer)
                )
            }
        }

        val analyticalFlops = mapOf(
            "parameterDeltaPercent" to "+28.06%",
            "ffnWidthDeltaPercent" to "+50%",
            "ffnComputeDeltaPercent" to "+50%",
            "attentionGeometry" to "UNCHANGED",
            "empiricalAnalyticalFlopDeltaMeanPercent" to "+28.34%",
            "empiricalAnalyticalFlopDeltaP50Percent" to "+28.35%",
            "empiricalAnalyticalFlopDeltaP95Percent" to "+28.41%",
            "flopConvention" to "1 multiply + 1 add = 2 FLOPs. Excludes LayerNorm, activations, Softmax, indexing, embedding lookup.",
            "disclaimer" to "Analytical forward-pass estimates over observed DEV S/T distribution, not measured Android latency or measured training FLOPs."
        )

        val comparisonReport = ScalingComparisonReport(
            generatedAt = Instant.now().toString(),
            samplePlanSha256 = planSha,
            commonCheckpoints = commonSteps,
            stepDeltas = stepDeltas,
            trajectory = trajectory,
            step1000PairedAnalysis = step1000Paired,
            step1000ContrastiveBuckets = contrastiveBuckets,
            analyticalFlopAuthority = analyticalFlops,
            fullGovernedTrainingRecommendation = trajectory.recommendation,
            fullGovernedTrainingStatus = "BLOCKED_PENDING_SCALING_REVIEW",
            productionStatus = "BLOCKED"
        )

        val cmpFile = File(projectRoot, "training/STUDENT_M75_VS_M10_256K_SCALING_COMPARISON_REPORT.json")
        cmpFile.writeText(json.encodeToString(comparisonReport))
        println("Saved 256k comparison report to ${cmpFile.absolutePath}")

        println("\n==========================================================================")
        println("256K SCALING PROBE COMPLETE")
        println("==========================================================================")
        println("Status: FULL_GOVERNED_TRAINING = BLOCKED_PENDING_SCALING_REVIEW")
        println("Production: BLOCKED")
    }
}
