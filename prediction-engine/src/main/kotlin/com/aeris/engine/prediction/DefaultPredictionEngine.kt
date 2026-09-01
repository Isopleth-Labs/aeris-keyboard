package com.aeris.engine.prediction

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.PredictionResult
import com.aeris.engine.prediction.lexicon.EnglishLexiconData
import com.aeris.engine.prediction.lexicon.PackedBinaryLexicon
import com.aeris.engine.prediction.lm.SparseBigramModel
import com.aeris.engine.prediction.personal.InMemoryPersonalVocabularyStore
import com.aeris.engine.prediction.personal.PersonalVocabularyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DefaultPredictionEngine(
    private val englishLexicon: PackedBinaryLexicon = EnglishLexiconData.createPackedLexicon(),
    private val bigramModel: SparseBigramModel = SparseBigramModel.createDefaultEnglishModel(),
    private val personalVocabStore: PersonalVocabularyStore = InMemoryPersonalVocabularyStore()
) : PredictionEngine {

    override suspend fun predict(request: PredictionRequest): PredictionResult = withContext(Dispatchers.Default) {
        // Privacy Guard: Never generate predictions in sensitive/password contexts
        if (request.isSensitiveContext) {
            return@withContext PredictionResult.empty(
                sessionGeneration = request.sessionGeneration,
                compositionRevision = request.compositionRevision,
                requestSequence = request.requestSequence
            )
        }

        val prefix = request.composingPrefix.trim()

        val candidates = if (prefix.isNotEmpty()) {
            generatePrefixCompletions(prefix)
        } else if (request.precedingWords.isNotEmpty()) {
            generateNextWordPredictions(request.precedingWords)
        } else {
            emptyList()
        }

        PredictionResult(
            sessionGeneration = request.sessionGeneration,
            compositionRevision = request.compositionRevision,
            requestSequence = request.requestSequence,
            candidates = candidates.take(3)
        )
    }

    private fun generatePrefixCompletions(prefix: String): List<PredictionCandidate> {
        val result = mutableListOf<PredictionCandidate>()

        // 1. Check personal vocabulary
        val personalCandidates = personalVocabStore.findCandidates(prefix, limit = 2)
        result.addAll(personalCandidates)

        // 2. Query packed binary lexicon
        val lexiconEntries = englishLexicon.findTopCompletions(prefix, limit = 4)
        for (entry in lexiconEntries) {
            if (result.any { it.commitText.equals(entry.word, ignoreCase = true) }) continue

            val formattedWord = formatCasing(entry.word, prefix)
            result.add(
                PredictionCandidate(
                    displayText = formattedWord,
                    commitText = formattedWord,
                    kind = CandidateKind.COMPLETION,
                    source = "lexicon",
                    score = entry.frequency,
                    languageTag = "en",
                    replacementSpanLength = prefix.length
                )
            )
        }

        // Sort by deterministic score descending
        return result.sortedByDescending { it.score }
    }

    private fun generateNextWordPredictions(precedingWords: List<String>): List<PredictionCandidate> {
        if (precedingWords.isEmpty()) return emptyList()

        // Check bigram transitions from last word
        val lastWord = precedingWords.last()
        // If 2+ words, try combined bigram context first
        if (precedingWords.size >= 2) {
            val twoWordContext = "${precedingWords[precedingWords.size - 2]} $lastWord"
            val twoWordMatches = bigramModel.predictNextWords(twoWordContext, limit = 3)
            if (twoWordMatches.isNotEmpty()) {
                return twoWordMatches
            }
        }

        return bigramModel.predictNextWords(lastWord, limit = 3)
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

    fun learnWord(word: String, isSensitiveContext: Boolean) {
        personalVocabStore.learnWord(word, isSensitiveContext)
    }
}
