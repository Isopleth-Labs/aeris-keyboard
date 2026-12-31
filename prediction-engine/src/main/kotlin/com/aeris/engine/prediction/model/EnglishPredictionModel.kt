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
        if (!policy.predictionsAllowed || prefix.isBlank() || limit <= 0) return emptyList()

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

        // Retrieve contextual words independently. A six-word unigram shortlist
        // can otherwise exclude "morning" before "good m" is even scored.
        val context = bigramModel.continuations(precedingWords, prefix, limit)
        val entries = lexicon.findTopCompletions(prefix, limit)
        fun complete(word: String, frequency: Int, rank: Int) {
            val key = word.lowercase()
            if (key in candidateMap) return
            val text = formatCasing(word, prefix)
            val exact = word.equals(prefix, ignoreCase = true)
            val lexical = frequency + if (exact) 30 else 0
            // The contextual band beats generic completions, below known corrections.
            val score = if (rank < 0) lexical else maxOf(lexical, 278 - rank.coerceAtMost(15))
            candidateMap[key] = PredictionCandidate(
                text, text, CandidateKind.COMPLETION,
                if (rank < 0) "lexicon" else "context_prefix", score, policy.languageTag
            )
        }
        for ((rank, c) in context.withIndex()) {
            complete(c.commitText, lexicon.getWordFrequency(c.commitText), rank)
        }
        for (entry in entries) complete(entry.word, entry.frequency, -1)

        if (entries.isEmpty() && candidateMap.isEmpty() && policy.correctionsAllowed) {
            for (match in lexicon.recoverSingleEdit(prefix)) {
                val text = formatCasing(match.word, prefix)
                candidateMap[match.word] = PredictionCandidate(
                    text, text, CandidateKind.CORRECTION, "typing_edit",
                    match.frequency.coerceAtLeast(1), policy.languageTag
                )
            }
        }

        // Sort by deterministic score descending, with deterministic alphabetic tie-break
        return candidateMap.values.sortedWith(
            compareByDescending<PredictionCandidate> { it.score }
                .thenBy { it.displayText }
        ).take(limit)
    }

    override fun predictNextWords(
        precedingWords: List<String>,
        policy: PredictionPolicy,
        limit: Int
    ): List<PredictionCandidate> {
        if (precedingWords.isEmpty()) return emptyList()
        if (!policy.predictionsAllowed) return emptyList()
        val candidates = bigramModel.continuations(precedingWords, limit = limit)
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
