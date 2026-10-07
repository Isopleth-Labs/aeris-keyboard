package com.aeris.core.model.transliteration

import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.EditorLayoutMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransliterationSessionPolicyTest {

    @Test
    fun testEditorLayoutModeSuppressionPrecedence() {
        // PHONE, NUMBER, PASSWORD/PIN must suppress transliteration regardless of layout or toggle
        val phoneInput = TransliterationSessionPolicyInput(
            activeLayoutPreset = LayoutPresetId.AERIS_DEFAULT,
            activeLanguageBinding = "en-US",
            editorLayoutMode = EditorLayoutMode.PHONE,
            transliterationEnabled = true,
            transliterationMode = TransliterationMode.LOCKED_LANGUAGE,
            lockedTargetLanguage = TransliterationLanguage.HINDI
        )
        val phonePolicy = TransliterationSessionPolicy.resolve(phoneInput)
        assertFalse(phonePolicy.enabled)
        assertNull(phonePolicy.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.SUPPRESSED_BY_EDITOR_MODE, phonePolicy.reason)

        val numberInput = phoneInput.copy(
            activeLayoutPreset = LayoutPresetId.HINDI_TRANSLITERATION,
            editorLayoutMode = EditorLayoutMode.NUMBER
        )
        val numberPolicy = TransliterationSessionPolicy.resolve(numberInput)
        assertFalse(numberPolicy.enabled)
        assertNull(numberPolicy.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.SUPPRESSED_BY_EDITOR_MODE, numberPolicy.reason)

        val passwordInput = phoneInput.copy(editorLayoutMode = EditorLayoutMode.PASSWORD)
        val passwordPolicy = TransliterationSessionPolicy.resolve(passwordInput)
        assertFalse(passwordPolicy.enabled)
        assertNull(passwordPolicy.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.SUPPRESSED_BY_EDITOR_MODE, passwordPolicy.reason)
    }

    @Test
    fun testNativeLayoutOwnershipPrecedence() {
        // Native Devanagari layouts own the session; transliteration is completely bypassed
        val nativePresets = listOf(
            LayoutPresetId.HINDI_DEFAULT,
            LayoutPresetId.HINDI_INSCRIPT,
            LayoutPresetId.HINDI_ENHANCED_INSCRIPT,
            LayoutPresetId.HINDI_KRUTIDEV_UNICODE,
            LayoutPresetId.HINDI_REMINGTON,
            LayoutPresetId.HINDI_PHONETIC,
            LayoutPresetId.HINDI_PHONETIC_ITRANS,
            LayoutPresetId.HINDI_AERIS,
            LayoutPresetId.HINDI_COMPACT,
            LayoutPresetId.HINDI_12KEY
        )

        for (preset in nativePresets) {
            val input = TransliterationSessionPolicyInput(
                activeLayoutPreset = preset,
                activeLanguageBinding = "hi-IN",
                editorLayoutMode = EditorLayoutMode.TEXT,
                transliterationEnabled = true, // Even if English transliteration toggle is ON
                transliterationMode = TransliterationMode.LOCKED_LANGUAGE,
                lockedTargetLanguage = TransliterationLanguage.HINDI
            )
            val policy = TransliterationSessionPolicy.resolve(input)
            assertFalse("Preset $preset must disable transliteration engine", policy.enabled)
            assertNull(policy.effectiveTargetLanguage)
            assertEquals(TransliterationPolicyReason.NATIVE_LAYOUT_OWNERSHIP, policy.reason)
        }
    }

    @Test
    fun testDedicatedTransliterationPresetPrecedence() {
        // HINDI_TRANSLITERATION runs regardless of English toggle state
        val inputWithToggleOff = TransliterationSessionPolicyInput(
            activeLayoutPreset = LayoutPresetId.HINDI_TRANSLITERATION,
            activeLanguageBinding = "hi-IN",
            editorLayoutMode = EditorLayoutMode.TEXT,
            transliterationEnabled = false,
            transliterationMode = TransliterationMode.LOCKED_LANGUAGE,
            lockedTargetLanguage = TransliterationLanguage.HINDI
        )
        val policyWithToggleOff = TransliterationSessionPolicy.resolve(inputWithToggleOff)
        assertTrue(policyWithToggleOff.enabled)
        assertEquals(TransliterationLanguage.HINDI, policyWithToggleOff.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.PRESET_HINDI_TRANSLITERATION, policyWithToggleOff.reason)

        val inputWithToggleOn = inputWithToggleOff.copy(transliterationEnabled = true)
        val policyWithToggleOn = TransliterationSessionPolicy.resolve(inputWithToggleOn)
        assertTrue(policyWithToggleOn.enabled)
        assertEquals(TransliterationLanguage.HINDI, policyWithToggleOn.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.PRESET_HINDI_TRANSLITERATION, policyWithToggleOn.reason)
    }

    @Test
    fun testEnglishQwertyTransliterationConfig() {
        // 1. English QWERTY + toggle OFF -> ordinary English
        val englishOff = TransliterationSessionPolicyInput(
            activeLayoutPreset = LayoutPresetId.AERIS_DEFAULT,
            activeLanguageBinding = "en-US",
            editorLayoutMode = EditorLayoutMode.TEXT,
            transliterationEnabled = false,
            transliterationMode = TransliterationMode.LOCKED_LANGUAGE,
            lockedTargetLanguage = TransliterationLanguage.HINDI
        )
        val policyOff = TransliterationSessionPolicy.resolve(englishOff)
        assertFalse(policyOff.enabled)
        assertNull(policyOff.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.DISABLED_BY_USER_CONFIG, policyOff.reason)

        // 2. English QWERTY + toggle ON + Hindi -> Hindi transliteration
        val englishOnHindi = englishOff.copy(transliterationEnabled = true)
        val policyOnHindi = TransliterationSessionPolicy.resolve(englishOnHindi)
        assertTrue(policyOnHindi.enabled)
        assertEquals(TransliterationLanguage.HINDI, policyOnHindi.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.ENABLED_LOCKED_TARGET, policyOnHindi.reason)

        // 3. English QWERTY + toggle ON + Marathi -> Marathi transliteration
        val englishOnMarathi = englishOff.copy(
            transliterationEnabled = true,
            lockedTargetLanguage = TransliterationLanguage.MARATHI
        )
        val policyOnMarathi = TransliterationSessionPolicy.resolve(englishOnMarathi)
        assertTrue(policyOnMarathi.enabled)
        assertEquals(TransliterationLanguage.MARATHI, policyOnMarathi.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.ENABLED_LOCKED_TARGET, policyOnMarathi.reason)

        // 4. English QWERTY + toggle ON + Auto mode
        val englishOnAuto = englishOff.copy(
            transliterationEnabled = true,
            transliterationMode = TransliterationMode.AUTO
        )
        val policyOnAuto = TransliterationSessionPolicy.resolve(englishOnAuto)
        assertTrue(policyOnAuto.enabled)
        assertEquals(TransliterationLanguage.HINDI, policyOnAuto.effectiveTargetLanguage)
        assertEquals(TransliterationPolicyReason.ENABLED_AUTO_MODE, policyOnAuto.reason)
    }
}
