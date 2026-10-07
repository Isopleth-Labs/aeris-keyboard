package com.aeris.engine.prediction.personal

import com.aeris.core.model.prediction.PredictionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalVocabularyStoreTest {

    @Test
    fun testLearnAndRetrievePersonalWords() {
        val store = InMemoryPersonalVocabularyStore()
        store.learnWord("Antigravity", PredictionPolicy.Default)
        store.learnWord("Antigravity", PredictionPolicy.Default)
        store.learnWord("Android", PredictionPolicy.Default)

        val results = store.findCandidates("anti", limit = 3)
        assertTrue(results.isNotEmpty())
        assertEquals("Antigravity", results[0].displayText)
    }

    @Test
    fun testSensitiveContextDoesNotLearn() {
        val store = InMemoryPersonalVocabularyStore()
        store.learnWord("SecretPassword123", PredictionPolicy.Suppressed)

        val results = store.findCandidates("Secret", limit = 3)
        assertTrue(results.isEmpty())
    }

    @Test
    fun testPrivacyFiltersRejectUrlsEmailsAndOtps() {
        val store = InMemoryPersonalVocabularyStore()
        store.learnWord("https://example.com/login", PredictionPolicy.Default)
        store.learnWord("user@test.org", PredictionPolicy.Default)
        store.learnWord("849204", PredictionPolicy.Default) // OTP code

        assertTrue(store.findCandidates("http", limit = 3).isEmpty())
        assertTrue(store.findCandidates("user@", limit = 3).isEmpty())
        assertTrue(store.findCandidates("849", limit = 3).isEmpty())
    }
}
