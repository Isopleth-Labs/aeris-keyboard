package com.aeris.ime.session

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.engine.input.CompositionSession
import com.aeris.engine.input.transliteration.HindiTransliterationModel
import com.aeris.engine.prediction.DefaultPredictionEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HinglishPredictionTest {
    private val english = DefaultPredictionEngine()
    private val hindi = HindiTransliterationModel(useCuratedFallback = true)
    private val engine = HindiRailPredictionEngine(english, hindi)

    private fun req(prefix: String, history: String = "") = PredictionRequest(
        4, 7, 9, prefix, history.split(' ').filter(String::isNotBlank),
        PredictionPolicy(languageTag = "en-US")
    )

    private suspend fun words(prefix: String, history: String = ""): List<String> {
        val output = engine.predict(req(prefix, history))
        val result = output.candidates.map { it.commitText }
        assertEquals(9L, output.requestSequence)
        assertTrue(result.size <= 3)
        assertEquals(result.size, result.distinctBy { it.lowercase() }.size)
        assertTrue(result.all { word -> word.none { it in '\u0900'..'\u097f' } })
        if (prefix.isEmpty()) assertTrue(output.candidates.all { it.kind == CandidateKind.NEXT_WORD })
        return result
    }

    @Test fun shortJoinedAndSpacedVersionsShareTheSameContext() = runBlocking {
        assertTrue("mujhe" in words("muj"))
        assertTrue("Mujhe" in words("Muje"))
        assertTrue("lagta" in words("", "muje"))
        assertTrue("lagta" in words("la", "muje"))
        assertTrue("lag raha" in words("lag", "muje"))
        for (input in listOf("lagra", "lagrha", "lagraha", "lgra")) {
            assertEquals("lag raha", words(input, "muje").first())
            assertTrue(input in words(input, "muje"))
            assertNull(engine.evaluateWordCommit(input, PredictionPolicy.Default))
            assertEquals("hai", words("", "muje $input").first())
            assertTrue("hai" in words("h", "muje $input"))
        }
        assertEquals("hai", words("", "mujhe lag raha").first())
        assertTrue("nahi" in words("nhi"))
        assertTrue("kaise" in words("kse"))
        assertTrue("kar raha" in words("karra", "main"))
        assertTrue("kar raha" in words("krra", "main"))
        assertTrue("ja raha" in words("jarha"))
        assertTrue("bol raha" in words("bolra"))
        assertTrue("ho gaya" in words("hogya"))
        assertTrue("kaise" in words("", "aap"))
        assertTrue("hain" in words("", "aap kaise"))
        assertTrue("nahi" in words("", "koi baat"))
    }

    @Test fun switchLanguagesAndRecoverOneEditWithoutAutocorrect() = runBlocking {
        assertTrue("kar" in words("", "check"))
        assertTrue("karo" in words("ka", "check"))
        for (typo in listOf("muhje", "mujhhe")) {
            val suggestions = words(typo, "aap")
            assertTrue(typo, "mujhe" in suggestions)
            assertTrue(typo, typo in suggestions)
            val q = req(typo, "aap").copy(policy = PredictionPolicy.Default.copy(correctionsAllowed = false))
            assertFalse(engine.predict(q).candidates.any { it.commitText == "mujhe" })
        }
    }

    @Test fun acceptingAPhraseKeepsTwoContextWords() = runBlocking {
        val session = CompositionSession()
        session.startNewSession(PredictionPolicy.Default)
        session.onCharacterTyped("muje")
        session.onWordSeparator(" ")
        val query = session.onCharacterTyped("lagra")
        val candidate = engine.predict(query).candidates.first { it.commitText == "lag raha" }
        val plan = session.createCandidateAcceptancePlan(candidate)
        assertEquals(5, plan.charsToDeleteBeforeCursor)
        assertEquals("lag raha ", plan.textToCommit)
        assertEquals(listOf("muje", "lag", "raha"), plan.postAcceptanceRequest.precedingWords)
        assertEquals("hai", engine.predict(plan.postAcceptanceRequest).candidates.first().commitText)
        session.onExternalCursorOrSelectionChange()
        assertTrue(engine.predict(session.getCurrentPredictionRequest()).candidates.isEmpty())
    }

    @Test fun noIntrusionIntoEnglishAndSensitiveInputs() = runBlocking {
        val off = HindiRailPredictionEngine(english, hindi) { false }
        for (q in listOf(req("", "hello"), req("", "please check"), req("", "how are"), req("m", "good"), req("road", "main"),
            req("is", "this"), req("teh"), req("NASA"), req("MujHe"), req("lagra8"),
            req("u@domain", "mujhe"), req("lagra", "muje").copy(policy = PredictionPolicy.Suppressed))) {
            assertEquals(q.composingPrefix, english.predict(q), engine.predict(q))
        }
        val example = req("lagra", "muje")
        assertEquals(english.predict(example), off.predict(example))
        assertEquals(0, engine.personalVocabularySize)
        assertTrue(engine.predict(example.copy(policy = PredictionPolicy.Suppressed)).candidates.isEmpty())
        for (tag in listOf("hi-IN", "mr-IN", "pa-IN", "gu-IN")) {
            val other = example.copy(policy = PredictionPolicy(languageTag = tag))
            assertEquals(english.predict(other), engine.predict(other))
        }
    }
}
