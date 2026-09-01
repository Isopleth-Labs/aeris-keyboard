package com.aeris.engine.prediction.lexicon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PackedBinaryLexiconTest {

    @Test
    fun testBuildAndSearchPackedLexicon() {
        val builder = BinaryLexiconBuilder()
        builder.insert("hello", 220)
        builder.insert("help", 180)
        builder.insert("held", 120)
        builder.insert("hell", 110)
        builder.insert("world", 200)

        val bytes = builder.build()
        val lexicon = PackedBinaryLexicon.fromByteArray(bytes)

        val results = lexicon.findTopCompletions("hel", limit = 3)
        assertEquals(3, results.size)
        assertEquals("hello", results[0].word)
        assertEquals(220, results[0].frequency)
        assertEquals("help", results[1].word)
        assertEquals(180, results[1].frequency)
        assertEquals("held", results[2].word)
        assertEquals(120, results[2].frequency)
    }

    @Test
    fun testNonExistentPrefixReturnsEmpty() {
        val builder = BinaryLexiconBuilder()
        builder.insert("apple", 200)
        val bytes = builder.build()
        val lexicon = PackedBinaryLexicon.fromByteArray(bytes)

        val results = lexicon.findTopCompletions("xyz", limit = 3)
        assertTrue(results.isEmpty())
    }

    @Test
    fun testCuratedBaselineLexicon() {
        val lexicon = EnglishLexiconData.createPackedLexicon()
        val results = lexicon.findTopCompletions("th", limit = 3)
        assertTrue(results.isNotEmpty())
        assertTrue(results.any { it.word == "the" })
    }
}
