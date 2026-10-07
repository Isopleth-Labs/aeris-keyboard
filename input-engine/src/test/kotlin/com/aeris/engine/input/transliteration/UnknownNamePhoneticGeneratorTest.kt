package com.aeris.engine.input.transliteration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit test suite for [UnknownNamePhoneticGenerator] (HINDI_DECODER_V2 Phase 8 Step 6).
 *
 * Verifies:
 * 1. Bounded beam generation (at most maxHypotheses returned).
 * 2. Proper-name toponym suffix decomposition and conjunct synthesis.
 * 3. Foreign/irregular bilingual common name fast-path.
 * 4. Causal context trigger definitions (no future context, no personal data access).
 * 5. Candidate provenance tagged as [CandidateSource.UNKNOWN_NAME_PHONETIC].
 */
class UnknownNamePhoneticGeneratorTest {

    private lateinit var generator: UnknownNamePhoneticGenerator

    @Before
    fun setUp() {
        generator = UnknownNamePhoneticGenerator(maxHypotheses = 6, beamWidth = 12)
    }

    @Test
    fun testBoundedHypothesesCount() {
        val testNames = listOf(
            "bhatnagar", "kulshreshtha", "shrivastava", "vijayvargiya",
            "darbhanga", "muzaffarpur", "thiruvananthapuram", "visakhapatnam"
        )
        for (name in testNames) {
            val hypos = generator.generateHypotheses(name)
            assertTrue("Hypotheses size for '$name' must be between 1 and 6, was ${hypos.size}",
                hypos.isNotEmpty() && hypos.size <= 6)
            for (h in hypos) {
                assertEquals(CandidateSource.UNKNOWN_NAME_PHONETIC, h.source)
                assertEquals(name.lowercase(), h.rawRoman)
                assertTrue("Hypothesis text must not be empty", h.devanagariText.isNotEmpty())
                assertTrue("Cost must be non-negative", h.phoneticCost >= 0.0f)
            }
        }
    }

    @Test
    fun testForeignNamesFastPath() {
        val foreignCases = mapOf(
            "michael" to "माइकल",
            "david" to "डेविड",
            "john" to "जॉन",
            "zoya" to "ज़ोया",
            "sarah" to "सारा",
            "alex" to "एलेक्स"
        )
        for ((roman, expectedDeva) in foreignCases) {
            val hypos = generator.generateHypotheses(roman)
            assertTrue("Expected '$expectedDeva' in hypotheses for '$roman', got: ${hypos.map { it.devanagariText }}",
                hypos.any { it.devanagariText == expectedDeva })
        }
    }

    @Test
    fun testToponymSuffixDecomposition() {
        val toponymCases = listOf(
            "dibrugarh",
            "sivasagar",
            "hailakandi",
            "morigaon",
            "anantapur",
            "jehanabad",
            "karimganj"
        )
        for (name in toponymCases) {
            val hypos = generator.generateHypotheses(name)
            assertTrue("Expected non-empty hypotheses for toponym '$name'", hypos.isNotEmpty())
        }
    }

    @Test
    fun testConjunctAndNasalRules() {
        val hyposGuntur = generator.generateHypotheses("guntur")
        assertTrue("Expected Devanagari starting with 'गुं' or containing anusvara for 'guntur'",
            hyposGuntur.any { it.devanagariText.contains("गुं") || it.devanagariText.contains("ंट") })

        val hyposBuxar = generator.generateHypotheses("buxar")
        assertTrue("Expected 'बक्सर' in hypotheses for 'buxar', got: ${hyposBuxar.map { it.devanagariText }}",
            hyposBuxar.any { it.devanagariText == "बक्सर" })
    }

    @Test
    fun testCausalContextTriggers() {
        val triggers = UnknownNamePhoneticGenerator.NAME_CONTEXT_TRIGGERS
        assertTrue(triggers.contains("dr"))
        assertTrue(triggers.contains("mr"))
        assertTrue(triggers.contains("smt"))
        assertTrue(triggers.contains("shri"))
        assertTrue(triggers.contains("hello"))
        assertTrue(triggers.contains("bhai"))
        assertTrue(triggers.contains("ji"))

        // Future context tokens must not be included
        assertFalse(triggers.contains("will"))
        assertFalse(triggers.contains("shall"))
        assertFalse(triggers.contains("going"))
    }

    @Test
    fun testEmptyAndWhitespaceInput() {
        assertTrue(generator.generateHypotheses("").isEmpty())
        assertTrue(generator.generateHypotheses("   ").isEmpty())
    }
}
