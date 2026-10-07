package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureNanoTime

class HindiTransliterationQualityGateTest {

    private val engine = MultilingualTransliterationEngine(
        initialModels = listOf(HindiTransliterationModel()),
        initialLanguage = TransliterationLanguage.HINDI
    )

    @Test
    fun testExactBenchmarkWords() {
        val testPairs = listOf(
            "bharat" to "भारत",
            "main" to "मैं",
            "mera" to "मेरा",
            "tum" to "तुम",
            "kaise" to "कैसे",
            "hindi" to "हिंदी",
            "pyar" to "प्यार",
            "bahut" to "बहुत",
            "accha" to "अच्छा",
            "karta" to "करता",
            "hu" to "हूँ",
            "tumse" to "तुमसे",
            "love" to "लव",
            "i" to "आई",
            "kal" to "कल"
        )

        var correctTop1 = 0
        for ((roman, expected) in testPairs) {
            engine.reset()
            for (ch in roman) {
                engine.onCharacterInput(ch)
            }
            val resolved = engine.resolvedScriptText
            if (resolved == expected) {
                correctTop1++
            } else {
                println("Failed top-1 for $roman: expected $expected, got $resolved")
            }
            assertEquals("Word '$roman' must resolve to top candidate '$expected'", expected, resolved)
        }

        assertEquals("Top-1 accuracy on benchmark set must be 100%", testPairs.size, correctTop1)

        // Verify alternative candidates
        engine.reset()
        "bharat".forEach { engine.onCharacterInput(it) }
        assertTrue("bharat must contain भरत as alternative candidate",
            engine.candidateAlternatives.any { it.commitText == "भरत" })

        engine.reset()
        "hindi".forEach { engine.onCharacterInput(it) }
        assertTrue("hindi must contain हिन्दी as alternative candidate",
            engine.candidateAlternatives.any { it.commitText == "हिन्दी" })

        engine.reset()
        "kal".forEach { engine.onCharacterInput(it) }
        assertTrue("kal must contain काल as alternative candidate",
            engine.candidateAlternatives.any { it.commitText == "काल" })
    }

    @Test
    fun testLiveProgressiveTyping() {
        engine.reset()

        // Progression 1: m -> ma -> mai -> main
        var out = engine.onCharacterInput('m')
        assertEquals("म", out.resolvedScriptText)

        out = engine.onCharacterInput('a')
        assertEquals("म", out.resolvedScriptText)

        out = engine.onCharacterInput('i')
        assertEquals("मै", out.resolvedScriptText)

        out = engine.onCharacterInput('n')
        assertEquals("मैं", out.resolvedScriptText)

        engine.reset()

        // Progression 2: b -> bh -> bha -> bhar -> bharat
        out = engine.onCharacterInput('b')
        assertEquals("ब", out.resolvedScriptText)

        out = engine.onCharacterInput('h')
        assertEquals("भ", out.resolvedScriptText)

        out = engine.onCharacterInput('a')
        assertEquals("भ", out.resolvedScriptText)

        out = engine.onCharacterInput('r')
        assertEquals("भार", out.resolvedScriptText)

        out = engine.onCharacterInput('a')
        assertEquals("भार", out.resolvedScriptText)

        out = engine.onCharacterInput('t')
        assertEquals("भारत", out.resolvedScriptText)
    }

    @Test
    fun testDeterministicBackspaceLifecycle() {
        engine.reset()
        "bharat".forEach { engine.onCharacterInput(it) }
        assertEquals("भारत", engine.resolvedScriptText)
        assertEquals("bharat", engine.rawLatinInput)

        // Backspace 't' -> bhara -> भार
        var out = engine.onBackspace()
        assertEquals("bhara", out.rawLatinInput)
        assertEquals("भार", out.resolvedScriptText)

        // Backspace 'a' -> bhar -> भार
        out = engine.onBackspace()
        assertEquals("bhar", out.rawLatinInput)
        assertEquals("भार", out.resolvedScriptText)

        // Backspace 'r' -> bha -> भ
        out = engine.onBackspace()
        assertEquals("bha", out.rawLatinInput)
        assertEquals("भ", out.resolvedScriptText)

        // Backspace 'a' -> bh -> भ
        out = engine.onBackspace()
        assertEquals("bh", out.rawLatinInput)
        assertEquals("भ", out.resolvedScriptText)

        // Backspace 'h' -> b -> ब
        out = engine.onBackspace()
        assertEquals("b", out.rawLatinInput)
        assertEquals("ब", out.resolvedScriptText)

        // Backspace 'b' -> empty
        out = engine.onBackspace()
        assertEquals("", out.rawLatinInput)
        assertEquals("", out.resolvedScriptText)
        assertFalse(out.isComposing)
    }

    @Test
    fun testLatencyBenchmarkGate() {
        val testWords = listOf("bharat", "main", "mera", "tumse", "kaise", "bahut", "accha", "pyar", "karta", "love")
        val warmUpRounds = 50
        val measureRounds = 500

        // Warm up JIT
        for (i in 0 until warmUpRounds) {
            for (word in testWords) {
                engine.reset()
                for (ch in word) {
                    engine.onCharacterInput(ch)
                }
            }
        }

        val latenciesMicros = mutableListOf<Long>()

        for (i in 0 until measureRounds) {
            for (word in testWords) {
                engine.reset()
                for (ch in word) {
                    val nanos = measureNanoTime {
                        engine.onCharacterInput(ch)
                    }
                    latenciesMicros.add(nanos / 1000)
                }
            }
        }

        val sorted = latenciesMicros.sorted()
        val p50 = sorted[(sorted.size * 0.50).toInt()]
        val p95 = sorted[(sorted.size * 0.95).toInt()]
        val p99 = sorted[(sorted.size * 0.99).toInt()]

        println("Quality Gate Latency (per keypress): p50=${p50}µs, p95=${p95}µs, p99=${p99}µs")
        assertTrue("p50 latency must be under 1ms (1000µs)", p50 < 1000)
        assertTrue("p95 latency must be under 3ms (3000µs)", p95 < 3000)
        assertTrue("p99 latency must be under 5ms (5000µs)", p99 < 5000)
    }
}
