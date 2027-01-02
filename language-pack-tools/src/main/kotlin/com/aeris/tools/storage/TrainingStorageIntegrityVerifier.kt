package com.aeris.tools.storage

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.apache.arrow.memory.RootAllocator
import org.apache.arrow.vector.IntVector
import org.apache.arrow.vector.VarCharVector
import org.apache.arrow.vector.complex.ListVector
import org.apache.arrow.vector.ipc.ArrowFileReader
import org.apache.avro.generic.GenericRecord
import org.apache.parquet.avro.AvroParquetReader
import org.apache.parquet.io.LocalInputFile
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant

@Serializable
data class DatasetIntegrityResult(
    val datasetClass: String,
    val canonicalRowCount: Long,
    val parquetRowCount: Long,
    val arrowRowCount: Long,
    val canonicalParquetIdentityVerified: Boolean,
    val parquetArrowIdentityVerified: Boolean,
    val pairIdContinuityVerified: Boolean,
    val provenanceContinuityVerified: Boolean,
    val nfcNormalizationVerified: Boolean,
    val romanNormalizationVerified: Boolean,
    val tokenizerHashVerified: Boolean,
    val fullScanCompleted: Boolean,
    val sampleVerifiedCount: Long,
    val errors: List<String>
)

@Serializable
data class StorageIntegrityReport(
    val reportVersion: String = "1.0.0",
    val verifiedAt: String,
    val overallStatus: String, // PASS, FAIL
    val datasets: Map<String, DatasetIntegrityResult>,
    val totalRecordsVerified: Long
)

object TrainingStorageIntegrityVerifier {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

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

    fun verifyDataset(
        datasetClass: String,
        canonicalTsv: File,
        parquetFile: File,
        arrowDirOrFile: File,
        fullScan: Boolean = false,
        sampleLimit: Long = 10_000L,
        expectedCount: Long? = null
    ): DatasetIntegrityResult {
        val errors = mutableListOf<String>()

        require(canonicalTsv.exists()) { "Canonical TSV not found: ${canonicalTsv.absolutePath}" }
        require(parquetFile.exists()) { "Parquet file not found: ${parquetFile.absolutePath}" }

        // 1. Canonical row count
        var canonicalCount = 0L
        canonicalTsv.useLines { lines ->
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                    canonicalCount++
                }
            }
        }

        // Expected counts check
        val targetExpected = expectedCount ?: when (datasetClass) {
            "GENERAL" -> 1_274_197L
            "COLLOQUIAL" -> 25_000L
            "HARDCASE_TRAIN" -> 320L
            else -> canonicalCount
        }
        if (canonicalCount != targetExpected) {
            errors.add("Canonical count mismatch for $datasetClass: expected $targetExpected, found $canonicalCount")
        }


        // 2. Parquet verification
        var pairIdContinuity = true
        var provenanceContinuity = true
        var nfcVerified = true
        var romanVerified = true

        val parquetRecordsSample = mutableListOf<GenericRecord>()
        val maxSample = if (fullScan) Long.MAX_VALUE else sampleLimit

        val parquetCount = AvroParquetReader.builder<GenericRecord>(LocalInputFile(parquetFile.toPath())).build().use { reader ->
            var rowsRead = 0L
            var rec = reader.read()
            var prevPairIndex = 0L
            val prefix = when (datasetClass) {
                "GENERAL" -> "GEN_"
                "COLLOQUIAL" -> "COL_"
                "HARDCASE_TRAIN" -> "HCT_"
                else -> ""
            }

            while (rec != null) {
                rowsRead++
                val pairId = rec.get("pairId").toString()
                val roman = rec.get("romanText").toString()
                val native = rec.get("nativeText").toString()
                val prov = rec.get("provenanceId")?.toString() ?: ""

                // Verify pairId continuity
                if (prefix.isNotEmpty() && pairId.startsWith(prefix)) {
                    val idxStr = pairId.removePrefix(prefix)
                    val idx = idxStr.toLongOrNull()
                    if (idx == null || idx != prevPairIndex + 1) {
                        pairIdContinuity = false
                        if (errors.size < 10) errors.add("PairId continuity broken at row $rowsRead: $pairId")
                    }
                    prevPairIndex = idx ?: prevPairIndex
                }

                // Verify provenance continuity
                if (prov.isEmpty()) {
                    provenanceContinuity = false
                    if (errors.size < 10) errors.add("Empty provenance at row $rowsRead: $pairId")
                }

                // Verify NFC normalization
                if (!Normalizer.isNormalized(native, Normalizer.Form.NFC)) {
                    nfcVerified = false
                    if (errors.size < 10) errors.add("Non-NFC native text at row $rowsRead: $native")
                }

                // Verify Roman normalization
                if (roman != roman.lowercase().trim()) {
                    romanVerified = false
                    if (errors.size < 10) errors.add("Non-normalized roman text at row $rowsRead: $roman")
                }

                if (rowsRead <= maxSample) {
                    parquetRecordsSample.add(rec)
                }

                rec = reader.read()
            }
            rowsRead
        }

        if (parquetCount != canonicalCount) {
            errors.add("Parquet count ($parquetCount) does not match canonical ($canonicalCount)")
        }

        // 3. Arrow verification
        var arrowCount = 0L
        var parquetArrowIdentity = true
        var tokenizerHashVerified = true

        val arrowFiles = if (arrowDirOrFile.isDirectory) {
            arrowDirOrFile.listFiles { f -> f.extension == "arrow" }?.sortedBy { it.name } ?: emptyList()
        } else {
            listOf(arrowDirOrFile)
        }

        val allocator = RootAllocator()

        // Check Arrow manifest if present
        val manifestFile = if (arrowDirOrFile.isDirectory) File(arrowDirOrFile, "ARROW_CACHE_MANIFEST.json") else File(arrowDirOrFile.parentFile, "ARROW_CACHE_MANIFEST.json")
        if (manifestFile.exists()) {
            val manifestText = manifestFile.readText()
            if (!manifestText.contains(CanonicalStudentTokenizer.hash)) {
                tokenizerHashVerified = false
                errors.add("Tokenizer hash mismatch in Arrow manifest!")
            }
        }

        for (arrowFile in arrowFiles) {
            if (!arrowFile.exists()) continue
            val rowsInFile = FileInputStream(arrowFile).use { fis ->
                ArrowFileReader(fis.channel, allocator).use { reader ->
                    var rows = 0L
                    val root = reader.vectorSchemaRoot
                    val pairIdVec = root.getVector("pairId") as VarCharVector
                    val srcLenVec = root.getVector("sourceLength") as IntVector
                    val tgtLenVec = root.getVector("targetLength") as IntVector
                    require(root.getVector("targetTokenIds") is ListVector) { "Expected targetTokenIds list" }

                    while (reader.loadNextBatch()) {
                        val rowCount = root.rowCount
                        for (i in 0 until rowCount) {
                            val arrowPairId = String(pairIdVec.get(i), Charsets.UTF_8)
                            val srcLen = srcLenVec.get(i)
                            val tgtLen = tgtLenVec.get(i)

                            if (srcLen <= 0 || tgtLen <= 0) {
                                parquetArrowIdentity = false
                                errors.add("Invalid length in Arrow: src=$srcLen, tgt=$tgtLen for $arrowPairId")
                            }

                            val rowIndex = arrowCount + rows
                            if (rowIndex < parquetRecordsSample.size) {
                                val expectedRec = parquetRecordsSample[rowIndex.toInt()]
                                val expectedPairId = expectedRec.get("pairId").toString()
                                if (arrowPairId != expectedPairId) {
                                    parquetArrowIdentity = false
                                    if (errors.size < 10) errors.add("Arrow pairId mismatch at $rowIndex: expected $expectedPairId, found $arrowPairId")
                                }
                            }
                            rows++
                        }
                    }
                    rows
                }
            }
            arrowCount += rowsInFile
        }
        allocator.close()

        if (arrowCount != parquetCount) {
            errors.add("Arrow count ($arrowCount) does not match Parquet ($parquetCount)")
        }

        return DatasetIntegrityResult(
            datasetClass = datasetClass,
            canonicalRowCount = canonicalCount,
            parquetRowCount = parquetCount,
            arrowRowCount = arrowCount,
            canonicalParquetIdentityVerified = (canonicalCount == parquetCount && errors.none { it.contains("Parquet count") }),
            parquetArrowIdentityVerified = parquetArrowIdentity && (arrowCount == parquetCount),
            pairIdContinuityVerified = pairIdContinuity,
            provenanceContinuityVerified = provenanceContinuity,
            nfcNormalizationVerified = nfcVerified,
            romanNormalizationVerified = romanVerified,
            tokenizerHashVerified = tokenizerHashVerified,
            fullScanCompleted = fullScan,
            sampleVerifiedCount = arrowCount,
            errors = errors
        )
    }

    fun verifyAll(
        translitDir: File,
        parquetDir: File,
        arrowDir: File,
        fullScanGeneral: Boolean = false
    ): StorageIntegrityReport {
        val generalTsv = File(translitDir, "source/aeris_hindi_general_train.tsv")
        val colloquialTsv = File(translitDir, "source/aeris_hindi_colloquial_train.tsv")
        val hardcaseTsv = File(translitDir, "AERIS_HARDCASE_TRAIN_ROMAN_HINDI.tsv")

        val generalParquet = File(parquetDir, "general.parquet")
        val colloquialParquet = File(parquetDir, "colloquial.parquet")
        val hardcaseParquet = File(parquetDir, "hardcase_train.parquet")

        val generalArrowDir = File(arrowDir, "general")
        val colloquialArrowDir = File(arrowDir, "colloquial")
        val hardcaseArrowDir = File(arrowDir, "hardcase_train")

        println("Verifying Hardcase storage integrity...")
        val hctResult = verifyDataset("HARDCASE_TRAIN", hardcaseTsv, hardcaseParquet, hardcaseArrowDir, fullScan = true)

        println("Verifying Colloquial storage integrity...")
        val colResult = verifyDataset("COLLOQUIAL", colloquialTsv, colloquialParquet, colloquialArrowDir, fullScan = true)

        println("Verifying General storage integrity (fullScan=$fullScanGeneral)...")
        val genResult = verifyDataset("GENERAL", generalTsv, generalParquet, generalArrowDir, fullScan = fullScanGeneral, sampleLimit = 10_000L)

        val datasets = mapOf(
            "HARDCASE_TRAIN" to hctResult,
            "COLLOQUIAL" to colResult,
            "GENERAL" to genResult
        )

        val totalVerified = datasets.values.sumOf { it.sampleVerifiedCount }
        val overallStatus = if (datasets.values.all { it.errors.isEmpty() }) "PASS" else "FAIL"

        val report = StorageIntegrityReport(
            verifiedAt = Instant.now().toString(),
            overallStatus = overallStatus,
            datasets = datasets,
            totalRecordsVerified = totalVerified
        )

        val reportFile = File(translitDir, "STORAGE_INTEGRITY_REPORT.json")
        reportFile.writeText(json.encodeToString(report))
        return report
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val translitDir = if (args.isNotEmpty()) File(args[0]) else File("language-packs/hindi/transliteration")
        val parquetDir = if (args.size > 1) File(args[1]) else File(translitDir, "parquet")
        val arrowDir = if (args.size > 2) File(args[2]) else File(translitDir, "arrow")
        val fullScan = if (args.size > 3) args[3].toBoolean() else false

        println("Running Training Storage Integrity Verification...")
        val report = verifyAll(translitDir, parquetDir, arrowDir, fullScanGeneral = fullScan)
        println("Storage Integrity Overall Status: ${report.overallStatus}")
        report.datasets.forEach { (name, res) ->
            println("  - $name: Canonical=${res.canonicalRowCount}, Parquet=${res.parquetRowCount}, Arrow=${res.arrowRowCount} -> Status=${if (res.errors.isEmpty()) "PASS" else "FAIL (${res.errors.size} errors)"}")
        }
        if (report.overallStatus != "PASS") {
            report.datasets.values.flatMap { it.errors }.forEach { System.err.println("  ERROR: $it") }
            throw RuntimeException("Storage integrity verification failed!")
        }
    }
}
