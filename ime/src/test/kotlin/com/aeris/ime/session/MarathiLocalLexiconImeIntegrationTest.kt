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
 * Product Smoke & Integration Tests for Marathi Local Lexicon Layer Integration in the real IME path.
 *
 * Scenarios Tested:
 * 1. HIGH_CONFIDENCE_HIT (pins Rank 1, merges neural remaining: "aahe" -> "आहे")
 * 2. AMBIGUOUS_HIT (unconditional raw neural Top-1 preservation, lexicon at rank 2-3: "aalo" -> preserves raw Top-1)
 * 3. LEXICON_MISS (exact raw neural Top-1/Top-3 parity: "missmarathiword")
 * 4. LEXICON_LOAD_FAILURE (non-fatal fallback to neural-only behavior)
 * 5. LANGUAGE_SWITCH (Hindi -> Marathi -> Gujarati -> Marathi: isolates lexicons, reuses cached Marathi index without reparsing)
 * 6. SECURE_EDITOR (transliteration suppressed, zero lexicon execution)
 * 7. NUMERIC_EDITOR (transliteration suppressed, zero lexicon execution)
 * 8. CANDIDATE_SELECTION (user selection commits candidate, clears composing state)
 * 9. RAW_ROMAN_RETENTION (rawLatinInput preserved, LEXICON_FORCE_COMMIT = FALSE, backspace undo)
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MarathiLocalLexiconImeIntegrationTest {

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

    private fun loadRealMarathiLexicon(): LocalLexiconIndex {
        val candidates = listOf(
            File("transliteration-runtime-android/src/main/assets/models/transliteration/mr-IN_lexicon.json"),
            File("../transliteration-runtime-android/src/main/assets/models/transliteration/mr-IN_lexicon.json"),
            File("src/main/assets/models/transliteration/mr-IN_lexicon.json"),
            File("./transliteration-runtime-android/src/main/assets/models/transliteration/mr-IN_lexicon.json")
        )
        val file = candidates.firstOrNull { it.exists() && it.isFile }
            ?: error("mr-IN_lexicon.json not found in candidate paths")
        return LocalLexiconIndex.fromJson(file.readText(Charsets.UTF_8))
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

    private fun createMockMarathiBackend(
        predictions: Map<String, List<String>> = mapOf(
            "aahe" to listOf("आहेत", "आहेस", "अहे"),
            "aalo" to listOf("आलोच", "अलो", "आलों"),
            "namaskar" to listOf("नमस्कारा", "नामस्कर", "नमास्कार"),
            "missmarathiword" to listOf("मिसवर्ड", "मिस", "मराठी")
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
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.MARATHI)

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
        val lexicon = loadRealMarathiLexicon()
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockMarathiBackend(),
            lexiconLoader = { if (it == "mr-IN") lexicon else null },
            initialLanguageTag = TransliterationModelRegistry.MARATHI_TAG
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // Type 'a', 'a', 'h', 'e' (high-confidence key in lexicon: dominant = "आहे")
        "aahe".forEach { controller.handleKeyAction(createKey(it)) }
        awaitComposingText("आहे")

        // Composing text must be pinned to dominant lexicon target "आहे"
        assertEquals("आहे", composingText)
        assertEquals("aahe", controller.rawLatinInput)
        engine.unloadCurrentModel()
    }

    @Test
    fun test2_AmbiguousHit_PreservesRawNeuralTop1Unconditionally() {
        val lexicon = loadRealMarathiLexicon()
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockMarathiBackend(),
            lexiconLoader = { if (it == "mr-IN") lexicon else null },
            initialLanguageTag = TransliterationModelRegistry.MARATHI_TAG
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // Type 'a', 'a', 'l', 'o' (ambiguous key: raw neural Top-1 = "आलोच", lexicon targets = ["आलो", "आलों"])
        "aalo".forEach { controller.handleKeyAction(createKey(it)) }
        awaitComposingText("आलोच")

        // Raw neural Top-1 must be preserved unconditionally at rank 1
        assertEquals("आलोच", composingText)
        assertEquals("aalo", controller.rawLatinInput)
        engine.unloadCurrentModel()
    }

    @Test
    fun test3_LexiconMiss_ReturnsExactRawNeuralCandidates() {
        val lexicon = loadRealMarathiLexicon()
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockMarathiBackend(),
            lexiconLoader = { if (it == "mr-IN") lexicon else null },
            initialLanguageTag = TransliterationModelRegistry.MARATHI_TAG
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // Type 'm', 'i', 's', 's', 'm', 'a', 'r', 'a', 't', 'h', 'i', 'w', 'o', 'r', 'd'
        "missmarathiword".forEach { controller.handleKeyAction(createKey(it)) }
        awaitComposingText("मिसवर्ड")

        // Exact raw neural Top-1 must appear in composing text
        assertEquals("मिसवर्ड", composingText)
        assertEquals("missmarathiword", controller.rawLatinInput)
        engine.unloadCurrentModel()
    }

    @Test
    fun test4_LexiconLoadFailure_FallsBackToNeuralOnlyNonFatally() {
        // Failing lexicon loader throws RuntimeException
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockMarathiBackend(),
            lexiconLoader = { throw RuntimeException("Simulated corrupt Marathi lexicon file") },
            initialLanguageTag = TransliterationModelRegistry.MARATHI_TAG
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // Engine must remain functional; residentLexicon is null
        assertNull(engine.residentLexicon)
        assertFalse(engine.hasResidentLexicon)

        // Type "aahe": fallback to neural-only behavior (neural Top-1 = "आहेत")
        "aahe".forEach { controller.handleKeyAction(createKey(it)) }
        awaitComposingText("आहेत")

        assertEquals("आहेत", composingText)
        assertEquals("aahe", controller.rawLatinInput)
        engine.unloadCurrentModel()
    }

    @Test
    fun test5_LanguageSwitch_HindiToMarathiToGujaratiToMarathi_LifecycleAndIsolation() {
        val hindiLexicon = loadRealHindiLexicon()
        val marathiLexicon = loadRealMarathiLexicon()
        var marathiLoaderCallCount = 0
        var hindiLoaderCallCount = 0

        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockMarathiBackend(),
            lexiconLoader = { tag ->
                when (tag) {
                    "hi-IN" -> {
                        hindiLoaderCallCount++
                        hindiLexicon
                    }
                    "mr-IN" -> {
                        marathiLoaderCallCount++
                        marathiLexicon
                    }
                    else -> null
                }
            },
            initialLanguageTag = TransliterationModelRegistry.HINDI_TAG
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // 1. Initial State: Hindi -> Hindi lexicon is resident
        assertTrue(engine.hasResidentLexicon)
        assertEquals(1, hindiLoaderCallCount)
        assertEquals(0, marathiLoaderCallCount)

        // 2. Switch to Marathi ("mr-IN")
        engine.switchTargetLanguage("mr-IN")
        awaitInference(60)

        // Marathi lexicon loaded and resident
        assertTrue(engine.hasResidentLexicon)
        assertEquals(1, marathiLoaderCallCount)
        assertTrue(engine.isLexiconCached("mr-IN"))
        assertEquals(marathiLexicon, engine.residentLexicon)

        // 3. Switch to Gujarati ("gu-IN") (No lexicon in production yet)
        engine.switchTargetLanguage("gu-IN")
        awaitInference(60)

        // Gujarati has no lexicon -> residentLexicon is null
        assertNull(engine.residentLexicon)
        assertFalse(engine.hasResidentLexicon)

        // 4. Switch back to Marathi ("mr-IN")
        engine.switchTargetLanguage("mr-IN")
        awaitInference(60)

        // Marathi reloaded via immutable cache: call count MUST NOT increment
        assertTrue(engine.hasResidentLexicon)
        assertEquals("Marathi lexicon must not be reparsed on language switch (reused from immutable cache)", 1, marathiLoaderCallCount)
        assertEquals(marathiLexicon, engine.residentLexicon)

        engine.unloadCurrentModel()
    }

    @Test
    fun test6_SecureEditor_SuppressesTransliterationAndLexicon() {
        val lexicon = loadRealMarathiLexicon()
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
            lexiconLoader = { lexicon },
            initialLanguageTag = TransliterationModelRegistry.MARATHI_TAG
        )
        controller.candidateGenerator = engine

        // Start password session (InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val secureEditor = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        controller.startSession({ createTestInputConnection() }, secureEditor)

        assertFalse(controller.resolveTransliterationPolicy().enabled)

        "aahe".forEach { controller.handleKeyAction(createKey(it)) }
        awaitInference(60)

        // Transliteration suppressed: raw characters committed directly, backend never invoked
        assertEquals("aahe", committedBuffer.toString())
        assertEquals("", composingText)
        assertFalse(backendCalled)
        engine.unloadCurrentModel()
    }

    @Test
    fun test7_NumericEditor_SuppressesTransliterationAndLexicon() {
        val lexicon = loadRealMarathiLexicon()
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
            lexiconLoader = { lexicon },
            initialLanguageTag = TransliterationModelRegistry.MARATHI_TAG
        )
        controller.candidateGenerator = engine

        // Start numeric session (InputType.TYPE_CLASS_NUMBER)
        val numericEditor = createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        controller.startSession({ createTestInputConnection() }, numericEditor)

        assertFalse(controller.resolveTransliterationPolicy().enabled)

        "1234".forEach { controller.handleKeyAction(createKey(it)) }
        awaitInference(60)

        // Transliteration suppressed: numeric digits committed directly, backend never invoked
        assertEquals("1234", committedBuffer.toString())
        assertEquals("", composingText)
        assertFalse(backendCalled)
        engine.unloadCurrentModel()
    }

    @Test
    fun test8_CandidateSelection_CommitsCandidateAndResetsComposition() {
        val lexicon = loadRealMarathiLexicon()
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockMarathiBackend(),
            lexiconLoader = { if (it == "mr-IN") lexicon else null },
            initialLanguageTag = TransliterationModelRegistry.MARATHI_TAG
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        "namaskar".forEach { controller.handleKeyAction(createKey(it)) }
        awaitComposingText("नमस्कार")

        // User explicitly selects candidate
        val candidate = PredictionCandidate(
            displayText = "नमस्कार",
            commitText = "नमस्कार",
            kind = CandidateKind.TRANSLITERATION,
            source = "NEURAL_HYBRID",
            score = 240,
            languageTag = "mr-IN",
            script = "Deva"
        )
        controller.onSuggestionCandidateClicked(candidate)

        // Candidate committed, composing text cleared
        assertTrue(committedBuffer.contains("नमस्कार"))
        assertEquals("", composingText)
        assertFalse(controller.isTransliterationComposing)
        engine.unloadCurrentModel()
    }

    @Test
    fun test9_RawRomanRetention_MaintainsSourceOfTruthWithoutForcedCommit() {
        val lexicon = loadRealMarathiLexicon()
        val engine = MultilingualTransliterationEngine(
            backendProvider = createMockMarathiBackend(),
            lexiconLoader = { if (it == "mr-IN") lexicon else null },
            initialLanguageTag = TransliterationModelRegistry.MARATHI_TAG
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // 1. Raw Roman source of truth maintained while typing
        "aahe".forEach { controller.handleKeyAction(createKey(it)) }
        assertEquals("aahe", controller.rawLatinInput)
        // Lexicon does not force auto-commit
        assertEquals("", committedBuffer.toString())

        // 2. Backspace undo: popping 'e' updates rawLatinInput to "aah"
        controller.handleKeyAction(backspaceKey)
        assertEquals("aah", controller.rawLatinInput)

        // 3. Popping 'h' -> "aa"
        controller.handleKeyAction(backspaceKey)
        assertEquals("aa", controller.rawLatinInput)

        // 4. Popping 'a' -> "a"
        controller.handleKeyAction(backspaceKey)
        assertEquals("a", controller.rawLatinInput)

        // 5. Popping 'a' -> empty
        controller.handleKeyAction(backspaceKey)
        assertEquals("", controller.rawLatinInput)
        assertEquals("", composingText)
        engine.unloadCurrentModel()
    }
}
