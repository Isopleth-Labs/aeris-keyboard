package com.aeris.tools.storage

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
import org.apache.avro.generic.GenericRecord
import org.apache.parquet.avro.AvroParquetReader
import org.apache.parquet.io.LocalInputFile
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant

@Serializable
data class ArrowShardInfo(
    val shardIndex: Int,
    val fileName: String,
    val recordCount: Long,
    val sha256: String
)

@Serializable
data class ArrowCacheManifest(
    val manifestVersion: String = "1.0.0",
    val datasetClass: String,
    val totalRecordCount: Long,
    val shardCount: Int,
    val tokenizerName: String,
    val tokenizerHash: String,
    val sourceParquetSha256: String,
    val shards: List<ArrowShardInfo>,
    val compiledAt: String
)

interface AerisTokenizer {
    val name: String
    val hash: String
    fun encodeSource(text: String, maxLen: Int = 64): TokenizedSequence
    fun encodeTarget(text: String, maxLen: Int = 64): TokenizedSequence
}

data class TokenizedSequence(
    val tokenIds: List<Int>,
    val length: Int,
    val paddingMask: List<Byte> // 0 = valid token, 1 = pad
)

object CanonicalStudentTokenizer : AerisTokenizer {
    override val name: String = "AerisStudentCharTokenizer_V1"

    // Canonical Devanagari 128-token vocabulary
    val targetVocab: List<String> by lazy {
        val base = mutableListOf("<pad>", "<s>", "</s>", "<unk>")
        val chars = listOf(
            "अ", "आ", "इ", "ई", "उ", "ऊ", "ऋ", "ए", "ऐ", "ओ", "औ",
            "ऑ", "ऍ",
            "क", "ख", "ग", "घ", "ङ",
            "च", "छ", "ज", "झ", "ञ",
            "ट", "ठ", "ड", "ढ", "ण",
            "त", "थ", "द", "ध", "न",
            "प", "फ", "ब", "भ", "म",
            "य", "र", "ल", "व",
            "श", "ष", "स", "ह",
            "क़", "ख़", "ग़", "ज़", "ड़", "ढ़", "फ़", "य़", "ऩ", "ऴ", "ऱ",
            "ा", "ि", "ी", "ु", "ू", "ृ", "े", "ै", "ो", "ौ",
            "ॉ", "ॅ", "ॊ",
            "ं", "ः", "ँ", "्", "़", "ऽ",
            "ॐ", "ॠ", "ळ",
            "।", "॥", "-", "'", " ", ".", ",", "?", "!",
            "०", "१", "२", "३", "४", "५", "६", "७", "८", "९",
            "0", "1", "2", "3", "4", "5", "6", "7", "8", "9"
        )
        for (c in chars) {
            val norm = Normalizer.normalize(c, Normalizer.Form.NFC)
            if (!base.contains(norm)) base.add(norm)
        }
        while (base.size < 128) {
            base.add("<reserved_${base.size}>")
        }
        base.take(128)
    }

    val sourceVocab: List<String> by lazy {
        val base = mutableListOf("<pad>", "<s>", "</s>", "<unk>")
        for (c in 'a'..'z') base.add(c.toString())
        for (c in '0'..'9') base.add(c.toString())
        val punct = listOf(" ", "-", "'", ".", ",", "!", "?")
        for (p in punct) {
            if (!base.contains(p)) base.add(p)
        }
        while (base.size < 64) {
            base.add("<reserved_${base.size}>")
        }
        base.take(64)
    }

    private val targetMap: Map<String, Int> by lazy {
        targetVocab.mapIndexed { idx, tok -> tok to idx }.toMap()
    }

    private val sourceMap: Map<String, Int> by lazy {
        sourceVocab.mapIndexed { idx, tok -> tok to idx }.toMap()
    }

    override val hash: String by lazy {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(targetVocab.joinToString(",").toByteArray(Charsets.UTF_8))
        md.update(sourceVocab.joinToString(",").toByteArray(Charsets.UTF_8))
        md.digest().joinToString("") { "%02x".format(it) }
    }

    override fun encodeSource(text: String, maxLen: Int): TokenizedSequence {
        val norm = Normalizer.normalize(text.trim().lowercase(), Normalizer.Form.NFC)
        val ids = mutableListOf(1) // <s>
        for (c in norm) {
            val s = c.toString()
            ids.add(sourceMap[s] ?: 3)
            if (ids.size >= maxLen - 1) break
        }
        ids.add(2) // </s>
        val actualLen = ids.size
        val mask = mutableListOf<Byte>()
        for (i in 0 until actualLen) mask.add(0.toByte())
        while (ids.size < maxLen) {
            ids.add(0) // <pad>
            mask.add(1.toByte())
        }
        return TokenizedSequence(ids.take(maxLen), actualLen, mask.take(maxLen))
    }

    override fun encodeTarget(text: String, maxLen: Int): TokenizedSequence {
        val norm = Normalizer.normalize(text.trim(), Normalizer.Form.NFC)
        val ids = mutableListOf(1) // <s>
        for (c in norm) {
            val s = c.toString()
            ids.add(targetMap[s] ?: 3)
            if (ids.size >= maxLen - 1) break
        }
        ids.add(2) // </s>
        val actualLen = ids.size
        val mask = mutableListOf<Byte>()
        for (i in 0 until actualLen) mask.add(0.toByte())
        while (ids.size < maxLen) {
            ids.add(0) // <pad>
            mask.add(1.toByte())
        }
        return TokenizedSequence(ids.take(maxLen), actualLen, mask.take(maxLen))
    }
}

object ArrowTrainingCacheCompiler {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    val ARROW_CACHE_SCHEMA: Schema by lazy {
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

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            var bytesRead: Int
            while (input.read(buffer).also { bytesRead = it } != -1) {
                digest.update(buffer, 0, bytesRead)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun compileParquetToArrowShards(
        parquetFile: File,
        outputDir: File,
        datasetClass: String,
        shardCount: Int = 8,
        tokenizer: AerisTokenizer = CanonicalStudentTokenizer,
        maxLen: Int = 64
    ): ArrowCacheManifest {
        require(parquetFile.exists()) { "Parquet file not found: ${parquetFile.absolutePath}" }
        outputDir.mkdirs()

        val sourceParquetSha256 = computeFileSha256(parquetFile)
        val allocator = RootAllocator()
        val schema = ARROW_CACHE_SCHEMA

        // Determine total rows first
        val inputFile = LocalInputFile(parquetFile.toPath())
        var totalCount = 0L
        AvroParquetReader.builder<GenericRecord>(inputFile).build().use { reader ->
            while (reader.read() != null) {
                totalCount++
            }
        }

        val rowsPerShard = if (shardCount > 1) {
            (totalCount + shardCount - 1) / shardCount
        } else {
            totalCount
        }

        val shardInfos = mutableListOf<ArrowShardInfo>()

        AvroParquetReader.builder<GenericRecord>(LocalInputFile(parquetFile.toPath())).build().use { reader ->
            for (shardIdx in 0 until shardCount) {
                val shardFileName = if (shardCount > 1) "shard_%03d.arrow".format(shardIdx) else "${parquetFile.nameWithoutExtension}.arrow"
                val shardFile = File(outputDir, shardFileName)
                if (shardFile.exists()) shardFile.delete()

                var shardRecords = 0L
                val root = VectorSchemaRoot.create(schema, allocator)
                val pairIdVec = root.getVector("pairId") as VarCharVector
                val provVec = root.getVector("provenanceId") as VarCharVector
                val srcIdsVec = root.getVector("sourceTokenIds") as ListVector
                val tgtIdsVec = root.getVector("targetTokenIds") as ListVector
                val srcLenVec = root.getVector("sourceLength") as IntVector
                val tgtLenVec = root.getVector("targetLength") as IntVector
                val srcMaskVec = root.getVector("sourcePaddingMask") as ListVector
                val tgtMaskVec = root.getVector("targetPaddingMask") as ListVector

                val fos = FileOutputStream(shardFile)
                val writer = ArrowFileWriter(root, null, fos.channel)
                writer.start()

                var batchRow = 0
                val batchLimit = 8192

                root.allocateNew()

                var record = reader.read()
                while (record != null) {
                    val pairId = record.get("pairId").toString()
                    val roman = record.get("romanText").toString()
                    val native = record.get("nativeText").toString()
                    val prov = record.get("provenanceId")?.toString() ?: ""

                    val srcTok = tokenizer.encodeSource(roman, maxLen)
                    val tgtTok = tokenizer.encodeTarget(native, maxLen)

                    pairIdVec.setSafe(batchRow, pairId.toByteArray(Charsets.UTF_8))
                    provVec.setSafe(batchRow, prov.toByteArray(Charsets.UTF_8))
                    srcLenVec.setSafe(batchRow, srcTok.length)
                    tgtLenVec.setSafe(batchRow, tgtTok.length)

                    // Write sourceTokenIds list
                    val srcInner = srcIdsVec.dataVector as IntVector
                    val srcStart = srcIdsVec.startNewValue(batchRow)
                    for (i in 0 until srcTok.tokenIds.size) {
                        srcInner.setSafe(srcStart + i, srcTok.tokenIds[i])
                    }
                    srcIdsVec.endValue(batchRow, srcTok.tokenIds.size)

                    // Write targetTokenIds list
                    val tgtInner = tgtIdsVec.dataVector as IntVector
                    val tgtStart = tgtIdsVec.startNewValue(batchRow)
                    for (i in 0 until tgtTok.tokenIds.size) {
                        tgtInner.setSafe(tgtStart + i, tgtTok.tokenIds[i])
                    }
                    tgtIdsVec.endValue(batchRow, tgtTok.tokenIds.size)

                    // Write sourcePaddingMask list
                    val srcMaskInner = srcMaskVec.dataVector as TinyIntVector
                    val srcMaskStart = srcMaskVec.startNewValue(batchRow)
                    for (i in 0 until srcTok.paddingMask.size) {
                        srcMaskInner.setSafe(srcMaskStart + i, srcTok.paddingMask[i].toInt())
                    }
                    srcMaskVec.endValue(batchRow, srcTok.paddingMask.size)

                    // Write targetPaddingMask list
                    val tgtMaskInner = tgtMaskVec.dataVector as TinyIntVector
                    val tgtMaskStart = tgtMaskVec.startNewValue(batchRow)
                    for (i in 0 until tgtTok.paddingMask.size) {
                        tgtMaskInner.setSafe(tgtMaskStart + i, tgtTok.paddingMask[i].toInt())
                    }
                    tgtMaskVec.endValue(batchRow, tgtTok.paddingMask.size)

                    batchRow++
                    shardRecords++

                    val shardReachedEnd = (shardIdx < shardCount - 1 && shardRecords >= rowsPerShard)
                    val batchFull = (batchRow >= batchLimit)

                    if (batchFull || shardReachedEnd) {
                        root.setRowCount(batchRow)
                        writer.writeBatch()
                        root.clear()
                        root.allocateNew()
                        batchRow = 0
                    }

                    if (shardReachedEnd) {
                        break
                    }
                    record = reader.read()
                }

                if (batchRow > 0) {
                    root.setRowCount(batchRow)
                    writer.writeBatch()
                }
                writer.end()
                writer.close()
                fos.close()
                root.close()

                val shardSha256 = computeFileSha256(shardFile)
                shardInfos.add(
                    ArrowShardInfo(
                        shardIndex = shardIdx,
                        fileName = shardFileName,
                        recordCount = shardRecords,
                        sha256 = shardSha256
                    )
                )

                if (record == null && shardIdx < shardCount - 1) {
                    break
                }
            }
        }
        allocator.close()

        val manifest = ArrowCacheManifest(
            manifestVersion = "1.0.0",
            datasetClass = datasetClass,
            totalRecordCount = shardInfos.sumOf { it.recordCount },
            shardCount = shardInfos.size,
            tokenizerName = tokenizer.name,
            tokenizerHash = tokenizer.hash,
            sourceParquetSha256 = sourceParquetSha256,
            shards = shardInfos,
            compiledAt = Instant.now().toString()
        )

        val manifestFile = File(outputDir, "ARROW_CACHE_MANIFEST.json")
        manifestFile.writeText(json.encodeToString(manifest))
        return manifest
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val parquetDir = if (args.isNotEmpty()) File(args[0]) else File("language-packs/hindi/transliteration/parquet")
        val arrowDir = if (args.size > 1) File(args[1]) else File("language-packs/hindi/transliteration/arrow")
        val generalShards = if (args.size > 2) args[2].toInt() else 8

        println("Compiling Arrow IPC caches from ${parquetDir.absolutePath} to ${arrowDir.absolutePath}...")
        val genParquet = File(parquetDir, "general.parquet")
        val colParquet = File(parquetDir, "colloquial.parquet")
        val hctParquet = File(parquetDir, "hardcase_train.parquet")

        if (genParquet.exists()) {
            val genManifest = compileParquetToArrowShards(
                parquetFile = genParquet,
                outputDir = File(arrowDir, "general"),
                datasetClass = "GENERAL",
                shardCount = generalShards
            )
            println("General Arrow cache compiled: ${genManifest.totalRecordCount} rows across ${genManifest.shardCount} shards")
        }

        if (colParquet.exists()) {
            val colManifest = compileParquetToArrowShards(
                parquetFile = colParquet,
                outputDir = File(arrowDir, "colloquial"),
                datasetClass = "COLLOQUIAL",
                shardCount = 1
            )
            println("Colloquial Arrow cache compiled: ${colManifest.totalRecordCount} rows")
        }

        if (hctParquet.exists()) {
            val hctManifest = compileParquetToArrowShards(
                parquetFile = hctParquet,
                outputDir = File(arrowDir, "hardcase_train"),
                datasetClass = "HARDCASE_TRAIN",
                shardCount = 1
            )
            println("Hardcase Arrow cache compiled: ${hctManifest.totalRecordCount} rows")
        }
    }
}
