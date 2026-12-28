package com.aeris.core.model.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RuntimeKeyboardConfigPersistenceTest {

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @Test
    fun romanHindiChoiceIsIndependentOfScriptConversion() {
        val legacy = RuntimeKeyboardConfigStore.deserializeConfig("{}")
        assertTrue(legacy.hinglishSuggestions)
        RuntimeKeyboardConfigStore.setHinglishSuggestions(false)
        val saved = RuntimeKeyboardConfigStore.deserializeConfig(RuntimeKeyboardConfigStore.serializeConfig())
        assertEquals(false, saved.hinglishSuggestions)
        assertEquals(false, saved.transliterationEnabled)
        assertEquals("en-US", saved.currentLanguageTag)
    }

    @Test
    fun testProductionDefaultEnabledLanguagesAndCurrentLanguage() {
        val config = RuntimeKeyboardConfigStore.config.value
        assertEquals(listOf("en-US", "hi-IN"), config.enabledLanguageTags)
        assertEquals("en-US", config.currentLanguageTag)
    }

    @Test
    fun testEnablingLanguagesMaintainsDeterministicOrder() {
        RuntimeKeyboardConfigStore.setLanguageEnabled("mr-IN", true)
        RuntimeKeyboardConfigStore.setLanguageEnabled("gu-IN", true)
        RuntimeKeyboardConfigStore.setLanguageEnabled("pa-IN", true)

        val config = RuntimeKeyboardConfigStore.config.value
        assertEquals(listOf("en-US", "hi-IN", "mr-IN", "gu-IN", "pa-IN"), config.enabledLanguageTags)
    }

    @Test
    fun testLastLanguageCannotBeDisabled() {
        // Only en-US enabled
        RuntimeKeyboardConfigStore.setLanguageEnabled("hi-IN", false)
        assertEquals(listOf("en-US"), RuntimeKeyboardConfigStore.config.value.enabledLanguageTags)

        // Attempting to disable the only enabled language must be rejected
        RuntimeKeyboardConfigStore.setLanguageEnabled("en-US", false)
        assertEquals(listOf("en-US"), RuntimeKeyboardConfigStore.config.value.enabledLanguageTags)
    }

    @Test
    fun testDisablingActiveLanguageFallsBackDeterministically() {
        RuntimeKeyboardConfigStore.setLanguageEnabled("mr-IN", true)
        RuntimeKeyboardConfigStore.setCurrentLanguage("hi-IN")
        assertEquals("hi-IN", RuntimeKeyboardConfigStore.config.value.currentLanguageTag)

        // Disable hi-IN while active -> must fallback to remaining enabled language
        RuntimeKeyboardConfigStore.setLanguageEnabled("hi-IN", false)
        val config = RuntimeKeyboardConfigStore.config.value
        assertEquals(listOf("en-US", "mr-IN"), config.enabledLanguageTags)
        assertEquals("en-US", config.currentLanguageTag)
    }

    @Test
    fun testPersistenceSerializationAndRestoration() {
        // Configure custom state
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", "mr-IN", "pa-IN"))
        RuntimeKeyboardConfigStore.setCurrentLanguage("pa-IN")

        val serialized = RuntimeKeyboardConfigStore.serializeConfig()
        assertTrue(serialized.contains("pa-IN"))
        assertTrue(serialized.contains("mr-IN"))

        // Reset store
        RuntimeKeyboardConfigStore.resetToDefaults()
        assertEquals(listOf("en-US", "hi-IN"), RuntimeKeyboardConfigStore.config.value.enabledLanguageTags)
        assertEquals("en-US", RuntimeKeyboardConfigStore.config.value.currentLanguageTag)

        // Reconstruct from backing serialization
        RuntimeKeyboardConfigStore.loadFromSerialized(serialized)
        val restored = RuntimeKeyboardConfigStore.config.value
        assertEquals(listOf("en-US", "mr-IN", "pa-IN"), restored.enabledLanguageTags)
        assertEquals("pa-IN", restored.currentLanguageTag)
        assertTrue(restored.transliterationEnabled)
    }
}
