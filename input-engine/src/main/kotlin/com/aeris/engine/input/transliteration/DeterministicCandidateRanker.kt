package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.LexiconClassification
import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.PhonologicalCandidate
import com.aeris.core.model.transliteration.PhonologicalEvidence
import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import java.text.Normalizer

/**
 * Deterministic multi-signal candidate ranker for neural/hybrid transliteration.
 *
 * Scoring Formula:
 * finalScore = neuralScore + contextScore + frequencyScore + lexiconScore + aksharaScore + phonologicalScore
 *
 * Calibrated and frozen integer weights:
 * - Neural weight: 1.0 (0..200)
 * - Context weight: 1.0 (0..100 from bigram transitions)
 * - Frequency weight: 0.3 (0..30 from unigram frequency)
 * - Lexicon Override: +180 (for [LexiconClassification.VERIFIED_UNAMBIGUOUS_OVERRIDE])
 * - Lexicon Bonus: +60 (for [LexiconClassification.CONTEXTUAL_BONUS])
 * - Phonological candidate score: 30..65 (bounded multi-hypothesis)
 * - Akshara fallback baseline: 30 (emergency zero-disk fallback)
 */
class DeterministicCandidateRanker(
    private val curatedLexicon: AerisCuratedLexicon? = AerisCuratedLexicon.loadDefaultHindiLexicon(),
    private val contextProvider: NativeContextScoreProvider? = null,
    private val frequencyProvider: ((String) -> Int)? = null,
    private val phonologicalGenerator: RomanPhonologicalCandidateGenerator? = RomanPhonologicalCandidateGenerator()
) {

    fun rankCandidates(
        rawLatinInput: String,
        neuralCandidates: List<NeuralCandidate>,
        precedingWords: List<String>,
        language: TransliterationLanguage,
        aksharaFallback: String = "",
        phonologicalCandidates: List<PhonologicalCandidate>? = null
    ): List<TransliterationCandidate> {
        val cleanInput = rawLatinInput.lowercase().trim()
        val scoredMap = LinkedHashMap<String, ScoredEntry>()
        val lastPreceding = precedingWords.lastOrNull()?.trim() ?: ""

        // 1. Ingest Neural Candidates
        for (nc in neuralCandidates) {
            val text = Normalizer.normalize(nc.text.trim(), Normalizer.Form.NFC)
            if (text.isEmpty()) continue
            val entry = scoredMap.getOrPut(text) { ScoredEntry(text, source = "NEURAL_TRANSFORMER") }
            entry.neuralScore = nc.confidenceScore
        }

        // 2. Ingest Curated Lexicon (Tier 0 hot-word cache & exceptions)
        val lexiconEntries = curatedLexicon?.findEntries(cleanInput) ?: emptyList()
        for (le in lexiconEntries) {
            val text = le.nativeText
            val entry = scoredMap.getOrPut(text) { ScoredEntry(text, source = "AERIS_CURATED_LEXICON") }
            when (le.classification) {
                LexiconClassification.VERIFIED_UNAMBIGUOUS_OVERRIDE -> {
                    entry.lexiconScore = maxOf(250, le.baseScore)
                    entry.source = "CURATED_OVERRIDE"
                }
                LexiconClassification.VERIFIED_UNAMBIGUOUS_BONUS -> {
                    entry.lexiconScore = if (entry.neuralScore == 0) 100 + le.confidence else 50 + (le.confidence / 2)
                    entry.source = "CURATED_BONUS"
                }
                LexiconClassification.CONTEXTUAL_BONUS -> {
                    entry.lexiconScore = if (entry.neuralScore == 0) 60 + (le.confidence / 2) else 50
                }
                LexiconClassification.ALTERNATIVE_ONLY -> {
                    if (entry.neuralScore == 0) {
                        entry.lexiconScore = 20
                    }
                }
            }
        }

        // 3. Ingest Phonological Hypotheses (Multi-hypothesis candidate generation)
        val phCandidates = phonologicalCandidates ?: phonologicalGenerator?.generateCandidates(cleanInput) ?: emptyList()
        for (pc in phCandidates) {
            val text = Normalizer.normalize(pc.text.trim(), Normalizer.Form.NFC)
            if (text.isEmpty()) continue
            val entry = scoredMap.getOrPut(text) { ScoredEntry(text, source = "PHONOLOGICAL_HYPOTHESIS") }
            if (entry.neuralScore == 0) {
                entry.phonologicalScore = maxOf(entry.phonologicalScore, pc.phonologicalScore)
            } else {
                // Bounded agreement bonus for neural candidates supported by phonological evidence
                entry.phonologicalScore = maxOf(entry.phonologicalScore, minOf(15, pc.phonologicalScore / 5))
            }
            entry.evidenceFlags.addAll(pc.evidenceFlags)
        }

        // 4. Akshara Algorithmic Fallback Candidate (emergency safety net)
        // Reject fallback if it contains unmapped Latin characters (leakage prevention)
        if (aksharaFallback.isNotEmpty() && !aksharaFallback.any { it in 'a'..'z' || it in 'A'..'Z' }) {
            val text = Normalizer.normalize(aksharaFallback.trim(), Normalizer.Form.NFC)
            if (text.isNotEmpty() && !scoredMap.containsKey(text)) {
                scoredMap[text] = ScoredEntry(text, aksharaScore = 30, source = "AKSHARA_FALLBACK")
            }
        }

        // 5. Compute Context and Frequency Signals
        for ((text, entry) in scoredMap) {
            // Context Transition Score
            if (lastPreceding.isNotEmpty() && contextProvider != null) {
                val rawTransition = contextProvider.getTransitionScore(lastPreceding, text)
                entry.contextScore = (rawTransition * 100) / 255
            }

            // Frequency Score
            if (frequencyProvider != null) {
                val rawFreq = frequencyProvider.invoke(text)
                entry.frequencyScore = (rawFreq.coerceIn(0, 100) * 30) / 100
            }
        }

        // 6. Sort deterministically descending by composite score, tie-break by Unicode code points
        return scoredMap.values
            .map { entry ->
                TransliterationCandidate(
                    commitText = entry.text,
                    language = language,
                    script = "Deva",
                    transliterationScore = entry.totalScore.coerceIn(0, 255),
                    source = entry.source
                )
            }
            .sortedWith(
                compareByDescending<TransliterationCandidate> { it.transliterationScore }
                    .thenBy { it.commitText }
            )
    }

    private class ScoredEntry(
        val text: String,
        var neuralScore: Int = 0,
        var contextScore: Int = 0,
        var frequencyScore: Int = 0,
        var lexiconScore: Int = 0,
        var aksharaScore: Int = 0,
        var phonologicalScore: Int = 0,
        val evidenceFlags: MutableSet<PhonologicalEvidence> = mutableSetOf(),
        var source: String = "NEURAL"
    ) {
        val totalScore: Int
            get() = neuralScore + contextScore + frequencyScore + lexiconScore + aksharaScore + phonologicalScore
    }
}
