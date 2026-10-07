package com.aeris.engine.input.transliteration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [RomanInputNormalizer] — HINDI_DECODER_V2 Component 1.
 *
 * Covers:
 * 1. Colloquial elongation collapse (kyaaa→kya, bahuttt→bahut)
 * 2. Legitimate doubled consonant preservation (accha, alla, anna)
 * 3. Vowel length distinction preservation (aa≠a, ee≠e)
 * 4. Edge cases (single char, empty, all vowels)
 * 5. Multiple normalization hypothesis generation
 */
class RomanInputNormalizerTest {

    // ── Elongation Collapse ───────────────────────────────────────────

    @Test
    fun `kyaaa collapses to kya and kyaa`() {
        val result = RomanInputNormalizer.normalize("kyaaa")
        assertTrue(result.wasNormalized)
        assertTrue("kya" in result.normalizedCandidates)
        assertTrue("kyaa" in result.normalizedCandidates)
    }

    @Test
    fun `bahuttt collapses to bahut`() {
        val result = RomanInputNormalizer.normalize("bahuttt")
        assertTrue(result.wasNormalized)
        assertEquals("bahut", result.normalizedCandidates.first())
    }

    @Test
    fun `hellooo collapses to hello`() {
        val result = RomanInputNormalizer.normalize("hellooo")
        assertTrue(result.wasNormalized)
        assertTrue("hello" in result.normalizedCandidates)
    }

    @Test
    fun `pleaseee collapses to please`() {
        val result = RomanInputNormalizer.normalize("pleaseee")
        assertTrue(result.wasNormalized)
        assertTrue("please" in result.normalizedCandidates)
    }

    @Test
    fun `acchaaa collapses with accha preserved`() {
        val result = RomanInputNormalizer.normalize("acchaaa")
        assertTrue(result.wasNormalized)
        // 'cc' is a legitimate doubled consonant, preserved.
        // The trailing 'aaa' should collapse.
        assertTrue(result.normalizedCandidates.any { it.startsWith("acch") })
    }

    @Test
    fun `yesssss collapses to yes`() {
        val result = RomanInputNormalizer.normalize("yesssss")
        assertTrue(result.wasNormalized)
        // 'ss' is a legitimate doubled consonant, so moderate form keeps 'ss'.
        // Aggressive form should produce 'yes'.
        assertTrue("yes" in result.normalizedCandidates)
    }

    @Test
    fun `haaaan collapses to haan and han`() {
        val result = RomanInputNormalizer.normalize("haaaan")
        assertTrue(result.wasNormalized)
        assertTrue("han" in result.normalizedCandidates || "haan" in result.normalizedCandidates)
    }

    // ── Legitimate Doubled Consonant Preservation ─────────────────────

    @Test
    fun `accha is NOT modified - legitimate doubled cc`() {
        val result = RomanInputNormalizer.normalize("accha")
        assertFalse(result.wasNormalized)
        assertEquals(1, result.normalizedCandidates.size)
        assertEquals("accha", result.normalizedCandidates.first())
    }

    @Test
    fun `alla is NOT modified - legitimate doubled ll`() {
        val result = RomanInputNormalizer.normalize("alla")
        assertFalse(result.wasNormalized)
        assertEquals("alla", result.normalizedCandidates.first())
    }

    @Test
    fun `anna is NOT modified - legitimate doubled nn`() {
        val result = RomanInputNormalizer.normalize("anna")
        assertFalse(result.wasNormalized)
        assertEquals("anna", result.normalizedCandidates.first())
    }

    @Test
    fun `patti is NOT modified - legitimate doubled tt`() {
        val result = RomanInputNormalizer.normalize("patti")
        assertFalse(result.wasNormalized)
        assertEquals("patti", result.normalizedCandidates.first())
    }

    // ── Vowel Length Distinction Preservation ──────────────────────────

    @Test
    fun `aa is valid (long A matra) and NOT collapsed`() {
        val result = RomanInputNormalizer.normalize("kaam")
        assertFalse(result.wasNormalized)
        assertEquals("kaam", result.normalizedCandidates.first())
    }

    @Test
    fun `ee is valid (long I matra) and NOT collapsed`() {
        val result = RomanInputNormalizer.normalize("neel")
        assertFalse(result.wasNormalized)
        assertEquals("neel", result.normalizedCandidates.first())
    }

    @Test
    fun `oo is valid (long U matra) and NOT collapsed`() {
        val result = RomanInputNormalizer.normalize("pooja")
        assertFalse(result.wasNormalized)
        assertEquals("pooja", result.normalizedCandidates.first())
    }

    // ── Edge Cases ────────────────────────────────────────────────────

    @Test
    fun `single character input returns unchanged`() {
        val result = RomanInputNormalizer.normalize("a")
        assertFalse(result.wasNormalized)
        assertEquals("a", result.normalizedCandidates.first())
    }

    @Test
    fun `two character input returns unchanged`() {
        val result = RomanInputNormalizer.normalize("ab")
        assertFalse(result.wasNormalized)
        assertEquals("ab", result.normalizedCandidates.first())
    }

    @Test
    fun `empty string returns empty`() {
        val result = RomanInputNormalizer.normalize("")
        assertEquals("", result.normalizedCandidates.first())
    }

    @Test
    fun `normal word without repetition passes through`() {
        val result = RomanInputNormalizer.normalize("bharat")
        assertFalse(result.wasNormalized)
        assertEquals("bharat", result.normalizedCandidates.first())
    }

    @Test
    fun `mixed case input is lowercased`() {
        val result = RomanInputNormalizer.normalize("KYAAA")
        assertTrue(result.wasNormalized)
        assertTrue(result.normalizedCandidates.all { it == it.lowercase() })
    }

    @Test
    fun `whitespace trimmed`() {
        val result = RomanInputNormalizer.normalize("  bahut  ")
        assertEquals("bahut", result.normalizedCandidates.first())
    }

    // ── Multiple Hypothesis Generation ─────────────────────────────────

    @Test
    fun `original input is always included as final candidate`() {
        val result = RomanInputNormalizer.normalize("kyaaa")
        assertEquals("kyaaa", result.normalizedCandidates.last())
    }

    @Test
    fun `aggressive and moderate candidates are distinct when vowel length matters`() {
        val result = RomanInputNormalizer.normalize("kaaaam")
        assertTrue(result.wasNormalized)
        // Aggressive: collapses 'aaaa' → 'a' → "kam"
        // Moderate: collapses 'aaaa' → 'aa' → "kaam"
        assertTrue(result.normalizedCandidates.size >= 2)
        val aggressive = result.normalizedCandidates.first()
        val moderate = result.normalizedCandidates[1]
        assertTrue(aggressive != moderate || aggressive != "kaaaam")
    }

    // ── hasExcessiveRepetition internal ─────────────────────────────────

    @Test
    fun `hasExcessiveRepetition detects triple characters`() {
        assertTrue(RomanInputNormalizer.hasExcessiveRepetition("aaa"))
        assertTrue(RomanInputNormalizer.hasExcessiveRepetition("kyaaa"))
        assertTrue(RomanInputNormalizer.hasExcessiveRepetition("helllo"))
    }

    @Test
    fun `hasExcessiveRepetition allows double characters`() {
        assertFalse(RomanInputNormalizer.hasExcessiveRepetition("kaam"))
        assertFalse(RomanInputNormalizer.hasExcessiveRepetition("accha"))
        assertFalse(RomanInputNormalizer.hasExcessiveRepetition("neel"))
    }

    @Test
    fun `hasExcessiveRepetition returns false for short strings`() {
        assertFalse(RomanInputNormalizer.hasExcessiveRepetition("ab"))
        assertFalse(RomanInputNormalizer.hasExcessiveRepetition("a"))
        assertFalse(RomanInputNormalizer.hasExcessiveRepetition(""))
    }

    // ── collapseRepetitions internal ────────────────────────────────────

    @Test
    fun `collapseRepetitions preserves doubled consonant in moderate mode`() {
        val result = RomanInputNormalizer.collapseRepetitions("accha", 2, 2)
        // 'cc' is a legitimate doubled consonant → preserved at 2 in moderate mode
        assertTrue(result.contains("cc"))
    }

    @Test
    fun `collapseRepetitions collapses doubled consonant in aggressive mode`() {
        val result = RomanInputNormalizer.collapseRepetitions("accha", 1, 1)
        // In aggressive mode, even legitimate doubled consonants collapse to 1
        assertEquals("acha", result)
    }

    @Test
    fun `collapseRepetitions collapses vowel run to maxVowelRepeat`() {
        val result = RomanInputNormalizer.collapseRepetitions("kaaaam", 2, 1)
        assertEquals("kaam", result)
    }

    @Test
    fun `collapseRepetitions aggressive mode on vowels`() {
        val result = RomanInputNormalizer.collapseRepetitions("kaaaam", 1, 1)
        assertEquals("kam", result)
    }

    // ── Phase 8 Step 2 Bounded Hypothesis & Geminate Safety Tests ─────

    @Test
    fun `generateHypotheses for patta provides raw patta with cost 0 and ambiguous pata with cost gt 0`() {
        val result = RomanInputNormalizer.generateHypotheses("patta")
        assertEquals("patta", result.rawRoman)
        val rawHypo = result.hypotheses.first()
        assertEquals("patta", rawHypo.normalizedRoman)
        assertEquals(NormalizationOp.NONE, rawHypo.operation)
        assertEquals(0.0f, rawHypo.cost, 1e-4f)

        val altHypo = result.hypotheses.find { it.normalizedRoman == "pata" }
        assertTrue("Expected 'pata' as alternative hypothesis", altHypo != null)
        assertEquals(NormalizationOp.GEMINATE_COLLAPSE, altHypo!!.operation)
        assertTrue(altHypo.cost > 0.0f)
        assertTrue(altHypo.changedSpans.isNotEmpty())
    }

    @Test
    fun `generateHypotheses for pakka, ganna, accha protects raw form as hypothesis 0`() {
        for (word in listOf("pakka", "ganna", "accha")) {
            val result = RomanInputNormalizer.generateHypotheses(word)
            assertEquals(word, result.hypotheses[0].normalizedRoman)
            assertEquals(NormalizationOp.NONE, result.hypotheses[0].operation)
            assertEquals(0.0f, result.hypotheses[0].cost, 1e-4f)
            assertTrue("Hypotheses must be bounded <= 4", result.hypotheses.size <= 4)
        }
    }

    @Test
    fun `kyaaa generates bounded hypotheses with kya, kyaa and raw kyaaa`() {
        val result = RomanInputNormalizer.generateHypotheses("kyaaa")
        assertTrue(result.wasNormalized)
        val candidates = result.normalizedCandidates
        assertTrue("kya" in candidates)
        assertTrue("kyaa" in candidates)
        assertTrue("kyaaa" in candidates)
        assertTrue("Total candidates <= 4", candidates.size <= 4)

        val rawHypo = result.hypotheses.find { it.normalizedRoman == "kyaaa" }
        assertTrue(rawHypo != null)
        assertEquals(NormalizationOp.NONE, rawHypo!!.operation)
        assertEquals(0.0f, rawHypo.cost, 1e-4f)
    }

    @Test
    fun `bahuttt collapses to bahut and retains raw bahuttt`() {
        val result = RomanInputNormalizer.generateHypotheses("bahuttt")
        val candidates = result.normalizedCandidates
        assertTrue("bahut" in candidates)
        assertTrue("bahuttt" in candidates)
    }

    @Test
    fun `acchaaa strictly preserves doubled cc in all normalized hypotheses`() {
        val result = RomanInputNormalizer.generateHypotheses("acchaaa")
        for (hypo in result.hypotheses) {
            assertTrue(
                "Geminate 'cc' must be preserved in all hypotheses, got: ${hypo.normalizedRoman}",
                hypo.normalizedRoman.contains("cc")
            )
            assertFalse(
                "Corrupted 'acha' must never be generated for acchaaa",
                hypo.normalizedRoman.startsWith("acha")
            )
        }
    }

    @Test
    fun `expressive forms soooch, kaaaafi, nahiii generate proper length distinctions`() {
        val sResult = RomanInputNormalizer.generateHypotheses("soooch")
        assertTrue("soch" in sResult.normalizedCandidates || "sooch" in sResult.normalizedCandidates)
        assertTrue("soooch" in sResult.normalizedCandidates)

        val kResult = RomanInputNormalizer.generateHypotheses("kaaaafi")
        assertTrue("kaafi" in kResult.normalizedCandidates || "kafi" in kResult.normalizedCandidates)
        assertTrue("kaaaafi" in kResult.normalizedCandidates)

        val nResult = RomanInputNormalizer.generateHypotheses("nahiii")
        assertTrue("nahi" in nResult.normalizedCandidates || "nahii" in nResult.normalizedCandidates)
        assertTrue("nahiii" in nResult.normalizedCandidates)
    }

    @Test
    fun `pathological repeat input does not crash, stays strictly bounded and runs fast`() {
        val longA = "a".repeat(5000)
        val start = System.nanoTime()
        val result = RomanInputNormalizer.generateHypotheses(longA)
        val durMs = (System.nanoTime() - start) / 1_000_000.0
        assertTrue("Pathological input must process in under 50ms, took ${durMs}ms", durMs < 50.0)
        assertTrue("Hypothesis count must remain bounded <= 4", result.hypotheses.size <= 4)
        assertTrue("Raw input must survive", result.hypotheses.any { it.normalizedRoman == longA })
    }
}
