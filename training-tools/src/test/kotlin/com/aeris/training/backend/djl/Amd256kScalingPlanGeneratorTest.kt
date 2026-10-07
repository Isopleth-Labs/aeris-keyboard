package com.aeris.training.backend.djl

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class Amd256kScalingPlanGeneratorTest {

    @Test
    fun testGenerate256kPlanAndVerifyHardGates() {
        val projectRoot = AmdArtifactProvenanceVerifier.findProjectRoot()
        val planFile = Amd256kScalingPlanGenerator.generatePlan(projectRoot, seed = 42L)
        assertTrue("Plan file should exist", planFile.exists())
        assertTrue("Plan file should be > 10MB", planFile.length() > 10_000_000)

        // Read and parse
        val jsonText = planFile.readText()
        val plan = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString<Mt1q4256kScalingSamplePlan>(jsonText)

        assertEquals("Total examples must be 256,000", 256000, plan.totalExamples)
        assertEquals("Total batches must be 1,000", 1000, plan.totalBatches)
        assertEquals("Hardcase total must be 1,600", 1600, plan.hardcaseTotalExposures)
        assertEquals("Continuation General count must be 128,000", 128000, plan.continuationGeneralCount)
        assertEquals("Continuation Colloquial count must be 64,000", 64000, plan.continuationColloquialCount)
        assertEquals("Total unique General count must be 171,733", 171733, plan.totalUniqueGeneralCount)

        // Verify Prefix Batches 0..249 match original plan
        val origFile = File(projectRoot, "training/MT1Q4_PILOT_SAMPLE_PLAN.json")
        val origPlan = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString<Mt1q4PilotSamplePlan>(origFile.readText())

        for (i in 0 until 64000) {
            val orig = origPlan.samples[i]
            val scaled = plan.samples[i]
            assertEquals("Sample $i position mismatch", orig.pilotPosition, scaled.pilotPosition)
            assertEquals("Sample $i batch mismatch", orig.batchIndex, scaled.batchIndex)
            assertEquals("Sample $i pairId mismatch", orig.pairId, scaled.pairId)
            assertEquals("Sample $i pool mismatch", orig.pool, scaled.pool)
        }

        // Verify Continuation Batches 250..999 have 0 Hardcase
        val continuationSamples = plan.samples.subList(64000, 256000)
        val contHct = continuationSamples.count { it.pool == "HARDCASE" }
        assertEquals("Continuation must have 0 Hardcase exposures", 0, contHct)
        val contGen = continuationSamples.count { it.pool == "GENERAL" }
        val contCol = continuationSamples.count { it.pool == "COLLOQUIAL" }
        assertEquals("Continuation General must be 128,000", 128000, contGen)
        assertEquals("Continuation Colloquial must be 64,000", 64000, contCol)
    }
}
