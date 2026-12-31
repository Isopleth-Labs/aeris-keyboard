package com.aeris.ime.session

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.core.model.transliteration.TransliterationRequest
import com.aeris.engine.input.CompositionSession
import com.aeris.engine.input.transliteration.HindiTransliterationModel
import com.aeris.engine.input.transliteration.MultilingualTransliterationEngine
import com.aeris.engine.input.transliteration.TransliterationModel
import com.aeris.engine.prediction.DefaultPredictionEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HindiRailPredictionTest {
    private val hindi = HindiTransliterationModel(useCuratedFallback = true)
    private val engine = HindiRailPredictionEngine(DefaultPredictionEngine(), hindi)
    private val policy = PredictionPolicy(true, false, false, "hi-IN")

    private fun request(input: String, shown: String, words: List<String> = emptyList()): PredictionRequest {
        val native = PredictionCandidate(shown, shown, CandidateKind.TRANSLITERATION, "test", 42, "hi-IN", "Deva")
        val raw = PredictionCandidate(input, input, CandidateKind.COMPLETION, "RAW_LATIN", 1, "en", "Latn")
        return PredictionRequest(7, 1, 9, shown, words, policy, listOf(native, raw))
    }

    @Test fun curatedBootstrapIsExplicitAndPreservesPackedChoices() {
        for ((roman, expected) in mapOf("muje" to "मुझे", "nhi" to "नहीं", "bohot" to "बहुत")) {
            val choice = hindi.transliterate(roman).first()
            assertEquals(roman, expected, choice.commitText)
            assertEquals("AERIS_CURATED_LEXICON", choice.source)
        }
        val baseline = HindiTransliterationModel()
        for (word in listOf("bharat", "main", "kaise", "kal", "ki", "MUJE", "muJe")) {
            assertEquals(word, baseline.transliterate(word), hindi.transliterate(word))
        }
    }

    @Test fun contextCompletionChatAndTyposCannotReplaceThePreview() = runBlocking {
        for ((input, target) in mapOf(
            "kais" to "कैसे", "kse" to "कैसे", "bht" to "बहुत", "kyaaa" to "क्या",
            "mujhhe" to "मुझे", "mujhe" to "मुझे", "mujheee" to "मुझे",
            "muhje" to "मुझे", "mujhxe" to "मुझे", "mujh" to "मुझे"
        )) {
            val req = request(input, "क", listOf("आप"))
            val result = engine.predict(req)
            assertEquals(input, listOf(input, "क", target), result.candidates.map { it.commitText })
            assertSame(req.explicitCandidates[0], result.candidates[1])
            assertEquals(9L, result.requestSequence)
        }
        val suppressed = request("main", "मैं").copy(policy = PredictionPolicy.Suppressed)
        assertTrue(engine.predict(suppressed).candidates.isEmpty())
        assertEquals(0, engine.personalVocabularySize)
    }

    @Test fun rawAndActualPreviewSurviveThreeHigherScoringAlternatives() = runBlocking {
        val req = request("Bharat", "भारत")
        val extra = listOf("भरत", "भारती", "भरा").map {
            PredictionCandidate(it, it, CandidateKind.TRANSLITERATION, "NEURAL_HYBRID", 950, "hi-IN", "Deva")
        }
        val result = engine.predict(req.copy(explicitCandidates = extra + req.explicitCandidates))
        assertEquals(listOf("Bharat", "भारत", "भरत"), result.candidates.map { it.commitText })
        assertSame(extra.first(), result.candidates.last())
    }

    @Test fun noReevaluationOrFallbackAfterAdoptingTheTouchAwareResult() {
        var calls = 0
        val model = object : TransliterationModel {
            override val language = TransliterationLanguage.HINDI
            override fun transliterate(rawLatinInput: String): List<TransliterationCandidate> {
                calls++
                return listOf(TransliterationCandidate("क", language, "Deva", calls, "test"))
            }
            override fun transliteratePrefix(rawLatinPrefix: String): String = error("Redundant fallback")
        }
        val input = MultilingualTransliterationEngine(listOf(model))
        for ((i, ch) in "ka".withIndex()) {
            val request = TransliterationRequest(1, i.toLong(), i.toLong(), model.language, input.rawLatinInput + ch)
            val result = input.evaluateRequest(request)
            assertTrue(input.adoptCharacter(ch, result))
            assertSame(result.candidateAlternatives, input.candidateAlternatives)
            assertFalse(input.adoptCharacter(ch, result))
        }
        assertEquals(2, calls)
        assertEquals("ka", input.rawLatinInput)
        assertEquals("क", input.resolvedScriptText)
        assertEquals("k", input.onBackspace().rawLatinInput)
    }

    @Test fun aMissingInitialLetterIsRecoveredFromTheDictionaryIndex() {
        val index = checkNotNull(hindi.romanSuggestions)
        val recovered = checkNotNull(index.alternative("ujhe", "उझे", emptyList()))
        assertEquals("roman_missing", recovered.source)
        assertEquals("मुझे", recovered.text)
        assertNull(index.alternative("m1je", "क", emptyList()))
        assertNull(index.alternative("x".repeat(1000), "क", emptyList()))
    }

    @Test fun packedKeysKeepCaseFoldingAndUnicodeFallback() {
        val lookup = com.aeris.engine.input.transliteration.PackedTransliterationLexicon.fromInputStream(
            checkNotNull(javaClass.getResourceAsStream("/com/aeris/engine/input/transliteration/hi_translit.aerx"))
        )
        assertEquals("भारत", lookup.findCandidates("Bharat").first().commitText)
        assertEquals(lookup.findCandidates("kaise"), lookup.findCandidates(" KAISE "))
        assertTrue(lookup.findCandidates("kāise").isEmpty())
        assertTrue(lookup.findCandidates("kaiseX").isEmpty())
        assertTrue(lookup.findCandidates("नमस्ते").isEmpty())
    }

    @Test fun cursorMoveInvalidatesHistory() {
        val s = CompositionSession()
        s.startNewSession(policy)
        s.onCharacterTyped("आप")
        assertEquals(listOf("आप"), s.onWordSeparator(" ").postRequest.precedingWords)
        s.onExternalCursorOrSelectionChange()
        assertTrue(s.onCharacterTyped("क").precedingWords.isEmpty())
    }
}
