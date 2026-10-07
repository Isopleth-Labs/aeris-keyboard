package com.aeris.training.backend.djl

import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import com.aeris.training.model.TransformerConfig
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PunjabiParameterTransferTest {

    @Test
    fun testSelectiveTransferIntegrity() {
        val currentDir = File(".").canonicalFile
        val rootDir = if (currentDir.name == "training-tools") currentDir.parentFile else currentDir
        val hindiModelFile = File(rootDir, "training/checkpoints/m75_v2_coverage_completion/step_4250_checkpoint_model/model.params")
        assertTrue("Hindi Step 4250 model must exist", hindiModelFile.exists() || File(hindiModelFile.parentFile, "model-0000.params").exists())

        // 1. Load source backend with Hindi Step 4250 weights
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
        var transferredParams = 0L
        var freshParams = 0L

        for (pair in transferBackend.transformerBlock.parameters) {
            val name = pair.key
            val targetParam = pair.value
            val pCount = targetParam.array.shape.size()
            if (name in nonTransferable) {
                skippedCount++
                freshParams += pCount
                println("  [FRESH INITIALIZED] $name (Shape: ${targetParam.array.shape}, Params: $pCount)")
            } else {
                val sourceParam = sourceBackend.transformerBlock.parameters[name]
                assertNotNull("Source must contain parameter $name", sourceParam)
                assertEquals("Shape of parameter $name must match exactly", sourceParam.array.shape, targetParam.array.shape)
                targetParam.array.set(sourceParam.array.toFloatArray())
                transferredCount++
                transferredParams += pCount
            }
        }

        val totalParams = transferredParams + freshParams
        val transferredPercent = (transferredParams.toDouble() / totalParams.toDouble()) * 100.0

        println("\n=== PUNJABI TRANSFER LEDGER ===")
        println("PARAMETERS_TRANSFERRED:          $transferredParams")
        println("PARAMETERS_FRESH:                $freshParams")
        println("TOTAL_PARAMETERS:                $totalParams")
        println("TRANSFERRED_PARAMETER_PERCENT:   ${"%.2f".format(transferredPercent)}%")
        println("TRANSFERRED_TENSOR_COUNT:        $transferredCount")
        println("FRESH_TENSOR_COUNT:              $skippedCount")

        assertEquals(3, skippedCount)
        assertEquals(123, transferredCount)
        assertEquals(7421952L, transferredParams)
        assertEquals(65664L, freshParams)
        assertEquals(7487616L, totalParams)

        // 4. Assertions:
        // Transferred params must match source exactly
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

        // Fresh params must match fresh initial state and differ from Hindi
        assertArrayEquals(freshTgtEmbed, transferBackend.getBlockParameter("tgt_embed.weight").toFloatArray(), 1e-7f)
        assertArrayEquals(freshFcOutWeight, transferBackend.getBlockParameter("fc_out.weight").toFloatArray(), 1e-7f)
        assertArrayEquals(freshFcOutBias, transferBackend.getBlockParameter("fc_out.bias").toFloatArray(), 1e-7f)

        val hindiTgtEmbed = sourceBackend.getBlockParameter("tgt_embed.weight").toFloatArray()
        var tgtEmbedDiffers = false
        for (i in hindiTgtEmbed.indices) {
            if (Math.abs(hindiTgtEmbed[i] - freshTgtEmbed[i]) > 1e-4f) {
                tgtEmbedDiffers = true
                break
            }
        }
        assertTrue("tgt_embed.weight must differ from Hindi", tgtEmbedDiffers)

        println("Punjabi Parameter Transfer Verification: ALL ASSERTIONS PASSED!")

        sourceBackend.close()
        transferBackend.close()
    }
}
