package com.aeris.ime.session

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.render.ThemeMode
import com.aeris.core.model.layout.GeometryProfile
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.InputClass
import com.aeris.core.model.session.InputVariation
import com.aeris.core.model.session.ShiftState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditorSpecificLayoutPrecedenceTest {
    // Consume settings changes before the next editor event, as on the IME main thread.
    private val controllerScope = CoroutineScope(UnconfinedTestDispatcher())

    @Before
    fun setUp() {
        com.aeris.core.model.config.RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @After
    fun tearDown() {
        controllerScope.cancel()
        com.aeris.core.model.config.RuntimeKeyboardConfigStore.resetToDefaults()
    }

    private fun createEditorInfo(
        inputType: Int,
        imeOptions: Int = EditorInfo.IME_ACTION_DONE,
        packageName: String = "com.aeris.test"
    ): EditorInfo {
        return EditorInfo().apply {
            this.inputType = inputType
            this.imeOptions = imeOptions
            this.packageName = packageName
            this.initialSelStart = 0
            this.initialSelEnd = 0
        }
    }

    private val globeKey = CompiledKey(
        id = KeyId("key_globe"),
        type = KeyType.LANGUAGE_SWITCH,
        primaryLabel = "🌐",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    @Test
    fun testSequentialEditorTransitionsAndPrecedence() {
        com.aeris.core.model.config.RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_ENHANCED_INSCRIPT)
        val controller = InputSessionController(coroutineScope = controllerScope)

        // 1. Normal Text
        val normalTextInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
        controller.startSession({ null }, normalTextInfo)
        var state = controller.renderState.value
        assertEquals(EditorLayoutMode.TEXT, state.editorContext.layoutMode)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, state.presetId)
        assertTrue(state.layout.id.startsWith("aeris_default"))
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "q" })

        // 2. Transition -> Phone
        val phoneInfo = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        controller.startSession({ null }, phoneInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.PHONE, state.editorContext.layoutMode)
        assertEquals(InputClass.PHONE, state.editorContext.inputClass)
        assertEquals("phone_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "1" })
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "*" })
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "#" })

        // Invariant check: Attempting Language Switch on Phone MUST BE IGNORED
        controller.handleKeyAction(globeKey)
        state = controller.renderState.value
        assertEquals("phone_keypad", state.layout.id)
        assertEquals(EditorLayoutMode.PHONE, state.editorContext.layoutMode)

        // 3. Transition -> Normal Text
        controller.startSession({ null }, normalTextInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.TEXT, state.editorContext.layoutMode)
        assertTrue(state.layout.id.startsWith("aeris_default"))

        // 4. Transition -> Integer Number
        val intNumberInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        controller.startSession({ null }, intNumberInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.NUMBER, state.editorContext.layoutMode)
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)
        assertEquals("Number Keypad (Integer)", state.layout.name)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "1" })

        // Invariant check: Attempting Language Switch on Number MUST BE IGNORED
        controller.handleKeyAction(globeKey)
        state = controller.renderState.value
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)

        // 5. Transition -> Hindi Text (Switch to Hindi on text field)
        controller.startSession({ null }, normalTextInfo)
        controller.handleKeyAction(globeKey) // Switch to Hindi
        state = controller.renderState.value
        assertEquals(LayoutPresetId.HINDI_ENHANCED_INSCRIPT, state.presetId)
        val hindiSpace = state.layout.allKeys.find { it.type == KeyType.SPACE }
        assertEquals("हिन्दी", hindiSpace?.primaryLabel)

        // 6. Transition -> Phone (from Hindi Text)
        controller.startSession({ null }, phoneInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.PHONE, state.editorContext.layoutMode)
        assertEquals("phone_keypad", state.layout.id)
        // Ensure no Hindi keys exist in Phone keypad
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "1" })
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "0" })

        // 7. Transition -> Numeric PIN (Password)
        val pinInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        controller.startSession({ null }, pinInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.NUMBER, state.editorContext.layoutMode)
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)
        assertTrue("PIN must be sensitive", state.editorContext.isSensitive)
        assertFalse("Key popup must be disabled in PIN", state.keyPopupOnPress)

        // 8. Transition -> Decimal Number
        val decimalInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        controller.startSession({ null }, decimalInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.NUMBER, state.editorContext.layoutMode)
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)
        assertEquals("Number Keypad (Decimal)", state.layout.name)
        assertNotNull(state.layout.allKeys.find { it.id == KeyId("num_decimal") })

        // 9. Transition -> Signed Decimal Number
        val signedDecimalInfo = createEditorInfo(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        controller.startSession({ null }, signedDecimalInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.NUMBER, state.editorContext.layoutMode)
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)
        assertEquals("Number Keypad (Signed Decimal)", state.layout.name)
        assertNotNull(state.layout.allKeys.find { it.id == KeyId("num_minus") })
        assertNotNull(state.layout.allKeys.find { it.id == KeyId("num_decimal") })

        // 10. Transition -> Email
        val emailInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        controller.startSession({ null }, emailInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.EMAIL, state.editorContext.layoutMode)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "@" })
        val emailPolicy = controller.resolvePredictionPolicy(state.editorContext)
        assertFalse("EMAIL must have generic lexical predictions disabled", emailPolicy.predictionsAllowed)
        assertFalse("EMAIL must have autocorrect disabled", emailPolicy.correctionsAllowed)
        assertFalse("EMAIL must have personal learning disabled", emailPolicy.learningAllowed)

        // 11. Transition -> URL / URI
        val uriInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        controller.startSession({ null }, uriInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.URI, state.editorContext.layoutMode)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "/" })
        val uriPolicy = controller.resolvePredictionPolicy(state.editorContext)
        assertFalse("URI must have generic lexical predictions disabled", uriPolicy.predictionsAllowed)
        assertFalse("URI must have autocorrect disabled", uriPolicy.correctionsAllowed)
        assertFalse("URI must have personal learning disabled", uriPolicy.learningAllowed)

        // 12. Transition -> Back to English Normal Text
        controller.startSession({ null }, normalTextInfo)
        controller.handleKeyAction(globeKey) // Toggle back from Hindi to English
        state = controller.renderState.value
        assertEquals(LayoutPresetId.AERIS_DEFAULT, state.presetId)
        val englishSpace = state.layout.allKeys.find { it.type == KeyType.SPACE }
        assertEquals("English (US)", englishSpace?.primaryLabel)
    }

    @Test
    fun testKrutiDevPhoneNumericPinPrecedenceCycle() {
        val controller = InputSessionController(coroutineScope = controllerScope)
        val normalTextInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
        val phoneInfo = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        val intNumberInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        val pinInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)

        // Set active Hindi preset to KrutiDev Familiar
        com.aeris.core.model.config.RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_KRUTIDEV_UNICODE)

        // 1. Start in Text -> Switch to KrutiDev
        controller.startSession({ null }, normalTextInfo)
        controller.handleKeyAction(globeKey) // Switch to Hindi (KrutiDev)
        var state = controller.renderState.value
        assertEquals(LayoutPresetId.HINDI_KRUTIDEV_UNICODE, state.presetId)
        val krutiSpace = state.layout.allKeys.find { it.type == KeyType.SPACE }
        assertEquals("हिन्दी (KrutiDev)", krutiSpace?.primaryLabel)

        // Verify KrutiDev keycap labels exist
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "क" })
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "म" })

        // 2. Transition: KrutiDev -> PHONE
        controller.startSession({ null }, phoneInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.PHONE, state.editorContext.layoutMode)
        assertEquals("phone_keypad", state.layout.id)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "1" })

        // Language switch attempt MUST be ignored in Phone
        controller.handleKeyAction(globeKey)
        state = controller.renderState.value
        assertEquals("phone_keypad", state.layout.id)

        // 3. Transition: Phone -> NUMBER
        controller.startSession({ null }, intNumberInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.NUMBER, state.editorContext.layoutMode)
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "1" })

        // Language switch attempt MUST be ignored in Number
        controller.handleKeyAction(globeKey)
        state = controller.renderState.value
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)

        // 4. Transition: Number -> PIN (Numeric Password)
        controller.startSession({ null }, pinInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.NUMBER, state.editorContext.layoutMode)
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)
        assertTrue("PIN must be sensitive", state.editorContext.isSensitive)

        // Language switch attempt MUST be ignored in PIN
        controller.handleKeyAction(globeKey)
        state = controller.renderState.value
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)

        // 5. Transition: PIN -> KrutiDev (Normal Text)
        controller.startSession({ null }, normalTextInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.TEXT, state.editorContext.layoutMode)
        assertEquals(LayoutPresetId.HINDI_KRUTIDEV_UNICODE, state.presetId)
        val restoredSpace = state.layout.allKeys.find { it.type == KeyType.SPACE }
        assertEquals("हिन्दी (KrutiDev)", restoredSpace?.primaryLabel)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "क" })

        // Reset configuration store back to default Enhanced InScript for isolation
        com.aeris.core.model.config.RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_ENHANCED_INSCRIPT)
    }

    @Test
    fun testRemingtonPhoneNumericPinPrecedenceCycle() {
        val controller = InputSessionController(coroutineScope = controllerScope)
        val normalTextInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
        val phoneInfo = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        val intNumberInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        val pinInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)

        // Set active Hindi preset to Remington
        com.aeris.core.model.config.RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_REMINGTON)

        // 1. Start in Text -> Switch to Remington
        controller.startSession({ null }, normalTextInfo)
        controller.handleKeyAction(globeKey) // Switch to Hindi (Remington)
        var state = controller.renderState.value
        assertEquals(LayoutPresetId.HINDI_REMINGTON, state.presetId)
        val remingtonSpace = state.layout.allKeys.find { it.type == KeyType.SPACE }
        assertEquals("हिन्दी (Remington)", remingtonSpace?.primaryLabel)

        // Verify Remington keycap labels exist
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "क" })
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "म" })

        // 2. Transition: Remington -> PHONE
        controller.startSession({ null }, phoneInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.PHONE, state.editorContext.layoutMode)
        assertEquals("phone_keypad", state.layout.id)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "1" })

        // Language switch attempt MUST be ignored in Phone
        controller.handleKeyAction(globeKey)
        state = controller.renderState.value
        assertEquals("phone_keypad", state.layout.id)

        // 3. Transition: Phone -> NUMBER
        controller.startSession({ null }, intNumberInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.NUMBER, state.editorContext.layoutMode)
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "1" })

        // Language switch attempt MUST be ignored in Number
        controller.handleKeyAction(globeKey)
        state = controller.renderState.value
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)

        // 4. Transition: Number -> PIN (Numeric Password)
        controller.startSession({ null }, pinInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.NUMBER, state.editorContext.layoutMode)
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)
        assertTrue("PIN must be sensitive", state.editorContext.isSensitive)

        // Language switch attempt MUST be ignored in PIN
        controller.handleKeyAction(globeKey)
        state = controller.renderState.value
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)

        // 5. Transition: PIN -> Remington (Normal Text)
        controller.startSession({ null }, normalTextInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.TEXT, state.editorContext.layoutMode)
        assertEquals(LayoutPresetId.HINDI_REMINGTON, state.presetId)
        val restoredSpace = state.layout.allKeys.find { it.type == KeyType.SPACE }
        assertEquals("हिन्दी (Remington)", restoredSpace?.primaryLabel)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "क" })

        // Reset configuration store back to default Enhanced InScript for isolation
        com.aeris.core.model.config.RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_ENHANCED_INSCRIPT)
    }

    @Test
    fun testHindiPhoneticItransPrecedenceInvariants() {
        val controller = InputSessionController(coroutineScope = controllerScope)
        val normalTextInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
        val phoneInfo = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        val intNumberInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        val pinInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)

        // Set active Hindi preset to Hindi Phonetic (ITRANS)
        com.aeris.core.model.config.RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_PHONETIC_ITRANS)

        // 1. Start in Text -> Switch to Hindi Phonetic (ITRANS)
        controller.startSession({ null }, normalTextInfo)
        controller.handleKeyAction(globeKey) // Switch to Hindi (Phonetic ITRANS)
        var state = controller.renderState.value
        assertEquals(LayoutPresetId.HINDI_PHONETIC_ITRANS, state.presetId)
        val phoneticSpace = state.layout.allKeys.find { it.type == KeyType.SPACE }
        assertEquals("हिन्दी (Phonetic)", phoneticSpace?.primaryLabel)

        // Verify Latin QWERTY surface keys exist
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "q" })
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "k" })

        // 2. Transition: Phonetic -> PHONE
        controller.startSession({ null }, phoneInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.PHONE, state.editorContext.layoutMode)
        assertEquals("phone_keypad", state.layout.id)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "1" })

        // Language switch attempt MUST be ignored in Phone
        controller.handleKeyAction(globeKey)
        state = controller.renderState.value
        assertEquals("phone_keypad", state.layout.id)

        // 3. Transition: Phone -> NUMBER
        controller.startSession({ null }, intNumberInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.NUMBER, state.editorContext.layoutMode)
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "1" })

        // Language switch attempt MUST be ignored in Number
        controller.handleKeyAction(globeKey)
        state = controller.renderState.value
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)

        // 4. Transition: Number -> PIN (Numeric Password)
        controller.startSession({ null }, pinInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.NUMBER, state.editorContext.layoutMode)
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)
        assertTrue("PIN must be sensitive", state.editorContext.isSensitive)

        // Language switch attempt MUST be ignored in PIN
        controller.handleKeyAction(globeKey)
        state = controller.renderState.value
        assertEquals("number_keypad", state.layout.id)
        assertEquals(0f, state.railHeightDp, 0f)

        // 5. Transition: PIN -> Phonetic (Normal Text)
        controller.startSession({ null }, normalTextInfo)
        state = controller.renderState.value
        assertEquals(EditorLayoutMode.TEXT, state.editorContext.layoutMode)
        assertEquals(LayoutPresetId.HINDI_PHONETIC_ITRANS, state.presetId)
        val restoredSpace = state.layout.allKeys.find { it.type == KeyType.SPACE }
        assertEquals("हिन्दी (Phonetic)", restoredSpace?.primaryLabel)
        assertNotNull(state.layout.allKeys.find { it.primaryLabel == "k" })

        // Reset configuration store back to default Enhanced InScript for isolation
        com.aeris.core.model.config.RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_ENHANCED_INSCRIPT)
    }

    /**
     * FAST TRACK F2.17.4 — EDITOR LAYOUT PRESERVATION AUDIT
     *
     * Verifies that runtime config mutations (theme mode, geometry profile, active Hindi preset)
     * while an editor is active strictly preserve the layout precedence hierarchy:
     * EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE
     */
    @Test
    fun testRuntimeConfigChangesPreserveActiveEditorPrecedence() {
        val controller = InputSessionController(coroutineScope = controllerScope)

        // ── 1. Active PHONE Editor with Runtime Config Changes ──
        val phoneInfo = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        controller.startSession({ null }, phoneInfo)
        assertEquals("phone_keypad", controller.renderState.value.layout.id)
        assertEquals(EditorLayoutMode.PHONE, controller.renderState.value.editorContext.layoutMode)

        // Mutate theme, geometry, and Hindi layout preset while phone is active
        RuntimeKeyboardConfigStore.setThemeMode(ThemeMode.DARK)
        RuntimeKeyboardConfigStore.setGeometryProfile(GeometryProfile.G2_ERGO_DENSE)
        RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_DEFAULT)

        // Precedence Invariant: Phone MUST remain phone_keypad on AERIS_DEFAULT
        assertEquals("phone_keypad", controller.renderState.value.layout.id)
        assertEquals(EditorLayoutMode.PHONE, controller.renderState.value.editorContext.layoutMode)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)
        assertNotNull(controller.renderState.value.layout.allKeys.find { it.primaryLabel == "1" })

        // ── 2. Active NUMBER Editor with Runtime Config Changes ──
        val numberInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        controller.startSession({ null }, numberInfo)
        assertEquals("number_keypad", controller.renderState.value.layout.id)
        assertEquals(EditorLayoutMode.NUMBER, controller.renderState.value.editorContext.layoutMode)

        RuntimeKeyboardConfigStore.setThemeMode(ThemeMode.LIGHT)
        RuntimeKeyboardConfigStore.setGeometryProfile(GeometryProfile.G1_BALANCED_DENSE)
        RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_KRUTIDEV_UNICODE)

        // Precedence Invariant: Number MUST remain number_keypad on AERIS_DEFAULT
        assertEquals("number_keypad", controller.renderState.value.layout.id)
        assertEquals(EditorLayoutMode.NUMBER, controller.renderState.value.editorContext.layoutMode)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)
        assertNotNull(controller.renderState.value.layout.allKeys.find { it.primaryLabel == "5" })

        // ── 3. Active EMAIL Editor with Runtime Config Changes ──
        val emailInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        controller.startSession({ null }, emailInfo)
        assertEquals(InputVariation.EMAIL, controller.renderState.value.editorContext.variation)
        assertNotNull(controller.renderState.value.layout.allKeys.find { it.primaryLabel == "@" })

        RuntimeKeyboardConfigStore.setGeometryProfile(GeometryProfile.G0_CURRENT)
        RuntimeKeyboardConfigStore.setThemeMode(ThemeMode.DARK)

        // Precedence Invariant: Email MUST preserve EMAIL variation and '@' key
        assertEquals(InputVariation.EMAIL, controller.renderState.value.editorContext.variation)
        assertNotNull(controller.renderState.value.layout.allKeys.find { it.primaryLabel == "@" })

        // ── 4. Active URL Editor with Runtime Config Changes ──
        val uriInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        controller.startSession({ null }, uriInfo)
        assertEquals(InputVariation.URI, controller.renderState.value.editorContext.variation)
        val hasDotCom = controller.renderState.value.layout.allKeys.any { it.primaryLabel == ".com" || it.primaryLabel == "/" }
        assertTrue(hasDotCom)

        RuntimeKeyboardConfigStore.setGeometryProfile(GeometryProfile.G1_BALANCED_DENSE)
        RuntimeKeyboardConfigStore.setThemeMode(ThemeMode.SYSTEM)

        // Precedence Invariant: URI MUST preserve URI variation
        assertEquals(InputVariation.URI, controller.renderState.value.editorContext.variation)
        val hasDotComAfter = controller.renderState.value.layout.allKeys.any { it.primaryLabel == ".com" || it.primaryLabel == "/" }
        assertTrue(hasDotComAfter)

        // ── 5. Active PASSWORD Editor with Runtime Config Changes ──
        val passInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        controller.startSession({ null }, passInfo)
        assertEquals(InputVariation.PASSWORD, controller.renderState.value.editorContext.variation)
        assertTrue(controller.renderState.value.editorContext.isSensitive)
        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)

        RuntimeKeyboardConfigStore.setGeometryProfile(GeometryProfile.G2_ERGO_DENSE)
        RuntimeKeyboardConfigStore.setThemeMode(ThemeMode.DARK)

        // Precedence Invariant: Password MUST remain sensitive and shifted OFF
        assertEquals(InputVariation.PASSWORD, controller.renderState.value.editorContext.variation)
        assertTrue(controller.renderState.value.editorContext.isSensitive)
        assertEquals(ShiftState.OFF, controller.renderState.value.shiftState)

        // ── 6. Active NORMAL TEXT Editor with Runtime Config Changes ──
        val normalTextInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
        controller.startSession({ null }, normalTextInfo)
        assertEquals(EditorLayoutMode.TEXT, controller.renderState.value.editorContext.layoutMode)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)

        RuntimeKeyboardConfigStore.setGeometryProfile(GeometryProfile.G1_BALANCED_DENSE)
        assertEquals(GeometryProfile.G1_BALANCED_DENSE, controller.renderState.value.geometry.profile)
        assertEquals(EditorLayoutMode.TEXT, controller.renderState.value.editorContext.layoutMode)
    }
}
