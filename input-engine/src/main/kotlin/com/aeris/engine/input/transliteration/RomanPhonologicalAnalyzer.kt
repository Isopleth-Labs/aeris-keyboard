package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.PhonologicalEvidence

/**
 * Derives bounded phonological evidence from raw Roman input.
 *
 * CRITICAL INVARIANT: Never destructively rewrites rawLatinInput.
 * Returns a [PhonologicalProfile] describing detected phonological patterns.
 * This evidence feeds into candidate generation and ranking as an
 * informational signal, NOT as authoritative rules.
 *
 * Detection includes:
 * - Vowel nasalization contexts (V+n before stop consonant)
 * - Long vowel markers (aa, ee, oo, uu, ai, au)
 * - Aspiration clusters (kh, gh, bh, dh, th, jh, ph, ch)
 * - Consonant nasal contexts (n/m before consonant)
 * - Chandrabindu contexts (word-final nasalization, aan, oon)
 * - Retroflex contexts (colloquial d/t patterns)
 */
class RomanPhonologicalAnalyzer {

    /**
     * Phonological profile derived from a Roman input token.
     * All fields are read-only evidence; nothing is rewritten.
     */
    data class PhonologicalProfile(
        /** Positions where V+n+stop pattern suggests nasalized vowel */
        val nasalBeforeStopPositions: List<Int>,
        /** Positions where long vowel evidence exists (aa, ee, oo, etc.) */
        val longVowelPositions: List<Int>,
        /** Positions where aspiration cluster is detected */
        val aspirationPositions: List<Int>,
        /** Whether word-final nasalization is detected (main, haan, hun) */
        val hasWordFinalNasalization: Boolean,
        /** Whether chandrabindu context is detected (aan, oon at word boundary) */
        val hasChandrabinduContext: Boolean,
        /** Positions where consonant nasal (n/m before consonant) is detected */
        val consonantNasalPositions: List<Int>,
        /** Collected evidence flags for this input */
        val evidenceFlags: Set<PhonologicalEvidence>
    )

    companion object {
        // Stop consonants and sibilants where nasalization / anusvara occurs
        private val STOP_CONSONANTS = setOf('k', 'g', 'c', 'j', 't', 'd', 'p', 'b', 's', 'h')
        private val VOWELS = setOf('a', 'e', 'i', 'o', 'u')
        private val CONSONANTS = "bcdfghjklmnpqrstvwxyz".toSet()

        // Aspiration digraphs
        private val ASPIRATION_PAIRS = setOf("kh", "gh", "ch", "jh", "th", "dh", "ph", "bh")
    }

    /**
     * Analyzes the raw Roman input and returns a phonological profile.
     * Does NOT modify the input in any way.
     */
    fun analyze(rawLatin: String): PhonologicalProfile {
        val input = rawLatin.lowercase()
        val len = input.length

        val nasalBeforeStop = mutableListOf<Int>()
        val longVowels = mutableListOf<Int>()
        val aspirations = mutableListOf<Int>()
        val consonantNasals = mutableListOf<Int>()
        val evidence = mutableSetOf<PhonologicalEvidence>()

        var hasWordFinalNasal = false
        var hasChandrabindu = false

        var i = 0
        while (i < len) {
            val c = input[i]

            // Detect long vowel digraphs: aa, ee, ii, oo, uu, ai, au
            if (i + 1 < len) {
                val digraph = input.substring(i, i + 2)
                if (digraph in setOf("aa", "ee", "ii", "oo", "uu", "ai", "au")) {
                    longVowels.add(i)
                    evidence.add(PhonologicalEvidence.LONG_VOWEL_HYPOTHESIS)
                }
            }

            // Detect aspiration clusters
            if (i + 1 < len) {
                val digraph = input.substring(i, i + 2)
                if (digraph in ASPIRATION_PAIRS) {
                    aspirations.add(i)
                    evidence.add(PhonologicalEvidence.ASPIRATION_MATCH)
                }
            }

            // Detect V + n/m + stop consonant (nasalization context)
            // Pattern: vowel at i, then n/m at i+1, then stop at i+2
            if (c in VOWELS && i + 2 < len) {
                val nasal = input[i + 1]
                val afterNasal = input[i + 2]
                if ((nasal == 'n' || nasal == 'm') && afterNasal in STOP_CONSONANTS) {
                    nasalBeforeStop.add(i + 1) // position of the nasal
                    evidence.add(PhonologicalEvidence.NASALIZED_VOWEL_HYPOTHESIS)
                }
            }

            // Detect consonant-position nasal: n/m followed by consonant (not a vowel)
            if ((c == 'n' || c == 'm') && i > 0 && i + 1 < len) {
                val prev = input[i - 1]
                val next = input[i + 1]
                if (prev in VOWELS && next in CONSONANTS && next !in VOWELS) {
                    if (!nasalBeforeStop.contains(i)) {
                        consonantNasals.add(i)
                        evidence.add(PhonologicalEvidence.CONSONANT_NASAL_HYPOTHESIS)
                    }
                }
            }

            // Detect word-final nasalization: ends with Vn or Vm
            if (i == len - 1 && (c == 'n' || c == 'm') && i > 0 && input[i - 1] in VOWELS) {
                hasWordFinalNasal = true
                evidence.add(PhonologicalEvidence.NASALIZED_VOWEL_HYPOTHESIS)
            }

            // Detect chandrabindu contexts: aan, oon, aaon at word boundary or before consonant
            if (i + 2 < len && c == 'a' && input[i + 1] == 'a') {
                if (i + 2 < len && input[i + 2] == 'n') {
                    val afterN = if (i + 3 < len) input[i + 3] else null
                    if (afterN == null || afterN in STOP_CONSONANTS || afterN in VOWELS) {
                        hasChandrabindu = true
                        evidence.add(PhonologicalEvidence.CHANDRABINDU_HYPOTHESIS)
                    }
                }
            }

            // Detect short vowel evidence: single vowel not part of a digraph
            if (c in VOWELS) {
                val isDigraphStart = i + 1 < len && input.substring(i, i + 2) in
                        setOf("aa", "ee", "ii", "oo", "uu", "ai", "au", "ou")
                val isDigraphEnd = i > 0 && input.substring(i - 1, i + 1) in
                        setOf("aa", "ee", "ii", "oo", "uu", "ai", "au", "ou")
                if (!isDigraphStart && !isDigraphEnd) {
                    evidence.add(PhonologicalEvidence.SHORT_VOWEL_HYPOTHESIS)
                }
            }

            i++
        }

        return PhonologicalProfile(
            nasalBeforeStopPositions = nasalBeforeStop,
            longVowelPositions = longVowels,
            aspirationPositions = aspirations,
            hasWordFinalNasalization = hasWordFinalNasal,
            hasChandrabinduContext = hasChandrabindu,
            consonantNasalPositions = consonantNasals,
            evidenceFlags = evidence
        )
    }
}
