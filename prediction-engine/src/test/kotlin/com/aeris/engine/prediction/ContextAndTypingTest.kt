package com.aeris.engine.prediction

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.engine.prediction.lexicon.EnglishLexiconPipeline
import com.aeris.engine.prediction.lm.SparseBigramModel
import com.aeris.engine.prediction.model.EnglishPredictionModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ContextAndTypingTest {
    @Test fun matchingContinuationSurvivesBothShortlists() {
        // "moon" is below six unigrams and below five transitions.
        val lexicon = EnglishLexiconPipeline.compileLexicon(
            listOf("mail", "make", "map", "market", "may", "me", "my").map { it to 250 } +
                ("moon" to 10)
        )
        val model = EnglishPredictionModel(lexicon, SparseBigramModel(mapOf(
            "the" to listOf("a", "b", "c", "d", "e").map { it to 100 } + ("moon" to 1)
        ), "en"))
        val choices = model.predictCompletions("M", listOf("The"), PredictionPolicy.Default, 3)
        assertEquals("Moon", choices.first().commitText)
        assertEquals(3, choices.size)
        assertEquals(3, choices.map { it.commitText }.distinct().size)
        assertTrue(model.predictCompletions("m", listOf("the"), PredictionPolicy.Suppressed, 3).isEmpty())
    }

    @Test fun longestContextBacksOffAndFiltersBeforeTruncation() = runBlocking {
        val engine = DefaultPredictionEngine()
        val req = PredictionRequest(1, 1, 1, "", listOf("How", "are"))
        assertEquals(listOf("you", "things", "we"), engine.predict(req).candidates.map { it.commitText })
        assertEquals("things", engine.predict(req.copy(composingPrefix = "t")).candidates.first().commitText)
        assertEquals("Morning", engine.predict(req.copy(
            composingPrefix = "M", precedingWords = listOf("good")
        )).candidates.first().commitText)
        val hindi = req.copy(composingPrefix = "क", precedingWords = listOf("आप"),
            policy = PredictionPolicy(true, false, false, "hi-IN"))
        assertEquals("कैसे", engine.predict(hindi).candidates.first().commitText)
    }

    @Test fun personalCompletionSurvivesThreeContextualMatches() = runBlocking {
        val engine = DefaultPredictionEngine()
        repeat(55) { engine.learnWord("Waverly", PredictionPolicy.Default) }
        val req = PredictionRequest(1, 1, 1, "w", listOf("i"))
        val learned = engine.predict(req).candidates
        assertEquals("Waverly", learned.first().commitText)
        assertEquals(CandidateKind.PERSONAL, learned.first().kind)
        assertTrue(learned.drop(1).any { it.source == "context_prefix" })
        assertEquals(3, learned.size)

        val noLearning = engine.predict(req.copy(policy = req.policy.copy(learningAllowed = false))).candidates
        assertFalse(noLearning.any { it.kind == CandidateKind.PERSONAL })
        assertEquals(listOf("will", "would", "want"), noLearning.map { it.commitText })
        assertTrue(engine.predict(req.copy(policy = PredictionPolicy.Suppressed)).candidates.isEmpty())
        engine.clearPersonalVocabulary()
        assertEquals(noLearning, engine.predict(req).candidates)
    }

    @Test fun editsRecoverDictionaryWordsWithoutChangingCommitPolicy() {
        val model = EnglishPredictionModel(
            EnglishLexiconPipeline.compileLexicon(listOf("planet" to 220, "paper" to 95))
        )
        for (input in listOf("plaent", "plnet", "plannet", "planetx", "xplanet", "lpanet", "lanet", "plante")) {
            val match = model.predictCompletions(input, emptyList(), PredictionPolicy.Default).single()
            assertEquals(input, "planet", match.commitText)
            assertEquals(CandidateKind.CORRECTION, match.kind)
            assertNull(model.evaluateWordCommit(input, PredictionPolicy.Default))
        }
        for (input in listOf("PLANETX", "planEtX", "pl4net", "pl.n et", "plxnet", "planetxx", "x".repeat(300))) {
            assertTrue(input, model.predictCompletions(input, emptyList(), PredictionPolicy.Default).isEmpty())
        }
        assertTrue(model.predictCompletions("plnet", emptyList(), PredictionPolicy.Default.copy(
            correctionsAllowed = false)).isEmpty())
        assertEquals("Planet", model.predictCompletions("Plnet", emptyList(), PredictionPolicy.Default).single().commitText)
        assertEquals("lexicon", model.predictCompletions("plan", emptyList(), PredictionPolicy.Default).single().source)
    }
}
