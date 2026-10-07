package com.aeris.engine.prediction.token

import com.aeris.engine.prediction.indic.IndicTokenClassifier
import com.aeris.engine.prediction.indic.IndicTokenType
import com.aeris.engine.prediction.indic.IndicUnicodeNormalizer
import java.text.BreakIterator
import java.util.Locale

data class Token(
    val text: String,
    val start: Int,
    val end: Int,
    val type: IndicTokenType
)

/**
 * UAX #29-based Word Tokenizer.
 *
 * Note: Word segmentation is built on [BreakIterator.getWordInstance] with Locale.ROOT.
 * Exact segmentation behavior can depend on the underlying runtime JVM/Android Unicode implementation.
 *
 * Strictly separated from [GraphemeClusterNavigator]:
 * - Grapheme cluster boundaries are for cursor placement, touch targets, and Backspace safety.
 * - Word boundaries are for lexical prediction, token prefix extraction, and bigram conditioning.
 */
object UnicodeWordTokenizer {

    /**
     * Tokenizes [text] into words, punctuation, numbers, and whitespace.
     */
    fun tokenize(text: CharSequence): List<Token> {
        if (text.isEmpty()) return emptyList()
        val textStr = text.toString()

        val iterator = BreakIterator.getWordInstance(Locale.ROOT)
        iterator.setText(textStr)

        val tokens = mutableListOf<Token>()
        var start = iterator.first()
        var end = iterator.next()

        while (end != BreakIterator.DONE) {
            val tokenText = textStr.substring(start, end)
            // Handle Danda and Double Danda which some BreakIterators group with punctuation
            if (tokenText.contains(IndicTokenClassifier.DANDA) || tokenText.contains(IndicTokenClassifier.DOUBLE_DANDA)) {
                splitAndAddDandaTokens(tokenText, start, tokens)
            } else {
                val type = IndicTokenClassifier.classify(tokenText)
                tokens.add(Token(tokenText, start, end, type))
            }
            start = end
            end = iterator.next()
        }

        return tokens
    }

    private fun splitAndAddDandaTokens(tokenText: String, baseOffset: Int, target: MutableList<Token>) {
        var subStart = 0
        for (i in 0 until tokenText.length) {
            val c = tokenText[i]
            if (c == IndicTokenClassifier.DANDA || c == IndicTokenClassifier.DOUBLE_DANDA) {
                if (i > subStart) {
                    val sub = tokenText.substring(subStart, i)
                    target.add(Token(sub, baseOffset + subStart, baseOffset + i, IndicTokenClassifier.classify(sub)))
                }
                val dandaStr = c.toString()
                target.add(Token(dandaStr, baseOffset + i, baseOffset + i + 1, IndicTokenType.DEVANAGARI_PUNCTUATION))
                subStart = i + 1
            }
        }
        if (subStart < tokenText.length) {
            val remaining = tokenText.substring(subStart)
            target.add(Token(remaining, baseOffset + subStart, baseOffset + tokenText.length, IndicTokenClassifier.classify(remaining)))
        }
    }

    /**
     * Extracts the active uncommitted composing prefix currently touching the cursor.
     * If the cursor is immediately preceded by whitespace or sentence punctuation, returns empty string.
     */
    fun extractComposingPrefix(textBeforeCursor: CharSequence): String {
        if (textBeforeCursor.isEmpty()) return ""
        val lastChar = textBeforeCursor.last()
        if (Character.isWhitespace(lastChar) ||
            lastChar == IndicTokenClassifier.DANDA ||
            lastChar == IndicTokenClassifier.DOUBLE_DANDA ||
            lastChar in listOf(',', '.', '!', '?', ';', ':')
        ) {
            return ""
        }

        val tokens = tokenize(textBeforeCursor)
        val lastToken = tokens.lastOrNull() ?: return ""
        return if (lastToken.type == IndicTokenType.DEVANAGARI_WORD ||
            lastToken.type == IndicTokenType.DEVANAGARI_PREFIX ||
            lastToken.type == IndicTokenType.LATIN_WORD
        ) {
            lastToken.text
        } else {
            ""
        }
    }

    /**
     * Extracts the sequence of completed lexical words prior to the active composing prefix.
     * Used for bigram next-word prediction conditioning.
     */
    fun extractPrecedingWords(textBeforeCursor: CharSequence, maxWords: Int = 3): List<String> {
        if (textBeforeCursor.isEmpty()) return emptyList()
        val tokens = tokenize(textBeforeCursor)
        if (tokens.isEmpty()) return emptyList()

        val activePrefix = extractComposingPrefix(textBeforeCursor)
        val completedWords = mutableListOf<String>()

        val searchTokens = if (activePrefix.isNotEmpty()) {
            tokens.dropLast(1)
        } else {
            tokens
        }

        for (token in searchTokens) {
            if (token.type == IndicTokenType.DEVANAGARI_WORD || token.type == IndicTokenType.LATIN_WORD) {
                // If sentence punctuation occurred, reset preceding context (bigram does not cross sentences)
                completedWords.add(IndicUnicodeNormalizer.normalizeForLookup(token.text))
            } else if (token.type == IndicTokenType.DEVANAGARI_PUNCTUATION || token.text in listOf(".", "!", "?")) {
                completedWords.clear()
            }
        }

        return completedWords.takeLast(maxWords)
    }
}
