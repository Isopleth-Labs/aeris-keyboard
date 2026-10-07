package com.aeris.engine.prediction.indic

import com.aeris.core.model.key.IndicGlyphMetadata
import com.aeris.engine.prediction.lexicon.PackedBinaryLexicon
import com.aeris.engine.prediction.lexicon.hindi.HindiLexiconData
import com.aeris.engine.prediction.lm.HindiBigramData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verification of Commit Safety and Normalization Invariants.
 *
 * Directives verified:
 * - U+25CC dotted circle is DISPLAY ONLY, NEVER committed.
 * - Lexicons and Bigrams contain zero U+25CC leakage.
 * - CanonicalCommitText strictly preserves user orthography (matras, virama, nukta, chandrabindu, ZWJ, ZWNJ).
 * - NormalizedLookupToken policy strictly defines dictionary lookup transformations.
 */
class CommitSafetyAndNormalizationTest {

    // 1. Dotted circle prevented at source
    @Test
    fun testDottedCirclePreventedAtSource() {
        // Matra 'ि' (U+093F)
        val matraI = IndicGlyphMetadata.classify("\u093F")
        assertTrue("Display label must contain dotted circle for visual clarity", matraI.displayLabel.contains('\u25CC'))
        assertFalse("Commit text must NEVER contain dotted circle", matraI.canonicalCommitText.contains('\u25CC'))
        assertEquals("\u093F", matraI.canonicalCommitText)

        // Virama (U+094D)
        val virama = IndicGlyphMetadata.classify("\u094D")
        assertTrue(virama.displayLabel.contains('\u25CC'))
        assertFalse(virama.canonicalCommitText.contains('\u25CC'))
        assertEquals("\u094D", virama.canonicalCommitText)

        // Nukta (U+093C)
        val nukta = IndicGlyphMetadata.classify("\u093C")
        assertTrue(nukta.displayLabel.contains('\u25CC'))
        assertFalse(nukta.canonicalCommitText.contains('\u25CC'))
        assertEquals("\u093C", nukta.canonicalCommitText)
    }

    // 2. Lexicon and Bigram zero U+25CC leakage
    @Test
    fun testBinaryAssetsHaveZeroDottedCircleLeakage() {
        val lexicon = HindiLexiconData.getPackedLexicon()
        val prefixes = listOf("क", "म", "भ", "स", "प", "द", "न", "य", "र", "ल", "व")
        var checkedCount = 0
        for (pref in prefixes) {
            val words = lexicon.findTopCompletions(pref, limit = 50)
            for (hit in words) {
                checkedCount++
                assertFalse(
                    "Lexicon entry '${hit.word}' must never contain U+25CC",
                    hit.word.contains('\u25CC')
                )
            }
        }
        assertTrue("Must have verified lexicon completions", checkedCount > 50)
        assertFalse("Lexicon must not contain standalone dotted circle", lexicon.containsWord("\u25CC"))

        val bigram = HindiBigramData.getBigramModel()
        assertTrue("Bigram contexts must not contain U+25CC", bigram.contexts.none { it.contains('\u25CC') })
    }

    // 3. User orthography preservation in CanonicalCommitText
    @Test
    fun testCanonicalCommitTextPreservesUserOrthography() {
        // Matras
        val matraWords = listOf("कि", "की", "कु", "कू", "के", "कै", "को", "कौ", "कृ")
        for (word in matraWords) {
            val commit = IndicUnicodeNormalizer.normalizeForCommit(word)
            assertEquals("Matra word '$word' must be preserved exactly", word, commit.value)
        }

        // Virama / Halant
        val viramaWord = "उत्कृष्ट"
        assertEquals(viramaWord, IndicUnicodeNormalizer.normalizeForCommit(viramaWord).value)

        // Nukta
        val nuktaWords = listOf("क़िला", "फ़िल्म", "पेड़", "पढ़ना", "ज़िंदगी")
        for (word in nuktaWords) {
            val commit = IndicUnicodeNormalizer.normalizeForCommit(word)
            assertEquals("Nukta word '$word' must be preserved", word, commit.value)
            assertTrue(commit.value.contains('\u093C'))
        }

        // Chandrabindu, Anusvara, Visarga
        val marks = listOf("हूँ", "हाँ", "आँख", "संस्कृत", "दुःख", "पुनः")
        for (word in marks) {
            val commit = IndicUnicodeNormalizer.normalizeForCommit(word)
            assertEquals("Marked word '$word' must be preserved", word, commit.value)
        }
    }

    // 4. Exact codepoint assertions for ZWJ and ZWNJ
    @Test
    fun testExactCodepointsPreservedForZwjAndZwnj() {
        // ZWJ: क + ् + U+200D + क
        val zwjSequence = "\u0915\u094D\u200D\u0915"
        val zwjCommit = IndicUnicodeNormalizer.normalizeForCommit(zwjSequence)
        assertEquals(4, zwjCommit.value.length)
        assertEquals('\u0915', zwjCommit.value[0])
        assertEquals('\u094D', zwjCommit.value[1])
        assertEquals('\u200D', zwjCommit.value[2]) // ZWJ preserved
        assertEquals('\u0915', zwjCommit.value[3])

        // ZWNJ: क + ् + U+200C + क
        val zwnjSequence = "\u0915\u094D\u200C\u0915"
        val zwnjCommit = IndicUnicodeNormalizer.normalizeForCommit(zwnjSequence)
        assertEquals(4, zwnjCommit.value.length)
        assertEquals('\u0915', zwnjCommit.value[0])
        assertEquals('\u094D', zwnjCommit.value[1])
        assertEquals('\u200C', zwnjCommit.value[2]) // ZWNJ preserved
        assertEquals('\u0915', zwnjCommit.value[3])
    }

    // 5. NormalizedLookupToken explicit lookup policies
    @Test
    fun testNormalizedLookupTokenPolicies() {
        // Precomposed Nukta decomposition for lookup
        val precomposedKa = "\u0958" // क़ precomposed
        val lookup = IndicUnicodeNormalizer.normalizeForLookupToken(precomposedKa)
        assertEquals("Canonical lookup must decompose precomposed nukta", "\u0915\u093C", lookup.normalized)

        // Formatting controls stripped from lookup
        val textWithBom = "\uFEFFभारत"
        val lookupBom = IndicUnicodeNormalizer.normalizeForLookupToken(textWithBom)
        assertEquals("BOM must be stripped from lookup", "भारत", lookupBom.normalized)

        // Valid ZWJ after virama retained for half-form lookup
        val halfForm = "\u0915\u094D\u200D"
        val lookupHalf = IndicUnicodeNormalizer.normalizeForLookupToken(halfForm)
        assertEquals("\u0915\u094D\u200D", lookupHalf.normalized)
        assertTrue(lookupHalf.hasOrthographicControls)
    }
}
