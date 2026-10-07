package com.aeris.training.backend.djl

import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import ai.djl.training.ParameterStore
import com.aeris.training.model.TransformerConfig
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Tests for DjlAerisTransformerBlock.
 *
 * Validates:
 * - Parameter count hard gates (Student S = 1,446,016, Student M = 7,487,616)
 * - Component-level parameter breakdown reconciliation
 * - Block forward pass and output shape correctness
 */
class DjlAerisTransformerBlockTest {

    private lateinit var manager: NDManager

    @Before
    fun setUp() {
        manager = NDManager.newBaseManager()
    }

    @After
    fun tearDown() {
        manager.close()
    }

    @Test
    fun testStudentSParameterCountHardGate() {
        val block = DjlAerisTransformerBlock(TransformerConfig.STUDENT_S)
        block.initialize(
            manager, DataType.FLOAT32,
            Shape(1, 16),
            Shape(1, 16),
            Shape(1, 16),
            Shape(1, 16)
        )

        val totalParams = block.countTrainableParameters()
        val expected = 1_446_016L
        val breakdown = block.componentBreakdown()

        println("Student S Parameter Breakdown:")
        breakdown.forEach { (comp, count) ->
            println("  $comp: $count")
        }
        println("  TOTAL: $totalParams (expected: $expected)")

        assertEquals("Student S parameter count must match exactly", expected, totalParams)

        // Verify component sum matches total
        val componentSum = breakdown.values.sum()
        assertEquals("Component breakdown sum must equal total parameters", totalParams, componentSum)
    }

    @Test
    fun testStudentMParameterCountHardGate() {
        val block = DjlAerisTransformerBlock(TransformerConfig.STUDENT_M)
        block.initialize(
            manager, DataType.FLOAT32,
            Shape(1, 16),
            Shape(1, 16),
            Shape(1, 16),
            Shape(1, 16)
        )

        val totalParams = block.countTrainableParameters()
        val expected = 7_487_616L
        val breakdown = block.componentBreakdown()

        println("Student M Parameter Breakdown:")
        breakdown.forEach { (comp, count) ->
            println("  $comp: $count")
        }
        println("  TOTAL: $totalParams (expected: $expected)")

        assertEquals("Student M parameter count must match exactly", expected, totalParams)

        val componentSum = breakdown.values.sum()
        assertEquals("Component breakdown sum must equal total parameters", totalParams, componentSum)
    }

    @Test
    fun testStudentSForwardShapeAndFiniteness() {
        val config = TransformerConfig.STUDENT_S
        val block = DjlAerisTransformerBlock(config)
        block.initialize(
            manager, DataType.FLOAT32,
            Shape(1, 16),
            Shape(1, 16),
            Shape(1, 16),
            Shape(1, 16)
        )

        val batchSize = 2L
        val seqLen = 8L
        val srcIds = manager.zeros(Shape(batchSize, seqLen), DataType.INT64)
        val tgtIds = manager.zeros(Shape(batchSize, seqLen), DataType.INT64)
        val srcPadMask = manager.ones(Shape(batchSize, seqLen), DataType.FLOAT32)
        val tgtPadMask = manager.ones(Shape(batchSize, seqLen), DataType.FLOAT32)

        val ps = ParameterStore(manager, false)
        val inputs = ai.djl.ndarray.NDList(srcIds, tgtIds, srcPadMask, tgtPadMask)
        val outputs = block.forward(ps, inputs, false)

        assertEquals("Block should produce 1 output tensor (logits)", 1, outputs.size)
        val logits = outputs.head()
        val expectedShape = Shape(batchSize, seqLen, config.tgtVocabSize.toLong())
        assertEquals("Logits shape must be [B, T, tgtVocabSize]", expectedShape, logits.shape)

        val firstVal = logits.getFloat(0, 0, 0)
        assertTrue("Logits value should be finite", firstVal.isFinite())
    }
}
