package com.aeris.ime.session

import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutPresetId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

class InputSessionControllerLanguageSwitchTest {

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @Test
    fun testLanguageSwitchTogglesLayoutPresetAndLanguageProfile() {
        val controller = InputSessionController(context = null)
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
        val controller = InputSessionController(context = null)

        val globeKey = CompiledKey(
            id = KeyId("key_globe"),
            type = KeyType.LANGUAGE_SWITCH,
            primaryLabel = "🌐",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )

        controller.handleKeyAction(globeKey)
        assertEquals(LayoutPresetId.HINDI_ENHANCED_INSCRIPT, controller.renderState.value.presetId)

        controller.handleKeyAction(globeKey)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, controller.renderState.value.presetId)
    }
}
