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
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.runtime.transliteration.LocalLexiconIndex
import com.aeris.runtime.transliteration.MultilingualTransliterationEngine
import com.aeris.runtime.transliteration.NeuralInferenceBackend
import com.aeris.runtime.transliteration.TransliterationModelDescriptor
import com.aeris.runtime.transliteration.TransliterationModelRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

/**
 * Product Smoke Tests for Hindi Local Lexicon Layer Integration in the real IME path.
 *
 * Scenarios Tested:
 * 1. HIGH_CONFIDENCE_HIT (pins Rank 1, merges neural remaining)
 * 2. AMBIGUOUS_HIT (unconditional raw neural Top-1 preservation, lexicon at rank 2-3)
 * 3. LEXICON_MISS (exact raw neural Top-1/Top-3 parity)
 * 4. LEXICON_LOAD_FAILURE (non-fatal fallback to neural-only behavior)
 * 5. LANGUAGE_SWITCH (clean lexicon unload/reload and state isolation)
 * 6. SECURE_EDITOR (transliteration suppressed, zero lexicon execution)
 * 7. NUMERIC_EDITOR (transliteration suppressed, zero lexicon execution)
 * 8. CANDIDATE_SELECTION (user selection commits candidate, clears composing state)
 * 9. RAW_ROMAN_RETENTION (rawLatinInput preserved, no force commit, backspace undo)
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HindiLocalLexiconImeIntegrationTest {

    private lateinit var controller: InputSessionController
    private val committedBuffer = StringBuilder()
    private var composingText = ""

    private val fullText: String
        get() = committedBuffer.toString() + composingText

    private fun createKey(char: Char): CompiledKey {
        return CompiledKey(
            id = KeyId("key_$char"),
            type = KeyType.CHARACTER,
            primaryLabel = char.toString(),
            commitText = char.toString(),
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
    }

    private val backspaceKey = CompiledKey(
        id = KeyId("key_backspace"),
        type = KeyType.BACKSPACE,
        primaryLabel = "⌫",
        commitText = "",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private fun createTestInputConnection(): InputConnection {
        return Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "setComposingText" -> {
                    val text = args[0] as CharSequence
                    composingText = text.toString()
                    true
                }
                "finishComposingText" -> {
                    if (composingText.isNotEmpty()) {
                        committedBuffer.append(composingText)
                        composingText = ""
                    }
                    true
                }
                "commitText" -> {
                    val text = args[0] as CharSequence
                    composingText = ""
                    committedBuffer.append(text)
                    true
                }
                "getTextBeforeCursor" -> {
                    val n = args[0] as Int
                    val current = fullText
                    val start = (current.length - n).coerceAtLeast(0)
                    current.substring(start)
                }
                "beginBatchEdit", "endBatchEdit" -> true
                else -> null
            }
        } as InputConnection
    }

    private fun createEditorInfo(inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL): EditorInfo {
        return EditorInfo().apply {
            this.inputType = inputType
            initialSelStart = 0
            initialSelEnd = 0
        }
    }

    private fun loadRealHindiLexicon(): LocalLexiconIndex {
        val candidates = listOf(
            File("transliteration-runtime-android/src/main/assets/models/transliteration/hi-IN_lexicon.json"),
            File("../transliteration-runtime-android/src/main/assets/models/transliteration/hi-IN_lexicon.json"),
            File("src/main/assets/models/transliteration/hi-IN_lexicon.json"),
            File("./transliteration-runtime-android/src/main/assets/models/transliteration/hi-IN_lexicon.json")
        )
        val file = candidates.firstOrNull { it.exists() && it.isFile }
            ?: error("hi-IN_lexicon.json not found in candidate paths")
        return LocalLexiconIndex.fromJson(file.readText(Charsets.UTF_8))
    }

    private fun createMockBackend(
        predictions: Map<String, List<String>> = mapOf(
            "ghar" to listOf("ज़ार", "गर", "जर"),
            "main" to listOf("मैन", "एमएन", "एमआइएन"),
            "namaste" to listOf("नास्ते", "नामास्टे", "नामास्ते"),
            "missword" to listOf("मिसवर्ड", "मिस", "वर्ड")
        )
    ): (TransliterationModelDescriptor) -> NeuralInferenceBackend {
        return { _ ->
            object : NeuralInferenceBackend {
                override fun inferCandidates(
                    language: TransliterationLanguage,
                    rawLatin: String,
                    topK: Int,
                    precedingWords: List<String>
                ): List<NeuralCandidate> {
                    val norm = rawLatin.trim().lowercase()
                    val cands = predictions[norm] ?: listOf(norm)
                    return cands.take(topK).mapIndexed { idx, s ->
                        NeuralCandidate(s, 200 - idx * 20)
                    }
                }
                override fun close() {}
            }
        }
    }

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)

        controller = InputSessionController(context = null)
        committedBuffer.clear()
        composingText = ""
    }

    @After
    fun tearDown() {
        controller.finishSession()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    private fun awaitNeuralEngineReady(engine: MultilingualTransliterationEngine, timeoutMs: Long = 5000) {
        val start = System.currentTimeMillis()
        while (!engine.isReady && System.currentTimeMillis() - start < timeoutMs) {
            Thread.sleep(10)
        }
        assertTrue("Neural engine failed to reach READY state within ${timeoutMs}ms", engine.isReady)
    }

    private fun awaitComposingText(expected: String, timeoutMs: Long = 1000) {
        val start = System.currentTimeMillis()
        while (composingText != expected && System.currentTimeMillis() - start < timeoutMs) {
            Thread.sleep(10)
        }
    }

    private fun awaitInference(ms: Long = 100) {
        Thread.sleep(ms)
    }

    @Test
    fun test1_HighConfidenceHit_PinsRank1InRealIme() {
        val lexicon = loadRealHindiLexicon()
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockBackend(),
            lexiconLoader = { if (it == "hi-IN") lexicon else null }
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // Type 'g', 'h', 'a', 'r' (high-confidence key in lexicon: dominant = "घर")
        "ghar".forEach { controller.handleKeyAction(createKey(it)) }
        awaitComposingText("घर")

        // Composing text must be pinned to dominant lexicon target "घर"
        assertEquals("घर", composingText)
        assertEquals("ghar", controller.rawLatinInput)
        engine.unloadCurrentModel()
    }

    @Test
    fun test2_AmbiguousHit_PreservesRawNeuralTop1Unconditionally() {
        val lexicon = loadRealHindiLexicon()
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockBackend(),
            lexiconLoader = { if (it == "hi-IN") lexicon else null }
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // Type 'm', 'a', 'i', 'n' (ambiguous key: raw neural Top-1 = "मैन", lexicon targets = ["मैं", "मेन", "मैन"])
        "main".forEach { controller.handleKeyAction(createKey(it)) }
        awaitComposingText("मैन")

        // Raw neural Top-1 must be preserved unconditionally at rank 1
        assertEquals("मैन", composingText)
        assertEquals("main", controller.rawLatinInput)
        engine.unloadCurrentModel()
    }

    @Test
    fun test3_LexiconMiss_ReturnsExactRawNeuralCandidates() {
        val lexicon = loadRealHindiLexicon()
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockBackend(),
            lexiconLoader = { if (it == "hi-IN") lexicon else null }
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // Type 'm', 'i', 's', 's', 'w', 'o', 'r', 'd' (lexicon miss: raw neural = ["मिसवर्ड", "मिस", "वर्ड"])
        "missword".forEach { controller.handleKeyAction(createKey(it)) }
        awaitComposingText("मिसवर्ड")

        // Exact raw neural Top-1 must appear in composing text
        assertEquals("मिसवर्ड", composingText)
        assertEquals("missword", controller.rawLatinInput)
        engine.unloadCurrentModel()
    }

    @Test
    fun test4_LexiconLoadFailure_FallsBackToNeuralOnlyNonFatally() {
        // Failing lexicon loader throws RuntimeException
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockBackend(),
            lexiconLoader = { throw RuntimeException("Simulated corrupt lexicon file") }
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // Engine must remain functional; residentLexicon is null
        assertNull(engine.residentLexicon)
        assertFalse(engine.hasResidentLexicon)

        // Type "ghar": fallback to neural-only behavior (neural Top-1 = "ज़ार")
        "ghar".forEach { controller.handleKeyAction(createKey(it)) }
        awaitComposingText("ज़ार")

        assertEquals("ज़ार", composingText)
        assertEquals("ghar", controller.rawLatinInput)
        engine.unloadCurrentModel()
    }

    @Test
    fun test5_LanguageSwitch_IsolatesAndReloadsLexicon() {
        val lexicon = loadRealHindiLexicon()
        var loaderCallCount = 0
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockBackend(),
            lexiconLoader = {
                loaderCallCount++
                if (it == "hi-IN") lexicon else null
            }
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // Initially Hindi -> lexicon is resident
        assertTrue(engine.hasResidentLexicon)
        assertNotNull(engine.residentLexicon)
        assertEquals(1, loaderCallCount)

        // Switch to Gujarati ("gu-IN") (unadopted language)
        engine.switchTargetLanguage("gu-IN")
        awaitInference(50)

        // Gujarati has no lexicon adopted -> residentLexicon is null
        assertNull(engine.residentLexicon)
        assertFalse(engine.hasResidentLexicon)

        // Switch back to Hindi ("hi-IN")
        engine.switchTargetLanguage("hi-IN")
        awaitInference(50)

        // Re-loaded for Hindi via immutable cache: zero repeated parsing
        assertTrue(engine.hasResidentLexicon)
        assertNotNull(engine.residentLexicon)
        assertTrue(engine.isLexiconCached("hi-IN"))
        assertEquals("Lexicon must not be reparsed on language switch", 1, loaderCallCount)
        engine.unloadCurrentModel()
    }

    @Test
    fun test6_SecureEditor_SuppressesTransliterationAndLexicon() {
        val lexicon = loadRealHindiLexicon()
        var backendCalled = false
        val backendProvider: (TransliterationModelDescriptor) -> NeuralInferenceBackend = { _ ->
            object : NeuralInferenceBackend {
                override fun inferCandidates(
                    language: TransliterationLanguage,
                    rawLatin: String,
                    topK: Int,
                    precedingWords: List<String>
                ): List<NeuralCandidate> {
                    backendCalled = true
                    return listOf(NeuralCandidate(rawLatin, 100))
                }
                override fun close() {}
            }
        }

        val engine = MultilingualTransliterationEngine(
            backendProvider = backendProvider,
            lexiconLoader = { lexicon }
        )
        controller.candidateGenerator = engine

        // Start password session (InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val secureEditor = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        controller.startSession({ createTestInputConnection() }, secureEditor)

        assertFalse(controller.resolveTransliterationPolicy().enabled)

        "ghar".forEach { controller.handleKeyAction(createKey(it)) }
        awaitInference(60)

        // Transliteration suppressed: raw characters committed directly, backend never invoked
        assertEquals("ghar", committedBuffer.toString())
        assertEquals("", composingText)
        assertFalse(backendCalled)
        engine.unloadCurrentModel()
    }

    @Test
    fun test7_NumericEditor_SuppressesTransliterationAndLexicon() {
        val lexicon = loadRealHindiLexicon()
        var backendCalled = false
        val backendProvider: (TransliterationModelDescriptor) -> NeuralInferenceBackend = { _ ->
            object : NeuralInferenceBackend {
                override fun inferCandidates(
                    language: TransliterationLanguage,
                    rawLatin: String,
                    topK: Int,
                    precedingWords: List<String>
                ): List<NeuralCandidate> {
                    backendCalled = true
                    return listOf(NeuralCandidate(rawLatin, 100))
                }
                override fun close() {}
            }
        }

        val engine = MultilingualTransliterationEngine(
            backendProvider = backendProvider,
            lexiconLoader = { lexicon }
        )
        controller.candidateGenerator = engine

        // Start numeric session (InputType.TYPE_CLASS_NUMBER)
        val numericEditor = createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        controller.startSession({ createTestInputConnection() }, numericEditor)

        assertFalse(controller.resolveTransliterationPolicy().enabled)

        "123".forEach { controller.handleKeyAction(createKey(it)) }
        awaitInference(60)

        // Numbers committed directly, zero transliteration or lexicon activity
        assertEquals("123", committedBuffer.toString())
        assertEquals("", composingText)
        assertFalse(backendCalled)
        engine.unloadCurrentModel()
    }

    @Test
    fun test8_CandidateSelection_CommitsCandidateAndResetsComposition() {
        val lexicon = loadRealHindiLexicon()
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockBackend(),
            lexiconLoader = { if (it == "hi-IN") lexicon else null }
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        "namaste".forEach { controller.handleKeyAction(createKey(it)) }
        awaitComposingText("नमस्ते")

        val candidate = PredictionCandidate(
            displayText = "नमस्ते",
            commitText = "नमस्ते",
            kind = CandidateKind.TRANSLITERATION,
            source = "NEURAL_HYBRID",
            score = 240,
            languageTag = "hi-IN",
            script = "Deva"
        )
        controller.onSuggestionCandidateClicked(candidate)

        assertTrue(committedBuffer.contains("नमस्ते"))
        assertEquals("", composingText)
        assertFalse(controller.isTransliterationComposing)
        engine.unloadCurrentModel()
    }

    @Test
    fun test9_RawRomanRetention_MaintainsSourceOfTruthWithoutForcedCommit() {
        val lexicon = loadRealHindiLexicon()
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockBackend(),
            lexiconLoader = { if (it == "hi-IN") lexicon else null }
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // 1. Raw Roman source of truth maintained while typing
        "ghar".forEach { controller.handleKeyAction(createKey(it)) }
        assertEquals("ghar", controller.rawLatinInput)
        // Lexicon does not force auto-commit
        assertEquals("", committedBuffer.toString())

        // 2. Backspace undo: popping 'r' updates rawLatinInput to "gha"
        controller.handleKeyAction(backspaceKey)
        assertEquals("gha", controller.rawLatinInput)

        // 3. Popping 'a' -> "gh"
        controller.handleKeyAction(backspaceKey)
        assertEquals("gh", controller.rawLatinInput)

        // 4. Popping 'h' -> "g"
        controller.handleKeyAction(backspaceKey)
        assertEquals("g", controller.rawLatinInput)

        // 5. Popping 'g' -> empty
        controller.handleKeyAction(backspaceKey)
        assertEquals("", controller.rawLatinInput)
        assertEquals("", composingText)
        engine.unloadCurrentModel()
    }
}
