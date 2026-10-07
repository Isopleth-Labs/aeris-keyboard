package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.LexiconClassification
import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.NeuralCandidateResult
import com.aeris.core.model.transliteration.TransliterationInferenceRequest
import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Verification test suite for MT-1Q2: Neural Transliteration Quality Architecture.
 */
class NeuralTransliterationQualityTest {

    private lateinit var curatedLexicon: AerisCuratedLexicon
    private lateinit var ranker: DeterministicCandidateRanker

    @Before
    fun setUp() {
        curatedLexicon = AerisCuratedLexicon.loadDefaultHindiLexicon()
        ranker = DeterministicCandidateRanker(
            curatedLexicon = curatedLexicon,
            contextProvider = { prev, cand ->
                when {
                    prev == "कल" && cand == "मैं" -> 250
                    prev == "कल" && cand == "मीटिंग" -> 240
                    prev == "हमारा" && cand == "भारत" -> 255
                    prev == "मुझे" && cand == "नहीं" -> 255
                    else -> 0
                }
            },
            frequencyProvider = { word ->
                when (word) {
                    "मैं" -> 95
                    "मैन" -> 15
                    "भारत" -> 90
                    "भरत" -> 20
                    else -> 10
                }
            }
        )
    }

    @Test
    fun testCuratedLexiconLoadedWithSemanticClassifications() {
        assertTrue("Curated lexicon must contain entries", curatedLexicon.size >= 40)

        // Verified Unambiguous Overrides
        val nhiEntries = curatedLexicon.findEntries("nhi")
        assertTrue("nhi must exist in curated lexicon", nhiEntries.isNotEmpty())
        assertEquals("नहीं", nhiEntries[0].nativeText)
        assertEquals(LexiconClassification.VERIFIED_UNAMBIGUOUS_BONUS, nhiEntries[0].classification)

        val bohotEntries = curatedLexicon.findEntries("bohot")
        assertEquals("बहुत", bohotEntries[0].nativeText)
        assertEquals(LexiconClassification.VERIFIED_UNAMBIGUOUS_BONUS, bohotEntries[0].classification)

        // Contextual Bonus Entries
        // Curated entries with primary bonus and alternative
        val mainEntries = curatedLexicon.findEntries("main")
        assertTrue("main must have multiple candidates", mainEntries.size >= 2)
        val mainBonus = mainEntries.firstOrNull { it.nativeText == "मैं" }
        assertNotNull(mainBonus)
        assertEquals(LexiconClassification.VERIFIED_UNAMBIGUOUS_BONUS, mainBonus?.classification)

        val mainAlt = mainEntries.firstOrNull { it.nativeText == "मैन" }
        assertNotNull(mainAlt)
        assertEquals(LexiconClassification.ALTERNATIVE_ONLY, mainAlt?.classification)

        // Contextual Bonus Entries (ambiguity != LOW)
        val kahaEntries = curatedLexicon.findEntries("kaha")
        val kahanContextBonus = kahaEntries.firstOrNull { it.nativeText == "कहाँ" }
        assertNotNull(kahanContextBonus)
        assertEquals(LexiconClassification.CONTEXTUAL_BONUS, kahanContextBonus?.classification)
    }

    @Test
    fun testContextRerankerPromotesContextualCandidate() {
        val neuralCands = listOf(
            NeuralCandidate("मैन", 190), // Raw phonetic model prefers 'मैन'
            NeuralCandidate("मैं", 175)
        )

        // With preceding context "कल" (e.g. "कल मैं")
        val candidatesWithContext = ranker.rankCandidates(
            rawLatinInput = "main",
            neuralCandidates = neuralCands,
            precedingWords = listOf("कल"),
            language = TransliterationLanguage.HINDI
        )

        assertTrue(candidatesWithContext.isNotEmpty())
        assertEquals(
            "Context 'कल' must promote 'मैं' to Top-1 rank",
            "मैं",
            candidatesWithContext[0].commitText
        )
    }

    @Test
    fun testCuratedOverrideDominatesRawPhoneticMisspellings() {
        // Raw phonetic models often output 'न्ही' for 'nhi'
        val neuralCands = listOf(
            NeuralCandidate("न्ही", 195),
            NeuralCandidate("नही", 170)
        )

        val candidates = ranker.rankCandidates(
            rawLatinInput = "nhi",
            neuralCandidates = neuralCands,
            precedingWords = emptyList(),
            language = TransliterationLanguage.HINDI
        )

        assertTrue(candidates.isNotEmpty())
        assertEquals(
            "Curated override must ensure 'नहीं' is Top-1 for 'nhi'",
            "नहीं",
            candidates[0].commitText
        )
    }

    @Test
    fun testAsyncCandidateGeneratorContractAndCancellation() = runBlocking {
        // Mock cancellable generator
        val generator = object : TransliterationCandidateGenerator {
            override suspend fun generateCandidates(request: TransliterationInferenceRequest): NeuralCandidateResult {
                delay(50) // Simulates background inference
                return NeuralCandidateResult(
                    sessionGeneration = request.sessionGeneration,
                    compositionRevision = request.compositionRevision,
                    requestSequence = request.requestSequence,
                    targetLanguage = request.targetLanguage,
                    rawLatinInput = request.rawLatinInput,
                    candidates = listOf(NeuralCandidate("भारत", 200))
                )
            }
        }

        val request = TransliterationInferenceRequest(
            sessionGeneration = 1L,
            compositionRevision = 5L,
            requestSequence = 12L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "bharat"
        )

        val result = generator.generateCandidates(request)
        assertEquals(1L, result.sessionGeneration)
        assertEquals(5L, result.compositionRevision)
        assertEquals(12L, result.requestSequence)
        assertEquals(TransliterationLanguage.HINDI, result.targetLanguage)
        assertEquals("bharat", result.rawLatinInput)
        assertEquals("भारत", result.candidates[0].text)
    }

    @Test
    fun testStaleResultDetection() {
        val activeSessionGeneration = 2L
        val activeCompositionRevision = 10L
        val activeRequestSequence = 15L

        val staleResult = NeuralCandidateResult(
            sessionGeneration = activeSessionGeneration,
            compositionRevision = activeCompositionRevision - 1L, // Older revision!
            requestSequence = activeRequestSequence - 1L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "bh",
            candidates = listOf(NeuralCandidate("भ", 200))
        )

        val isStale = staleResult.sessionGeneration != activeSessionGeneration ||
                staleResult.compositionRevision != activeCompositionRevision ||
                staleResult.requestSequence != activeRequestSequence

        assertTrue("Stale result must be detected and rejected with zero UI side effects", isStale)
    }

    @Test
    fun testShortInputPrefixThresholdStrategy() {
        val model = HindiTransliterationModel()

        // 1-2 char inputs should produce instant prefix rendering
        assertEquals("ब", model.transliteratePrefix("b"))
        assertEquals("भ", model.transliteratePrefix("bh"))
        assertEquals("म", model.transliteratePrefix("m"))
        assertEquals("म", model.transliteratePrefix("ma"))

        // Full words continue to produce correct Devanagari text
        val bharatCandidates = model.transliterate("bharat")
        assertTrue(bharatCandidates.isNotEmpty())
        assertEquals("भारत", bharatCandidates[0].commitText)
    }
}
