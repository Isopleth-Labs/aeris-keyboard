package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.Shape
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import java.time.Instant
import kotlin.math.exp
import kotlin.math.ln

@Serializable
data class VariantSummaryMetrics(
    val greedyTop1Matches: Int,
    val greedyTop1Accuracy: Double,
    val beamTop1Matches: Int,
    val beamTop1Accuracy: Double,
    val beamTop3ExactMatches: Int,
    val beamTop3Accuracy: Double,
    val beamMrrAt3: Double,
    val greedyCodePointCer: Double,
    val beamCodePointCer: Double,
    val failedRowsCount: Int,
    val firstMismatchVirama: Int,
    val firstMismatchViramaPercent: Double,
    val firstMismatchConsonant: Int,
    val firstMismatchConsonantPercent: Double,
    val firstMismatchMatra: Int,
    val firstMismatchMatraPercent: Double,
    val firstMismatchEos: Int,
    val firstMismatchEosPercent: Double,
    val firstMismatchOther: Int,
    val firstMismatchOtherPercent: Double
)

@Serializable
data class RowAblationComparison(
    val rowId: Int,
    val latinInput: String,
    val goldDevanagari: String,
    val variantAGreedy: String,
    val variantBGreedy: String,
    val variantAGreedyExact: Boolean,
    val variantBGreedyExact: Boolean,
    val variantAGreedyCer: Double,
    val variantBGreedyCer: Double,
    val deltaCer: Double,
    val variantABeamTop3: List<String>,
    val variantBBeamTop3: List<String>,
    val outputChanged: Boolean,
    val isFixed: Boolean,
    val isBroken: Boolean
)

@Serializable
data class BosViramaAblationReport(
    val reportSchemaVersion: String = "1.0.0",
    val generatedAt: String,
    val modelCheckpoint: String,
    val dataset: String,
    val totalDevExamples: Int,
    val viramaTokenId: Int,
    val viramaCharacter: String,
    val variantA: VariantSummaryMetrics,
    val variantB: VariantSummaryMetrics,
    val bosViramaMaskChangedOutputCount: Int,
    val bosViramaMaskFixedExactCount: Int,
    val bosViramaMaskBrokePreviousExactCount: Int,
    val rowsImproved: Int,
    val rowsImprovedPercent: Double,
    val rowsWorsened: Int,
    val rowsWorsenedPercent: Double,
    val rowsUnchanged: Int,
    val rowsUnchangedPercent: Double,
    val brokenExactRows: List<RowAblationComparison>,
    val fixedExactRows: List<RowAblationComparison>,
    val bosViramaConstraintDecision: String,
    val decisionRationale: String,
    val governanceLedger: Map<String, String>
)

object AmdBosViramaAblationRunner {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private val MATRA_CHARS = setOf('ा', 'ि', 'ी', 'ु', 'ू', 'ृ', 'े', 'ै', 'ो', 'ौ', 'ॉ', 'ॅ', 'ॊ')
    private const val VIRAMA_CHAR = '\u094D' // ्
    private val NASAL_CHARS = setOf('\u0901', '\u0902', '\u0903') // ँ, ं, ः

    private fun isDevanagariConsonant(c: Char): Boolean {
        return (c in '\u0915'..'\u0939') || (c in '\u0958'..'\u095F') || c == '\u0929' || c == '\u0931' || c == '\u0933' || c == '\u0934'
    }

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

    private fun classifyFirstMismatch(pGoldToken: Int?, pPredToken: Int?, targetVocab: List<String>): String {
        if (pPredToken == CanonicalAutoregressiveDecoder.EOS_TOKEN_ID || pGoldToken == CanonicalAutoregressiveDecoder.EOS_TOKEN_ID) {
            return "EOS"
        }
        val goldStr = if (pGoldToken != null && pGoldToken in targetVocab.indices) targetVocab[pGoldToken] else ""
        val predStr = if (pPredToken != null && pPredToken in targetVocab.indices) targetVocab[pPredToken] else ""

        val goldChar = goldStr.firstOrNull()
        val predChar = predStr.firstOrNull()

        if ((goldChar != null && goldChar in MATRA_CHARS) || (predChar != null && predChar in MATRA_CHARS)) {
            return "MATRA"
        }
        if (goldChar == VIRAMA_CHAR || predChar == VIRAMA_CHAR) {
            return "VIRAMA"
        }
        if ((goldChar != null && goldChar in NASAL_CHARS) || (predChar != null && predChar in NASAL_CHARS)) {
            return "NASAL"
        }
        if ((goldChar != null && isDevanagariConsonant(goldChar)) || (predChar != null && isDevanagariConsonant(predChar))) {
            return "CONSONANT"
        }
        return "OTHER"
    }

    private fun computeMaskedLogSoftmaxWithVirama(logits: FloatArray, maskVirama: Boolean, viramaId: Int): DoubleArray {
        var maxLogit = Float.NEGATIVE_INFINITY
        for (v in 0 until CanonicalAutoregressiveDecoder.VOCAB_SIZE) {
            if (v == CanonicalAutoregressiveDecoder.PAD_TOKEN_ID || v == CanonicalAutoregressiveDecoder.BOS_TOKEN_ID) continue
            if (maskVirama && v == viramaId) continue
            if (logits[v] > maxLogit) {
                maxLogit = logits[v]
            }
        }

        var sumExp = 0.0
        for (v in 0 until CanonicalAutoregressiveDecoder.VOCAB_SIZE) {
            if (v == CanonicalAutoregressiveDecoder.PAD_TOKEN_ID || v == CanonicalAutoregressiveDecoder.BOS_TOKEN_ID) continue
            if (maskVirama && v == viramaId) continue
            sumExp += exp((logits[v] - maxLogit).toDouble())
        }
        val logSumExp = ln(sumExp)

        val logProbs = DoubleArray(CanonicalAutoregressiveDecoder.VOCAB_SIZE) { Double.NEGATIVE_INFINITY }
        for (v in 0 until CanonicalAutoregressiveDecoder.VOCAB_SIZE) {
            if (v == CanonicalAutoregressiveDecoder.PAD_TOKEN_ID || v == CanonicalAutoregressiveDecoder.BOS_TOKEN_ID) continue
            if (maskVirama && v == viramaId) continue
            logProbs[v] = (logits[v] - maxLogit).toDouble() - logSumExp
        }
        return logProbs
    }

    fun decodeGreedyTokensWithMask(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        maskBosVirama: Boolean,
        viramaId: Int
    ): List<Int> {
        val maxDecodeLen = minOf(32, latinInput.length + 6)
        val maxTotalTokens = maxDecodeLen + 1

        val srcEncoded = CanonicalStudentTokenizer.encodeSource(latinInput, maxLen = 64)
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        val tokens = mutableListOf(CanonicalAutoregressiveDecoder.BOS_TOKEN_ID)

        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until maxDecodeLen) {
                if (tokens.isNotEmpty() && tokens.last() == CanonicalAutoregressiveDecoder.EOS_TOKEN_ID) break
                val curLen = tokens.size
                if (curLen >= maxTotalTokens) break

                val logitsArr = stepManager.newSubManager().use { batchManager ->
                    val srcND = batchManager.create(srcIdsArr, Shape(1L, 64L))
                    val srcMaskND = batchManager.create(srcMaskArr, Shape(1L, 64L))
                    val tgtND = batchManager.create(tokens.toIntArray(), Shape(1L, curLen.toLong()))
                    val tgtMaskND = batchManager.create(BooleanArray(curLen) { false }, Shape(1L, curLen.toLong()))

                    val output = backend.evaluateRaw(NDList(srcND, tgtND, srcMaskND, tgtMaskND))
                    val logitsND = output.head()
                    logitsND.get(0L, (curLen - 1).toLong()).toFloatArray()
                }

                var bestToken = CanonicalAutoregressiveDecoder.EOS_TOKEN_ID
                var bestLogit = Float.NEGATIVE_INFINITY
                for (v in 0 until CanonicalAutoregressiveDecoder.VOCAB_SIZE) {
                    if (v == CanonicalAutoregressiveDecoder.PAD_TOKEN_ID || v == CanonicalAutoregressiveDecoder.BOS_TOKEN_ID) continue
                    if (maskBosVirama && curLen == 1 && v == viramaId) continue

                    if (logitsArr[v] > bestLogit) {
                        bestLogit = logitsArr[v]
                        bestToken = v
                    }
                }

                tokens.add(bestToken)
                if (bestToken == CanonicalAutoregressiveDecoder.EOS_TOKEN_ID) break
            }
        }
        return tokens
    }

    fun decodeBeamWithMask(
        backend: DjlPytorchTrainingBackend,
        latinInput: String,
        baseManager: NDManager,
        beamWidth: Int = 3,
        maskBosVirama: Boolean,
        viramaId: Int
    ): List<String> {
        val srcEncoded = CanonicalStudentTokenizer.encodeSource(latinInput, maxLen = 64)
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        var beams = listOf(
            CanonicalAutoregressiveDecoder.BeamHypothesis(
                tokens = listOf(CanonicalAutoregressiveDecoder.BOS_TOKEN_ID),
                logProb = 0.0,
                isFinished = false
            )
        )

        val maxDecodeLen = minOf(32, latinInput.length + 6)
        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until maxDecodeLen) {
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

                    val output = backend.evaluateRaw(NDList(srcND, tgtND, srcMaskND, tgtMaskND))
                    val logitsND = output.head()
                    List(k) { b ->
                        logitsND.get(b.toLong(), (curLen - 1).toLong()).toFloatArray()
                    }
                }

                val nextCandidates = mutableListOf<CanonicalAutoregressiveDecoder.BeamHypothesis>()
                for (b in beams) {
                    if (b.isFinished) nextCandidates.add(b)
                }

                for (b in 0 until k) {
                    val beam = activeBeams[b]
                    val curTokens = beam.tokens
                    val logits = lastLogitsBatch[b]

                    val maskViramaAtThisStep = maskBosVirama && curTokens.size == 1
                    val logProbs = computeMaskedLogSoftmaxWithVirama(logits, maskViramaAtThisStep, viramaId)

                    for (vocabIdx in 0 until CanonicalAutoregressiveDecoder.VOCAB_SIZE) {
                        if (vocabIdx == CanonicalAutoregressiveDecoder.PAD_TOKEN_ID || vocabIdx == CanonicalAutoregressiveDecoder.BOS_TOKEN_ID) continue
                        if (maskViramaAtThisStep && vocabIdx == viramaId) continue

                        val tokLogProb = logProbs[vocabIdx]
                        val newLogProb = beam.logProb + tokLogProb
                        val isFinished = (vocabIdx == CanonicalAutoregressiveDecoder.EOS_TOKEN_ID)

                        nextCandidates.add(
                            CanonicalAutoregressiveDecoder.BeamHypothesis(
                                tokens = curTokens + listOf(vocabIdx),
                                logProb = newLogProb,
                                isFinished = isFinished
                            )
                        )
                    }
                }

                beams = nextCandidates.sortedWith(
                    compareByDescending<CanonicalAutoregressiveDecoder.BeamHypothesis> { it.score }
                        .thenByDescending { it.tokens.size }
                        .thenBy { it.tokens.joinToString(",") }
                ).take(beamWidth)
            }
        }

        return beams.map { beam ->
            CanonicalAutoregressiveDecoder.decodeTokensToString(beam.tokens)
        }
    }

    private data class DecodedRowResult(
        val greedyPred: String,
        val greedyTokens: List<Int>,
        val beamPreds: List<String>,
        val greedyCer: Double,
        val beamCer: Double,
        val greedyTop1Match: Boolean,
        val beamTop1Match: Boolean,
        val beamTop3Match: Boolean,
        val beamMrr: Double,
        val firstMismatchCategory: String?
    )

    fun executeAblation(rootDir: File) {
        println("==========================================================================")
        println("AERIS HINDI M7.5 DECODER-ONLY BOS VIRAMA ABLATION EXPERIMENT")
        println("Frozen Target: R0_H3750_REP_E @ UPDATE_3750")
        println("Dataset:       CANONICAL_DEV_519_ONLY")
        println("Comparing:     Variant A (Canonical Unchanged) vs Variant B (BOS Virama Masked)")
        println("==========================================================================")

        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        val devExamples = AmdDevEvaluator.loadDevSet(devFile)
        require(devExamples.size == 519) { "Expected exactly 519 DEV examples, found ${devExamples.size}" }

        val cpPath = File(rootDir, "training/checkpoints/horizon_3750_confirmation/R0_H3750_REP_E/checkpoint_step_3750/step_3750_checkpoint")
        require(cpPath.exists() || File("${cpPath.path}_model").exists()) {
            "Checkpoint not found at: ${cpPath.absolutePath}"
        }

        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, CanonicalAutoregressiveDecoder.PAD_TOKEN_ID)
        backend.loadResumeCheckpoint(cpPath)

        val targetVocab = CanonicalStudentTokenizer.targetVocab
        val targetMap = targetVocab.mapIndexed { idx, tok -> tok to idx }.toMap()
        val viramaTokenId = targetMap["्"] ?: 77
        require(viramaTokenId in 4..127) { "Virama token ID must be in valid vocab" }
        println("Virama Token ID verified: $viramaTokenId ('${targetVocab[viramaTokenId]}')")

        val manager = backend.rootManager

        fun runVariant(maskVirama: Boolean): Pair<VariantSummaryMetrics, List<DecodedRowResult>> {
            var greedyTop1 = 0
            var beamTop1 = 0
            var beamTop3 = 0
            var sumMrr = 0.0
            var totalGreedyDist = 0
            var totalBeamDist = 0
            var totalGoldCPs = 0

            var failedRows = 0
            var cVirama = 0
            var cConsonant = 0
            var cMatra = 0
            var cEos = 0
            var cOther = 0

            val results = mutableListOf<DecodedRowResult>()

            for (ex in devExamples) {
                val goldNorm = Normalizer.normalize(ex.expectedUnicode, Normalizer.Form.NFC)
                val goldCP = getCodePoints(goldNorm)
                totalGoldCPs += goldCP.size

                val tgtSeq = CanonicalStudentTokenizer.encodeTarget(ex.expectedUnicode, 64)
                val goldTokens = tgtSeq.tokenIds.take(tgtSeq.length)

                val greedyToks = decodeGreedyTokensWithMask(backend, ex.latinToken, manager, maskVirama, viramaTokenId)
                val greedyPred = CanonicalAutoregressiveDecoder.decodeTokensToString(greedyToks)
                val greedyCP = getCodePoints(greedyPred)
                val greedyDist = levenshteinCodePoints(greedyCP, goldCP)
                totalGreedyDist += greedyDist
                val greedyCer = greedyDist.toDouble() / maxOf(1, goldCP.size)

                val beamPreds = decodeBeamWithMask(backend, ex.latinToken, manager, 3, maskVirama, viramaTokenId)
                val beamTop1Pred = if (beamPreds.isNotEmpty()) beamPreds[0] else ""
                val beamTop1CP = getCodePoints(beamTop1Pred)
                val beamDist = levenshteinCodePoints(beamTop1CP, goldCP)
                totalBeamDist += beamDist
                val beamCer = beamDist.toDouble() / maxOf(1, goldCP.size)

                val isGreedyMatch = (greedyPred == goldNorm)
                if (isGreedyMatch) greedyTop1++

                val isBeamTop1Match = (beamTop1Pred == goldNorm)
                if (isBeamTop1Match) beamTop1++

                val beamTop3Exact = beamPreds.take(3).contains(goldNorm)
                if (beamTop3Exact) beamTop3++

                val matchRank = beamPreds.take(3).indexOfFirst { it == goldNorm }
                val beamMrr = if (matchRank >= 0) 1.0 / (matchRank + 1) else 0.0
                sumMrr += beamMrr

                var mismatchCat: String? = null
                if (!isGreedyMatch) {
                    failedRows++
                    var pMismatch = 1
                    val maxLen = maxOf(goldTokens.size, greedyToks.size)
                    for (step in 1 until maxLen) {
                        if (goldTokens.getOrNull(step) != greedyToks.getOrNull(step)) {
                            pMismatch = step
                            break
                        }
                    }
                    val pGold = goldTokens.getOrNull(pMismatch)
                    val pPred = greedyToks.getOrNull(pMismatch)
                    mismatchCat = classifyFirstMismatch(pGold, pPred, targetVocab)
                    when (mismatchCat) {
                        "VIRAMA" -> cVirama++
                        "CONSONANT" -> cConsonant++
                        "MATRA" -> cMatra++
                        "EOS" -> cEos++
                        else -> cOther++
                    }
                }

                results.add(
                    DecodedRowResult(
                        greedyPred = greedyPred,
                        greedyTokens = greedyToks,
                        beamPreds = beamPreds,
                        greedyCer = greedyCer,
                        beamCer = beamCer,
                        greedyTop1Match = isGreedyMatch,
                        beamTop1Match = isBeamTop1Match,
                        beamTop3Match = beamTop3Exact,
                        beamMrr = beamMrr,
                        firstMismatchCategory = mismatchCat
                    )
                )
            }

            val n = devExamples.size.toDouble()
            val summary = VariantSummaryMetrics(
                greedyTop1Matches = greedyTop1,
                greedyTop1Accuracy = greedyTop1 / n,
                beamTop1Matches = beamTop1,
                beamTop1Accuracy = beamTop1 / n,
                beamTop3ExactMatches = beamTop3,
                beamTop3Accuracy = beamTop3 / n,
                beamMrrAt3 = sumMrr / n,
                greedyCodePointCer = totalGreedyDist.toDouble() / totalGoldCPs.toDouble(),
                beamCodePointCer = totalBeamDist.toDouble() / totalGoldCPs.toDouble(),
                failedRowsCount = failedRows,
                firstMismatchVirama = cVirama,
                firstMismatchViramaPercent = if (failedRows > 0) (cVirama.toDouble() / failedRows) * 100.0 else 0.0,
                firstMismatchConsonant = cConsonant,
                firstMismatchConsonantPercent = if (failedRows > 0) (cConsonant.toDouble() / failedRows) * 100.0 else 0.0,
                firstMismatchMatra = cMatra,
                firstMismatchMatraPercent = if (failedRows > 0) (cMatra.toDouble() / failedRows) * 100.0 else 0.0,
                firstMismatchEos = cEos,
                firstMismatchEosPercent = if (failedRows > 0) (cEos.toDouble() / failedRows) * 100.0 else 0.0,
                firstMismatchOther = cOther,
                firstMismatchOtherPercent = if (failedRows > 0) (cOther.toDouble() / failedRows) * 100.0 else 0.0
            )

            return Pair(summary, results)
        }

        println("\nRunning Variant A (Canonical Unchanged)...")
        val (varA, resA) = runVariant(maskVirama = false)
        println("Variant A Done: Greedy Top1 = ${varA.greedyTop1Matches}, Beam Top1 = ${varA.beamTop1Matches}, Beam Top3 = ${varA.beamTop3ExactMatches}, CER = ${"%.4f".format(varA.greedyCodePointCer)}, Virama Mismatch = ${varA.firstMismatchVirama}")

        println("\nRunning Variant B (BOS Virama Masked)...")
        val (varB, resB) = runVariant(maskVirama = true)
        println("Variant B Done: Greedy Top1 = ${varB.greedyTop1Matches}, Beam Top1 = ${varB.beamTop1Matches}, Beam Top3 = ${varB.beamTop3ExactMatches}, CER = ${"%.4f".format(varB.greedyCodePointCer)}, Virama Mismatch = ${varB.firstMismatchVirama}")

        backend.close()

        // Detailed Comparison
        var changedCount = 0
        var fixedCount = 0
        var brokeCount = 0
        var rowsImproved = 0
        var rowsWorsened = 0
        var rowsUnchanged = 0

        val brokenList = mutableListOf<RowAblationComparison>()
        val fixedList = mutableListOf<RowAblationComparison>()

        for (i in 0 until 519) {
            val ex = devExamples[i]
            val rA = resA[i]
            val rB = resB[i]

            val changed = rA.greedyPred != rB.greedyPred
            if (changed) changedCount++

            val isFixed = (!rA.greedyTop1Match && rB.greedyTop1Match)
            val isBroken = (rA.greedyTop1Match && !rB.greedyTop1Match)

            if (isFixed) fixedCount++
            if (isBroken) brokeCount++

            val dCer = rB.greedyCer - rA.greedyCer
            if (dCer < -1e-6) {
                rowsImproved++
            } else if (dCer > 1e-6) {
                rowsWorsened++
            } else {
                rowsUnchanged++
            }

            val comp = RowAblationComparison(
                rowId = ex.index,
                latinInput = ex.latinToken,
                goldDevanagari = ex.expectedUnicode,
                variantAGreedy = rA.greedyPred,
                variantBGreedy = rB.greedyPred,
                variantAGreedyExact = rA.greedyTop1Match,
                variantBGreedyExact = rB.greedyTop1Match,
                variantAGreedyCer = rA.greedyCer,
                variantBGreedyCer = rB.greedyCer,
                deltaCer = dCer,
                variantABeamTop3 = rA.beamPreds,
                variantBBeamTop3 = rB.beamPreds,
                outputChanged = changed,
                isFixed = isFixed,
                isBroken = isBroken
            )

            if (isBroken) brokenList.add(comp)
            if (isFixed) fixedList.add(comp)
        }

        // Decision logic
        val meaningfulGain = (varB.greedyTop1Matches > varA.greedyTop1Matches || varB.beamTop1Matches > varA.beamTop1Matches) && varB.greedyCodePointCer <= varA.greedyCodePointCer
        val noSevereRegression = brokeCount == 0 || (fixedCount >= 3 * brokeCount && varB.greedyCodePointCer < varA.greedyCodePointCer)

        val decision = if (meaningfulGain && noSevereRegression) "ACCEPT" else "REJECT"
        val rationale = "Greedy Top-1 changed from ${varA.greedyTop1Matches} to ${varB.greedyTop1Matches} (delta = ${varB.greedyTop1Matches - varA.greedyTop1Matches}), Beam Top-1 from ${varA.beamTop1Matches} to ${varB.beamTop1Matches} (delta = ${varB.beamTop1Matches - varA.beamTop1Matches}), Beam Top-3 from ${varA.beamTop3ExactMatches} to ${varB.beamTop3ExactMatches} (delta = ${varB.beamTop3ExactMatches - varA.beamTop3ExactMatches}). Greedy CER moved from ${"%.4f".format(varA.greedyCodePointCer)} to ${"%.4f".format(varB.greedyCodePointCer)}. First-mismatch Viramas reduced from ${varA.firstMismatchVirama} to ${varB.firstMismatchVirama} (delta = ${varB.firstMismatchVirama - varA.firstMismatchVirama}). Fixed $fixedCount previously failed rows; broke $brokeCount previously exact rows."

        val report = BosViramaAblationReport(
            reportSchemaVersion = "1.0.0",
            generatedAt = Instant.now().toString(),
            modelCheckpoint = "R0_H3750_REP_E @ UPDATE_3750",
            dataset = "CANONICAL_DEV_519_ONLY",
            totalDevExamples = 519,
            viramaTokenId = viramaTokenId,
            viramaCharacter = "्",
            variantA = varA,
            variantB = varB,
            bosViramaMaskChangedOutputCount = changedCount,
            bosViramaMaskFixedExactCount = fixedCount,
            bosViramaMaskBrokePreviousExactCount = brokeCount,
            rowsImproved = rowsImproved,
            rowsImprovedPercent = (rowsImproved.toDouble() / 519) * 100.0,
            rowsWorsened = rowsWorsened,
            rowsWorsenedPercent = (rowsWorsened.toDouble() / 519) * 100.0,
            rowsUnchanged = rowsUnchanged,
            rowsUnchangedPercent = (rowsUnchanged.toDouble() / 519) * 100.0,
            brokenExactRows = brokenList,
            fixedExactRows = fixedList,
            bosViramaConstraintDecision = decision,
            decisionRationale = rationale,
            governanceLedger = mapOf(
                "FROZEN_MODEL" to "R0_H3750_REP_E @ UPDATE_3750",
                "EVALUATION_DATASET" to "CANONICAL_DEV_519_ONLY",
                "REALWORLD_309_ACCESS_COUNT" to "0",
                "FINAL_HOLDOUT_V1_ACCESS_COUNT" to "0",
                "ZERO_PYTHON_IN_ABLATION" to "TRUE"
            )
        )

        val reportFile = File(rootDir, "training/HINDI_M75_UPDATE3750_BOS_VIRAMA_DECODER_ABLATION.json")
        reportFile.parentFile.mkdirs()
        reportFile.writeText(json.encodeToString(report))

        println("\n" + "=".repeat(74))
        println("AERIS HINDI M7.5 BOS VIRAMA DECODER ABLATION COMPLETE!")
        println("Report written to: ${reportFile.absolutePath}")
        println("GREEDY_TOP1:     Variant A = ${varA.greedyTop1Matches}/519 | Variant B = ${varB.greedyTop1Matches}/519 (Delta = ${varB.greedyTop1Matches - varA.greedyTop1Matches})")
        println("BEAM_TOP1:       Variant A = ${varA.beamTop1Matches}/519 | Variant B = ${varB.beamTop1Matches}/519 (Delta = ${varB.beamTop1Matches - varA.beamTop1Matches})")
        println("BEAM_TOP3:       Variant A = ${varA.beamTop3ExactMatches}/519 | Variant B = ${varB.beamTop3ExactMatches}/519 (Delta = ${varB.beamTop3ExactMatches - varA.beamTop3ExactMatches})")
        println("BEAM_MRR@3:      Variant A = ${"%.4f".format(varA.beamMrrAt3)} | Variant B = ${"%.4f".format(varB.beamMrrAt3)}")
        println("GREEDY_CER:      Variant A = ${"%.4f".format(varA.greedyCodePointCer)} | Variant B = ${"%.4f".format(varB.greedyCodePointCer)}")
        println("BEAM_CER:        Variant A = ${"%.4f".format(varA.beamCodePointCer)} | Variant B = ${"%.4f".format(varB.beamCodePointCer)}")
        println("VIRAMA_MISMATCH: Variant A = ${varA.firstMismatchVirama} (${"%.2f".format(varA.firstMismatchViramaPercent)}%) | Variant B = ${varB.firstMismatchVirama} (${"%.2f".format(varB.firstMismatchViramaPercent)}%)")
        println("CONSONANT_MISMATCH: Variant A = ${varA.firstMismatchConsonant} | Variant B = ${varB.firstMismatchConsonant}")
        println("MATRA_MISMATCH:  Variant A = ${varA.firstMismatchMatra} | Variant B = ${varB.firstMismatchMatra}")
        println("EOS_MISMATCH:    Variant A = ${varA.firstMismatchEos} | Variant B = ${varB.firstMismatchEos}")
        println("BOS_VIRAMA_MASK_CHANGED_OUTPUT_COUNT:        $changedCount")
        println("BOS_VIRAMA_MASK_FIXED_EXACT_COUNT:          $fixedCount")
        println("BOS_VIRAMA_MASK_BROKE_PREVIOUS_EXACT_COUNT: $brokeCount")
        println("ROWS_IMPROVED: $rowsImproved / 519 (${"%.2f".format((rowsImproved.toDouble() / 519) * 100.0)}%)")
        println("ROWS_WORSENED: $rowsWorsened / 519 (${"%.2f".format((rowsWorsened.toDouble() / 519) * 100.0)}%)")
        println("ROWS_UNCHANGED: $rowsUnchanged / 519 (${"%.2f".format((rowsUnchanged.toDouble() / 519) * 100.0)}%)")
        println("FINAL_DECISION: BOS_VIRAMA_CONSTRAINT = $decision")
        println("=".repeat(74))

        if (brokenList.isNotEmpty()) {
            println("\n>>> REGRESSIONS: ROWS WHERE VARIANT B BROKE AN EXACT VARIANT A PREDICTION <<<")
            for (brk in brokenList) {
                println("  [Row #${brk.rowId}] '${brk.latinInput}' -> Gold: '${brk.goldDevanagari}' | A: '${brk.variantAGreedy}' (EXACT) | B: '${brk.variantBGreedy}' (CER = ${brk.variantBGreedyCer})")
            }
        } else {
            println("\n>>> ZERO REGRESSIONS: Variant B broke ZERO exact Variant-A predictions! <<<")
        }

        if (fixedList.isNotEmpty()) {
            println("\n>>> FIXES: ROWS WHERE VARIANT B FIXED PREVIOUSLY FAILED PREDICTION <<<")
            for (fx in fixedList.take(20)) {
                println("  [Row #${fx.rowId}] '${fx.latinInput}' -> Gold: '${fx.goldDevanagari}' | A: '${fx.variantAGreedy}' (CER=${"%.2f".format(fx.variantAGreedyCer)}) | B: '${fx.variantBGreedy}' (EXACT)")
            }
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        executeAblation(rootDir)
    }
}
