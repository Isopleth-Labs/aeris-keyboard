package com.aeris.engine.prediction.model

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionLanguage
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.engine.prediction.autocorrect.AutocorrectCandidate
import com.aeris.engine.prediction.indic.IndicUnicodeNormalizer
import com.aeris.engine.prediction.lexicon.PackedBinaryLexicon
import com.aeris.engine.prediction.lexicon.hindi.HindiLexiconData
import com.aeris.engine.prediction.lm.HindiBigramData
import com.aeris.engine.prediction.lm.SparseBigramModel

/**
 * Production-grade Hindi Script Prediction Model for Aeris (Phase 2B.1 Devanagari Core).
 *
 * Implements:
 * - Indic Unicode NFC & zero-width normalization for prefix querying.
 * - Packed Radix Trie Binary Lexicon (AERL v2 UTF-16 Code-Unit) completions.
 * - Production Sparse Hindi Bigram Model (AERB v1).
 * - Fallback to deterministic unigram frequency if bigram context is novel.
 * - Explicitly disables aggressive autocorrect for Hindi in Phase 2B.1 (`evaluateWordCommit` returns null).
 */
class HindiPredictionModel(
    private val lexicon: PackedBinaryLexicon = HindiLexiconData.getPackedLexicon(),
    private val bigramModel: SparseBigramModel = HindiBigramData.getBigramModel()
) : LanguagePredictionModel {

    override val language: PredictionLanguage = PredictionLanguage.HINDI

    override fun predictCompletions(
        prefix: String,
        precedingWords: List<String>,
        policy: PredictionPolicy,
        limit: Int
    ): List<PredictionCandidate> {
        if (prefix.isBlank()) return emptyList()
        val normalizedPrefix = IndicUnicodeNormalizer.normalizeForLookup(prefix)
        if (normalizedPrefix.isEmpty()) return emptyList()

        val candidateMap = mutableMapOf<String, PredictionCandidate>()
        val lastPrecedingWord = precedingWords.lastOrNull()?.trim()?.let {
            IndicUnicodeNormalizer.normalizeForLookup(it)
        }

        // 1. Query Packed Binary Lexicon
        val lexiconEntries = lexicon.findTopCompletions(normalizedPrefix, limit = limit)
        for (entry in lexiconEntries) {
            val word = IndicUnicodeNormalizer.normalizeForCommit(entry.word).value
            val key = entry.word
            if (candidateMap.containsKey(key)) continue

            var score = entry.frequency

            // Exact match boost
            if (entry.word == normalizedPrefix) {
                score += 30
            }

            // Bigram context boost if this word frequently follows the preceding word
            if (!lastPrecedingWord.isNullOrBlank()) {
                val bigramCandidates = bigramModel.predictNextWords(lastPrecedingWord, limit = 5)
                val bigramMatch = bigramCandidates.firstOrNull { it.commitText == entry.word }
                if (bigramMatch != null) {
                    score += 40
                }
            }

            candidateMap[key] = PredictionCandidate(
                displayText = word,
                commitText = word,
                kind = CandidateKind.COMPLETION,
                source = "hindi_lexicon",
                score = score,
                languageTag = policy.languageTag
            )
        }

        // Sort descending by score, deterministic tie-break by Unicode display text
        return candidateMap.values.sortedWith(
            compareByDescending<PredictionCandidate> { it.score }
                .thenBy { it.displayText }
        )
    }

    override fun predictNextWords(
        precedingWords: List<String>,
        policy: PredictionPolicy,
        limit: Int
    ): List<PredictionCandidate> {
        if (precedingWords.isEmpty()) return emptyList()
        val lastWord = precedingWords.last().trim()
        val bigramCandidates = bigramModel.predictNextWords(lastWord, limit = limit)

        if (bigramCandidates.size >= limit) {
            return bigramCandidates.map { it.copy(languageTag = policy.languageTag) }
        }

        // Fallback: Deterministic top unigram frequency words if bigram transitions are sparse
        val results = mutableListOf<PredictionCandidate>()
        val seen = mutableSetOf<String>()

        for (c in bigramCandidates) {
            if (seen.add(c.commitText)) {
                results.add(c.copy(languageTag = policy.languageTag))
            }
        }

        val unigramFallback = DEFAULT_UNIGRAM_FALLBACK
        for ((word, freq) in unigramFallback) {
            if (results.size >= limit) break
            if (seen.add(word)) {
                results.add(
                    PredictionCandidate(
                        displayText = word,
                        commitText = word,
                        kind = CandidateKind.NEXT_WORD,
                        source = "unigram_backoff",
                        score = freq,
                        languageTag = policy.languageTag
                    )
                )
            }
        }

        return results
    }

    override fun evaluateWordCommit(
        token: String,
        policy: PredictionPolicy
    ): AutocorrectCandidate? {
        // In Phase 2B.1, Hindi autocorrect is strictly OFF
        return null
    }

    override fun isKnownWord(word: String): Boolean {
        if (word.isBlank()) return false
        val normalized = IndicUnicodeNormalizer.normalizeForLookup(word)
        return lexicon.containsWord(normalized)
    }

    override fun getWordFrequency(word: String): Int {
        if (word.isBlank()) return 0
        val normalized = IndicUnicodeNormalizer.normalizeForLookup(word)
        return lexicon.getWordFrequency(normalized)
    }

    companion object {
        private val DEFAULT_UNIGRAM_FALLBACK = listOf(
            "की" to 255,
            "है" to 254,
            "का" to 252,
            "और" to 250,
            "में" to 248,
            "भी" to 245
        )
    }
}
