package com.aeris.tools.storage

import org.apache.avro.Schema
import org.apache.avro.generic.GenericData
import org.apache.avro.generic.GenericRecord
import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.Path
import org.apache.parquet.avro.AvroParquetReader
import org.apache.parquet.avro.AvroParquetWriter
import org.apache.parquet.hadoop.ParquetFileWriter
import org.apache.parquet.hadoop.metadata.CompressionCodecName
import org.junit.Test
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class ParquetTest {

    @Test
    fun offlineStorageDoesNotLoadHadoopWebServices() {
        val loader = javaClass.classLoader
        listOf(
            "org/eclipse/jetty/http/HttpParser.class",
            "org/eclipse/jetty/server/Server.class",
            "org/eclipse/jetty/security/SecurityHandler.class",
            "org/eclipse/jetty/websocket/client/WebSocketClient.class"
        ).forEach { path ->
            org.junit.Assert.assertNull("Unexpected Hadoop HTTP dependency: $path", loader.getResource(path))
        }
    }

    @Test
    fun testParquetReadWrite() {
        val schemaJson = """
            {
              "type": "record",
              "name": "TrainingPair",
              "namespace": "com.aeris.training",
              "fields": [
                {"name": "pairId", "type": "string"},
                {"name": "romanText", "type": "string"},
                {"name": "nativeText", "type": "string"},
                {"name": "sourceId", "type": "string"},
                {"name": "licenseId", "type": "string"},
                {"name": "provenanceId", "type": "string"},
                {"name": "datasetClass", "type": "string"},
                {"name": "flags", "type": "int"}
              ]
            }
        """.trimIndent()
        val schema = Schema.Parser().parse(schemaJson)

        val tempFile = File.createTempFile("test_parquet", ".parquet")
        tempFile.delete()
        val outputFile = org.apache.parquet.io.LocalOutputFile(tempFile.toPath())

        val writer = AvroParquetWriter.builder<GenericRecord>(outputFile)
            .withSchema(schema)
            .withCompressionCodec(CompressionCodecName.SNAPPY)
            .withWriteMode(ParquetFileWriter.Mode.OVERWRITE)
            .build()

        val record = GenericData.Record(schema)
        record.put("pairId", "GEN_001")
        record.put("romanText", "namaste")
        record.put("nativeText", "नमस्ते")
        record.put("sourceId", "IndicCorp")
        record.put("licenseId", "CC0-1.0")
        record.put("provenanceId", "prov_123")
        record.put("datasetClass", "GENERAL")
        record.put("flags", 0)
        writer.write(record)
        writer.close()

        assertTrue(tempFile.exists())
        assertTrue(tempFile.length() > 0)

        // Read back with LocalInputFile
        val inputFile = org.apache.parquet.io.LocalInputFile(tempFile.toPath())
        val reader = AvroParquetReader.builder<GenericRecord>(inputFile)
            .build()
        val readBack = reader.read()
        reader.close()

        assertEquals("GEN_001", readBack.get("pairId").toString())
        assertEquals("namaste", readBack.get("romanText").toString())
        assertEquals("नमस्ते", readBack.get("nativeText").toString())

        tempFile.delete()
    }
}


