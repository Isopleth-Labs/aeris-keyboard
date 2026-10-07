package com.aeris.training.sampler

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JvmMixtureSamplerTest {

    @Test
    fun testHardcaseExposureCapAndRedistribution() {
        val sampler = JvmMixtureSampler(
            initialGeneralWeight = 0.60,
            initialColloquialWeight = 0.30,
            initialHardcaseWeight = 0.10,
            hardcaseExposureCap = 1600,
            hardcaseBatchSize = 32,
            seed = 42L
        )

        val (wGen0, wCol0, wHct0) = sampler.currentEffectiveWeights()
        assertEquals(0.60, wGen0, 1e-6)
        assertEquals(0.30, wCol0, 1e-6)
        assertEquals(0.10, wHct0, 1e-6)


        var generalCount = 0
        var colloquialCount = 0
        var hardcaseCount = 0

        // Sample 1000 steps
        for (step in 1..1000) {
            when (sampler.sampleNextDataset()) {
                "GENERAL" -> generalCount++
                "COLLOQUIAL" -> colloquialCount++
                "HARDCASE_TRAIN" -> hardcaseCount++
            }
        }

        println("Sampled 1000 steps:")
        println("  - General batches: $generalCount")
        println("  - Colloquial batches: $colloquialCount")
        println("  - Hardcase batches: $hardcaseCount")
        println("  - Total Hardcase exposures: ${sampler.totalHardcaseExposures}")
        println("  - Hardcase capped: ${sampler.isHardcaseCapped}")

        assertTrue("Hardcase must reach cap of 1600 exposures", sampler.isHardcaseCapped)
        assertTrue("Hardcase exposures must be >= 1600", sampler.totalHardcaseExposures >= 1600)

        val (wGenFinal, wColFinal, wHctFinal) = sampler.currentEffectiveWeights()
        assertEquals(0.0, wHctFinal, 1e-6)

        // 2:1 redistribution of 0.10:
        // general gets 0.10 * (2/3) -> 0.60 + 0.0666667 = 0.6666667
        // colloquial gets 0.10 * (1/3) -> 0.30 + 0.0333333 = 0.3333333
        assertEquals(0.60 + 0.10 * (2.0 / 3.0), wGenFinal, 1e-5)
        assertEquals(0.30 + 0.10 * (1.0 / 3.0), wColFinal, 1e-5)
        assertEquals(1.0, wGenFinal + wColFinal + wHctFinal, 1e-6)
    }


    @Test
    fun testDeterministicSeeding() {
        val s1 = JvmMixtureSampler(seed = 12345L)
        val s2 = JvmMixtureSampler(seed = 12345L)

        val seq1 = (1..50).map { s1.sampleNextDataset() }
        val seq2 = (1..50).map { s2.sampleNextDataset() }

        assertEquals(seq1, seq2)
    }
}
