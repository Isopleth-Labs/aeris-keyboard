package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.core.model.transliteration.TransliterationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultilingualTransliterationEngineTest {

    // Test Double for secondary language model (Marathi)
    private class FakeMarathiModel : TransliterationModel {
        override val language: TransliterationLanguage = TransliterationLanguage.MARATHI

        override fun transliterate(rawLatinInput: String): List<TransliterationCandidate> {
            return listOf(
                TransliterationCandidate(
                    commitText = "महाराष्ट्र",
                    language = TransliterationLanguage.MARATHI,
                    script = "Deva",
                    transliterationScore = 250,
                    source = "TEST_FIXTURE"
                )
            )
        }

        override fun transliteratePrefix(rawLatinPrefix: String): String {
            return "म"
        }
    }

    @Test
    fun testMultipleModelsRegistrationAndRegistryManagement() {
        val engine = MultilingualTransliterationEngine(
            initialModels = listOf(HindiTransliterationModel()),
            initialLanguage = TransliterationLanguage.HINDI
        )

        assertTrue(engine.enabledLanguages.contains(TransliterationLanguage.HINDI))
        assertFalse(engine.enabledLanguages.contains(TransliterationLanguage.MARATHI))

        val marathiModel = FakeMarathiModel()
        engine.registerModel(marathiModel)
        assertTrue(engine.enabledLanguages.contains(TransliterationLanguage.MARATHI))

        engine.unregisterModel(TransliterationLanguage.MARATHI)
        assertFalse(engine.enabledLanguages.contains(TransliterationLanguage.MARATHI))
    }

    @Test
    fun testLockedLanguageNeverSwitches() {
        val hindiModel = HindiTransliterationModel()
        val marathiModel = FakeMarathiModel()
        val engine = MultilingualTransliterationEngine(
            initialModels = listOf(hindiModel, marathiModel),
            initialLanguage = TransliterationLanguage.HINDI,
            initialMode = TransliterationMode.LOCKED_LANGUAGE
        )

        // Type in Latin
        engine.onCharacterInput('b')
        engine.onCharacterInput('h')
        val output = engine.onCharacterInput('a')

        assertEquals(TransliterationLanguage.HINDI, engine.activeLanguage)
        assertEquals(TransliterationLanguage.HINDI, output.currentLanguage)
        assertEquals(1.0f, output.languageConfidence, 0.001f)
    }

    @Test
    fun testLanguageAndScriptProvenanceSurviveCandidateMapping() {
        val hindiModel = HindiTransliterationModel()
        val engine = MultilingualTransliterationEngine(
            initialModels = listOf(hindiModel),
            initialLanguage = TransliterationLanguage.HINDI
        )

        "bharat".forEach { engine.onCharacterInput(it) }
        val output = engine.onCharacterInput('t')

        assertTrue("Candidate alternatives must not be empty", output.candidateAlternatives.isNotEmpty())
        for (candidate in output.candidateAlternatives) {
            assertEquals(TransliterationLanguage.HINDI, candidate.language)
            assertEquals("Deva", candidate.script)
            assertTrue(candidate.source.isNotEmpty())
            assertTrue(candidate.transliterationScore > 0)
        }
    }

    @Test
    fun testUnregisteredLanguageFailsSafely() {
        // Engine with no models registered
        val engine = MultilingualTransliterationEngine(
            initialModels = emptyList(),
            initialLanguage = TransliterationLanguage.GUJARATI,
            initialMode = TransliterationMode.LOCKED_LANGUAGE
        )

        val output = engine.onCharacterInput('a')
        assertEquals("a", output.resolvedScriptText)
        assertTrue(output.candidateAlternatives.isEmpty())
        assertEquals(0.0f, output.languageConfidence, 0.001f)
    }
}
