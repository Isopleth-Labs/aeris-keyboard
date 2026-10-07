package com.aeris.engine.input.indic

import com.aeris.core.model.session.LayerType
import com.aeris.core.model.session.ShiftState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class HindiItransResolverTest {

    private lateinit var resolver: HindiItransResolver

    @Before
    fun setup() {
        resolver = HindiItransResolver()
    }

    private fun typeString(
        str: String,
        layer: LayerType = LayerType.ALPHA_LOWER,
        shift: ShiftState = ShiftState.OFF,
        isLiteral: Boolean = false
    ): String {
        var lastOutput = ""
        for (ch in str) {
            val token = ItransInputToken(
                character = ch,
                sourceLayer = layer,
                shiftState = if (ch.isUpperCase()) ShiftState.SHIFTED else shift,
                isLiteral = isLiteral
            )
            lastOutput = resolver.onTokenInput(token).resolvedUnicodeText
        }
        return lastOutput
    }

    // --- 1. RULE PARITY TEST ---
    @Test
    fun testRuleParityAndChecksum() {
        assertEquals("Total rule count must equal 218", 218, ItransRuleTable.TOTAL_RULE_COUNT)
        assertEquals("All rules list size must equal 218", 218, ItransRuleTable.ALL_RULES.size)
        assertEquals(
            "Traceability checksum must match pinned SHA-256",
            "0c9875d8cb696c9dd26620a4b986d0afad6e699414a880c8240b3c77f413c7b2",
            ItransRuleTable.TRACEABILITY_CHECKSUM
        )

        // Read physical traceability JSON file and verify checksum
        val possiblePaths = listOf(
            File("language-packs/hindi/mapping/phonetic_itrans_traceability.json"),
            File("../language-packs/hindi/mapping/phonetic_itrans_traceability.json")
        )
        val file = possiblePaths.firstOrNull { it.exists() }
        assertNotNull("phonetic_itrans_traceability.json must exist", file)

        val bytes = file!!.readBytes()
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        val hexString = digest.joinToString("") { "%02x".format(it) }
        assertEquals(
            "Traceability file SHA-256 must match pinned manifest checksum",
            ItransRuleTable.TRACEABILITY_CHECKSUM,
            hexString
        )

        // Parse JSON content and verify rule parity without depending on mocked Android org.json
        val jsonText = file.readText(Charsets.UTF_8)
        val ruleBlockRegex = Regex(
            """\{\s*"ruleIndex":\s*(\d+).*?"latinSequence":\s*"([^"]*)".*?"aerisCanonicalOutput":\s*"([^"]*)".*?"provenance":\s*"([^"]*)".*?\}""",
            RegexOption.DOT_MATCHES_ALL
        )
        val matches = ruleBlockRegex.findAll(jsonText).toList()
        assertEquals("Parsed rule count must equal 218", 218, matches.size)
        assertEquals("Runtime rule table count must equal 218", 218, ItransRuleTable.ALL_RULES.size)

        // 1-to-1 rule representation verification
        for (i in matches.indices) {
            val groups = matches[i].groupValues
            val ruleIndex = groups[1].toInt()
            val latinSequence = groups[2].replace("\\\\", "\\").replace("\\\"", "\"").replace("\\b", "\b")
            val aerisCanonicalOutput = groups[3].replace("\\\\", "\\").replace("\\\"", "\"").replace("\\b", "\b")
            val provenance = groups[4]

            val runtimeRule = ItransRuleTable.ALL_RULES[i]
            assertEquals("Rule index mismatch at index $i", ruleIndex, runtimeRule.ruleIndex)
            assertEquals("Latin sequence mismatch at index $i", latinSequence, runtimeRule.latinSequence)
            assertEquals("Canonical output mismatch for '$latinSequence'", aerisCanonicalOutput, runtimeRule.aerisCanonicalOutput)
            assertEquals("Provenance mismatch for '$latinSequence'", provenance, runtimeRule.provenance)
        }
    }

    // --- 2. 17 AUTHORITATIVE BENCHMARK WORDS ---
    @Test
    fun testAllSeventeenBenchmarkWords() {
        val testCases = listOf(
            "bhaarat" to "भारत",
            "bhaaShaa" to "भाषा",
            "hindii" to "हिन्दी",
            "namaste" to "नमस्ते",
            "samay" to "समय",
            "karma" to "कर्म",
            "prashna" to "प्रश्न",
            "kSetra" to "क्षेत्र",
            "j~naan" to "ज्ञान",
            "shraddhaa" to "श्रद्धा",
            "huuMM" to "हूँ",
            "duHkha" to "दुःख",
            ".ka" to "क़",
            ".fa" to "फ़",
            ".ja" to "ज़",
            ".Da" to "ड़",
            ".Dha" to "ढ़"
        )

        for ((input, expected) in testCases) {
            resolver.reset()
            typeString(input)
            val result = resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit
            assertEquals("Mismatch for benchmark word '$input'", expected, result)
        }
    }

    // --- 3. INTERMEDIATE STATE TESTS ---
    @Test
    fun testIntermediateStateTransitions() {
        // 1. k -> ka -> kaa
        resolver.reset()
        assertEquals("क्", resolver.onTokenInput(ItransInputToken('k')).resolvedUnicodeText)
        assertEquals("क", resolver.onTokenInput(ItransInputToken('a')).resolvedUnicodeText)
        assertEquals("का", resolver.onTokenInput(ItransInputToken('a')).resolvedUnicodeText)

        // 2. k -> kh -> kha
        resolver.reset()
        assertEquals("क्", resolver.onTokenInput(ItransInputToken('k')).resolvedUnicodeText)
        assertEquals("ख्", resolver.onTokenInput(ItransInputToken('h')).resolvedUnicodeText)
        assertEquals("ख", resolver.onTokenInput(ItransInputToken('a')).resolvedUnicodeText)

        // 3. s -> sh -> shr
        resolver.reset()
        assertEquals("स्", resolver.onTokenInput(ItransInputToken('s')).resolvedUnicodeText)
        assertEquals("श्", resolver.onTokenInput(ItransInputToken('h')).resolvedUnicodeText)
        assertEquals("श्र्", resolver.onTokenInput(ItransInputToken('r')).resolvedUnicodeText)

        // 4. j -> j~ -> j~n -> j~na -> j~naa
        resolver.reset()
        assertEquals("ज्", resolver.onTokenInput(ItransInputToken('j')).resolvedUnicodeText)
        assertEquals("ज्~", resolver.onTokenInput(ItransInputToken('~')).resolvedUnicodeText)
        assertEquals("ज्ञ्", resolver.onTokenInput(ItransInputToken('n')).resolvedUnicodeText)
        assertEquals("ज्ञ", resolver.onTokenInput(ItransInputToken('a')).resolvedUnicodeText)
        assertEquals("ज्ञा", resolver.onTokenInput(ItransInputToken('a')).resolvedUnicodeText)

        // 5. . -> .D -> .Dh -> .Dha
        resolver.reset()
        assertEquals(".", resolver.onTokenInput(ItransInputToken('.')).resolvedUnicodeText)
        assertEquals("ड़्", resolver.onTokenInput(ItransInputToken('D')).resolvedUnicodeText)
        assertEquals("ढ़्", resolver.onTokenInput(ItransInputToken('h')).resolvedUnicodeText)
        assertEquals("ढ़", resolver.onTokenInput(ItransInputToken('a')).resolvedUnicodeText)

        // 6. k -> kS -> kSe
        resolver.reset()
        assertEquals("क्", resolver.onTokenInput(ItransInputToken('k')).resolvedUnicodeText)
        assertEquals("क्ष्", resolver.onTokenInput(ItransInputToken('S')).resolvedUnicodeText)
        assertEquals("क्षे", resolver.onTokenInput(ItransInputToken('e')).resolvedUnicodeText)
    }

    // --- 4. REVERSIBLE BACKSPACE TESTS ---
    @Test
    fun testReversibleBackspace() {
        // kaa -> ka -> k -> empty
        resolver.reset()
        typeString("kaa")
        assertEquals("का", resolver.currentResolvedText)
        assertEquals("क", resolver.onBackspace().resolvedUnicodeText)
        assertEquals("क्", resolver.onBackspace().resolvedUnicodeText)
        assertEquals("", resolver.onBackspace().resolvedUnicodeText)
        assertFalse(resolver.isComposing)

        // kSe -> kS -> k -> empty
        resolver.reset()
        typeString("kSe")
        assertEquals("क्षे", resolver.currentResolvedText)
        assertEquals("क्ष्", resolver.onBackspace().resolvedUnicodeText)
        assertEquals("क्", resolver.onBackspace().resolvedUnicodeText)
        assertEquals("", resolver.onBackspace().resolvedUnicodeText)

        // shr -> sh -> s -> empty
        resolver.reset()
        typeString("shr")
        assertEquals("श्र्", resolver.currentResolvedText)
        assertEquals("श्", resolver.onBackspace().resolvedUnicodeText)
        assertEquals("स्", resolver.onBackspace().resolvedUnicodeText)
        assertEquals("", resolver.onBackspace().resolvedUnicodeText)
    }

    // --- 5. SEMANTIC SHIFT & CASE SENSITIVITY ---
    @Test
    fun testSemanticShiftDistinctions() {
        // s != S (स vs ष)
        resolver.reset()
        typeString("sa")
        assertEquals("स", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)
        resolver.reset()
        typeString("Sa")
        assertEquals("ष", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)

        // t != T (त vs ट)
        resolver.reset()
        typeString("ta")
        assertEquals("त", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)
        resolver.reset()
        typeString("Ta")
        assertEquals("ट", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)

        // d != D (द vs ड)
        resolver.reset()
        typeString("da")
        assertEquals("द", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)
        resolver.reset()
        typeString("Da")
        assertEquals("ड", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)

        // n != N (न vs ण)
        resolver.reset()
        typeString("na")
        assertEquals("न", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)
        resolver.reset()
        typeString("Na")
        assertEquals("ण", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)

        // r != R (र vs र्‍ eyelash ra)
        resolver.reset()
        typeString("r")
        assertEquals("र", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)
        resolver.reset()
        typeString("R")
        assertEquals("र्\u200D", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)
    }

    // --- 6. EXPLICIT VS IMPLICIT VIRAMA ---
    @Test
    fun testExplicitVsImplicitVirama() {
        // Implicit pending virama: 'k' -> 'क्' (composing), but on SPACE -> 'क '
        resolver.reset()
        typeString("k")
        assertEquals("क्", resolver.currentResolvedText)
        val implicitResult = resolver.onBoundaryAction(ResolverBoundaryAction.SPACE)
        assertEquals("क", implicitResult.textToCommit)
        assertEquals(" ", implicitResult.separatorToCommit)

        // Explicit virama: 'k^' -> 'क्' (composing), on SPACE -> 'क् '
        resolver.reset()
        typeString("k^")
        assertEquals("क्", resolver.currentResolvedText)
        val explicitResult = resolver.onBoundaryAction(ResolverBoundaryAction.SPACE)
        assertEquals("क्", explicitResult.textToCommit)
        assertEquals(" ", explicitResult.separatorToCommit)

        // Explicit virama with ZWJ and ZWNJ
        resolver.reset()
        typeString("k^+")
        assertEquals("क्\u200D", resolver.currentResolvedText)

        resolver.reset()
        typeString("k^_")
        assertEquals("क्\u200C", resolver.currentResolvedText)
    }

    // --- 7. DOT-PREFIX NUKTA VS LITERAL PERIOD ---
    @Test
    fun testDotPrefixAndLiteralPeriod() {
        // Valid nuktas
        resolver.reset()
        typeString(".k")
        assertEquals("क़", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)

        resolver.reset()
        typeString(".D")
        assertEquals("ड़", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)

        resolver.reset()
        typeString(".Dh")
        assertEquals("ढ़", resolver.onBoundaryAction(ResolverBoundaryAction.SPACE).textToCommit)

        // Standalone dot followed by space
        resolver.reset()
        typeString(".")
        val dotSpace = resolver.onBoundaryAction(ResolverBoundaryAction.SPACE)
        assertEquals(".", dotSpace.textToCommit)

        // Literal dot from symbol layer (?123)
        resolver.reset()
        val symDot = ItransInputToken('.', sourceLayer = LayerType.SYMBOLS_1, isLiteral = true)
        val out = resolver.onTokenInput(symDot)
        assertEquals(".", out.resolvedUnicodeText)
    }

    // --- 8. BOUNDARY ACTIONS MATRIX ---
    @Test
    fun testBoundaryMatrix() {
        // SPACE
        resolver.reset()
        typeString("bhaarat")
        val spaceRes = resolver.onBoundaryAction(ResolverBoundaryAction.SPACE)
        assertEquals("भारत", spaceRes.textToCommit)
        assertEquals(" ", spaceRes.separatorToCommit)
        assertTrue(spaceRes.shouldClearComposing)
        assertFalse(resolver.isComposing)

        // PUNCTUATION
        resolver.reset()
        typeString("hindii")
        val puncRes = resolver.onBoundaryAction(ResolverBoundaryAction.PUNCTUATION, separator = "।")
        assertEquals("हिन्दी", puncRes.textToCommit)
        assertEquals("।", puncRes.separatorToCommit)
        assertFalse(resolver.isComposing)

        // ENTER
        resolver.reset()
        typeString("namaste")
        val enterRes = resolver.onBoundaryAction(ResolverBoundaryAction.ENTER, separator = "\n")
        assertEquals("नमस्ते", enterRes.textToCommit)
        assertEquals("\n", enterRes.separatorToCommit)
        assertFalse(resolver.isComposing)

        // CANDIDATE_ACCEPTANCE
        resolver.reset()
        typeString("samay")
        val candRes = resolver.onBoundaryAction(ResolverBoundaryAction.CANDIDATE_ACCEPTANCE)
        assertEquals("समय", candRes.textToCommit)
        assertEquals("", candRes.separatorToCommit)
        assertFalse(resolver.isComposing)
    }
}
