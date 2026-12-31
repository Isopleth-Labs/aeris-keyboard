package com.aeris.training.preflight

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WheelExtractionTest {
    @get:Rule val temp = TemporaryFolder()

    private fun extract(name: String): List<String> {
        val wheel = temp.newFile()
        ZipOutputStream(wheel.outputStream()).use {
            it.putNextEntry(ZipEntry(name))
            it.write(42)
            it.closeEntry()
        }
        return ProfileBPhysicalLinuxExecutor.extractWheelZeroPython(wheel, temp.root.resolve("output"))
    }

    @Test fun extractsLibrariesAndSkipsUnrelatedFiles() {
        assertEquals(listOf("sample.so"), extract("torch/lib/native/sample.so"))
        assertEquals(42, temp.root.resolve("output/lib/native/sample.so").readBytes().single().toInt())
        assertEquals(emptyList<String>(), extract("other/unused.txt"))
    }

    @Test fun rejectsParentComponentsAndAlternateSeparators() {
        for (entry in listOf("torch/lib/../outside", "torch/lib/nested\\file")) {
            assertThrows(IllegalArgumentException::class.java) { extract(entry) }
        }
        assertFalse(temp.root.resolve("output/outside").exists())
    }

    @Test fun refusesToOverwriteExistingFile() {
        val existing = temp.newFolder("output", "lib").resolve("existing")
        existing.writeText("original")
        assertThrows(IOException::class.java) { extract("torch/lib/existing") }
        assertEquals("original", existing.readText())
    }
}
