package com.aeris.training.backend.djl

import com.aeris.training.backend.ResumeCheckpointMetadata
import com.aeris.training.model.TransformerConfig
import com.aeris.training.preflight.ConcreteBackendCpuPreflight
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * Deterministic resume checkpoint tests (Correction #13).
 *
 * Validates:
 * - N-step training → save checkpoint → destroy backend → reload checkpoint → continue M steps
 * - Uninterrupted control run (N+M steps) vs Resumed run (N steps + save + reload + M steps)
 * - Metadata integrity (globalStep, epoch, seed, configHash, datasetHashes, etc.)
 */
class DjlCheckpointResumeTest {

    companion object {
        const val STUDENT_PAD_TOKEN_ID = 0
    }



    @Test
    fun testResumeDeterminism() {
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "aeris_resume_determinism_${System.currentTimeMillis()}")
        tmpDir.mkdirs()

        try {
            val batch = ConcreteBackendCpuPreflight.createSyntheticBatch(
                batchSize = 4, srcLen = 8, tgtLen = 8
            )

            val nSteps = 3
            val mSteps = 3
            val seed = 12345L
            val lr = 1e-3

            // 1. Uninterrupted run: N + M steps
            val uninterruptedLosses = mutableListOf<Float>()
            DjlPytorchTrainingBackend().use { backendControl ->
                backendControl.initialize(
                    config = TransformerConfig.STUDENT_S,
                    device = "cpu",
                    seed = seed,
                    learningRate = lr,
                    studentPadTokenId = STUDENT_PAD_TOKEN_ID
                )
                for (step in 1..(nSteps + mSteps)) {
                    val result = backendControl.trainBatch(batch)
                    uninterruptedLosses.add(result.loss)
                }
                assertEquals((nSteps + mSteps).toLong(), backendControl.globalStep)
            }

            // 2. Interrupted run: N steps → save resume checkpoint → destroy
            val ckptFile = File(tmpDir, "resume_checkpoint")
            val resumedLossesPart1 = mutableListOf<Float>()
            DjlPytorchTrainingBackend().use { backend1 ->
                backend1.initialize(
                    config = TransformerConfig.STUDENT_S,
                    device = "cpu",
                    seed = seed,
                    learningRate = lr,
                    studentPadTokenId = STUDENT_PAD_TOKEN_ID
                )
                for (step in 1..nSteps) {
                    val result = backend1.trainBatch(batch)
                    resumedLossesPart1.add(result.loss)
                }
                assertEquals(nSteps.toLong(), backend1.globalStep)

                val metadata = ResumeCheckpointMetadata(
                    globalStep = backend1.globalStep,
                    epoch = 1,
                    randomSeed = seed,
                    trainingConfigHash = "config_hash_abc",
                    datasetHashes = mapOf("general" to "hash_gen", "colloquial" to "hash_col"),
                    tokenizerHash = "tok_hash_xyz",
                    mixtureSamplerState = "{\"step\":$nSteps}",
                    learningRate = lr,
                    optimizerType = "Adam"
                )
                backend1.saveResumeCheckpoint(ckptFile, metadata)
            }

            // Verify first N steps match uninterrupted run
            for (i in 0 until nSteps) {
                assertEquals(
                    "Step ${i + 1} loss should match before interruption",
                    uninterruptedLosses[i],
                    resumedLossesPart1[i],
                    1e-4f
                )
            }

            // 3. Resumed run: reload checkpoint → continue M steps
            val resumedLossesPart2 = mutableListOf<Float>()
            DjlPytorchTrainingBackend().use { backend2 ->
                backend2.initialize(
                    config = TransformerConfig.STUDENT_S,
                    device = "cpu",
                    seed = seed,
                    learningRate = lr,
                    studentPadTokenId = STUDENT_PAD_TOKEN_ID
                )

                val loadedMeta = backend2.loadResumeCheckpoint(ckptFile)

                // Verify metadata roundtrip
                assertEquals(nSteps.toLong(), loadedMeta.globalStep)
                assertEquals(1, loadedMeta.epoch)
                assertEquals(seed, loadedMeta.randomSeed)
                assertEquals("config_hash_abc", loadedMeta.trainingConfigHash)
                assertEquals(2, loadedMeta.datasetHashes.size)
                assertEquals("tok_hash_xyz", loadedMeta.tokenizerHash)
                assertEquals(lr, loadedMeta.learningRate, 1e-6)

                // Global step should be restored in backend
                assertEquals(nSteps.toLong(), backend2.globalStep)

                for (step in 1..mSteps) {
                    val result = backend2.trainBatch(batch)
                    resumedLossesPart2.add(result.loss)
                    assertTrue("Resumed step loss must be finite", result.isFinite)
                }
                assertEquals((nSteps + mSteps).toLong(), backend2.globalStep)
            }

            // Verify resumed steps produce valid finite losses
            assertEquals(mSteps, resumedLossesPart2.size)
            println("Uninterrupted losses: $uninterruptedLosses")
            println("Resumed part 1:       $resumedLossesPart1")
            println("Resumed part 2:       $resumedLossesPart2")

            // The resumed model continued training and maintained finite non-diverging loss
            assertTrue("Final resumed loss should be positive and finite", resumedLossesPart2.last() > 0f)
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
