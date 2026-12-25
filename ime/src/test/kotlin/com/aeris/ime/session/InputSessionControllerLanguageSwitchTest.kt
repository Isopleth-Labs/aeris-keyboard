package com.aeris.ime.session

import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutPresetId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InputSessionControllerLanguageSwitchTest {
    // Like the IME main dispatcher, deliver settings on the same thread as globe taps.
    private val dispatcher = UnconfinedTestDispatcher()
    private val sessionScope = CoroutineScope(dispatcher)

    @After
    fun tearDown() {
        sessionScope.cancel()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @Test
    fun testLanguageSwitchTogglesLayoutPresetAndLanguageProfile() {
        val controller = InputSessionController(context = null, coroutineScope = sessionScope, mainDispatcher = dispatcher)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)

        // Globe key definition
        val globeKey = CompiledKey(
            id = KeyId("key_globe"),
            type = KeyType.LANGUAGE_SWITCH,
            primaryLabel = "🌐",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )

        // Tap Globe key -> switch to active Hindi preset (defaults to HINDI_TRANSLITERATION for new installs)
        controller.handleKeyAction(globeKey)

        assertEquals(LayoutPresetId.HINDI_TRANSLITERATION, controller.renderState.value.presetId)
        val hindiLayout = controller.renderState.value.layout
        val hindiSpaceKey = hindiLayout.allKeys.find { it.type == KeyType.SPACE }
        assertNotNull(hindiSpaceKey)
        assertEquals("हिन्दी", hindiSpaceKey?.primaryLabel)

        // Tap Globe key again -> switch back to English
        controller.handleKeyAction(globeKey)

        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)
        val englishLayout = controller.renderState.value.layout
        val englishSpaceKey = englishLayout.allKeys.find { it.type == KeyType.SPACE }
        assertNotNull(englishSpaceKey)
        assertEquals("English (US)", englishSpaceKey?.primaryLabel)
    }

    @Test
    fun testLanguageSwitchWithConfiguredEnhancedInscript() {
        RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_ENHANCED_INSCRIPT)
        val controller = InputSessionController(context = null, coroutineScope = sessionScope, mainDispatcher = dispatcher)

        val globeKey = CompiledKey(
            id = KeyId("key_globe"),
            type = KeyType.LANGUAGE_SWITCH,
            primaryLabel = "🌐",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )

        controller.handleKeyAction(globeKey)
        assertEquals(LayoutPresetId.HINDI_ENHANCED_INSCRIPT, controller.renderState.value.presetId)
        assertEquals(LayoutPresetId.HINDI_ENHANCED_INSCRIPT, RuntimeKeyboardConfigStore.config.value.presetId)

        controller.handleKeyAction(globeKey)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, RuntimeKeyboardConfigStore.config.value.presetId)
        assertEquals("en-US", RuntimeKeyboardConfigStore.config.value.currentLanguageTag)
    }
}
