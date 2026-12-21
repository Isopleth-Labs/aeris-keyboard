package com.aeris.ime.session

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.NeuralCandidateResult
import com.aeris.core.model.transliteration.TransliterationInferenceRequest
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.engine.input.transliteration.TransliterationCandidateGenerator
import com.aeris.runtime.transliteration.ModelLoadingState
import com.aeris.runtime.transliteration.MultilingualTransliterationEngine
import com.aeris.runtime.transliteration.OnnxKVCacheInferenceBackend
import com.aeris.runtime.transliteration.TransliterationModelRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.text.Normalizer

/**
 * Host IME integration smoke test using the real INT8 runtime.
 * Tests pipeline contracts rather than particular learned word predictions.
 * Fixed checkpoint targets and host latency budgets live in separate test classes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GujaratiProductionAdoptionImeSmokeTest {
    private val gujarati = TransliterationLanguage.GUJARATI

    private class TestEditor {
        val committed = StringBuilder()
        var composing = ""
            private set

        val connection: InputConnection = Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "setComposingText" -> {
                    composing = args[0].toString()
                    true
                }
                "finishComposingText" -> {
                    committed.append(composing)
                    composing = ""
                    true
                }
                "commitText" -> {
                    composing = ""
                    committed.append(args[0].toString())
                    true
                }
                "deleteSurroundingText" -> {
                    // The fake editor keeps its cursor at the end of the active composition.
                    val before = args[0] as Int
                    val fromComposition = minOf(before, composing.length)
                    composing = composing.dropLast(fromComposition)
                    val fromCommitted = minOf(before - fromComposition, committed.length)
                    committed.delete(committed.length - fromCommitted, committed.length)
                    true
                }
                "getTextBeforeCursor" -> (committed.toString() + composing).takeLast(args[0] as Int)
                "getCursorCapsMode" -> 0
                "beginBatchEdit", "endBatchEdit" -> true
                else -> null
            }
        } as InputConnection
    }

    private class Fixture(
        val controller: InputSessionController,
        val engine: MultilingualTransliterationEngine,
        val editor: TestEditor,
        val requests: MutableList<TransliterationInferenceRequest>,
        val results: MutableList<NeuralCandidateResult>
    )

    private fun key(char: Char, type: KeyType = KeyType.CHARACTER) = CompiledKey(
        id = KeyId("key_$char"),
        type = type,
        primaryLabel = char.toString(),
        commitText = if (type == KeyType.BACKSPACE) "" else char.toString(),
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private fun Fixture.type(text: String) {
        text.forEach { controller.handleKeyAction(key(it)) }
    }

    private fun Fixture.startEditor(inputType: Int) {
        controller.startSession({ editor.connection }, EditorInfo().apply {
            this.inputType = inputType
            initialSelStart = 0
            initialSelEnd = 0
        })
    }

    private fun withIme(
        initial: TransliterationLanguage = TransliterationLanguage.GUJARATI,
        failModelLoad: Boolean = false,
        block: suspend TestScope.(Fixture) -> Unit
    ) = runTest {
        RuntimeKeyboardConfigStore.resetToDefaults()
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", "hi-IN", "gu-IN", "mr-IN"))
        RuntimeKeyboardConfigStore.setCurrentLanguage(initial.languageTag)
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(coroutineContext + SupervisorJob() + dispatcher)
        val controller = InputSessionController(context = null, coroutineScope = scope)
        val engine = MultilingualTransliterationEngine(
            backendProvider = { descriptor ->
                if (failModelLoad) error("Injected model loading failure")
                OnnxKVCacheInferenceBackend.loadInt8(null, descriptor)
            },
            lexiconLoader = { null },
            initialLanguageTag = initial.languageTag,
            backgroundDispatcher = dispatcher,
            coroutineScope = scope
        )
        val requests = mutableListOf<TransliterationInferenceRequest>()
        val results = mutableListOf<NeuralCandidateResult>()
        controller.candidateGenerator = object : TransliterationCandidateGenerator {
            override suspend fun generateCandidates(request: TransliterationInferenceRequest): NeuralCandidateResult {
                requests.add(request)
                return engine.generateCandidates(request).also { results.add(it) }
            }
        }
        val fixture = Fixture(controller, engine, TestEditor(), requests, results)
        try {
            // Start collectors and finish model loading on the controlled scheduler.
            advanceUntilIdle()
            assertEquals(
                if (failModelLoad) ModelLoadingState.FAILED else ModelLoadingState.READY,
                engine.loadingState.value
            )
            if (!failModelLoad) {
                assertTrue(engine.isReady)
                assertTrue(engine.activeBackend is OnnxKVCacheInferenceBackend)
            }
            fixture.startEditor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
            runCurrent()
            block(fixture)
        } finally {
            try {
                controller.finishSession()
                engine.unloadCurrentModel()
                advanceUntilIdle()
            } finally {
                scope.cancel()
                runCurrent()
                RuntimeKeyboardConfigStore.resetToDefaults()
            }
        }
    }

    private fun assertResultEnvelope(request: TransliterationInferenceRequest, result: NeuralCandidateResult) {
        assertEquals(request.rawLatinInput, result.rawLatinInput)
        assertEquals(request.targetLanguage, result.targetLanguage)
        assertEquals(request.sessionGeneration, result.sessionGeneration)
        assertEquals(request.compositionRevision, result.compositionRevision)
        assertEquals(request.requestSequence, result.requestSequence)
    }

    private fun assertRankedCandidates(input: String, candidates: List<NeuralCandidate>, limit: Int) {
        assertTrue("Too many candidates for '$input': $candidates", candidates.size <= limit)
        assertTrue("Blank candidate for '$input': $candidates", candidates.all { it.text.isNotBlank() })
        assertTrue("Invalid score for '$input': $candidates", candidates.all { it.confidenceScore in 0..255 })
        assertTrue("Unranked candidates for '$input': $candidates",
            candidates.zipWithNext().all { (a, b) -> a.confidenceScore >= b.confidenceScore })
    }

    private fun isCombiningMark(char: Char): Boolean =
        char.code in 0x0ABE..0x0ACD || Character.getType(char) in listOf(
            Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt()
        )

    private fun isNative(text: String, language: TransliterationLanguage): Boolean {
        val script = when (language) {
            TransliterationLanguage.GUJARATI -> Character.UnicodeScript.GUJARATI
            TransliterationLanguage.HINDI, TransliterationLanguage.MARATHI -> Character.UnicodeScript.DEVANAGARI
            else -> error("Unexpected smoke-test language: $language")
        }
        val allowedNeutral = "0123456789 -'.,!?।॥"
        return text.isNotBlank() &&
            !isCombiningMark(text.trim().first()) &&
            text == Normalizer.normalize(text, Normalizer.Form.NFC) &&
            text.any { it.isLetter() && Character.UnicodeScript.of(it.code) == script } &&
            text.all { Character.UnicodeScript.of(it.code) == script || it in allowedNeutral }
    }

    private fun assertUsableNativeCandidates(
        input: String,
        candidates: List<NeuralCandidate>,
        language: TransliterationLanguage
    ) {
        assertRankedCandidates(input, candidates, 3)
        assertTrue("No usable ${language.languageTag} candidate for '$input': $candidates",
            candidates.any { isNative(it.text, language) })
        for (candidate in candidates) {
            // The backend deliberately preserves Roman input when decoding yields no text.
            assertTrue("Malformed or wrong-script candidate for '$input': $candidate",
                candidate.text == input.trim().lowercase() || isNative(candidate.text, language))
        }
    }

    private suspend fun Fixture.assertEditorReceivedPrediction(
        input: String,
        language: TransliterationLanguage = gujarati
    ): PredictionCandidate {
        assertEquals(input, controller.rawLatinInput)
        assertTrue("No neural request for '$input'", requests.isNotEmpty())
        val request = requests.last()
        assertEquals(input, request.rawLatinInput)
        assertEquals(language, request.targetLanguage)
        assertEquals(4, request.topK) // Current active-typing request contract, not a greedy request.
        assertTrue("No completed neural result for '$input'", results.isNotEmpty())
        val result = results.last()
        assertResultEnvelope(request, result)
        assertUsableNativeCandidates(input, result.candidates, language)
        assertEquals(result.candidates.first().text, editor.composing)
        assertTrue("Expected native composing preview for '$input', got '${editor.composing}'",
            isNative(editor.composing, language))

        // PredictionEngine.predict uses Dispatchers.Default. Await the actual rail publication
        // on real time, while the test scheduler handles the controller's debounce/collectors.
        val nativeTexts = result.candidates.map { it.text }.filter { isNative(it, language) }.toSet()
        val generation = controller.compositionSession.currentGeneration
        val revision = controller.compositionSession.currentRevision
        val state = withContext(Dispatchers.Default) {
            withTimeoutOrNull(5_000) {
                controller.renderState.first { render ->
                    render.suggestionState.sessionGeneration == generation &&
                        render.suggestionState.compositionRevision == revision &&
                        render.suggestionState.candidates.any {
                            it.source == "NEURAL_HYBRID" && it.commitText in nativeTexts
                        }
                }.suggestionState
            }
        } ?: error("No native neural suggestion reached the rail for '$input'")

        val candidates = state.candidates
        assertTrue(state.isVisible)
        assertTrue(candidates.size in 1..3)
        assertTrue(candidates.all { it.displayText.isNotBlank() && it.commitText.isNotBlank() })
        assertEquals(candidates.size, candidates.map { it.displayText.lowercase() }.distinct().size)
        assertEquals(
            candidates.sortedWith(compareByDescending<PredictionCandidate> { it.kind == CandidateKind.TRANSLITERATION }
                .thenByDescending { it.score }.thenBy { it.displayText }),
            candidates
        )
        val native = candidates.filter { it.source == "NEURAL_HYBRID" && it.commitText != input.trim().lowercase() }
        assertTrue(native.isNotEmpty())
        native.forEach {
            assertEquals(CandidateKind.TRANSLITERATION, it.kind)
            assertEquals(language.languageTag, it.languageTag)
            assertEquals(language.scriptTag, it.script)
            assertEquals(it.displayText, it.commitText)
            assertTrue(it.commitText in nativeTexts && isNative(it.commitText, language))
        }
        return native.first()
    }

    @Test
    fun activeTypingPublishesNativeCandidatesAndSpaceCommitsSafely() = withIme { fixture ->
        assertEquals(2, TransliterationModelRegistry.GUJARATI_DESCRIPTOR.decoderPolicy.promptBosCount)
        assertEquals(gujarati, fixture.controller.resolveTransliterationPolicy().effectiveTargetLanguage)
        fixture.type("bharat")
        advanceUntilIdle()
        fixture.assertEditorReceivedPrediction("bharat")
        val allowedCommits = fixture.results.last().candidates.map { "${it.text} " }.toSet() + "bharat "
        fixture.controller.handleKeyAction(key(' ', KeyType.SPACE))
        advanceUntilIdle()
        // The commit policy may intentionally abstain and retain the user's Roman input.
        assertTrue("Boundary committed unexpected text: '${fixture.editor.committed}'",
            fixture.editor.committed.toString() in allowedCommits)
        assertEquals("", fixture.editor.composing)
        assertEquals("", fixture.controller.rawLatinInput)
        assertFalse(fixture.controller.isTransliterationComposing)
    }

    @Test
    fun languageSwitchHindiGujaratiMarathiGujaratiUsesCorrectModelAndScript() = withIme(
        initial = TransliterationLanguage.HINDI
    ) { fixture ->
        assertEquals("hi-IN", fixture.engine.currentLanguageTag)
        assertEquals(1, TransliterationModelRegistry.HINDI_DESCRIPTOR.decoderPolicy.promptBosCount)
        assertEquals(1, TransliterationModelRegistry.MARATHI_DESCRIPTOR.decoderPolicy.promptBosCount)
        assertEquals(2, TransliterationModelRegistry.GUJARATI_DESCRIPTOR.decoderPolicy.promptBosCount)

        for ((language, input) in listOf(gujarati to "kem", TransliterationLanguage.MARATHI to "namaskar", gujarati to "kem")) {
            fixture.controller.switchToLanguage(language.languageTag)
            runCurrent()
            assertEquals(language, fixture.controller.resolveTransliterationPolicy().effectiveTargetLanguage)
            // The first request for a new language starts the real async model switch.
            fixture.type(input.dropLast(1))
            advanceUntilIdle()
            assertEquals(language.languageTag, fixture.engine.currentLanguageTag)
            assertTrue("Model did not become ready for ${language.languageTag}", fixture.engine.isReady)
            fixture.type(input.takeLast(1))
            advanceUntilIdle()
            fixture.assertEditorReceivedPrediction(input, language)
        }
    }

    @Test
    fun passwordEditorNeverSendsNeuralRequests() = withIme { fixture ->
        fixture.startEditor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        assertFalse(fixture.controller.resolveTransliterationPolicy().enabled)
        fixture.type("secretpass")
        advanceUntilIdle()
        assertTrue(fixture.requests.isEmpty())
        assertEquals("secretpass", fixture.editor.committed.toString())
        assertEquals("", fixture.editor.composing)
        assertEquals("", fixture.controller.rawLatinInput)
        assertTrue(fixture.controller.renderState.value.suggestionState.candidates.isEmpty())
    }

    @Test
    fun phoneAndNumericEditorsNeverSendNeuralRequests() = withIme { fixture ->
        for (inputType in listOf(InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)) {
            fixture.startEditor(inputType)
            fixture.editor.committed.clear()
            assertFalse(fixture.controller.resolveTransliterationPolicy().enabled)
            fixture.type("9876543210")
            advanceUntilIdle()
            assertTrue(fixture.requests.isEmpty())
            assertEquals("9876543210", fixture.editor.committed.toString())
            assertEquals("", fixture.editor.composing)
            assertEquals("", fixture.controller.rawLatinInput)
            assertTrue(fixture.controller.renderState.value.suggestionState.candidates.isEmpty())
        }
    }

    @Test
    fun backspaceThenSelectActualGeneratedCandidateCommitsAndResets() = withIme { fixture ->
        fixture.type("guj")
        advanceUntilIdle()
        assertEquals("guj", fixture.controller.rawLatinInput)
        assertEquals("guj", fixture.requests.last().rawLatinInput)
        assertResultEnvelope(fixture.requests.last(), fixture.results.last())
        fixture.controller.handleKeyAction(key('⌫', KeyType.BACKSPACE))
        advanceUntilIdle()
        assertEquals("gu", fixture.controller.rawLatinInput)
        assertEquals("gu", fixture.editor.composing)
        assertEquals("gu", fixture.requests.last().rawLatinInput)
        assertResultEnvelope(fixture.requests.last(), fixture.results.last())
        assertTrue(fixture.results.last().candidates.isEmpty()) // runtime min input length is 3

        fixture.type("jarat")
        advanceUntilIdle()
        val selected = fixture.assertEditorReceivedPrediction("gujarat")
        fixture.controller.onSuggestionCandidateClicked(selected)
        advanceUntilIdle()
        assertEquals("${selected.commitText} ", fixture.editor.committed.toString())
        assertEquals("", fixture.editor.composing)
        assertEquals("", fixture.controller.rawLatinInput)
        assertFalse(fixture.controller.isTransliterationComposing)
    }

    @Test
    fun representativeInputsYieldRankedUsableGujaratiCandidates() = withIme { fixture ->
        val words = listOf("kem", "chho", "bharat", "gujarat", "namaste", "abhaar", "tame", "bhai", "ben", "saaru")
        for ((index, word) in words.withIndex()) {
            val request = TransliterationInferenceRequest(1L, index.toLong(), index.toLong(), gujarati, word, topK = 3)
            val result = fixture.engine.generateCandidates(request)
            assertResultEnvelope(request, result)
            assertUsableNativeCandidates(word, result.candidates, gujarati)
        }
    }

    @Test
    fun shortBlankAndUnusualInputsPreserveRequestWithoutCrashing() = withIme { fixture ->
        val inputs = listOf("", "  ", "a", "gu", "  KEM  ", "zzqxv", "?!", "a".repeat(80), "🙂")
        for ((index, input) in inputs.withIndex()) {
            val request = TransliterationInferenceRequest(2L, index.toLong(), index.toLong(), gujarati, input, topK = 3)
            val result = fixture.engine.generateCandidates(request)
            assertResultEnvelope(request, result)
            assertRankedCandidates(input, result.candidates, 3)
            when {
                input.trim().length < 3 -> assertTrue("Short/blank input should bypass neural decoding", result.candidates.isEmpty())
                input == "  KEM  " -> assertUsableNativeCandidates(input, result.candidates, gujarati)
                else -> Unit // Unknown and unsupported input may produce no native prediction.
            }
        }
    }

    @Test
    fun failedModelLoadPreservesRawInputAndAllowsBoundaryCommit() = withIme(failModelLoad = true) { fixture ->
        assertFalse(fixture.engine.isReady)
        fixture.type("kem")
        advanceUntilIdle()
        assertTrue(fixture.requests.isNotEmpty())
        assertResultEnvelope(fixture.requests.last(), fixture.results.last())
        assertTrue(fixture.results.last().candidates.isEmpty())
        assertEquals("kem", fixture.editor.composing)
        assertEquals("kem", fixture.controller.rawLatinInput)
        fixture.controller.handleKeyAction(key(' ', KeyType.SPACE))
        advanceUntilIdle()
        assertEquals("kem ", fixture.editor.committed.toString())
        assertEquals("", fixture.controller.rawLatinInput)
        assertEquals("", fixture.editor.composing)
    }
}
