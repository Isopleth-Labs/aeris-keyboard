package com.aeris.engine.input.transliteration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for ColloquialVariantGenerator, ChatAbbreviationGenerator,
 * and their integration into CandidateLattice and ContextualHindiRanker
 * (HINDI_DECODER_V2 Component 4B).
 */
class ColloquialCandidateGeneratorTest {

    private lateinit var ranker: ContextualHindiRanker
    private lateinit var model: HindiTransliterationModel

    @Before
    fun setup() {
        val ngramModel = HindiNgramModel.bootstrapConversational()
        ranker = ContextualHindiRanker(ngramModel = ngramModel)
        model = HindiTransliterationModel(
            contextualRanker = ranker,
            properNameLexicon = ProperNameLexicon.bootstrapHindi()
        )
    }

    // ── ColloquialVariantGenerator Tests ──────────────────────────────

    @Test
    fun `colloquial generator produces expected auxiliary shortenings`() {
        val hypos = ColloquialVariantGenerator.generate("krna")
        val variants = hypos.map { it.variantRoman }
        assertTrue("Expected 'karna' in variants: $variants", "karna" in variants)
        assertTrue(hypos.all { it.cost in 0.0f..1.0f })
        assertTrue(hypos.size <= ColloquialVariantGenerator.MAX_HYPOTHESES)
    }

    @Test
    fun `colloquial generator produces multiword expansions`() {
        val krdoHypos = ColloquialVariantGenerator.generate("krdo")
        val krdoVariants = krdoHypos.map { it.variantRoman }
        assertTrue("Expected 'kar do' in krdoVariants: $krdoVariants", "kar do" in krdoVariants)

        val hogyaHypos = ColloquialVariantGenerator.generate("hogya")
        val hogyaVariants = hogyaHypos.map { it.variantRoman }
        assertTrue("Expected 'ho gaya' in hogyaVariants: $hogyaVariants", "ho gaya" in hogyaVariants)
    }

    @Test
    fun `colloquial generator handles aa-a variations`() {
        val kaarnaHypos = ColloquialVariantGenerator.generate("kaarna")
        val kaarnaVariants = kaarnaHypos.map { it.variantRoman }
        assertTrue("Expected 'karna' in kaarnaVariants: $kaarnaVariants", "karna" in kaarnaVariants)

        val karnaHypos = ColloquialVariantGenerator.generate("karna")
        val karnaVariants = karnaHypos.map { it.variantRoman }
        assertTrue("Expected 'kaarna' in karnaVariants: $karnaVariants", "kaarna" in karnaVariants)
    }

    @Test
    fun `colloquial generator handles ee-i variations`() {
        val theekHypos = ColloquialVariantGenerator.generate("theek")
        val theekVariants = theekHypos.map { it.variantRoman }
        assertTrue("Expected 'thik' in theekVariants: $theekVariants", "thik" in theekVariants)
    }

    @Test
    fun `colloquial generator handles aspiration drop and add`() {
        val bhaiHypos = ColloquialVariantGenerator.generate("bhai")
        val bhaiVariants = bhaiHypos.map { it.variantRoman }
        assertTrue("Expected 'bai' in bhaiVariants: $bhaiVariants", "bai" in bhaiVariants)

        val baiHypos = ColloquialVariantGenerator.generate("bai")
        val baiVariants = baiHypos.map { it.variantRoman }
        assertTrue("Expected 'bhai' in baiVariants: $baiVariants", "bhai" in baiVariants)
    }

    @Test
    fun `colloquial generator respects max hypothesis bound`() {
        val inputs = listOf("karna", "samajhna", "batao", "dekhlo", "chalte", "bhut")
        for (input in inputs) {
            val hypos = ColloquialVariantGenerator.generate(input)
            assertTrue(
                "Hypotheses for '$input' exceeded bound: ${hypos.size} > ${ColloquialVariantGenerator.MAX_HYPOTHESES}",
                hypos.size <= ColloquialVariantGenerator.MAX_HYPOTHESES
            )
        }
    }

    // ── ChatAbbreviationGenerator Tests ───────────────────────────────

    @Test
    fun `chat abbreviation generates Latin expansions for English chat words`() {
        val plsHypos = ChatAbbreviationGenerator.generate("pls")
        assertEquals(1, plsHypos.size)
        val hypo = plsHypos.first()
        assertEquals("please", hypo.variantRoman)
        assertEquals("LATIN", hypo.scriptHint)
    }

    @Test
    fun `chat abbreviation generates Devanagari hints for Hindi chat words`() {
        val hnHypos = ChatAbbreviationGenerator.generate("hn")
        assertEquals(1, hnHypos.size)
        val hypo = hnHypos.first()
        assertEquals("haan", hypo.variantRoman)
        assertEquals("DEVANAGARI", hypo.scriptHint)
    }

    @Test
    fun `chat abbreviation respects max hypothesis bound`() {
        val inputs = listOf("pls", "plz", "msg", "hn", "abi", "kse", "kb", "sb")
        for (input in inputs) {
            val hypos = ChatAbbreviationGenerator.generate(input)
            assertTrue(hypos.size <= ChatAbbreviationGenerator.MAX_HYPOTHESES)
        }
    }

    // ── CandidateLattice Provenance Tests ──────────────────────────────

    @Test
    fun `lattice retains COLLOQUIAL_VARIANT provenance on deduplication`() {
        val lattice = CandidateLattice()
        lattice.addCandidate("करना", CandidateSource.EXACT_LEXICON, lexicalConfidence = 150)
        lattice.addCandidate("करना", CandidateSource.COLLOQUIAL_VARIANT, lexicalConfidence = 120, romanEditCost = 0.15f)

        assertEquals(1, lattice.size)
        val cand = lattice.get("करना")!!
        assertTrue(CandidateSource.EXACT_LEXICON in cand.sources)
        assertTrue(CandidateSource.COLLOQUIAL_VARIANT in cand.sources)
        assertEquals(150, cand.lexicalConfidence)
        assertEquals(0.15f, cand.romanEditCost, 0.001f)
    }

    @Test
    fun `lattice retains CHAT_ABBREVIATION provenance`() {
        val lattice = CandidateLattice()
        lattice.addCandidate("हाँ", CandidateSource.CHAT_ABBREVIATION, lexicalConfidence = 85, romanEditCost = 0.2f)

        assertEquals(1, lattice.size)
        val cand = lattice.get("हाँ")!!
        assertTrue(CandidateSource.CHAT_ABBREVIATION in cand.sources)
    }

    // ── End-to-End Transliteration Tests ──────────────────────────────

    @Test
    fun `end-to-end transliteration produces candidates for colloquial inputs`() {
        // "nhi" should produce "नहीं" via colloquial/shortening variant
        val candidates = model.transliterate("nhi")
        val match = candidates.firstOrNull { it.commitText == "नहीं" }
        assertNotNull("Expected 'नहीं' candidate for 'nhi'", match)
        assertTrue(
            "Expected COLLOQUIAL_VARIANT in source: ${match?.source}",
            match!!.source.contains("COLLOQUIAL_VARIANT")
        )
    }

    @Test
    fun `end-to-end transliteration produces multiword candidate for hogya`() {
        val candidates = model.transliterate("hogya")
        val match = candidates.firstOrNull { it.commitText == "हो गया" }
        assertNotNull("Expected 'हो गया' candidate for 'hogya': ${candidates.map { it.commitText }}", match)
        assertTrue(match!!.source.contains("COLLOQUIAL_VARIANT"))
    }

    @Test
    fun `end-to-end transliteration handles English chat abbreviation`() {
        val candidates = model.transliterate("pls")
        val match = candidates.firstOrNull { it.commitText == "please" }
        assertNotNull("Expected 'please' candidate for 'pls': ${candidates.map { it.commitText }}", match)
        assertEquals("Latn", match!!.script)
        assertTrue(match.source.contains("CHAT_ABBREVIATION"))
    }
}
