package com.aeris.runtime.transliteration

import com.aeris.transliteration.model.DjlAerisTransformerBlock
import com.aeris.transliteration.model.TransformerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Hard Gate Test: Exact Parameter Identity Ledger.
 *
 * Requirements:
 * - SOURCE_TENSOR_COUNT = 126
 * - DESTINATION_TENSOR_COUNT = 126
 * - SOURCE_PARAMETER_COUNT = 7487616
 * - DESTINATION_PARAMETER_COUNT = 7487616
 * - UNMAPPED_SOURCE_TENSORS = 0
 * - UNEXPECTED_DESTINATION_TENSORS = 0
 * - PARAMETER_NAME_IDENTITY = PASS
 * - PARAMETER_SHAPE_IDENTITY = PASS
 * - Deterministic FP32 parameter checksum calculation
 */
class ParameterIdentityLedgerTest {

    private val targetLangs = listOf("hi-IN", "mr-IN", "gu-IN", "pa-IN")

    @Test
    fun testAllLanguagesParameterIdentityLedger() {
        val baseDir = File("src/main/assets/models/transliteration")

        for (lang in targetLangs) {
            val paramFile = File(baseDir, "$lang.params")
            assertTrue("Param file must exist: ${paramFile.absolutePath}", paramFile.exists())

            val bytes = paramFile.readBytes()
            val evaluator = Fp32NeuralTransformerEvaluator.loadFromBytes(bytes)
            val sourceWeights = evaluator.weights

            val destinationBlock = DjlAerisTransformerBlock(TransformerConfig.STUDENT_M75_BASELINE)
            val destParams = destinationBlock.parameters

            println("================================================================================")
            println("PARAMETER IDENTITY LEDGER: $lang")
            println("SOURCE_TENSOR_COUNT           = ${sourceWeights.size}")
            println("DESTINATION_TENSOR_COUNT      = ${destParams.size()}")

            val sourceParamCount = sourceWeights.values.sumOf { it.size.toLong() }
            val destParamCount = destinationBlock.countTrainableParameters()

            println("SOURCE_PARAMETER_COUNT        = $sourceParamCount")
            println("DESTINATION_PARAMETER_COUNT   = $destParamCount")

            assertEquals("SOURCE_TENSOR_COUNT must be 126", 126, sourceWeights.size)
            assertEquals("DESTINATION_TENSOR_COUNT must be 126", 126, destParams.size())
            assertEquals("SOURCE_PARAMETER_COUNT must be 7487616", 7487616L, sourceParamCount)
            assertEquals("DESTINATION_PARAMETER_COUNT must be 7487616", 7487616L, destParamCount)

            val sourceNames = sourceWeights.keys.toSet()
            val destNames = destParams.map { it.key }.toSet()

            val unmappedSource = sourceNames - destNames
            val unexpectedDest = destNames - sourceNames

            println("UNMAPPED_SOURCE_TENSORS       = ${unmappedSource.size}")
            println("UNEXPECTED_DESTINATION_TENSORS = ${unexpectedDest.size}")

            assertTrue("Unmapped source tensors must be empty: $unmappedSource", unmappedSource.isEmpty())
            assertTrue("Unexpected destination tensors must be empty: $unexpectedDest", unexpectedDest.isEmpty())

            println("PARAMETER_NAME_IDENTITY       = PASS")

            // Verify shape matching
            for (pair in destParams) {
                val name = pair.key
                val destShape = pair.value.shape
                val srcArr = sourceWeights[name]!!
                assertEquals(
                    "Shape size must match float array size for $name",
                    destShape.size(),
                    srcArr.size.toLong()
                )
            }
            println("PARAMETER_SHAPE_IDENTITY      = PASS")

            val checksum = evaluator.computeChecksum()
            println("DETERMINISTIC_CHECKSUM        = $checksum")
            assertTrue("Checksum must be non-zero", checksum != 0L)
            println("================================================================================")
        }
    }
}
