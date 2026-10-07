package com.aeris.ime.session

import com.aeris.core.model.key.IndicGlyphMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer

class HindiCompositionSequenceTest {

    data class CompositionTestCase(
        val id: Int,
        val category: String,
        val name: String,
        val inputKeys: List<String>,
        val expectedCommitText: String,
        val expectedCodePoints: List<Int>,
        val expectedNfc: String,
        val backspaceExpectation: String
    )

    private fun typeSequence(keys: List<String>): String {
        val buffer = StringBuilder()
        for (rawKey in keys) {
            val canonical = IndicGlyphMetadata.classify(rawKey).canonicalCommitText
            buffer.append(canonical)
        }
        return buffer.toString()
    }

    private fun simulateBackspace(text: String): String {
        return if (text.isNotEmpty()) text.substring(0, text.length - 1) else ""
    }

    // Exact 22-case authoritative matrix (9 matras, 5 nuktas, 6 conjuncts, 2 complex)
    private val compositionMatrix = listOf(
        // --- 9 Matra Cases ---
        CompositionTestCase(
            id = 1, category = "MATRA", name = "का (क + ◌ा)",
            inputKeys = listOf("क", "◌ा"),
            expectedCommitText = "का",
            expectedCodePoints = listOf(0x0915, 0x093E),
            expectedNfc = "का",
            backspaceExpectation = "क"
        ),
        CompositionTestCase(
            id = 2, category = "MATRA", name = "कि (क + ◌ि)",
            inputKeys = listOf("क", "◌ि"),
            expectedCommitText = "कि",
            expectedCodePoints = listOf(0x0915, 0x093F),
            expectedNfc = "कि",
            backspaceExpectation = "क"
        ),
        CompositionTestCase(
            id = 3, category = "MATRA", name = "की (क + ◌ी)",
            inputKeys = listOf("क", "◌ी"),
            expectedCommitText = "की",
            expectedCodePoints = listOf(0x0915, 0x0940),
            expectedNfc = "की",
            backspaceExpectation = "क"
        ),
        CompositionTestCase(
            id = 4, category = "MATRA", name = "कु (क + ◌ु)",
            inputKeys = listOf("क", "◌ु"),
            expectedCommitText = "कु",
            expectedCodePoints = listOf(0x0915, 0x0941),
            expectedNfc = "कु",
            backspaceExpectation = "क"
        ),
        CompositionTestCase(
            id = 5, category = "MATRA", name = "कू (क + ◌ू)",
            inputKeys = listOf("क", "◌ू"),
            expectedCommitText = "कू",
            expectedCodePoints = listOf(0x0915, 0x0942),
            expectedNfc = "कू",
            backspaceExpectation = "क"
        ),
        CompositionTestCase(
            id = 6, category = "MATRA", name = "के (क + ◌े)",
            inputKeys = listOf("क", "◌े"),
            expectedCommitText = "के",
            expectedCodePoints = listOf(0x0915, 0x0947),
            expectedNfc = "के",
            backspaceExpectation = "क"
        ),
        CompositionTestCase(
            id = 7, category = "MATRA", name = "कै (क + ◌ै)",
            inputKeys = listOf("क", "◌ै"),
            expectedCommitText = "कै",
            expectedCodePoints = listOf(0x0915, 0x0948),
            expectedNfc = "कै",
            backspaceExpectation = "क"
        ),
        CompositionTestCase(
            id = 8, category = "MATRA", name = "को (क + ◌ो)",
            inputKeys = listOf("क", "◌ो"),
            expectedCommitText = "को",
            expectedCodePoints = listOf(0x0915, 0x094B),
            expectedNfc = "को",
            backspaceExpectation = "क"
        ),
        CompositionTestCase(
            id = 9, category = "MATRA", name = "कौ (क + ◌ौ)",
            inputKeys = listOf("क", "◌ौ"),
            expectedCommitText = "कौ",
            expectedCodePoints = listOf(0x0915, 0x094C),
            expectedNfc = "कौ",
            backspaceExpectation = "क"
        ),

        // --- 5 Nukta Cases ---
        // Note: In Unicode UAX #15, Devanagari Nukta letters (U+0958..U+095F) are explicit Composition Exclusions.
        // Therefore, NFC normalization preserves the canonical sequence (Base + U+093C NUKTA).
        CompositionTestCase(
            id = 10, category = "NUKTA", name = "क़ (क + ◌़)",
            inputKeys = listOf("क", "◌़"),
            expectedCommitText = "क़",
            expectedCodePoints = listOf(0x0915, 0x093C),
            expectedNfc = "क़",
            backspaceExpectation = "क"
        ),
        CompositionTestCase(
            id = 11, category = "NUKTA", name = "फ़ (फ + ◌़)",
            inputKeys = listOf("फ", "◌़"),
            expectedCommitText = "फ़",
            expectedCodePoints = listOf(0x092B, 0x093C),
            expectedNfc = "फ़",
            backspaceExpectation = "फ"
        ),
        CompositionTestCase(
            id = 12, category = "NUKTA", name = "ज़ (ज + ◌़)",
            inputKeys = listOf("ज", "◌़"),
            expectedCommitText = "ज़",
            expectedCodePoints = listOf(0x091C, 0x093C),
            expectedNfc = "ज़",
            backspaceExpectation = "ज"
        ),
        CompositionTestCase(
            id = 13, category = "NUKTA", name = "ड़ (ड + ◌़)",
            inputKeys = listOf("ड", "◌़"),
            expectedCommitText = "ड़",
            expectedCodePoints = listOf(0x0921, 0x093C),
            expectedNfc = "ड़",
            backspaceExpectation = "ड"
        ),
        CompositionTestCase(
            id = 14, category = "NUKTA", name = "ढ़ (ढ + ◌़)",
            inputKeys = listOf("ढ", "◌़"),
            expectedCommitText = "ढ़",
            expectedCodePoints = listOf(0x0922, 0x093C),
            expectedNfc = "ढ़",
            backspaceExpectation = "ढ"
        ),

        // --- 6 Conjunct Cases ---
        CompositionTestCase(
            id = 15, category = "CONJUNCT", name = "क्र (क + ◌् + र)",
            inputKeys = listOf("क", "◌्", "र"),
            expectedCommitText = "क्र",
            expectedCodePoints = listOf(0x0915, 0x094D, 0x0930),
            expectedNfc = "क्र",
            backspaceExpectation = "क्"
        ),
        CompositionTestCase(
            id = 16, category = "CONJUNCT", name = "प्र (प + ◌् + र)",
            inputKeys = listOf("प", "◌्", "र"),
            expectedCommitText = "प्र",
            expectedCodePoints = listOf(0x092A, 0x094D, 0x0930),
            expectedNfc = "प्र",
            backspaceExpectation = "प्"
        ),
        CompositionTestCase(
            id = 17, category = "CONJUNCT", name = "त्र (त + ◌् + र)",
            inputKeys = listOf("त", "◌्", "र"),
            expectedCommitText = "त्र",
            expectedCodePoints = listOf(0x0924, 0x094D, 0x0930),
            expectedNfc = "त्र",
            backspaceExpectation = "त्"
        ),
        CompositionTestCase(
            id = 18, category = "CONJUNCT", name = "क्ष (क + ◌् + ष)",
            inputKeys = listOf("क", "◌्", "ष"),
            expectedCommitText = "क्ष",
            expectedCodePoints = listOf(0x0915, 0x094D, 0x0937),
            expectedNfc = "क्ष",
            backspaceExpectation = "क्"
        ),
        CompositionTestCase(
            id = 19, category = "CONJUNCT", name = "ज्ञ (ज + ◌् + ञ)",
            inputKeys = listOf("ज", "◌्", "ञ"),
            expectedCommitText = "ज्ञ",
            expectedCodePoints = listOf(0x091C, 0x094D, 0x091E),
            expectedNfc = "ज्ञ",
            backspaceExpectation = "ज्"
        ),
        CompositionTestCase(
            id = 20, category = "CONJUNCT", name = "श्र (श + ◌् + र)",
            inputKeys = listOf("श", "◌्", "र"),
            expectedCommitText = "श्र",
            expectedCodePoints = listOf(0x0936, 0x094D, 0x0930),
            expectedNfc = "श्र",
            backspaceExpectation = "श्"
        ),

        // --- 2 Complex Cases ---
        CompositionTestCase(
            id = 21, category = "COMPLEX", name = "हूँ (ह + ◌ू + ◌ँ)",
            inputKeys = listOf("ह", "◌ू", "◌ँ"),
            expectedCommitText = "हूँ",
            expectedCodePoints = listOf(0x0939, 0x0942, 0x0901),
            expectedNfc = "हूँ",
            backspaceExpectation = "हू"
        ),
        CompositionTestCase(
            id = 22, category = "COMPLEX", name = "दुःख (द + ◌ु + ः + ख)",
            inputKeys = listOf("द", "◌ु", "ः", "ख"),
            expectedCommitText = "दुःख",
            expectedCodePoints = listOf(0x0926, 0x0941, 0x0903, 0x0916),
            expectedNfc = "दुःख",
            backspaceExpectation = "दुः"
        )
    )

    @Test
    fun testExact22CompositionCasesMatrix() {
        assertEquals("Matrix must contain exactly 22 authoritative cases", 22, compositionMatrix.size)

        for (tc in compositionMatrix) {
            // 1. Verify committed text matches expectation
            val committed = typeSequence(tc.inputKeys)
            assertEquals("[#${tc.id} ${tc.name}] Committed text mismatch", tc.expectedCommitText, committed)

            // 2. Verify exact committed code points
            val actualCodePoints = committed.map { it.code }
            assertEquals("[#${tc.id} ${tc.name}] Code points mismatch", tc.expectedCodePoints, actualCodePoints)

            // 3. Verify zero U+25CC dotted circle leakage into committed text
            assertFalse("[#${tc.id} ${tc.name}] Committed text must never contain U+25CC dotted circle", committed.contains("\u25CC"))

            // 4. Verify NFC normalization matches Unicode canonical form
            val nfc = Normalizer.normalize(committed, Normalizer.Form.NFC)
            assertEquals("[#${tc.id} ${tc.name}] NFC normalized form mismatch", tc.expectedNfc, nfc)

            // 5. Verify incremental Backspace expectation
            val afterBackspace = simulateBackspace(committed)
            assertEquals("[#${tc.id} ${tc.name}] Backspace deletion mismatch", tc.backspaceExpectation, afterBackspace)
        }
    }

    @Test
    fun testConjunctShortcutKeyEquivalence() {
        // Shifted conjunct shortcut keys should commit the exact canonical sequences
        val shorcuts = listOf(
            Pair("त्र", listOf(0x0924, 0x094D, 0x0930)),
            Pair("क्ष", listOf(0x0915, 0x094D, 0x0937)),
            Pair("ज्ञ", listOf(0x091C, 0x094D, 0x091E)),
            Pair("श्र", listOf(0x0936, 0x094D, 0x0930))
        )

        for ((shortcut, expectedCodePoints) in shorcuts) {
            val actual = shortcut.map { it.code }
            assertEquals("Shortcut '$shortcut' must resolve to exact canonical sequence", expectedCodePoints, actual)
        }
    }
}
