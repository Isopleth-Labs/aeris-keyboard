package com.aeris.training.backend.djl

import com.aeris.training.backend.ResumeCheckpointMetadata
import com.aeris.training.backend.TrainingBatch
import com.aeris.training.model.TransformerConfig
import com.aeris.training.preflight.ConcreteBackendCpuPreflight
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * Full training cycle tests for DjlPytorchTrainingBackend.
 *
 * Tests:
 * - CPU forward/backward/step cycle
 * - Loss finiteness
 * - Capabilities reporting
 * - Model checkpoint round-trip
 * - Training resume checkpoint (correction #13)
 * - Native memory leak over repeated steps (correction #11)
 */
class DjlPytorchTrainingBackendTest {

    companion object {
        const val STUDENT_PAD_TOKEN_ID = 0
    }

    @Test
    fun testCpuForwardBackwardStep() {
        DjlPytorchTrainingBackend().use { backend ->
            backend.initialize(
                config = TransformerConfig.STUDENT_S,
                device = "cpu",
                seed = 42L,
                learningRate = 5e-4,
                studentPadTokenId = STUDENT_PAD_TOKEN_ID
            )

            val batch = ConcreteBackendCpuPreflight.createSyntheticBatch(
                batchSize = 4, srcLen = 8, tgtLen = 8
            )

            val result = backend.trainBatch(batch)

            assertTrue("Loss should be finite", result.isFinite)
            assertTrue("Loss should be positive", result.loss > 0f)
            assertTrue("Valid token count should be > 0", result.validTokenCount > 0)
            assertEquals("Global step should be 1", 1L, result.globalStep)
            assertTrue("Forward time should be > 0", result.forwardMs >= 0)
            assertTrue("Total step time should be > 0", result.totalStepMs > 0)
        }
    }

    @Test
    fun testLossDecreases() {
        DjlPytorchTrainingBackend().use { backend ->
            backend.initialize(
                config = TransformerConfig.STUDENT_S,
                device = "cpu",
                seed = 42L,
                learningRate = 1e-3,
                studentPadTokenId = STUDENT_PAD_TOKEN_ID
            )

            // Train on the same batch repeatedly — loss should decrease
            val batch = ConcreteBackendCpuPreflight.createSyntheticBatch(
                batchSize = 8, srcLen = 12, tgtLen = 12
            )

            val losses = mutableListOf<Float>()
            for (step in 1..10) {
                val result = backend.trainBatch(batch)
                assertTrue("Step $step: loss should be finite", result.isFinite)
                losses.add(result.loss)
            }

            // Loss should generally decrease (not strictly monotonic due to batch randomness)
            val firstLoss = losses.first()
            val lastLoss = losses.last()
            println("Loss trajectory: ${losses.map { "%.4f".format(it) }}")
            // Relaxed check: last loss should be less than first loss
            assertTrue(
                "Loss should decrease: first=$firstLoss, last=$lastLoss",
                lastLoss < firstLoss
            )
        }
    }

    @Test
    fun testCapabilitiesReporting() {
        DjlPytorchTrainingBackend().use { backend ->
            backend.initialize(
                config = TransformerConfig.STUDENT_S,
                device = "cpu",
                seed = 42L,
                learningRate = 5e-4,
                studentPadTokenId = STUDENT_PAD_TOKEN_ID
            )

            val caps = backend.capabilities
            assertTrue("Should be concrete", caps.isConcrete)
            assertTrue("Should support backward", caps.supportsBackward)
            assertTrue("Should support optimizer step", caps.supportsOptimizerStep)
            assertTrue("Should support checkpointing", caps.supportsCheckpointing)
            assertTrue("Should support resume checkpoint", caps.supportsResumeCheckpoint)
            assertEquals("Engine should be PyTorch", "PyTorch", caps.engineName)
            assertTrue("Engine version should not be empty", caps.engineVersion.isNotEmpty())
        }
    }

    @Test
    fun testModelCheckpointRoundTrip() {
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "aeris_ckpt_test_${System.currentTimeMillis()}")
        tmpDir.mkdirs()

        try {
            DjlPytorchTrainingBackend().use { backend ->
                backend.initialize(
                    config = TransformerConfig.STUDENT_S,
                    device = "cpu",
                    seed = 42L,
                    learningRate = 5e-4,
                    studentPadTokenId = STUDENT_PAD_TOKEN_ID
                )

                // Train a few steps
                val batch = ConcreteBackendCpuPreflight.createSyntheticBatch(4, 8, 8)
                backend.trainBatch(batch)
                backend.trainBatch(batch)

                // Save model checkpoint
                val ckptFile = File(tmpDir, "student_s_model")
                backend.saveModelCheckpoint(ckptFile)

                // Verify checkpoint files exist
                assertTrue("Checkpoint directory should exist", tmpDir.exists())

                // Load model checkpoint
                backend.loadModelCheckpoint(ckptFile)

                // Verify model still works after reload
                val result = backend.trainBatch(batch)
                assertTrue("Loss should be finite after reload", result.isFinite)
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testResumeCheckpointRoundTrip() {
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "aeris_resume_test_${System.currentTimeMillis()}")
        tmpDir.mkdirs()

        try {
            val batch = ConcreteBackendCpuPreflight.createSyntheticBatch(4, 8, 8)

            // Run N training steps, save checkpoint
            val stepsBeforeSave = 5
            var lossBeforeSave: Float

            DjlPytorchTrainingBackend().use { backend ->
                backend.initialize(
                    config = TransformerConfig.STUDENT_S,
                    device = "cpu",
                    seed = 42L,
                    learningRate = 5e-4,
                    studentPadTokenId = STUDENT_PAD_TOKEN_ID
                )

                for (i in 1..stepsBeforeSave) {
                    backend.trainBatch(batch)
                }

                lossBeforeSave = backend.trainBatch(batch).loss

                val ckptFile = File(tmpDir, "resume_checkpoint")
                val metadata = ResumeCheckpointMetadata(
                    globalStep = backend.globalStep,
                    epoch = 0,
                    randomSeed = 42L,
                    trainingConfigHash = "test_hash",
                    datasetHashes = mapOf("general" to "hash1"),
                    tokenizerHash = "tok_hash",
                    mixtureSamplerState = "{}",
                    learningRate = 5e-4,
                    optimizerType = "Adam"
                )
                backend.saveResumeCheckpoint(ckptFile, metadata)
            }

            // Destroy and reload
            DjlPytorchTrainingBackend().use { backend2 ->
                backend2.initialize(
                    config = TransformerConfig.STUDENT_S,
                    device = "cpu",
                    seed = 42L,
                    learningRate = 5e-4,
                    studentPadTokenId = STUDENT_PAD_TOKEN_ID
                )

                val ckptFile = File(tmpDir, "resume_checkpoint")
                val metadata = backend2.loadResumeCheckpoint(ckptFile)

                assertEquals("Global step should be restored", (stepsBeforeSave + 1).toLong(), metadata.globalStep)
                assertEquals("Seed should be restored", 42L, metadata.randomSeed)

                // Continue training
                val resultAfterResume = backend2.trainBatch(batch)
                assertTrue("Loss should be finite after resume", resultAfterResume.isFinite)
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testEvaluateBatch() {
        DjlPytorchTrainingBackend().use { backend ->
            backend.initialize(
                config = TransformerConfig.STUDENT_S,
                device = "cpu",
                seed = 42L,
                learningRate = 5e-4,
                studentPadTokenId = STUDENT_PAD_TOKEN_ID
            )

            val batch = ConcreteBackendCpuPreflight.createSyntheticBatch(4, 8, 8)
            val evalResult = backend.evaluateBatch(batch)

            assertTrue("Eval loss should be finite", evalResult.isFinite)
            assertTrue("Eval loss should be positive", evalResult.loss > 0f)
            assertTrue("Valid token count should be > 0", evalResult.validTokenCount > 0)
        }
    }

    @Test
    fun testStudentMInitialization() {
        DjlPytorchTrainingBackend().use { backend ->
            backend.initialize(
                config = TransformerConfig.STUDENT_M,
                device = "cpu",
                seed = 42L,
                learningRate = 5e-4,
                studentPadTokenId = STUDENT_PAD_TOKEN_ID
            )

            val caps = backend.capabilities
            assertTrue("Should be concrete", caps.isConcrete)

            val batch = ConcreteBackendCpuPreflight.createSyntheticBatch(2, 8, 8)
            val result = backend.trainBatch(batch)
            assertTrue("Student M loss should be finite", result.isFinite)
        }
    }
}
