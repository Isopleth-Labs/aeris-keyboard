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
import com.aeris.core.model.prediction.SuggestionState
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.LayerType
import com.aeris.core.model.session.ShiftState
import org.junit.After
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class ItransBenchmarkTypingTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val sessionScope = CoroutineScope(dispatcher)

    private lateinit var controller: InputSessionController

    // Simulated editor state: committed text + active composing text
    private var committedBuffer = StringBuilder()
    private var composingText = ""

    private val fullText: String get() = committedBuffer.toString() + composingText

    private val globeKey = CompiledKey(
        id = KeyId("key_globe"),
        type = KeyType.LANGUAGE_SWITCH,
        primaryLabel = "🌐",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private val spaceKey = CompiledKey(
        id = KeyId("key_space"),
        type = KeyType.SPACE,
        primaryLabel = "हिन्दी (Phonetic)",
        commitText = " ",
        visualBounds = AerisRect(0f, 0f, 100f, 40f),
        touchBounds = AerisRect(0f, 0f, 100f, 40f)
    )

    private val backspaceKey = CompiledKey(
        id = KeyId("key_backspace"),
        type = KeyType.BACKSPACE,
        primaryLabel = "⌫",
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

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        committedBuffer.clear()
        composingText = ""
        RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_PHONETIC_ITRANS)
        controller = InputSessionController(context = null, coroutineScope = sessionScope, mainDispatcher = dispatcher)
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        controller.handleKeyAction(globeKey) // Switch to Hindi (Phonetic ITRANS)
    }

    @After
    fun tearDown() {
        controller.finishSession()
        sessionScope.cancel()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    private fun resetTestSession() {
        committedBuffer.clear()
        composingText = ""
        controller.finishSession()
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        if (controller.renderState.value.presetId != LayoutPresetId.HINDI_PHONETIC_ITRANS) {
            controller.handleKeyAction(globeKey)
        }
    }

    private fun typeKey(char: Char) {
        val key = CompiledKey(
            id = KeyId("test_key_$char"),
            type = KeyType.CHARACTER,
            primaryLabel = char.toString(),
            commitText = char.toString(),
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
        // If typing an uppercase character, simulate user Shift only if currently OFF
        if (char.isUpperCase() && controller.renderState.value.shiftState == ShiftState.OFF) {
            val shiftKey = CompiledKey(
                id = KeyId("key_shift"),
                type = KeyType.SHIFT,
                primaryLabel = "⇧",
                visualBounds = AerisRect(0f, 0f, 40f, 40f),
                touchBounds = AerisRect(0f, 0f, 40f, 40f)
            )
            controller.handleKeyAction(shiftKey)
        }
        controller.handleKeyAction(key)
    }

    private fun typeWordAndSpace(phoneticSequence: String) {
        for (ch in phoneticSequence) {
            typeKey(ch)
        }
        controller.handleKeyAction(spaceKey)
    }

    private fun assertWordComposition(keystrokes: String, expectedWordWithSpace: String) {
        committedBuffer.clear()
        composingText = ""
        controller.finishSession()
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        if (controller.renderState.value.presetId != LayoutPresetId.HINDI_PHONETIC_ITRANS) {
            controller.handleKeyAction(globeKey)
        }
        assertEquals(LayoutPresetId.HINDI_PHONETIC_ITRANS, controller.renderState.value.presetId)
        typeWordAndSpace(keystrokes)
        assertEquals(
            "Typing '$keystrokes + SPACE' must commit '$expectedWordWithSpace'",
            expectedWordWithSpace,
            fullText
        )
    }

    @Test
    fun testCoreBenchmarkWordsThroughInputSessionController() {
        // 1. भारत (Double 'a' for AA matra)
        assertWordComposition("bhaarat", "भारत ")

        // 2. भाषा (Capital S for retroflex Sha)
        assertWordComposition("bhaaShaa", "भाषा ")

        // 3. हिन्दी
        assertWordComposition("hindii", "हिन्दी ")

        // 4. नमस्ते
        assertWordComposition("namaste", "नमस्ते ")

        // 5. समय
        assertWordComposition("samay", "समय ")

        // 6. कर्म
        assertWordComposition("karma", "कर्म ")

        // 7. प्रश्न
        assertWordComposition("prashna", "प्रश्न ")

        // 8. क्षेत्र
        assertWordComposition("kSetra", "क्षेत्र ")

        // 9. ज्ञान
        assertWordComposition("j~naan", "ज्ञान ")

        // 10. श्रद्धा
        assertWordComposition("shraddhaa", "श्रद्धा ")

        // 11. हूँ
        assertWordComposition("huuMM", "हूँ ")

        // 12. दुःख
        assertWordComposition("duHkha", "दुःख ")

        // 13. क़ (Nukta k)
        assertWordComposition(".ka", "क़ ")

        // 14. फ़ (Nukta f)
        assertWordComposition(".fa", "फ़ ")

        // 15. ज़ (Nukta j)
        assertWordComposition(".ja", "ज़ ")

        // 16. ड़ (Nukta D)
        assertWordComposition(".Da", "ड़ ")

        // 17. ढ़ (Nukta Dh)
        assertWordComposition(".Dha", "ढ़ ")
    }

    @Test
    fun testReversibleBackspaceUndoThroughInputSessionController() {
        committedBuffer.clear()
        composingText = ""

        // Type 'k' -> 'क्' in composing span
        typeKey('k')
        assertEquals("क्", composingText)
        assertEquals("", committedBuffer.toString())

        // Type 'h' -> 'ख्' in composing span
        typeKey('h')
        assertEquals("ख्", composingText)

        // Type 'a' -> 'ख' in composing span
        typeKey('a')
        assertEquals("ख", composingText)

        // Backspace once -> reverts 'ख' back to 'ख्'
        controller.handleKeyAction(backspaceKey)
        assertEquals("ख्", composingText)

        // Backspace twice -> reverts 'ख्' back to 'क्'
        controller.handleKeyAction(backspaceKey)
        assertEquals("क्", composingText)

        // Backspace thrice -> composition cleared
        controller.handleKeyAction(backspaceKey)
        assertEquals("", composingText)
        assertEquals("", fullText)
    }

    @Test
    fun toolsFinishItransBeforeInserting() {
        "bhaarat".forEach { typeKey(it) }
        controller.commitEmoji("🙂")
        assertEquals("भारत🙂", committedBuffer.toString())
        assertEquals("", composingText)
        "bhaarat".forEach { typeKey(it) }
        controller.commitClipboardText("ok")
        assertEquals("भारत🙂भारतok", committedBuffer.toString())
        assertEquals("", composingText)
    }

    @Test
    fun testNoDuplicateTextOnWordBoundaryCommit() {
        committedBuffer.clear()
        composingText = ""

        // Type "bhaarat"
        for (ch in "bhaarat") {
            typeKey(ch)
        }
        // Before space, text is in composing span with pending virama
        assertEquals("भारत्", composingText)
        assertEquals("", committedBuffer.toString())

        // Commit with SPACE
        controller.handleKeyAction(spaceKey)

        // Composing span must be empty, exactly "भारत " committed (no duplicate text)
        assertEquals("", composingText)
        assertEquals("भारत ", committedBuffer.toString())
    }

    @Test
    fun testCompleteBoundaryMatrix() {
        val enterKey = CompiledKey(
            id = KeyId("key_enter"),
            type = KeyType.ENTER,
            primaryLabel = "↵",
            commitText = "\n",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )

        // 1. SPACE boundary
        committedBuffer.clear()
        composingText = ""
        for (ch in "bhaarat") typeKey(ch)
        assertTrue(controller.hindiItransResolver.isComposing)
        assertEquals("भारत्", composingText)
        controller.handleKeyAction(spaceKey)
        assertFalse("Resolver must not be composing after SPACE", controller.hindiItransResolver.isComposing)
        assertEquals(0, controller.hindiItransResolver.tokenCount)
        assertEquals("", composingText)
        assertEquals("भारत ", committedBuffer.toString())

        // 2. PUNCTUATION boundary (literal dot)
        committedBuffer.clear()
        composingText = ""
        for (ch in "namaste") typeKey(ch)
        assertTrue(controller.hindiItransResolver.isComposing)
        val periodKey = CompiledKey(
            id = KeyId("key_period"),
            type = KeyType.CHARACTER,
            primaryLabel = ".",
            commitText = ".",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
        // Two dots -> Devanagari danda '।'
        controller.handleKeyAction(periodKey)
        controller.handleKeyAction(periodKey)
        controller.handleKeyAction(spaceKey)
        assertFalse(controller.hindiItransResolver.isComposing)
        assertEquals("", composingText)
        assertEquals("नमस्ते। ", committedBuffer.toString())

        // 3. ENTER boundary
        committedBuffer.clear()
        composingText = ""
        for (ch in "samay") typeKey(ch)
        assertTrue(controller.hindiItransResolver.isComposing)
        controller.handleKeyAction(enterKey)
        assertFalse("Resolver must not be composing after ENTER", controller.hindiItransResolver.isComposing)
        assertEquals(0, controller.hindiItransResolver.tokenCount)
        assertEquals("", composingText)
        assertEquals("समय\n", committedBuffer.toString())

        // 4. CURSOR_MOVE boundary
        committedBuffer.clear()
        composingText = ""
        controller.finishSession()
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        if (controller.renderState.value.presetId != LayoutPresetId.HINDI_PHONETIC_ITRANS) {
            controller.handleKeyAction(globeKey)
        }
        for (ch in "kSetra") typeKey(ch)
        assertTrue(controller.hindiItransResolver.isComposing)
        // External cursor jump (newSelStart != expectedCursorPosition)
        controller.onUpdateSelection(0, 0, 50, 50)
        assertFalse("Resolver must not be composing after CURSOR_MOVE", controller.hindiItransResolver.isComposing)
        assertEquals(0, controller.hindiItransResolver.tokenCount)
        assertFalse(controller.compositionSession.getActiveComposingToken().isComposingActive)

        // 5. SELECTION_CHANGE boundary
        committedBuffer.clear()
        composingText = ""
        controller.finishSession()
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        if (controller.renderState.value.presetId != LayoutPresetId.HINDI_PHONETIC_ITRANS) {
            controller.handleKeyAction(globeKey)
        }
        for (ch in "karma") typeKey(ch)
        assertTrue(controller.hindiItransResolver.isComposing)
        // External selection range (newSelStart != newSelEnd)
        controller.onUpdateSelection(0, 0, 0, 3)
        assertFalse("Resolver must not be composing after SELECTION_CHANGE", controller.hindiItransResolver.isComposing)
        assertEquals(0, controller.hindiItransResolver.tokenCount)
        assertFalse(controller.compositionSession.getActiveComposingToken().isComposingActive)

        // 6. LANGUAGE_SWITCH boundary
        committedBuffer.clear()
        composingText = ""
        for (ch in "bhaarat") typeKey(ch)
        assertTrue(controller.hindiItransResolver.isComposing)
        controller.handleKeyAction(globeKey) // Switch to English
        assertFalse("Resolver must not be composing after LANGUAGE_SWITCH", controller.hindiItransResolver.isComposing)
        assertEquals(0, controller.hindiItransResolver.tokenCount)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)

        // Switch back to Hindi
        controller.handleKeyAction(globeKey)
        assertEquals(LayoutPresetId.HINDI_PHONETIC_ITRANS, controller.renderState.value.presetId)

        // 7. EDITOR_SWITCH boundary
        committedBuffer.clear()
        composingText = ""
        for (ch in "bhaarat") typeKey(ch)
        assertTrue(controller.hindiItransResolver.isComposing)
        val phoneInfo = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        controller.startSession({ createTestInputConnection() }, phoneInfo)
        assertFalse("Resolver must not be composing after EDITOR_SWITCH", controller.hindiItransResolver.isComposing)
        assertEquals(0, controller.hindiItransResolver.tokenCount)

        // Restore text session
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        if (controller.renderState.value.presetId != LayoutPresetId.HINDI_PHONETIC_ITRANS) {
            controller.handleKeyAction(globeKey)
        }

        // 8. CANDIDATE_ACCEPTANCE boundary
        committedBuffer.clear()
        composingText = ""
        for (ch in "bhaarat") typeKey(ch)
        assertTrue(controller.hindiItransResolver.isComposing)
        val candidate = com.aeris.core.model.prediction.PredictionCandidate(
            displayText = "भारत",
            commitText = "भारत",
            kind = com.aeris.core.model.prediction.CandidateKind.COMPLETION,
            source = "hindi_lexicon",
            score = 100,
            languageTag = "hi-IN"
        )
        controller.onSuggestionCandidateClicked(candidate)
        assertFalse("Resolver must not be composing after CANDIDATE_ACCEPTANCE", controller.hindiItransResolver.isComposing)
        assertEquals(0, controller.hindiItransResolver.tokenCount)
        assertEquals("", composingText)
        assertEquals("भारत ", committedBuffer.toString())
    }

    @Test
    fun testCandidateAcceptancePhoneticIsolation() {
        committedBuffer.clear()
        composingText = ""

        // 1. Type phonetic sequence "bhaarat"
        for (ch in "bhaarat") {
            typeKey(ch)
        }
        // Resolves to Devanagari in composing span
        assertEquals("भारत्", composingText)

        // CompositionSession active composition MUST be Devanagari, NEVER Latin "bhaarat"
        val activeToken = controller.compositionSession.getActiveComposingToken()
        assertEquals("भारत्", activeToken.text)
        assertFalse("Active composition must NEVER contain Latin characters", activeToken.text.contains(Regex("[a-zA-Z]")))

        // 2. Accept candidate "भारत"
        val candidate = com.aeris.core.model.prediction.PredictionCandidate(
            displayText = "भारत",
            commitText = "भारत",
            kind = com.aeris.core.model.prediction.CandidateKind.COMPLETION,
            source = "hindi_lexicon",
            score = 250,
            languageTag = "hi-IN"
        )
        controller.onSuggestionCandidateClicked(candidate)

        // 3. Composing span must be replaced exactly once with trailing space
        assertEquals("", composingText)
        assertEquals("भारत ", committedBuffer.toString())

        // 4. Token buffer cleared and resolver reset
        assertFalse(controller.hindiItransResolver.isComposing)
        assertEquals(0, controller.hindiItransResolver.tokenCount)

        // 5. Subsequent typing starts completely fresh (no stale token)
        typeKey('k')
        assertEquals("क्", composingText)
        assertEquals("भारत ", committedBuffer.toString())
        assertEquals("भारत क्", fullText)
    }

    @Test
    fun testGate4ShiftPhysicalBehavior() {
        committedBuffer.clear()
        composingText = ""

        // 1. t vs T (त vs ट)
        typeKey('t')
        assertEquals("त्", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("त ", fullText)

        committedBuffer.clear()
        composingText = ""
        typeKey('T')
        assertEquals("ट्", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("ट ", fullText)

        // 2. d vs D (द vs ड)
        committedBuffer.clear()
        composingText = ""
        typeKey('d')
        assertEquals("द्", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("द ", fullText)

        committedBuffer.clear()
        composingText = ""
        typeKey('D')
        assertEquals("ड्", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("ड ", fullText)

        // 3. s vs S (स vs ष)
        committedBuffer.clear()
        composingText = ""
        typeKey('s')
        assertEquals("स्", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("स ", fullText)

        committedBuffer.clear()
        composingText = ""
        typeKey('S')
        assertEquals("ष्", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("ष ", fullText)

        // 4. r vs R (र vs र्‍)
        committedBuffer.clear()
        composingText = ""
        typeKey('r')
        assertEquals("र्", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("र ", fullText)

        committedBuffer.clear()
        composingText = ""
        typeKey('R')
        assertEquals("र्\u200D", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("र्\u200D ", fullText)

        // 5. n vs N (न vs ण)
        committedBuffer.clear()
        composingText = ""
        typeKey('n')
        assertEquals("न्", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("न ", fullText)

        committedBuffer.clear()
        composingText = ""
        typeKey('N')
        assertEquals("ण्", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("ण ", fullText)

        // 6. Intentional one-shot Shift returns to lower state after one semantic ITRANS token
        controller.setShiftState(ShiftState.SHIFTED)
        assertEquals(ShiftState.SHIFTED, controller.renderState.value.shiftState)
        typeKey('T')
        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)

        // 7. Caps Lock behavior: double-tap shift -> CAPS_LOCKED -> stays CAPS_LOCKED until Shift pressed again
        controller.setShiftState(ShiftState.CAPS_LOCKED)
        assertEquals(ShiftState.CAPS_LOCKED, controller.renderState.value.shiftState)
        typeKey('T')
        assertEquals(ShiftState.CAPS_LOCKED, controller.renderState.value.shiftState)
        typeKey('D')
        assertEquals(ShiftState.CAPS_LOCKED, controller.renderState.value.shiftState)
        val shiftKey = CompiledKey(
            id = KeyId("key_shift"),
            type = KeyType.SHIFT,
            primaryLabel = "⇧",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
        controller.handleKeyAction(shiftKey)
        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)

        // 8. Sentence-start auto-capitalization does NOT mutate phonetic input
        controller.finishSession()
        controller.startSession(
            { createTestInputConnection() },
            createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        )
        if (controller.renderState.value.presetId != LayoutPresetId.HINDI_PHONETIC_ITRANS) {
            controller.handleKeyAction(globeKey)
        }
        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)
    }

    @Test
    fun testGate5DotPrefixAndLiteralPunctuation() {
        // Nukta consonants
        assertWordComposition(".ka", "क़ ")
        assertWordComposition(".kha", "ख़ ")
        assertWordComposition(".ga", "ग़ ")
        assertWordComposition(".ja", "ज़ ")
        assertWordComposition(".Da", "ड़ ")
        assertWordComposition(".Dha", "ढ़ ")
        assertWordComposition(".fa", "फ़ ")

        // Literal punctuation: . + SPACE
        resetTestSession()
        typeKey('.')
        controller.handleKeyAction(spaceKey)
        assertEquals(". ", fullText)

        // Literal punctuation: . + comma
        resetTestSession()
        typeKey('.')
        val commaKey = CompiledKey(
            id = KeyId("key_comma"),
            type = KeyType.CHARACTER,
            primaryLabel = ",",
            commitText = ",",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
        controller.handleKeyAction(commaKey)
        assertEquals(".,", fullText)

        // Literal punctuation: . + invalid continuation (e.g. '1' -> Devanagari digit 1)
        resetTestSession()
        typeKey('.')
        typeKey('1')
        assertEquals(".१", fullText)

        // Literal punctuation: word + . + SPACE
        resetTestSession()
        for (ch in "hello.") {
            typeKey(ch)
        }
        controller.handleKeyAction(spaceKey)
        assertTrue(fullText.contains("."))

        resetTestSession()
        for (ch in "bhaarat.") {
            typeKey(ch)
        }
        controller.handleKeyAction(spaceKey)
        assertEquals("भारत. ", fullText)

        // On ?123 layer: period always commits literally
        val symSwitchKey = CompiledKey(
            id = KeyId("key_sym"),
            type = KeyType.SYMBOL_SWITCH,
            primaryLabel = "?123",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
        controller.handleKeyAction(symSwitchKey)
        assertTrue(controller.renderState.value.layerType.isSymbols)

        committedBuffer.clear()
        composingText = ""
        val periodKey = CompiledKey(
            id = KeyId("key_period"),
            type = KeyType.CHARACTER,
            primaryLabel = ".",
            commitText = ".",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
        controller.handleKeyAction(periodKey)
        assertEquals(".", fullText)
        assertEquals("", composingText)

        // Return to alpha lower layer
        controller.handleKeyAction(symSwitchKey)
        assertFalse(controller.renderState.value.layerType.isSymbols)
    }

    @Test
    fun testGate6PhysicalIntermediateComposition() {
        // 1. k -> ka -> kaa
        committedBuffer.clear()
        composingText = ""
        typeKey('k')
        assertEquals("क्", composingText)
        typeKey('a')
        assertEquals("क", composingText)
        typeKey('a')
        assertEquals("का", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("का ", fullText)

        // 2. k -> kh -> kha
        committedBuffer.clear()
        composingText = ""
        typeKey('k')
        assertEquals("क्", composingText)
        typeKey('h')
        assertEquals("ख्", composingText)
        typeKey('a')
        assertEquals("ख", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("ख ", fullText)

        // 3. s -> sh -> shr
        committedBuffer.clear()
        composingText = ""
        typeKey('s')
        assertEquals("स्", composingText)
        typeKey('h')
        assertEquals("श्", composingText)
        typeKey('r')
        assertEquals("श्र्", composingText)
        typeKey('a')
        assertEquals("श्र", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("श्र ", fullText)

        // 4. j -> j~ -> j~n -> j~naa
        committedBuffer.clear()
        composingText = ""
        typeKey('j')
        assertEquals("ज्", composingText)
        typeKey('~')
        assertEquals("ज्~", composingText)
        typeKey('n')
        assertEquals("ज्ञ्", composingText)
        typeKey('a')
        assertEquals("ज्ञ", composingText)
        typeKey('a')
        assertEquals("ज्ञा", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("ज्ञा ", fullText)

        // 5. . -> .D -> .Dh -> .Dha
        committedBuffer.clear()
        composingText = ""
        typeKey('.')
        assertEquals(".", composingText)
        typeKey('D')
        assertEquals("ड़्", composingText)
        typeKey('h')
        assertEquals("ढ़्", composingText)
        typeKey('a')
        assertEquals("ढ़", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("ढ़ ", fullText)

        // 6. k -> kS -> kSe
        committedBuffer.clear()
        composingText = ""
        typeKey('k')
        assertEquals("क्", composingText)
        typeKey('S')
        assertEquals("क्ष्", composingText)
        typeKey('e')
        assertEquals("क्षे", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("क्षे ", fullText)
    }

    @Test
    fun testGate7Authoritative17BenchmarkCodePoints() {
        val benchmarks = listOf(
            Triple("bhaarat", "भारत ", "\u092D\u093E\u0930\u0924 "),
            Triple("bhaaShaa", "भाषा ", "\u092D\u093E\u0937\u093E "),
            Triple("hindii", "हिन्दी ", "\u0939\u093F\u0928\u094D\u0926\u0940 "),
            Triple("namaste", "नमस्ते ", "\u0928\u092E\u0938\u094D\u0924\u0947 "),
            Triple("samay", "समय ", "\u0938\u092E\u092F "),
            Triple("karma", "कर्म ", "\u0915\u0930\u094D\u092E "),
            Triple("prashna", "प्रश्न ", "\u092A\u094D\u0930\u0936\u094D\u0928 "),
            Triple("kSetra", "क्षेत्र ", "\u0915\u094D\u0937\u0947\u0924\u094D\u0930 "),
            Triple("j~naan", "ज्ञान ", "\u091C\u094D\u091E\u093E\u0928 "),
            Triple("shraddhaa", "श्रद्धा ", "\u0936\u094D\u0930\u0926\u094D\u0927\u093E "),
            Triple("huuMM", "हूँ ", "\u0939\u0942\u0901 "),
            Triple("duHkha", "दुःख ", "\u0926\u0941\u0903\u0916 "),
            Triple(".ka", "क़ ", "\u0915\u093C "),
            Triple(".fa", "फ़ ", "\u092B\u093C "),
            Triple(".ja", "ज़ ", "\u091C\u093C "),
            Triple(".Da", "ड़ ", "\u0921\u093C "),
            Triple(".Dha", "ढ़ ", "\u0922\u093C ")
        )

        for ((input, expectedString, expectedCodePoints) in benchmarks) {
            committedBuffer.clear()
            composingText = ""
            for (ch in input) {
                typeKey(ch)
            }
            controller.handleKeyAction(spaceKey)
            assertEquals("Word '$input' must match expected string", expectedString, fullText)
            assertEquals("Word '$input' must match exact Unicode code points", expectedCodePoints, fullText)
        }
    }

    @Test
    fun testGate8EditorPrecedenceCycle() {
        // Initial state: HINDI_PHONETIC_ITRANS in TEXT field
        assertEquals(LayoutPresetId.HINDI_PHONETIC_ITRANS, controller.renderState.value.presetId)
        assertEquals("हिन्दी (Phonetic)", controller.renderState.value.layout.allKeys.firstOrNull { it.type == KeyType.SPACE }?.primaryLabel)

        // 1. Transition to PHONE field
        controller.startSession(
            { createTestInputConnection() },
            createEditorInfo(InputType.TYPE_CLASS_PHONE)
        )
        assertEquals(EditorLayoutMode.PHONE, controller.renderState.value.editorContext.layoutMode)
        assertEquals(SuggestionState.Idle, controller.renderState.value.suggestionState)
        assertFalse(controller.resolvePredictionPolicy(controller.renderState.value.editorContext).predictionsAllowed)

        // Language switch attempt MUST be ignored in PHONE
        controller.handleKeyAction(globeKey)
        assertEquals(EditorLayoutMode.PHONE, controller.renderState.value.editorContext.layoutMode)

        // 2. Transition to NUMBER field
        controller.startSession(
            { createTestInputConnection() },
            createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        )
        assertEquals(EditorLayoutMode.NUMBER, controller.renderState.value.editorContext.layoutMode)
        assertEquals(SuggestionState.Idle, controller.renderState.value.suggestionState)
        assertFalse(controller.resolvePredictionPolicy(controller.renderState.value.editorContext).predictionsAllowed)

        // 3. Transition to NUMERIC PASSWORD (PIN)
        controller.startSession(
            { createTestInputConnection() },
            createEditorInfo(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        )
        assertEquals(EditorLayoutMode.NUMBER, controller.renderState.value.editorContext.layoutMode)
        assertTrue(controller.renderState.value.editorContext.isSensitive)
        assertEquals(SuggestionState.Idle, controller.renderState.value.suggestionState)
        assertFalse(controller.resolvePredictionPolicy(controller.renderState.value.editorContext).predictionsAllowed)

        // 4. Return to normal TEXT field -> restores HINDI_PHONETIC_ITRANS
        controller.startSession(
            { createTestInputConnection() },
            createEditorInfo(InputType.TYPE_CLASS_TEXT)
        )
        assertEquals(LayoutPresetId.HINDI_PHONETIC_ITRANS, controller.renderState.value.presetId)
        assertEquals("हिन्दी (Phonetic)", controller.renderState.value.layout.allKeys.firstOrNull { it.type == KeyType.SPACE }?.primaryLabel)
    }
}
