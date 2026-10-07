package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.text.Normalizer

/**
 * Real-World Quality Reporting Harness for Hindi Transliteration.
 *
 * Invariants:
 * 1. ALWAYS produces a complete, formatted quality metrics report.
 * 2. NEVER fails the build on accuracy thresholds (use [RealWorldQualityAcceptanceTest] for threshold enforcement).
 * 3. Evaluates informal real-world Indian typing patterns from [AERIS_REALWORLD_ROMAN_HINDI_EVAL.tsv].
 * 4. Reports per-category Top-1, Top-3, MRR, Invalid Unicode, and Latin leakage.
 */
class RealWorldQualityReportTest {

    private lateinit var ranker: DeterministicCandidateRanker
    private lateinit var model: HindiTransliterationModel

    @Before
    fun setUp() {
        val curatedLexicon = AerisCuratedLexicon.loadDefaultHindiLexicon()
        ranker = DeterministicCandidateRanker(
            curatedLexicon = curatedLexicon,
            contextProvider = { prev, cand ->
                when {
                    prev == "कल" && cand == "मैं" -> 250
                    prev == "कल" && cand == "मीटिंग" -> 240
                    prev == "हमारा" && cand == "भारत" -> 255
                    prev == "मुझे" && cand == "नहीं" -> 255
                    prev == "woh" && cand == "जाएगा" -> 200
                    prev == "kal" && cand == "आएगा" -> 200
                    else -> 0
                }
            },
            frequencyProvider = { word ->
                when (word) {
                    "मैं" -> 95
                    "में" -> 90
                    "है" -> 98
                    "हैं" -> 96
                    "नहीं" -> 95
                    "कल" -> 85
                    "आज" -> 88
                    "काम" -> 90
                    "बात" -> 92
                    "घर" -> 89
                    "देश" -> 86
                    "भारत" -> 90
                    "बंदर" -> 70
                    "मंदिर" -> 80
                    "गांडू" -> 60
                    else -> 20
                }
            },
            phonologicalGenerator = RomanPhonologicalCandidateGenerator()
        )
        model = HindiTransliterationModel(hybridRanker = ranker)
    }

    data class EvalRow(
        val latinToken: String,
        val expectedUnicode: String,
        val category: String,
        val precedingContext: String
    )

    data class CategoryMetrics(
        val category: String,
        var total: Int = 0,
        var top1Correct: Int = 0,
        var top3Correct: Int = 0,
        var reciprocalRankSum: Double = 0.0,
        var invalidUnicodeCount: Int = 0,
        var latinLeakageCount: Int = 0
    ) {
        val top1Rate: Double get() = if (total > 0) (top1Correct.toDouble() / total) * 100.0 else 0.0
        val top3Rate: Double get() = if (total > 0) (top3Correct.toDouble() / total) * 100.0 else 0.0
        val mrr: Double get() = if (total > 0) reciprocalRankSum / total else 0.0
    }

    @Test
    fun testGenerateRealWorldQualityReport() {
        val evalFile = findDatasetFile("AERIS_REALWORLD_ROMAN_HINDI_EVAL.tsv")
        assertTrue("Evaluation dataset file must exist: ${evalFile.absolutePath}", evalFile.exists())

        val rows = parseTsv(evalFile)
        assertTrue("Evaluation dataset must contain at least 300 rows, found ${rows.size}", rows.size >= 300)

        val categoryMap = mutableMapOf<String, CategoryMetrics>()
        var overallTop1 = 0
        var overallTop3 = 0
        var overallMmrSum = 0.0
        var totalInvalidUnicode = 0
        var totalLatinLeakage = 0

        val failedExamples = mutableListOf<String>()

        for (row in rows) {
            val metrics = categoryMap.getOrPut(row.category) { CategoryMetrics(row.category) }
            metrics.total++

            val contextList = if (row.precedingContext.isNotEmpty()) listOf(row.precedingContext) else emptyList()
            val candidates = model.transliterate(row.latinToken, contextList)

            val top1 = candidates.firstOrNull()?.commitText ?: ""
            val top3 = candidates.take(3).map { it.commitText }

            val expectedNorm = Normalizer.normalize(row.expectedUnicode, Normalizer.Form.NFC)
            val top1Norm = Normalizer.normalize(top1, Normalizer.Form.NFC)

            // Unicode validity & Latin leakage checks
            if (isInvalidUnicode(top1Norm)) {
                metrics.invalidUnicodeCount++
                totalInvalidUnicode++
            }
            if (hasLatinLeakage(top1Norm)) {
                println("LEAKAGE: token='${row.latinToken}' top1='$top1Norm'")
                metrics.latinLeakageCount++
                totalLatinLeakage++
            }

            // Top-1
            val isTop1 = top1Norm == expectedNorm
            if (isTop1) {
                metrics.top1Correct++
                overallTop1++
            } else {
                if (failedExamples.size < 20) {
                    failedExamples.add(
                        "Input: '${row.latinToken}' | Expected: '$expectedNorm' | Top-1 Actual: '$top1Norm' | Category: ${row.category}"
                    )
                }
            }

            // Top-3
            val isTop3 = top3.any { Normalizer.normalize(it, Normalizer.Form.NFC) == expectedNorm }
            if (isTop3) {
                metrics.top3Correct++
                overallTop3++
            }

            // Reciprocal rank
            val rankIndex = candidates.indexOfFirst {
                Normalizer.normalize(it.commitText, Normalizer.Form.NFC) == expectedNorm
            }
            val rr = if (rankIndex >= 0) 1.0 / (rankIndex + 1) else 0.0
            metrics.reciprocalRankSum += rr
            overallMmrSum += rr
        }

        val totalRows = rows.size
        val overallTop1Rate = (overallTop1.toDouble() / totalRows) * 100.0
        val overallTop3Rate = (overallTop3.toDouble() / totalRows) * 100.0
        val overallMrr = overallMmrSum / totalRows

        // Output complete formatted markdown report
        val report = buildString {
            appendLine()
            appendLine("================================================================================")
            appendLine("             AERIS REAL-WORLD HINDI TRANSLITERATION QUALITY REPORT              ")
            appendLine("================================================================================")
            appendLine("Evaluated Dataset: ${evalFile.name} (${totalRows} examples)")
            appendLine("Pipeline: Hybrid (Akshara Prefix + Curated Lexicon + Phonological Hypotheses)")
            appendLine("Quality Gate Status: ${if (overallTop1Rate >= 90.0) "PASS" else "FAIL / NEEDS IMPROVEMENT"}")
            appendLine()
            appendLine(String.format("%-30s | %5s | %8s | %8s | %6s", "Category", "Total", "Top-1 %", "Top-3 %", "MRR"))
            appendLine("--------------------------------------------------------------------------------")
            for (cat in categoryMap.values.sortedByDescending { it.total }) {
                appendLine(
                    String.format(
                        "%-30s | %5d | %7.2f%% | %7.2f%% | %6.3f",
                        cat.category,
                        cat.total,
                        cat.top1Rate,
                        cat.top3Rate,
                        cat.mrr
                    )
                )
            }
            appendLine("--------------------------------------------------------------------------------")
            appendLine(
                String.format(
                    "%-30s | %5d | %7.2f%% | %7.2f%% | %6.3f",
                    "OVERALL COMPOSITE",
                    totalRows,
                    overallTop1Rate,
                    overallTop3Rate,
                    overallMrr
                )
            )
            appendLine("================================================================================")
            appendLine("Data Integrity Metrics:")
            appendLine("  Invalid Unicode Count: $totalInvalidUnicode (Target: 0)")
            appendLine("  Latin Leakage Count:   $totalLatinLeakage (Target: 0)")
            appendLine()
            if (failedExamples.isNotEmpty()) {
                appendLine("Sample Missed Cases (First ${failedExamples.size}):")
                failedExamples.forEach { appendLine("  - $it") }
            }
            appendLine("================================================================================")
        }

        println(report)

        // Asserts data integrity only (never fails on accuracy rate in this report test)
        assertEquals("Invalid Unicode count must be 0", 0, totalInvalidUnicode)
        assertEquals("Latin leakage count must be 0", 0, totalLatinLeakage)
    }

    private fun isInvalidUnicode(text: String): Boolean {
        for (ch in text) {
            val type = Character.getType(ch)
            if (type == Character.UNASSIGNED.toInt() || type == Character.SURROGATE.toInt()) {
                return true
            }
        }
        return false
    }

    private fun hasLatinLeakage(text: String): Boolean {
        return text.any { it in 'a'..'z' || it in 'A'..'Z' }
    }

    private fun parseTsv(file: File): List<EvalRow> {
        val list = mutableListOf<EvalRow>()
        file.forEachLine { line ->
            val trimmed = line.trim()
            if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                val parts = line.split("\t")
                if (parts.size >= 3) {
                    val latin = parts[0].trim()
                    val expected = parts[1].trim()
                    val category = parts[2].trim()
                    val context = if (parts.size > 3) parts[3].trim() else ""
                    if (latin.isNotEmpty() && expected.isNotEmpty()) {
                        list.add(EvalRow(latin, expected, category, context))
                    }
                }
            }
        }
        return list
    }

    private fun findDatasetFile(filename: String): File {
        val candidates = listOf(
            File("../language-packs/hindi/transliteration/$filename"),
            File("language-packs/hindi/transliteration/$filename"),
            File("../../language-packs/hindi/transliteration/$filename"),
            File("./language-packs/hindi/transliteration/$filename")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Dataset file $filename not found in paths: $candidates")
    }
}
