package com.aeris.training.backend.djl

import com.aeris.training.model.TransformerConfig
import java.io.File
import kotlin.math.abs

/**
 * End-to-end integration equivalence gate between:
 * - Section 15 public evaluation path (AmdGeneralizationFailureAuditor)
 * - Section 16 public diagnosis path (AmdTransliterationQualityDiagnostician)
 * 
 * Verifies that both public evaluator pathways produce identical row-level candidates
 * and identical aggregate metrics across all 519 DEV examples on R3_B1_REP_B @ UPDATE_3000.
 */
object AmdEvaluatorEquivalenceGateRunner {

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        println("=== AmdEvaluatorEquivalenceGateRunner ===")
        println("Root Dir: ${rootDir.absolutePath}")

        val cpDir = File(rootDir, "training/checkpoints/b1_b2_continuation_4runs/R3_B1_REP_B/checkpoint_step_3000/step_3000_checkpoint")
        require(cpDir.exists() || File("${cpDir.path}_model").exists()) {
            "Checkpoint not found at: ${cpDir.absolutePath}"
        }

        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")
        require(devFile.exists()) { "DEV file missing at: ${devFile.absolutePath}" }

        println("Initializing DJL PyTorch Backend on AMD GPU...")
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "gpu", 42L, 5e-4, 0)
        backend.loadResumeCheckpoint(cpDir)
        println("Checkpoint loaded successfully.")
        val rootManager = backend.rootManager

        // 1. Alvida Regression Check
        println("\n>>> GATE 1: 'alvida' Canonical Probe Regression Check <<<")
        val expectedAlvidaBeams = listOf("अलिदा", "एल्विदा", "एल्विडा")
        val sec15Alvida = AmdGeneralizationFailureAuditor.decodeBeam(backend, "alvida", rootManager)
        println("Section 15 'alvida' beam candidates: $sec15Alvida")
        require(sec15Alvida == expectedAlvidaBeams) {
            "Section 15 alvida regression FAILED! Expected $expectedAlvidaBeams but got $sec15Alvida"
        }

        val sec16Alvida = CanonicalAutoregressiveDecoder.decodeBeam(backend, "alvida", rootManager, beamWidth = 3)
        println("Section 16 'alvida' beam candidates: $sec16Alvida")
        require(sec16Alvida == expectedAlvidaBeams) {
            "Section 16 alvida regression FAILED! Expected $expectedAlvidaBeams but got $sec16Alvida"
        }
        println("GATE 1 (Alvida Regression): PASS")

        // 2. Load Datasets via both public pathways
        println("\n>>> GATE 2: Dataset Loading & Execution <<<")
        val sec15DevExamples = AmdDevEvaluator.loadDevSet(devFile)
        val sec16DevExamples = AmdTransliterationQualityDiagnostician.loadTsv(devFile, "AERIS_DEV_ROMAN_HINDI")
        require(sec15DevExamples.size == 519) { "Expected 519 DEV examples, found ${sec15DevExamples.size}" }
        require(sec16DevExamples.size == 519) { "Expected 519 DEV examples, found ${sec16DevExamples.size}" }

        // Execute Section 15 Public Evaluator
        println("Executing Section-15 evaluator across all 519 rows...")
        val sec15GreedySummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, rootManager, sec15DevExamples, "GREEDY")
        val sec15BeamSummary = AmdGeneralizationFailureAuditor.evaluateDecoding(backend, rootManager, sec15DevExamples, "BEAM_WIDTH_3")

        // Execute Section 16 Public Diagnostician
        println("Executing Section-16 diagnostician across all 519 rows...")
        val (sec16Summary, _, sec16Rows) = AmdTransliterationQualityDiagnostician.evaluateSet(backend, sec16DevExamples, "AERIS_DEV_ROMAN_HINDI")

        // 3. Row-by-Row Comparison
        println("\n>>> GATE 3: Row-by-Row Candidate Comparison across all 519 rows <<<")
        var rowCandidateDiffCount = 0
        var greedyDiffCount = 0

        for (i in 0 until 519) {
            val ex15 = sec15DevExamples[i]
            val row16 = sec16Rows[i]

            // Greedy check
            val sec15GreedyPred = AmdGeneralizationFailureAuditor.decodeGreedy(backend, ex15.latinToken, rootManager)
            if (sec15GreedyPred != row16.greedy_prediction) {
                greedyDiffCount++
                if (greedyDiffCount <= 3) {
                    println("Greedy diff at row $i (${ex15.latinToken}): Sec15='$sec15GreedyPred' vs Sec16='${row16.greedy_prediction}'")
                }
            }

            // Beam candidates check
            val sec15Beams = AmdGeneralizationFailureAuditor.decodeBeam(backend, ex15.latinToken, rootManager)
            val sec16Beams = listOfNotNull(row16.beam_rank_1, row16.beam_rank_2, row16.beam_rank_3)
            if (sec15Beams != sec16Beams) {
                rowCandidateDiffCount++
                if (rowCandidateDiffCount <= 3) {
                    println("Beam candidate diff at row $i (${ex15.latinToken}): Sec15=$sec15Beams vs Sec16=$sec16Beams")
                }
            }
        }

        backend.close()

        println("\nRow-level Candidate Differences: $rowCandidateDiffCount / 519")
        println("Row-level Greedy Differences:    $greedyDiffCount / 519")

        // 4. Metric Differences
        val beamTop1Diff = abs(sec15BeamSummary.top1Matches - sec16Summary.beamTop1Matches)
        val beamTop3Diff = abs(sec15BeamSummary.top3ExactMatches - sec16Summary.beamTop3Matches)
        val mrrDiff = abs(sec15BeamSummary.mrrAt3 - sec16Summary.beamMrrAt3)
        val beamCerDiff = abs(sec15BeamSummary.codePointCer - sec16Summary.codepointCer)
        val greedyTop1Diff = abs(sec15GreedySummary.top1Matches - sec16Summary.greedyTop1Matches)
        val greedyCerDiff = abs(sec15GreedySummary.codePointCer - sec16Summary.greedyCodepointCer)

        println("\n================ METRIC COMPARISON ================")
        println("SECTION 15 (AmdGeneralizationFailureAuditor):")
        println("  Greedy Top-1: ${sec15GreedySummary.top1Matches} / 519 | CER: ${sec15GreedySummary.codePointCer}")
        println("  Beam Top-1:   ${sec15BeamSummary.top1Matches} / 519")
        println("  Beam Top-3:   ${sec15BeamSummary.top3ExactMatches} / 519")
        println("  Beam MRR@3:   ${sec15BeamSummary.mrrAt3}")
        println("  Beam CER:     ${sec15BeamSummary.codePointCer}")

        println("SECTION 16 (AmdTransliterationQualityDiagnostician):")
        println("  Greedy Top-1: ${sec16Summary.greedyTop1Matches} / 519 | CER: ${sec16Summary.greedyCodepointCer}")
        println("  Beam Top-1:   ${sec16Summary.beamTop1Matches} / 519")
        println("  Beam Top-3:   ${sec16Summary.beamTop3Matches} / 519")
        println("  Beam MRR@3:   ${sec16Summary.beamMrrAt3}")
        println("  Beam CER:     ${sec16Summary.codepointCer}")

        println("\n================ GATE VERIFICATION ================")
        println("ROW_LEVEL_BEAM_CANDIDATE_DIFF_COUNT = $rowCandidateDiffCount")
        println("GREEDY_DIFF_COUNT = $greedyDiffCount")
        println("BEAM_TOP1_DIFF = $beamTop1Diff")
        println("BEAM_TOP3_DIFF = $beamTop3Diff")
        println("MRR_DIFF = $mrrDiff")
        println("BEAM_CER_DIFF = $beamCerDiff")
        println("GREEDY_TOP1_DIFF = $greedyTop1Diff")
        println("GREEDY_CER_DIFF = $greedyCerDiff")

        require(rowCandidateDiffCount == 0) { "GATE FAILED: ROW_LEVEL_BEAM_CANDIDATE_DIFF_COUNT must be 0, got $rowCandidateDiffCount" }
        require(greedyDiffCount == 0) { "GATE FAILED: GREEDY_DIFF_COUNT must be 0, got $greedyDiffCount" }
        require(beamTop1Diff == 0) { "GATE FAILED: BEAM_TOP1_DIFF must be 0, got $beamTop1Diff" }
        require(beamTop3Diff == 0) { "GATE FAILED: BEAM_TOP3_DIFF must be 0, got $beamTop3Diff" }
        require(mrrDiff < 1e-9) { "GATE FAILED: MRR_DIFF must be 0, got $mrrDiff" }
        require(beamCerDiff < 1e-9) { "GATE FAILED: BEAM_CER_DIFF must be 0, got $beamCerDiff" }
        require(greedyTop1Diff == 0) { "GATE FAILED: GREEDY_TOP1_DIFF must be 0, got $greedyTop1Diff" }
        require(greedyCerDiff < 1e-9) { "GATE FAILED: GREEDY_CER_DIFF must be 0, got $greedyCerDiff" }

        // Confirm expected canonical metrics
        require(sec15BeamSummary.top1Matches == 30) { "Expected Beam Top-1 = 30, got ${sec15BeamSummary.top1Matches}" }
        require(sec15BeamSummary.top3ExactMatches == 65) { "Expected Beam Top-3 = 65, got ${sec15BeamSummary.top3ExactMatches}" }
        require(sec15GreedySummary.top1Matches == 31) { "Expected Greedy Top-1 = 31, got ${sec15GreedySummary.top1Matches}" }

        println("\n>>> ALL EQUIVALENCE GATES PASSED! CANONICAL_EVALUATOR_EQUIVALENCE = PASS <<<")
    }
}
