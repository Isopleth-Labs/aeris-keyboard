package com.aeris.tools.pack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CuratedLexiconCompilerTest {

    @Test
    fun testCompileCanonicalHindiCuratedLexicon() {
        var tsvFile = File("language-packs/hindi/transliteration/source/aeris_hindi_core_lexicon_v1.tsv")
        if (!tsvFile.exists()) {
            tsvFile = File("../language-packs/hindi/transliteration/source/aeris_hindi_core_lexicon_v1.tsv")
        }
        assertTrue("Canonical source TSV must exist at ${tsvFile.absolutePath}", tsvFile.exists())

        val rawBytes = tsvFile.readBytes()
        val lines = tsvFile.readLines(Charsets.UTF_8)
        val result = CuratedLexiconCompiler.compileFromTsvLines(
            lines = lines,
            languageTag = "hi-IN",
            scriptTag = "Deva",
            sourceRawBytes = rawBytes
        )

        // Assert exact canonical properties
        assertEquals("Canonical source SHA-256 must match exactly",
            "8b35532c0ded760c511cfbe764983a28f0911c18e9e465ad2ae43549774aff23",
            result.sourceSha256.lowercase()
        )
        assertEquals("Input row count must be 547", 547, result.inputRowCount)
        assertEquals("Accepted row count must be 547", 547, result.acceptedRowCount)
        assertEquals("Rejected row count must be 0", 0, result.rejectedRowCount)
        assertEquals("Duplicate row count must be 0", 0, result.duplicateCount)
        assertEquals("Variant group count must be 414", 414, result.variantGroupCount)
        assertEquals("Distinct Roman forms count must be 533", 533, result.distinctRomanCount)
        assertNotNull("Artifact SHA-256 must be computed", result.artifactSha256)

        println("=== CANONICAL AERIS CURATED LEXICON COMPILATION REPORT ===")
        println("Input rows: ${result.inputRowCount}")
        println("Accepted rows: ${result.acceptedRowCount}")
        println("Rejected rows: ${result.rejectedRowCount}")
        println("Duplicate rows: ${result.duplicateCount}")
        println("Variant groups: ${result.variantGroupCount}")
        println("Distinct Roman forms: ${result.distinctRomanCount}")
        println("Source SHA-256: ${result.sourceSha256}")
        println("Generated Artifact SHA-256: ${result.artifactSha256}")
        println("Artifact size: ${result.bytes.size} bytes")

        // Write binary artifact to language-packs and input-engine resources
        var genDir = File("language-packs/hindi/transliteration/generated")
        if (!genDir.parentFile.parentFile.parentFile.exists()) {
            genDir = File("../language-packs/hindi/transliteration/generated")
        }
        genDir.mkdirs()
        File(genDir, "hi_curated.aerc").writeBytes(result.bytes)

        var resDir = File("input-engine/src/main/resources/com/aeris/engine/input/transliteration")
        if (!resDir.parentFile.parentFile.parentFile.exists()) {
            resDir = File("../input-engine/src/main/resources/com/aeris/engine/input/transliteration")
        }
        resDir.mkdirs()
        val outputFile = File(resDir, "hi_curated.aerc")
        outputFile.writeBytes(result.bytes)
        assertTrue("Binary artifact written successfully", outputFile.exists())

        // Validate binary header
        val buffer = ByteBuffer.wrap(result.bytes).order(ByteOrder.BIG_ENDIAN)
        assertEquals('A'.code.toByte(), buffer.get())
        assertEquals('E'.code.toByte(), buffer.get())
        assertEquals('R'.code.toByte(), buffer.get())
        assertEquals('C'.code.toByte(), buffer.get())
        assertEquals(1.toShort(), buffer.short)
    }

    @Test
    fun testValidationRejectsInvalidRowsWithoutForcing() {
        val testLines = listOf(
            "roman_form\tnative_form\tvariant_group\tcategory\tpriority_class\tcurated_confidence\tambiguity\tsource\tnotes",
            "accha\tअच्छा\tACCHA\tADJECTIVE\tCORE\t98\tLOW\tAERIS_CURATED_LEXICON\t",
            "bad_ascii\tbad_ascii\tBAD\tNOUN\tCORE\t95\tLOW\tAERIS_CURATED_LEXICON\t", // rejected: ASCII native
            "bad_conf\tबुरा\tBAD\tADJECTIVE\tCORE\t150\tLOW\tAERIS_CURATED_LEXICON\t", // rejected: conf > 100
            "bad_amb\tबुरा\tBAD\tADJECTIVE\tCORE\t90\tINVALID_AMB\tAERIS_CURATED_LEXICON\t" // rejected: invalid ambiguity
        )

        val result = CuratedLexiconCompiler.compileFromTsvLines(testLines)
        assertEquals(4, result.inputRowCount)
        assertEquals(1, result.acceptedRowCount)
        assertEquals(3, result.rejectedRowCount)
        assertEquals(3, result.rejectionDetails.size)
    }
}
