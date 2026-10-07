package com.aeris.engine.input

import org.junit.Assert.assertEquals
import org.junit.Test

class WordBoundaryNavigatorTest {

    @Test
    fun testFiveWordsEnglishDeletionExactSteps() {
        val text = "first second third fourth fifth"

        // Delete 1 word -> "fifth" deleted -> "first second third fourth " remains
        val del1 = WordBoundaryNavigator.findDeletionRange(text, 1)
        assertEquals(1, del1.wordCount)
        assertEquals(26, del1.startOffset)
        assertEquals(31, del1.endOffset)
        assertEquals(5, del1.charsToDelete)
        assertEquals("first second third fourth ", text.substring(0, del1.startOffset))

        // Delete 2 words -> "fourth fifth" deleted -> "first second third " remains
        val del2 = WordBoundaryNavigator.findDeletionRange(text, 2)
        assertEquals(2, del2.wordCount)
        assertEquals(19, del2.startOffset)
        assertEquals(31, del2.endOffset)
        assertEquals(12, del2.charsToDelete)
        assertEquals("first second third ", text.substring(0, del2.startOffset))

        // Delete 3 words -> "third fourth fifth" deleted -> "first second " remains
        val del3 = WordBoundaryNavigator.findDeletionRange(text, 3)
        assertEquals(3, del3.wordCount)
        assertEquals(13, del3.startOffset)
        assertEquals(31, del3.endOffset)
        assertEquals(18, del3.charsToDelete)
        assertEquals("first second ", text.substring(0, del3.startOffset))

        // Delete 4 words -> "second third fourth fifth" deleted -> "first " remains
        // CRITICAL INVARIANT: NEVER allow Delete 4 words to empty the text!
        val del4 = WordBoundaryNavigator.findDeletionRange(text, 4)
        assertEquals(4, del4.wordCount)
        assertEquals(6, del4.startOffset)
        assertEquals(31, del4.endOffset)
        assertEquals(25, del4.charsToDelete)
        assertEquals("first ", text.substring(0, del4.startOffset))

        // Delete 5 words -> all deleted -> empty remains
        val del5 = WordBoundaryNavigator.findDeletionRange(text, 5)
        assertEquals(5, del5.wordCount)
        assertEquals(0, del5.startOffset)
        assertEquals(31, del5.endOffset)
        assertEquals(31, del5.charsToDelete)
        assertEquals("", text.substring(0, del5.startOffset))

        // Delete 6 words (overflow) -> clamps to 5 words
        val del6 = WordBoundaryNavigator.findDeletionRange(text, 6)
        assertEquals(5, del6.wordCount)
        assertEquals(0, del6.startOffset)
        assertEquals(31, del6.endOffset)
        assertEquals(31, del6.charsToDelete)
        assertEquals("", text.substring(0, del6.startOffset))
    }

    @Test
    fun testTrailingSpaces() {
        val text = "first second third fourth fifth   "
        val del4 = WordBoundaryNavigator.findDeletionRange(text, 4)
        assertEquals(4, del4.wordCount)
        assertEquals(6, del4.startOffset)
        assertEquals(34, del4.endOffset)
        assertEquals("first ", text.substring(0, del4.startOffset))
    }

    @Test
    fun testLeadingSpaces() {
        val text = "   first second third"
        val del2 = WordBoundaryNavigator.findDeletionRange(text, 2)
        assertEquals(2, del2.wordCount)
        assertEquals(9, del2.startOffset) // Start of "second"
        assertEquals("   first ", text.substring(0, del2.startOffset))

        val del3 = WordBoundaryNavigator.findDeletionRange(text, 3)
        assertEquals(3, del3.wordCount)
        assertEquals(0, del3.startOffset)
        assertEquals("", text.substring(0, del3.startOffset))
    }

    @Test
    fun testMultipleSpaces() {
        val text = "one   two  three     four five"
        val del2 = WordBoundaryNavigator.findDeletionRange(text, 2)
        assertEquals(2, del2.wordCount)
        assertEquals("one   two  three     ", text.substring(0, del2.startOffset))
    }

    @Test
    fun testPunctuationSeparators() {
        val text = "one, two! three? four. five"
        val del4 = WordBoundaryNavigator.findDeletionRange(text, 4)
        assertEquals(4, del4.wordCount)
        assertEquals("one, ", text.substring(0, del4.startOffset))

        val del5 = WordBoundaryNavigator.findDeletionRange(text, 5)
        assertEquals(5, del5.wordCount)
        assertEquals("", text.substring(0, del5.startOffset))
    }

    @Test
    fun testNewlines() {
        val text = "one two\nthree four five"
        val del3 = WordBoundaryNavigator.findDeletionRange(text, 3)
        assertEquals(3, del3.wordCount)
        assertEquals("one two\n", text.substring(0, del3.startOffset))

        val del4 = WordBoundaryNavigator.findDeletionRange(text, 4)
        assertEquals(4, del4.wordCount)
        assertEquals("one ", text.substring(0, del4.startOffset))
    }

    @Test
    fun testHindiDevanagari() {
        val text = "एक दो तीन चार पांच"
        val del1 = WordBoundaryNavigator.findDeletionRange(text, 1)
        assertEquals(1, del1.wordCount)
        assertEquals("एक दो तीन चार ", text.substring(0, del1.startOffset))

        val del4 = WordBoundaryNavigator.findDeletionRange(text, 4)
        assertEquals(4, del4.wordCount)
        assertEquals("एक ", text.substring(0, del4.startOffset))

        val del5 = WordBoundaryNavigator.findDeletionRange(text, 5)
        assertEquals(5, del5.wordCount)
        assertEquals("", text.substring(0, del5.startOffset))
    }

    @Test
    fun testGujarati() {
        val text = "એક બે ત્રણ ચાર પાંચ"
        val del1 = WordBoundaryNavigator.findDeletionRange(text, 1)
        assertEquals(1, del1.wordCount)
        assertEquals("એક બે ત્રણ ચાર ", text.substring(0, del1.startOffset))

        val del4 = WordBoundaryNavigator.findDeletionRange(text, 4)
        assertEquals(4, del4.wordCount)
        assertEquals("એક ", text.substring(0, del4.startOffset))

        val del5 = WordBoundaryNavigator.findDeletionRange(text, 5)
        assertEquals(5, del5.wordCount)
        assertEquals("", text.substring(0, del5.startOffset))
    }

    @Test
    fun testEmojiAroundWords() {
        val text = "one 😀 two three four five"
        val del4 = WordBoundaryNavigator.findDeletionRange(text, 4)
        assertEquals(4, del4.wordCount)
        assertEquals("one 😀 ", text.substring(0, del4.startOffset))
    }

    @Test
    fun testOnlySymbolsOrEmpty() {
        val text = "   !?!?   "
        val del = WordBoundaryNavigator.findDeletionRange(text, 2)
        assertEquals(0, del.wordCount)
        assertEquals(0, del.charsToDelete)
        assertEquals(text.length, del.startOffset)
        assertEquals(text.length, del.endOffset)
    }
}
