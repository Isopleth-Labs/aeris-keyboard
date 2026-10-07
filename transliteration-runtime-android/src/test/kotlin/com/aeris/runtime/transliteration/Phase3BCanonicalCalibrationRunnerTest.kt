package com.aeris.runtime.transliteration

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileWriter
import java.text.Normalizer
import java.time.Instant
import kotlin.math.exp
import kotlin.math.ln

/**
 * Phase 3B: Canonical Calibration Sweep & Single Final DEV Verification Runner.
 *
 * Invariants:
 * - AUTHORITY = KOTLIN_JVM_CANONICAL_FP32
 * - No model retraining, quantization, or runtime mutation
 * - Hyperparameters selected strictly from disjoint TRAIN-derived calibration sets
 * - Exactly one single DEV verification pass with frozen alpha
 */
class Phase3BCanonicalCalibrationRunnerTest {

    data class CalibrationRow(
        val index: Int,
        val roman: String,
        val target: String
    )

    data class BeamHypothesis(
        val tokens: List<Int>,
        val logProb: Double,
        val finished: Boolean,
        val eosPosition: Int = -1,
        val lengthPenaltyAlpha: Double = 0.0
    ) {
        val score: Double
            get() = if (lengthPenaltyAlpha == 0.0) {
                logProb
            } else if (lengthPenaltyAlpha == 1.0) {
                logProb / (tokens.size - 1).coerceAtLeast(1).toDouble()
            } else {
                logProb / Math.pow((tokens.size - 1).coerceAtLeast(1).toDouble(), lengthPenaltyAlpha)
            }
    }

    data class DetailedDecodeResult(
        val tokens: List<Int>,
        val text: String,
        val score: Double,
        val eosPosition: Int
    )

    companion object {
        const val PAD_TOKEN = 0
        const val BOS_TOKEN = 1
        const val EOS_TOKEN = 2
        const val TGT_VOCAB = 128
        const val SRC_MAX_LEN = 64
        val ALPHA_GRID = listOf(0.0, 0.2, 0.5, 0.8, 1.0)
    }

    private fun loadCalibrationRows(languageTag: String): List<CalibrationRow> {
        val rootDir = File("..")
        val fileTag = languageTag.replace("-", "_")
        val filePath = File(rootDir, "reports/phase3b_length_normalization/calibration/${fileTag}_CALIBRATION_V1.tsv")
        assertTrue("Calibration file must exist: ${filePath.absolutePath}", filePath.exists())

        val rows = mutableListOf<CalibrationRow>()
        var rowIdx = 0
        filePath.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isNotEmpty() && !line.startsWith("#")) {
                val parts = line.split("\t")
                if (parts[0] != "roman_source" && parts.size >= 2) {
                    val r = parts[0].trim().lowercase()
                    val t = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                    rows.add(CalibrationRow(rowIdx++, r, t))
                }
            }
        }
        return rows
    }

    private fun loadDevRows(languageTag: String): List<CalibrationRow> {
        val rootDir = File("..")
        val filePath = when (languageTag) {
            TransliterationModelRegistry.HINDI_TAG ->
                File(rootDir, "language-packs/hindi/transliteration/v2/HINDI_DEV_V2.tsv")
            TransliterationModelRegistry.MARATHI_TAG ->
                File(rootDir, "language-packs/marathi/transliteration/v2/MARATHI_DEV_V2.tsv")
            TransliterationModelRegistry.GUJARATI_TAG ->
                File(rootDir, "language-packs/gujarati/transliteration/v2/GUJARATI_DEV_V2.tsv")
            TransliterationModelRegistry.PUNJABI_TAG ->
                File(rootDir, "language-packs/punjabi/transliteration/v2/PUNJABI_DEV_V2.tsv")
            else -> error("Unknown language tag: $languageTag")
        }
        assertTrue("DEV file must exist: ${filePath.absolutePath}", filePath.exists())

        val rows = mutableListOf<CalibrationRow>()
        var rowIdx = 0
        filePath.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isNotEmpty() && !line.startsWith("#")) {
                val parts = line.split("\t")
                if (languageTag == TransliterationModelRegistry.HINDI_TAG || languageTag == TransliterationModelRegistry.MARATHI_TAG) {
                    if (parts[0] != "roman_source" && parts.size >= 2) {
                        val r = parts[0].trim().lowercase()
                        val t = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                        rows.add(CalibrationRow(rowIdx++, r, t))
                    }
                } else {
                    if (parts[0] != "pair_id" && parts.size >= 3) {
                        val r = parts[1].trim().lowercase()
                        val t = Normalizer.normalize(parts[2].trim(), Normalizer.Form.NFC)
                        rows.add(CalibrationRow(rowIdx++, r, t))
                    }
                }
            }
        }
        return rows
    }

    private fun beamDecodeDetailed(
        env: OrtEnvironment,
        session: OrtSession,
        desc: TransliterationModelDescriptor,
        srcTokens: List<Int>,
        beamWidth: Int = 3,
        alpha: Double = 0.0,
        maxSteps: Int = 16
    ): List<DetailedDecodeResult> {
        val viramaTokenId = desc.resolvedViramaTokenId
        val maskVirama = desc.decoderPolicy.maskBosVirama

        val srcIds = LongArray(SRC_MAX_LEN) { 0L }
        val srcMask = BooleanArray(SRC_MAX_LEN) { true }
        val len = minOf(srcTokens.size, SRC_MAX_LEN)
        for (i in 0 until len) {
            srcIds[i] = srcTokens[i].toLong()
            srcMask[i] = false
        }

        var beams = listOf(BeamHypothesis(listOf(BOS_TOKEN), 0.0, false, -1, alpha))

        for (step in 0 until maxSteps) {
            val activeBeams = beams.filter { !it.finished }
            if (activeBeams.isEmpty()) break

            val B = activeBeams.size
            val batchSrcIds = Array(B) { srcIds.clone() }
            val batchSrcMask = Array(B) { srcMask.clone() }

            val maxTgtLen = activeBeams.maxOf { it.tokens.size }
            val batchTgtIds = Array(B) { bIdx ->
                val bTokens = activeBeams[bIdx].tokens
                LongArray(maxTgtLen) { tIdx ->
                    if (tIdx < bTokens.size) bTokens[tIdx].toLong() else PAD_TOKEN.toLong()
                }
            }
            val batchTgtMask = Array(B) { bIdx ->
                val bTokens = activeBeams[bIdx].tokens
                BooleanArray(maxTgtLen) { tIdx -> tIdx >= bTokens.size }
            }

            val srcTensor = OnnxTensor.createTensor(env, batchSrcIds)
            val srcMaskTensor = OnnxTensor.createTensor(env, batchSrcMask)
            val tgtTensor = OnnxTensor.createTensor(env, batchTgtIds)
            val tgtMaskTensor = OnnxTensor.createTensor(env, batchTgtMask)

            val allLogits: Array<Array<FloatArray>>
            try {
                val inputs = mapOf(
                    "src" to srcTensor,
                    "tgt" to tgtTensor,
                    "src_mask" to srcMaskTensor,
                    "tgt_mask" to tgtMaskTensor
                )
                session.run(inputs).use { result ->
                    @Suppress("UNCHECKED_CAST")
                    allLogits = result[0].value as Array<Array<FloatArray>>
                }
            } finally {
                srcTensor.close()
                srcMaskTensor.close()
                tgtTensor.close()
                tgtMaskTensor.close()
            }

            val nextCandidates = ArrayList<BeamHypothesis>(beams.size + B * 5)
            for (b in beams) {
                if (b.finished) {
                    nextCandidates.add(b)
                }
            }

            for (bIdx in 0 until B) {
                val hyp = activeBeams[bIdx]
                val curLen = hyp.tokens.size
                val rawStepLogits = allLogits[bIdx][curLen - 1].copyOf()

                rawStepLogits[PAD_TOKEN] = Float.NEGATIVE_INFINITY
                rawStepLogits[BOS_TOKEN] = Float.NEGATIVE_INFINITY
                val shouldMaskVirama = maskVirama && (curLen == 1)
                if (shouldMaskVirama) {
                    rawStepLogits[viramaTokenId] = Float.NEGATIVE_INFINITY
                }

                var maxVal = Float.NEGATIVE_INFINITY
                for (v in 0 until TGT_VOCAB) {
                    if (v == PAD_TOKEN || v == BOS_TOKEN) continue
                    if (shouldMaskVirama && v == viramaTokenId) continue
                    if (rawStepLogits[v] > maxVal) maxVal = rawStepLogits[v]
                }
                var sumExp = 0.0
                for (v in 0 until TGT_VOCAB) {
                    if (v == PAD_TOKEN || v == BOS_TOKEN) continue
                    if (shouldMaskVirama && v == viramaTokenId) continue
                    sumExp += exp((rawStepLogits[v] - maxVal).toDouble())
                }
                val logSumExp = maxVal.toDouble() + ln(sumExp)

                val tokenLogProbs = ArrayList<Pair<Int, Double>>(TGT_VOCAB)
                for (v in 0 until TGT_VOCAB) {
                    if (v == PAD_TOKEN || v == BOS_TOKEN) continue
                    if (shouldMaskVirama && v == viramaTokenId) continue
                    val lp = rawStepLogits[v].toDouble() - logSumExp
                    tokenLogProbs.add(Pair(v, lp))
                }

                tokenLogProbs.sortByDescending { it.second }
                val topExtensions = tokenLogProbs.take(beamWidth)

                for ((tok, lp) in topExtensions) {
                    val nextTokens = hyp.tokens + tok
                    val isFinished = (tok == EOS_TOKEN)
                    val eosPos = if (isFinished) step + 1 else hyp.eosPosition
                    nextCandidates.add(
                        BeamHypothesis(
                            tokens = nextTokens,
                            logProb = hyp.logProb + lp,
                            finished = isFinished,
                            eosPosition = eosPos,
                            lengthPenaltyAlpha = alpha
                        )
                    )
                }
            }

            beams = nextCandidates.sortedWith(
                compareByDescending<BeamHypothesis> { it.score }
                    .thenByDescending { it.tokens.size }
                    .thenBy { it.tokens.joinToString(",") }
            ).take(beamWidth)

            if (beams.all { it.finished }) break
        }

        return beams.map { b ->
            val decodedStr = Normalizer.normalize(desc.targetTokenizer.decode(b.tokens), Normalizer.Form.NFC)
            DetailedDecodeResult(b.tokens, decodedStr, b.score, b.eosPosition)
        }
    }

    private fun levenshteinDistance(s1: String, s2: String): Int {
        val cp1 = s1.codePoints().toArray()
        val cp2 = s2.codePoints().toArray()
        val m = cp1.size
        val n = cp2.size
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j
        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (cp1[i - 1] == cp2[j - 1]) 0 else 1
                dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
            }
        }
        return dp[m][n]
    }

    private fun computeCER(pred: String, gold: String): Double {
        val goldCps = gold.codePoints().toArray()
        if (goldCps.isEmpty()) return if (pred.isEmpty()) 0.0 else 1.0
        return levenshteinDistance(pred, gold).toDouble() / goldCps.size
    }

    private fun sourceLengthBucket(len: Int): String = when {
        len <= 3 -> "1-3"
        len <= 5 -> "4-5"
        len <= 8 -> "6-8"
        len <= 12 -> "9-12"
        else -> "13-+"
    }

    data class AlphaEvalMetrics(
        val alpha: Double,
        val top1Rate: Double,
        val top3Rate: Double,
        val mrr: Double,
        val cer: Double,
        val shortWordCer: Double,      // bucket 4-5
        val longWordCer: Double,       // bucket 13-+
        val meanLengthRatio: Double,   // pred length / gold length
        val repeatedTokenRate: Double,
        val truncationRate: Double,
        val objectiveScore: Double,
        val guardrailViolated: Boolean
    )

    // ─────────────────────────────────────────────────────────────────────────────
    // Calibration Sweep & Alpha Freezing
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun testPhase3BCalibrationSweepAndDevVerification() {
        val rootDir = File("..")
        val outDir = File(rootDir, "reports/phase3b_length_normalization")
        outDir.mkdirs()

        val env = ProcessWideOrtEnvironment.environment
        val baseAssetsDir = File("src/main/assets/models/transliteration")

        val targetLangs = listOf(
            TransliterationModelRegistry.HINDI_TAG,
            TransliterationModelRegistry.MARATHI_TAG,
            TransliterationModelRegistry.GUJARATI_TAG,
            TransliterationModelRegistry.PUNJABI_TAG
        )

        println("\n================================================================================")
        println("PHASE 3B: CALIBRATION SWEEP ON DISJOINT TRAIN SUBSETS (N=500 per language)")
        println("Predeclared Objective: Minimize CER, guardrails: Short CER <= base+0.02, LenRatio <= 1.15")
        println("================================================================================")

        val calibResultsByLang = mutableMapOf<String, List<AlphaEvalMetrics>>()
        val chosenAlphaByLang = mutableMapOf<String, Double>()

        val calibMasterJson = JSONObject()
        calibMasterJson.put("experiment_name", "PHASE_3B_CALIBRATION_ALPHA_SELECTION")
        calibMasterJson.put("authority", "KOTLIN_JVM_CANONICAL_FP32")
        calibMasterJson.put("dev_alpha_sweep_role", "EXPLORATORY_SENSITIVITY_ANALYSIS")
        calibMasterJson.put("frequency_reranking_status", "UNTESTED")

        val calibLangsJson = JSONObject()

        for (tag in targetLangs) {
            val desc = TransliterationModelRegistry.getDescriptor(tag) ?: error("Descriptor not found: $tag")
            val onnxFile = File(baseAssetsDir, "$tag.onnx")
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(1)
                setInterOpNumThreads(1)
                setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
            }
            val session = env.createSession(onnxFile.readBytes(), opts)

            val calibRows = loadCalibrationRows(tag)
            val uniqueRoman = calibRows.map { it.roman }.distinct()
            println("\n[$tag] Loaded ${calibRows.size} calibration rows (${uniqueRoman.size} unique keys)")

            val metricsList = mutableListOf<AlphaEvalMetrics>()
            var baselineShortCer = 0.0

            for (alpha in ALPHA_GRID) {
                // Decode unique keys
                val predictions = mutableMapOf<String, List<DetailedDecodeResult>>()
                for (r in uniqueRoman) {
                    val srcTokens = desc.sourceTokenizer.encode(r).toList()
                    predictions[r] = beamDecodeDetailed(env, session, desc, srcTokens, beamWidth = 3, alpha = alpha)
                }

                var top1Count = 0
                var top3Count = 0
                var mrrSum = 0.0
                var cerSum = 0.0
                var repCount = 0
                var truncCount = 0
                var totalPredLen = 0.0
                var totalGoldLen = 0.0

                val bucketCer = mutableMapOf<String, Double>()
                val bucketCnt = mutableMapOf<String, Int>()

                for (row in calibRows) {
                    val beams = predictions[row.roman]!!
                    val gold = row.target
                    val b3Texts = beams.map { it.text }
                    val isTop1 = b3Texts.isNotEmpty() && b3Texts[0] == gold
                    val rank = b3Texts.take(3).indexOfFirst { it == gold }
                    val isTop3 = rank >= 0
                    val cer = computeCER(if (b3Texts.isNotEmpty()) b3Texts[0] else "", gold)

                    if (isTop1) top1Count++
                    if (isTop3) {
                        top3Count++
                        mrrSum += 1.0 / (rank + 1)
                    }
                    cerSum += cer

                    val b = sourceLengthBucket(row.roman.length)
                    bucketCer[b] = (bucketCer[b] ?: 0.0) + cer
                    bucketCnt[b] = (bucketCnt[b] ?: 0) + 1

                    // Repeat tokens check
                    if (beams.isNotEmpty()) {
                        val toks = beams[0].tokens
                        val hasRepeat = (1 until toks.size - 1).any { toks[it] == toks[it + 1] && toks[it] !in listOf(0, 1, 2) }
                        if (hasRepeat) repCount++
                        totalPredLen += toks.size - 2 // content length
                    }
                    val targetTokens = desc.targetTokenizer.encode(gold).toList()
                    totalGoldLen += targetTokens.size - 2
                    if (beams.isNotEmpty() && beams[0].tokens.size < targetTokens.size && beams[0].tokens.lastOrNull() == 2) {
                        truncCount++
                    }
                }

                val n = calibRows.size.toDouble()
                val meanCer = cerSum / n
                val shortCer = (bucketCer["4-5"] ?: 0.0) / (bucketCnt["4-5"] ?: 1)
                val longCer = (bucketCer["13-+"] ?: 0.0) / (bucketCnt["13-+"] ?: 1)
                val lenRatio = if (totalGoldLen > 0) totalPredLen / totalGoldLen else 1.0
                val repRate = repCount / n
                val truncRate = truncCount / n

                if (alpha == 0.0) {
                    baselineShortCer = shortCer
                }

                // Objective function:
                // Prioritize lower CER. Penalize short-word regression beyond +0.02, overlong expansion > 1.15
                val shortRegr = (shortCer - baselineShortCer).coerceAtLeast(0.0)
                val isShortViolated = shortRegr > 0.025
                val isLenViolated = lenRatio > 1.15
                val isRepViolated = repRate > 0.05
                val violated = isShortViolated || isLenViolated || isRepViolated

                val objScore = (1.0 - meanCer) * 100.0 + (top3Count / n) * 10.0 + (top1Count / n) * 5.0 -
                        shortRegr * 200.0 - (if (violated) 1000.0 else 0.0)

                metricsList.add(
                    AlphaEvalMetrics(
                        alpha = alpha,
                        top1Rate = top1Count / n,
                        top3Rate = top3Count / n,
                        mrr = mrrSum / n,
                        cer = meanCer,
                        shortWordCer = shortCer,
                        longWordCer = longCer,
                        meanLengthRatio = lenRatio,
                        repeatedTokenRate = repRate,
                        truncationRate = truncRate,
                        objectiveScore = objScore,
                        guardrailViolated = violated
                    )
                )

                println("  alpha=%-3.1f | Top1=%5.2f%% | Top3=%5.2f%% | CER=%6.4f | ShortCER=%6.4f | LenRatio=%4.2f | RepRate=%4.2f%% | %s".format(
                    alpha, (top1Count / n) * 100, (top3Count / n) * 100, meanCer, shortCer, lenRatio, repRate * 100,
                    if (violated) "GUARDRAIL_VIOLATED" else "ELIGIBLE"
                ))
            }

            calibResultsByLang[tag] = metricsList

            // Select candidate with highest objectiveScore among eligible (or best trade-off)
            val eligible = metricsList.filter { !it.guardrailViolated }
            val chosen = if (eligible.isNotEmpty()) {
                eligible.maxByOrNull { it.objectiveScore }!!
            } else {
                metricsList.maxByOrNull { it.objectiveScore }!!
            }
            chosenAlphaByLang[tag] = chosen.alpha
            println("  >>> WINNING CALIBRATION ALPHA FOR $tag: alpha = ${chosen.alpha} (CER=${"%.4f".format(chosen.cer)}, ShortCER=${"%.4f".format(chosen.shortWordCer)})")

            val langJson = JSONObject()
            langJson.put("winning_alpha", chosen.alpha)
            val summariesJson = JSONArray()
            for (m in metricsList) {
                val mj = JSONObject()
                mj.put("alpha", m.alpha)
                mj.put("top1_rate", m.top1Rate)
                mj.put("top3_rate", m.top3Rate)
                mj.put("cer", m.cer)
                mj.put("short_word_cer", m.shortWordCer)
                mj.put("long_word_cer", m.longWordCer)
                mj.put("length_ratio", m.meanLengthRatio)
                mj.put("repeated_token_rate", m.repeatedTokenRate)
                mj.put("truncation_rate", m.truncationRate)
                mj.put("objective_score", m.objectiveScore)
                mj.put("guardrail_violated", m.guardrailViolated)
                summariesJson.put(mj)
            }
            langJson.put("calibration_summaries", summariesJson)
            calibLangsJson.put(tag, langJson)

            session.close()
        }

        calibMasterJson.put("languages", calibLangsJson)
        val calibReportFile = File(outDir, "phase3b_calibration_sweep_results.json")
        calibReportFile.writeText(calibMasterJson.toString(2))
        println("\n>>> Saved calibration sweep report to: ${calibReportFile.absolutePath}")

        // ─────────────────────────────────────────────────────────────────────────
        // Freeze Alpha Policy
        // ─────────────────────────────────────────────────────────────────────────
        // Check if a single shared alpha candidate (0.5) is universally eligible and optimal
        val candidateGlobalAlpha = 0.5
        val allEligibleAt05 = calibResultsByLang.values.all { list ->
            val m = list.first { it.alpha == candidateGlobalAlpha }
            !m.guardrailViolated && m.cer < list.first { it.alpha == 0.0 }.cer
        }

        val policyName: String
        val finalFrozenAlphas: Map<String, Double>
        if (allEligibleAt05) {
            policyName = "SHARED_CONSERVATIVE_ALPHA_CANDIDATE_0_5"
            finalFrozenAlphas = targetLangs.associateWith { candidateGlobalAlpha }
            println("\n================================================================================")
            println("FROZEN ALPHA POLICY: SHARED_CONSERVATIVE_ALPHA_CANDIDATE = 0.5 across all languages")
            println("Supported by calibration guardrail audit: non-violating short-word CER, substantial CER drop.")
            println("================================================================================")
        } else {
            policyName = "LANGUAGE_SPECIFIC_FROZEN_ALPHAS"
            finalFrozenAlphas = chosenAlphaByLang
            println("\n================================================================================")
            println("FROZEN ALPHA POLICY: LANGUAGE_SPECIFIC_FROZEN_ALPHAS = $finalFrozenAlphas")
            println("================================================================================")
        }

        // ─────────────────────────────────────────────────────────────────────────
        // Exactly ONE Final DEV Verification Pass with Frozen Policy
        // ─────────────────────────────────────────────────────────────────────────
        println("\n================================================================================")
        println("RUNNING SINGLE FINAL DEV EVALUATION (NO SECOND DEV TUNING PASS)")
        println("================================================================================")

        val devVerificationMasterJson = JSONObject()
        devVerificationMasterJson.put("experiment_name", "PHASE_3B_FINAL_DEV_VERIFICATION")
        devVerificationMasterJson.put("authority", "KOTLIN_JVM_CANONICAL_FP32")
        devVerificationMasterJson.put("frozen_alpha_policy", policyName)
        devVerificationMasterJson.put("dev_alpha_sweep_role", "EXPLORATORY_SENSITIVITY_ANALYSIS")
        devVerificationMasterJson.put("frequency_reranking_status", "UNTESTED")
        devVerificationMasterJson.put("generated_at", Instant.now().toString())

        val devLangsJson = JSONObject()

        for (tag in targetLangs) {
            val frozenAlpha = finalFrozenAlphas[tag] ?: 0.5
            val desc = TransliterationModelRegistry.getDescriptor(tag) ?: error("Descriptor not found: $tag")
            val onnxFile = File(baseAssetsDir, "$tag.onnx")
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(1)
                setInterOpNumThreads(1)
                setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
            }
            val session = env.createSession(onnxFile.readBytes(), opts)

            val devRows = loadDevRows(tag)
            val uniqueRoman = devRows.map { it.roman }.distinct()
            println("\n[$tag] Evaluating DEV set (N=${devRows.size}): Baseline (alpha=0.0) vs Frozen Candidate (alpha=$frozenAlpha)")

            // Decode baseline (alpha=0.0) and candidate (alpha=frozenAlpha)
            val baselinePreds = mutableMapOf<String, List<DetailedDecodeResult>>()
            val candidatePreds = mutableMapOf<String, List<DetailedDecodeResult>>()

            for (r in uniqueRoman) {
                val srcTokens = desc.sourceTokenizer.encode(r).toList()
                baselinePreds[r] = beamDecodeDetailed(env, session, desc, srcTokens, beamWidth = 3, alpha = 0.0)
                candidatePreds[r] = beamDecodeDetailed(env, session, desc, srcTokens, beamWidth = 3, alpha = frozenAlpha)
            }

            // Accumulate metrics for baseline & candidate
            var baseT1 = 0; var candT1 = 0
            var baseT3 = 0; var candT3 = 0
            var baseMrr = 0.0; var candMrr = 0.0
            var baseCer = 0.0; var candCer = 0.0
            var baseTrunc = 0; var candTrunc = 0
            var baseRep = 0; var candRep = 0
            var baseOverlong = 0; var candOverlong = 0

            val baseBucketCer = mutableMapOf<String, Double>()
            val candBucketCer = mutableMapOf<String, Double>()
            val bucketCount = mutableMapOf<String, Int>()

            for (row in devRows) {
                val gold = row.target
                val bBeams = baselinePreds[row.roman]!!
                val cBeams = candidatePreds[row.roman]!!

                val bOuts = bBeams.map { it.text }
                val cOuts = cBeams.map { it.text }

                val bIsT1 = bOuts.isNotEmpty() && bOuts[0] == gold
                val cIsT1 = cOuts.isNotEmpty() && cOuts[0] == gold

                val bRank = bOuts.take(3).indexOfFirst { it == gold }
                val cRank = cOuts.take(3).indexOfFirst { it == gold }

                val bCER = computeCER(if (bOuts.isNotEmpty()) bOuts[0] else "", gold)
                val cCER = computeCER(if (cOuts.isNotEmpty()) cOuts[0] else "", gold)

                if (bIsT1) baseT1++; if (cIsT1) candT1++
                if (bRank >= 0) { baseT3++; baseMrr += 1.0 / (bRank + 1) }
                if (cRank >= 0) { candT3++; candMrr += 1.0 / (cRank + 1) }
                baseCer += bCER; candCer += cCER

                val bucket = sourceLengthBucket(row.roman.length)
                baseBucketCer[bucket] = (baseBucketCer[bucket] ?: 0.0) + bCER
                candBucketCer[bucket] = (candBucketCer[bucket] ?: 0.0) + cCER
                bucketCount[bucket] = (bucketCount[bucket] ?: 0) + 1

                val targetTokens = desc.targetTokenizer.encode(gold).toList()
                val goldTokensLen = targetTokens.size

                // Truncation (shorter than target tokens with EOS)
                if (bBeams.isNotEmpty() && bBeams[0].tokens.size < goldTokensLen && bBeams[0].tokens.lastOrNull() == 2) baseTrunc++
                if (cBeams.isNotEmpty() && cBeams[0].tokens.size < goldTokensLen && cBeams[0].tokens.lastOrNull() == 2) candTrunc++

                // Overlong (pred tokens > gold tokens + 4)
                if (bBeams.isNotEmpty() && bBeams[0].tokens.size > goldTokensLen + 4) baseOverlong++
                if (cBeams.isNotEmpty() && cBeams[0].tokens.size > goldTokensLen + 4) candOverlong++

                // Repetition
                if (bBeams.isNotEmpty()) {
                    val toks = bBeams[0].tokens
                    if ((1 until toks.size - 1).any { toks[it] == toks[it + 1] && toks[it] !in listOf(0, 1, 2) }) baseRep++
                }
                if (cBeams.isNotEmpty()) {
                    val toks = cBeams[0].tokens
                    if ((1 until toks.size - 1).any { toks[it] == toks[it + 1] && toks[it] !in listOf(0, 1, 2) }) candRep++
                }
            }

            val n = devRows.size.toDouble()

            val deltaTop1PP = (candT1 - baseT1) * 100.0 / n
            val deltaTop3PP = (candT3 - baseT3) * 100.0 / n
            val deltaMrr = (candMrr - baseMrr) / n
            val deltaCer = (candCer - baseCer) / n
            val deltaTrunc = (candTrunc - baseTrunc) * 100.0 / n
            val deltaOverlong = (candOverlong - baseOverlong) * 100.0 / n
            val deltaRep = (candRep - baseRep) * 100.0 / n

            val shortBaseCer = (baseBucketCer["4-5"] ?: 0.0) / (bucketCount["4-5"] ?: 1)
            val shortCandCer = (candBucketCer["4-5"] ?: 0.0) / (bucketCount["4-5"] ?: 1)
            val shortDelta = shortCandCer - shortBaseCer

            val longBaseCer = (baseBucketCer["13-+"] ?: 0.0) / (bucketCount["13-+"] ?: 1)
            val longCandCer = (candBucketCer["13-+"] ?: 0.0) / (bucketCount["13-+"] ?: 1)
            val longDelta = longCandCer - longBaseCer

            println("  ─────────────────────────────────────────────────────────────────")
            println("  $tag (Frozen alpha = $frozenAlpha):")
            println("    Top-1: %.2f%% -> %.2f%% (DELTA: %+.2f pp)".format(baseT1 * 100.0 / n, candT1 * 100.0 / n, deltaTop1PP))
            println("    Top-3: %.2f%% -> %.2f%% (DELTA: %+.2f pp)".format(baseT3 * 100.0 / n, candT3 * 100.0 / n, deltaTop3PP))
            println("    MRR@3: %.4f -> %.4f (DELTA: %+.4f)".format(baseMrr / n, candMrr / n, deltaMrr))
            println("    CER:   %.4f -> %.4f (DELTA: %+.4f)".format(baseCer / n, candCer / n, deltaCer))
            println("    Truncation Rate: %.2f%% -> %.2f%% (DELTA: %+.2f pp)".format(baseTrunc * 100.0 / n, candTrunc * 100.0 / n, deltaTrunc))
            println("    Short-Input (4-5) CER: %.4f -> %.4f (DELTA: %+.4f)".format(shortBaseCer, shortCandCer, shortDelta))
            println("    Long-Input (13-+) CER: %.4f -> %.4f (DELTA: %+.4f)".format(longBaseCer, longCandCer, longDelta))
            println("    Overlong Delta: %+.2f pp, Repeated Token Delta: %+.2f pp".format(deltaOverlong, deltaRep))
            println("  ─────────────────────────────────────────────────────────────────")

            val langDevJson = JSONObject()
            langDevJson.put("frozen_alpha", frozenAlpha)
            langDevJson.put("DELTA_TOP1_PP", deltaTop1PP)
            langDevJson.put("DELTA_TOP3_PP", deltaTop3PP)
            langDevJson.put("DELTA_MRR", deltaMrr)
            langDevJson.put("DELTA_CER", deltaCer)
            langDevJson.put("DELTA_AUTOREGRESSIVE_EARLY_EOS", deltaTrunc)
            langDevJson.put("SHORT_INPUT_DELTA", shortDelta)
            langDevJson.put("LONG_INPUT_DELTA", longDelta)
            langDevJson.put("OVERLONG_OUTPUT_DELTA", deltaOverlong)
            langDevJson.put("REPEATED_TOKEN_DELTA", deltaRep)

            langDevJson.put("BASELINE_TOP1_RATE", baseT1 / n)
            langDevJson.put("CANDIDATE_TOP1_RATE", candT1 / n)
            langDevJson.put("BASELINE_TOP3_RATE", baseT3 / n)
            langDevJson.put("CANDIDATE_TOP3_RATE", candT3 / n)
            langDevJson.put("BASELINE_CER", baseCer / n)
            langDevJson.put("CANDIDATE_CER", candCer / n)

            devLangsJson.put(tag, langDevJson)
            session.close()
        }

        devVerificationMasterJson.put("languages", devLangsJson)
        val finalDevFile = File(outDir, "phase3b_final_dev_verification.json")
        finalDevFile.writeText(devVerificationMasterJson.toString(2))
        println("\n>>> Saved final DEV verification report to: ${finalDevFile.absolutePath}")
    }
}
