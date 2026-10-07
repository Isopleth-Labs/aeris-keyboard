package com.aeris.training.backend.djl

import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import com.aeris.training.model.AerisTransformer
import com.aeris.training.model.StudentModelFactory
import com.aeris.training.model.TransformerConfig
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Governed test suite for Aeris Hindi M10 Architecture and M7.5 Baseline parameter audit.
 *
 * Validates:
 * 1. M7.5 baseline hard gate (exact 7,487,616 parameters)
 * 2. M10 candidate hard gate (exact 9,588,864 parameters)
 * 3. Range compliance: 9,500,000 <= parameters <= 10,500,000
 * 4. Invariant preservation: d_model=256, nHeads=4, 64 dims/head, enc=4, dec=4
 * 5. Full component breakdown reconciliation across all layers
 * 6. DjlAerisTransformerBlock instantiation & parameter count parity with typed AerisTransformer
 */
class AmdM10ArchitectureAuditTest {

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
    fun testM75BaselineExactParameterCount() {
        val typedModel = StudentModelFactory.createStudentM75Baseline()
        val typedCount = typedModel.parameterCount()
        assertEquals(7_487_616L, typedCount)

        val block = DjlAerisTransformerBlock(TransformerConfig.STUDENT_M75_BASELINE)
        block.initialize(
            manager, DataType.FLOAT32,
            Shape(1, 16),
            Shape(1, 16),
            Shape(1, 16),
            Shape(1, 16)
        )
        val djlCount = block.countTrainableParameters()
        assertEquals(7_487_616L, djlCount)
        assertEquals(typedCount, djlCount)
    }

    @Test
    fun testM10ExactParameterCountHardGate() {
        val config = TransformerConfig.STUDENT_M10
        assertEquals("aeris_hindi_student_m10", config.name)
        assertEquals(256, config.dModel)
        assertEquals(4, config.nHeads)
        assertEquals(1536, config.dFF)
        assertEquals(4, config.encoderLayers)
        assertEquals(4, config.decoderLayers)
        assertEquals(64, config.dModel / config.nHeads)

        val typedModel = StudentModelFactory.createStudentM10()
        val typedCount = typedModel.parameterCount()
        val expected = 9_588_864L

        println("=== M10 Parameter Count Verification ===")
        println("  Expected: $expected")
        println("  Typed Model Parameter Count: $typedCount")

        assertEquals("M10 typed parameter count must match expected exactly", expected, typedCount)
        assertTrue("M10 parameter count must be >= 9,500,000", typedCount >= 9_500_000L)
        assertTrue("M10 parameter count must be <= 10,500,000", typedCount <= 10_500_000L)

        val block = DjlAerisTransformerBlock(config)
        block.initialize(
            manager, DataType.FLOAT32,
            Shape(1, 16),
            Shape(1, 16),
            Shape(1, 16),
            Shape(1, 16)
        )
        val djlCount = block.countTrainableParameters()
        println("  DJL Instantiated Block Parameter Count: $djlCount")

        assertEquals("DJL block count must match expected exactly", expected, djlCount)
        assertEquals("Typed model and DJL block parameter counts must be identical", typedCount, djlCount)

        // Verify component sum reconciliation
        val breakdown = block.componentBreakdown()
        val sumOfComponents = breakdown.values.sum()
        assertEquals("Component breakdown sum must strictly equal total count", expected, sumOfComponents)

        // Mathematical delta verification vs M7.5
        val m75Count = 7_487_616L
        val delta = djlCount - m75Count
        assertEquals("Delta must equal exactly 8 layers * (2 * 256 * 512 + 512) = 2,101,248", 2_101_248L, delta)
        println("  Delta vs M7.5 Baseline: +$delta (+${"%.2f".format(delta.toDouble() / m75Count * 100)}%)")
    }

    @Test
    fun testM10ForwardShapeAndFiniteness() {
        val block = DjlAerisTransformerBlock(TransformerConfig.STUDENT_M10)
        block.initialize(
            manager, DataType.FLOAT32,
            Shape(1, 16),
            Shape(1, 16),
            Shape(1, 16),
            Shape(1, 16)
        )

        val batchSize = 2
        val seqLen = 8
        val srcIds = manager.create(Array(batchSize) { IntArray(seqLen) { (it + 1) % 64 } })
        val tgtIds = manager.create(Array(batchSize) { IntArray(seqLen) { (it + 1) % 128 } })
        val srcMask = manager.zeros(Shape(batchSize.toLong(), seqLen.toLong()), DataType.BOOLEAN)
        val tgtMask = manager.zeros(Shape(batchSize.toLong(), seqLen.toLong()), DataType.BOOLEAN)

        val inputs = ai.djl.ndarray.NDList(srcIds, tgtIds, srcMask, tgtMask)
        val ps = ai.djl.training.ParameterStore()
        val output = block.forward(ps, inputs, false)

        val logits = output.head()
        assertEquals(Shape(batchSize.toLong(), seqLen.toLong(), 128L), logits.shape)
        assertFalse("Logits must not contain NaN", logits.isNaN().any().getBoolean())
        assertFalse("Logits must not contain Infinity", logits.isInfinite().any().getBoolean())
    }
}
