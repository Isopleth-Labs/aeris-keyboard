package com.aeris.training.backend.djl

import org.junit.Assert.*
import org.junit.Test

class Amd256kScalingProbeGateTest {

    @Test
    fun testGate1LrScheduleCompatibilityPassesWithZeroDiff() {
        val (pass, maxDiff) = Amd256kScalingProbeRunner.verifyLrScheduleCompatibility()
        assertTrue("Gate 1 LR compatibility must pass", pass)
        assertEquals("maxLearningRateDiff must be 0.0", 0.0, maxDiff, 1e-9)
    }

    @Test
    fun testGate5DevanagariUnicodeCodePointVsGraphemeClusterDistinction() {
        // 'कि' is 2 Unicode code points: क (U+0915) + ि (U+093F), but 1 extended grapheme cluster
        val ki = "कि"
        val kiCp = Amd256kScalingProbeRunner.getCodePoints(ki)
        val kiG = Amd256kScalingProbeRunner.getGraphemeClusters(ki)

        assertEquals("Code points count for 'कि' must be 2", 2, kiCp.size)
        assertEquals("Grapheme clusters count for 'कि' must be 1", 1, kiG.size)

        // 'नमस्ते' has 6 code points: न म स ् त े, 4 grapheme clusters: न, म, स्ते (or स्, ते depending on segmentation)
        val namaste = "नमस्ते"
        val namasteCp = Amd256kScalingProbeRunner.getCodePoints(namaste)
        val namasteG = Amd256kScalingProbeRunner.getGraphemeClusters(namaste)

        assertEquals("Code points count for 'नमस्ते' must be 6", 6, namasteCp.size)
        assertTrue("Grapheme clusters should be 3 or 4", namasteG.size in 3..4)

        // Edit distance computation test
        val distCp = Amd256kScalingProbeRunner.levenshteinCodePoints(kiCp, namasteCp)
        val distG = Amd256kScalingProbeRunner.levenshteinGraphemes(kiG, namasteG)
        assertTrue(distCp > 0)
        assertTrue(distG > 0)
    }

    @Test
    fun testGate7TrajectoryClassificationRules() {
        fun dummyMetrics(step: Int, mrr: Double, r1: Int = 10, r2: Int = 5, r3: Int = 5): M256kStepMetrics {
            return M256kStepMetrics(
                step = step,
                examplesSeen = step * 256,
                devLoss = 1.0f,
                devMrrAt3 = mrr,
                devTop1 = r1 / 519.0,
                devTop3 = (r1 + r2 + r3) / 519.0,
                rank1Count = r1,
                rank2Count = r2,
                rank3Count = r3,
                notInTop3Count = 519 - (r1 + r2 + r3),
                codePointCer = 0.20,
                meanNormalizedCodePointLevenshtein = 0.15,
                medianNormalizedCodePointLevenshtein = 0.12,
                top3OracleCodePointCer = 0.10,
                codePointPredictionLengthError = 0.05,
                graphemeClusterCer = 0.22,
                shortBucketCodePointCer = 0.18,
                mediumBucketCodePointCer = 0.20,
                longBucketCodePointCer = 0.25,
                checkpointPath = "mock",
                checkpointSha256 = "mock"
            )
        }

        val dummyPaired = M75VsM10PairedAnalysis(
            top1Contingency = PairedContingencyMatrix(10, 5, 20, 484, 519),
            top3Contingency = PairedContingencyMatrix(15, 5, 30, 469, 519),
            mrrDeltaBootstrapCi = PairedBootstrapCi("MRR@3", 0.02, 0.005, 0.035, 1000, true),
            top1DeltaBootstrapCi = PairedBootstrapCi("Top-1", 0.01, 0.001, 0.02, 1000, true),
            top3DeltaBootstrapCi = PairedBootstrapCi("Top-3", 0.02, 0.005, 0.035, 1000, true)
        )

        // Case 1: Sustained crossover (M10 >= M7.5 at both 800 and 1000)
        val m75_c1 = listOf(
            dummyMetrics(200, 0.0366),
            dummyMetrics(400, 0.0450),
            dummyMetrics(600, 0.0550),
            dummyMetrics(800, 0.0600),
            dummyMetrics(1000, 0.0650)
        )
        val m10_c1 = listOf(
            dummyMetrics(200, 0.0161),
            dummyMetrics(400, 0.0400),
            dummyMetrics(600, 0.0560),
            dummyMetrics(800, 0.0620), // Ahead at 800
            dummyMetrics(1000, 0.0690)  // Ahead at 1000
        )
        val rep1 = Amd256kScalingProbeRunner.classifyTrajectory(m75_c1, m10_c1, dummyPaired)
        assertEquals("M10_CROSSED_M75_SUSTAINED", rep1.classification)
        assertEquals("STUDENT_M10", rep1.recommendation)

        // Case 2: Transient crossover (M10 >= M7.5 at 800 but loses at 1000)
        val m10_c2 = listOf(
            dummyMetrics(200, 0.0161),
            dummyMetrics(400, 0.0400),
            dummyMetrics(600, 0.0500),
            dummyMetrics(800, 0.0620), // Ahead at 800
            dummyMetrics(1000, 0.0580)  // Falls behind at 1000
        )
        val rep2 = Amd256kScalingProbeRunner.classifyTrajectory(m75_c1, m10_c2, dummyPaired)
        assertEquals("M10_TRANSIENT_CROSSOVER", rep2.classification)
        assertEquals("Transient crossover MUST NOT authorize M10", "STUDENT_M75_BASELINE", rep2.recommendation)

        // Case 3: Catching up (gap narrowed from 200 to 1000, but still behind)
        val m10_c3 = listOf(
            dummyMetrics(200, 0.0161), // Delta -0.0205
            dummyMetrics(400, 0.0300),
            dummyMetrics(600, 0.0450),
            dummyMetrics(800, 0.0550),
            dummyMetrics(1000, 0.0600)  // Delta -0.0050 (gap narrowed by > 0.005)
        )
        val rep3 = Amd256kScalingProbeRunner.classifyTrajectory(m75_c1, m10_c3, dummyPaired)
        assertEquals("M10_CATCHING_UP", rep3.classification)
        assertEquals("ADDITIONAL_SCALING_EVIDENCE_REQUIRED", rep3.recommendation)

        // Case 4: Gap stable
        val m10_c4 = listOf(
            dummyMetrics(200, 0.0161), // Delta -0.0205
            dummyMetrics(400, 0.0245),
            dummyMetrics(600, 0.0345),
            dummyMetrics(800, 0.0395),
            dummyMetrics(1000, 0.0445)  // Delta -0.0205 (gap unchanged)
        )
        val rep4 = Amd256kScalingProbeRunner.classifyTrajectory(m75_c1, m10_c4, dummyPaired)
        assertEquals("M10_GAP_STABLE", rep4.classification)
        assertEquals("STUDENT_M75_BASELINE", rep4.recommendation)
    }
}
