package com.aeris.training.backend

import org.apache.arrow.memory.RootAllocator
import org.apache.arrow.vector.IntVector
import org.apache.arrow.vector.TinyIntVector
import org.apache.arrow.vector.VarCharVector
import org.apache.arrow.vector.complex.ListVector
import org.apache.arrow.vector.ipc.ArrowFileReader
import java.io.File
import java.io.FileInputStream
import java.util.Random

data class TrainingRecord(
    val pairId: String,
    val provenanceId: String,
    val sourceTokenIds: IntArray,
    val targetTokenIds: IntArray,
    val sourceLength: Int,
    val targetLength: Int,
    val sourcePaddingMask: BooleanArray,
    val targetPaddingMask: BooleanArray
)

data class TrainingBatch(
    val batchSize: Int,
    val sourceIds: Array<IntArray>,
    val targetIds: Array<IntArray>,
    val sourceLengths: IntArray,
    val targetLengths: IntArray,
    val sourcePaddingMask: Array<BooleanArray>,
    val targetPaddingMask: Array<BooleanArray>,
    val pairIds: List<String>,
    val provenanceIds: List<String>,
    // Precise stage timing metrics (Arrow host-side caching)
    val hostDataAccessMs: Long = 0L,
    val batchMaterializationMs: Long = 0L,
    val hostToDeviceTransferMs: Long = 0L,
    val targetInputIds: Array<IntArray>? = null
)

data class BatchConfig(
    val batchSize: Int = 256,
    val shuffle: Boolean = true,
    val seed: Long = 42L
)

/**
 * Backend-neutral Arrow Training Dataset providing memory-mapped host-side training-cache access.
 */
class ArrowTrainingDataset(
    val arrowFiles: List<File>,
    private val maxRecords: Int? = null
) : AutoCloseable {

    private val allocator = RootAllocator()
    private val records = mutableListOf<TrainingRecord>()

    val recordCount: Long
        get() = records.size.toLong()

    init {
        loadAllRecords()
    }

    private fun loadAllRecords() {
        for (file in arrowFiles) {
            if (!file.exists()) continue
            FileInputStream(file).use { fis ->
                ArrowFileReader(fis.channel, allocator).use { reader ->
                    val root = reader.vectorSchemaRoot
                    val pairIdVec = root.getVector("pairId") as VarCharVector
                    val provVec = root.getVector("provenanceId") as VarCharVector
                    val srcIdsVec = root.getVector("sourceTokenIds") as ListVector
                    val tgtIdsVec = root.getVector("targetTokenIds") as ListVector
                    val srcLenVec = root.getVector("sourceLength") as IntVector
                    val tgtLenVec = root.getVector("targetLength") as IntVector
                    val srcMaskVec = root.getVector("sourcePaddingMask") as ListVector
                    val tgtMaskVec = root.getVector("targetPaddingMask") as ListVector

                    while (reader.loadNextBatch()) {
                        val rowCount = root.rowCount
                        for (i in 0 until rowCount) {
                            if (maxRecords != null && records.size >= maxRecords) return
                            val pairId = String(pairIdVec.get(i), Charsets.UTF_8)
                            val prov = String(provVec.get(i), Charsets.UTF_8)
                            val sLen = srcLenVec.get(i)
                            val tLen = tgtLenVec.get(i)

                            val srcInner = srcIdsVec.dataVector as IntVector
                            val srcStart = srcIdsVec.getElementStartIndex(i)
                            val srcEnd = srcIdsVec.getElementEndIndex(i)
                            val sTokens = IntArray(srcEnd - srcStart) { idx -> srcInner.get(srcStart + idx) }

                            val tgtInner = tgtIdsVec.dataVector as IntVector
                            val tgtStart = tgtIdsVec.getElementStartIndex(i)
                            val tgtEnd = tgtIdsVec.getElementEndIndex(i)
                            val tTokens = IntArray(tgtEnd - tgtStart) { idx -> tgtInner.get(tgtStart + idx) }

                            val srcMaskInner = srcMaskVec.dataVector as TinyIntVector
                            val sMaskStart = srcMaskVec.getElementStartIndex(i)
                            val sMaskEnd = srcMaskVec.getElementEndIndex(i)
                            val sMask = BooleanArray(sMaskEnd - sMaskStart) { idx -> srcMaskInner.get(sMaskStart + idx).toInt() != 0 }

                            val tgtMaskInner = tgtMaskVec.dataVector as TinyIntVector
                            val tMaskStart = tgtMaskVec.getElementStartIndex(i)
                            val tMaskEnd = tgtMaskVec.getElementEndIndex(i)
                            val tMask = BooleanArray(tMaskEnd - tMaskStart) { idx -> tgtMaskInner.get(tMaskStart + idx).toInt() != 0 }

                            records.add(
                                TrainingRecord(
                                    pairId = pairId,
                                    provenanceId = prov,
                                    sourceTokenIds = sTokens,
                                    targetTokenIds = tTokens,
                                    sourceLength = sLen,
                                    targetLength = tLen,
                                    sourcePaddingMask = sMask,
                                    targetPaddingMask = tMask
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    fun record(index: Long): TrainingRecord {
        require(index in 0 until records.size) { "Index $index out of bounds: 0..${records.size - 1}" }
        return records[index.toInt()]
    }

    fun iterator(): Iterator<TrainingRecord> = records.iterator()

    fun shuffledIterator(seed: Long): Iterator<TrainingRecord> {
        val shuffled = records.toMutableList()
        val rng = Random(seed)
        shuffled.shuffle(rng)
        return shuffled.iterator()
    }

    fun batchIterator(config: BatchConfig): Iterator<TrainingBatch> {
        val source = if (config.shuffle) {
            val list = records.toMutableList()
            list.shuffle(Random(config.seed))
            list
        } else {
            records
        }

        return iterator {
            var idx = 0
            while (idx < source.size) {
                val t0 = System.currentTimeMillis()
                val chunk = source.subList(idx, minOf(idx + config.batchSize, source.size))
                idx += config.batchSize
                val tHostAccess = System.currentTimeMillis() - t0

                val tMatStart = System.currentTimeMillis()
                val bSize = chunk.size
                val sIds = Array(bSize) { chunk[it].sourceTokenIds }
                val tIds = Array(bSize) { chunk[it].targetTokenIds }
                val sLens = IntArray(bSize) { chunk[it].sourceLength }
                val tLens = IntArray(bSize) { chunk[it].targetLength }
                val sMasks = Array(bSize) { chunk[it].sourcePaddingMask }
                val tMasks = Array(bSize) { chunk[it].targetPaddingMask }
                val pIds = chunk.map { it.pairId }
                val provIds = chunk.map { it.provenanceId }
                val tMat = System.currentTimeMillis() - tMatStart

                yield(
                    TrainingBatch(
                        batchSize = bSize,
                        sourceIds = sIds,
                        targetIds = tIds,
                        sourceLengths = sLens,
                        targetLengths = tLens,
                        sourcePaddingMask = sMasks,
                        targetPaddingMask = tMasks,
                        pairIds = pIds,
                        provenanceIds = provIds,
                        hostDataAccessMs = tHostAccess,
                        batchMaterializationMs = tMat,
                        hostToDeviceTransferMs = 0L // To be tracked once concrete native GPU backend is attached
                    )
                )
            }
        }
    }

    override fun close() {
        allocator.close()
    }
}
