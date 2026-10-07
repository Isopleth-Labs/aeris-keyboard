package com.aeris.engine.input.indic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class KrutiDevUnicodeResolverTest {

    private lateinit var resolver: KrutiDevUnicodeResolver

    @Before
    fun setup() {
        resolver = KrutiDevUnicodeResolver()
    }

    @Test
    fun testAllSixteenBenchmarkWords() {
        // 1. भारत: H (भ्) + k (stem -> भ) + k (matra -> भा) + j (र) + r (त)
        assertEquals("भारत", resolver.resolveKeystrokes("Hkkjr"))

        // 2. भाषा: H (भ्) + k (stem) + k (matra) + " (ष्) + k (stem) + k (matra)
        assertEquals("भाषा", resolver.resolveKeystrokes("Hkk\"kk"))

        // 3. हिन्दी: f (pre-consonant ि) + g (ह) + U (न्) + n (द) + h (ी)
        assertEquals("हिन्दी", resolver.resolveKeystrokes("fgUnh"))

        // 4. समय: l (स) + e (म) + ; (य)
        assertEquals("समय", resolver.resolveKeystrokes("le;"))

        // 5. कर्म: d (क) + e (म) + Z (trailing reph)
        assertEquals("कर्म", resolver.resolveKeystrokes("deZ"))

        // 6. प्रश्न: i (प) + z (rakar) + ' (श्) + u (न) -> in KrutiDev: iz'u
        assertEquals("प्रश्न", resolver.resolveKeystrokes("iz'u"))

        // 7. क्षेत्र: { (क्ष्) + k (stem) + s (े) + = (त्र)
        assertEquals("क्षेत्र", resolver.resolveKeystrokes("{ks="))

        // 8. ज्ञान: K (ज्ञ) + k (ा) + u (न)
        assertEquals("ज्ञान", resolver.resolveKeystrokes("Kku"))

        // 9. श्रद्धा: J (श्र) + ) (द्ध) + k (ा)
        assertEquals("श्रद्धा", resolver.resolveKeystrokes("J)k"))

        // 10. हूँ: g (ह) + w (ू) + \u00A1 (ँ chandrabindu)
        assertEquals("हूँ", resolver.resolveKeystrokes("gw\u00A1"))

        // 11. दुःख: n (द) + q (ु) + % (ः visarga) + [ (ख्) + k (stem -> ख)
        assertEquals("दुःख", resolver.resolveKeystrokes("nq%[k"))

        // 12. क़: d (क) + + (nukta) -> canonical decomposed U+0915 U+093C
        val qa = resolver.resolveKeystrokes("d+")
        assertEquals("\u0915\u093C", qa)
        assertEquals("क़", qa)

        // 13. फ़: Q (फ) + + (nukta) -> canonical decomposed U+092B U+093C
        val fa = resolver.resolveKeystrokes("Q+")
        assertEquals("\u092B\u093C", fa)
        assertEquals("फ़", fa)

        // 14. ज़: t (ज) + + (nukta) -> canonical decomposed U+091C U+093C
        val za = resolver.resolveKeystrokes("t+")
        assertEquals("\u091C\u093C", za)
        assertEquals("ज़", za)

        // 15. ड़: M (ड) + + (nukta) -> canonical decomposed U+0921 U+093C
        val dda = resolver.resolveKeystrokes("M+")
        assertEquals("\u0921\u093C", dda)
        assertEquals("ड़", dda)

        // 16. ढ़: < (ढ) + + (nukta) -> canonical decomposed U+0922 U+093C
        val ddha = resolver.resolveKeystrokes("<+")
        assertEquals("\u0922\u093C", ddha)
        assertEquals("ढ़", ddha)
    }

    @Test
    fun testPreConsonantChhotiIVsPostConsonantChhotiI() {
        // Traditional KrutiDev typewriter muscle memory: f then d -> कि
        resolver.reset()
        val a1 = resolver.onKeyInput("f", "")
        assertEquals(0, a1.charsToDeleteBeforeCursor)
        assertEquals("", a1.textToCommit)

        val a2 = resolver.onKeyInput("d", "")
        assertEquals(0, a2.charsToDeleteBeforeCursor)
        assertEquals("कि", a2.textToCommit)

        // Modern touch typing habit: tap क then ि -> कि
        resolver.reset()
        val m1 = resolver.onKeyInput("क", "")
        assertEquals("क", m1.textToCommit)
        val m2 = resolver.onKeyInput("\u093F", "क")
        assertEquals("\u093F", m2.textToCommit)
    }

    @Test
    fun testRephRepositioningAfterMatra() {
        // गर्मी: ग (x), म (e), ी (h), र् (Z)
        assertEquals("गर्मी", resolver.resolveKeystrokes("xehZ"))

        // धर्मों: ध (/) + k (stem -> ध), म (e), ो (vks/s+k), ं (a), र् (Z)
        resolver.reset()
        val out = resolver.resolveKeystrokes("/keZ")
        assertEquals("धर्म", out)
    }

    @Test
    fun testHalfConsonantCompletionViaStandingStem() {
        // क् (D) + k (ा stem) -> क
        resolver.reset()
        val r1 = resolver.onKeyInput("D", "")
        assertEquals("क्", r1.textToCommit)

        val r2 = resolver.onKeyInput("k", "क्")
        assertEquals(1, r2.charsToDeleteBeforeCursor)
        assertEquals("", r2.textToCommit) // Deletes halant, leaving full 'क'

        // Tapping 'k' again adds the 'ा' matra
        val r3 = resolver.onKeyInput("k", "क")
        assertEquals(0, r3.charsToDeleteBeforeCursor)
        assertEquals("ा", r3.textToCommit)
    }

    @Test
    fun testIndependentVowelCombinations() {
        // v (अ) + k (ा) -> आ
        assertEquals("आ", resolver.resolveKeystrokes("vk"))

        // v (अ) + k (ा) + s (े) -> ओ
        assertEquals("ओ", resolver.resolveKeystrokes("vks"))

        // v (अ) + k (ा) + S (ै) -> औ
        assertEquals("औ", resolver.resolveKeystrokes("vkS"))

        // b (इ) + Z (र्) -> ई
        assertEquals("ई", resolver.resolveKeystrokes("bZ"))

        // , (ए) + s (े) -> ऐ
        assertEquals("ऐ", resolver.resolveKeystrokes(",s"))
    }
}
