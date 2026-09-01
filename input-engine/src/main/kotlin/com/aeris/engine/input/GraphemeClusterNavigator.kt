package com.aeris.engine.input

import java.text.BreakIterator
import java.util.Locale

/**
 * Production-grade Grapheme Cluster & Word Boundary Navigator for Aeris.
 *
 * Invariant: Never equate surrogate pairs with grapheme clusters.
 * Multi-codepoint sequences (e.g. ZWJ emoji sequences, skin tone modifiers,
 * flags, and Indic combining characters/matras) must be traversed and deleted
 * as single user-perceived characters.
 */
object GraphemeClusterNavigator {

    /**
     * Finds the index of the start of the previous grapheme cluster before [fromIndex].
     * Returns 0 if already at the beginning of [text].
     */
    fun findPreviousGraphemeOffset(text: CharSequence, fromIndex: Int = text.length): Int {
        if (text.isEmpty() || fromIndex <= 0) return 0
        val boundedIndex = fromIndex.coerceAtMost(text.length)

        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text.toString())
        val preceding = iterator.preceding(boundedIndex)
        return if (preceding == BreakIterator.DONE) 0 else preceding
    }

    /**
     * Finds the index of the end of the next grapheme cluster after [fromIndex].
     * Returns text.length if already at the end of [text].
     */
    fun findNextGraphemeOffset(text: CharSequence, fromIndex: Int = 0): Int {
        if (text.isEmpty() || fromIndex >= text.length) return text.length
        val boundedIndex = fromIndex.coerceAtLeast(0)

        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text.toString())
        val following = iterator.following(boundedIndex)
        return if (following == BreakIterator.DONE) text.length else following
    }

    /**
     * Calculates the number of characters before the cursor that span [wordsToDelete] words.
     *
     * Rules:
     * - Does not mutate text.
     * - Respects whitespace and punctuation boundaries.
     * - Aligns to full grapheme cluster boundaries.
     */
    fun calculateWordDeletionCharCount(textBeforeCursor: CharSequence, wordsToDelete: Int): Int {
        if (textBeforeCursor.isEmpty() || wordsToDelete <= 0) return 0
        val len = textBeforeCursor.length
        var index = len
        var wordsFound = 0

        while (index > 0 && wordsFound < wordsToDelete) {
            // 1. Skip trailing whitespace backwards
            while (index > 0 && Character.isWhitespace(textBeforeCursor[index - 1])) {
                index--
            }
            if (index == 0) break

            // 2. If trailing character is punctuation, consume punctuation
            if (isPunctuationOrSymbol(textBeforeCursor[index - 1])) {
                while (index > 0 && isPunctuationOrSymbol(textBeforeCursor[index - 1])) {
                    index--
                }
            }

            // 3. Consume the preceding word characters attached to it
            while (index > 0 && !Character.isWhitespace(textBeforeCursor[index - 1]) && !isPunctuationOrSymbol(textBeforeCursor[index - 1])) {
                index--
            }

            wordsFound++
        }

        // Align index to a grapheme cluster boundary
        val alignedIndex = alignToGraphemeBoundary(textBeforeCursor, index)
        return (len - alignedIndex).coerceIn(0, len)
    }

    private fun isPunctuationOrSymbol(char: Char): Boolean {
        val type = Character.getType(char).toByte()
        return type == Character.CONNECTOR_PUNCTUATION ||
                type == Character.DASH_PUNCTUATION ||
                type == Character.START_PUNCTUATION ||
                type == Character.END_PUNCTUATION ||
                type == Character.INITIAL_QUOTE_PUNCTUATION ||
                type == Character.FINAL_QUOTE_PUNCTUATION ||
                type == Character.OTHER_PUNCTUATION ||
                type == Character.MATH_SYMBOL ||
                type == Character.CURRENCY_SYMBOL ||
                type == Character.MODIFIER_SYMBOL ||
                type == Character.OTHER_SYMBOL
    }

    private fun alignToGraphemeBoundary(text: CharSequence, index: Int): Int {
        if (index <= 0) return 0
        if (index >= text.length) return text.length

        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text.toString())
        return if (iterator.isBoundary(index)) {
            index
        } else {
            val preceding = iterator.preceding(index)
            if (preceding == BreakIterator.DONE) 0 else preceding
        }
    }
}
