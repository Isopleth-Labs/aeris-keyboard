package com.aeris.runtime.transliteration

import com.aeris.core.model.transliteration.TransliterationLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Host/JVM Production Contract Test for Candidate Script Isolation.
 *
 * Verifies on shipping INT8 models:
 * 1. Tokenizer vocabulary script purity (Devanagari, Gujarati, Gurmukhi).
 * 2. Focused hi-IN 'namaste' candidate #2 Unicode code point inspection:
 *    Confirming U+0947 (DEVANAGARI VOWEL SIGN E) vs U+0A47 (GURMUKHI VOWEL SIGN EE).
 * 3. Multilingual switch cycle script isolation.
 * 4. Bounded probe set script isolation across all 4 V1 languages.
 */
class CandidateScriptIsolationHostContractTest {

    enum class AllowedScript {
        DEVANAGARI,
        GUJARATI,
        GURMUKHI
    }

    private fun formatCodePoints(s: String): String {
        return s.map { c ->
            val hex = "%04X".format(c.code)
            val name = try {
                Character.getName(c.code) ?: "UNKNOWN"
            } catch (_: Exception) {
                "UNKNOWN"
            }
            "U+$hex ($name)"
        }.joinToString(" ")
    }

    private fun validateCandidateScript(
        candidate: String,
        expectedScript: AllowedScript,
        inputWord: String,
        languageTag: String
    ) {
        for (i in candidate.indices) {
            val c = candidate[i]
            val code = c.code

            // Allowed neutral characters according to existing tokenizer contract
            val isNeutral = (c in '0'..'9') ||
                    (c in listOf(' ', '\t', '\n', '-', '\'', '.', ',', '!', '?', '।', '॥', 'ऽ', 'ॐ', 'ੴ', '\u200C', '\u200D')) ||
                    (expectedScript == AllowedScript.DEVANAGARI && c in '\u0966'..'\u096F') ||
                    (expectedScript == AllowedScript.GUJARATI && c in '\u0AE6'..'\u0AEF') ||
                    (expectedScript == AllowedScript.GURMUKHI && c in '\u0A66'..'\u0A6F')

            if (isNeutral) continue

            when (expectedScript) {
                AllowedScript.DEVANAGARI -> {
                    val isDevanagari = code in 0x0900..0x097F
                    val isCrossGurmukhi = code in 0x0A00..0x0A7F
                    val isCrossGujarati = code in 0x0A80..0x0AFF
                    assertFalse(
                        "CROSS_SCRIPT_CONTAMINATION: Gurmukhi U+%04X in $languageTag candidate '$candidate' for input '$inputWord'".format(code),
                        isCrossGurmukhi
                    )
                    assertFalse(
                        "CROSS_SCRIPT_CONTAMINATION: Gujarati U+%04X in $languageTag candidate '$candidate' for input '$inputWord'".format(code),
                        isCrossGujarati
                    )
                    assertTrue(
                        "NON_DEVANAGARI_CHARACTER: Unexpected U+%04X in $languageTag candidate '$candidate' for input '$inputWord'".format(code),
                        isDevanagari
                    )
                }
                AllowedScript.GUJARATI -> {
                    val isGujarati = code in 0x0A80..0x0AFF
                    val isCrossDevanagari = code in 0x0900..0x097F
                    val isCrossGurmukhi = code in 0x0A00..0x0A7F
                    assertFalse(
                        "CROSS_SCRIPT_CONTAMINATION: Devanagari U+%04X in $languageTag candidate '$candidate' for input '$inputWord'".format(code),
                        isCrossDevanagari
                    )
                    assertFalse(
                        "CROSS_SCRIPT_CONTAMINATION: Gurmukhi U+%04X in $languageTag candidate '$candidate' for input '$inputWord'".format(code),
                        isCrossGurmukhi
                    )
                    assertTrue(
                        "NON_GUJARATI_CHARACTER: Unexpected U+%04X in $languageTag candidate '$candidate' for input '$inputWord'".format(code),
                        isGujarati
                    )
                }
                AllowedScript.GURMUKHI -> {
                    val isGurmukhi = code in 0x0A00..0x0A7F
                    val isCrossDevanagari = code in 0x0900..0x097F
                    val isCrossGujarati = code in 0x0A80..0x0AFF
                    assertFalse(
                        "CROSS_SCRIPT_CONTAMINATION: Devanagari U+%04X in $languageTag candidate '$candidate' for input '$inputWord'".format(code),
                        isCrossDevanagari
                    )
                    assertFalse(
                        "CROSS_SCRIPT_CONTAMINATION: Gujarati U+%04X in $languageTag candidate '$candidate' for input '$inputWord'".format(code),
                        isCrossGujarati
                    )
                    assertTrue(
                        "NON_GURMUKHI_CHARACTER: Unexpected U+%04X in $languageTag candidate '$candidate' for input '$inputWord'".format(code),
                        isGurmukhi
                    )
                }
            }
        }
    }

    @Test
    fun testTokenizerVocabularyScriptPurity() {
        // Devanagari tokenizer purity
        for (tok in DevanagariRuntimeTokenizer.vocab) {
            for (c in tok) {
                if (c in '0'..'9' || c in listOf(' ', '-', '\'', '.', ',', '!', '?', '।', '॥')) continue
                assertFalse("Devanagari tokenizer vocab must have NO Gurmukhi characters: $tok", c.code in 0x0A00..0x0A7F)
                assertFalse("Devanagari tokenizer vocab must have NO Gujarati characters: $tok", c.code in 0x0A80..0x0AFF)
            }
        }
        // Gujarati tokenizer purity
        for (tok in GujaratiRuntimeTokenizer.vocab) {
            for (c in tok) {
                if (c in '0'..'9' || c in listOf(' ', '-', '\'', '.', ',', '!', '?', '।', '॥')) continue
                assertFalse("Gujarati tokenizer vocab must have NO Devanagari characters: $tok", c.code in 0x0900..0x097F)
                assertFalse("Gujarati tokenizer vocab must have NO Gurmukhi characters: $tok", c.code in 0x0A00..0x0A7F)
            }
        }
        // Gurmukhi tokenizer purity
        for (tok in GurmukhiRuntimeTokenizer.vocab) {
            for (c in tok) {
                if (c in '0'..'9' || c in listOf(' ', '-', '\'', '.', ',', '!', '?', '।', '॥')) continue
                assertFalse("Gurmukhi tokenizer vocab must have NO Devanagari characters: $tok", c.code in 0x0900..0x097F)
                assertFalse("Gurmukhi tokenizer vocab must have NO Gujarati characters: $tok", c.code in 0x0A80..0x0AFF)
            }
        }
        println("TOKENIZER_VOCABULARY_PURITY = PASS")
    }

    @Test
    fun testFocusedHiNamasteCandidateCodePoints() {
        val hiDesc = TransliterationModelRegistry.HINDI_DESCRIPTOR
        val hiBackend = OnnxKVCacheInferenceBackend.loadInt8(null, hiDesc)

        val cands = hiBackend.inferCandidates(TransliterationLanguage.HINDI, "namaste", 3, emptyList()).map { it.text }
        println("hi-IN 'namaste' candidates:")
        cands.forEachIndexed { idx, c ->
            println("  #$idx: '$c' -> ${formatCodePoints(c)}")
        }

        assertTrue("Must yield at least 2 candidates", cands.size >= 2)
        val cand2 = cands[1]
        val cand2Cps = cand2.map { "U+%04X".format(it.code) }
        println("Candidate #2: '$cand2' -> $cand2Cps")

        val hasDevanagariE = cand2.contains('\u0947')
        val hasGurmukhiEE = cand2.contains('\u0A47')

        println("contains_U+0947_DEVANAGARI_VOWEL_SIGN_E  = $hasDevanagariE")
        println("contains_U+0A47_GURMUKHI_VOWEL_SIGN_EE = $hasGurmukhiEE")

        assertTrue("Candidate #2 MUST contain U+0947", hasDevanagariE)
        assertFalse("Candidate #2 MUST NOT contain U+0A47", hasGurmukhiEE)

        validateCandidateScript(cand2, AllowedScript.DEVANAGARI, "namaste", "hi-IN")
        hiBackend.close()
    }

    @Test
    fun testLanguageSwitchCycleScriptIsolation() {
        val switchSteps = listOf(
            Triple("hi-IN", "namaste", AllowedScript.DEVANAGARI),
            Triple("gu-IN", "kem", AllowedScript.GUJARATI),
            Triple("pa-IN", "sat", AllowedScript.GURMUKHI),
            Triple("mr-IN", "namaskar", AllowedScript.DEVANAGARI),
            Triple("pa-IN", "punjab", AllowedScript.GURMUKHI),
            Triple("hi-IN", "namaste", AllowedScript.DEVANAGARI)
        )

        for ((stepIdx, step) in switchSteps.withIndex()) {
            val (tag, word, expectedScript) = step
            val desc = TransliterationModelRegistry.getDescriptor(tag)!!
            val backend = OnnxKVCacheInferenceBackend.loadInt8(null, desc)

            val langEnum = when (tag) {
                "hi-IN" -> TransliterationLanguage.HINDI
                "mr-IN" -> TransliterationLanguage.MARATHI
                "gu-IN" -> TransliterationLanguage.GUJARATI
                "pa-IN" -> TransliterationLanguage.PUNJABI
                else -> error("Unknown $tag")
            }

            val cands = backend.inferCandidates(langEnum, word, 3, emptyList()).map { it.text }
            println("Step ${stepIdx + 1} [$tag, '$word'] -> $cands")
            cands.forEach { c ->
                println("    '$c' -> ${formatCodePoints(c)}")
                validateCandidateScript(c, expectedScript, word, tag)
            }

            if (tag == "hi-IN" && word == "namaste" && cands.size >= 2) {
                val stepCand2 = cands[1]
                assertTrue("Switch step hi-IN candidate 2 must contain U+0947", stepCand2.contains('\u0947'))
                assertFalse("Switch step hi-IN candidate 2 must not contain U+0A47", stepCand2.contains('\u0A47'))
            }

            backend.close()
        }
    }

    @Test
    fun testBoundedMultilingualProbeSetScriptIsolation() {
        val probeSuite = listOf(
            Triple(
                "hi-IN",
                AllowedScript.DEVANAGARI,
                listOf("namaste", "bharat", "kya", "accha", "dhanyawad", "ghar", "main", "pyar")
            ),
            Triple(
                "mr-IN",
                AllowedScript.DEVANAGARI,
                listOf("namaskar", "kasa", "ahe", "bharat", "dhanyavad", "ghar")
            ),
            Triple(
                "gu-IN",
                AllowedScript.GUJARATI,
                listOf("kem", "chho", "bharat", "gujarat", "abhaar", "tame", "saaru")
            ),
            Triple(
                "pa-IN",
                AllowedScript.GURMUKHI,
                listOf("sat", "shri", "akal", "punjab", "mera", "naam", "tussi", "haal", "hai", "ki")
            )
        )

        var count = 0
        for ((tag, script, words) in probeSuite) {
            val desc = TransliterationModelRegistry.getDescriptor(tag)!!
            val backend = OnnxKVCacheInferenceBackend.loadInt8(null, desc)

            val langEnum = when (tag) {
                "hi-IN" -> TransliterationLanguage.HINDI
                "mr-IN" -> TransliterationLanguage.MARATHI
                "gu-IN" -> TransliterationLanguage.GUJARATI
                "pa-IN" -> TransliterationLanguage.PUNJABI
                else -> error("Unknown $tag")
            }

            for (w in words) {
                val cands = backend.inferCandidates(langEnum, w, 3, emptyList()).map { it.text }
                for (c in cands) {
                    count++
                    validateCandidateScript(c, script, w, tag)
                }
            }
            backend.close()
        }
        println("TOTAL_PROBE_CANDIDATES_TESTED = $count (ALL_SCRIPT_ISOLATED)")
    }
}
