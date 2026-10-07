package com.aeris.engine.prediction.token

import com.aeris.engine.prediction.indic.IndicTokenType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic conformance test suite for UAX #29-based [UnicodeWordTokenizer].
 *
 * Verifies segmentation across 13 distinct categories:
 * 1. Devanagari words
 * 2. Latin words
 * 3. Mixed Hindi + Latin
 * 4. Digits (Devanagari & ASCII)
 * 5. Danda (।)
 * 6. Double danda (॥)
 * 7. ZWJ sequences (क + ् + U+200D + क)
 * 8. ZWNJ sequences (क + ् + U+200C + क)
 * 9. Virama (्)
 * 10. Nukta (क़, फ़, ड़)
 * 11. Emoji (single codepoints and regional indicator pairs)
 * 12. Supplementary characters (astral plane / surrogate pairs)
 * 13. Punctuation (!, ?, ,, ., :, ;)
 */
class UnicodeWordTokenizerTest {

    // 1. Devanagari words
    @Test
    fun testDevanagariWordTokenization() {
        val input = "नमस्ते भारत"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        val words = tokens.filter { it.type == IndicTokenType.DEVANAGARI_WORD }
        assertEquals(2, words.size)
        assertEquals("नमस्ते", words[0].text)
        assertEquals("भारत", words[1].text)
    }

    // 2. Latin words
    @Test
    fun testLatinWordTokenization() {
        val input = "Aeris keyboard engine"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        val words = tokens.filter { it.type == IndicTokenType.LATIN_WORD }
        assertEquals(3, words.size)
        assertEquals("Aeris", words[0].text)
        assertEquals("keyboard", words[1].text)
        assertEquals("engine", words[2].text)
    }

    // 3. Mixed Hindi + Latin
    @Test
    fun testMixedHindiAndLatinTokenization() {
        val input = "Aeris कीबोर्ड Android डिवाइस"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        val words = tokens.filter { it.type == IndicTokenType.DEVANAGARI_WORD || it.type == IndicTokenType.LATIN_WORD }
        assertEquals(4, words.size)
        assertEquals("Aeris", words[0].text)
        assertEquals(IndicTokenType.LATIN_WORD, words[0].type)
        assertEquals("कीबोर्ड", words[1].text)
        assertEquals(IndicTokenType.DEVANAGARI_WORD, words[1].type)
        assertEquals("Android", words[2].text)
        assertEquals("डिवाइस", words[3].text)
    }

    // 4. Digits (Devanagari and ASCII)
    @Test
    fun testDigitsTokenization() {
        val input = "संख्या १२३ और 456"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        val numTokens = tokens.filter { it.type == IndicTokenType.NUMERIC }
        assertEquals(2, numTokens.size)
        assertEquals("१२३", numTokens[0].text)
        assertEquals("456", numTokens[1].text)
    }

    // 5. Danda (।)
    @Test
    fun testDandaTokenization() {
        val input = "भारत महान है। जय हिन्द"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        val dandaTokens = tokens.filter { it.type == IndicTokenType.DEVANAGARI_PUNCTUATION }
        assertEquals(1, dandaTokens.size)
        assertEquals("।", dandaTokens[0].text)
        assertEquals(12, dandaTokens[0].start)
        assertEquals(13, dandaTokens[0].end)
    }

    // 6. Double Danda (॥)
    @Test
    fun testDoubleDandaTokenization() {
        val input = "श्लोक समाप्त॥ दूसरा अध्याय"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        val dandaTokens = tokens.filter { it.type == IndicTokenType.DEVANAGARI_PUNCTUATION }
        assertEquals(1, dandaTokens.size)
        assertEquals("॥", dandaTokens[0].text)
    }

    // 7. ZWJ (क + ् + U+200D + क)
    @Test
    fun testZwjSequenceTokenization() {
        // Exact codepoint sequence: \u0915 \u094D \u200D \u0915
        val zwjWord = "\u0915\u094D\u200D\u0915"
        val input = "शब्द $zwjWord परीक्षण"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        val words = tokens.filter { it.type == IndicTokenType.DEVANAGARI_WORD }
        assertEquals(3, words.size)
        assertEquals(zwjWord, words[1].text)

        // Assert exact code points
        val target = words[1].text
        assertEquals(4, target.length)
        assertEquals('\u0915', target[0]) // क
        assertEquals('\u094D', target[1]) // ् (Virama)
        assertEquals('\u200D', target[2]) // ZWJ
        assertEquals('\u0915', target[3]) // क
    }

    // 8. ZWNJ (क + ् + U+200C + क)
    @Test
    fun testZwnjSequenceTokenization() {
        // Exact codepoint sequence: \u0915 \u094D \u200C \u0915
        val zwnjWord = "\u0915\u094D\u200C\u0915"
        val input = "शब्द $zwnjWord परीक्षण"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        val words = tokens.filter { it.type == IndicTokenType.DEVANAGARI_WORD }
        assertEquals(3, words.size)
        assertEquals(zwnjWord, words[1].text)

        // Assert exact code points
        val target = words[1].text
        assertEquals(4, target.length)
        assertEquals('\u0915', target[0]) // क
        assertEquals('\u094D', target[1]) // ् (Virama)
        assertEquals('\u200C', target[2]) // ZWNJ
        assertEquals('\u0915', target[3]) // क
    }

    // 9. Virama (्) in word interior and prefix
    @Test
    fun testViramaTokenization() {
        val input = "उत्कृष्ट"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        assertEquals(1, tokens.size)
        assertEquals("उत्कृष्ट", tokens[0].text)
        assertTrue(tokens[0].text.contains('\u094D'))

        // Standalone prefix ending in virama (incomplete typing state)
        val prefixTokens = UnicodeWordTokenizer.tokenize("उत्")
        assertEquals(1, prefixTokens.size)
        assertEquals(IndicTokenType.DEVANAGARI_PREFIX, prefixTokens[0].type)
        assertEquals("उत्", prefixTokens[0].text)
    }

    // 10. Nukta characters
    @Test
    fun testNuktaTokenization() {
        // क़िला, फ़िल्म, पेड़, पढ़ना, ज़िंदगी
        val input = "क़िला फ़िल्म पेड़"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        val words = tokens.filter { it.type == IndicTokenType.DEVANAGARI_WORD }
        assertEquals(3, words.size)
        assertTrue(words[0].text.contains('\u093C'))
        assertTrue(words[1].text.contains('\u093C'))
        assertTrue(words[2].text.contains('\u093C'))
    }

    // 11. Emoji (single and regional indicator pair)
    @Test
    fun testEmojiTokenization() {
        val flagIndia = "\uD83C\uDDE8\uD83C\uDDF3" // 🇮🇳
        val fire = "\uD83D\uDD25" // 🔥
        val input = "भारत $flagIndia जीत $fire"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        val devaWords = tokens.filter { it.type == IndicTokenType.DEVANAGARI_WORD }
        assertEquals(2, devaWords.size)
        assertEquals("भारत", devaWords[0].text)
        assertEquals("जीत", devaWords[1].text)
    }

    // 12. Supplementary characters (astral plane / surrogate pairs)
    @Test
    fun testSupplementaryCharactersTokenization() {
        // Mathematical Fraktur Capital A: U+1D504 -> \uD835\uDD04
        val mathChar = "\uD835\uDD04"
        val input = "अक्षर $mathChar समाप्त"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        val words = tokens.filter { it.type == IndicTokenType.DEVANAGARI_WORD }
        assertEquals(2, words.size)
        assertEquals("अक्षर", words[0].text)
        assertEquals("समाप्त", words[1].text)
    }

    // 13. Punctuation (!, ?, ,, ., :, ;, quotes)
    @Test
    fun testPunctuationTokenization() {
        val input = "क्या? हाँ, बिल्कुल! \"सत्य\": यही है;"
        val tokens = UnicodeWordTokenizer.tokenize(input)
        val words = tokens.filter { it.type == IndicTokenType.DEVANAGARI_WORD }
        assertEquals(6, words.size)
        assertEquals("क्या", words[0].text)
        assertEquals("हाँ", words[1].text)
        assertEquals("बिल्कुल", words[2].text)
        assertEquals("सत्य", words[3].text)
        assertEquals("यही", words[4].text)
        assertEquals("है", words[5].text)

        // Verify that punctuation did not merge into words
        words.forEach { word ->
            assertTrue(word.text.none { it in listOf('?', ',', '!', '"', ':', ';') })
        }
    }
}
