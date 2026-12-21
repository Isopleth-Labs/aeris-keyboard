package com.aeris.ime.session

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.runtime.transliteration.MultilingualTransliterationEngine
import com.aeris.runtime.transliteration.OnnxKVCacheInferenceBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GujaratiLongVowelAliasTest {
    @Test
    fun longVowelAliasPreservesTheTypedBuffer() = runTest {
        val language = TransliterationLanguage.GUJARATI
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        RuntimeKeyboardConfigStore.resetToDefaults()
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", language.languageTag))
        RuntimeKeyboardConfigStore.setCurrentLanguage(language.languageTag)
        val controller = InputSessionController(null, coroutineScope = scope, mainDispatcher = dispatcher)
        val engine = MultilingualTransliterationEngine(
            backendProvider = { OnnxKVCacheInferenceBackend.loadInt8(null, it) },
            lexiconLoader = { null },
            initialLanguageTag = language.languageTag,
            backgroundDispatcher = dispatcher,
            coroutineScope = scope
        )
        try {
            advanceUntilIdle()
            val backend = engine.activeBackend as OnnxKVCacheInferenceBackend
            fun candidates(input: String, count: Int) = backend.inferCandidates(
                language, input, topK = count, precedingWords = emptyList()
            ).map { it.text }

            for (count in listOf(1, 3)) {
                val canonical = candidates("aabhaar", count)
                assertEquals("આભાર", canonical.first())
                assertEquals(canonical, candidates("abhaar", count))
                assertEquals(canonical, candidates(" ABHAAR ", count))
            }

            controller.candidateGenerator = engine
            // Inspect the IME's editable source directly, independent of an editor's rendering.
            controller.startSession({ null }, EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
            val keys = controller.renderState.value.layout.allKeys
            "abhaar".forEach { letter ->
                controller.handleKeyAction(keys.first { it.primaryLabel.equals(letter.toString(), true) })
            }
            advanceUntilIdle()
            assertEquals("abhaar", controller.rawLatinInput)
            controller.handleKeyAction(keys.first { it.type == KeyType.BACKSPACE })
            assertEquals("abhaa", controller.rawLatinInput)
        } finally {
            controller.finishSession()
            engine.unloadCurrentModel()
            scope.cancel()
            RuntimeKeyboardConfigStore.resetToDefaults()
        }
    }
}
