package com.aeris.tools.storage

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.apache.avro.Schema
import org.apache.avro.generic.GenericData
import org.apache.avro.generic.GenericRecord
import org.apache.parquet.avro.AvroParquetWriter
import org.apache.parquet.hadoop.ParquetFileWriter
import org.apache.parquet.hadoop.metadata.CompressionCodecName
import org.apache.parquet.io.LocalOutputFile
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant

@Serializable
data class ParquetDatasetSummary(
    val datasetClass: String,
    val recordCount: Long,
    val parquetFileName: String,
    val parquetSha256: String,
    val sourceFileName: String,
    val sourceSha256: String,
    val compiledAt: String
)

@Serializable
data class ParquetCompilationManifest(
    val manifestVersion: String = "1.0.0",
    val compiledAt: String,
    val datasets: Map<String, ParquetDatasetSummary>
)

object ParquetTrainingDataCompiler {

    val PARQUET_AVRO_SCHEMA: Schema by lazy {
        val schemaJson = """
            {
              "type": "record",
              "name": "GovernedTrainingPair",
              "namespace": "com.aeris.training.storage",
              "fields": [
                {"name": "pairId", "type": "string"},
                {"name": "romanText", "type": "string"},
                {"name": "nativeText", "type": "string"},
                {"name": "sourceId", "type": "string"},
                {"name": "licenseId", "type": "string"},
                {"name": "provenanceId", "type": "string"},
                {"name": "datasetClass", "type": "string"},
                {"name": "flags", "type": "int"},
                {"name": "parentPairId", "type": ["null", "string"], "default": null},
                {"name": "transformationRule", "type": ["null", "string"], "default": null},
                {"name": "generatorVersion", "type": ["null", "string"], "default": null}
              ]
            }
        """.trimIndent()
        Schema.Parser().parse(schemaJson)
    }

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

    fun compileGeneral(
        inputFile: File,
        outputFile: File
    ): ParquetDatasetSummary {
        require(inputFile.exists()) { "Input file not found: ${inputFile.absolutePath}" }
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val sourceSha256 = computeFileSha256(inputFile)
        val schema = PARQUET_AVRO_SCHEMA
        val localOutput = LocalOutputFile(outputFile.toPath())

        val writer = AvroParquetWriter.builder<GenericRecord>(localOutput)
            .withSchema(schema)
            .withCompressionCodec(CompressionCodecName.SNAPPY)
            .withWriteMode(ParquetFileWriter.Mode.OVERWRITE)
            .build()

        var count = 0L
        inputFile.useLines { lines ->
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val parts = trimmed.split("\t")
                if (parts.size >= 2) {
                    val roman = parts[0].trim().lowercase()
                    val native = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                    val prov = if (parts.size >= 3) parts[2].trim() else "DEFAULT_CLEAN"
                    count++

                    val record = GenericData.Record(schema).apply {
                        put("pairId", "GEN_%07d".format(count))
                        put("romanText", roman)
                        put("nativeText", native)
                        put("sourceId", "IndicCorp_Aksharantar")
                        put("licenseId", "CC0-1.0")
                        put("provenanceId", prov)
                        put("datasetClass", "GENERAL")
                        put("flags", 0)
                        put("parentPairId", null)
                        put("transformationRule", null)
                        put("generatorVersion", null)
                    }
                    writer.write(record)
                }
            }
        }
        writer.close()

        val parquetSha256 = computeFileSha256(outputFile)
        return ParquetDatasetSummary(
            datasetClass = "GENERAL",
            recordCount = count,
            parquetFileName = outputFile.name,
            parquetSha256 = parquetSha256,
            sourceFileName = inputFile.name,
            sourceSha256 = sourceSha256,
            compiledAt = Instant.now().toString()
        )
    }

    fun compileColloquial(
        inputFile: File,
        manifestFile: File?,
        outputFile: File
    ): ParquetDatasetSummary {
        require(inputFile.exists()) { "Input file not found: ${inputFile.absolutePath}" }
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val sourceSha256 = computeFileSha256(inputFile)
        val schema = PARQUET_AVRO_SCHEMA
        val localOutput = LocalOutputFile(outputFile.toPath())

        val writer = AvroParquetWriter.builder<GenericRecord>(localOutput)
            .withSchema(schema)
            .withCompressionCodec(CompressionCodecName.SNAPPY)
            .withWriteMode(ParquetFileWriter.Mode.OVERWRITE)
            .build()

        var count = 0L
        inputFile.useLines { lines ->
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val parts = trimmed.split("\t")
                if (parts.size >= 2) {
                    val roman = parts[0].trim().lowercase()
                    val native = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                    val rule = if (parts.size >= 3) parts[2].trim() else "COLLOQUIAL_RULE"
                    count++

                    val record = GenericData.Record(schema).apply {
                        put("pairId", "COL_%07d".format(count))
                        put("romanText", roman)
                        put("nativeText", native)
                        put("sourceId", "SYNTHETIC_COLLOQUIAL")
                        put("licenseId", "AERIS_INTERNAL")
                        put("provenanceId", rule)
                        put("datasetClass", "COLLOQUIAL")
                        put("flags", 0)
                        put("parentPairId", null)
                        put("transformationRule", rule)
                        put("generatorVersion", "v1.2_disjoint_sms_phonetic")
                    }
                    writer.write(record)
                }
            }
        }
        writer.close()

        val parquetSha256 = computeFileSha256(outputFile)
        return ParquetDatasetSummary(
            datasetClass = "COLLOQUIAL",
            recordCount = count,
            parquetFileName = outputFile.name,
            parquetSha256 = parquetSha256,
            sourceFileName = inputFile.name,
            sourceSha256 = sourceSha256,
            compiledAt = Instant.now().toString()
        )
    }

    fun compileHardcase(
        inputFile: File,
        outputFile: File
    ): ParquetDatasetSummary {
        require(inputFile.exists()) { "Input file not found: ${inputFile.absolutePath}" }
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val sourceSha256 = computeFileSha256(inputFile)
        val schema = PARQUET_AVRO_SCHEMA
        val localOutput = LocalOutputFile(outputFile.toPath())

        val writer = AvroParquetWriter.builder<GenericRecord>(localOutput)
            .withSchema(schema)
            .withCompressionCodec(CompressionCodecName.SNAPPY)
            .withWriteMode(ParquetFileWriter.Mode.OVERWRITE)
            .build()

        var count = 0L
        inputFile.useLines { lines ->
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val parts = trimmed.split("\t")
                if (parts.size >= 2) {
                    val roman = parts[0].trim().lowercase()
                    val native = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                    val prov = if (parts.size >= 3) parts[2].trim() else "HARDCASE_PARTITION"
                    count++

                    val record = GenericData.Record(schema).apply {
                        put("pairId", "HCT_%07d".format(count))
                        put("romanText", roman)
                        put("nativeText", native)
                        put("sourceId", "HARDCASE_CURATED")
                        put("licenseId", "AERIS_INTERNAL")
                        put("provenanceId", prov)
                        put("datasetClass", "HARDCASE_TRAIN")
                        put("flags", 0)
                        put("parentPairId", null)
                        put("transformationRule", null)
                        put("generatorVersion", null)
                    }
                    writer.write(record)
                }
            }
        }
        writer.close()

        val parquetSha256 = computeFileSha256(outputFile)
        return ParquetDatasetSummary(
            datasetClass = "HARDCASE_TRAIN",
            recordCount = count,
            parquetFileName = outputFile.name,
            parquetSha256 = parquetSha256,
            sourceFileName = inputFile.name,
            sourceSha256 = sourceSha256,
            compiledAt = Instant.now().toString()
        )
    }

    fun compileAll(
        translitDir: File,
        outputDir: File
    ): ParquetCompilationManifest {
        val generalTsv = File(translitDir, "source/aeris_hindi_general_train.tsv")
        val colloquialTsv = File(translitDir, "source/aeris_hindi_colloquial_train.tsv")
        val hardcaseTsv = File(translitDir, "AERIS_HARDCASE_TRAIN_ROMAN_HINDI.tsv")
        val colloquialManifest = File(translitDir, "COLLOQUIAL_PROVENANCE_MANIFEST.json")

        outputDir.mkdirs()
        val generalParquet = File(outputDir, "general.parquet")
        val colloquialParquet = File(outputDir, "colloquial.parquet")
        val hardcaseParquet = File(outputDir, "hardcase_train.parquet")

        val generalSummary = compileGeneral(generalTsv, generalParquet)
        val colloquialSummary = compileColloquial(colloquialTsv, if (colloquialManifest.exists()) colloquialManifest else null, colloquialParquet)
        val hardcaseSummary = compileHardcase(hardcaseTsv, hardcaseParquet)

        val manifest = ParquetCompilationManifest(
            compiledAt = Instant.now().toString(),
            datasets = mapOf(
                "GENERAL" to generalSummary,
                "COLLOQUIAL" to colloquialSummary,
                "HARDCASE_TRAIN" to hardcaseSummary
            )
        )

        val manifestFile = File(outputDir, "PARQUET_DATASET_MANIFEST.json")
        manifestFile.writeText(json.encodeToString(manifest))
        return manifest
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val baseDir = if (args.isNotEmpty()) File(args[0]) else File("language-packs/hindi/transliteration")
        val outputDir = if (args.size > 1) File(args[1]) else File(baseDir, "parquet")
        println("Compiling Parquet training datasets from ${baseDir.absolutePath} to ${outputDir.absolutePath}...")
        val manifest = compileAll(baseDir, outputDir)
        println("Parquet compilation complete:")
        manifest.datasets.forEach { (name, summary) ->
            println("  - $name: ${summary.recordCount} rows -> ${summary.parquetFileName} (${summary.parquetSha256.take(12)})")
        }
    }
}
