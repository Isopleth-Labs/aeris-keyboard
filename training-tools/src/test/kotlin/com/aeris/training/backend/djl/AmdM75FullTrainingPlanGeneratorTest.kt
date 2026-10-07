package com.aeris.training.backend.djl

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.text.Normalizer
import kotlinx.serialization.json.decodeFromStream

class AmdM75FullTrainingPlanGeneratorTest {

    @Test
    fun testGenerateFullPlanAndVerifyAllHardGates() {
        val projectRoot = AmdArtifactProvenanceVerifier.findProjectRoot()
        val planFile = AmdM75FullTrainingPlanGenerator.generatePlan(projectRoot, seed = 42L)
        assertTrue("Plan file should exist", planFile.exists())
        assertTrue("Plan file should be > 50MB", planFile.length() > 50_000_000)

        // Read and parse
        println("Parsing generated plan for verification...")
        val jsonParser = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
        val plan = planFile.inputStream().buffered(65536).use {
            jsonParser.decodeFromStream<HindiM75FullTrainingPlan>(it)
        }

        assertEquals("Total examples must be 1,280,000", 1280000, plan.totalExamples)
        assertEquals("Total batches must be 5,000", 5000, plan.totalBatches)
        assertEquals("Hardcase total must be 1,600", 1600, plan.hardcaseTotalExposures)
        assertEquals("Hardcase scope must be FULL_GOVERNED_RUN", "FULL_GOVERNED_RUN", plan.hardcaseCapScope)
        assertEquals("Continuation General count must be 682,667", 682667, plan.continuationGeneralCount)
        assertEquals("Continuation Colloquial count must be 341,333", 341333, plan.continuationColloquialCount)
        assertEquals("Total unique General count must be 854,400", 854400, plan.totalUniqueGeneralCount)

        // Verify Prefix Batches 0..999 match 256k scaling plan
        println("Verifying prefix batches 0..999 match 256k scaling plan...")
        val origFile = File(projectRoot, "training/MT1Q4_256K_SCALING_SAMPLE_PLAN.json")
        @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
        val origPlan = origFile.inputStream().buffered(65536).use {
            jsonParser.decodeFromStream<Mt1q4256kScalingSamplePlan>(it)
        }

        for (i in 0 until 256000 step 1000) {
            val orig = origPlan.samples[i]
            val scaled = plan.samples[i]
            assertEquals("Sample $i position mismatch", orig.pilotPosition, scaled.pilotPosition)
            assertEquals("Sample $i batch mismatch", orig.batchIndex, scaled.batchIndex)
            assertEquals("Sample $i pairId mismatch", orig.pairId, scaled.pairId)
            assertEquals("Sample $i pool mismatch", orig.pool, scaled.pool)
        }

        // Verify Continuation Batches 1000..4999 have 0 Hardcase
        println("Verifying continuation batches 1000..4999...")
        val continuationSamples = plan.samples.subList(256000, 1280000)
        val contHct = continuationSamples.count { it.pool == "HARDCASE" }
        assertEquals("Continuation must have 0 Hardcase exposures", 0, contHct)
        val contGen = continuationSamples.count { it.pool == "GENERAL" }
        val contCol = continuationSamples.count { it.pool == "COLLOQUIAL" }
        assertEquals("Continuation General must be 682,667", 682667, contGen)
        assertEquals("Continuation Colloquial must be 341,333", 341333, contCol)

        // Verify General Uniqueness and Disjointness
        val prefixGenIds = plan.samples.subList(0, 256000).filter { it.pool == "GENERAL" }.map { it.pairId }.toSet()
        val contGenIds = continuationSamples.filter { it.pool == "GENERAL" }.map { it.pairId }.toSet()
        assertEquals("Prefix General IDs must be 171,733", 171733, prefixGenIds.size)
        assertEquals("Continuation General IDs must be 682,667", 682667, contGenIds.size)
        val intersection = prefixGenIds.intersect(contGenIds)
        assertTrue("Prefix and Continuation General IDs must be disjoint! Found: ${intersection.size}", intersection.isEmpty())

        println("All hard gates verified successfully!")
    }
}
