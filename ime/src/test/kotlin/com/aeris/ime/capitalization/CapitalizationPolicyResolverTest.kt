package com.aeris.ime.capitalization

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.capitalization.CapitalizationPolicyResolver
import com.aeris.core.model.capitalization.ManualShiftState
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.CapitalizationFlags
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.InputClass
import com.aeris.core.model.session.InputVariation
import com.aeris.core.model.session.LayerType
import com.aeris.core.model.session.ShiftState
import com.aeris.engine.gesture.GestureAction
import com.aeris.ime.parser.EditorContextParser
import com.aeris.ime.session.InputSessionController
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

class CapitalizationPolicyResolverTest {

    private val committedBuffer = StringBuilder()
    private var composingText = ""
    private var lastQueriedReqModes = 0
    private var queryCount = 0

    private var cursorPosition = 0

    private val fullText: String
        get() = committedBuffer.toString() + composingText

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        committedBuffer.clear()
        composingText = ""
        cursorPosition = 0
        lastQueriedReqModes = 0
        queryCount = 0
    }

    private fun makeKey(label: String, type: KeyType = KeyType.CHARACTER, commitText: String? = label): CompiledKey {
        return CompiledKey(
            id = KeyId("key_$label"),
            type = type,
            primaryLabel = label,
            commitText = commitText,
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
    }

    private val shiftKey = makeKey("⇧", KeyType.SHIFT, commitText = null)
    private val spaceKey = makeKey(" ", KeyType.SPACE, commitText = " ")
    private val backspaceKey = makeKey("⌫", KeyType.BACKSPACE, commitText = null)
    private val enterKey = makeKey("↵", KeyType.ENTER, commitText = "\n")
    private val globeKey = makeKey("🌐", KeyType.LANGUAGE_SWITCH, commitText = null)

    private fun createTestInputConnection(
        capsModeProvider: ((reqModes: Int, textBeforeCursor: String) -> Int)? = null
    ): InputConnection {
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
                        cursorPosition = committedBuffer.length
                        composingText = ""
                    }
                    true
                }
                "commitText" -> {
                    val text = args[0] as CharSequence
                    composingText = ""
                    committedBuffer.append(text)
                    cursorPosition = committedBuffer.length
                    true
                }
                "deleteSurroundingText" -> {
                    val before = args[0] as Int
                    val deleteLen = before.coerceAtMost(committedBuffer.length)
                    if (deleteLen > 0) {
                        committedBuffer.delete(committedBuffer.length - deleteLen, committedBuffer.length)
                    }
                    cursorPosition = committedBuffer.length
                    true
                }
                "getTextBeforeCursor" -> {
                    val n = args[0] as Int
                    val current = if (cursorPosition in 0..committedBuffer.length) {
                        committedBuffer.substring(0, cursorPosition)
                    } else fullText
                    val start = (current.length - n).coerceAtLeast(0)
                    current.substring(start)
                }
                "getCursorCapsMode" -> {
                    val req = args[0] as Int
                    lastQueriedReqModes = req
                    queryCount++
                    val textBeforeCursor = if (cursorPosition in 0..committedBuffer.length) {
                        committedBuffer.substring(0, cursorPosition)
                    } else fullText

                    if (capsModeProvider != null) {
                        capsModeProvider(req, textBeforeCursor)
                    } else {
                        // Standard Android TextUtils behavior simulation
                        var result = 0
                        if ((req and CapitalizationPolicyResolver.ANDROID_CAP_MODE_CHARACTERS) != 0) {
                            result = result or CapitalizationPolicyResolver.ANDROID_CAP_MODE_CHARACTERS
                        }
                        if ((req and CapitalizationPolicyResolver.ANDROID_CAP_MODE_WORDS) != 0) {
                            if (textBeforeCursor.isEmpty() || textBeforeCursor.last().isWhitespace()) {
                                result = result or CapitalizationPolicyResolver.ANDROID_CAP_MODE_WORDS
                            }
                        }
                        if ((req and CapitalizationPolicyResolver.ANDROID_CAP_MODE_SENTENCES) != 0) {
                            if (CapitalizationPolicyResolver.isSentenceStartFallback(textBeforeCursor)) {
                                result = result or CapitalizationPolicyResolver.ANDROID_CAP_MODE_SENTENCES
                            }
                        }
                        result
                    }
                }
                "beginBatchEdit", "endBatchEdit" -> true
                else -> null
            }
        } as InputConnection
    }

    private fun createEditorInfo(
        inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL
    ): EditorInfo {
        return EditorInfo().apply {
            this.inputType = inputType
            this.initialSelStart = fullText.length
            this.initialSelEnd = fullText.length
            this.packageName = "com.aeris.test"
        }
    }

    // =========================================================================
    // LEVEL 1: PURE RESOLVER TESTS
    // =========================================================================

    @Test
    fun testPureResolverKeypadAndSensitivePrecedence() {
        // 1. Phone layout strictly suppresses all caps
        val phoneContext = EditorContext(
            layoutMode = EditorLayoutMode.PHONE,
            inputClass = InputClass.PHONE,
            capitalizationFlags = CapitalizationFlags(capSentences = true, capWords = true)
        )
        val phoneShift = CapitalizationPolicyResolver.resolveEffectiveShiftState(
            editorContext = phoneContext,
            manualShiftState = ManualShiftState.MANUAL_SHIFTED,
            activeLanguageTag = "en-US",
            cursorCapsMode = CapitalizationPolicyResolver.ANDROID_CAP_MODE_SENTENCES
        )
        assertEquals(ShiftState.OFF, phoneShift)

        // 2. Password layout suppresses auto caps, but honors manual user shift
        val passwordContext = EditorContext(
            layoutMode = EditorLayoutMode.PASSWORD,
            inputClass = InputClass.TEXT,
            variation = InputVariation.PASSWORD,
            isSensitive = true,
            capitalizationFlags = CapitalizationFlags(capSentences = true)
        )
        val passAuto = CapitalizationPolicyResolver.resolveEffectiveShiftState(
            editorContext = passwordContext,
            manualShiftState = ManualShiftState.AUTO,
            activeLanguageTag = "en-US",
            cursorCapsMode = CapitalizationPolicyResolver.ANDROID_CAP_MODE_SENTENCES
        )
        assertEquals(ShiftState.OFF, passAuto)

        val passManual = CapitalizationPolicyResolver.resolveEffectiveShiftState(
            editorContext = passwordContext,
            manualShiftState = ManualShiftState.MANUAL_SHIFTED,
            activeLanguageTag = "en-US",
            cursorCapsMode = 0
        )
        assertEquals(ShiftState.SHIFTED, passManual)

        val passCaps = CapitalizationPolicyResolver.resolveEffectiveShiftState(
            editorContext = passwordContext,
            manualShiftState = ManualShiftState.CAPS_LOCKED,
            activeLanguageTag = "en-US",
            cursorCapsMode = 0
        )
        assertEquals(ShiftState.CAPS_LOCKED, passCaps)
    }

    @Test
    fun testPureResolverManualPrecedenceHierarchy() {
        val normalTextContext = EditorContext(
            layoutMode = EditorLayoutMode.TEXT,
            inputClass = InputClass.TEXT,
            capitalizationFlags = CapitalizationFlags(capSentences = true)
        )

        // Manual CAPS_LOCKED overrides everything (even when cursorCapsMode == 0)
        val capsLockEffective = CapitalizationPolicyResolver.resolveEffectiveShiftState(
            editorContext = normalTextContext,
            manualShiftState = ManualShiftState.CAPS_LOCKED,
            activeLanguageTag = "en-US",
            cursorCapsMode = 0
        )
        assertEquals(ShiftState.CAPS_LOCKED, capsLockEffective)

        // Manual ONE_SHOT_SHIFT overrides auto OFF
        val oneShotEffective = CapitalizationPolicyResolver.resolveEffectiveShiftState(
            editorContext = normalTextContext,
            manualShiftState = ManualShiftState.MANUAL_SHIFTED,
            activeLanguageTag = "en-US",
            cursorCapsMode = 0
        )
        assertEquals(ShiftState.SHIFTED, oneShotEffective)

        // Manual FORCE_LOWERCASE overrides auto SHIFTED
        val forceLowerEffective = CapitalizationPolicyResolver.resolveEffectiveShiftState(
            editorContext = normalTextContext,
            manualShiftState = ManualShiftState.FORCE_LOWERCASE,
            activeLanguageTag = "en-US",
            cursorCapsMode = CapitalizationPolicyResolver.ANDROID_CAP_MODE_SENTENCES
        )
        assertEquals(ShiftState.OFF, forceLowerEffective)
    }

    @Test
    fun testPureResolverCapCharactersYieldsAutoCapCharacters() {
        val capCharsContext = EditorContext(
            layoutMode = EditorLayoutMode.TEXT,
            inputClass = InputClass.TEXT,
            capitalizationFlags = CapitalizationFlags(capCharacters = true)
        )
        val effective = CapitalizationPolicyResolver.resolveEffectiveShiftState(
            editorContext = capCharsContext,
            manualShiftState = ManualShiftState.AUTO,
            activeLanguageTag = "en-US",
            cursorCapsMode = CapitalizationPolicyResolver.ANDROID_CAP_MODE_CHARACTERS
        )
        assertEquals(ShiftState.AUTO_CAP_CHARACTERS, effective)
        assertTrue(effective.isShifted)
        assertFalse(effective.isCapsLocked)
        assertTrue(effective.isAutoCapCharacters)
    }

    // =========================================================================
    // LEVEL 2: EXPLICIT MANDATORY TESTS (FROM USER SPECIFICATION)
    // =========================================================================

    @Test
    fun indicProfileSuppressesEditorAutoCaps() {
        val indicLocales = listOf("hi-IN", "mr-IN", "gu-IN", "pa-IN")
        val context = EditorContext(
            layoutMode = EditorLayoutMode.TEXT,
            inputClass = InputClass.TEXT,
            capitalizationFlags = CapitalizationFlags(capCharacters = true, capWords = true, capSentences = true)
        )

        for (locale in indicLocales) {
            val resolved = CapitalizationPolicyResolver.resolveEffectiveShiftState(
                editorContext = context,
                manualShiftState = ManualShiftState.AUTO,
                activeLanguageTag = locale,
                cursorCapsMode = CapitalizationPolicyResolver.ANDROID_CAP_MODE_SENTENCES or
                        CapitalizationPolicyResolver.ANDROID_CAP_MODE_WORDS or
                        CapitalizationPolicyResolver.ANDROID_CAP_MODE_CHARACTERS
            )
            assertEquals("Locale $locale must suppress automatic caps", ShiftState.OFF, resolved)
        }
    }

    @Test
    fun romanTransliterationSourceIsNotUppercasedByCapSentences() {
        val controller = InputSessionController(context = null)
        val capSentencesInfo = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        )
        controller.startSession({ createTestInputConnection() }, capSentencesInfo)
        controller.switchToLanguage("hi-IN")

        // Language is Indic -> auto-caps must be suppressed (ShiftState.OFF, ALPHA_LOWER)
        val renderState = controller.renderState.value
        assertEquals(ShiftState.OFF, renderState.shiftState)
        assertEquals(LayerType.ALPHA_LOWER, renderState.layerType)

        // Type Latin sequence "namaste"
        val keys = "namaste".map { makeKey(it.toString()) }
        for (k in keys) {
            controller.handleKeyAction(k)
        }

        // Verify transliteration raw Latin input was not forced to uppercase
        assertEquals("namaste", controller.rawLatinInput)
        assertFalse("Roman transliteration source must remain lowercase", controller.rawLatinInput.contains("N"))
    }

    @Test
    fun autoCapCharactersIsNotPersistedAsManualCapsLock() {
        // 1. Semantic invariants
        val state = ShiftState.AUTO_CAP_CHARACTERS
        assertTrue(state.isShifted)
        assertFalse(state.isCapsLocked)
        assertTrue(state.isAutoCapCharacters)

        // 2. Serialization roundtrip distinctly separates AUTO_CAP_CHARACTERS from CAPS_LOCKED
        val serialized = Json.encodeToString(ShiftState.serializer(), state)
        assertEquals("\"AUTO_CAP_CHARACTERS\"", serialized)
        assertNotEquals("\"CAPS_LOCKED\"", serialized)

        val deserialized = Json.decodeFromString(ShiftState.serializer(), serialized)
        assertEquals(ShiftState.AUTO_CAP_CHARACTERS, deserialized)
        assertFalse(deserialized.isCapsLocked)

        // 3. ManualShiftState enum does not contain AUTO_CAP_CHARACTERS
        val manualNames = ManualShiftState.values().map { it.name }
        assertFalse(manualNames.contains("AUTO_CAP_CHARACTERS"))

        // 4. In a CAP_CHARACTERS editor session, manualShiftState remains AUTO
        val controller = InputSessionController(context = null)
        val capCharsInfo = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        )
        controller.startSession({ createTestInputConnection() }, capCharsInfo)
        assertEquals(ManualShiftState.AUTO, controller.manualShiftState)
        assertEquals(ShiftState.AUTO_CAP_CHARACTERS, controller.renderState.value.shiftState)
    }

    @Test
    fun manualOneShotNotConsumedBySpaceOrLanguageSwitch() {
        val controller = InputSessionController(context = null)
        val normalTextInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT)
        controller.startSession({ createTestInputConnection() }, normalTextInfo)

        // Initially OFF
        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)
        assertEquals(ManualShiftState.AUTO, controller.manualShiftState)

        // User taps Shift once -> MANUAL_SHIFTED
        controller.handleKeyAction(shiftKey)
        assertEquals(ManualShiftState.MANUAL_SHIFTED, controller.manualShiftState)
        assertEquals(ShiftState.SHIFTED, controller.renderState.value.shiftState)

        // 1. Space commit must NOT consume manual one-shot state
        controller.handleKeyAction(spaceKey)
        assertEquals(ManualShiftState.MANUAL_SHIFTED, controller.manualShiftState)
        assertEquals(ShiftState.SHIFTED, controller.renderState.value.shiftState)

        // 2. Language switch must NOT consume manual one-shot state
        controller.switchToLanguage("hi-IN")
        assertEquals(ManualShiftState.MANUAL_SHIFTED, controller.manualShiftState)

        controller.switchToLanguage("en-US")
        assertEquals(ManualShiftState.MANUAL_SHIFTED, controller.manualShiftState)
        assertEquals(ShiftState.SHIFTED, controller.renderState.value.shiftState)

        // 3. Alphabetic character commit consumes one-shot state exactly once
        controller.handleKeyAction(makeKey("A"))
        assertEquals(ManualShiftState.AUTO, controller.manualShiftState)
        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)
    }

    @Test
    fun cursorCapsModeRequeriedAfterBackspace() {
        val controller = InputSessionController(context = null)
        val capSentencesInfo = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        )
        controller.startSession({ createTestInputConnection() }, capSentencesInfo)

        // Empty field -> cursorCapsMode returned SENTENCES -> SHIFTED
        assertEquals(ShiftState.SHIFTED, controller.renderState.value.shiftState)

        // Type 'H' -> character committed, cursor is now at "H"
        controller.handleKeyAction(makeKey("H"))
        // After typing letter 'H', query at cursor returns 0 -> ShiftState becomes OFF
        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)

        // Reset query counter to verify backspace re-querying
        queryCount = 0

        // Execute canonical backspace -> deletes "H", cursor returns to position 0
        controller.handleKeyAction(backspaceKey)

        // InputConnection.getCursorCapsMode must have been queried after backspace
        assertTrue("getCursorCapsMode must be re-queried after backspace", queryCount > 0)
        // Position 0 is sentence start -> ShiftState returns to SHIFTED
        assertEquals(ShiftState.SHIFTED, controller.renderState.value.shiftState)
    }

    @Test
    fun cursorCapsModeRequeriedAfterSelectionChange() {
        val controller = InputSessionController(context = null)
        val capSentencesInfo = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        )
        controller.startSession({ createTestInputConnection() }, capSentencesInfo)

        // Populate editor with "Hello world" via typing
        "Hello world".forEach {
            controller.handleKeyAction(makeKey(it.toString()))
        }
        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)

        // Simulate external selection change / tap moving cursor to index 0 (start of sentence)
        queryCount = 0
        cursorPosition = 0
        controller.onUpdateSelection(oldSelStart = 11, oldSelEnd = 11, newSelStart = 0, newSelEnd = 0)

        assertTrue("getCursorCapsMode must be re-queried after selection change", queryCount > 0)
        // At position 0, Android cursor caps returns SENTENCES -> SHIFTED
        assertEquals(ShiftState.SHIFTED, controller.renderState.value.shiftState)
    }

    @Test
    fun editorReplacementDoesNotLeakAutomaticOrManualOneShotState() {
        val controller = InputSessionController(context = null)

        // Session 1: Editor with CAP_CHARACTERS and user double-tapped Shift to CAPS_LOCKED
        val capCharsInfo = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        )
        controller.startSession({ createTestInputConnection() }, capCharsInfo)
        controller.setShiftState(ShiftState.CAPS_LOCKED)
        assertEquals(ManualShiftState.CAPS_LOCKED, controller.manualShiftState)
        assertEquals(ShiftState.CAPS_LOCKED, controller.renderState.value.shiftState)

        // Session 2: Fresh editor with normal text (no caps flags)
        val normalTextInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT)
        controller.startSession({ createTestInputConnection() }, normalTextInfo)

        // All manual and automatic one-shot states must be reset to AUTO / OFF
        assertEquals(ManualShiftState.AUTO, controller.manualShiftState)
        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)
        assertEquals(LayerType.ALPHA_LOWER, controller.renderState.value.layerType)
    }

    // =========================================================================
    // LEVEL 3: SHIFT INTERACTION & UI CONTRACT VALIDATION (INSTRUCTION 7)
    // =========================================================================

    @Test
    fun testAutoSentenceShiftPlusUserShiftTapForcesLowercaseCharacter() {
        val controller = InputSessionController(context = null)
        val capSentencesInfo = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        )
        controller.startSession({ createTestInputConnection() }, capSentencesInfo)

        // Initially auto-shifted to SHIFTED
        assertEquals(ShiftState.SHIFTED, controller.renderState.value.shiftState)
        assertEquals(ManualShiftState.AUTO, controller.manualShiftState)

        // User taps Shift -> forces lowercase for next character
        controller.handleKeyAction(shiftKey)
        assertEquals(ManualShiftState.FORCE_LOWERCASE, controller.manualShiftState)
        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)
        assertEquals(LayerType.ALPHA_LOWER, controller.renderState.value.layerType)

        // Type 'a'
        controller.handleKeyAction(makeKey("a"))
        assertEquals("a", committedBuffer.toString())

        // Forced lowercase consumed -> manualShiftState returns to AUTO
        assertEquals(ManualShiftState.AUTO, controller.manualShiftState)
    }

    @Test
    fun testDisablingManualCapsLockInCapCharactersReturnsToAutoCapCharacters() {
        val controller = InputSessionController(context = null)
        val capCharsInfo = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        )
        controller.startSession({ createTestInputConnection() }, capCharsInfo)
        assertEquals(ShiftState.AUTO_CAP_CHARACTERS, controller.renderState.value.shiftState)

        val layoutShiftKey = controller.renderState.value.layout.allKeys.first { it.type == KeyType.SHIFT }

        // Double-tap Shift engages manual Caps Lock
        controller.handleGestureAction(
            GestureAction.DoubleTapKey(layoutShiftKey.id, KeyType.SHIFT, null)
        )
        assertEquals(ManualShiftState.CAPS_LOCKED, controller.manualShiftState)
        assertEquals(ShiftState.CAPS_LOCKED, controller.renderState.value.shiftState)

        // Tapping Shift disables manual Caps Lock
        controller.handleKeyAction(layoutShiftKey)
        // Disabling manual Caps Lock in CAP_CHARACTERS editor must return to AUTO_CAP_CHARACTERS
        assertEquals(ManualShiftState.AUTO, controller.manualShiftState)
        assertEquals(ShiftState.AUTO_CAP_CHARACTERS, controller.renderState.value.shiftState)
        assertEquals(LayerType.ALPHA_UPPER, controller.renderState.value.layerType)
    }

    @Test
    fun testDoubleSpacePeriodRecomputesShiftState() {
        val controller = InputSessionController(context = null)
        val capSentencesInfo = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        )
        controller.startSession({ createTestInputConnection() }, capSentencesInfo)

        // Type "word "
        controller.handleKeyAction(makeKey("w"))
        controller.handleKeyAction(makeKey("o"))
        controller.handleKeyAction(makeKey("r"))
        controller.handleKeyAction(makeKey("d"))
        controller.handleKeyAction(spaceKey)

        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)

        // Immediate second space within shortcut window triggers double-space period
        Thread.sleep(60)
        controller.handleKeyAction(spaceKey)

        // Buffer now contains "word. " which is a sentence boundary
        assertTrue(committedBuffer.toString().endsWith(". "))
        // Cursor caps mode recomputed -> returns to SHIFTED
        assertEquals(ShiftState.SHIFTED, controller.renderState.value.shiftState)
    }

    @Test
    fun testEnterRecomputesShiftState() {
        val controller = InputSessionController(context = null)
        val capSentencesInfo = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        )
        controller.startSession({ createTestInputConnection() }, capSentencesInfo)

        // Type "text"
        controller.handleKeyAction(makeKey("t"))
        controller.handleKeyAction(makeKey("e"))
        controller.handleKeyAction(makeKey("x"))
        controller.handleKeyAction(makeKey("t"))
        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)

        // Press Enter
        controller.handleKeyAction(enterKey)

        // Newline is sentence boundary -> recomputes to SHIFTED
        assertEquals(ShiftState.SHIFTED, controller.renderState.value.shiftState)
    }
}
