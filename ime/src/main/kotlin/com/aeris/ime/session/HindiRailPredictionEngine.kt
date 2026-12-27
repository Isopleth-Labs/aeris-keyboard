package com.aeris.ime.session

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.PredictionResult
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.engine.input.transliteration.HindiTransliterationModel
import com.aeris.engine.prediction.PredictionEngine
import com.aeris.engine.prediction.indic.IndicUnicodeNormalizer
import com.aeris.engine.prediction.lm.HindiBigramData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * IME bridge between the input and prediction modules. A Roman spelling, the
 * live Hindi preview and a useful alternative have different roles. Their
 * model-specific scores are not interchangeable. Never feed this display
 * ordering back into automatic commit, learning or the neural decoder.
 */
internal class HindiRailPredictionEngine(
    private val delegate: PredictionEngine,
    private val hindi: HindiTransliterationModel
) : PredictionEngine by delegate {
    override suspend fun predict(request: PredictionRequest): PredictionResult {
        if (!request.policy.predictionsAllowed) return PredictionResult.empty(
            request.sessionGeneration, request.compositionRevision, request.requestSequence
        )
        val explicit = request.explicitCandidates
        val roman = explicit.firstOrNull { it.source == "RAW_LATIN" }
            ?: return delegate.predict(request)
        val preview = explicit.firstOrNull {
            it.kind == CandidateKind.TRANSLITERATION &&
                it.languageTag == TransliterationLanguage.HINDI.languageTag &&
                it.commitText == request.composingPrefix
        } ?: return delegate.predict(request)
        if (roman.commitText == preview.commitText) return delegate.predict(request)

        return withContext(Dispatchers.Default) {
            val context = HindiBigramData.getBigramModel()
                .continuations(request.precedingWords, limit = 5).map { it.commitText }
            val shown = IndicUnicodeNormalizer.normalizeForCommitString(preview.commitText)
            fun valid(text: String): Boolean = text.isNotBlank() &&
                text != roman.commitText && IndicUnicodeNormalizer.isCleanDevanagariWord(text) &&
                IndicUnicodeNormalizer.normalizeForCommitString(text) != shown

            val explicitAlternative = explicit.firstOrNull {
                it.kind == CandidateKind.TRANSLITERATION && it.languageTag == preview.languageTag &&
                    it !== preview && valid(it.commitText)
            }
            val match = hindi.romanSuggestions?.alternative(roman.commitText, shown, context)
            val recovered = match?.takeIf { valid(it.text) }?.let {
                PredictionCandidate(it.text, it.text, CandidateKind.TRANSLITERATION,
                    it.source, it.score, preview.languageTag, "Deva")
            }
            val alternative = when {
                recovered?.source == "roman_exact" -> recovered
                explicitAlternative != null && explicitAlternative.source != "PLATFORM_ADAPTATION" -> explicitAlternative
                recovered != null -> recovered
                explicitAlternative != null -> explicitAlternative
                else -> delegate.predict(request.copy(explicitCandidates = emptyList()))
                    .candidates.firstOrNull { valid(it.commitText) }
            }
            PredictionResult(request.sessionGeneration, request.compositionRevision, request.requestSequence,
                listOfNotNull(roman, preview, alternative))
        }
    }
}
