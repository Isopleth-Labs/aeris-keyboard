package com.aeris.ime.session

import com.aeris.core.model.geometry.AerisPoint
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.touch.TouchObservation
import com.aeris.core.model.touch.KeySpatialLikelihood
import com.aeris.core.model.touch.TouchEvidence
import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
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
        assertTrue("mujhe" in words("mu"))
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
        val joined = words("krra", "main")
        assertTrue("kar raha" in joined)
        assertTrue("ja raha" in words("jarha"))
        assertTrue("bol raha" in words("bolra"))
        assertTrue("ho gaya" in words("hogya"))
        assertTrue("kaise" in words("", "aap"))
        assertTrue("hain" in words("", "aap kaise"))
        assertTrue("nahi" in words("", "koi baat"))
    }

    @Test fun useTheSubjectAndNegationAcrossWordBoundaries() = runBlocking {
        assertTrue("lag raha" in words("la", "muje"))
        assertTrue("lagta" in words("", "muje nhi"))
        assertTrue("lagta" in words("lgta", "muje nhi"))
        assertTrue("hai" in words("", "muje nhi lgta"))
        assertTrue("kar rahe" in words("kar", "aap kya"))
        assertTrue("kar raha" in words("kar", "main kya"))
        assertTrue("rahe" in words("", "aap kya kar"))
        assertTrue("hain" in words("", "aap kya kar rhe"))
        assertTrue("hun" in words("", "main kya kar rha"))
    }

    @Test fun separatedDativeDoesNotControlAgreement() = runBlocking {
        assertEquals("hai", words("", "aapko lagta").first())
        assertEquals("hai", words("", "aap ko lagta").first())
        assertEquals("hai", words("", "aap se nahi hota").first())
        assertEquals("hai", words("", "hum se nahi hota").first())
        assertEquals("hai", words("", "aap se ho raha").first())
        assertTrue("hain" in words("", "aap kya kar rhe"))
        assertTrue("kar rahe" in words("kar", "aap kya"))
    }

    @Test fun joinedAndSeparatedDativesOfferMatchingContinuations() = runBlocking {
        for (context in listOf("aapko", "aap ko")) {
            assertTrue(context, "lagta" in words("", context))
        }
        for (context in listOf("aapko nahi", "aap ko nahi")) {
            assertTrue(context, "lagta" in words("", context))
        }
    }

    @Test fun pluralHabitualEndingOffersPluralCopula() = runBlocking {
        assertTrue("hain" in words("", "sab karte"))
    }

    @Test fun learnedMatchKeepsASlotEvenWhenDelegateRanksItThird() = runBlocking {
        val request = req("tha", "aap")
        val personal = PredictionCandidate("Thayer", "Thayer", CandidateKind.PERSONAL,
            "personal_vocab", 244, "en")
        val base = english.predict(request).copy(candidates = listOf(
            PredictionCandidate("that", "that", CandidateKind.COMPLETION, "lexicon", 250, "en"),
            PredictionCandidate("thank", "thank", CandidateKind.COMPLETION, "lexicon", 245, "en"),
            personal
        ))
        val visible = HinglishPredictor(hindi).blend(request, base).candidates
        assertTrue(visible.any { it == personal })
        assertTrue(visible.size <= 3)
        assertEquals(visible.size, visible.distinctBy { it.commitText.lowercase() }.size)
    }

    @Test fun learnedMatchDoesNotEvictTheExpansionOrLiteralSpelling() = runBlocking {
        val request = req("lagra", "muje")
        val personal = PredictionCandidate("Lagraville", "Lagraville", CandidateKind.PERSONAL,
            "personal_vocab", 244, "en")
        val base = english.predict(request).copy(candidates = listOf(
            PredictionCandidate("lagrange", "lagrange", CandidateKind.COMPLETION, "context_prefix", 278, "en"),
            personal
        ))
        val visible = HinglishPredictor(hindi).blend(request, base).candidates
        assertEquals(setOf("Lagraville", "lag raha", "lagra"), visible.map { it.commitText }.toSet())
        assertEquals(3, visible.size)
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

    private fun edgeTap(raw: String, index: Int, neighbor: Char): List<TouchObservation> {
        fun key(c: Char, x: Float = 0f) = CompiledKey(
            id = KeyId("tap_$c"), type = KeyType.CHARACTER,
            primaryLabel = c.toString(), commitText = c.toString(),
            visualBounds = AerisRect(x, 0f, x + 40f, 40f), touchBounds = AerisRect(x, 0f, x + 40f, 40f)
        )
        return raw.mapIndexed { i, c ->
            val primary = key(c)
            val point = AerisPoint(if (i == index) 39f else 20f, 20f)
            val candidates = if (i != index) listOf(KeySpatialLikelihood(primary, 0f, 1f, 0f))
                else listOf(KeySpatialLikelihood(primary, 0f, 0.55f, 0f),
                    KeySpatialLikelihood(key(neighbor, 40f), -0.2f, 0.45f, 0.2f))
            TouchObservation(TouchEvidence(primary, point, candidates), i * 80L, 1L, point.x, point.y)
        }
    }

    @Test fun onlyAnAlignedEdgeTapCanSubstituteALetter() = runBlocking {
        val raw = "mukhe"
        val q = req(raw, "aap").copy(touchSequence = edgeTap(raw, 2, 'j'))
        val visible = engine.predict(q).candidates
        assertTrue(visible.any { it.commitText == "mujhe" && it.source == "hinglish_touch" })
        assertTrue(visible.any { it.commitText == raw })
        for (other in listOf(q.copy(touchSequence = emptyList()),
            q.copy(touchSequence = edgeTap("tukhe", 2, 'j')),
            q.copy(policy = q.policy.copy(correctionsAllowed = false)))) {
            assertFalse(engine.predict(other).candidates.any { it.source == "hinglish_touch" })
        }
        // A near-boundary U is a plausible English "use" but must not evict
        // the attested Hindi abbreviation on the physical keys.
        val ambiguous = req("kse").copy(touchSequence = edgeTap("kse", 0, 'u'))
        assertTrue(engine.predict(ambiguous).candidates.any { it.commitText == "kaise" })
        assertTrue(engine.predict(ambiguous).candidates.any { it.commitText == "use" })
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
