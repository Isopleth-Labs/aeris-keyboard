package com.aeris.training.backend.djl

import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import com.aeris.training.model.TransformerConfig
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class GujaratiParameterTransferTest {

    @Test
    fun testSelectiveTransferIntegrity() {
        val currentDir = File(".").canonicalFile
        val rootDir = if (currentDir.name == "training-tools") currentDir.parentFile else currentDir
        val hindiModelFile = File(rootDir, "training/checkpoints/m75_v2_coverage_completion/step_4250_checkpoint_model/model.params")
        assertTrue("Hindi Step 4250 model must exist", hindiModelFile.exists() || File(hindiModelFile.parentFile, "model-0000.params").exists())

        // 1. Load source backend with Hindi weights
        val sourceBackend = DjlPytorchTrainingBackend()
        sourceBackend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "cpu", 42L, 5e-4, 0)
        sourceBackend.loadModelCheckpoint(hindiModelFile)

        // 2. Initialize target backend fresh with seed 42
        val transferBackend = DjlPytorchTrainingBackend()
        transferBackend.initialize(TransformerConfig.STUDENT_M75_BASELINE, "cpu", 42L, 5e-4, 0)

        // Record initial fresh weights of target backend
        val freshTgtEmbed = transferBackend.getBlockParameter("tgt_embed.weight").toFloatArray()
        val freshFcOutWeight = transferBackend.getBlockParameter("fc_out.weight").toFloatArray()
        val freshFcOutBias = transferBackend.getBlockParameter("fc_out.bias").toFloatArray()

        // 3. Perform selective parameter transfer:
        // Roman source embeddings, encoder blocks, decoder transformer blocks, pos enc/dec
        val nonTransferable = setOf("tgt_embed.weight", "fc_out.weight", "fc_out.bias")
        var transferredCount = 0
        var skippedCount = 0

        for (pair in transferBackend.transformerBlock.parameters) {
            val name = pair.key
            val targetParam = pair.value
            if (name in nonTransferable) {
                skippedCount++
                println("  [FRESH INITIALIZED] $name (Shape: ${targetParam.array.shape})")
            } else {
                val sourceParam = sourceBackend.transformerBlock.parameters[name]
                assertNotNull("Source must contain parameter $name", sourceParam)
                assertEquals("Shape of parameter $name must match exactly", sourceParam.array.shape, targetParam.array.shape)
                // Copy weights
                targetParam.array.set(sourceParam.array.toFloatArray())
                transferredCount++
            }
        }

        println("Transferred parameters: $transferredCount")
        println("Skipped (fresh) parameters: $skippedCount")

        assertEquals(3, skippedCount)
        assertTrue(transferredCount > 100)

        // 4. Assertions:
        // Transferred params must match source
        assertArrayEquals(
            sourceBackend.getBlockParameter("src_embed.weight").toFloatArray(),
            transferBackend.getBlockParameter("src_embed.weight").toFloatArray(),
            1e-7f
        )
        assertArrayEquals(
            sourceBackend.getBlockParameter("pos_encoder.weight").toFloatArray(),
            transferBackend.getBlockParameter("pos_encoder.weight").toFloatArray(),
            1e-7f
        )
        assertArrayEquals(
            sourceBackend.getBlockParameter("pos_decoder.weight").toFloatArray(),
            transferBackend.getBlockParameter("pos_decoder.weight").toFloatArray(),
            1e-7f
        )
        assertArrayEquals(
            sourceBackend.getBlockParameter("encoder.layers.0.ffn.linear1.weight").toFloatArray(),
            transferBackend.getBlockParameter("encoder.layers.0.ffn.linear1.weight").toFloatArray(),
            1e-7f
        )
        assertArrayEquals(
            sourceBackend.getBlockParameter("decoder.layers.3.multihead_attn.out_proj.weight").toFloatArray(),
            transferBackend.getBlockParameter("decoder.layers.3.multihead_attn.out_proj.weight").toFloatArray(),
            1e-7f
        )

        // Fresh params must NOT match Hindi source weights!
        val hindiTgtEmbed = sourceBackend.getBlockParameter("tgt_embed.weight").toFloatArray()
        val hindiFcOut = sourceBackend.getBlockParameter("fc_out.weight").toFloatArray()

        var tgtEmbedDiffersFromHindi = false
        for (i in hindiTgtEmbed.indices) {
            if (Math.abs(hindiTgtEmbed[i] - transferBackend.getBlockParameter("tgt_embed.weight").toFloatArray()[i]) > 1e-4f) {
                tgtEmbedDiffersFromHindi = true
                break
            }
        }
        assertTrue("tgt_embed.weight must NOT match Hindi weights", tgtEmbedDiffersFromHindi)

        var fcOutDiffersFromHindi = false
        for (i in hindiFcOut.indices) {
            if (Math.abs(hindiFcOut[i] - transferBackend.getBlockParameter("fc_out.weight").toFloatArray()[i]) > 1e-4f) {
                fcOutDiffersFromHindi = true
                break
            }
        }
        assertTrue("fc_out.weight must NOT match Hindi weights", fcOutDiffersFromHindi)

        // Fresh params must match their initial fresh state
        assertArrayEquals(freshTgtEmbed, transferBackend.getBlockParameter("tgt_embed.weight").toFloatArray(), 1e-7f)
        assertArrayEquals(freshFcOutWeight, transferBackend.getBlockParameter("fc_out.weight").toFloatArray(), 1e-7f)
        assertArrayEquals(freshFcOutBias, transferBackend.getBlockParameter("fc_out.bias").toFloatArray(), 1e-7f)

        println("Selective Parameter Transfer Verification: ALL ASSERTIONS PASSED!")

        sourceBackend.close()
        transferBackend.close()
    }
}
