package com.aeris.training.backend.djl

import com.aeris.training.model.TransformerConfig
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class HindiStep4250TransferSourceVerificationTest {

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(65536)
            var bytesRead: Int
            while (stream.read(buffer).also { bytesRead = it } != -1) {
                digest.update(buffer, 0, bytesRead)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun testVerifyHindiStep4250TransferSource() {
        val currentDir = File(".").canonicalFile
        val rootDir = if (currentDir.name == "training-tools") currentDir.parentFile else currentDir
        val modelFile = File(rootDir, "training/checkpoints/m75_v2_coverage_completion/step_4250_checkpoint_model/model-0000.params")
        assertTrue("Model file must exist: ${modelFile.absolutePath}", modelFile.exists())

        val modelSha = sha256(modelFile)
        println("=== HINDI TRANSFER SOURCE VERIFICATION ===")
        println("TRANSFER_SOURCE_MODEL_PATH: ${modelFile.canonicalPath}")
        println("TRANSFER_SOURCE_MODEL_SIZE: ${modelFile.length()} bytes")
        println("TRANSFER_SOURCE_MODEL_SHA256: $modelSha")

        // Load into CPU backend
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "cpu", 42L, 5e-4, 0)
        backend.loadModelCheckpoint(File(modelFile.parentFile, "model.params"))

        val canonicalFp = CanonicalModelFingerprint.compute(backend.transformerBlock)
        println("TRANSFER_SOURCE_CANONICAL_FINGERPRINT: $canonicalFp")

        backend.close()
    }
}
