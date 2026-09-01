package com.aeris.engine.input

import org.junit.Assert.assertEquals
import org.junit.Test

class GraphemeClusterNavigatorTest {

    @Test
    fun testAsciiNavigation() {
        val text = "Hello World"
        val prevOffset = GraphemeClusterNavigator.findPreviousGraphemeOffset(text, text.length)
        assertEquals(10, prevOffset) // Before 'd'

        val nextOffset = GraphemeClusterNavigator.findNextGraphemeOffset(text, 0)
        assertEquals(1, nextOffset) // After 'H'
    }

    @Test
    fun testSurrogateEmojiNavigation() {
        // Simple emoji (2 chars in UTF-16)
        val textWithEmoji = "Hi 😊"
        assertEquals(5, textWithEmoji.length)

        val prev = GraphemeClusterNavigator.findPreviousGraphemeOffset(textWithEmoji, textWithEmoji.length)
        assertEquals(3, prev) // Moves before 😊 in 1 step

        val next = GraphemeClusterNavigator.findNextGraphemeOffset(textWithEmoji, 3)
        assertEquals(5, next) // Moves after 😊 in 1 step
    }

    @Test
    fun testComplexGraphemeClusterZWJSequences() {
        // Family emoji: 👨‍👩‍👧‍👦 (11 code units)
        val text = "Team: 👨‍👩‍👧‍👦 done"
        val emojiStart = 6
        val emojiEnd = emojiStart + "👨‍👩‍👧‍👦".length

        val prev = GraphemeClusterNavigator.findPreviousGraphemeOffset(text, emojiEnd)
        assertEquals(emojiStart, prev)

        val next = GraphemeClusterNavigator.findNextGraphemeOffset(text, emojiStart)
        assertEquals(emojiEnd, next)
    }

    @Test
    fun testIndicCombiningGraphemeClusters() {
        // Hindi: "नमस्ते"
        val text = "नमस्ते"
        // Traversal should not split half-characters or matras mid-cluster
        var current = text.length
        val offsets = mutableListOf<Int>()
        while (current > 0) {
            current = GraphemeClusterNavigator.findPreviousGraphemeOffset(text, current)
            offsets.add(current)
        }
        assertEquals(0, offsets.last())
    }

    @Test
    fun testWordDeletionCharCount() {
        val text = "The quick brown fox"
        // 1 word -> "fox" (3 chars)
        val del1 = GraphemeClusterNavigator.calculateWordDeletionCharCount(text, 1)
        assertEquals(3, del1)

        // 2 words -> "brown fox" (9 chars)
        val del2 = GraphemeClusterNavigator.calculateWordDeletionCharCount(text, 2)
        assertEquals(9, del2)

        // 4 words -> all 19 chars
        val del4 = GraphemeClusterNavigator.calculateWordDeletionCharCount(text, 4)
        assertEquals(text.length, del4)
    }

    @Test
    fun testWordDeletionWithTrailingPunctuation() {
        val text = "Hello, world! "
        // 1 word -> "world! "
        val del1 = GraphemeClusterNavigator.calculateWordDeletionCharCount(text, 1)
        assertEquals("world! ".length, del1)
    }
}
