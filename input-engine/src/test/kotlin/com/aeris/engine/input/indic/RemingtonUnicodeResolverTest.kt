package com.aeris.engine.input.indic

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class RemingtonUnicodeResolverTest {

    private lateinit var resolver: RemingtonUnicodeResolver

    @Before
    fun setUp() {
        resolver = RemingtonUnicodeResolver()
    }

    @Test
    fun testAllSixteenBenchmarkWords() {
        // 1. भारत (Hkkjr)
        // H = भ्, k = भ, k = भा, j = र, r = त
        assertEquals("भारत", resolver.resolveKeystrokes("Hkkjr"))

        // 2. भाषा (Hkk"kk)
        // H = भ्, k = भ, k = भा, " = ष्, k = ष, k = षा
        assertEquals("भाषा", resolver.resolveKeystrokes("Hkk\"kk"))

        // 3. हिन्दी
        // Option A: Reference GAIL order (consonant + f)
        assertEquals("हिन्दी", resolver.resolveKeystrokes("gfUnh"))
        // Option B: Aeris extension (chhoti-i before consonant)
        assertEquals("हिन्दी", resolver.resolveKeystrokes("fgUnh"))

        // 4. समय (le;)
        // l = स, e = म, ; = य
        assertEquals("समय", resolver.resolveKeystrokes("le;"))

        // 5. कर्म (dZe)
        // Reference GAIL order: Z (reph) is typed before consonant (d + Z + e -> क + र् + म)
        assertEquals("कर्म", resolver.resolveKeystrokes("dZe"))

        // 6. प्रश्न (iz'u)
        // i = प, z = rakar, ' = श्, u = न
        assertEquals("प्रश्न", resolver.resolveKeystrokes("iz'u"))

        // 7. क्षेत्र ({ks()
        // { = क्ष्, k = क्ष, s = े, ( = त्र
        assertEquals("क्षेत्र", resolver.resolveKeystrokes("{ks("))

        // 8. ज्ञान (Kku)
        // K = ज्ञ, k = ा, u = न
        assertEquals("ज्ञान", resolver.resolveKeystrokes("Kku"))

        // 9. श्रद्धा (J*k)
        // J = श्र, * = द्ध, k = ा
        assertEquals("श्रद्धा", resolver.resolveKeystrokes("J*k"))

        // 10. हूँ (gw + chandrabindu)
        // g = ह, w = ू, ॅ + a (ं) = ँ
        assertEquals("हूँ", resolver.resolveKeystrokes("gwWa"))

        // 11. दुःख (nq#[k)
        // n = द, q = ु, # = ः, [ = ख्, k = ख
        assertEquals("दुःख", resolver.resolveKeystrokes("nq#[k"))

        // 12. क़ (Aeris canonical decomposed U+0915 U+093C)
        // d = क, ` = nukta
        assertEquals("\u0915\u093C", resolver.resolveKeystrokes("d`"))

        // 13. फ़ (Aeris canonical decomposed U+092B U+093C)
        // Q = फ, ` = nukta
        assertEquals("\u092B\u093C", resolver.resolveKeystrokes("Q`"))

        // 14. ज़ (Aeris canonical decomposed U+091C U+093C)
        // t = ज, ` = nukta
        assertEquals("\u091C\u093C", resolver.resolveKeystrokes("t`"))

        // 15. ड़ (Aeris canonical decomposed U+0921 U+093C)
        // M = ड, ` = nukta
        assertEquals("\u0921\u093C", resolver.resolveKeystrokes("M`"))

        // 16. ढ़ (Aeris canonical decomposed U+0922 U+093C)
        // < = ढ, ` = nukta
        assertEquals("\u0922\u093C", resolver.resolveKeystrokes("<`"))
    }

    @Test
    fun testHalantKeyPlusProducesVirama() {
        // In Remington GAIL, + (Shift+=) is the dedicated halant key: d + + -> क्
        assertEquals("\u0915\u094D", resolver.resolveKeystrokes("d+"))
    }

    @Test
    fun testVowelSynthesisRules() {
        // अ (v) + k -> आ
        assertEquals("आ", resolver.resolveKeystrokes("vk"))
        // आ + s (े) -> ओ
        assertEquals("ओ", resolver.resolveKeystrokes("vks"))
        // आ + S (ै) -> औ
        assertEquals("औ", resolver.resolveKeystrokes("vkS"))
        // इ (b) + Z (र्) -> ई
        assertEquals("ई", resolver.resolveKeystrokes("bZ"))
        // उ (m) + q (ु) -> ऊ
        assertEquals("ऊ", resolver.resolveKeystrokes("mq"))
        // ए (,) + s (े) -> ऐ
        assertEquals("ऐ", resolver.resolveKeystrokes(",s"))
    }

    @Test
    fun testDirectConjuncts() {
        // ( = त्र
        assertEquals("त्र", resolver.resolveKeystrokes("("))
        // * = द्ध
        assertEquals("द्ध", resolver.resolveKeystrokes("*"))
        // ~ = द्य
        assertEquals("द्य", resolver.resolveKeystrokes("~"))
        // } = द्व
        assertEquals("द्व", resolver.resolveKeystrokes("}"))
        // J = श्र
        assertEquals("श्र", resolver.resolveKeystrokes("J"))
        // K = ज्ञ
        assertEquals("ज्ञ", resolver.resolveKeystrokes("K"))
        // : = रू
        assertEquals("रू", resolver.resolveKeystrokes(":"))
        // V + z -> ट्र
        assertEquals("ट्र", resolver.resolveKeystrokes("Vz"))
    }
}
