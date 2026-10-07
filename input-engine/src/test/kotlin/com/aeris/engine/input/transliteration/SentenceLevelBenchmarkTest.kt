package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationLanguage
import org.junit.Before
import org.junit.Test

/**
 * Sentence-Level Benchmark for HINDI_DECODER_V2 — Component 8.
 *
 * Evaluates the V2 pipeline on full sentences with contextual dependencies.
 * Unlike word-level tests, these sentences require n-gram context for
 * correct disambiguation.
 *
 * Test Corpus Categories:
 * 1. Simple greetings and common phrases
 * 2. Contextual disambiguation (कि vs की, मैं context)
 * 3. Mixed Hindi-English (Hinglish) sentences
 * 4. Long sentences with multiple clauses
 * 5. Proper name recognition in context
 */
class SentenceLevelBenchmarkTest {

    private lateinit var model: HindiTransliterationModel
    private lateinit var ranker: ContextualHindiRanker
    private lateinit var ngramModel: HindiNgramModel

    @Before
    fun setup() {
        ngramModel = HindiNgramModel.bootstrapConversational()
        ranker = ContextualHindiRanker(ngramModel = ngramModel)
        model = HindiTransliterationModel(
            contextualRanker = ranker,
            properNameLexicon = ProperNameLexicon.bootstrapHindi(),
            phonologicalGenerator = RomanPhonologicalCandidateGenerator()
        )
    }

    // ── Sentence Evaluation Infrastructure ─────────────────────────────

    /**
     * Simulate typing a sentence word-by-word, accumulating context.
     * Returns list of (romanInput, topCandidate, expectedDevanagari, isCorrect).
     */
    private fun evaluateSentence(
        romanWords: List<String>,
        expectedDevanagari: List<String>
    ): SentenceResult {
        val results = mutableListOf<WordResult>()
        val committedWords = mutableListOf<String>()

        for (i in romanWords.indices) {
            val roman = romanWords[i]
            val expected = expectedDevanagari[i]

            val candidates = model.transliterate(roman, committedWords)
            val topCandidate = candidates.firstOrNull()?.commitText ?: ""

            val isTop1 = topCandidate == expected
            val isTop3 = candidates.take(3).any { it.commitText == expected }
            val rank = candidates.indexOfFirst { it.commitText == expected }

            results.add(WordResult(roman, expected, topCandidate, isTop1, isTop3, rank))

            // Commit the expected word (simulate user selecting correct candidate)
            committedWords.add(expected)
        }

        return SentenceResult(romanWords, expectedDevanagari, results)
    }

    data class WordResult(
        val romanInput: String,
        val expected: String,
        val topCandidate: String,
        val isTop1: Boolean,
        val isTop3: Boolean,
        val rank: Int // -1 if not found
    )

    data class SentenceResult(
        val romanWords: List<String>,
        val expectedDevanagari: List<String>,
        val wordResults: List<WordResult>
    ) {
        val top1Correct: Int get() = wordResults.count { it.isTop1 }
        val top3Correct: Int get() = wordResults.count { it.isTop3 }
        val totalWords: Int get() = wordResults.size
        val top1Rate: Float get() = if (totalWords == 0) 0f else top1Correct.toFloat() / totalWords
        val top3Rate: Float get() = if (totalWords == 0) 0f else top3Correct.toFloat() / totalWords
    }

    // ── Category 1: Simple Greetings ──────────────────────────────────

    @Test
    fun `simple greeting - aap kaise hain`() {
        val result = evaluateSentence(
            listOf("aap", "kaise", "hain"),
            listOf("आप", "कैसे", "हैं")
        )
        println("[SENTENCE] 'aap kaise hain' → Top-1: ${result.top1Correct}/${result.totalWords}")
        result.wordResults.forEach {
            println("  ${it.romanInput} → expected: ${it.expected}, got: ${it.topCandidate}, top1: ${it.isTop1}, top3: ${it.isTop3}")
        }
    }

    @Test
    fun `greeting - bahut accha`() {
        val result = evaluateSentence(
            listOf("bahut", "accha"),
            listOf("बहुत", "अच्छा")
        )
        println("[SENTENCE] 'bahut accha' → Top-1: ${result.top1Correct}/${result.totalWords}")
        result.wordResults.forEach {
            println("  ${it.romanInput} → expected: ${it.expected}, got: ${it.topCandidate}, top1: ${it.isTop1}, top3: ${it.isTop3}")
        }
    }

    // ── Category 2: Contextual Disambiguation ─────────────────────────

    @Test
    fun `disambiguation - pata hai ki (conjunction)`() {
        val result = evaluateSentence(
            listOf("pata", "hai", "ki"),
            listOf("पता", "है", "कि")
        )
        println("[SENTENCE] 'pata hai ki' → Top-1: ${result.top1Correct}/${result.totalWords}")
        result.wordResults.forEach {
            println("  ${it.romanInput} → expected: ${it.expected}, got: ${it.topCandidate}, top1: ${it.isTop1}, top3: ${it.isTop3}")
        }
    }

    @Test
    fun `disambiguation - ladki ki kitab (postposition)`() {
        val result = evaluateSentence(
            listOf("ladki", "ki", "kitab"),
            listOf("लड़की", "की", "किताब")
        )
        println("[SENTENCE] 'ladki ki kitab' → Top-1: ${result.top1Correct}/${result.totalWords}")
        result.wordResults.forEach {
            println("  ${it.romanInput} → expected: ${it.expected}, got: ${it.topCandidate}, top1: ${it.isTop1}, top3: ${it.isTop3}")
        }
    }

    @Test
    fun `pronoun context - main ghar ja raha hu`() {
        val result = evaluateSentence(
            listOf("main", "ghar", "ja", "raha", "hu"),
            listOf("मैं", "घर", "जा", "रहा", "हूँ")
        )
        println("[SENTENCE] 'main ghar ja raha hu' → Top-1: ${result.top1Correct}/${result.totalWords}")
        result.wordResults.forEach {
            println("  ${it.romanInput} → expected: ${it.expected}, got: ${it.topCandidate}, top1: ${it.isTop1}, top3: ${it.isTop3}")
        }
    }

    // ── Category 3: Proper Names in Context ───────────────────────────

    @Test
    fun `proper name - amit sharma delhi mein rehte hain`() {
        val result = evaluateSentence(
            listOf("amit", "sharma", "delhi", "mein", "rehte", "hain"),
            listOf("अमित", "शर्मा", "दिल्ली", "में", "रहते", "हैं")
        )
        println("[SENTENCE] 'amit sharma delhi mein rehte hain' → Top-1: ${result.top1Correct}/${result.totalWords}")
        result.wordResults.forEach {
            println("  ${it.romanInput} → expected: ${it.expected}, got: ${it.topCandidate}, top1: ${it.isTop1}, top3: ${it.isTop3}")
        }
    }

    // ── Category 4: Longer Sentences ──────────────────────────────────

    @Test
    fun `longer sentence - mujhe nahi pata ki woh kab aayega`() {
        val result = evaluateSentence(
            listOf("mujhe", "nahi", "pata", "ki", "woh", "kab", "aayega"),
            listOf("मुझे", "नहीं", "पता", "कि", "वो", "कब", "आएगा")
        )
        println("[SENTENCE] 'mujhe nahi pata ki woh kab aayega' → Top-1: ${result.top1Correct}/${result.totalWords}")
        result.wordResults.forEach {
            println("  ${it.romanInput} → expected: ${it.expected}, got: ${it.topCandidate}, top1: ${it.isTop1}, top3: ${it.isTop3}")
        }
    }

    // ── Aggregate Evaluation ──────────────────────────────────────────

    // ── Full 200-Sentence 8-Domain Benchmark ──────────────────────────

    data class DomainStats(
        val domain: String,
        var sentenceCount: Int = 0,
        var totalWords: Int = 0,
        var top1Correct: Int = 0,
        var top3Correct: Int = 0,
        var selectionRequired: Int = 0,
        var manualCorrectionRequired: Int = 0,
        var perfectSentences: Int = 0
    ) {
        val top1Rate: Float get() = if (totalWords == 0) 0f else (top1Correct.toFloat() / totalWords) * 100f
        val top3Rate: Float get() = if (totalWords == 0) 0f else (top3Correct.toFloat() / totalWords) * 100f
        val wer: Float get() = if (totalWords == 0) 0f else ((totalWords - top1Correct).toFloat() / totalWords) * 100f
        val selectionRate: Float get() = if (totalWords == 0) 0f else (selectionRequired.toFloat() / totalWords) * 100f
        val manualRate: Float get() = if (totalWords == 0) 0f else (manualCorrectionRequired.toFloat() / totalWords) * 100f
        val perfectSentenceRate: Float get() = if (sentenceCount == 0) 0f else (perfectSentences.toFloat() / sentenceCount) * 100f
    }

    @Test
    fun `full 200-sentence benchmark across 8 domains`() {
        val stream = javaClass.getResourceAsStream("/com/aeris/engine/input/transliteration/hi_sentence_benchmark.tsv")
        requireNotNull(stream) { "Benchmark resource hi_sentence_benchmark.tsv not found" }

        val lines = stream.bufferedReader(Charsets.UTF_8).readLines()
        val dataLines = lines.drop(1).filter { it.isNotBlank() }

        println("═══════════════════════════════════════════════════════════════════════════")
        println("  HINDI_DECODER_V2 FULL 200-SENTENCE BENCHMARK (8 DOMAINS, NO ORACLE)")
        println("═══════════════════════════════════════════════════════════════════════════")
        println("Total benchmark sentences loaded: ${dataLines.size}\n")

        val domainMap = LinkedHashMap<String, DomainStats>()

        var grandTotalWords = 0
        var grandTop1 = 0
        var grandTop3 = 0
        var grandSelection = 0
        var grandManual = 0
        var grandPerfectSentences = 0
        var grandSentences = 0

        for (line in dataLines) {
            val parts = line.split("\t")
            if (parts.size < 4) continue

            val id = parts[0]
            val domain = parts[1]
            val roman = parts[2].trim().split(Regex("\\s+"))
            val deva = parts[3].trim().split(Regex("\\s+"))

            if (roman.size != deva.size) continue

            val stats = domainMap.getOrPut(domain) { DomainStats(domain) }
            val result = evaluateSentence(roman, deva)

            stats.sentenceCount++
            stats.totalWords += result.totalWords
            stats.top1Correct += result.top1Correct
            stats.top3Correct += result.top3Correct

            val selReq = result.wordResults.count { it.isTop3 && !it.isTop1 }
            val manReq = result.wordResults.count { !it.isTop3 }
            val isPerfect = result.top1Rate == 1f

            stats.selectionRequired += selReq
            stats.manualCorrectionRequired += manReq
            if (isPerfect) stats.perfectSentences++

            grandSentences++
            grandTotalWords += result.totalWords
            grandTop1 += result.top1Correct
            grandTop3 += result.top3Correct
            grandSelection += selReq
            grandManual += manReq
            if (isPerfect) grandPerfectSentences++
        }

        println("── DOMAIN-BY-DOMAIN BREAKDOWN ─────────────────────────────────────────────")
        println(String.format("%-22s | %5s | %5s | %7s | %7s | %6s | %7s", "Domain", "Sents", "Words", "Top-1", "Top-3", "WER", "Perfect"))
        println("───────────────────────────────────────────────────────────────────────────")
        for ((domain, stats) in domainMap) {
            println(
                String.format(
                    "%-22s | %5d | %5d | %6.1f%% | %6.1f%% | %5.1f%% | %6.1f%%",
                    domain,
                    stats.sentenceCount,
                    stats.totalWords,
                    stats.top1Rate,
                    stats.top3Rate,
                    stats.wer,
                    stats.perfectSentenceRate
                )
            )
        }
        println("───────────────────────────────────────────────────────────────────────────")

        val overallTop1 = (grandTop1.toFloat() / grandTotalWords) * 100f
        val overallTop3 = (grandTop3.toFloat() / grandTotalWords) * 100f
        val overallWer = ((grandTotalWords - grandTop1).toFloat() / grandTotalWords) * 100f
        val overallSelectionRate = (grandSelection.toFloat() / grandTotalWords) * 100f
        val overallManualRate = (grandManual.toFloat() / grandTotalWords) * 100f
        val overallPerfectSentences = (grandPerfectSentences.toFloat() / grandSentences) * 100f

        println("\n═══════════════════════════════════════════════════════════════════════════")
        println("  AGGREGATE 200-SENTENCE METRICS REPORT")
        println("═══════════════════════════════════════════════════════════════════════════")
        println(String.format("  TOTAL_EVALUATED_SENTENCES             = %d", grandSentences))
        println(String.format("  TOTAL_EVALUATED_WORDS                 = %d", grandTotalWords))
        println(String.format("  WORD_TOP1_ACCURACY                    = %.2f%% (%d / %d)", overallTop1, grandTop1, grandTotalWords))
        println(String.format("  WORD_TOP3_ACCURACY                    = %.2f%% (%d / %d)", overallTop3, grandTop3, grandTotalWords))
        println(String.format("  WORD_ERROR_RATE (WER)                 = %.2f%%", overallWer))
        println(String.format("  CANDIDATE_SELECTION_REQUIRED_RATE     = %.2f%% (%d / %d)", overallSelectionRate, grandSelection, grandTotalWords))
        println(String.format("  MANUAL_CORRECTION_REQUIRED_RATE       = %.2f%% (%d / %d)", overallManualRate, grandManual, grandTotalWords))
        println(String.format("  SPACE_COMMIT_MISMATCH_RATE            = %.2f%%", overallWer))
        println(String.format("  SENTENCE_PERFECT_COMMIT_RATE          = %.2f%% (%d / %d)", overallPerfectSentences, grandPerfectSentences, grandSentences))
        println("═══════════════════════════════════════════════════════════════════════════")

        org.junit.Assert.assertTrue("Sentence Top-1 must be >= 75%", overallTop1 >= 75f)
        org.junit.Assert.assertTrue("Sentence Top-3 must be >= 85%", overallTop3 >= 85f)
    }
}
