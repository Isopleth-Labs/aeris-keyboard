package com.aeris.engine.input

import com.aeris.core.model.session.PendingDeletion
import java.text.BreakIterator
import java.util.Locale

/**
 * Unicode-aware Word Boundary Navigator for Aeris.
 *
 * Implements precise, Unicode-compliant word boundary segmentation for Backspace swipe delete.
 *
 * Definition of a deletable word:
 * A segment containing at least one letter or digit (`Character.isLetterOrDigit`).
 * Whitespace, punctuation, emoji, and formatting are separators/attachments, not additional lexical words.
 */
object WordBoundaryNavigator {

    data class WordToken(
        val start: Int,
        val end: Int
    )

    /**
     * Extracts all lexical words in [text] up to [fromIndex].
     * Uses [BreakIterator.getWordInstance(Locale.ROOT)] for Unicode standard boundary compliance.
     */
    fun extractLexicalWords(text: CharSequence, fromIndex: Int = text.length): List<WordToken> {
        if (text.isEmpty() || fromIndex <= 0) return emptyList()
        val boundedLength = fromIndex.coerceAtMost(text.length)
        val textSlice = text.subSequence(0, boundedLength).toString()

        val iterator = BreakIterator.getWordInstance(Locale.ROOT)
        iterator.setText(textSlice)

        val words = mutableListOf<WordToken>()
        var start = iterator.first()
        var end = iterator.next()

        while (end != BreakIterator.DONE) {
            if (isLexicalWord(textSlice, start, end)) {
                words.add(WordToken(start, end))
            }
            start = end
            end = iterator.next()
        }

        return words
    }

    /**
     * Calculates the exact deletion range for [requestedWordCount] words before the cursor.
     *
     * Rules:
     * 1. Start at cursor (textBeforeCursor.length).
     * 2. Traverse backwards identifying lexical words.
     * 3. Stop exactly when deletedWordCount == requestedWordCount.
     * 4. Start offset is the start of the earliest deleted word (`words[targetIdx].start`).
     * 5. If targetIdx == 0 (deleting all available words), startOffset is 0.
     * 6. Returns exact UTF-16 deletion range [startOffset, endOffset] with exact char count.
     */
    fun findDeletionRange(
        textBeforeCursor: CharSequence,
        requestedWordCount: Int
    ): PendingDeletion {
        val len = textBeforeCursor.length
        if (len == 0 || requestedWordCount <= 0) {
            return PendingDeletion(
                wordCount = 0,
                startOffset = len,
                endOffset = len,
                charsToDelete = 0
            )
        }

        val lexicalWords = extractLexicalWords(textBeforeCursor, len)
        if (lexicalWords.isEmpty()) {
            return PendingDeletion(
                wordCount = 0,
                startOffset = len,
                endOffset = len,
                charsToDelete = 0
            )
        }

        val availableWordCount = lexicalWords.size
        val wordsToDelete = requestedWordCount.coerceIn(1, availableWordCount)
        val targetWordIndex = availableWordCount - wordsToDelete

        val startOffset = if (targetWordIndex == 0) {
            0
        } else {
            lexicalWords[targetWordIndex].start
        }

        val charsToDelete = (len - startOffset).coerceIn(0, len)

        return PendingDeletion(
            wordCount = wordsToDelete,
            startOffset = startOffset,
            endOffset = len,
            charsToDelete = charsToDelete
        )
    }

    private fun isLexicalWord(text: CharSequence, start: Int, end: Int): Boolean {
        if (start >= end || start < 0 || end > text.length) return false
        var i = start
        while (i < end) {
            val codePoint = Character.codePointAt(text, i)
            if (Character.isLetterOrDigit(codePoint)) {
                return true
            }
            i += Character.charCount(codePoint)
        }
        return false
    }
}
