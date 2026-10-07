package com.aeris.training.sampler

import java.util.Random

data class MixtureCandidate(
    val generalWeight: Double,
    val colloquialWeight: Double,
    val hardcaseWeight: Double,
    val name: String
)

data class SampledBatchInfo(
    val step: Int,
    val datasetName: String,
    val effectiveWeight: Double
)

class JvmMixtureSampler(
    val initialGeneralWeight: Double = 0.85,
    val initialColloquialWeight: Double = 0.10,
    val initialHardcaseWeight: Double = 0.05,
    val hardcaseExposureCap: Int = 1600,
    val hardcaseBatchSize: Int = 32,
    val seed: Long = 42L
) {
    private val rng = Random(seed)
    var currentStep: Int = 0
        private set
    var totalHardcaseExposures: Int = 0
        private set
    var isHardcaseCapped: Boolean = false
        private set

    // When hardcase reaches 1600 exposures (at step 500), its weight is redistributed 2:1 to General and Colloquial
    fun currentEffectiveWeights(): Triple<Double, Double, Double> {
        return if (!isHardcaseCapped) {
            Triple(initialGeneralWeight, initialColloquialWeight, initialHardcaseWeight)
        } else {
            // Redistribute hardcase weight 2:1 between general and colloquial
            val redistributedGen = initialGeneralWeight + (initialHardcaseWeight * (2.0 / 3.0))
            val redistributedCol = initialColloquialWeight + (initialHardcaseWeight * (1.0 / 3.0))
            Triple(redistributedGen, redistributedCol, 0.0)
        }
    }

    fun sampleNextDataset(): String {
        currentStep++
        val (wGen, wCol, wHct) = currentEffectiveWeights()

        val r = rng.nextDouble()
        return when {
            r < wGen -> "GENERAL"
            r < wGen + wCol -> "COLLOQUIAL"
            else -> {
                totalHardcaseExposures += hardcaseBatchSize
                if (totalHardcaseExposures >= hardcaseExposureCap) {
                    isHardcaseCapped = true
                }
                "HARDCASE_TRAIN"
            }
        }
    }
}
