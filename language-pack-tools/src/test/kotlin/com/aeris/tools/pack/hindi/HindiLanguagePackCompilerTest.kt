package com.aeris.tools.pack.hindi

import com.aeris.engine.prediction.lexicon.PackedBinaryLexicon
import com.aeris.engine.prediction.lm.SparseBigramModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HindiLanguagePackCompilerTest {

    @Test
    fun testCompileHindiLanguagePack() {
        val rootDir = if (File("language-packs").exists()) File(".").canonicalFile else File("..").canonicalFile
        println("Resolved project root: ${rootDir.absolutePath}")
        val (lexArtifact, bigramArtifact) = HindiLanguagePackCompiler.compile(rootDir)

        // 1. Verify Lexicon
        assertTrue("Lexicon must contain >= 1400 words", lexArtifact.wordCount >= 1400)
        assertTrue("Lexicon binary size must be > 10KB", lexArtifact.bytes.size > 10000)
        assertEquals(64, lexArtifact.sha256.length)

        val lexicon = PackedBinaryLexicon.fromByteArray(lexArtifact.bytes, languageTag = "hi-IN")
        assertEquals(lexArtifact.wordCount, lexicon.entryCount)

        // Verify required words from Phase 2B.1b specification
        val testWords = listOf("भारत", "भाषा", "समय", "घर", "काम", "आज", "कल", "लोग", "हूँ", "हां", "दुःख", "क्र", "प्र", "त्र", "क्ष", "ज्ञ", "श्र", "क़", "फ़", "ज़", "ड़", "ढ़")
        for (word in testWords) {
            val contains = lexicon.containsWord(word)
            assertTrue("Word '$word' must be contained in compiled lexicon", contains)
            val hits = lexicon.findTopCompletions(word, limit = 5)
            assertTrue("Completions for '$word' must not be empty", hits.isNotEmpty())
        }

        // 2. Verify Bigrams
        assertTrue("Bigram model must contain >= 30 contexts", bigramArtifact.contextCount >= 30)
        assertTrue("Bigram transitions must be >= 50", bigramArtifact.transitionCount >= 50)
        assertEquals(64, bigramArtifact.sha256.length)

        val bigramModel = SparseBigramModel.fromByteArray(bigramArtifact.bytes, languageTag = "hi-IN")
        val bharatNext = bigramModel.predictNextWords("भारत", limit = 3)
        assertTrue("Next words for 'भारत' must not be empty", bharatNext.isNotEmpty())

        val aapNext = bigramModel.predictNextWords("आप", limit = 3)
        assertTrue("Next words for 'आप' must not be empty", aapNext.isNotEmpty())
    }
}
