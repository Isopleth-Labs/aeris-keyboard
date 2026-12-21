package com.aeris.ime.session

import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.language.LanguageDefinitions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.InputClass
import com.aeris.core.model.session.InputVariation
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.engine.gesture.GestureAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FourLanguageCycleAndPickerTest {

    // Process each config emission before the next simulated tap and keep
    // collectors from observing global config changes in later tests.
    private val controllerScope = CoroutineScope(UnconfinedTestDispatcher())

    private fun createController() = InputSessionController(coroutineScope = controllerScope)

    private val globeKey = CompiledKey(
        id = KeyId("key_globe"),
        type = KeyType.LANGUAGE_SWITCH,
        primaryLabel = "🌐",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f),
        longPressVariants = listOf("en-US", "hi-IN", "mr-IN", "gu-IN", "pa-IN")
    )

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @After
    fun tearDown() {
        controllerScope.cancel()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @Test
    fun testProductionDefaultEnabledLanguagesPreserved() {
        val config = RuntimeKeyboardConfigStore.config.value
        assertEquals(listOf("en-US", "hi-IN"), config.enabledLanguageTags)
        assertEquals("en-US", config.currentLanguageTag)
    }

    @Test
    fun testFullFiveLanguageFixtureCycle() {
        // Explicitly configure all five languages in fixture for test cycle
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", "hi-IN", "mr-IN", "gu-IN", "pa-IN"))
        RuntimeKeyboardConfigStore.setCurrentLanguage("en-US")
        val controller = createController()

        // 1. Initial State: English (US)
        assertEquals("en-US", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals("English (US)", controller.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)

        // 2. Cycle to Hindi (hi-IN)
        controller.handleKeyAction(globeKey)
        assertEquals("hi-IN", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(LayoutPresetId.HINDI_TRANSLITERATION, controller.renderState.value.presetId)
        assertEquals("हिन्दी", controller.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)
        assertEquals(TransliterationLanguage.HINDI, controller.transliterationEngine.activeLanguage)

        // 3. Cycle to Marathi (mr-IN)
        controller.handleKeyAction(globeKey)
        assertEquals("mr-IN", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)
        assertEquals("मराठी", controller.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)
        assertEquals(TransliterationLanguage.MARATHI, controller.transliterationEngine.activeLanguage)

        // 4. Cycle to Gujarati (gu-IN)
        controller.handleKeyAction(globeKey)
        assertEquals("gu-IN", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)
        assertEquals("ગુજરાતી", controller.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)
        assertEquals(TransliterationLanguage.GUJARATI, controller.transliterationEngine.activeLanguage)

        // 5. Cycle to Punjabi (pa-IN)
        controller.handleKeyAction(globeKey)
        assertEquals("pa-IN", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)
        assertEquals("ਪੰਜਾਬੀ", controller.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)
        assertEquals(TransliterationLanguage.PUNJABI, controller.transliterationEngine.activeLanguage)

        // 6. Cycle back to English (en-US)
        controller.handleKeyAction(globeKey)
        assertEquals("en-US", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)
        assertEquals("English (US)", controller.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)
    }

    @Test
    fun testDisabledLanguageSkipping() {
        // Enable only English, Marathi, Punjabi (skipping Hindi and Gujarati)
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", "mr-IN", "pa-IN"))
        RuntimeKeyboardConfigStore.setCurrentLanguage("en-US")
        val controller = createController()

        // Cycle 1: English -> Marathi (skips Hindi)
        controller.handleKeyAction(globeKey)
        assertEquals("mr-IN", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals("मराठी", controller.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)

        // Cycle 2: Marathi -> Punjabi (skips Gujarati)
        controller.handleKeyAction(globeKey)
        assertEquals("pa-IN", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals("ਪੰਜਾਬੀ", controller.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)

        // Cycle 3: Punjabi -> English
        controller.handleKeyAction(globeKey)
        assertEquals("en-US", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals("English (US)", controller.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)
    }

    @Test
    fun testLastLanguageDisableRejection() {
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US"))
        assertEquals(listOf("en-US"), RuntimeKeyboardConfigStore.config.value.enabledLanguageTags)

        // Attempt to disable the sole enabled language
        RuntimeKeyboardConfigStore.setLanguageEnabled("en-US", false)

        // Invariant: At least one typing language must remain enabled!
        assertEquals(listOf("en-US"), RuntimeKeyboardConfigStore.config.value.enabledLanguageTags)
        assertEquals("en-US", RuntimeKeyboardConfigStore.config.value.currentLanguageTag)
    }

    @Test
    fun testDeterministicFallbackWhenActiveLanguageIsDisabled() {
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", "hi-IN", "mr-IN"))
        RuntimeKeyboardConfigStore.setCurrentLanguage("hi-IN")
        assertEquals("hi-IN", RuntimeKeyboardConfigStore.config.value.currentLanguageTag)

        // Disable currently active language hi-IN
        RuntimeKeyboardConfigStore.setLanguageEnabled("hi-IN", false)

        // Deterministic fallback to first remaining enabled language
        assertEquals("en-US", RuntimeKeyboardConfigStore.config.value.currentLanguageTag)
        assertEquals(listOf("en-US", "mr-IN"), RuntimeKeyboardConfigStore.config.value.enabledLanguageTags)
    }

    @Test
    fun testDirectPickerSelectionByStableTag() {
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", "hi-IN", "mr-IN", "gu-IN", "pa-IN"))
        RuntimeKeyboardConfigStore.setCurrentLanguage("en-US")
        val controller = createController()

        // Direct picker jump to Punjabi
        controller.switchToLanguage("pa-IN")
        assertEquals("pa-IN", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(TransliterationLanguage.PUNJABI, controller.transliterationEngine.activeLanguage)
        assertEquals("ਪੰਜਾਬੀ", controller.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)

        // Direct picker jump from Punjabi to Gujarati
        controller.switchToLanguage("gu-IN")
        assertEquals("gu-IN", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(TransliterationLanguage.GUJARATI, controller.transliterationEngine.activeLanguage)
        assertEquals("ગુજરાતી", controller.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)

        // Direct picker jump from Gujarati to Hindi
        controller.switchToLanguage("hi-IN")
        assertEquals("hi-IN", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(TransliterationLanguage.HINDI, controller.transliterationEngine.activeLanguage)
        assertEquals(LayoutPresetId.HINDI_TRANSLITERATION, controller.renderState.value.presetId)
    }

    @Test
    fun testActiveCompositionSwitchFinishesComposingStateExactlyOnce() {
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", "hi-IN", "mr-IN", "gu-IN", "pa-IN"))
        RuntimeKeyboardConfigStore.setCurrentLanguage("hi-IN")
        val controller = createController()

        // Type Latin character in Hindi transliteration mode to start composing
        val charKey = CompiledKey(
            id = KeyId("key_n"),
            type = KeyType.CHARACTER,
            primaryLabel = "n",
            commitText = "n",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
        controller.handleKeyAction(charKey)

        // Switch language to Punjabi while composing
        controller.switchToLanguage("pa-IN")

        // Verify active composing state is finished, buffer is reset, and engine is ready for pa-IN
        assertFalse(controller.transliterationEngine.isComposing)
        assertEquals("pa-IN", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(TransliterationLanguage.PUNJABI, controller.transliterationEngine.activeLanguage)
    }

    @Test
    fun testRapidRepeatedSwitchingConsistency() {
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", "hi-IN", "mr-IN", "gu-IN", "pa-IN"))
        RuntimeKeyboardConfigStore.setCurrentLanguage("en-US")
        val controller = createController()

        // Rapid switching 25 times
        for (i in 1..25) {
            controller.cycleNextLanguage()
            val tag = controller.renderState.value.layoutOptions.activeLanguageTag
            assertEquals("Language at switch $i", RuntimeKeyboardConfigStore.config.value.currentLanguageTag, tag)
            LanguageDefinitions.getByTag(tag)?.transliterationLanguage?.let { expected ->
                assertEquals("Engine at switch $i", expected, controller.transliterationEngine.activeLanguage)
            }
        }

        // 25 cycles from en-US in a 5-language list returns to en-US (25 % 5 == 0)
        assertEquals("en-US", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)
        assertEquals("en-US", RuntimeKeyboardConfigStore.config.value.currentLanguageTag)
    }

    @Test
    fun testPhoneAndNumberKeypadSuppression() {
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", "hi-IN", "mr-IN", "gu-IN", "pa-IN"))
        RuntimeKeyboardConfigStore.setCurrentLanguage("en-US")
        val controller = createController()

        // Set editor context to PHONE mode
        val phoneInfo = android.view.inputmethod.EditorInfo().apply {
            this.inputType = android.text.InputType.TYPE_CLASS_PHONE
            this.packageName = "com.aeris.test"
        }
        controller.startSession({ null }, phoneInfo)

        // Attempting to cycle language in PHONE mode MUST be ignored
        controller.cycleNextLanguage()
        assertEquals("en-US", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals("en-US", RuntimeKeyboardConfigStore.config.value.currentLanguageTag)

        // Direct switch in PHONE mode MUST be ignored
        controller.switchToLanguage("hi-IN")
        assertEquals("en-US", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals("en-US", RuntimeKeyboardConfigStore.config.value.currentLanguageTag)

        // Set editor context to NUMBER mode
        val numberInfo = android.view.inputmethod.EditorInfo().apply {
            this.inputType = android.text.InputType.TYPE_CLASS_NUMBER
            this.packageName = "com.aeris.test"
        }
        controller.startSession({ null }, numberInfo)

        // Attempting to cycle language in NUMBER mode MUST be ignored
        controller.cycleNextLanguage()
        assertEquals("en-US", controller.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals("en-US", RuntimeKeyboardConfigStore.config.value.currentLanguageTag)
    }

    @Test
    fun testPersistedStateReload() {
        // Set custom language configuration
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", "gu-IN", "pa-IN"))
        RuntimeKeyboardConfigStore.setCurrentLanguage("gu-IN")

        val serialized = RuntimeKeyboardConfigStore.serializeConfig()
        assertTrue(serialized.contains("gu-IN"))
        assertTrue(serialized.contains("pa-IN"))

        // Reset in-memory store to defaults
        RuntimeKeyboardConfigStore.resetToDefaults()
        assertEquals(listOf("en-US", "hi-IN"), RuntimeKeyboardConfigStore.config.value.enabledLanguageTags)
        assertEquals("en-US", RuntimeKeyboardConfigStore.config.value.currentLanguageTag)

        // Reload from serialized JSON
        RuntimeKeyboardConfigStore.loadFromSerialized(serialized)
        assertEquals(listOf("en-US", "gu-IN", "pa-IN"), RuntimeKeyboardConfigStore.config.value.enabledLanguageTags)
        assertEquals("gu-IN", RuntimeKeyboardConfigStore.config.value.currentLanguageTag)
        assertEquals(TransliterationLanguage.GUJARATI, RuntimeKeyboardConfigStore.config.value.transliterationTargetLanguage)
        assertTrue(RuntimeKeyboardConfigStore.config.value.transliterationEnabled)
    }
}
