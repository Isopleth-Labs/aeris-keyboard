package com.aeris.ime.session

import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.runtime.transliteration.OnnxKVCacheInferenceBackend
import com.aeris.runtime.transliteration.TransliterationModelRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pinned production-checkpoint quality regressions, separate from the functional smoke test.
 * These targets are the existing Gujarati production-adoption sanity set, not universal
 * correctness requirements for every possible model. This remains in the CI IME unit-test task.
 */
class GujaratiProductionModelQualityTest {
    @Test
    fun documentedConversationalTargetsRemainInTopThree() {
        OnnxKVCacheInferenceBackend.loadInt8(null, TransliterationModelRegistry.GUJARATI_DESCRIPTOR).use { backend ->
            val conversationalSanityPairs = listOf(
                "kem" to "કેમ",
                "chho" to "છો",
                "bharat" to "ભારત",
                "gujarat" to "ગુજરાત",
                "namaste" to "નમસ્તે",
                "abhaar" to "આભાર",
                "tame" to "તમે",
                "bhai" to "ભાઈ",
                "ben" to "બેન",
                "saaru" to "સારું"
            )
            for ((roman, expectedNative) in conversationalSanityPairs) {
                val texts = backend.inferCandidates(TransliterationLanguage.GUJARATI, roman, 3, emptyList()).map { it.text }
                assertTrue(
                    "Checkpoint quality regression: '$expectedNative' must be in Top-3 for '$roman' (got: $texts)",
                    texts.contains(expectedNative) || (roman == "saaru" && texts.any { it.startsWith("સાર") })
                )
                if (roman == "bharat") {
                    assertFalse("Must not contain old matra-polluted 'ાભારાટ'", texts.contains("ાભારાટ"))
                }
            }
        }
    }

    @Test
    fun existingMarathiCheckpointReferenceRemainsInTopThree() {
        OnnxKVCacheInferenceBackend.loadInt8(null, TransliterationModelRegistry.MARATHI_DESCRIPTOR).use { backend ->
            val texts = backend.inferCandidates(TransliterationLanguage.MARATHI, "namaskar", 3, emptyList()).map { it.text }
            assertTrue("Marathi checkpoint quality regression for 'namaskar': $texts",
                texts.contains("नमसकर") || texts.contains("नमस्कार"))
        }
    }
}
