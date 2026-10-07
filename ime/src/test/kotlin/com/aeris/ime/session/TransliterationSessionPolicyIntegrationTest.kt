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
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.core.model.transliteration.TransliterationMode
import com.aeris.core.model.transliteration.TransliterationPolicyReason
import com.aeris.core.model.transliteration.TransliterationResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

class TransliterationSessionPolicyIntegrationTest {

    private lateinit var controller: InputSessionController
    private val committedBuffer = StringBuilder()
    private var composingText = ""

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

    private fun typeChar(ch: Char) {
        val key = CompiledKey(
            id = KeyId("key_$ch"),
            type = KeyType.CHARACTER,
            primaryLabel = ch.toString(),
            commitText = ch.toString(),
            visualBounds = AerisRect(0f, 0f, 10f, 10f),
            touchBounds = AerisRect(0f, 0f, 10f, 10f)
        )
        controller.handleKeyAction(key)
    }

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        controller = InputSessionController()
        committedBuffer.clear()
        composingText = ""
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
    }

    @After
    fun tearDown() {
        controller.finishSession()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @Test
    fun testEnglishOffOrdinaryLatin() {
        // English QWERTY with transliteration toggle OFF
        RuntimeKeyboardConfigStore.setTransliterationEnabled(false)

        val policy = controller.resolveTransliterationPolicy()
        assertFalse(policy.enabled)
        assertNull(policy.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.DISABLED_BY_USER_CONFIG, policy.reason)

        for (ch in "hello") typeChar(ch)
        controller.handleKeyAction(spaceKey)

        assertEquals("hello ", committedBuffer.toString())
        assertFalse(controller.transliterationEngine.isComposing)
    }

    @Test
    fun testEnglishOnHindiTyping() {
        // English QWERTY with transliteration toggle ON + Hindi target
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)

        val policy = controller.resolveTransliterationPolicy()
        assertTrue(policy.enabled)
        assertEquals(TransliterationLanguage.HINDI, policy.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.ENABLED_LOCKED_TARGET, policy.reason)

        for (ch in "mera") typeChar(ch)
        controller.handleKeyAction(spaceKey)
        for (ch in "naam") typeChar(ch)
        controller.handleKeyAction(spaceKey)

        // Under MS183 production policy, Space preserves raw Latin
        assertEquals("mera naam ", committedBuffer.toString())
        assertFalse(controller.transliterationEngine.isComposing)
    }

    @Test
    fun testEnglishOnHindiSwitchOffClearsState() {
        // Start typing with transliteration ON
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)

        for (ch in "mera") typeChar(ch)
        assertTrue(controller.transliterationEngine.isComposing)
        assertEquals("मेरा", composingText)

        // Turn toggle OFF -> atomic finalize and reset
        RuntimeKeyboardConfigStore.setTransliterationEnabled(false)
        controller.finalizeTransliterationAndReset()

        // Under MS183 production policy, raw Latin is preserved on finalize
        assertEquals("mera", committedBuffer.toString())
        assertEquals("", composingText)
        assertFalse(controller.transliterationEngine.isComposing)
        assertEquals("", controller.transliterationEngine.rawLatinInput)

        // Further typing is ordinary Latin
        controller.handleKeyAction(spaceKey)
        for (ch in "test") typeChar(ch)
        controller.handleKeyAction(spaceKey)
        assertEquals("mera test ", committedBuffer.toString())
    }

    @Test
    fun testTargetChangeMarathiFinalizesAndPreventsOldHindiState() {
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)

        for (ch in "mera") typeChar(ch)
        assertTrue(controller.transliterationEngine.isComposing)
        assertEquals("मेरा", composingText)

        val genBefore = controller.transliterationSessionGeneration

        // Target changes to Marathi
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.MARATHI)
        controller.finalizeTransliterationAndReset()

        // 1. "mera" remains finalized and committed (raw Latin preserved under MS183)
        assertEquals("mera", committedBuffer.toString())
        assertEquals("", composingText)
        assertFalse(controller.transliterationEngine.isComposing)
        assertEquals("", controller.transliterationEngine.rawLatinInput)

        // 2. Session generation incremented
        val genAfter = controller.transliterationSessionGeneration
        assertTrue(genAfter > genBefore)

        // 3. Stale Hindi result from previous generation is rejected
        val staleHindiResult = TransliterationResult(
            sessionGeneration = genBefore,
            compositionRevision = 4L,
            requestSequence = 4L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "mera",
            resolvedScriptText = "मेरा_STALE",
            candidateAlternatives = listOf(
                TransliterationCandidate("मेरा_STALE", TransliterationLanguage.HINDI, "Deva", 100, "MODEL_RULE")
            ),
            isComposing = true
        )

        assertFalse(controller.isTransliterationResultValid(staleHindiResult))
        val applied = controller.applyTransliterationResult(staleHindiResult)
        assertFalse("Stale Hindi result must be dropped with zero side effects", applied)

        // Zero UI mutation
        assertEquals("mera", committedBuffer.toString())
        assertEquals("", composingText)
    }

    @Test
    fun testSwitchToNativeLayoutBypassesTransliteration() {
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)

        val nativePresets = listOf(
            LayoutPresetId.HINDI_REMINGTON,
            LayoutPresetId.HINDI_PHONETIC_ITRANS,
            LayoutPresetId.HINDI_ENHANCED_INSCRIPT,
            LayoutPresetId.HINDI_KRUTIDEV_UNICODE,
            LayoutPresetId.HINDI_DEFAULT
        )

        for (preset in nativePresets) {
            val input = com.aeris.core.model.transliteration.TransliterationSessionPolicyInput(
                activeLayoutPreset = preset,
                activeLanguageBinding = "hi-IN",
                editorLayoutMode = EditorLayoutMode.TEXT,
                transliterationEnabled = true,
                transliterationMode = TransliterationMode.LOCKED_LANGUAGE,
                lockedTargetLanguage = TransliterationLanguage.HINDI
            )
            val policy = com.aeris.core.model.transliteration.TransliterationSessionPolicy.resolve(input)
            assertFalse("Native layout $preset must own session and bypass transliteration", policy.enabled)
            assertEquals(TransliterationPolicyReason.NATIVE_LAYOUT_OWNERSHIP, policy.reason)
        }
    }

    @Test
    fun testDedicatedTransliterationPresetRunsRegardlessOfEnglishToggle() {
        // English toggle is OFF
        RuntimeKeyboardConfigStore.setTransliterationEnabled(false)

        val input = com.aeris.core.model.transliteration.TransliterationSessionPolicyInput(
            activeLayoutPreset = LayoutPresetId.HINDI_TRANSLITERATION,
            activeLanguageBinding = "hi-IN",
            editorLayoutMode = EditorLayoutMode.TEXT,
            transliterationEnabled = false,
            transliterationMode = TransliterationMode.LOCKED_LANGUAGE,
            lockedTargetLanguage = TransliterationLanguage.HINDI
        )
        val policy = com.aeris.core.model.transliteration.TransliterationSessionPolicy.resolve(input)
        assertTrue("Dedicated HINDI_TRANSLITERATION preset must run even if English toggle is OFF", policy.enabled)
        assertEquals(TransliterationLanguage.HINDI, policy.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.PRESET_HINDI_TRANSLITERATION, policy.reason)
    }

    @Test
    fun testEditorSuppressionPhoneAndNumericPassword() {
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)

        // 1. PHONE context
        val phoneInfo = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        controller.startSession({ createTestInputConnection() }, phoneInfo)

        val phonePolicy = controller.resolveTransliterationPolicy()
        assertFalse(phonePolicy.enabled)
        assertNull(phonePolicy.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.SUPPRESSED_BY_EDITOR_MODE, phonePolicy.reason)

        // 2. NUMERIC_PASSWORD context
        val numPasswordInfo = createEditorInfo(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        )
        controller.startSession({ createTestInputConnection() }, numPasswordInfo)

        val numPassPolicy = controller.resolveTransliterationPolicy()
        assertFalse(numPassPolicy.enabled)
        assertNull(numPassPolicy.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.SUPPRESSED_BY_EDITOR_MODE, numPassPolicy.reason)
    }

    @Test
    fun testLiveCompositionSurvivesAndroidSelectionCallbacks() {
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)

        // Type 'b' then 'h'
        typeChar('b')
        typeChar('h')
        assertTrue(controller.transliterationEngine.isComposing)
        assertEquals("भ", composingText)

        // Android fires expected selection update corresponding to composing text advance
        controller.onUpdateSelection(0, 0, 1, 1)

        // Composition MUST survive this expected callback!
        assertTrue("Live transliteration composition must survive expected onUpdateSelection callback", controller.transliterationEngine.isComposing)
        assertEquals("bh", controller.transliterationEngine.rawLatinInput)

        // Next character continues existing composition
        typeChar('a')
        typeChar('r')
        assertEquals("भार", composingText)

        // User taps somewhere else (unexpected cursor jump)
        controller.onUpdateSelection(4, 4, 15, 15)

        // Unexpected jump finalizes previous composition and resets
        assertFalse("Transliteration engine must be idle after unexpected cursor jump", controller.transliterationEngine.isComposing)
        assertEquals("", controller.transliterationEngine.rawLatinInput)
        // Under MS183 production policy, raw Latin is preserved on finalize
        assertEquals("bhar", committedBuffer.toString())
    }

    @Test
    fun testLateHindiResultAfterMarathiSwitchZeroUiMutation() {
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)

        val gen = controller.transliterationSessionGeneration

        // User switches target to Marathi
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.MARATHI)
        controller.finalizeTransliterationAndReset()

        // Stale result arrives from older Hindi evaluation
        val staleResult = TransliterationResult(
            sessionGeneration = gen,
            compositionRevision = 1L,
            requestSequence = 1L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "test",
            resolvedScriptText = "टेस्ट",
            candidateAlternatives = emptyList(),
            isComposing = true
        )

        val applied = controller.applyTransliterationResult(staleResult)
        assertFalse(applied)
        assertEquals("", composingText)
        assertEquals("", committedBuffer.toString())
    }
}
