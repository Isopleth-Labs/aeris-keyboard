package com.aeris.training.curation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.Normalizer

class HindiCoreRomanVariantGeneratorTest {

    @Test
    fun testCoreVariantGeneration() {
        val projectRoot = File(".").canonicalFile.let {
            if (it.name == "training-tools") it.parentFile else it
        }
        val stopwordsFile = File(projectRoot, "language-packs/hindi/transliteration/v2/source/stopwords-hi.txt")
        assertTrue("Missing stopwords file: ${stopwordsFile.absolutePath}", stopwordsFile.exists())

        val words = stopwordsFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }
        assertEquals(225, words.size)

        var totalEntries = 0
        val allEntries = mutableListOf<CoreLexiconEntry>()

        for (w in words) {
            val variants = HindiCoreRomanVariantGenerator.generateVariants(w)
            assertTrue("Variants empty for word: $w", variants.isNotEmpty())
            for (v in variants) {
                assertEquals(Normalizer.normalize(v.devanagariTarget, Normalizer.Form.NFC), v.devanagariTarget)
                assertFalse("Roman form contains space: ${v.romanForm}", v.romanForm.contains(" "))
                if (!v.romanForm.all { it in 'a'..'z' }) {
                    println("FAILED ON WORD: '$w' -> roman: '${v.romanForm}' (chars: ${v.romanForm.map { it.code }})")
                }
                assertTrue("Roman form not lowercase ascii for '$w': '${v.romanForm}'", v.romanForm.all { it in 'a'..'z' })
            }
            totalEntries += variants.size
            allEntries.addAll(variants)
        }

        println("Generated $totalEntries core entries across ${words.size} unique Hindi stopwords.")
        val uniqueRomans = allEntries.map { it.romanForm }.toSet().size
        println("Unique Roman keys generated: $uniqueRomans")
    }
}
