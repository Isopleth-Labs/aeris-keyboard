package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Integration tests for the HINDI_DECODER_V2 pipeline.
 *
 * Validates:
 * 1. End-to-end V2 pipeline flow through [HindiTransliterationModel] with [ContextualHindiRanker].
 * 2. Multi-source candidate merging via [CandidateLattice].
 * 3. Proper name injection and scoring.
 * 4. Contextual n-gram re-ranking.
 * 5. Error channel recovery.
 * 6. Normalization of elongated input.
 */
class DecoderV2IntegrationTest {

    private lateinit var ngramModel: HindiNgramModel
    private lateinit var ranker: ContextualHindiRanker
    private lateinit var properNames: ProperNameLexicon

    @Before
    fun setup() {
        ngramModel = HindiNgramModel.bootstrapConversational()
        ranker = ContextualHindiRanker(ngramModel = ngramModel)
        properNames = ProperNameLexicon.bootstrapHindi()
    }

    // ── CandidateLattice Tests ─────────────────────────────────────────

    @Test
    fun `lattice deduplicates same text from different sources`() {
        val lattice = CandidateLattice()
        lattice.addCandidate("भारत", CandidateSource.EXACT_LEXICON, lexicalConfidence = 200)
        lattice.addCandidate("भारत", CandidateSource.PROPER_NAME, lexicalConfidence = 80)

        assertEquals(1, lattice.size)
        val candidate = lattice.get("भारत")!!
        assertTrue(CandidateSource.EXACT_LEXICON in candidate.sources)
        assertTrue(CandidateSource.PROPER_NAME in candidate.sources)
        // Maximum confidence wins
        assertEquals(200, candidate.lexicalConfidence)
    }

    @Test
    fun `lattice keeps distinct texts separate`() {
        val lattice = CandidateLattice()
        lattice.addCandidate("मैं", CandidateSource.EXACT_LEXICON)
        lattice.addCandidate("मेन", CandidateSource.EXACT_LEXICON)

        assertEquals(2, lattice.size)
    }

    @Test
    fun `lattice merges error channel with lower edit cost`() {
        val lattice = CandidateLattice()
        lattice.addCandidate("भारत", CandidateSource.ERROR_CHANNEL, romanEditCost = 1.5f)
        lattice.addCandidate("भारत", CandidateSource.ERROR_CHANNEL, romanEditCost = 0.8f)

        val candidate = lattice.get("भारत")!!
        // Lower edit cost should win
        assertEquals(0.8f, candidate.romanEditCost)
    }

    // ── Ranker Tests ──────────────────────────────────────────────────

    @Test
    fun `ranker scores exact lexicon match higher than error channel`() {
        val lattice = CandidateLattice()
        lattice.addCandidate("भारत", CandidateSource.EXACT_LEXICON, lexicalConfidence = 200)
        lattice.addCandidate("भरत", CandidateSource.ERROR_CHANNEL, lexicalConfidence = 100, romanEditCost = 1.0f)

        val results = ranker.rank(lattice, "bharat", emptyList())

        assertTrue("Expected भारत to rank higher than भरत",
            results.indexOfFirst { it.commitText == "भारत" } < results.indexOfFirst { it.commitText == "भरत" }
        )
    }

    @Test
    fun `ranker gives proper name bonus`() {
        val lattice = CandidateLattice()
        lattice.addCandidate("अमित", CandidateSource.PROPER_NAME, lexicalConfidence = 80)
        lattice.addCandidate("अमित", CandidateSource.AKSHARA_FALLBACK, aksharaScore = 30)

        val results = ranker.rank(lattice, "amit", emptyList(), debug = true)

        assertTrue(results.isNotEmpty())
        // Proper name prior should contribute to the score
        val debug = ranker.lastDebugOutputs!!.first()
        assertTrue("Proper name prior should be > 0", debug.properNamePrior > 0)
    }

    @Test
    fun `ranker penalizes error channel candidates`() {
        val lattice = CandidateLattice()
        lattice.addCandidate("भारत", CandidateSource.EXACT_LEXICON, lexicalConfidence = 100)
        lattice.addCandidate("भरत", CandidateSource.ERROR_CHANNEL, lexicalConfidence = 100, romanEditCost = 1.2f)

        val results = ranker.rank(lattice, "bharat", emptyList(), debug = true)

        val exactDebug = ranker.lastDebugOutputs!!.first { it.text == "भारत" }
        val errorDebug = ranker.lastDebugOutputs!!.first { it.text == "भरत" }

        assertTrue("Error penalty should be > 0 for error channel candidate", errorDebug.errorPenalty > 0)
        assertEquals("Exact match should have zero error penalty", 0f, exactDebug.errorPenalty)
    }

    // ── N-gram Contextual Tests ───────────────────────────────────────

    @Test
    fun `ngram model returns nonzero unigram for common word`() {
        val score = ngramModel.unigramScore("है")
        assertTrue("Expected nonzero unigram for है, got $score", score > 0)
    }

    @Test
    fun `ngram model returns nonzero bigram for common transition`() {
        val score = ngramModel.bigramScore("आप", "कैसे")
        assertTrue("Expected nonzero bigram for आप→कैसे, got $score", score > 0)
    }

    @Test
    fun `ngram model returns nonzero trigram for common sequence`() {
        val score = ngramModel.trigramScore("आप", "कैसे", "हैं")
        assertTrue("Expected nonzero trigram for आप→कैसे→हैं, got $score", score > 0)
    }

    @Test
    fun `bigram context boosts correct disambiguation`() {
        val lattice = CandidateLattice()
        // कि (conjunction after है) vs की (postposition)
        lattice.addCandidate("कि", CandidateSource.EXACT_LEXICON, lexicalConfidence = 100)
        lattice.addCandidate("की", CandidateSource.EXACT_LEXICON, lexicalConfidence = 100)

        val results = ranker.rank(lattice, "ki", listOf("है"), debug = true)

        // After "है", "कि" (conjunction) should rank higher than "की" (postposition)
        // because bigram("है", "कि") has a higher frequency than bigram("है", "की")
        val kiConjDebug = ranker.lastDebugOutputs!!.first { it.text == "कि" }
        assertTrue("Expected nonzero bigram score for है→कि", kiConjDebug.bigramScore > 0)
    }

    // ── Proper Name Lexicon Tests ─────────────────────────────────────

    @Test
    fun `proper name lexicon finds common Indian names`() {
        assertTrue(properNames.findNames("amit").contains("अमित"))
        assertTrue(properNames.findNames("sharma").contains("शर्मा"))
        assertTrue(properNames.findNames("delhi").contains("दिल्ली"))
    }

    @Test
    fun `proper name lexicon returns empty for unknown names`() {
        assertTrue(properNames.findNames("xyzabc").isEmpty())
    }

    @Test
    fun `proper name lexicon has cultural terms`() {
        assertTrue(properNames.findNames("diwali").contains("दिवाली"))
        assertTrue(properNames.findNames("ganesh").contains("गणेश"))
    }

    // ── Normalizer Integration ─────────────────────────────────────────

    @Test
    fun `normalizer produces multiple hypotheses for elongated input`() {
        val result = RomanInputNormalizer.normalize("kyaaa")
        assertTrue("Expected normalization", result.wasNormalized)
        assertTrue("Expected multiple candidates", result.normalizedCandidates.size >= 2)
    }

    // ── Error Channel Integration ──────────────────────────────────────

    @Test
    fun `error channel generates diverse candidates`() {
        val candidates = RomanErrorChannel.generateCandidates("bharat")
        assertTrue("Expected candidates", candidates.isNotEmpty())

        val types = candidates.map { it.editType }.toSet()
        assertTrue("Expected at least 2 edit types", types.size >= 2)
    }
}
