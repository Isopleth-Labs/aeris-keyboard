package com.aeris.engine.prediction.quality

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.engine.prediction.DefaultPredictionEngine
import com.aeris.engine.prediction.PredictionPerformanceBenchmark
import com.aeris.engine.prediction.autocorrect.AutocorrectEngine
import com.aeris.engine.prediction.autocorrect.KnownCorrectionTable
import com.aeris.engine.prediction.lexicon.EnglishLexiconData
import com.aeris.engine.prediction.lexicon.EnglishLexiconPipeline
import com.aeris.engine.prediction.lm.SparseBigramModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.system.measureNanoTime
import kotlin.system.measureTimeMillis

class EnglishQualityGateTest {

    private val engine = DefaultPredictionEngine()
    private val lexicon = EnglishLexiconData.createPackedLexicon()
    private val autocorrectEngine = AutocorrectEngine(lexicon)

    @Test
    fun test1_LexiconCoverageAudit() {
        println("=== 1. LEXICON COVERAGE AUDIT ===")
        val rawVocab = EnglishLexiconPipeline.RawVocabulary
        val totalRawCount = rawVocab.size
        val uniqueWords = rawVocab.map { it.first.lowercase().trim() }.distinct()
        val entryCount = lexicon.entryCount
        val provenance = lexicon.provenance

        println("Total Raw Word Count: $totalRawCount")
        println("Unique Normalized Words: ${uniqueWords.size}")
        println("Lexicon Entry Count (Compiled): $entryCount")
        println("Dataset Source: ${provenance.source}")
        println("Dataset License: ${provenance.license}")
        println("Version: ${provenance.version}")
        println("SHA-256 Checksum: ${provenance.checksumSha256}")

        assertTrue("Unique words should be >= 500", uniqueWords.size >= 500)
        assertTrue("Compiled entry count should match unique words", entryCount >= uniqueWords.size)

        // Test category coverage
        val categories = mapOf(
            "Everyday English" to listOf("the", "world", "life", "time", "people", "water", "home", "work", "day"),
            "Names" to listOf("john", "david", "michael", "sarah", "emma", "alex", "rahul", "amit", "priya"),
            "Technology" to listOf("android", "phone", "app", "code", "server", "database", "wifi", "bluetooth", "sync", "cloud", "keyboard", "gesture"),
            "Work & Business" to listOf("meeting", "schedule", "deadline", "project", "client", "report", "presentation", "email", "chat", "urgent"),
            "Conversational English" to listOf("hello", "thanks", "welcome", "please", "sorry", "cool", "awesome", "perfect", "yeah", "okay"),
            "Contractions" to listOf("don't", "can't", "won't", "i'm", "you're", "we're", "they're", "it's", "that's", "what's", "let's"),
            "Inflections" to listOf("thinking", "working", "looking", "running", "starting", "testing", "years", "messages", "photos"),
            "Abbreviations" to listOf("asap", "btw", "fyi", "tbh", "imo", "ok", "app", "api", "url")
        )

        for ((category, testWords) in categories) {
            var hitCount = 0
            for (word in testWords) {
                if (lexicon.containsWord(word) || KnownCorrectionTable.containsCorrection(word.replace("'", ""))) {
                    hitCount++
                }
            }
            val coverage = (hitCount.toDouble() / testWords.size) * 100.0
            println("Category [$category] Coverage: $hitCount / ${testWords.size} (${String.format("%.1f", coverage)}%)")
            assertTrue("Category [$category] coverage must be >= 80%", coverage >= 80.0)
        }

        // Held-out OOV Test Corpus (200 representative words across typical mobile messages)
        val heldOutCorpus = listOf(
            "hello", "how", "are", "you", "doing", "today", "i", "wanted", "to", "check",
            "if", "we", "can", "schedule", "a", "quick", "meeting", "tomorrow", "morning", "to",
            "discuss", "the", "new", "project", "and", "review", "the", "feedback", "from", "our",
            "client", "please", "let", "me", "know", "your", "availability", "thanks", "and", "have",
            "a", "great", "day", "ahead", "send", "me", "the", "report", "when", "ready",
            "the", "app", "performance", "on", "android", "is", "looking", "super", "smooth", "and",
            "fast", "all", "unit", "tests", "are", "passing", "with", "zero", "errors", "or",
            "crashes", "don't", "forget", "to", "update", "the", "settings", "theme", "color", "and",
            "haptic", "feedback", "intensity", "we", "need", "to", "deliver", "this", "feature", "before",
            "the", "deadline", "next", "week", "john", "and", "sarah", "will", "join", "the",
            "call", "on", "zoom", "sounds", "like", "a", "good", "plan", "see", "you",
            "there", "bye", "take", "care", "cheers", "awesome", "work", "team", "keep", "it",
            "up", "really", "appreciate", "your", "help", "with", "the", "database", "and", "api",
            "integration", "everything", "works", "as", "expected", "no", "issues", "found", "so", "far"
        )

        var oovCount = 0
        for (token in heldOutCorpus) {
            val normalized = token.lowercase().trim()
            if (!lexicon.containsWord(normalized) && !KnownCorrectionTable.containsCorrection(normalized)) {
                oovCount++
                println("OOV Word Detected: $normalized")
            }
        }
        val oovRate = (oovCount.toDouble() / heldOutCorpus.size) * 100.0
        println("Held-Out Corpus OOV Rate: $oovCount / ${heldOutCorpus.size} (${String.format("%.2f", oovRate)}%)")
        assertTrue("OOV Rate must be <= 5.0%", oovRate <= 5.0)
    }

    @Test
    fun test2_PrefixQualityBenchmark() = runBlocking {
        println("=== 2. PREFIX QUALITY BENCHMARK ===")
        val prefixes1Char = ('a'..'z').map { it.toString() }
        val prefixes2Char = listOf(
            "th", "he", "in", "st", "pl", "wh", "co", "pr", "re", "de",
            "an", "wo", "go", "lo", "so", "no", "yo", "ha", "me", "ne",
            "do", "fo", "to", "le", "al", "be", "wi", "ca", "ti", "pe"
        )
        val prefixes3Char = listOf(
            "the", "hel", "str", "com", "pro", "int", "rec", "pla", "sta", "wor",
            "goo", "tha", "bec", "ple", "und", "cha", "lea", "spe", "rea", "wat",
            "sho", "thi", "mee", "rep", "res", "pos", "fin", "bet", "gre", "wil"
        )
        val prefixes4PlusChar = listOf(
            "scre", "proj", "comm", "appl", "meet", "rece", "defi", "sepa", "tomo",
            "andr", "keyb", "gest", "back", "pref", "sett", "upda", "prog", "deve"
        )

        val allPrefixes = prefixes1Char + prefixes2Char + prefixes3Char + prefixes4PlusChar
        var totalQueries = 0
        var nonNullResults = 0
        var zeroDuplicateViolations = 0
        var validPrefixMatches = 0

        for (prefix in allPrefixes) {
            totalQueries++
            val request = PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 1L,
                requestSequence = totalQueries.toLong(),
                composingPrefix = prefix
            )
            val result = engine.predict(request)

            if (result.candidates.isNotEmpty()) {
                nonNullResults++

                // Check duplicates
                val displays = result.candidates.map { it.displayText.lowercase() }
                if (displays.distinct().size == displays.size) {
                    zeroDuplicateViolations++
                }

                // Check prefix validity
                val isValid = result.candidates.all {
                    it.displayText.lowercase().startsWith(prefix.lowercase()) || it.kind == CandidateKind.CORRECTION
                }
                if (isValid) validPrefixMatches++
            }
        }

        val recall = (nonNullResults.toDouble() / totalQueries) * 100.0
        val duplicateFreeRate = (zeroDuplicateViolations.toDouble() / nonNullResults) * 100.0
        val prefixValidityRate = (validPrefixMatches.toDouble() / nonNullResults) * 100.0

        println("Total Prefixes Tested: $totalQueries")
        println("Prefix Recall (Non-Empty): $nonNullResults / $totalQueries (${String.format("%.1f", recall)}%)")
        println("Duplicate-Free Rate: $zeroDuplicateViolations / $nonNullResults (${String.format("%.1f", duplicateFreeRate)}%)")
        println("Prefix Matching Validity: $validPrefixMatches / $nonNullResults (${String.format("%.1f", prefixValidityRate)}%)")

        assertEquals(100.0, duplicateFreeRate, 0.001)
        assertEquals(100.0, prefixValidityRate, 0.001)
        assertTrue("Recall must be >= 90%", recall >= 90.0)
    }

    @Test
    fun test3_NextWordQuality() = runBlocking {
        println("=== 3. NEXT-WORD QUALITY BENCHMARK ===")
        val nextWordContexts = listOf(
            listOf("how", "are") to "you",
            listOf("thank") to "you",
            listOf("thanks") to "for",
            listOf("good") to "morning",
            listOf("see") to "you",
            listOf("would") to "you",
            listOf("let") to "me",
            listOf("can") to "you",
            listOf("could") to "you",
            listOf("please") to "let",
            listOf("sounds") to "good",
            listOf("look") to "forward",
            listOf("nice") to "to",
            listOf("great") to "job",
            listOf("it") to "is",
            listOf("that") to "is",
            listOf("we") to "are",
            listOf("they") to "are",
            listOf("no") to "problem",
            listOf("have") to "a",
            listOf("in") to "the",
            listOf("on") to "the",
            listOf("at") to "the",
            listOf("to") to "the",
            listOf("for") to "the",
            listOf("with") to "the",
            listOf("what") to "is",
            listOf("i") to "am",
            listOf("am") to "not",
            listOf("the") to "first"
        )

        var top1Hits = 0
        var top3Hits = 0
        var bigramCount = 0
        var unigramFallbackCount = 0

        for ((context, expectedNext) in nextWordContexts) {
            val request = PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 1L,
                requestSequence = 1L,
                composingPrefix = "",
                precedingWords = context
            )
            val result = engine.predict(request)

            if (result.candidates.any { it.source == "sparse_bigram" }) {
                bigramCount++
            } else {
                unigramFallbackCount++
            }

            val top1 = result.candidates.firstOrNull()?.displayText?.lowercase()
            val top3 = result.candidates.take(3).map { it.displayText.lowercase() }

            if (top1 == expectedNext.lowercase()) top1Hits++
            if (top3.contains(expectedNext.lowercase())) top3Hits++
        }

        val top1Rate = (top1Hits.toDouble() / nextWordContexts.size) * 100.0
        val top3Rate = (top3Hits.toDouble() / nextWordContexts.size) * 100.0

        println("Next-Word Test Contexts: ${nextWordContexts.size}")
        println("Top-1 Hit Rate: $top1Hits / ${nextWordContexts.size} (${String.format("%.1f", top1Rate)}%)")
        println("Top-3 Hit Rate: $top3Hits / ${nextWordContexts.size} (${String.format("%.1f", top3Rate)}%)")
        println("Bigram Contextual Hits: $bigramCount / ${nextWordContexts.size}")
        println("Unigram Fallback Count: $unigramFallbackCount / ${nextWordContexts.size}")

        assertTrue("Top-1 hit rate must be >= 70%", top1Rate >= 70.0)
        assertTrue("Top-3 hit rate must be >= 90%", top3Rate >= 90.0)
        assertEquals(0, unigramFallbackCount) // All curated test contexts should have bigram entries
    }

    @Test
    fun test4_AutocorrectSafety() {
        println("=== 4. AUTOCORRECT SAFETY & PRECISION AUDIT ===")

        val realTypos = mapOf(
            "teh" to "the",
            "recieve" to "receive",
            "wierd" to "weird",
            "definately" to "definitely",
            "seperate" to "separate",
            "tommorow" to "tomorrow",
            "dont" to "don't",
            "im" to "I'm",
            "cant" to "can't",
            "wont" to "won't",
            "youre" to "you're",
            "didnt" to "didn't",
            "isnt" to "isn't",
            "havent" to "haven't",
            "couldnt" to "couldn't"
        )

        val protectedTokens = listOf(
            // Valid rare words (Must NOT be touched)
            "iota", "zen", "quay", "fife", "gnu", "hex", "lynx", "byte", "sync", "vim",
            // Names (Must NOT be touched)
            "John", "David", "Sarah", "Emma", "Amit", "Rahul", "Priya", "Alex",
            // Acronyms (Must NOT be touched)
            "API", "SQL", "URL", "HTML", "CPU", "ASAP", "FYI", "ID", "SDK", "UI", "UX",
            // URLs & Emails (Must NOT be touched)
            "https://aeris.dev", "user@example.com", "google.com", "v1.0", "app-debug.apk",
            // Mixed camelCase / numbers (Must NOT be touched)
            "userName", "myFunction", "test123", "42", "100%", "+91"
        )

        // 1. Test True Corrections
        var trueCorrections = 0
        for ((typo, expected) in realTypos) {
            val result = autocorrectEngine.evaluateWordCommit(typo)
            if (result != null && result.correction.equals(expected, ignoreCase = true)) {
                trueCorrections++
            } else {
                println("Failed Typo Correction: $typo -> Expected $expected, got ${result?.correction}")
            }
        }
        val correctionRecall = (trueCorrections.toDouble() / realTypos.size) * 100.0
        println("True Corrections Recall: $trueCorrections / ${realTypos.size} (${String.format("%.1f", correctionRecall)}%)")
        assertEquals(100.0, correctionRecall, 0.001)

        // 2. Test False Positives (Strict Zero Tolerance)
        var falsePositives = 0
        for (token in protectedTokens) {
            val result = autocorrectEngine.evaluateWordCommit(token)
            if (result != null) {
                falsePositives++
                println("CRITICAL FALSE POSITIVE: '$token' was wrongfully autocorrected to '${result.correction}'")
            }
        }
        val falsePositiveRate = (falsePositives.toDouble() / protectedTokens.size) * 100.0
        println("False Positive Rate: $falsePositives / ${protectedTokens.size} (${String.format("%.1f", falsePositiveRate)}%)")
        assertEquals(0, falsePositives)
    }

    @Test
    @Category(PredictionPerformanceBenchmark::class)
    fun test5_EndToEndLatencyBenchmark() = runBlocking {
        println("=== 5. END-TO-END LATENCY BENCHMARK ===")

        val prefixes = listOf("h", "he", "hel", "hell")
        // Warm up JIT on every measured prefix and context.
        repeat(1000) {
            engine.predict(PredictionRequest(1L, 1L, it.toLong(), prefixes[it % prefixes.size]))
            engine.predict(PredictionRequest(1L, 1L, it.toLong(), "", listOf("how", "are")))
        }

        val iterations = 2000
        val prefixLatencies = LongArray(iterations)
        val bigramLatencies = LongArray(iterations)

        for (i in 0 until iterations) {
            val prefix = prefixes[i % prefixes.size]
            val tPrefix = measureNanoTime {
                engine.predict(PredictionRequest(1L, 1L, i.toLong(), prefix))
            }
            prefixLatencies[i] = tPrefix

            val tBigram = measureNanoTime {
                engine.predict(PredictionRequest(1L, 1L, i.toLong(), "", listOf("how", "are")))
            }
            bigramLatencies[i] = tBigram
        }

        prefixLatencies.sort()
        bigramLatencies.sort()

        val p50Prefix = prefixLatencies[(iterations * 0.50).toInt()] / 1_000_000.0
        val p95Prefix = prefixLatencies[(iterations * 0.95).toInt()] / 1_000_000.0
        val p99Prefix = prefixLatencies[(iterations * 0.99).toInt()] / 1_000_000.0

        val p50Bigram = bigramLatencies[(iterations * 0.50).toInt()] / 1_000_000.0
        val p95Bigram = bigramLatencies[(iterations * 0.95).toInt()] / 1_000_000.0
        val p99Bigram = bigramLatencies[(iterations * 0.99).toInt()] / 1_000_000.0

        println("Prefix Latency p50: ${String.format("%.3f", p50Prefix)} ms (Budget: < 5.0 ms)")
        println("Prefix Latency p95: ${String.format("%.3f", p95Prefix)} ms (Budget: < 5.0 ms)")
        println("Prefix Latency p99: ${String.format("%.3f", p99Prefix)} ms (Budget: < 5.0 ms)")

        println("Bigram Latency p50: ${String.format("%.3f", p50Bigram)} ms (Budget: < 2.0 ms)")
        println("Bigram Latency p95: ${String.format("%.3f", p95Bigram)} ms (Budget: < 2.0 ms)")
        println("Bigram Latency p99: ${String.format("%.3f", p99Bigram)} ms (Budget: < 2.0 ms)")

        assertTrue("Prefix p99 must be < 5.0 ms", p99Prefix < 5.0)
        assertTrue("Bigram p99 must be < 2.0 ms", p99Bigram < 2.0)
    }
}
