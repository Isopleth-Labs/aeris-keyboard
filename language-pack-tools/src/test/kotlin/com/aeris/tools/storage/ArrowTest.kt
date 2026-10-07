package com.aeris.tools.storage

import org.apache.arrow.memory.RootAllocator
import org.apache.arrow.vector.IntVector
import org.apache.arrow.vector.VarCharVector
import org.apache.arrow.vector.VectorSchemaRoot
import org.apache.arrow.vector.ipc.ArrowFileReader
import org.apache.arrow.vector.ipc.ArrowFileWriter
import org.apache.arrow.vector.types.pojo.ArrowType
import org.apache.arrow.vector.types.pojo.Field
import org.apache.arrow.vector.types.pojo.FieldType
import org.apache.arrow.vector.types.pojo.Schema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class ArrowTest {

    @Test
    fun testArrowIpcFileWriteAndRead() {
        val allocator = RootAllocator()

        val fields = listOf(
            Field("pairId", FieldType.nullable(ArrowType.Utf8()), null),
            Field("sourceLength", FieldType.nullable(ArrowType.Int(32, true)), null)
        )
        val schema = Schema(fields)

        val tempFile = File.createTempFile("test_arrow", ".arrow")
        tempFile.deleteOnExit()

        // Write Arrow IPC file
        VectorSchemaRoot.create(schema, allocator).use { root ->
            val pairIdVector = root.getVector("pairId") as VarCharVector
            val lengthVector = root.getVector("sourceLength") as IntVector

            root.allocateNew()

            val testPairId = "GEN_000001"
            val testLen = 7

            pairIdVector.setSafe(0, testPairId.toByteArray(Charsets.UTF_8))
            lengthVector.setSafe(0, testLen)
            root.setRowCount(1)

            FileOutputStream(tempFile).use { fos ->
                ArrowFileWriter(root, null, fos.channel).use { writer ->
                    writer.start()
                    writer.writeBatch()
                    writer.end()
                }
            }
        }

        assertTrue(tempFile.exists())
        assertTrue(tempFile.length() > 0)

        // Read Arrow IPC file
        FileInputStream(tempFile).use { fis ->
            ArrowFileReader(fis.channel, allocator).use { reader ->
                val readRoot = reader.vectorSchemaRoot
                reader.loadNextBatch()

                assertEquals(1, readRoot.rowCount)
                val pairIdVector = readRoot.getVector("pairId") as VarCharVector
                val lengthVector = readRoot.getVector("sourceLength") as IntVector

                assertEquals("GEN_000001", String(pairIdVector.get(0), Charsets.UTF_8))
                assertEquals(7, lengthVector.get(0))
            }
        }

        tempFile.delete()
        allocator.close()
    }
}
