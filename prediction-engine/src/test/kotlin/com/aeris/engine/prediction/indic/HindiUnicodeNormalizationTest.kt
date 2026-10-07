package com.aeris.engine.prediction.indic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer

class HindiUnicodeNormalizationTest {

    @Test
    fun testNfcNormalization() {
        val decomposed = "\u0915\u093E" // क + ा
        val composed = "का"
        val commitText = IndicUnicodeNormalizer.normalizeForCommit(decomposed)
        assertEquals(composed, commitText.value)
        assertEquals(composed, IndicUnicodeNormalizer.normalizeForLookup(decomposed))
    }

    @Test
    fun testZeroWidthFormattingPreservationAndStripping() {
        // Valid orthographic controls: Virama + ZWJ (half-form) and Virama + ZWNJ (explicit halant)
        val halfConsonant = "क्\u200Dय" // क + virama + ZWJ + य
        val explicitHalant = "क्\u200Cय" // क + virama + ZWNJ + य

        val lookupToken1 = IndicUnicodeNormalizer.normalizeForLookupToken(halfConsonant)
        assertTrue("ZWJ preceded by virama must be preserved in canonical lookup", lookupToken1.normalized.contains("\u200D"))
        assertTrue(lookupToken1.hasOrthographicControls)

        val lookupToken2 = IndicUnicodeNormalizer.normalizeForLookupToken(explicitHalant)
        assertTrue("ZWNJ preceded by virama must be preserved in canonical lookup", lookupToken2.normalized.contains("\u200C"))
        assertTrue(lookupToken2.hasOrthographicControls)

        // Loose policy strips them
        val looseToken = IndicUnicodeNormalizer.normalizeForLookupToken(halfConsonant, IndicLookupNormalizationPolicy.LOOSE_MATCHING)
        assertFalse("Loose policy strips ZWJ", looseToken.normalized.contains("\u200D"))

        // Standalone or orphaned ZWJ/ZWNJ without virama is stripped
        val orphaned = "क\u200Dष"
        val normalizedOrphaned = IndicUnicodeNormalizer.normalizeForLookup(orphaned)
        assertFalse(normalizedOrphaned.contains("\u200D"))
    }

    @Test
    fun testMatrasAttachment() {
        val matraWords = listOf(
            "का", "कि", "की", "कु", "कू", "के", "कै", "को", "कौ"
        )
        for (word in matraWords) {
            assertTrue("Word $word must be clean Devanagari", IndicUnicodeNormalizer.isCleanDevanagariWord(word))
            assertEquals(word, IndicUnicodeNormalizer.normalizeForCommit(word).value)
        }
    }

    @Test
    fun testCombiningMarksAnusvaraChandrabinduVisarga() {
        val marksWords = listOf(
            "हूँ", "हाँ", "आँख", "गाँव", "चाँद", "माँ", "साँस", "दुःख", "पुनः", "प्रायः", "अतः"
        )
        for (word in marksWords) {
            assertTrue("Word $word must be clean Devanagari", IndicUnicodeNormalizer.isCleanDevanagariWord(word))
            val normalized = IndicUnicodeNormalizer.normalizeForLookup(word)
            assertTrue("Normalized must not be empty for $word", normalized.isNotEmpty())
        }
    }

    @Test
    fun testConjunctsAndViramaHalant() {
        val conjunctWords = listOf(
            "क्त", "क्र", "प्र", "त्र", "क्ष", "ज्ञ", "श्र",
            "राष्ट्र", "राष्ट्रीय", "स्वास्थ्य", "दृष्टिकोण", "प्रकृति", "विज्ञान"
        )
        for (word in conjunctWords) {
            assertTrue("Word $word must be clean Devanagari", IndicUnicodeNormalizer.isCleanDevanagariWord(word))
            assertEquals(word, IndicUnicodeNormalizer.normalizeForCommit(word).value)
        }
    }

    @Test
    fun testNuktaCharacters() {
        val nuktaWords = listOf(
            "क़", "फ़", "ज़", "ड़", "ढ़",
            "फ़िल्म", "ज़रूर", "ज़िंदगी", "क़ानून", "साफ़", "पेड़", "सड़क", "गाड़ी"
        )
        for (word in nuktaWords) {
            assertTrue("Word $word must be clean Devanagari", IndicUnicodeNormalizer.isCleanDevanagariWord(word))
            val lookupNorm = IndicUnicodeNormalizer.normalizeForLookup(word)
            assertTrue("Lookup norm must preserve nukta character for $word", lookupNorm.contains("\u093C") || nuktaWords.contains(lookupNorm))
        }
    }

    @Test
    fun testPrecomposedNuktaCanonicalDecomposition() {
        // U+0958 (precomposed क़) -> U+0915 U+093C (क + nukta)
        val precomposedQa = "\u0958"
        val decomposedQa = "\u0915\u093C"
        assertEquals(decomposedQa, IndicUnicodeNormalizer.normalizeForLookup(precomposedQa))
    }

    @Test
    fun testDottedCircleNeverLeakedInCommit() {
        val withDottedCircle = "\u25CC\u093E" // ◌ + ा
        val committed = IndicUnicodeNormalizer.normalizeForCommit(withDottedCircle)
        assertFalse(committed.value.contains("\u25CC"))
        assertEquals("\u093E", committed.value)
    }
}
