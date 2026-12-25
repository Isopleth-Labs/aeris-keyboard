package com.aeris.ime.session

import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.runtime.transliteration.OnnxKVCacheInferenceBackend
import com.aeris.runtime.transliteration.RuntimeTokenizer
import com.aeris.runtime.transliteration.TransliterationModelRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic backend contracts tested against the actual model path.
 * The observations are tokenization and decoding invariants, not target-word expectations.
 */
class GujaratiTransliterationRuntimeContractTest {
    private val descriptor = TransliterationModelRegistry.GUJARATI_DESCRIPTOR
    private val language = TransliterationLanguage.GUJARATI

    @Test
    fun normalizesDocumentedAliasBeforeSourceTokenization() {
        val source = descriptor.sourceTokenizer
        val encodedInputs = mutableListOf<String>()
        val recordingTokenizer = object : RuntimeTokenizer by source {
            override fun encode(text: String, maxLen: Int): IntArray {
                encodedInputs.add(text)
                return source.encode(text, maxLen)
            }
        }
        OnnxKVCacheInferenceBackend.loadInt8(null, descriptor.copy(sourceTokenizer = recordingTokenizer)).use { backend ->
            backend.inferCandidates(language, "  ABHAAR  ", 3, emptyList())
            backend.inferCandidates(language, "aabhaar", 3, emptyList())
            backend.inferCandidates(language, "  BHARAT  ", 3, emptyList())
            assertEquals(listOf("aabhaar", "aabhaar", "bharat"), encodedInputs)
        }
    }

    @Test
    fun greedyAndBeamRespectCandidateLimitsAndRealDecoderExecution() {
        OnnxKVCacheInferenceBackend.loadInt8(null, descriptor).use { backend ->
            val greedy = backend.inferCandidates(language, "kem", 1, emptyList())
            assertEquals(1, greedy.size)
            assertEquals(0, backend.lastDecoderAudit?.beamExpansionCount)
            val beam = backend.inferCandidates(language, "kem", 3, emptyList())
            assertTrue(beam.size in 1..3)
            assertTrue("Beam decoding must expand hypotheses", (backend.lastDecoderAudit?.beamExpansionCount ?: 0) > 0)
            assertTrue(backend.realForwardPassCount.get() > 0)
            assertTrue((greedy + beam).all { it.text.isNotBlank() && it.confidenceScore in 0..255 })
            assertTrue(beam.zipWithNext().all { (a, b) -> a.confidenceScore >= b.confidenceScore })
        }
    }

    @Test
    fun backendHandlesBlankUnknownAndLongInputsWithoutExactWordRequirements() {
        OnnxKVCacheInferenceBackend.loadInt8(null, descriptor).use { backend ->
            val passes = backend.realForwardPassCount.get()
            assertTrue(backend.inferCandidates(language, "   ", 3, emptyList()).isEmpty())
            assertEquals("Blank input should not run the model", passes, backend.realForwardPassCount.get())
            // Call the backend directly so inference exceptions cannot be hidden by runtime fallback.
            for (input in listOf("zzqxv", "?!", "a".repeat(80), "🙂")) {
                val candidates = backend.inferCandidates(language, input, 3, emptyList())
                assertTrue("Too many candidates for '$input'", candidates.size <= 3)
                assertTrue("Blank or invalid candidate for '$input'", candidates.all {
                    it.text.isNotBlank() && it.confidenceScore in 0..255
                })
            }
        }
    }
}
