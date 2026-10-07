package com.aeris.engine.prediction.indic

import java.text.Normalizer

/**
 * Explicit token representations separating lookup normalization from commit normalization.
 */
data class NormalizedLookupToken(
    val raw: String,
    val normalized: String,
    val hasOrthographicControls: Boolean
)

data class CanonicalCommitText(
    val value: String
)

enum class IndicLookupNormalizationPolicy {
    /**
     * Preserves valid orthographic controls (ZWJ/ZWNJ after virama, nukta, combining marks)
     * and normalizes to NFC baseline.
     */
    CANONICAL_PRESERVING,

    /**
     * Strips non-essential formatting for loose dictionary matching while retaining letters/matras.
     */
    LOOSE_MATCHING
}

/**
 * Production-grade Indic Unicode Normalizer for Aeris.
 *
 * Implements strict distinction between:
 * - [normalizeForCommit]: Preserves exact user orthographic choices and canonical NFC structure for text commit.
 *   Never silently alters committed text beyond ensuring zero U+25CC dotted circle leakage.
 * - [normalizeForLookupToken]: Generates a [NormalizedLookupToken] adhering to [IndicLookupNormalizationPolicy].
 *   NFC is baseline. Deliberately preserves Nukta, Virama, combining marks, and valid ZWJ/ZWNJ.
 */
object IndicUnicodeNormalizer {

    // Devanagari Unicode Block: U+0900 to U+097F
    const val DEVANAGARI_START = 0x0900
    const val DEVANAGARI_END = 0x097F

    // Zero-width & formatting code points
    const val ZWNJ = '\u200C'
    const val ZWJ = '\u200D'
    const val BOM = '\uFEFF'
    const val DOTTED_CIRCLE = '\u25CC'
    const val VIRAMA = '\u094D'
    const val NUKTA = '\u093C'

    // Precomposed Devanagari Nukta characters (Composition Exclusions in UAX #15)
    // U+0958 -> U+0915 U+093C (क़)
    // U+0959 -> U+0916 U+093C (ख़)
    // U+095A -> U+0917 U+093C (ग़)
    // U+095B -> U+091C U+093C (ज़)
    // U+095C -> U+0921 U+093C (ड़)
    // U+095D -> U+0922 U+093C (ढ़)
    // U+095E -> U+092B U+093C (फ़)
    // U+095F -> U+092F U+093C (य़)
    private val PRECOMPOSED_NUKTA_MAP: Map<Char, String> = mapOf(
        '\u0958' to "\u0915\u093C",
        '\u0959' to "\u0916\u093C",
        '\u095A' to "\u0917\u093C",
        '\u095B' to "\u091C\u093C",
        '\u095C' to "\u0921\u093C",
        '\u095D' to "\u0922\u093C",
        '\u095E' to "\u092B\u093C",
        '\u095F' to "\u092F\u093C"
    )

    /**
     * Canonical commit normalization.
     * Guarantees zero U+25CC dotted circle leakage and applies NFC baseline.
     * Never strips ZWJ/ZWNJ or alters user input.
     */
    fun normalizeForCommit(text: String): CanonicalCommitText {
        if (text.isEmpty()) return CanonicalCommitText("")
        val stripped = if (text.contains(DOTTED_CIRCLE)) text.replace(DOTTED_CIRCLE.toString(), "") else text
        val nfc = Normalizer.normalize(stripped, Normalizer.Form.NFC)
        return CanonicalCommitText(nfc)
    }

    /**
     * Legacy helper returning raw String for commit text.
     */
    fun normalizeForCommitString(text: String): String = normalizeForCommit(text).value

    /**
     * Canonical lookup token normalization.
     *
     * Rules:
     * 1. NFC baseline.
     * 2. Canonicalizes precomposed nukta forms to canonical decomposed (Base + U+093C)
     *    in accordance with UAX #15 Composition Exclusion.
     * 3. Preserves legitimate orthographic controls:
     *    - ZWJ following Virama (half-consonant / conjunct control)
     *    - ZWNJ following Virama (explicit halant control)
     * 4. Strips non-semantic formatting controls (BOM U+FEFF, Dotted Circle U+25CC, isolated ZWJ/ZWNJ).
     */
    fun normalizeForLookupToken(
        token: String,
        policy: IndicLookupNormalizationPolicy = IndicLookupNormalizationPolicy.CANONICAL_PRESERVING
    ): NormalizedLookupToken {
        if (token.isEmpty()) {
            return NormalizedLookupToken(raw = "", normalized = "", hasOrthographicControls = false)
        }

        val trimmed = token.trim()
        val nfc = Normalizer.normalize(trimmed, Normalizer.Form.NFC)

        val sb = StringBuilder(nfc.length)
        var hasControls = false

        for (i in 0 until nfc.length) {
            val ch = nfc[i]

            // Check precomposed nukta expansion
            val decomposedNukta = PRECOMPOSED_NUKTA_MAP[ch]
            if (decomposedNukta != null) {
                sb.append(decomposedNukta)
                continue
            }

            when (ch) {
                BOM, DOTTED_CIRCLE -> {
                    // Non-semantic formatting controls are strictly excluded from lookup
                }
                ZWJ -> {
                    hasControls = true
                    if (policy == IndicLookupNormalizationPolicy.CANONICAL_PRESERVING) {
                        // Preserve ZWJ when preceded by Virama (forming half-consonant)
                        if (i > 0 && nfc[i - 1] == VIRAMA) {
                            sb.append(ZWJ)
                        }
                    }
                }
                ZWNJ -> {
                    hasControls = true
                    if (policy == IndicLookupNormalizationPolicy.CANONICAL_PRESERVING) {
                        // Preserve ZWNJ when preceded by Virama (forcing explicit halant)
                        if (i > 0 && nfc[i - 1] == VIRAMA) {
                            sb.append(ZWNJ)
                        }
                    }
                }
                else -> {
                    sb.append(ch)
                }
            }
        }

        return NormalizedLookupToken(
            raw = token,
            normalized = sb.toString(),
            hasOrthographicControls = hasControls
        )
    }

    /**
     * Convenience method returning normalized String for lexicon lookup.
     */
    fun normalizeForLookup(token: String): String = normalizeForLookupToken(token).normalized

    /**
     * Returns true if character is in Devanagari block (U+0900..U+097F).
     */
    fun isDevanagariChar(c: Char): Boolean {
        return c.code in DEVANAGARI_START..DEVANAGARI_END
    }

    /**
     * Returns true if character is a Devanagari vowel sign (matra) or combining mark.
     */
    fun isDevanagariCombiningMark(c: Char): Boolean {
        val code = c.code
        return (code in 0x0901..0x0903) || // Chandrabindu, Anusvara, Visarga
                (code in 0x093A..0x094F) || // Nukta, Matras, Virama
                (code in 0x0951..0x0957) || // Vedic marks
                (code in 0x0962..0x0963)    // Vocalic matras
    }

    /**
     * Returns true if character is an independent Devanagari vowel or consonant.
     */
    fun isDevanagariBase(c: Char): Boolean {
        val code = c.code
        return (code in 0x0904..0x0939) || // Independent vowels & consonants
                (code in 0x0958..0x0961) || // Nukta consonants & independent vowels
                (code in 0x0972..0x097F)    // Extended consonants
    }

    /**
     * Returns true if the string contains at least one Devanagari character.
     */
    fun containsDevanagari(text: String): Boolean {
        for (i in 0 until text.length) {
            if (isDevanagariChar(text[i])) return true
        }
        return false
    }

    /**
     * Validates whether a token is a clean Devanagari word (no mixed Latin letters or symbols).
     */
    fun isCleanDevanagariWord(token: String): Boolean {
        if (token.isEmpty()) return false
        val normalized = normalizeForLookup(token)
        if (normalized.isEmpty()) return false
        for (ch in normalized) {
            val code = ch.code
            val isDeva = code in DEVANAGARI_START..DEVANAGARI_END || ch == ZWJ || ch == ZWNJ
            if (!isDeva && !Character.isWhitespace(ch)) {
                return false
            }
        }
        return true
    }
}
