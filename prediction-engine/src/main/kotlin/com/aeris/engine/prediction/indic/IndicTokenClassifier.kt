package com.aeris.engine.prediction.indic

enum class IndicTokenType {
    /**
     * Complete, orthographically valid Devanagari word (has base consonant/vowel, valid mark sequence).
     */
    DEVANAGARI_WORD,

    /**
     * An incomplete but valid user composing sequence (e.g. ends with virama 'क्', trailing matra, etc.).
     * Crucial for prefix prediction: never classify active composing input as invalid simply because
     * it ends on an intermediate state like a virama or matra.
     */
    DEVANAGARI_PREFIX,

    /**
     * Traditional Indic sentence-ending punctuation: Purna Viram ('।', U+0964) or Deergh Viram ('॥', U+0965).
     */
    DEVANAGARI_PUNCTUATION,

    /**
     * Latin alphabet word (A-Z, a-z).
     */
    LATIN_WORD,

    /**
     * Numeric sequence (ASCII digits 0-9 or Devanagari digits ०-९ U+0966..U+096F).
     */
    NUMERIC,

    /**
     * Whitespace separator.
     */
    WHITESPACE,

    /**
     * Punctuation, symbols, or emoji.
     */
    SYMBOL
}

/**
 * Classifies tokens and verifies Devanagari orthographic structure.
 *
 * Distinguishes between completed words, incomplete prefixes (e.g. ending in virama),
 * punctuation (Danda), Latin script, and numeric tokens.
 */
object IndicTokenClassifier {

    const val DANDA = '\u0964'
    const val DOUBLE_DANDA = '\u0965'

    fun classify(token: CharSequence): IndicTokenType {
        if (token.isEmpty()) return IndicTokenType.SYMBOL
        val text = token.toString().trim()
        if (text.isEmpty()) return IndicTokenType.WHITESPACE

        // 1. Check Devanagari Punctuation
        if (text.length == 1 && (text[0] == DANDA || text[0] == DOUBLE_DANDA)) {
            return IndicTokenType.DEVANAGARI_PUNCTUATION
        }

        // 2. Check Numeric
        if (isNumeric(text)) {
            return IndicTokenType.NUMERIC
        }

        // 3. Check Latin Word
        if (isLatin(text)) {
            return IndicTokenType.LATIN_WORD
        }

        // 4. Check Devanagari
        if (IndicUnicodeNormalizer.containsDevanagari(text)) {
            return classifyDevanagari(text)
        }

        return IndicTokenType.SYMBOL
    }

    private fun classifyDevanagari(text: String): IndicTokenType {
        if (text.isEmpty()) return IndicTokenType.SYMBOL

        // Check if ends with Virama (halant '्') or standalone matra without consonant
        val lastChar = text.last()
        if (lastChar == IndicUnicodeNormalizer.VIRAMA) {
            return IndicTokenType.DEVANAGARI_PREFIX
        }

        // If the token starts with a combining mark (no base), it's an incomplete prefix
        if (IndicUnicodeNormalizer.isDevanagariCombiningMark(text.first())) {
            return IndicTokenType.DEVANAGARI_PREFIX
        }

        // Check for mixed invalid characters
        for (i in 0 until text.length) {
            val c = text[i]
            val isDeva = IndicUnicodeNormalizer.isDevanagariChar(c) ||
                    c == IndicUnicodeNormalizer.ZWJ ||
                    c == IndicUnicodeNormalizer.ZWNJ
            if (!isDeva) {
                return IndicTokenType.SYMBOL
            }
        }

        return IndicTokenType.DEVANAGARI_WORD
    }

    private fun isNumeric(text: String): Boolean {
        for (i in 0 until text.length) {
            val c = text[i]
            val isAsciiDigit = c in '0'..'9'
            val isDevaDigit = c.code in 0x0966..0x096F
            if (!isAsciiDigit && !isDevaDigit) return false
        }
        return true
    }

    private fun isLatin(text: String): Boolean {
        for (i in 0 until text.length) {
            val c = text[i]
            if (c !in 'A'..'Z' && c !in 'a'..'z') return false
        }
        return true
    }
}
