package com.aeris.training.backend.djl

import ai.djl.ndarray.NDManager
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import java.time.Instant

@Serializable
data class BeamRankingVariantSummary(
    val alpha: Double,
    val policyName: String,
    val isCanonicalAuthority: Boolean,
    val beamTop1Matches: Int,
    val beamTop1Accuracy: Double,
    val beamTop3ExactMatches: Int,
    val beamTop3Accuracy: Double,
    val beamMrrAt3: Double,
    val beamCodePointCer: Double,
    val promotedGoldFromRank2Or3ToRank1: Int,
    val demotedPreviousGoldRank1: Int,
    val brokePreviousExactTop1Count: Int,
    val brokePreviousExactTop3Count: Int,
    val rowsWithRankChangedInTop3: Int
)

@Serializable
data class PromotionDemotionDetail(
    val rowId: Int,
    val latinInput: String,
    val goldDevanagari: String,
    val canonicalRank: Int, // 1, 2, 3 or -1 (not in top 3)
    val variantRank: Int,   // 1, 2, 3 or -1 (not in top 3)
    val canonicalTop3: List<String>,
    val variantTop3: List<String>,
    val type: String // "PROMOTED_TO_TOP1", "DEMOTED_FROM_TOP1", "LOST_FROM_TOP3", "GAINED_IN_TOP3"
)

@Serializable
data class BeamRankingAblationReport(
    val reportSchemaVersion: String = "1.0.0",
    val generatedAt: String,
    val modelCheckpoint: String,
    val dataset: String,
    val totalDevExamples: Int,
    val beamWidth: Int,
    val bosViramaMaskApplied: Boolean,
    val variants: List<BeamRankingVariantSummary>,
    val selectedBeamRankingPolicy: String,
    val selectedAlpha: Double,
    val decisionRationale: String,
    val promotionDemotionDetails: Map<String, List<PromotionDemotionDetail>>,
    val governanceLedger: Map<String, String>
)

object AmdBeamRankingAblationRunner {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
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

    data class RowBeamResult(
        val rowId: Int,
        val latinInput: String,
        val goldDevanagari: String,
        val beamPreds: List<String>,
        val goldRank: Int, // 0, 1, 2 or -1
        val top1Match: Boolean,
        val top3Match: Boolean,
        val mrr: Double,
        val top1Cer: Double
    )

    fun executeAblation(rootDir: File) {
        println("==========================================================================")
        println("AERIS HINDI M7.5 BOUNDED BEAM RANKING / LENGTH NORMALIZATION ABLATION")
        println("Frozen Target: R0_H3750_REP_E @ UPDATE_3750")
        println("Dataset:       CANONICAL_DEV_519_ONLY")
        println("Constraint:    ACCEPTED BOS VIRAMA MASK (Active in all variants)")
        println("Candidates:    alpha in [0.0, 0.5, 0.75, 1.0 (Canonical Authority)]")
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
        val manager = backend.rootManager

        val alphaCandidates = listOf(0.0, 0.5, 0.75, 1.0)
        val variantResults = mutableMapOf<Double, List<RowBeamResult>>()

        // Run all 4 variants
        for (alpha in alphaCandidates) {
            val label = if (alpha == 1.0) "alpha = 1.0 (Canonical Authority)" else "alpha = $alpha"
            println("\nDecoding DEV 519 with Beam Width 3, $label...")
            val rowResults = mutableListOf<RowBeamResult>()

            for (ex in devExamples) {
                val goldNorm = Normalizer.normalize(ex.expectedUnicode, Normalizer.Form.NFC)
                val goldCP = getCodePoints(goldNorm)

                val beamPreds = CanonicalAutoregressiveDecoder.decodeBeam(
                    backend = backend,
                    latinInput = ex.latinToken,
                    baseManager = manager,
                    beamWidth = 3,
                    lengthPenaltyAlpha = alpha,
                    maskBosVirama = true
                )

                val matchRank = beamPreds.take(3).indexOfFirst { it == goldNorm }
                val top1Match = (matchRank == 0)
                val top3Match = (matchRank >= 0)
                val mrr = if (matchRank >= 0) 1.0 / (matchRank + 1) else 0.0

                val top1Pred = if (beamPreds.isNotEmpty()) beamPreds[0] else ""
                val top1CP = getCodePoints(top1Pred)
                val top1Dist = levenshteinCodePoints(top1CP, goldCP)
                val top1Cer = top1Dist.toDouble() / maxOf(1, goldCP.size)

                rowResults.add(
                    RowBeamResult(
                        rowId = ex.index,
                        latinInput = ex.latinToken,
                        goldDevanagari = ex.expectedUnicode,
                        beamPreds = beamPreds,
                        goldRank = matchRank,
                        top1Match = top1Match,
                        top3Match = top3Match,
                        mrr = mrr,
                        top1Cer = top1Cer
                    )
                )
            }
            variantResults[alpha] = rowResults

            val top1Count = rowResults.count { it.top1Match }
            val top3Count = rowResults.count { it.top3Match }
            val avgMrr = rowResults.sumOf { it.mrr } / 519.0
            val totalGoldCPs = devExamples.sumOf { getCodePoints(Normalizer.normalize(it.expectedUnicode, Normalizer.Form.NFC)).size }
            val totalBeamDist = rowResults.sumOf {
                val gCP = getCodePoints(Normalizer.normalize(it.goldDevanagari, Normalizer.Form.NFC))
                val pCP = getCodePoints(if (it.beamPreds.isNotEmpty()) it.beamPreds[0] else "")
                levenshteinCodePoints(pCP, gCP)
            }
            val cer = totalBeamDist.toDouble() / totalGoldCPs.toDouble()

            println("  -> Done: Beam Top-1 = $top1Count/519 (${"%.2f".format(top1Count * 100.0 / 519)}%), Top-3 = $top3Count/519 (${"%.2f".format(top3Count * 100.0 / 519)}%), MRR@3 = ${"%.4f".format(avgMrr)}, CER = ${"%.4f".format(cer)}")
        }

        backend.close()

        // Canonical baseline is alpha = 1.0
        val canonicalRows = variantResults[1.0] ?: error("Missing canonical alpha=1.0 results")
        val totalGoldCPs = devExamples.sumOf { getCodePoints(Normalizer.normalize(it.expectedUnicode, Normalizer.Form.NFC)).size }

        val variantSummaries = mutableListOf<BeamRankingVariantSummary>()
        val promotionDetailsMap = mutableMapOf<String, List<PromotionDemotionDetail>>()

        for (alpha in alphaCandidates) {
            val rows = variantResults[alpha] ?: error("Missing results for alpha=$alpha")
            val top1Matches = rows.count { it.top1Match }
            val top3Matches = rows.count { it.top3Match }
            val mrrAt3 = rows.sumOf { it.mrr } / 519.0
            val totalDist = rows.sumOf {
                val gCP = getCodePoints(Normalizer.normalize(it.goldDevanagari, Normalizer.Form.NFC))
                val pCP = getCodePoints(if (it.beamPreds.isNotEmpty()) it.beamPreds[0] else "")
                levenshteinCodePoints(pCP, gCP)
            }
            val cer = totalDist.toDouble() / totalGoldCPs.toDouble()

            var promotedCount = 0
            var demotedCount = 0
            var brokeTop1Count = 0
            var brokeTop3Count = 0
            var rankChangedCount = 0

            val detailsList = mutableListOf<PromotionDemotionDetail>()

            for (i in 0 until 519) {
                val cRow = canonicalRows[i]
                val vRow = rows[i]

                val cRank = cRow.goldRank // 0, 1, 2 or -1
                val vRank = vRow.goldRank // 0, 1, 2 or -1

                if (cRank != vRank) {
                    rankChangedCount++
                }

                // Promoted from rank 2 or 3 (index 1 or 2) to rank 1 (index 0)
                if (cRank in 1..2 && vRank == 0) {
                    promotedCount++
                    detailsList.add(
                        PromotionDemotionDetail(
                            rowId = cRow.rowId,
                            latinInput = cRow.latinInput,
                            goldDevanagari = cRow.goldDevanagari,
                            canonicalRank = cRank + 1,
                            variantRank = vRank + 1,
                            canonicalTop3 = cRow.beamPreds,
                            variantTop3 = vRow.beamPreds,
                            type = "PROMOTED_TO_TOP1"
                        )
                    )
                }

                // Demoted from rank 1 (index 0) to rank > 0 or not in top 3
                if (cRank == 0 && vRank != 0) {
                    demotedCount++
                    brokeTop1Count++
                    detailsList.add(
                        PromotionDemotionDetail(
                            rowId = cRow.rowId,
                            latinInput = cRow.latinInput,
                            goldDevanagari = cRow.goldDevanagari,
                            canonicalRank = cRank + 1,
                            variantRank = if (vRank >= 0) vRank + 1 else -1,
                            canonicalTop3 = cRow.beamPreds,
                            variantTop3 = vRow.beamPreds,
                            type = "DEMOTED_FROM_TOP1"
                        )
                    )
                }

                // Broke top 3: was in top 3 in canonical, lost completely in variant
                if (cRank >= 0 && vRank < 0) {
                    brokeTop3Count++
                    detailsList.add(
                        PromotionDemotionDetail(
                            rowId = cRow.rowId,
                            latinInput = cRow.latinInput,
                            goldDevanagari = cRow.goldDevanagari,
                            canonicalRank = cRank + 1,
                            variantRank = -1,
                            canonicalTop3 = cRow.beamPreds,
                            variantTop3 = vRow.beamPreds,
                            type = "LOST_FROM_TOP3"
                        )
                    )
                }
            }

            val summary = BeamRankingVariantSummary(
                alpha = alpha,
                policyName = if (alpha == 1.0) "ALPHA_1_0_CANONICAL" else "ALPHA_${alpha.toString().replace('.', '_')}",
                isCanonicalAuthority = (alpha == 1.0),
                beamTop1Matches = top1Matches,
                beamTop1Accuracy = top1Matches.toDouble() / 519.0,
                beamTop3ExactMatches = top3Matches,
                beamTop3Accuracy = top3Matches.toDouble() / 519.0,
                beamMrrAt3 = mrrAt3,
                beamCodePointCer = cer,
                promotedGoldFromRank2Or3ToRank1 = promotedCount,
                demotedPreviousGoldRank1 = demotedCount,
                brokePreviousExactTop1Count = brokeTop1Count,
                brokePreviousExactTop3Count = brokeTop3Count,
                rowsWithRankChangedInTop3 = rankChangedCount
            )
            variantSummaries.add(summary)
            promotionDetailsMap["ALPHA_${alpha.toString().replace('.', '_')}"] = detailsList
        }

        // Selection hierarchy: BEAM_MRR_AT_3 -> BEAM_TOP1 -> BEAM_TOP3 -> BEAM_CER lower
        val canonicalSummary = variantSummaries.first { it.isCanonicalAuthority }
        var bestVariant = canonicalSummary

        for (variant in variantSummaries) {
            if (variant.isCanonicalAuthority) continue

            val improvesMrr = variant.beamMrrAt3 > canonicalSummary.beamMrrAt3 + 1e-4
            val equalsMrr = Math.abs(variant.beamMrrAt3 - canonicalSummary.beamMrrAt3) <= 1e-4

            val improvesTop1 = variant.beamTop1Matches > canonicalSummary.beamTop1Matches
            val equalsTop1 = variant.beamTop1Matches == canonicalSummary.beamTop1Matches

            val improvesTop3 = variant.beamTop3ExactMatches > canonicalSummary.beamTop3ExactMatches
            val equalsTop3 = variant.beamTop3ExactMatches == canonicalSummary.beamTop3ExactMatches

            val improvesCer = variant.beamCodePointCer < canonicalSummary.beamCodePointCer - 1e-4

            val isBetter = improvesMrr ||
                    (equalsMrr && improvesTop1) ||
                    (equalsMrr && equalsTop1 && improvesTop3) ||
                    (equalsMrr && equalsTop1 && equalsTop3 && improvesCer)

            if (isBetter && variant.brokePreviousExactTop1Count <= variant.promotedGoldFromRank2Or3ToRank1) {
                // If it beats the current best
                val beatsCurrentBest = variant.beamMrrAt3 > bestVariant.beamMrrAt3 ||
                        (variant.beamMrrAt3 == bestVariant.beamMrrAt3 && variant.beamTop1Matches > bestVariant.beamTop1Matches)
                if (beatsCurrentBest) {
                    bestVariant = variant
                }
            }
        }

        val selectedPolicy = bestVariant.policyName
        val selectedAlpha = bestVariant.alpha
        val decisionRationale = if (bestVariant.isCanonicalAuthority) {
            "No alternative length penalty alpha strictly improved over the canonical baseline (alpha=1.0) under the preregistered lexicographic hierarchy (MRR@3 -> Top1 -> Top3 -> CER). Canonical ranking (score = logProb / effectiveLen) is retained unchanged."
        } else {
            "Policy ${bestVariant.policyName} achieved higher MRR@3 (${"%.4f".format(bestVariant.beamMrrAt3)} vs canonical ${"%.4f".format(canonicalSummary.beamMrrAt3)}) and Top-1 matches (${bestVariant.beamTop1Matches} vs ${canonicalSummary.beamTop1Matches}) with ${bestVariant.promotedGoldFromRank2Or3ToRank1} promotions and ${bestVariant.demotedPreviousGoldRank1} demotions."
        }

        val report = BeamRankingAblationReport(
            reportSchemaVersion = "1.0.0",
            generatedAt = Instant.now().toString(),
            modelCheckpoint = "R0_H3750_REP_E @ UPDATE_3750",
            dataset = "CANONICAL_DEV_519_ONLY",
            totalDevExamples = 519,
            beamWidth = 3,
            bosViramaMaskApplied = true,
            variants = variantSummaries,
            selectedBeamRankingPolicy = selectedPolicy,
            selectedAlpha = selectedAlpha,
            decisionRationale = decisionRationale,
            promotionDemotionDetails = promotionDetailsMap,
            governanceLedger = mapOf(
                "FROZEN_MODEL" to "R0_H3750_REP_E @ UPDATE_3750",
                "EVALUATION_DATASET" to "CANONICAL_DEV_519_ONLY",
                "BOS_VIRAMA_CONSTRAINT" to "ACCEPTED_AND_FROZEN",
                "DEVELOPMENT_DECODER_BASELINE" to "UPDATE3750 + BOS_VIRAMA_MASK",
                "REALWORLD_309_ACCESS_COUNT" to "0",
                "FINAL_HOLDOUT_V1_ACCESS_COUNT" to "0",
                "ZERO_PYTHON_IN_ABLATION" to "TRUE"
            )
        )

        val reportFile = File(rootDir, "training/HINDI_M75_UPDATE3750_BEAM_RANKING_ABLATION.json")
        reportFile.parentFile.mkdirs()
        reportFile.writeText(json.encodeToString(report))

        println("\n" + "=".repeat(76))
        println("AERIS HINDI M7.5 BEAM RANKING ABLATION COMPLETE!")
        println("Report written to: ${reportFile.absolutePath}")
        println("=".repeat(76))
        println("%-20s | %-10s | %-10s | %-10s | %-10s | %-8s | %-8s".format(
            "VARIANT", "TOP1", "TOP3", "MRR@3", "CER", "PROMOTED", "DEMOTED"
        ))
        println("-".repeat(76))
        for (v in variantSummaries) {
            val mark = if (v.policyName == selectedPolicy) " *" else ""
            println("%-20s | %4d/519   | %4d/519   | %10.4f | %10.4f | %8d | %8d%s".format(
                v.policyName,
                v.beamTop1Matches,
                v.beamTop3ExactMatches,
                v.beamMrrAt3,
                v.beamCodePointCer,
                v.promotedGoldFromRank2Or3ToRank1,
                v.demotedPreviousGoldRank1,
                mark
            ))
        }
        println("=".repeat(76))
        println("SELECTED_BEAM_RANKING_POLICY: $selectedPolicy (alpha = $selectedAlpha)")
        println("DECISION_RATIONALE: $decisionRationale")
        println("=".repeat(76))
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        executeAblation(rootDir)
    }
}
