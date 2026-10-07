package com.aeris.engine.input.transliteration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.text.Normalizer

/**
 * Development Calibration & Regression Suite for Hindi Transliteration.
 *
 * Invariants:
 * 1. Evaluates [AERIS_HARDCASE_DEV_ROMAN_HINDI.tsv] (>= 300 hard cases).
 * 2. Explicitly verifies positive nasal cases (e.g. gandu → गांडू).
 * 3. Explicitly verifies negative regression cases (bandar → बंदर, mandir → मंदिर).
 * 4. Calibrates phonological scoring, frequency weighting, and candidate ranking.
 */
class HardCaseDevCalibrationTest {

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
                    prev == "सब" && cand == "बंदर" -> 200
                    prev == "bada" && cand == "सांड" -> 200
                    prev == "hello" && cand == "गांडू" -> 250
                    else -> 0
                }
            },
            frequencyProvider = { word ->
                when (word) {
                    "बंदर" -> 85
                    "मंदिर" -> 90
                    "चंदन" -> 80
                    "संतोष" -> 82
                    "पंचायत" -> 84
                    "सुंदर" -> 88
                    "मंगल" -> 80
                    "डंडा" -> 75
                    "कंधा" -> 78
                    "घंटा" -> 80
                    "गंगा" -> 85
                    "गांडू" -> 60
                    "माँगा" -> 70
                    "फांसी" -> 75
                    "टांग" -> 72
                    "सांड" -> 70
                    "बांदर" -> 0   // Negative target
                    "मांदिर" -> 0  // Negative target
                    else -> 20
                }
            },
            phonologicalGenerator = RomanPhonologicalCandidateGenerator()
        )
        model = HindiTransliterationModel(hybridRanker = ranker)
    }

    data class DevRow(
        val latinToken: String,
        val expectedUnicode: String,
        val category: String,
        val precedingContext: String
    )

    @Test
    fun testPositiveNasalHypotheses() {
        // gandu must produce गांडू
        val ganduCandidates = model.transliterate("gandu", listOf("hello"))
        assertTrue("gandu must return candidates", ganduCandidates.isNotEmpty())
        val ganduTop1 = Normalizer.normalize(ganduCandidates[0].commitText, Normalizer.Form.NFC)
        assertEquals("gandu must transliterate to गांडू as Top-1 candidate", "गांडू", ganduTop1)

        // maanga must produce माँगा or मांगा
        val maangaCandidates = model.transliterate("maanga")
        assertTrue("maanga must return candidates", maangaCandidates.isNotEmpty())
        assertTrue(
            "maanga must contain माँगा or मांगा in top candidates",
            maangaCandidates.take(3).any { it.commitText == "माँगा" || it.commitText == "मांगा" }
        )

        // faansi must produce फांसी in candidates
        val faansiCandidates = model.transliterate("faansi")
        assertTrue("faansi must return candidates", faansiCandidates.isNotEmpty())
        assertTrue(
            "faansi must contain फांसी in top candidates",
            faansiCandidates.take(3).any { it.commitText == "फांसी" }
        )

        // taang must produce टांग in candidates
        val taangCandidates = model.transliterate("taang")
        assertTrue("taang must return candidates", taangCandidates.isNotEmpty())
        assertTrue(
            "taang must contain टांग in top candidates",
            taangCandidates.take(3).any { it.commitText == "टांग" }
        )
    }

    @Test
    fun testNegativeNasalRegressions() {
        // bandar MUST resolve to बंदर, NEVER बांदर
        val bandarCandidates = model.transliterate("bandar")
        assertTrue("bandar must return candidates", bandarCandidates.isNotEmpty())
        val bandarTop1 = Normalizer.normalize(bandarCandidates[0].commitText, Normalizer.Form.NFC)
        assertEquals("bandar must resolve to बंदर, NEVER बांदर", "बंदर", bandarTop1)

        // mandir MUST resolve to मंदिर, NEVER मांदिर
        val mandirCandidates = model.transliterate("mandir")
        assertTrue("mandir must return candidates", mandirCandidates.isNotEmpty())
        val mandirTop1 = Normalizer.normalize(mandirCandidates[0].commitText, Normalizer.Form.NFC)
        assertEquals("mandir must resolve to मंदिर, NEVER मांदिर", "मंदिर", mandirTop1)

        // chandan MUST resolve to चंदन, NEVER चांदन
        val chandanCandidates = model.transliterate("chandan")
        assertTrue("chandan must return candidates", chandanCandidates.isNotEmpty())
        val chandanTop1 = Normalizer.normalize(chandanCandidates[0].commitText, Normalizer.Form.NFC)
        assertEquals("chandan must resolve to चंदन", "चंदन", chandanTop1)

        // sundar MUST resolve to सुंदर
        val sundarCandidates = model.transliterate("sundar")
        assertTrue("sundar must return candidates", sundarCandidates.isNotEmpty())
        val sundarTop1 = Normalizer.normalize(sundarCandidates[0].commitText, Normalizer.Form.NFC)
        assertEquals("sundar must resolve to सुंदर", "सुंदर", sundarTop1)
    }

    @Test
    fun testHardCaseDevCalibrationMetrics() {
        val devFile = findDatasetFile("AERIS_HARDCASE_DEV_ROMAN_HINDI.tsv")
        assertTrue("DEV file must exist: ${devFile.absolutePath}", devFile.exists())

        val rows = parseTsv(devFile)
        assertTrue("DEV dataset must have >= 300 rows, found ${rows.size}", rows.size >= 300)

        var top1Count = 0
        var top3Count = 0
        var mrrSum = 0.0

        for (row in rows) {
            val ctx = if (row.precedingContext.isNotEmpty()) listOf(row.precedingContext) else emptyList()
            val candidates = model.transliterate(row.latinToken, ctx)

            val expected = Normalizer.normalize(row.expectedUnicode, Normalizer.Form.NFC)
            val top1 = candidates.firstOrNull()?.commitText ?: ""
            val top3 = candidates.take(3).map { it.commitText }

            if (Normalizer.normalize(top1, Normalizer.Form.NFC) == expected) {
                top1Count++
            }
            if (top3.any { Normalizer.normalize(it, Normalizer.Form.NFC) == expected }) {
                top3Count++
            }

            val rankIndex = candidates.indexOfFirst {
                Normalizer.normalize(it.commitText, Normalizer.Form.NFC) == expected
            }
            val rr = if (rankIndex >= 0) 1.0 / (rankIndex + 1) else 0.0
            mrrSum += rr
        }

        val total = rows.size
        val top1Rate = (top1Count.toDouble() / total) * 100.0
        val top3Rate = (top3Count.toDouble() / total) * 100.0
        val mrr = mrrSum / total

        println("================================================================================")
        println("         AERIS HARDCASE DEV CALIBRATION METRICS (TUNING CORPUS)                 ")
        println("================================================================================")
        println("Evaluated: $total rows")
        println("Top-1 Accuracy: ${String.format("%.2f%%", top1Rate)} ($top1Count / $total)")
        println("Top-3 Accuracy: ${String.format("%.2f%%", top3Rate)} ($top3Count / $total)")
        println("Mean Reciprocal Rank (MRR): ${String.format("%.3f", mrr)}")
        println("================================================================================")

        // Assert sanity on DEV tuning corpus (must be responsive to phonological features)
        assertTrue("DEV Top-1 accuracy must be >= 25.0% on hardcases", top1Rate >= 25.0)
        assertTrue("DEV Top-3 accuracy must be >= 35.0% on hardcases", top3Rate >= 35.0)
    }

    private fun parseTsv(file: File): List<DevRow> {
        val list = mutableListOf<DevRow>()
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
                        list.add(DevRow(latin, expected, category, context))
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
