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
import com.aeris.engine.prediction.model.HindiPredictionModel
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
    private val hindi: HindiTransliterationModel,
    private val romanEnabled: () -> Boolean = { true }
) : PredictionEngine by delegate {
    private companion object {
        val STRONG_MATCHES = setOf("roman_exact", "roman_repeat", "roman_chat", "roman_variant")
    }

    private val native by lazy { HindiPredictionModel() }
    private val hinglish by lazy { HinglishPredictor(hindi) }

    /** Optional work on a worker. Never build a spelling index on the input thread. */
    suspend fun prepareRoman() = withContext(Dispatchers.Default) {
        if (romanEnabled()) hinglish.spellingCount
        Unit
    }

    override suspend fun predict(request: PredictionRequest): PredictionResult {
        if (!request.policy.predictionsAllowed) return PredictionResult.empty(
            request.sessionGeneration, request.compositionRevision, request.requestSequence
        )
        val explicit = request.explicitCandidates
        if (explicit.isEmpty()) {
            val tag = request.policy.languageTag.lowercase().replace('_', '-')
            val latin = tag == "en" || tag.startsWith("en-") || tag == "hi-latn" || tag.startsWith("hi-latn-")
            if (!latin || !romanEnabled()) return delegate.predict(request)
            return withContext(Dispatchers.Default) {
                val english = delegate.predict(request)
                if (romanEnabled()) hinglish.blend(request, english) else english
            }
        }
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
            fun valid(text: String): Boolean = text != shown && text != roman.commitText &&
                text.isNotBlank() && IndicUnicodeNormalizer.isCleanDevanagariWord(text) &&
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
            // Only the algorithmic fallback may need a native spelling repair.
            // Exact, packed, neural and explicit chat choices retain precedence.
            val nativeWord = if (preview.source == "PLATFORM_ADAPTATION" &&
                explicitAlternative == null && (recovered == null || recovered.source !in STRONG_MATCHES)) {
                HindiPreviewAlternatives.find(roman.commitText, shown, context)
            } else null
            val phrase = if (preview.source == "PLATFORM_ADAPTATION" && explicitAlternative == null &&
                recovered?.source != "roman_exact") hinglish.nativePhrase(roman.commitText) else null
            val alternative = when {
                phrase != null && valid(phrase) -> PredictionCandidate(
                    phrase, phrase, CandidateKind.TRANSLITERATION, "roman_phrase",
                    0, preview.languageTag, "Deva"
                )
                recovered?.source == "roman_exact" -> recovered
                explicitAlternative != null && explicitAlternative.source != "PLATFORM_ADAPTATION" -> explicitAlternative
                nativeWord != null && valid(nativeWord) -> PredictionCandidate(
                    nativeWord, nativeWord, CandidateKind.TRANSLITERATION, "native_analogy",
                    0, preview.languageTag, "Deva"
                )
                recovered != null -> recovered
                explicitAlternative != null -> explicitAlternative
                else -> native.predictCompletions(shown, request.precedingWords,
                    request.policy.copy(languageTag = preview.languageTag,
                        predictionLanguage = native.language, correctionsAllowed = false, learningAllowed = false),
                    limit = 3).firstOrNull { valid(it.commitText) }
            }
            PredictionResult(request.sessionGeneration, request.compositionRevision, request.requestSequence,
                listOfNotNull(roman, preview, alternative))
        }
    }
}
