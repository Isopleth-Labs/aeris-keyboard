package com.aeris.training.backend.djl

import com.aeris.training.model.TransformerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class Step3000RestartAuthorityVerificationTest {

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
    fun testComputeStep3000RestartAuthorityFingerprints() {
        val currentDir = File(".").canonicalFile
        val rootDir = if (currentDir.name == "training-tools") currentDir.parentFile else currentDir
        val cpDir = File(rootDir, "training/checkpoints/b1_b2_continuation_4runs/R3_B1_REP_B/checkpoint_step_3000")
        assertTrue("Checkpoint directory must exist: ${cpDir.absolutePath}", cpDir.exists())

        val modelFile = File(cpDir, "step_3000_checkpoint_model/model-0000.params")
        val manifestFile = File(cpDir, "step_3000_checkpoint_optimizer_manifest.json")
        val tensorsFile = File(cpDir, "step_3000_checkpoint_optimizer_tensors.ndlist")
        val metaFile = File(cpDir, "step_3000_checkpoint_meta.json")

        val modelSha = sha256(modelFile)
        val manifestSha = sha256(manifestFile)
        val tensorsSha = sha256(tensorsFile)
        val metaSha = sha256(metaFile)

        println("PHYSICAL SHAs:")
        println("  MODEL_SHA256:              $modelSha")
        println("  OPTIMIZER_MANIFEST_SHA256: $manifestSha")
        println("  OPTIMIZER_TENSORS_SHA256:  $tensorsSha")
        println("  META_SHA256:               $metaSha")

        assertEquals("2a49bb27ca223bd1869c4adb1f1139daa0d69e9745b106558846fc56a0807434", modelSha)
        assertEquals("15c8308ed03e7031be422c34d95d33ff8de05df3591fc54f50cec2d30076c11d", manifestSha)
        assertEquals("8608a0be9bd58b7923c5ad8146236e990b82af32a1e1f6b6bf49963fa18fb239", tensorsSha)
        assertEquals("bde80ef268c1e8969021666ff3d906377deac53631be8b629063b9d79428df61", metaSha)

        // Load into CPU backend to compute canonical in-memory fingerprints
        val backend = DjlPytorchTrainingBackend()
        backend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "cpu", 42L, 5e-4, 0)
        backend.loadResumeCheckpoint(File(cpDir, "step_3000_checkpoint"))

        val modelFp = CanonicalModelFingerprint.compute(backend.transformerBlock)
        val optFp = AmdSingleStepDeterminismAuditor.computeOptimizerCanonicalFingerprint(backend.transformerBlock, backend.optimizer)

        println("IN-MEMORY CANONICAL FINGERPRINTS:")
        println("  CANONICAL_MODEL_FP:     $modelFp")
        println("  CANONICAL_OPTIMIZER_FP: $optFp")

        assertEquals("da8c1c517860334a829c881c08230e070e4ccd7ffdc70ce30059b8a05302b9ac", modelFp)

        backend.close()
    }
}
