package com.aeris.training.backend.djl

import org.junit.Assert.*
import org.junit.Test
import java.text.BreakIterator
import java.text.Normalizer

class UnicodeDiagnosticEvaluatorTest {

    private fun getCodePoints(s: String): IntArray {
        val norm = Normalizer.normalize(s, Normalizer.Form.NFC)
        return norm.codePoints().toArray()
    }

    private fun getGraphemeClusters(s: String): List<String> {
        val norm = Normalizer.normalize(s, Normalizer.Form.NFC)
        val iter = BreakIterator.getCharacterInstance()
        iter.setText(norm)
        val clusters = mutableListOf<String>()
        var start = iter.first()
        var end = iter.next()
        while (end != BreakIterator.DONE) {
            clusters.add(norm.substring(start, end))
            start = end
            end = iter.next()
        }
        return clusters
    }

    private fun levenshteinCodePoints(s1: IntArray, s2: IntArray): Int {
        val m = s1.size
        val n = s2.size
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }

    @Test
    fun testDevanagariKi() {
        val ki = "कि" // U+0915 (KA) + U+093F (VOWEL SIGN I)
        val cps = getCodePoints(ki)
        assertEquals("कि must consist of exactly 2 Unicode code points", 2, cps.size)
        assertEquals(0x0915, cps[0]) // Devanagari Ka
        assertEquals(0x093F, cps[1]) // Devanagari Vowel Sign I

        val clusters = getGraphemeClusters(ki)
        assertEquals("BreakIterator must treat 'कि' as 1 grapheme cluster", 1, clusters.size)
        assertEquals("कि", clusters[0])
    }

    @Test
    fun testDevanagariConjunctNamaste() {
        val word = "नमस्ते" // N + M + S + VIRAMA + T + E
        val cps = getCodePoints(word)
        assertEquals("नमस्ते has 6 Unicode code points", 6, cps.size)

        val clusters = getGraphemeClusters(word)
        // BreakIterator separates: न, म, स्, ते or न, म, स्ते
        assertTrue("नमस्ते grapheme count should be between 3 and 4", clusters.size in 3..4)
    }

    @Test
    fun testCodePointCerVsCharCer() {
        val target = "क्योंकि"
        val predClose = "क्योकी"
        val predFar = "भारत"

        val targetCps = getCodePoints(target)
        val closeCps = getCodePoints(predClose)
        val farCps = getCodePoints(predFar)

        val distClose = levenshteinCodePoints(closeCps, targetCps)
        val distFar = levenshteinCodePoints(farCps, targetCps)

        val cerClose = distClose.toDouble() / targetCps.size
        val cerFar = distFar.toDouble() / targetCps.size

        println("Target: $target (len=${targetCps.size} cps)")
        println("Close: $predClose (dist=$distClose, CER=${"%.4f".format(cerClose)})")
        println("Far: $predFar (dist=$distFar, CER=${"%.4f".format(cerFar)})")

        assertTrue("CER of 'क्योकी' must be much lower than 'भारत'", cerClose < cerFar)
        assertTrue("CER of 'क्योकी' must be < 0.4", cerClose < 0.4)
        assertTrue("CER of 'भारत' must be > 0.8", cerFar > 0.8)
    }
}
