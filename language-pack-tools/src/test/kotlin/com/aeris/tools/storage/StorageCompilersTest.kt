package com.aeris.tools.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StorageCompilersTest {

    @Test
    fun testEndToEndStoragePipeline() {
        val tempDir = File.createTempFile("storage_test", "").also { it.delete(); it.mkdirs() }
        tempDir.deleteOnExit()

        try {
            // 1. Create sample canonical TSV
            val tsvFile = File(tempDir, "sample_general.tsv")
            tsvFile.writeText(
                """
                # SAMPLE_GENERAL_TRAIN
                namaste	नमस्ते	AK-Freq
                shant	शांत	AK-Freq
                bharat	भारत	AK-Freq
                delhi	दिल्ली	AK-Freq
                """.trimIndent()
            )

            // 2. Compile to Parquet
            val parquetFile = File(tempDir, "general.parquet")
            val parquetSummary = ParquetTrainingDataCompiler.compileGeneral(tsvFile, parquetFile)
            assertEquals("GENERAL", parquetSummary.datasetClass)
            assertEquals(4L, parquetSummary.recordCount)
            assertTrue(parquetFile.exists())
            assertTrue(parquetFile.length() > 0)

            // 3. Compile to Arrow IPC shards (test 2 shards)
            val arrowDir = File(tempDir, "arrow_shards")
            val arrowManifest = ArrowTrainingCacheCompiler.compileParquetToArrowShards(
                parquetFile = parquetFile,
                outputDir = arrowDir,
                datasetClass = "GENERAL",
                shardCount = 2,
                tokenizer = CanonicalStudentTokenizer
            )
            assertEquals(4L, arrowManifest.totalRecordCount)
            assertEquals(2, arrowManifest.shardCount)
            assertEquals(CanonicalStudentTokenizer.hash, arrowManifest.tokenizerHash)

            // 4. Verify Storage Integrity
            val result = TrainingStorageIntegrityVerifier.verifyDataset(
                datasetClass = "GENERAL",
                canonicalTsv = tsvFile,
                parquetFile = parquetFile,
                arrowDirOrFile = arrowDir,
                fullScan = true,
                expectedCount = 4L
            )


            assertTrue("Expected 0 errors, got: ${result.errors}", result.errors.isEmpty())
            assertTrue(result.canonicalParquetIdentityVerified)
            assertTrue(result.parquetArrowIdentityVerified)
            assertTrue(result.pairIdContinuityVerified)
            assertTrue(result.provenanceContinuityVerified)
            assertTrue(result.nfcNormalizationVerified)
            assertTrue(result.romanNormalizationVerified)
            assertTrue(result.tokenizerHashVerified)
            assertEquals(4L, result.canonicalRowCount)
            assertEquals(4L, result.parquetRowCount)
            assertEquals(4L, result.arrowRowCount)
            assertEquals(4L, result.sampleVerifiedCount)

            // A successful read of one valid shard must still fail the whole-dataset count.
            val oneShard = arrowDir.listFiles()!!.filter { it.extension == "arrow" }.minBy { it.name }
            val partial = TrainingStorageIntegrityVerifier.verifyDataset(
                datasetClass = "GENERAL",
                canonicalTsv = tsvFile,
                parquetFile = parquetFile,
                arrowDirOrFile = oneShard,
                fullScan = true,
                expectedCount = 4L
            )
            assertTrue(partial.canonicalParquetIdentityVerified)
            assertFalse(partial.parquetArrowIdentityVerified)
            assertTrue(partial.errors.any { it.contains("Arrow count") })
            assertEquals(2L, partial.arrowRowCount)
            assertEquals(2L, partial.sampleVerifiedCount)

        } finally {
            tempDir.deleteRecursively()
        }
    }
}
