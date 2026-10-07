package com.aeris.training.backend.djl

import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import com.aeris.training.backend.ArrowTrainingDataset
import com.aeris.training.backend.BatchConfig
import com.aeris.training.model.TransformerConfig
import org.apache.arrow.memory.RootAllocator
import org.apache.arrow.vector.IntVector
import org.apache.arrow.vector.TinyIntVector
import org.apache.arrow.vector.VarCharVector
import org.apache.arrow.vector.VectorSchemaRoot
import org.apache.arrow.vector.complex.ListVector
import org.apache.arrow.vector.ipc.ArrowFileWriter
import org.apache.arrow.vector.types.pojo.ArrowType
import org.apache.arrow.vector.types.pojo.Field
import org.apache.arrow.vector.types.pojo.FieldType
import org.apache.arrow.vector.types.pojo.Schema
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * End-to-End Real Arrow CPU Training Gate.
 *
 * Enforces Requirement #10:
 * - Tests GENERAL, COLLOQUIAL, HARDCASE, and MIXTURE data streams
 * - Streams from genuine Arrow IPC format on disk
 * - ArrowTrainingDataset → TrainingBatch → DJL tensors → Transformer → CE → backward → optimizer
 * - Tested for both Student S and Student M architectures
 * - Loss gate: finite, non-negative (loss >= 0.0f)
 * - Preserves pairId and provenanceId traceability end-to-end
 */
class RealArrowEndToEndCpuGateTest {

    companion object {
        const val PAD_TOKEN_ID = 0
        const val BOS_TOKEN_ID = 1
        const val EOS_TOKEN_ID = 2

        private val ARROW_SCHEMA: Schema by lazy {
            val fields = listOf(
                Field("pairId", FieldType.nullable(ArrowType.Utf8()), null),
                Field("provenanceId", FieldType.nullable(ArrowType.Utf8()), null),
                Field("sourceTokenIds", FieldType.nullable(ArrowType.List()), listOf(Field("item", FieldType.nullable(ArrowType.Int(32, true)), null))),
                Field("targetTokenIds", FieldType.nullable(ArrowType.List()), listOf(Field("item", FieldType.nullable(ArrowType.Int(32, true)), null))),
                Field("sourceLength", FieldType.nullable(ArrowType.Int(32, true)), null),
                Field("targetLength", FieldType.nullable(ArrowType.Int(32, true)), null),
                Field("sourcePaddingMask", FieldType.nullable(ArrowType.List()), listOf(Field("item", FieldType.nullable(ArrowType.Int(8, true)), null))),
                Field("targetPaddingMask", FieldType.nullable(ArrowType.List()), listOf(Field("item", FieldType.nullable(ArrowType.Int(8, true)), null)))
            )
            Schema(fields)
        }
    }

    data class SampleRecord(
        val pairId: String,
        val provenanceId: String,
        val sourceTokens: IntArray,
        val targetTokens: IntArray
    )

    private fun writeArrowShard(file: File, records: List<SampleRecord>, maxSeqLen: Int = 16) {
        val allocator = RootAllocator()
        try {
            VectorSchemaRoot.create(ARROW_SCHEMA, allocator).use { root ->
                val pairIdVec = root.getVector("pairId") as VarCharVector
                val provVec = root.getVector("provenanceId") as VarCharVector
                val srcIdsVec = root.getVector("sourceTokenIds") as ListVector
                val tgtIdsVec = root.getVector("targetTokenIds") as ListVector
                val srcLenVec = root.getVector("sourceLength") as IntVector
                val tgtLenVec = root.getVector("targetLength") as IntVector
                val srcMaskVec = root.getVector("sourcePaddingMask") as ListVector
                val tgtMaskVec = root.getVector("targetPaddingMask") as ListVector

                root.allocateNew()

                for ((row, rec) in records.withIndex()) {
                    pairIdVec.setSafe(row, rec.pairId.toByteArray(Charsets.UTF_8))
                    provVec.setSafe(row, rec.provenanceId.toByteArray(Charsets.UTF_8))
                    srcLenVec.setSafe(row, rec.sourceTokens.size)
                    tgtLenVec.setSafe(row, rec.targetTokens.size)

                    // Padded source tokens
                    val srcPad = IntArray(maxSeqLen) { if (it < rec.sourceTokens.size) rec.sourceTokens[it] else PAD_TOKEN_ID }
                    val srcMask = ByteArray(maxSeqLen) { if (it < rec.sourceTokens.size) 0 else 1 }

                    val srcInner = srcIdsVec.dataVector as IntVector
                    val srcStart = srcIdsVec.startNewValue(row)
                    for (i in 0 until maxSeqLen) {
                        srcInner.setSafe(srcStart + i, srcPad[i])
                    }
                    srcIdsVec.endValue(row, maxSeqLen)

                    val srcMaskInner = srcMaskVec.dataVector as TinyIntVector
                    val srcMaskStart = srcMaskVec.startNewValue(row)
                    for (i in 0 until maxSeqLen) {
                        srcMaskInner.setSafe(srcMaskStart + i, srcMask[i].toInt())
                    }
                    srcMaskVec.endValue(row, maxSeqLen)

                    // Padded target tokens
                    val tgtPad = IntArray(maxSeqLen) { if (it < rec.targetTokens.size) rec.targetTokens[it] else PAD_TOKEN_ID }
                    val tgtMask = ByteArray(maxSeqLen) { if (it < rec.targetTokens.size) 0 else 1 }

                    val tgtInner = tgtIdsVec.dataVector as IntVector
                    val tgtStart = tgtIdsVec.startNewValue(row)
                    for (i in 0 until maxSeqLen) {
                        tgtInner.setSafe(tgtStart + i, tgtPad[i])
                    }
                    tgtIdsVec.endValue(row, maxSeqLen)

                    val tgtMaskInner = tgtMaskVec.dataVector as TinyIntVector
                    val tgtMaskStart = tgtMaskVec.startNewValue(row)
                    for (i in 0 until maxSeqLen) {
                        tgtMaskInner.setSafe(tgtMaskStart + i, tgtMask[i].toInt())
                    }
                    tgtMaskVec.endValue(row, maxSeqLen)
                }

                root.rowCount = records.size

                FileOutputStream(file).use { fos ->
                    ArrowFileWriter(root, null, fos.channel).use { writer ->
                        writer.start()
                        writer.writeBatch()
                        writer.end()
                    }
                }
            }
        } finally {
            allocator.close()
        }
    }

    private fun createPoolRecords(prefix: String, prov: String, count: Int): List<SampleRecord> {
        val rng = java.util.Random(prefix.hashCode().toLong())
        return (1..count).map { idx ->
            val srcLen = rng.nextInt(5) + 3
            val tgtLen = rng.nextInt(5) + 3
            SampleRecord(
                pairId = "${prefix}_%06d".format(idx),
                provenanceId = prov,
                sourceTokens = IntArray(srcLen) { rng.nextInt(50) + 4 },
                targetTokens = IntArray(tgtLen) { rng.nextInt(100) + 4 }
            )
        }
    }

    private fun runArrowPipelineForModel(config: TransformerConfig) {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "aeris_arrow_gate_${config.name}_${System.currentTimeMillis()}")
        tempDir.mkdirs()

        try {
            // 1. Create Arrow files for GENERAL, COLLOQUIAL, HARDCASE
            val generalFile = File(tempDir, "general_train.arrow")
            val colloquialFile = File(tempDir, "colloquial_train.arrow")
            val hardcaseFile = File(tempDir, "hardcase_train.arrow")

            val genRecords = createPoolRecords("GEN", "indiccorp_general", 8)
            val colRecords = createPoolRecords("COL", "colloquial_chat", 8)
            val hcRecords = createPoolRecords("HC", "phonetic_hardcase", 8)

            writeArrowShard(generalFile, genRecords)
            writeArrowShard(colloquialFile, colRecords)
            writeArrowShard(hardcaseFile, hcRecords)

            assertTrue(generalFile.exists() && generalFile.length() > 0)
            assertTrue(colloquialFile.exists() && colloquialFile.length() > 0)
            assertTrue(hardcaseFile.exists() && hardcaseFile.length() > 0)

            val pools = mapOf(
                "GENERAL" to listOf(generalFile),
                "COLLOQUIAL" to listOf(colloquialFile),
                "HARDCASE" to listOf(hardcaseFile),
                "MIXTURE" to listOf(generalFile, colloquialFile, hardcaseFile)
            )

            // 2. Initialize backend
            DjlPytorchTrainingBackend().use { backend ->
                backend.initialize(
                    config = config,
                    device = "cpu",
                    seed = 42L,
                    learningRate = if (config == TransformerConfig.STUDENT_M) 2e-6 else 1e-4,
                    studentPadTokenId = PAD_TOKEN_ID
                )

                // 3. Test each pool end-to-end
                for ((poolName, files) in pools) {
                    ArrowTrainingDataset(files).use { dataset ->
                        val expectedCount = if (poolName == "MIXTURE") 24L else 8L
                        assertEquals("Record count mismatch for $poolName", expectedCount, dataset.recordCount)

                        val batchIterator = dataset.batchIterator(
                            BatchConfig(batchSize = 4, shuffle = false)
                        )

                        var batchesRun = 0
                        while (batchIterator.hasNext()) {
                            val batch = batchIterator.next()
                            assertEquals(4, batch.batchSize)

                            // Verify pairId & provenanceId traceability
                            for (i in 0 until batch.batchSize) {
                                val pid = batch.pairIds[i]
                                val prov = batch.provenanceIds[i]
                                assertTrue("pairId must not be empty: $pid", pid.isNotBlank())
                                assertTrue("provenanceId must not be empty: $prov", prov.isNotBlank())
                                when (poolName) {
                                    "GENERAL" -> {
                                        assertTrue("pairId must start with GEN: $pid", pid.startsWith("GEN_"))
                                        assertEquals("indiccorp_general", prov)
                                    }
                                    "COLLOQUIAL" -> {
                                        assertTrue("pairId must start with COL: $pid", pid.startsWith("COL_"))
                                        assertEquals("colloquial_chat", prov)
                                    }
                                    "HARDCASE" -> {
                                        assertTrue("pairId must start with HC: $pid", pid.startsWith("HC_"))
                                        assertEquals("phonetic_hardcase", prov)
                                    }
                                }
                            }

                            var lastLoss = 0.0f
                            // Full training step: Arrow batch → DJL tensors → Forward → Loss → Backward → Optimizer
                            val stepResult = backend.trainBatch(batch)
                            lastLoss = stepResult.loss
                            println("    [$poolName] batch $batchesRun: loss=${stepResult.loss}")

                            // Loss Gate: finite and non-negative
                            assertTrue("$poolName step: loss must be finite (loss=${stepResult.loss})", stepResult.isFinite)
                            assertTrue("$poolName step: loss must be non-negative (loss=${stepResult.loss})", stepResult.loss >= 0.0f)
                            assertFalse("$poolName step: loss must not be NaN", stepResult.loss.isNaN())
                            assertFalse("$poolName step: loss must not be Inf", stepResult.loss.isInfinite())
                            assertTrue("$poolName step: valid token count must be positive", stepResult.validTokenCount > 0)

                            batchesRun++
                        }

                        val expectedBatches = (expectedCount / 4).toInt()
                        assertEquals("All batches must be processed for $poolName", expectedBatches, batchesRun)
                        println("  [PASS] ${config.name} pool $poolName: $batchesRun batches trained")
                    }
                }
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testRealArrowCpuGateStudentS() {
        println("\n=== Real Arrow CPU Gate: Student S ===")
        runArrowPipelineForModel(TransformerConfig.STUDENT_S)
    }

    @Test
    fun testRealArrowCpuGateStudentM() {
        println("\n=== Real Arrow CPU Gate: Student M ===")
        runArrowPipelineForModel(TransformerConfig.STUDENT_M)
    }
}
