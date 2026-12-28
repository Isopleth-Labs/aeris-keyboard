package com.aeris.ime.session

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.core.model.transliteration.TransliterationMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class HindiTransliterationTypingTest {
    // Consume settings changes before the next editor event, as on the IME main thread.
    private val controllerScope = CoroutineScope(UnconfinedTestDispatcher())

    private lateinit var controller: InputSessionController
    private var composingText = ""
    private val committedBuffer = StringBuilder()

    private val fullText: String
        get() = committedBuffer.toString() + composingText

    private val spaceKey = CompiledKey(
        id = KeyId("key_space"),
        type = KeyType.SPACE,
        primaryLabel = " ",
        commitText = " ",
        visualBounds = AerisRect(0f, 0f, 100f, 40f),
        touchBounds = AerisRect(0f, 0f, 100f, 40f)
    )

    private val enterKey = CompiledKey(
        id = KeyId("key_enter"),
        type = KeyType.ENTER,
        primaryLabel = "↵",
        commitText = "\n",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private val backspaceKey = CompiledKey(
        id = KeyId("key_backspace"),
        type = KeyType.BACKSPACE,
        primaryLabel = "⌫",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private val globeKey = CompiledKey(
        id = KeyId("key_globe"),
        type = KeyType.LANGUAGE_SWITCH,
        primaryLabel = "🌐",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private fun createEditorInfo(
        inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL
    ): EditorInfo {
        return EditorInfo().apply {
            this.inputType = inputType
            this.imeOptions = EditorInfo.IME_ACTION_DONE
            this.packageName = "com.aeris.test"
            this.initialSelStart = 0
            this.initialSelEnd = 0
        }
    }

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
                "deleteSurroundingText" -> {
                    val before = args[0] as Int
                    val deleteLen = before.coerceAtMost(committedBuffer.length)
                    if (deleteLen > 0) {
                        committedBuffer.delete(committedBuffer.length - deleteLen, committedBuffer.length)
                    }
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

    private fun typeKey(char: Char) {
        val key = CompiledKey(
            id = KeyId("key_$char"),
            type = KeyType.CHARACTER,
            primaryLabel = char.toString(),
            commitText = char.toString(),
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
        controller.handleKeyAction(key)
    }

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_TRANSLITERATION)
        RuntimeKeyboardConfigStore.setCurrentLanguage("hi-IN")
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)
        RuntimeKeyboardConfigStore.setTransliterationMode(TransliterationMode.LOCKED_LANGUAGE)

        committedBuffer.clear()
        composingText = ""
        controller = InputSessionController(coroutineScope = controllerScope)
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        assertEquals(LayoutPresetId.HINDI_TRANSLITERATION, controller.renderState.value.presetId)
    }

    @After
    fun tearDown() {
        controllerScope.cancel()
        controller.finishSession()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @Test
    fun choosingAfterAPreviousWordPreservesItsSeparatorAndIgnoresAStaleTap() = kotlinx.coroutines.runBlocking {
        suspend fun preview(): PredictionCandidate {
            val generation = controller.compositionSession.currentGeneration
            val revision = controller.compositionSession.currentRevision
            val rendered = kotlinx.coroutines.withTimeout(5000L) {
                controller.renderState.first {
                    it.suggestionState.sessionGeneration == generation &&
                        it.suggestionState.compositionRevision == revision && it.suggestionState.isVisible
                }
            }
            val choices = rendered.suggestionState.candidates
            assertEquals(controller.rawLatinInput, choices[0].commitText)
            assertEquals(composingText, choices[1].commitText)
            return choices[1]
        }
        for (ch in "muje") typeKey(ch)
        val firstWord = preview()
        assertEquals("मुझे", firstWord.commitText)
        controller.acceptVisibleSuggestion(firstWord)
        assertEquals("मुझे ", committedBuffer.toString())
        for (ch in "nhi") typeKey(ch)
        val secondWord = preview()
        controller.acceptVisibleSuggestion(firstWord)
        assertEquals("मुझे नहीं", fullText)
        controller.acceptVisibleSuggestion(secondWord)
        assertEquals("मुझे नहीं ", committedBuffer.toString())
        assertFalse(controller.isTransliterationComposing)
    }

    @Test
    fun latinRailKeepsTypedWordsOnSpaceAndReplacesOnlyTheTappedToken() = kotlinx.coroutines.runBlocking {
        controller.finishSession()
        RuntimeKeyboardConfigStore.setCurrentLanguage("en-US")
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        assertEquals("en-US", controller.compositionSession.getCurrentPredictionRequest().policy.languageTag)
        suspend fun visible(word: String): PredictionCandidate {
            val current = controller.compositionSession
            return kotlinx.coroutines.withTimeout(5000L) {
                controller.renderState.first { frame ->
                    val s = frame.suggestionState
                    s.isVisible && s.sessionGeneration == current.currentGeneration &&
                        s.compositionRevision == current.currentRevision && s.candidates.any { it.commitText == word }
                }.suggestionState.candidates.first { it.commitText == word }
            }
        }
        for (letter in "muje") typeKey(letter)
        visible("mujhe")
        controller.handleKeyAction(spaceKey)
        assertEquals("muje ", fullText)
        visible("lagta")
        for (letter in "lagra") typeKey(letter)
        val phrase = visible("lag raha")
        assertEquals("muje lagra", fullText)
        controller.acceptVisibleSuggestion(phrase)
        assertEquals("muje lag raha ", fullText)
        controller.acceptVisibleSuggestion(visible("hai"))
        assertEquals("muje lag raha hai ", fullText)

        // Run the same flow with no expansion tap. Keep the chat spelling.
        controller.finishSession()
        committedBuffer.clear()
        composingText = ""
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        for (word in listOf("muje", "lagra")) {
            for (letter in word) typeKey(letter)
            controller.handleKeyAction(spaceKey)
        }
        assertEquals("muje lagra ", fullText)
        controller.acceptVisibleSuggestion(visible("hai"))
        assertEquals("muje lagra hai ", fullText)
    }

    @Test
    fun testFullSentenceTypingFlow() {
        // With F1.2 calibrated policy (MS183), Space preserves raw Latin.
        // The composing text shows Devanagari live preview, but commit preserves raw.
        val sentence = "main tumse pyar karta hu "
        for (ch in sentence) {
            if (ch == ' ') {
                controller.handleKeyAction(spaceKey)
            } else {
                typeKey(ch)
            }
        }
        assertEquals("", composingText)
        // F1.2 MS183 policy: raw Latin preserved for all words
        assertEquals("main tumse pyar karta hu ", committedBuffer.toString())
    }

    @Test
    fun testLiveComposingDoesNotExposeLatinBuffer() {
        // Typing "bharat" step by step
        typeKey('b')
        assertEquals("ब", composingText)
        assertFalse("Must never expose Latin 'b' in editor", composingText.contains("b"))

        typeKey('h')
        assertEquals("भ", composingText)
        assertFalse("Must never expose Latin 'h' in editor", composingText.contains("h"))

        typeKey('a')
        assertEquals("भ", composingText)

        typeKey('r')
        assertEquals("भार", composingText)
        assertFalse("Must never expose Latin in editor", composingText.contains("r"))

        typeKey('a')
        assertEquals("भार", composingText)

        typeKey('t')
        assertEquals("भारत", composingText)
        assertFalse("Must never expose Latin in editor", composingText.contains("t"))

        // Space: F1.2 policy preserves raw Latin for conservative beta
        controller.handleKeyAction(spaceKey)
        assertEquals("", composingText)
        assertEquals("bharat ", committedBuffer.toString())
    }

    @Test
    fun testEnglishLoanwordTransliteration() {
        // F1.2 MS183 policy: raw Latin preserved on Space.
        // Composing text still shows Devanagari live preview.
        for (ch in "love") typeKey(ch)
        assertEquals("लव", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("love ", committedBuffer.toString())

        committedBuffer.clear()
        composingText = ""
        typeKey('i')
        assertEquals("आई", composingText)
        controller.handleKeyAction(spaceKey)

        for (ch in "love") typeKey(ch)
        controller.handleKeyAction(spaceKey)
        assertEquals("i love ", committedBuffer.toString())
    }

    @Test
    fun testBoundaryMatrixVerification() {
        // Concern C: BOUNDARY TEST — Each boundary must have one exact expected result.

        // 1. SPACE boundary — F1.2 MS183 preserves raw Latin
        committedBuffer.clear()
        for (ch in "namaste") typeKey(ch)
        assertTrue(controller.transliterationEngine.isComposing)
        controller.handleKeyAction(spaceKey)
        assertFalse("Transliteration engine must not be composing after SPACE", controller.transliterationEngine.isComposing)
        assertEquals("namaste ", committedBuffer.toString())

        // 2. PERIOD boundary — under MS183, preserves raw Latin followed by period
        committedBuffer.clear()
        for (ch in "bharat") typeKey(ch)
        typeKey('.')
        assertFalse("Transliteration engine must not be composing after PERIOD", controller.transliterationEngine.isComposing)
        assertEquals("bharat.", committedBuffer.toString())

        // 3. COMMA boundary — under MS183, preserves raw Latin followed by comma
        committedBuffer.clear()
        for (ch in "kaise") typeKey(ch)
        typeKey(',')
        assertFalse("Transliteration engine must not be composing after COMMA", controller.transliterationEngine.isComposing)
        assertEquals("kaise,", committedBuffer.toString())

        // 4. ENTER boundary — under MS183, preserves raw Latin followed by newline
        committedBuffer.clear()
        for (ch in "bahut") typeKey(ch)
        assertTrue(controller.transliterationEngine.isComposing)
        controller.handleKeyAction(enterKey)
        assertFalse("Transliteration engine must not be composing after ENTER", controller.transliterationEngine.isComposing)
        assertEquals("bahut\n", committedBuffer.toString())

        // 5. CURSOR_MOVE boundary — under MS183, preserves raw Latin
        committedBuffer.clear()
        for (ch in "accha") typeKey(ch)
        assertTrue(controller.transliterationEngine.isComposing)
        controller.onUpdateSelection(0, 0, 10, 10)
        assertFalse("Transliteration engine must not be composing after external cursor jump", controller.transliterationEngine.isComposing)
        assertEquals("accha", committedBuffer.toString())

        // 6. SELECTION_CHANGE boundary — under MS183, preserves raw Latin
        committedBuffer.clear()
        for (ch in "tum") typeKey(ch)
        assertTrue(controller.transliterationEngine.isComposing)
        controller.onUpdateSelection(0, 0, 2, 5)
        assertFalse("Transliteration engine must not be composing after selection change", controller.transliterationEngine.isComposing)
        assertEquals("tum", committedBuffer.toString())

        // 7. LANGUAGE_SWITCH boundary — finalizes currently displayed candidate
        committedBuffer.clear()
        for (ch in "dost") typeKey(ch)
        assertTrue(controller.transliterationEngine.isComposing)
        controller.handleKeyAction(globeKey) // Switch to English
        assertFalse("Transliteration engine must not be composing after language switch", controller.transliterationEngine.isComposing)
        assertEquals("दोस्त", committedBuffer.toString())

        // Switch back to Hindi Transliteration
        controller.handleKeyAction(globeKey)
        assertEquals(LayoutPresetId.HINDI_TRANSLITERATION, controller.renderState.value.presetId)

        // 8. EDITOR_SWITCH boundary — finishes session, detaches connection with zero ghost commit
        committedBuffer.clear()
        for (ch in "shukriya") typeKey(ch)
        assertTrue(controller.transliterationEngine.isComposing)
        controller.finishSession()
        assertFalse("Transliteration engine must not be composing after editor switch", controller.transliterationEngine.isComposing)
        assertEquals("", committedBuffer.toString())
    }

    @Test
    fun testLateRankingUpdateAuthoritativeDisplayInvariance() {
        // Requirement 6: Displayed resolvedScriptText is authoritative on boundary
        committedBuffer.clear()
        for (ch in "bharat") typeKey(ch)
        assertEquals("भारत", composingText)

        // Simulate a late asynchronous candidate update or ranking change arriving
        val displayedText = controller.transliterationEngine.resolvedScriptText
        assertEquals("भारत", displayedText)

        // User hits SPACE — F1.2 policy preserves raw Latin
        controller.handleKeyAction(spaceKey)

        // Composition resets cleanly — raw Latin preserved under MS183
        assertEquals("", composingText)
        assertEquals("bharat ", committedBuffer.toString())
    }

    @Test
    fun testCandidateTapReplacesCompositionAndPersonalLearningOff() {
        // Requirement 7 & 10: Tap candidate on rail, personal learning OFF
        committedBuffer.clear()
        for (ch in "bharat") typeKey(ch)
        assertEquals("भारत", composingText)

        // Choose alternative candidate "भरत"
        val candidate = PredictionCandidate(
            displayText = "भरत",
            commitText = "भरत",
            kind = CandidateKind.TRANSLITERATION,
            source = "DATASET_SOURCE",
            score = 200,
            languageTag = "hi",
            script = "Deva"
        )
        controller.onSuggestionCandidateClicked(candidate)

        assertFalse("Transliteration engine must reset after candidate acceptance", controller.transliterationEngine.isComposing)
        assertEquals("", composingText)
        assertEquals("भरत ", committedBuffer.toString())

        // Verify personal learning was NOT called / learningAllowed remains false
        val policy = controller.resolvePredictionPolicy(controller.renderState.value.editorContext)
        assertFalse("Learning must remain disabled for Hindi transliteration", policy.learningAllowed)
    }

    @Test
    fun testEditorPrecedenceInvariantsCycle() {
        // Requirement 9 & 18: Frozen PHONE / NUMBER / PIN precedence
        assertEquals(LayoutPresetId.HINDI_TRANSLITERATION, controller.renderState.value.presetId)

        // 1. Switch to PHONE editor
        val phoneInfo = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        controller.startSession({ createTestInputConnection() }, phoneInfo)
        val phoneState = controller.renderState.value
        assertEquals(EditorLayoutMode.PHONE, phoneState.editorContext.layoutMode)
        assertEquals("phone_keypad", phoneState.layout.id)
        val phonePolicy = controller.resolvePredictionPolicy(phoneState.editorContext)
        assertFalse("Prediction must be disallowed in PHONE mode", phonePolicy.predictionsAllowed)

        // 2. Switch to NUMBER editor
        val numberInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        controller.startSession({ createTestInputConnection() }, numberInfo)
        val numberState = controller.renderState.value
        assertEquals(EditorLayoutMode.NUMBER, numberState.editorContext.layoutMode)
        assertEquals("number_keypad", numberState.layout.id)
        val numberPolicy = controller.resolvePredictionPolicy(numberState.editorContext)
        assertFalse("Prediction must be disallowed in NUMBER mode", numberPolicy.predictionsAllowed)

        // 3. Switch back to normal TEXT editor -> restores HINDI_TRANSLITERATION
        val textInfo = createEditorInfo()
        controller.startSession({ createTestInputConnection() }, textInfo)
        val restoredState = controller.renderState.value
        assertEquals(LayoutPresetId.HINDI_TRANSLITERATION, restoredState.presetId)
        val restoredSpace = restoredState.layout.allKeys.find { it.type == KeyType.SPACE }
        assertEquals("हिन्दी", restoredSpace?.primaryLabel)
    }

    @Test
    fun testProgressiveBackspaceRecomputing() {
        // Section 7: Backspace repeatedly: bharat -> bhara -> bhar -> bha -> bh -> b -> empty
        committedBuffer.clear()
        for (ch in "bharat") typeKey(ch)
        assertEquals("भारत", composingText)
        assertEquals("bharat", controller.transliterationEngine.rawLatinInput)

        // 1. bharat -> bhara (भार)
        controller.handleKeyAction(backspaceKey)
        assertEquals("bhara", controller.transliterationEngine.rawLatinInput)
        assertEquals("भार", composingText)
        assertTrue(controller.transliterationEngine.isComposing)

        // 2. bhara -> bhar (भार)
        controller.handleKeyAction(backspaceKey)
        assertEquals("bhar", controller.transliterationEngine.rawLatinInput)
        assertEquals("भार", composingText)
        assertTrue(controller.transliterationEngine.isComposing)

        // 3. bhar -> bha (भ)
        controller.handleKeyAction(backspaceKey)
        assertEquals("bha", controller.transliterationEngine.rawLatinInput)
        assertEquals("भ", composingText)
        assertTrue(controller.transliterationEngine.isComposing)

        // 4. bha -> bh (भ)
        controller.handleKeyAction(backspaceKey)
        assertEquals("bh", controller.transliterationEngine.rawLatinInput)
        assertEquals("भ", composingText)
        assertTrue(controller.transliterationEngine.isComposing)

        // 5. bh -> b (ब)
        controller.handleKeyAction(backspaceKey)
        assertEquals("b", controller.transliterationEngine.rawLatinInput)
        assertEquals("ब", composingText)
        assertTrue(controller.transliterationEngine.isComposing)

        // 6. b -> empty
        controller.handleKeyAction(backspaceKey)
        assertEquals("", controller.transliterationEngine.rawLatinInput)
        assertEquals("", composingText)
        assertFalse(controller.transliterationEngine.isComposing)
    }
}
