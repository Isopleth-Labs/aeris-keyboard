package com.aeris.engine.prediction

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionLanguage
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.PredictionResult
import com.aeris.engine.prediction.autocorrect.AutocorrectCandidate
import com.aeris.engine.prediction.indic.IndicUnicodeNormalizer
import com.aeris.engine.prediction.model.EnglishPredictionModel
import com.aeris.engine.prediction.model.HindiPredictionModel
import com.aeris.engine.prediction.model.LanguagePredictionModel
import com.aeris.engine.prediction.personal.InMemoryPersonalVocabularyStore
import com.aeris.engine.prediction.personal.PersonalVocabularyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Main prediction engine dispatcher for Aeris.
 *
 * Routes prediction requests to the active [LanguagePredictionModel] based on
 * authoritative language binding ([PredictionPolicy.predictionLanguage]) with
 * supporting script detection fallback.
 */
class DefaultPredictionEngine(
    private val englishModel: LanguagePredictionModel = EnglishPredictionModel(),
    private val hindiModel: LanguagePredictionModel = HindiPredictionModel(),
    private val personalVocabStore: PersonalVocabularyStore = InMemoryPersonalVocabularyStore()
) : PredictionEngine {

    private val models: Map<PredictionLanguage, LanguagePredictionModel> = mapOf(
        PredictionLanguage.ENGLISH to englishModel,
        PredictionLanguage.HINDI to hindiModel
    )

    private fun resolveModel(policy: PredictionPolicy, composingPrefix: String): LanguagePredictionModel {
        val targetLang = policy.predictionLanguage
        return models[targetLang] ?: englishModel
    }

    override suspend fun predict(request: PredictionRequest): PredictionResult = withContext(Dispatchers.Default) {
        // Privacy Guard: Return empty if predictions are disallowed
        if (!request.policy.predictionsAllowed) {
            return@withContext PredictionResult.empty(
                sessionGeneration = request.sessionGeneration,
                compositionRevision = request.compositionRevision,
                requestSequence = request.requestSequence
            )
        }

        val prefix = request.composingPrefix.trim()
        val model = resolveModel(request.policy, prefix)

        val candidates = if (prefix.isNotEmpty() || request.explicitCandidates.isNotEmpty()) {
            val personalCandidates = if (request.policy.learningAllowed && model.language == PredictionLanguage.ENGLISH) {
                personalVocabStore.findCandidates(prefix, limit = 2)
            } else emptyList()

            val modelCandidates = if (prefix.isNotEmpty()) {
                model.predictCompletionsWithTouch(prefix, request.precedingWords, request.policy, request.touchSequence, limit = 6)
            } else emptyList()

            val blended = mutableListOf<PredictionCandidate>()
            val seen = mutableSetOf<String>()

            // 0. Explicit transliteration candidates (highest priority on rail)
            for (tc in request.explicitCandidates) {
                val key = if (model.language == PredictionLanguage.HINDI) tc.displayText else tc.displayText.lowercase()
                if (seen.add(key)) {
                    blended.add(tc)
                }
            }

            // 1. High-priority corrections (score >= 300)
            modelCandidates.filter { it.score >= 300 }.forEach {
                if (seen.add(it.displayText.lowercase())) {
                    blended.add(it)
                }
            }

            // 2. Personal candidates (English only in 2B.1)
            for (p in personalCandidates) {
                if (seen.add(p.displayText.lowercase())) {
                    blended.add(p.copy(score = p.score + 20))
                }
            }

            // 3. Model completions
            for (c in modelCandidates) {
                val key = if (model.language == PredictionLanguage.HINDI) c.displayText else c.displayText.lowercase()
                if (seen.add(key)) {
                    blended.add(c)
                }
            }

            val ranked = blended.sortedWith(
                compareByDescending<PredictionCandidate> { it.kind == CandidateKind.TRANSLITERATION }
                    .thenByDescending { it.score }
                    .thenBy { it.displayText }
            )
            // In the locked Hindi rail the controller puts a literal spelling first,
            // then the actual preview. Keep both selectable even with many alternatives.
            // AUTO appends the literal choice and retains ordinary ranking.
            val explicit = request.explicitCandidates
            if (explicit.firstOrNull()?.source == "RAW_LATIN" &&
                explicit.getOrNull(1)?.kind == CandidateKind.TRANSLITERATION
            ) {
                val pinned = explicit.take(2)
                pinned + ranked.filterNot { it in pinned }
            } else ranked
        } else if (request.precedingWords.isNotEmpty()) {
            model.predictNextWords(request.precedingWords, request.policy, limit = 3)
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

    override fun evaluateWordCommit(token: String, policy: PredictionPolicy): AutocorrectCandidate? {
        val model = resolveModel(policy, token)
        return model.evaluateWordCommit(token, policy)
    }

    override fun learnWord(word: String, policy: PredictionPolicy) {
        if (policy.learningAllowed && policy.predictionLanguage == PredictionLanguage.ENGLISH) {
            personalVocabStore.learnWord(word, policy)
        }
    }

    override fun clearPersonalVocabulary() {
        personalVocabStore.clear()
    }

    override val personalVocabularySize: Int
        get() = personalVocabStore.size
}
