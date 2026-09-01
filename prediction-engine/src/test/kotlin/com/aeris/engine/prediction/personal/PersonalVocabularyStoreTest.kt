package com.aeris.engine.prediction.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalVocabularyStoreTest {

    @Test
    fun testLearnAndRetrievePersonalWords() {
        val store = InMemoryPersonalVocabularyStore()
        store.learnWord("Antigravity", isSensitiveContext = false)
        store.learnWord("Antigravity", isSensitiveContext = false)
        store.learnWord("Android", isSensitiveContext = false)

        val results = store.findCandidates("anti", limit = 3)
        assertTrue(results.isNotEmpty())
        assertEquals("Antigravity", results[0].displayText)
    }

    @Test
    fun testSensitiveContextDoesNotLearn() {
        val store = InMemoryPersonalVocabularyStore()
        store.learnWord("SecretPassword123", isSensitiveContext = true)

        val results = store.findCandidates("Secret", limit = 3)
        assertTrue(results.isEmpty())
    }

    @Test
    fun testPrivacyFiltersRejectUrlsEmailsAndOtps() {
        val store = InMemoryPersonalVocabularyStore()
        store.learnWord("https://example.com/login", isSensitiveContext = false)
        store.learnWord("user@test.org", isSensitiveContext = false)
        store.learnWord("849204", isSensitiveContext = false) // OTP code

        assertTrue(store.findCandidates("http", limit = 3).isEmpty())
        assertTrue(store.findCandidates("user@", limit = 3).isEmpty())
        assertTrue(store.findCandidates("849", limit = 3).isEmpty())
    }
}
