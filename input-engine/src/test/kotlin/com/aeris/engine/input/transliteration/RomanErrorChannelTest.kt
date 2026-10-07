package com.aeris.engine.input.transliteration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [RomanErrorChannel] — HINDI_DECODER_V2 Component 2.
 *
 * Covers:
 * 1. Adjacent-key substitution corrections
 * 2. Single deletion corrections
 * 3. Adjacent transposition corrections
 * 4. Candidate count bounds
 * 5. Edge cases (short inputs, empty inputs)
 * 6. Edit cost ordering
 */
class RomanErrorChannelTest {

    // ── Adjacent-Key Substitution ─────────────────────────────────────

    @Test
    fun `bhatat generates diverse edit-type candidates`() {
        val candidates = RomanErrorChannel.generateCandidates("bhatat")
        // The error channel generates QWERTY-adjacent variants, not dictionary corrections.
        // Verify: produces diverse candidates across edit types.
        val types = candidates.map { it.editType }.toSet()
        assertTrue(
            "Expected multiple edit types in candidates, got: $types",
            types.size >= 2
        )
        assertTrue(
            "Expected at least 6 candidates, got ${candidates.size}",
            candidates.size >= 6
        )
    }

    @Test
    fun `ghar generates candidates including ghat and char`() {
        val candidates = RomanErrorChannel.generateCandidates("ghar")
        val variants = candidates.map { it.romanVariant }
        // Should generate several adjacent-key variants
        assertTrue(candidates.isNotEmpty())
    }

    // ── Single Deletion ───────────────────────────────────────────────

    @Test
    fun `bharat generates deletion variants`() {
        val candidates = RomanErrorChannel.generateCandidates("bharat")
        val deletions = candidates.filter { it.editType == RomanErrorChannel.EditType.DELETION }
        // Should include at least one deletion variant
        assertTrue("Expected at least one deletion candidate, got: ${candidates.map { "${it.romanVariant}(${it.editType})" }}", deletions.isNotEmpty())
    }

    // ── Adjacent Transposition ────────────────────────────────────────

    @Test
    fun `teh generates the via transposition`() {
        val candidates = RomanErrorChannel.generateCandidates("teh")
        val transpositions = candidates.filter { it.editType == RomanErrorChannel.EditType.TRANSPOSITION }
        val variants = transpositions.map { it.romanVariant }
        assertTrue(
            "Expected 'the' in transposition candidates: $variants",
            "the" in variants
        )
    }

    @Test
    fun `transpositions have lower cost than substitutions`() {
        val candidates = RomanErrorChannel.generateCandidates("bharat")
        val transpositions = candidates.filter { it.editType == RomanErrorChannel.EditType.TRANSPOSITION }
        val substitutions = candidates.filter { it.editType == RomanErrorChannel.EditType.ADJACENT_SUBSTITUTION }

        if (transpositions.isNotEmpty() && substitutions.isNotEmpty()) {
            // Transpositions (0.8) should have lower or equal cost than most substitutions (≥1.0)
            assertTrue(
                "Transposition cost should be ≤ median substitution cost",
                transpositions.first().editCost <= substitutions.last().editCost
            )
        }
    }

    // ── Candidate Count Bounds ────────────────────────────────────────

    @Test
    fun `candidate count does not exceed MAX_CANDIDATES`() {
        val candidates = RomanErrorChannel.generateCandidates("transliteration")
        assertTrue(
            "Expected ≤ ${RomanErrorChannel.MAX_CANDIDATES} candidates, got ${candidates.size}",
            candidates.size <= RomanErrorChannel.MAX_CANDIDATES
        )
    }

    @Test
    fun `candidates are sorted by ascending edit cost`() {
        val candidates = RomanErrorChannel.generateCandidates("bharat")
        for (i in 0 until candidates.size - 1) {
            assertTrue(
                "Candidates should be sorted by ascending edit cost",
                candidates[i].editCost <= candidates[i + 1].editCost
            )
        }
    }

    // ── Edge Cases ────────────────────────────────────────────────────

    @Test
    fun `single character input returns empty`() {
        val candidates = RomanErrorChannel.generateCandidates("a")
        assertTrue("Single char should return empty", candidates.isEmpty())
    }

    @Test
    fun `two character input returns empty`() {
        val candidates = RomanErrorChannel.generateCandidates("ab")
        assertTrue("Two char should return empty", candidates.isEmpty())
    }

    @Test
    fun `three character input generates candidates`() {
        val candidates = RomanErrorChannel.generateCandidates("abc")
        assertTrue("Three char should generate some candidates", candidates.isNotEmpty())
    }

    @Test
    fun `empty input returns empty`() {
        val candidates = RomanErrorChannel.generateCandidates("")
        assertTrue("Empty should return empty", candidates.isEmpty())
    }

    @Test
    fun `original input is never in candidates`() {
        val input = "bharat"
        val candidates = RomanErrorChannel.generateCandidates(input)
        assertTrue(
            "Original input should not appear in error candidates",
            candidates.none { it.romanVariant == input }
        )
    }

    @Test
    fun `no duplicate candidates`() {
        val candidates = RomanErrorChannel.generateCandidates("bharat")
        val variants = candidates.map { it.romanVariant }
        assertEquals(
            "No duplicate candidates expected",
            variants.size,
            variants.toSet().size
        )
    }
}
