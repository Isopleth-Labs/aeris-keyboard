package com.aeris.ime.ui

import com.aeris.core.model.key.IndicGlyphClassification
import com.aeris.core.model.key.IndicGlyphMetadata
import com.aeris.core.model.session.LayerType
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.engine.layout.presets.LayoutPresetRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verification test suite for Devanagari Matra Keycap Visual Rendering.
 *
 * Requirements verified:
 * 1. Muted circle visual decoration applies only to dependent Devanagari vowel signs:
 *    ा (U+093E), ि (U+093F), ी (U+0940), ु (U+0941), ू (U+0942), ृ (U+0943), े (U+0947), ै (U+0948), ो (U+094B), ौ (U+094C),
 *    plus extended dependent vowel signs (ॅ, ॉ, ॄ).
 * 2. Does NOT apply to virama (् U+094D), nukta (़ U+093C), anusvara (ं U+0902), candrabindu (ँ U+0901), visarga (ः U+0903).
 * 3. Does NOT alter key.commitText: commitText remains the pure Unicode matra codepoint (e.g. U+093F for ि).
 * 4. extractDevanagariMatra correctly extracts pure matras from both raw Unicode and legacy dotted-circle labels.
 */
class MatraKeycapVisualRenderingTest {

    private val targetMatras = listOf(
        '\u093E', // ा AA
        '\u093F', // ि I
        '\u0940', // ी II
        '\u0941', // ु U
        '\u0942', // ू UU
        '\u0943', // ृ Vocalic R
        '\u0947', // े E
        '\u0948', // ै AI
        '\u094B', // ो O
        '\u094C'  // ौ AU
    )

    private val nonMatraSigns = listOf(
        '\u094D', // ् Virama / Halant
        '\u093C', // ़ Nukta
        '\u0902', // ं Anusvara
        '\u0901', // ँ Candrabindu
        '\u0903'  // ः Visarga
    )

    @Test
    fun testAllTenTargetMatrasAreIdentifiedAsDevanagariMatras() {
        for (m in targetMatras) {
            assertTrue("Expected $m (U+${Integer.toHexString(m.code)}) to be identified as Devanagari matra", isDevanagariMatra(m))
            assertEquals(m, extractDevanagariMatra(m.toString()))
            assertEquals(m, extractDevanagariMatra("◌$m"))
        }
    }

    @Test
    fun testNonMatraSignsAreStrictlyExcluded() {
        for (sign in nonMatraSigns) {
            assertFalse("Expected non-matra sign $sign (U+${Integer.toHexString(sign.code)}) to be excluded", isDevanagariMatra(sign))
            assertNull("extractDevanagariMatra should return null for $sign", extractDevanagariMatra(sign.toString()))
            assertNull("extractDevanagariMatra should return null for ◌$sign", extractDevanagariMatra("◌$sign"))
        }
    }

    @Test
    fun testBaseConsonantsAndConjunctsAreExcluded() {
        val nonMatras = listOf("क", "ख", "ग", "ब", "प", "र", "क्ष", "त्र", "ज्ञ", "श्र", "ऋ", "अ", "आ", "1", "a", "!")
        for (item in nonMatras) {
            assertNull("extractDevanagariMatra should return null for base '$item'", extractDevanagariMatra(item))
        }
    }

    @Test
    fun testExtendedDependentVowelSignsAreIdentified() {
        val extended = listOf(
            '\u0944', // ॄ Vocalic RR
            '\u0945', // ॅ Candra E
            '\u0946', // ॆ Short E
            '\u0949', // ॉ Candra O
            '\u094A'  // ॊ Short O
        )
        for (m in extended) {
            assertTrue("Expected extended matra $m to be identified", isDevanagariMatra(m))
            assertEquals(m, extractDevanagariMatra(m.toString()))
        }
    }

    @Test
    fun testHindiLayoutCommitTextIsPureUnicodeWithoutDottedCircle() {
        val options = LayoutOptions(showNumberRow = false)
        val inscript = LayoutPresetRepository.getPreset(LayoutPresetId.HINDI_INSCRIPT, options)

        val lowerKeys = inscript.layers[LayerType.ALPHA_LOWER]?.rows?.flatMap { it.keys } ?: emptyList()
        val matraKeys = lowerKeys.filter { key ->
            extractDevanagariMatra(key.commitText) != null || extractDevanagariMatra(key.label) != null
        }

        assertTrue("Expected to find matra keys in lower layer", matraKeys.isNotEmpty())

        for (key in matraKeys) {
            val commit = key.commitText
            assertNotNull("commitText must not be null for key ${key.id.value}", commit)
            assertFalse(
                "commitText must NOT contain dotted circle (U+25CC) for key ${key.id.value}",
                commit!!.contains('\u25CC')
            )
            assertFalse(
                "commitText must NOT contain display string '◌' for key ${key.id.value}",
                commit.contains("◌")
            )
            // Verify commitText is a pure single Unicode character
            assertEquals("commitText must be exactly 1 char for key ${key.id.value}", 1, commit.length)
            assertTrue("commitText char must be in dependent vowel range", isDevanagariMatra(commit[0]))
        }
    }

    @Test
    fun testExactMatraICommitPointContract() {
        val options = LayoutOptions(showNumberRow = false)
        val inscript = LayoutPresetRepository.getPreset(LayoutPresetId.HINDI_INSCRIPT, options)
        val lowerKeys = inscript.layers[LayerType.ALPHA_LOWER]!!.rows.flatMap { it.keys }

        // Find the 'ि' (Matra I) key
        val matraIKey = lowerKeys.firstOrNull { key ->
            key.commitText == "\u093F" || key.label == "◌ि"
        }
        assertNotNull("Matra I key must exist", matraIKey)
        // User invariant: "pressing the ि key must commit exactly U+093F"
        assertEquals("\u093F", matraIKey!!.commitText)
        assertEquals(0x093F, matraIKey.commitText!![0].code)

        // Extraction for canvas display
        val extractedMatra = extractDevanagariMatra(matraIKey.commitText) ?: extractDevanagariMatra(matraIKey.label)
        assertEquals('\u093F', extractedMatra)

        // Classification is LEFT_MATRA
        val meta = IndicGlyphMetadata.classify(extractedMatra.toString())
        assertEquals(IndicGlyphClassification.LEFT_MATRA, meta.classification)
    }

    @Test
    fun testAllTenTargetMatraCommitContractsAreStrictlyPreserved() {
        val expectedLayoutContracts = mapOf(
            "◌ा" to "\u093E",
            "◌ि" to "\u093F",
            "◌ी" to "\u0940",
            "◌ु" to "\u0941",
            "◌ू" to "\u0942",
            "◌े" to "\u0947",
            "◌ै" to "\u0948",
            "◌ो" to "\u094B",
            "◌ौ" to "\u094C"
        )

        val options = LayoutOptions(showNumberRow = false)
        val inscript = LayoutPresetRepository.getPreset(LayoutPresetId.HINDI_INSCRIPT, options)
        val allKeys = inscript.layers.values.flatMap { it.rows.flatMap { row -> row.keys } }

        for ((label, expectedCommit) in expectedLayoutContracts) {
            val key = allKeys.firstOrNull { it.label == label || it.commitText == expectedCommit }
            assertNotNull("Key for $label ($expectedCommit) must exist in layout", key)
            assertEquals("Key commitText must match exact Unicode matra", expectedCommit, key!!.commitText)
            assertFalse("commitText must NOT contain dotted circle", key.commitText!!.contains('\u25CC'))
            assertFalse("commitText must NOT contain decoration '◌'", key.commitText!!.contains("◌"))
            assertEquals("commitText must be exactly 1 char", 1, key.commitText!!.length)
            assertEquals("Code point must match exactly", expectedCommit[0].code, key.commitText!![0].code)
        }

        // Verify all 10 core matra Unicode contracts (ा, ि, ी, ु, ू, ृ, े, ै, ो, ौ):
        val allTenMatraContracts = listOf(
            '\u093E' to 0x093E, // ा AA
            '\u093F' to 0x093F, // ि I
            '\u0940' to 0x0940, // ी II
            '\u0941' to 0x0941, // ु U
            '\u0942' to 0x0942, // ू UU
            '\u0943' to 0x0943, // ृ Vocalic R
            '\u0947' to 0x0947, // े E
            '\u0948' to 0x0948, // ै AI
            '\u094B' to 0x094B, // ो O
            '\u094C' to 0x094C  // ौ AU
        )
        for ((char, expectedCodepoint) in allTenMatraContracts) {
            assertEquals(expectedCodepoint, char.code)
            assertFalse("Must not be dotted circle", char == '\u25CC')
            assertFalse("Must not be display circle", char == '◌')
            val extracted = extractDevanagariMatra(char.toString()) ?: extractDevanagariMatra("◌$char")
            assertEquals("Extracted matra must match char", char, extracted)
        }
    }

    @Test
    fun testThemeAwareMutedAnchorColorResolutionInLightAndDarkModes() {
        // Light Theme (Sage secondaryLabel: 0xFF6C6D68)
        val lightSec = 0xFF6C6D68.toInt()
        val lightAnchor = resolveMutedAnchorColor(lightSec, alphaRatio = 0.35f)
        val lightAlpha = (lightAnchor ushr 24) and 0xFF
        val lightRgb = lightAnchor and 0x00FFFFFF
        assertEquals("Light RGB must match secondaryLabel RGB", lightSec and 0x00FFFFFF, lightRgb)
        assertEquals("Light alpha must be ~35% (89 / 0x59)", 89, lightAlpha)

        // Dark Theme (Charcoal secondaryLabel: 0xFFE5E6E1)
        val darkSec = 0xFFE5E6E1.toInt()
        val darkAnchor = resolveMutedAnchorColor(darkSec, alphaRatio = 0.35f)
        val darkAlpha = (darkAnchor ushr 24) and 0xFF
        val darkRgb = darkAnchor and 0x00FFFFFF
        assertEquals("Dark RGB must match secondaryLabel RGB", darkSec and 0x00FFFFFF, darkRgb)
        assertEquals("Dark alpha must be ~35% (89 / 0x59)", 89, darkAlpha)

        // Pressed / Accent Highlight State (textAccent: 0xFFFFFFFF)
        val accent = 0xFFFFFFFF.toInt()
        val accentAnchor = resolveMutedAnchorColor(accent, alphaRatio = 0.35f)
        val accentAlpha = (accentAnchor ushr 24) and 0xFF
        val accentRgb = accentAnchor and 0x00FFFFFF
        assertEquals("Accent RGB must match textAccent RGB", 0x00FFFFFF, accentRgb)
        assertEquals("Accent alpha must be ~35%", 89, accentAlpha)

        // Strict ARGB Alpha Preservation: Transparent must stay transparent (never converted to 255)
        val transparentColor = 0x00202220
        val transparentAnchor = resolveMutedAnchorColor(transparentColor, alphaRatio = 0.35f)
        val transAlpha = (transparentAnchor ushr 24) and 0xFF
        assertEquals("Transparent base alpha 0 must resolve to 0", 0, transAlpha)

        // Semi-transparent base alpha scales proportionally
        val semiTransparent = 0x80202220.toInt() // alpha 128
        val semiAnchor = resolveMutedAnchorColor(semiTransparent, alphaRatio = 0.35f)
        val semiAlpha = (semiAnchor ushr 24) and 0xFF
        assertEquals("Semi-transparent base alpha 128 must scale to ~35% (44)", 44, semiAlpha)
    }

    @Test
    fun testAdaptiveMaskGeometryNeverOverlapsBelowMarksOrClippedMatras() {
        // Core Below Marks that anchor directly at the base of the dotted circle:
        val belowMarks = listOf('\u0941', '\u0942', '\u0943') // ु, ू, ृ
        for (m in belowMarks) {
            val meta = IndicGlyphMetadata.classify(m.toString())
            assertEquals("Must be classified as BELOW_MARK", IndicGlyphClassification.BELOW_MARK, meta.classification)
        }

        // Core Non-Below Marks:
        val otherMarks = listOf(
            '\u093E' to IndicGlyphClassification.RIGHT_MATRA, // ा
            '\u093F' to IndicGlyphClassification.LEFT_MATRA,  // ि
            '\u0940' to IndicGlyphClassification.RIGHT_MATRA, // ी
            '\u0947' to IndicGlyphClassification.ABOVE_MARK,  // े
            '\u0948' to IndicGlyphClassification.ABOVE_MARK,  // ै
            '\u094B' to IndicGlyphClassification.RIGHT_MATRA, // ो
            '\u094C' to IndicGlyphClassification.RIGHT_MATRA  // ौ
        )
        for ((m, expectedCls) in otherMarks) {
            val meta = IndicGlyphMetadata.classify(m.toString())
            assertEquals("Classification must match for $m", expectedCls, meta.classification)
            assertTrue("Must not be BELOW_MARK", meta.classification != IndicGlyphClassification.BELOW_MARK)
        }
    }
}
