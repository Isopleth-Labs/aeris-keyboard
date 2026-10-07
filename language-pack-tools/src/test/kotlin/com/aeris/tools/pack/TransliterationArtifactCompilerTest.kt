package com.aeris.tools.pack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TransliterationArtifactCompilerTest {

    @Test
    fun testCompileHindiBootstrapAndVerifyBinaryArtifact() {
        var tsvFile = File("language-packs/hindi/transliteration/hi_transliteration_bootstrap.tsv")
        if (!tsvFile.exists()) {
            tsvFile = File("../language-packs/hindi/transliteration/hi_transliteration_bootstrap.tsv")
        }
        assertTrue("TSV file must exist at ${tsvFile.absolutePath}", tsvFile.exists())

        val lines = tsvFile.readLines()
        val artifact = TransliterationArtifactCompiler.compileFromTsvLines(lines)

        assertTrue("Must have compiled entries", artifact.entryCount > 100)
        assertTrue("Must have total candidates", artifact.totalCandidateCount > artifact.entryCount)
        assertNotNull("SHA-256 must be computed", artifact.sha256)
        println("Compiled AERX artifact: ${artifact.bytes.size} bytes, ${artifact.entryCount} keys, sha256=${artifact.sha256}")

        // Write to input-engine resources so it is embedded in the build
        var resourceDir = File("input-engine/src/main/resources/com/aeris/engine/input/transliteration")
        if (!resourceDir.parentFile.parentFile.parentFile.exists()) {
            resourceDir = File("../input-engine/src/main/resources/com/aeris/engine/input/transliteration")
        }
        resourceDir.mkdirs()
        val outputFile = File(resourceDir, "hi_translit.aerx")
        outputFile.writeBytes(artifact.bytes)
        assertTrue("Binary artifact written successfully", outputFile.exists())

        // Quick header validation
        val buffer = ByteBuffer.wrap(artifact.bytes).order(ByteOrder.BIG_ENDIAN)
        assertEquals('A'.code.toByte(), buffer.get())
        assertEquals('E'.code.toByte(), buffer.get())
        assertEquals('R'.code.toByte(), buffer.get())
        assertEquals('X'.code.toByte(), buffer.get())
        assertEquals(1.toShort(), buffer.short)
    }
}
