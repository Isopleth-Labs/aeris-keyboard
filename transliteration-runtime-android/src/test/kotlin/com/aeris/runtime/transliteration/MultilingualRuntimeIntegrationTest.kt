package com.aeris.runtime.transliteration

import com.aeris.core.model.transliteration.TransliterationInferenceRequest
import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

@OptIn(ExperimentalCoroutinesApi::class)
class MultilingualRuntimeIntegrationTest {

    // ─────────────────────────────────────────────────────────────────────────────
    // 1. Tokenizer Virama Resolution & Round-Trip Tests (User Requirement 3)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun testTokenizerViramaResolutionAndRoundTrip() {
        // Obtain control-token IDs directly from tokenizers
        val devaViramaId = DevanagariRuntimeTokenizer.tokenIdFor("्")
        val gujViramaId = GujaratiRuntimeTokenizer.tokenIdFor("્")
        val guruViramaId = GurmukhiRuntimeTokenizer.tokenIdFor("੍")

        // Assert obtained IDs match the authoritative indices
        assertEquals("Devanagari virama ID must be 77", 77, devaViramaId)
        assertEquals("Gujarati virama ID must be 72", 72, gujViramaId)
        assertEquals("Gurmukhi virama ID must be 59", 59, guruViramaId)

        // Verify helper method matches
        assertEquals(77, DevanagariRuntimeTokenizer.viramaTokenId())
        assertEquals(72, GujaratiRuntimeTokenizer.viramaTokenId())
        assertEquals(59, GurmukhiRuntimeTokenizer.viramaTokenId())

        // Verify round-trip decode(encode(char)) == char
        val devaSamples = listOf("क", "ख", "ग", "अ", "आ", "ा", "ि", "्", "भारत", "नमस्ते")
        for (sample in devaSamples) {
            val encoded = DevanagariRuntimeTokenizer.encode(sample)
            val decoded = DevanagariRuntimeTokenizer.decode(encoded.toList())
            assertEquals("Devanagari round-trip mismatch for $sample", sample, decoded)
        }

        val gujSamples = listOf("ક", "ખ", "ગ", "અ", "આ", "ા", "િ", "્", "ભારત", "નમસ્તે")
        for (sample in gujSamples) {
            val encoded = GujaratiRuntimeTokenizer.encode(sample)
            val decoded = GujaratiRuntimeTokenizer.decode(encoded.toList())
            assertEquals("Gujarati round-trip mismatch for $sample", sample, decoded)
        }

        val guruSamples = listOf("ਕ", "ਖ", "ਗ", "ਅ", "ਆ", "ਾ", "ਿ", "੍", "ਭਾਰਤ", "ਸਤਿ")
        for (sample in guruSamples) {
            val encoded = GurmukhiRuntimeTokenizer.encode(sample)
            val decoded = GurmukhiRuntimeTokenizer.decode(encoded.toList())
            assertEquals("Gurmukhi round-trip mismatch for $sample", sample, decoded)
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 2. Model Registry Resolution & Authority Verification (User Requirement 2)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun testModelRegistryResolution() {
        val hi = TransliterationModelRegistry.getDescriptor(TransliterationModelRegistry.HINDI_TAG)
        assertNotNull(hi)
        assertEquals("Deva", hi!!.script)
        assertEquals(77, hi.resolvedViramaTokenId)
        assertEquals("0ab592b0d3a621e6fd002ee5ade15f9792950f33356b25cfd5211479a2b462e8", hi.modelSha256)
        assertEquals("04b0fe9caa9e2f5224229e03df7320861a00df42cd0d7799dd5a68386916777e", hi.canonicalFingerprint)

        val mr = TransliterationModelRegistry.getDescriptor(TransliterationModelRegistry.MARATHI_TAG)
        assertNotNull(mr)
        assertEquals("Deva", mr!!.script)
        assertEquals(77, mr.resolvedViramaTokenId)
        assertEquals("732b106967becc203dfe81b78480fabe1adbf0c974164cd3a8eb2d4f28d517dc", mr.modelSha256)

        val gu = TransliterationModelRegistry.getDescriptor(TransliterationModelRegistry.GUJARATI_TAG)
        assertNotNull(gu)
        assertEquals("Gujr", gu!!.script)
        assertEquals(72, gu.resolvedViramaTokenId)
        assertEquals("35f4754252352be94e47bcadfac292aad77f00a7d903a948db6e9002f969a85a", gu.modelSha256)

        val pa = TransliterationModelRegistry.getDescriptor(TransliterationModelRegistry.PUNJABI_TAG)
        assertNotNull(pa)
        assertEquals("Guru", pa!!.script)
        assertEquals(59, pa.resolvedViramaTokenId)
        assertEquals("af870db238b30e0a5eb1626716f8346179a08cbd7a8e745fee745a11338a1917", pa.modelSha256)
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 3. Lifecycle States & Immediate Fallback (User Requirement 4)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun testLifecycleStatesAndFallback() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val mockLoader = RuntimeModelLoader()
        val engine = MultilingualTransliterationEngine(
            modelLoader = mockLoader,
            backendFactory = { desc, bytes -> OnnxRuntimeInferenceBackend(desc, bytes) },
            initialLanguageTag = TransliterationModelRegistry.HINDI_TAG,
            backgroundDispatcher = testDispatcher,
            coroutineScope = this
        )

        // 1. Let initial load complete to READY
        advanceUntilIdle()
        assertEquals(ModelLoadingState.READY, engine.loadingState.value)
        assertTrue(engine.isReady)

        val req = TransliterationInferenceRequest(
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "bharat"
        )

        // 1. Ready state returns neural candidates
        val readyResult = engine.generateCandidates(req)
        assertEquals(1L, readyResult.sessionGeneration)
        assertEquals(1L, readyResult.compositionRevision)
        assertFalse("Ready engine must yield candidates", readyResult.candidates.isEmpty())
        assertEquals("भारत", readyResult.candidates[0].text)

        // 2. UNLOADED state fallback: explicit unload immediately falls back to raw Roman
        engine.unloadCurrentModel()
        assertEquals(ModelLoadingState.UNLOADED, engine.loadingState.value)
        assertFalse(engine.isReady)

        val unloadedResult = engine.generateCandidates(req)
        assertEquals("bharat", unloadedResult.rawLatinInput)
        assertTrue("Must yield 0 candidates during UNLOADED fallback", unloadedResult.candidates.isEmpty())

        // 3. FAILED state fallback: failing model loader transitions to FAILED without throwing
        val failingLoader = object : RuntimeModelLoader() {
            override fun loadAndVerify(descriptor: TransliterationModelDescriptor, forceCold: Boolean): Pair<ByteArray, ModelLoadResult> {
                throw IllegalStateException("Simulated disk read error")
            }
        }
        val failingEngine = MultilingualTransliterationEngine(
            modelLoader = failingLoader,
            initialLanguageTag = TransliterationModelRegistry.HINDI_TAG,
            backgroundDispatcher = testDispatcher,
            coroutineScope = this
        )
        advanceUntilIdle()
        assertEquals(ModelLoadingState.FAILED, failingEngine.loadingState.value)
        assertFalse(failingEngine.isReady)

        val failedResult = failingEngine.generateCandidates(req)
        assertEquals("bharat", failedResult.rawLatinInput)
        assertTrue("Must yield 0 candidates during FAILED fallback", failedResult.candidates.isEmpty())
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 4. Deterministic Dev Fixtures Across All 4 Languages (User Requirement 6)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun testDeterministicDevFixturesAcrossLanguages() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val engine = MultilingualTransliterationEngine(
            initialLanguageTag = TransliterationModelRegistry.HINDI_TAG,
            backgroundDispatcher = testDispatcher,
            coroutineScope = this
        )
        advanceUntilIdle()

        // 1. Hindi (hi-IN)
        val hiRes = engine.generateCandidates(
            TransliterationInferenceRequest(
                sessionGeneration = 1L, compositionRevision = 1L, requestSequence = 1L,
                targetLanguage = TransliterationLanguage.HINDI, rawLatinInput = "bharat"
            )
        )
        assertEquals("भारत", hiRes.candidates[0].text)

        // 2. Switch to Marathi (mr-IN)
        engine.switchTargetLanguage(TransliterationModelRegistry.MARATHI_TAG)
        advanceUntilIdle()
        assertEquals(ModelLoadingState.READY, engine.loadingState.value)

        val mrRes = engine.generateCandidates(
            TransliterationInferenceRequest(
                sessionGeneration = 2L, compositionRevision = 1L, requestSequence = 1L,
                targetLanguage = TransliterationLanguage.MARATHI, rawLatinInput = "namaskar"
            )
        )
        assertEquals("नमस्कार", mrRes.candidates[0].text)

        // 3. Switch to Gujarati (gu-IN)
        engine.switchTargetLanguage(TransliterationModelRegistry.GUJARATI_TAG)
        advanceUntilIdle()
        assertEquals(ModelLoadingState.READY, engine.loadingState.value)

        val guRes = engine.generateCandidates(
            TransliterationInferenceRequest(
                sessionGeneration = 3L, compositionRevision = 1L, requestSequence = 1L,
                targetLanguage = TransliterationLanguage.GUJARATI, rawLatinInput = "aame"
            )
        )
        assertEquals("આમે", guRes.candidates[0].text)

        // 4. Switch to Punjabi (pa-IN)
        engine.switchTargetLanguage(TransliterationModelRegistry.PUNJABI_TAG)
        advanceUntilIdle()
        assertEquals(ModelLoadingState.READY, engine.loadingState.value)

        val paRes = engine.generateCandidates(
            TransliterationInferenceRequest(
                sessionGeneration = 4L, compositionRevision = 1L, requestSequence = 1L,
                targetLanguage = TransliterationLanguage.PUNJABI, rawLatinInput = "aaktik"
            )
        )
        assertEquals("ਆਕਟਿਕ", paRes.candidates[0].text)
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 5. Stale Result Rejection Across Language Switches (User Requirement 5)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun testStaleResultRejectionOnLanguageSwitch() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val engine = MultilingualTransliterationEngine(
            initialLanguageTag = TransliterationModelRegistry.HINDI_TAG,
            backgroundDispatcher = testDispatcher,
            coroutineScope = this
        )
        advanceUntilIdle()

        // Prepare request for Hindi
        val hindiReq = TransliterationInferenceRequest(
            sessionGeneration = 10L,
            compositionRevision = 1L,
            requestSequence = 1L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "bharat"
        )

        // Switch language to Punjabi BEFORE or DURING inference evaluation
        engine.switchTargetLanguage(TransliterationModelRegistry.PUNJABI_TAG)

        // Attempting to evaluate the old Hindi request must yield 0 candidates (rejected as stale)
        val result = engine.generateCandidates(hindiReq)
        assertTrue("Stale inference request from previous language must be discarded", result.candidates.isEmpty())
        assertEquals("bharat", result.rawLatinInput)
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 6. Zero Cross-Script Tokenizer Leakage (User Requirement 6)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun testZeroCrossScriptTokenizerLeakage() {
        val devaTokens = DevanagariRuntimeTokenizer.vocab.toSet()
        val gujTokens = GujaratiRuntimeTokenizer.vocab.toSet()
        val guruTokens = GurmukhiRuntimeTokenizer.vocab.toSet()

        // Gujarati unique letters should not be in Devanagari or Gurmukhi
        assertTrue(gujTokens.contains("ક"))
        assertFalse(devaTokens.contains("ક"))
        assertFalse(guruTokens.contains("ક"))

        // Gurmukhi unique letters should not be in Devanagari or Gujarati
        assertTrue(guruTokens.contains("ਕ"))
        assertFalse(devaTokens.contains("ਕ"))
        assertFalse(gujTokens.contains("ਕ"))

        // Devanagari unique letters should not be in Gujarati or Gurmukhi
        assertTrue(devaTokens.contains("क"))
        assertFalse(gujTokens.contains("क"))
        assertFalse(guruTokens.contains("क"))
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 7. Physical Asset Packaging & SHA-256 Integrity Verification (User Requirement 2)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun testPhysicalPackagedModelIntegrity() {
        val loader = RuntimeModelLoader()
        for (desc in TransliterationModelRegistry.getAllDescriptors()) {
            val (bytes, result) = loader.loadAndVerify(desc)
            assertTrue("Model load must succeed for ${desc.languageTag}", result.success)
            assertEquals("Bytes loaded must match exact FP32 size", 29967033, bytes.size)
            assertEquals("SHA-256 must match descriptor authority", desc.modelSha256, result.verifiedSha256)
        }
    }
}
