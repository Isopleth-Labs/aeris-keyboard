package com.aeris.engine.prediction.model

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionLanguage
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.touch.TouchObservation
import com.aeris.engine.prediction.autocorrect.AutocorrectCandidate
import com.aeris.engine.prediction.autocorrect.AutocorrectEngine
import com.aeris.engine.prediction.lexicon.EnglishLexiconData
import com.aeris.engine.prediction.lexicon.PackedBinaryLexicon
import com.aeris.engine.prediction.lm.SparseBigramModel
import com.aeris.engine.prediction.spatial.SpatialLatinCandidateGenerator

/**
 * Production-grade English Prediction Model for Aeris with F2.8 Spatial Typo Recovery.
 */
class EnglishPredictionModel(
    private val lexicon: PackedBinaryLexicon = EnglishLexiconData.createPackedLexicon(),
    private val bigramModel: SparseBigramModel = SparseBigramModel.createDefaultEnglishModel(),
    private val autocorrectEngine: AutocorrectEngine = AutocorrectEngine(lexicon),
    private val spatialCandidateGenerator: SpatialLatinCandidateGenerator = SpatialLatinCandidateGenerator(lexicon, bigramModel)
) : LanguagePredictionModel {

    override val language: PredictionLanguage = PredictionLanguage.ENGLISH

    override fun predictCompletions(
        prefix: String,
        precedingWords: List<String>,
        policy: PredictionPolicy,
        limit: Int
    ): List<PredictionCandidate> {
        return predictCompletionsWithTouch(
            prefix = prefix,
            precedingWords = precedingWords,
            policy = policy,
            touchSequence = emptyList(),
            limit = limit
        )
    }

    override fun predictCompletionsWithTouch(
        prefix: String,
        precedingWords: List<String>,
        policy: PredictionPolicy,
        touchSequence: List<TouchObservation>,
        limit: Int
    ): List<PredictionCandidate> {
        val candidateMap = mutableMapOf<String, PredictionCandidate>()
        val lastPrecedingWord = precedingWords.lastOrNull()?.trim()?.lowercase()

        // 1. High-confidence Autocorrect Candidate (if available and allowed)
        if (policy.correctionsAllowed) {
            val correction = autocorrectEngine.generateCorrectionCandidate(prefix, policy)
            if (correction != null) {
                val formattedCorrection = formatCasing(correction.commitText, prefix)
                candidateMap[formattedCorrection.lowercase()] = correction.copy(
                    displayText = formattedCorrection,
                    commitText = formattedCorrection,
                    score = 300,
                    languageTag = languageTag
                )
            }
        }

        // 2. F2.8 Sequence-Level Spatial Typo Recovery Candidates
        if (policy.predictionsAllowed && touchSequence.isNotEmpty()) {
            val spatialCandidates = spatialCandidateGenerator.generateCandidates(
                prefix = prefix,
                touchSequence = touchSequence,
                precedingWords = precedingWords,
                policy = policy,
                limit = 3
            )
            for (sc in spatialCandidates) {
                val key = sc.displayText.lowercase()
                if (!candidateMap.containsKey(key)) {
                    candidateMap[key] = sc
                }
            }
        }

        // 3. Packed Binary Lexicon literal query
        val lexiconEntries = lexicon.findTopCompletions(prefix, limit = limit)
        for (entry in lexiconEntries) {
            val formattedWord = formatCasing(entry.word, prefix)
            val key = formattedWord.lowercase()
            if (candidateMap.containsKey(key)) continue

            // Compute deterministic blended score
            var score = entry.frequency

            // Exact match boost (e.g. typing "he" -> "he" is valid word)
            if (entry.word.equals(prefix, ignoreCase = true)) {
                score += 30
            }

            // Bigram context boost if this word frequently follows the preceding word
            if (!lastPrecedingWord.isNullOrBlank()) {
                val bigramCandidates = bigramModel.predictNextWords(lastPrecedingWord, limit = 5)
                val bigramMatch = bigramCandidates.firstOrNull { it.commitText.equals(entry.word, ignoreCase = true) }
                if (bigramMatch != null) {
                    score += 40
                }
            }

            candidateMap[key] = PredictionCandidate(
                displayText = formattedWord,
                commitText = formattedWord,
                kind = CandidateKind.COMPLETION,
                source = "lexicon",
                score = score,
                languageTag = policy.languageTag
            )
        }

        // Sort by deterministic score descending, with deterministic alphabetic tie-break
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
        val candidates = bigramModel.predictNextWords(lastWord, limit = limit)
        return candidates.map { it.copy(languageTag = policy.languageTag) }
    }

    override fun evaluateWordCommit(
        token: String,
        policy: PredictionPolicy
    ): AutocorrectCandidate? {
        return autocorrectEngine.evaluateWordCommit(token, policy)
    }

    override fun isKnownWord(word: String): Boolean {
        return lexicon.containsWord(word)
    }

    override fun getWordFrequency(word: String): Int {
        return lexicon.getWordFrequency(word)
    }

    private fun formatCasing(candidate: String, rawPrefix: String): String {
        if (rawPrefix.isEmpty()) return candidate
        val isAllUpper = rawPrefix.all { it.isUpperCase() } && rawPrefix.length > 1
        val isTitleCase = rawPrefix.first().isUpperCase()

        return when {
            isAllUpper -> candidate.uppercase()
            isTitleCase -> candidate.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            else -> candidate
        }
    }
}
