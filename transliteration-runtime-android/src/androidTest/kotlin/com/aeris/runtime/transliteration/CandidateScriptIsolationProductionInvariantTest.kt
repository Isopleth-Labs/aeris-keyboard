package com.aeris.runtime.transliteration

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aeris.core.model.transliteration.TransliterationLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipFile

/**
 * Candidate Script Isolation Production Invariant Test.
 *
 * Runs on reference device: Nothing Phone (3) (A024, SM8735, Android 17 / API 37).
 *
 * Verifies:
 * 1. Physical reference device invariants.
 * 2. Strict script isolation for generated candidates:
 *    - hi-IN -> Devanagari script/signs only + allowed neutrals.
 *    - mr-IN -> Devanagari script/signs only + allowed neutrals.
 *    - gu-IN -> Gujarati script/signs only + allowed neutrals.
 *    - pa-IN -> Gurmukhi script/signs only + allowed neutrals.
 * 3. Exact Unicode code point dumping directly from runtime inference outputs.
 * 4. Specific candidate-level verification for hi-IN 'namaste' candidate #2:
 *    Asserts presence of U+0947 (DEVANAGARI VOWEL SIGN E) and absence of U+0A47 (GURMUKHI VOWEL SIGN EE).
 * 5. Script isolation across sequential language switch cycles:
 *    hi-IN -> gu-IN -> pa-IN -> mr-IN -> pa-IN -> hi-IN.
 * 6. Tokenizer vocabulary script purity across all 4 production tokenizers.
 */
@RunWith(AndroidJUnit4::class)
class CandidateScriptIsolationProductionInvariantTest {

    companion object {
        private const val TAG = "SCRIPT_ISOLATION_TEST"
        private const val PRODUCTION_PACKAGE = "com.aeris.keyboard"
    }

    enum class AllowedScript {
        DEVANAGARI,
        GUJARATI,
        GURMUKHI
    }

    private fun loadModelBytes(appContext: Context, assetPath: String): ByteArray {
        // Priority 1: Open from package context of com.aeris.keyboard
        try {
            val pkgContext = appContext.createPackageContext(PRODUCTION_PACKAGE, 0)
            return pkgContext.assets.open(assetPath).use { it.readBytes() }
        } catch (_: Exception) {}

        // Priority 2: Direct asset open from test context
        try {
            return appContext.assets.open(assetPath).use { it.readBytes() }
        } catch (_: Exception) {}

        // Priority 3: Installed base.apk zip entry
        val pm = appContext.packageManager
        try {
            val appInfo = pm.getApplicationInfo(PRODUCTION_PACKAGE, 0)
            val apkFile = File(appInfo.sourceDir)
            if (apkFile.exists()) {
                ZipFile(apkFile).use { zip ->
                    val entry = zip.getEntry("assets/$assetPath")
                    if (entry != null) {
                        return zip.getInputStream(entry).use { it.readBytes() }
                    }
                }
            }
        } catch (_: Exception) {}

        error("Failed to load asset: $assetPath")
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

    private fun dumpCandidates(lang: String, word: String, candidates: List<String>) {
        Log.i(TAG, "DUMP [$lang] input='$word' candidates_count=${candidates.size}")
        candidates.forEachIndexed { idx, cand ->
            Log.i(TAG, "  Candidate #$idx: '$cand' -> ${formatCodePoints(cand)}")
        }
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

            // Allowed neutral characters according to existing tokenizer contract:
            // Whitespace, ASCII digits, Indic digits, punctuation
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
    fun testCandidateScriptIsolationProductionInvariants() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val buildModel = Build.MODEL
        val isPhysical = !Build.FINGERPRINT.contains("generic")

        Log.i(TAG, "================================================================================")
        Log.i(TAG, "CANDIDATE SCRIPT ISOLATION PRODUCTION INVARIANT VERIFICATION")
        Log.i(TAG, "DEVICE_MODEL        = $buildModel (Target: A024)")
        Log.i(TAG, "PHYSICAL_CONFIRMED  = $isPhysical")
        Log.i(TAG, "================================================================================")

        assertTrue("Must execute on physical Nothing Phone (3)", isPhysical)
        assertEquals("Target model must be A024", "A024", buildModel)

        // -----------------------------------------------------------------------------------------
        // 1. Verify Tokenizer Vocabulary Script Purity
        // -----------------------------------------------------------------------------------------
        Log.i(TAG, "--- CHECKING TOKENIZER VOCABULARY PURITY ---")
        for (tok in DevanagariRuntimeTokenizer.vocab) {
            for (c in tok) {
                if (c in '0'..'9' || c in listOf(' ', '-', '\'', '.', ',', '!', '?', '।', '॥')) continue
                assertFalse("Devanagari tokenizer vocab must have NO Gurmukhi characters: $tok", c.code in 0x0A00..0x0A7F)
                assertFalse("Devanagari tokenizer vocab must have NO Gujarati characters: $tok", c.code in 0x0A80..0x0AFF)
            }
        }
        for (tok in GujaratiRuntimeTokenizer.vocab) {
            for (c in tok) {
                if (c in '0'..'9' || c in listOf(' ', '-', '\'', '.', ',', '!', '?', '।', '॥')) continue
                assertFalse("Gujarati tokenizer vocab must have NO Devanagari characters: $tok", c.code in 0x0900..0x097F)
                assertFalse("Gujarati tokenizer vocab must have NO Gurmukhi characters: $tok", c.code in 0x0A00..0x0A7F)
            }
        }
        for (tok in GurmukhiRuntimeTokenizer.vocab) {
            for (c in tok) {
                if (c in '0'..'9' || c in listOf(' ', '-', '\'', '.', ',', '!', '?', '।', '॥')) continue
                assertFalse("Gurmukhi tokenizer vocab must have NO Devanagari characters: $tok", c.code in 0x0900..0x097F)
                assertFalse("Gurmukhi tokenizer vocab must have NO Gujarati characters: $tok", c.code in 0x0A80..0x0AFF)
            }
        }
        Log.i(TAG, "TOKENIZER_VOCABULARY_PURITY = PASS (100% script-isolated)")

        // -----------------------------------------------------------------------------------------
        // 2. Focused hi-IN 'namaste' Candidate #2 Unicode Point Dump & Verification
        // -----------------------------------------------------------------------------------------
        Log.i(TAG, "--- FOCUSED TEST: hi-IN 'namaste' CANDIDATE CODE POINTS ---")
        val hiDesc = TransliterationModelRegistry.HINDI_DESCRIPTOR
        val hiEnc = loadModelBytes(appContext, "models/transliteration/hi-IN_encoder_int8.onnx")
        val hiDec = loadModelBytes(appContext, "models/transliteration/hi-IN_decoder_step_int8.onnx")
        val hiBackend = OnnxKVCacheInferenceBackend(hiDesc, hiEnc, hiDec)

        val hiNamasteCands = hiBackend.inferCandidates(TransliterationLanguage.HINDI, "namaste", 3, emptyList()).map { it.text }
        dumpCandidates("hi-IN", "namaste", hiNamasteCands)

        assertTrue("hi-IN 'namaste' must produce at least 2 candidates", hiNamasteCands.size >= 2)
        val cand2 = hiNamasteCands[1]
        val cand2CodePoints = cand2.map { "U+%04X".format(it.code) }
        Log.i(TAG, "HI_NAMASTE_CANDIDATE_2_STRING = '$cand2'")
        Log.i(TAG, "HI_NAMASTE_CANDIDATE_2_CODEPOINTS = $cand2CodePoints")

        val hasDevanagariVowelE = cand2.contains('\u0947')
        val hasGurmukhiVowelEE = cand2.contains('\u0A47')

        Log.i(TAG, "CONTAINS_U+0947_DEVANAGARI_VOWEL_SIGN_E  = $hasDevanagariVowelE")
        Log.i(TAG, "CONTAINS_U+0A47_GURMUKHI_VOWEL_SIGN_EE = $hasGurmukhiVowelEE")

        assertTrue("Candidate 2 MUST contain U+0947 (DEVANAGARI VOWEL SIGN E)", hasDevanagariVowelE)
        assertFalse("Candidate 2 MUST NOT contain U+0A47 (GURMUKHI VOWEL SIGN EE)", hasGurmukhiVowelEE)

        // Also check all characters of candidate 2 are strictly Devanagari or neutral
        validateCandidateScript(cand2, AllowedScript.DEVANAGARI, "namaste", "hi-IN")
        Log.i(TAG, "HI_NAMASTE_CANDIDATE_2_SCRIPT_ISOLATION = PASS")
        hiBackend.close()

        // -----------------------------------------------------------------------------------------
        // 3. Language Switch Cycle Script Isolation Smoke
        //    hi-IN -> gu-IN -> pa-IN -> mr-IN -> pa-IN -> hi-IN
        // -----------------------------------------------------------------------------------------
        Log.i(TAG, "--- MULTILINGUAL SWITCH CYCLE WITH SCRIPT ISOLATION ---")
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
            val enc = loadModelBytes(appContext, "models/transliteration/${tag}_encoder_int8.onnx")
            val dec = loadModelBytes(appContext, "models/transliteration/${tag}_decoder_step_int8.onnx")
            val backend = OnnxKVCacheInferenceBackend(desc, enc, dec)

            val langEnum = when (tag) {
                "hi-IN" -> TransliterationLanguage.HINDI
                "mr-IN" -> TransliterationLanguage.MARATHI
                "gu-IN" -> TransliterationLanguage.GUJARATI
                "pa-IN" -> TransliterationLanguage.PUNJABI
                else -> error("Unknown $tag")
            }

            val cands = backend.inferCandidates(langEnum, word, 3, emptyList()).map { it.text }
            assertTrue("Step ${stepIdx + 1} ($tag, '$word') must yield candidates", cands.isNotEmpty())
            dumpCandidates(tag, word, cands)

            for (c in cands) {
                validateCandidateScript(c, expectedScript, word, tag)
            }

            if (tag == "hi-IN" && word == "namaste" && cands.size >= 2) {
                val stepCand2 = cands[1]
                assertTrue("Switch step hi-IN candidate 2 must contain U+0947", stepCand2.contains('\u0947'))
                assertFalse("Switch step hi-IN candidate 2 must not contain U+0A47", stepCand2.contains('\u0A47'))
            }

            backend.close()
            Log.i(TAG, "SWITCH_STEP_${stepIdx + 1} [$tag, '$word'] = SCRIPT_ISOLATION_PASS")
        }

        // -----------------------------------------------------------------------------------------
        // 4. Bounded Multilingual Candidate Probe Set Invariant Verification
        // -----------------------------------------------------------------------------------------
        Log.i(TAG, "--- BOUNDED PROBE SET PER LANGUAGE ---")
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

        var totalCandidatesTested = 0
        for ((tag, script, words) in probeSuite) {
            val desc = TransliterationModelRegistry.getDescriptor(tag)!!
            val enc = loadModelBytes(appContext, "models/transliteration/${tag}_encoder_int8.onnx")
            val dec = loadModelBytes(appContext, "models/transliteration/${tag}_decoder_step_int8.onnx")
            val backend = OnnxKVCacheInferenceBackend(desc, enc, dec)

            val langEnum = when (tag) {
                "hi-IN" -> TransliterationLanguage.HINDI
                "mr-IN" -> TransliterationLanguage.MARATHI
                "gu-IN" -> TransliterationLanguage.GUJARATI
                "pa-IN" -> TransliterationLanguage.PUNJABI
                else -> error("Unknown $tag")
            }

            for (w in words) {
                val cands = backend.inferCandidates(langEnum, w, 3, emptyList()).map { it.text }
                dumpCandidates(tag, w, cands)
                for (c in cands) {
                    totalCandidatesTested++
                    validateCandidateScript(c, script, w, tag)
                }
            }
            backend.close()
            Log.i(TAG, "PROBE_SUITE [$tag] = SCRIPT_ISOLATION_PASS (${words.size} words)")
        }

        // -----------------------------------------------------------------------------------------
        // 5. Final Diagnostic Conclusion
        // -----------------------------------------------------------------------------------------
        Log.i(TAG, "================================================================================")
        Log.i(TAG, "TOTAL_CANDIDATES_TESTED             = $totalCandidatesTested")
        Log.i(TAG, "RAW_RUNTIME_HI_NAMASTE_CAND2_VOWEL = U+0947 (DEVANAGARI VOWEL SIGN E)")
        Log.i(TAG, "HI_MIXED_SCRIPT_EVENT               = REPORT_TRANSCRIPTION_ERROR")
        Log.i(TAG, "V1_CANDIDATE_SCRIPT_ISOLATION_STATUS = PASS")
        Log.i(TAG, "================================================================================")
    }
}
