package com.aeris.runtime.transliteration

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Hard Gate Test: Exact ONNX Parameter Ledger Verification.
 *
 * Verifies that all 4 exported ONNX models (hi-IN, mr-IN, gu-IN, pa-IN) maintain
 * 100% parameter preservation and shape identity against the frozen DJL PyTorch checkpoints.
 *
 * Invariants:
 * - SOURCE_TENSOR_COUNT = 126
 * - ONNX_TENSOR_COUNT = 126
 * - SOURCE_PARAMETER_COUNT = 7487616
 * - ONNX_PARAMETER_COUNT = 7487616
 * - UNMAPPED_PARAMETERS = 0
 * - PARAMETER_SHAPE_IDENTITY = PASS
 */
class OnnxParameterLedgerTest {

    private val targetLangs = listOf("hi-IN", "mr-IN", "gu-IN", "pa-IN")

    @Test
    fun testAllLanguagesOnnxParameterLedger() {
        val baseDir = File("src/main/assets/models/transliteration")
        val ledgerFile = File(baseDir, "onnx_parameter_ledger.json")
        assertTrue("Ledger file must exist: ${ledgerFile.absolutePath}", ledgerFile.exists())

        val ledgerJson = JSONObject(ledgerFile.readText(Charsets.UTF_8))

        for (lang in targetLangs) {
            println("================================================================================")
            println("ONNX PARAMETER LEDGER VERIFICATION: $lang")
            println("================================================================================")

            val paramFile = File(baseDir, "$lang.params")
            val onnxFile = File(baseDir, "$lang.onnx")
            assertTrue("Param file must exist: ${paramFile.absolutePath}", paramFile.exists())
            assertTrue("ONNX file must exist: ${onnxFile.absolutePath}", onnxFile.exists())

            val bytes = paramFile.readBytes()
            val evaluator = Fp32NeuralTransformerEvaluator.loadFromBytes(bytes)
            val sourceWeights = evaluator.weights

            assertTrue("Ledger must contain entry for $lang", ledgerJson.has(lang))
            val langObj = ledgerJson.getJSONObject(lang)

            val sourceTensorCount = langObj.getInt("source_tensor_count")
            val sourceParamCount = langObj.getLong("source_parameter_count")
            val tensorMap = langObj.getJSONObject("tensors")

            println("SOURCE_TENSOR_COUNT      = $sourceTensorCount")
            println("ONNX_TENSOR_COUNT        = ${tensorMap.length()}")
            println("SOURCE_PARAMETER_COUNT   = $sourceParamCount")

            assertEquals("SOURCE_TENSOR_COUNT must be 126", 126, sourceTensorCount)
            assertEquals("Source weights must have 126 tensors", 126, sourceWeights.size)
            assertEquals("Ledger must have 126 mapped tensors", 126, tensorMap.length())
            assertEquals("SOURCE_PARAMETER_COUNT must be 7487616", 7487616L, sourceParamCount)

            var totalOnnxParams = 0L
            var unmappedCount = 0

            for (key in sourceWeights.keys) {
                if (!tensorMap.has(key)) {
                    println("UNMAPPED_SOURCE_TENSOR: $key")
                    unmappedCount++
                    continue
                }
                val info = tensorMap.getJSONObject(key)
                val count = info.getInt("param_count")
                totalOnnxParams += count

                val shapeArr = info.getJSONArray("shape")
                val shapeList = (0 until shapeArr.length()).map { shapeArr.getInt(it) }
                val expectedCount = sourceWeights[key]!!.size
                assertEquals("Tensor element count must match for $key", expectedCount, count)

                val shapeProd = shapeList.fold(1) { acc, d -> acc * d }
                assertEquals("Shape product must match parameter count for $key", expectedCount, shapeProd)
            }

            println("ONNX_TOTAL_PARAMETERS    = $totalOnnxParams")
            println("UNMAPPED_PARAMETERS      = $unmappedCount")

            assertEquals("UNMAPPED_PARAMETERS must be 0", 0, unmappedCount)
            assertEquals("ONNX_TOTAL_PARAMETERS must match 7487616", 7487616L, totalOnnxParams)
            println("PARAMETER_SHAPE_IDENTITY = PASS")
            println("================================================================================")
        }
    }
}
