package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.TransliterationCandidate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.floatOrNull
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.text.Normalizer

class Step8_5_MetricScriptIntentClosureTest {

    companion object {
        lateinit var rootDir: File
        lateinit var packedLexicon: PackedTransliterationLexicon
        lateinit var ngramModel: HindiNgramModel
        lateinit var codeSwitchModel: CodeSwitchModel
        lateinit var properNames: ProperNameLexicon
        lateinit var phonoGen: RomanPhonologicalCandidateGenerator
        lateinit var rankerV3: LearnedCandidateRanker
        lateinit var v2LearnedV3: HindiTransliterationModel
        val neuralCache = mutableMapOf<String, List<NeuralCandidate>>()

        @BeforeClass
        @JvmStatic
        fun setupClass() {
            val userDir = File(System.getProperty("user.dir"))
            rootDir = if (userDir.name == "input-engine") userDir.parentFile else userDir

            val aerxFile = File(rootDir, "language-packs/hindi/generated/hi_translit_lexicon.aerx")
            require(aerxFile.exists()) { "AERX missing: ${aerxFile.absolutePath}" }
            packedLexicon = aerxFile.inputStream().use { PackedTransliterationLexicon.fromInputStream(it) }

            ngramModel = HindiNgramModel.bootstrapConversational()
            codeSwitchModel = CodeSwitchModel.default()
            properNames = ProperNameLexicon.bootstrapHindi()
            phonoGen = RomanPhonologicalCandidateGenerator()

            val neuralCacheFile = File(rootDir, "scratch/held_out_gpu_neural_results_b64.json")
            if (neuralCacheFile.exists()) {
                val jsonElem = Json.parseToJsonElement(neuralCacheFile.readText(Charsets.UTF_8)).jsonObject
                val results = jsonElem["results"]?.jsonArray
                if (results != null) {
                    for (item in results) {
                        val obj = item.jsonObject
                        val word = obj["word"]?.jsonPrimitive?.content?.trim()?.lowercase() ?: continue
                        val top3 = obj["top3"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
                        val scores = obj["scores"]?.jsonArray?.mapNotNull { it.jsonPrimitive.floatOrNull } ?: emptyList()
                        val ncList = top3.mapIndexed { idx, itm ->
                            val sc = if (idx < scores.size) scores[idx] else -3.0f
                            val scaledScore = ((sc + 3.0f) * 30.0f).toInt().coerceIn(0, 255)
                            NeuralCandidate(itm, scaledScore)
                        }
                        neuralCache[word] = ncList
                    }
                }
            }

            rankerV3 = LearnedCandidateRanker(
                weights = LearnedCandidateRanker.V3_WEIGHTS,
                ngramModel = ngramModel,
                codeSwitchModel = codeSwitchModel,
                isHindiLexiconWord = { packedLexicon.findCandidates(it).isNotEmpty() },
                version = 3
            )
            v2LearnedV3 = HindiTransliterationModel(
                customLexicon = packedLexicon,
                contextualRanker = ContextualHindiRanker(ngramModel, codeSwitchModel, rankerV3),
                properNameLexicon = properNames,
                phonologicalGenerator = phonoGen,
                neuralCandidateProvider = { word -> neuralCache[word] ?: emptyList() }
            )
        }
    }

    private fun mapToJson(map: Map<*, *>): String {
        val sb = StringBuilder()
        sb.append("{\n")
        map.entries.forEachIndexed { idx, (k, v) ->
            sb.append("  \"$k\": ")
            when (v) {
                is Number, is Boolean -> sb.append(v)
                is String -> sb.append("\"${v.replace("\"", "\\\"")}\"")
                is Map<*, *> -> sb.append(mapToJson(v).replace("\n", "\n  "))
                is List<*> -> {
                    sb.append("[\n")
                    v.forEachIndexed { i, item ->
                        sb.append("    ")
                        when (item) {
                            is Number, is Boolean -> sb.append(item)
                            is String -> sb.append("\"${item.replace("\"", "\\\"")}\"")
                            is Map<*, *> -> sb.append(mapToJson(item).replace("\n", "\n    "))
                            else -> sb.append("\"$item\"")
                        }
                        if (i < v.size - 1) sb.append(",")
                        sb.append("\n")
                    }
                    sb.append("  ]")
                }
                else -> sb.append("\"$v\"")
            }
            if (idx < map.size - 1) sb.append(",")
            sb.append("\n")
        }
        sb.append("}")
        return sb.toString()
    }

    @Test
    fun testStep8_5_scriptIntentAndNegativeControlAudit() {
        println("================================================================================")
        println("  STEP 8.5: SCRIPT INTENT CLOSURE & RAW_LATIN INVARIANT VERIFICATION")
        println("================================================================================")

        val outReport = mutableMapOf<String, Any>()

        // -------------------------------------------------------------------------
        // PART 5: NEGATIVE CONTROL RAW_LATIN INVARIANT AUDIT (N=1,085)
        // -------------------------------------------------------------------------
        val negFile = File(rootDir, "scratch/production_validation/name_negative_control_authority_v1.json")
        require(negFile.exists()) { "Negative control file missing" }
        val negItems = Json.parseToJsonElement(negFile.readText(Charsets.UTF_8)).jsonObject["items"]!!.jsonArray

        var rawLatinPresent = 0
        var rawLatinTop1 = 0
        var rawLatinTop3 = 0
        var rawLatinTop5 = 0
        var rawLatinTop10 = 0

        val catMap = mutableMapOf<String, MutableMap<String, Int>>()

        for (item in negItems) {
            val obj = item.jsonObject
            val token = obj["token"]!!.jsonPrimitive.content.trim().lowercase()
            val cat = obj["category"]!!.jsonPrimitive.content

            val stats = catMap.getOrPut(cat) { mutableMapOf("total" to 0, "present" to 0, "top1" to 0, "top3" to 0, "top5" to 0, "top10" to 0) }
            stats["total"] = stats["total"]!! + 1

            val cands = v2LearnedV3.transliterateSmart(token, emptyList())
            val latinIndex = cands.indexOfFirst {
                it.source.contains("RAW_LATIN") || it.commitText.equals(token, ignoreCase = true)
            }

            if (latinIndex >= 0) {
                rawLatinPresent++
                stats["present"] = stats["present"]!! + 1
                if (latinIndex == 0) { rawLatinTop1++; stats["top1"] = stats["top1"]!! + 1 }
                if (latinIndex < 3) { rawLatinTop3++; stats["top3"] = stats["top3"]!! + 1 }
                if (latinIndex < 5) { rawLatinTop5++; stats["top5"] = stats["top5"]!! + 1 }
                if (latinIndex < 10) { rawLatinTop10++; stats["top10"] = stats["top10"]!! + 1 }
            }
        }

        val totalNeg = negItems.size.toDouble()
        println(String.format("Part 5 Kotlin Negative Controls N=%d:", negItems.size))
        println(String.format("  RAW_LATIN Present Rate: %5.2f%% (%d/%d)", rawLatinPresent * 100.0 / totalNeg, rawLatinPresent, negItems.size))
        println(String.format("  RAW_LATIN Top 10 Rate : %5.2f%% (%d/%d)", rawLatinTop10 * 100.0 / totalNeg, rawLatinTop10, negItems.size))
        println(String.format("  RAW_LATIN Top 5 Rate  : %5.2f%% (%d/%d)", rawLatinTop5 * 100.0 / totalNeg, rawLatinTop5, negItems.size))
        println(String.format("  RAW_LATIN Top 3 Rate  : %5.2f%% (%d/%d)", rawLatinTop3 * 100.0 / totalNeg, rawLatinTop3, negItems.size))
        println(String.format("  RAW_LATIN Top 1 Rate  : %5.2f%% (%d/%d)", rawLatinTop1 * 100.0 / totalNeg, rawLatinTop1, negItems.size))

        outReport["part5_raw_latin_audit"] = mapOf(
            "total_negative_controls" to negItems.size,
            "raw_latin_present_rate" to rawLatinPresent * 100.0 / totalNeg,
            "raw_latin_top1_rate" to rawLatinTop1 * 100.0 / totalNeg,
            "raw_latin_top3_rate" to rawLatinTop3 * 100.0 / totalNeg,
            "raw_latin_top5_rate" to rawLatinTop5 * 100.0 / totalNeg,
            "raw_latin_top10_rate" to rawLatinTop10 * 100.0 / totalNeg,
            "per_category" to catMap
        )

        // -------------------------------------------------------------------------
        // PART 6 & 7: CODE-SWITCH SCRIPT INTENT CLOSURE (35,008 TOKENS)
        // -------------------------------------------------------------------------
        val csFile = File(rootDir, "language-packs/hindi/transliteration/held_out_authority/code_switch_context_sentences.tsv")
        require(csFile.exists()) { "Code switch sentences file missing" }
        val csLines = csFile.readLines().filter { it.isNotBlank() && !it.startsWith("id\t") }

        class SplitMetrics {
            var total = 0
            var exactTop1 = 0
            var exactTop3 = 0
            var latTp = 0; var latFp = 0; var latFn = 0
            var devTp = 0; var devFp = 0; var devFn = 0
            var falseNative = 0
            var falseLatin = 0
        }

        val initialMetrics = SplitMetrics()
        val contextualMetrics = SplitMetrics()
        val overallMetrics = SplitMetrics()

        val AMBIGUOUS_TOKENS = setOf("to", "me", "do", "so", "in", "on", "at", "by", "my", "he", "we", "is", "am", "us", "it")
        val KNOWN_BORROWINGS = setOf(
            "phone", "school", "bus", "train", "office", "hospital", "station", "party",
            "time", "call", "message", "video", "photo", "film", "movie", "match", "team",
            "ticket", "bank", "road", "doctor", "car", "flight", "market", "hotel", "room"
        )

        class FalseNativeSample(
            val token: String,
            val expected: String,
            val committed: String,
            val category: String,
            val csScore: Float,
            val hasEnglishEvidence: Boolean,
            val latinRank: Int,
            val historyLen: Int
        )

        val falseNativeTaxonomy = mutableMapOf<String, MutableList<FalseNativeSample>>()
        val taxonomyNames = listOf(
            "KNOWN_ENGLISH_BORROWING_TO_DEVA",
            "AMBIGUOUS_LATIN_TO_DEVA",
            "NAME_LIKE_LATIN_TO_DEVA",
            "OUT_OF_VOCAB_ENGLISH_TO_DEVA",
            "SHORT_TOKEN_TO_DEVA",
            "CONTEXT_CONTRADICTS_LATIN",
            "NO_CONTEXT_SCRIPT_AMBIGUITY",
            "OTHER_MEASURED"
        )
        for (name in taxonomyNames) {
            falseNativeTaxonomy[name] = mutableListOf()
        }

        for (line in csLines) {
            val parts = line.split("\t")
            if (parts.size < 4) continue
            val rWords = parts[2].trim().split(" ")
            val dWords = parts[3].trim().split(" ")
            val history = mutableListOf<String>()

            for (i in 0 until minOf(rWords.size, dWords.size)) {
                val r = rWords[i].trim().lowercase()
                val exp = Normalizer.normalize(dWords[i].trim(), Normalizer.Form.NFC)
                if (r.isEmpty() || exp.isEmpty()) continue

                val isInitial = (i == 0)
                val m = if (isInitial) initialMetrics else contextualMetrics

                m.total++; overallMetrics.total++

                val isExpLatin = exp.any { it in 'a'..'z' || it in 'A'..'Z' }
                val isExpDeva = exp.any { it in '\u0900'..'\u097f' }

                val cands = v2LearnedV3.transliterateSmart(r, history)
                val topCand = cands.firstOrNull()
                val top = topCand?.commitText ?: ""
                val topIsLat = top.any { it in 'a'..'z' || it in 'A'..'Z' }
                val topIsDev = top.any { it in '\u0900'..'\u097f' }

                if (top.equals(exp, ignoreCase = isExpLatin)) { m.exactTop1++; overallMetrics.exactTop1++ }
                if (cands.take(3).any { it.commitText.equals(exp, ignoreCase = isExpLatin) }) { m.exactTop3++; overallMetrics.exactTop3++ }

                if (isExpLatin && topIsLat) { m.latTp++; overallMetrics.latTp++ }
                if (!isExpLatin && topIsLat) { m.latFp++; overallMetrics.latFp++ }
                if (isExpLatin && !topIsLat) {
                    m.latFn++; overallMetrics.latFn++
                    if (topIsDev) {
                        m.falseNative++; overallMetrics.falseNative++

                        // Classify false native conversion
                        val latinIdx = cands.indexOfFirst { it.source.contains("RAW_LATIN") || it.commitText.equals(r, ignoreCase = true) }
                        val latinRank = if (latinIdx >= 0) latinIdx + 1 else -1
                        val csScore = codeSwitchModel.computeCodeSwitchScore(r, history)
                        val engEvidence = csScore >= 80.0f || (r in KNOWN_BORROWINGS) || codeSwitchModel.isCommonEnglishWord(r)

                        val category = when {
                            r in KNOWN_BORROWINGS || (packedLexicon.findCandidates(r).isNotEmpty() && r.length > 3) -> "KNOWN_ENGLISH_BORROWING_TO_DEVA"
                            r in AMBIGUOUS_TOKENS || codeSwitchModel.isAmbiguousCrossScript(r) -> "AMBIGUOUS_LATIN_TO_DEVA"
                            properNames.findNames(r).isNotEmpty() || r in setOf("ram", "maya", "raj", "anita", "sona") -> "NAME_LIKE_LATIN_TO_DEVA"
                            isInitial && csScore < 50.0f -> "NO_CONTEXT_SCRIPT_AMBIGUITY"
                            r.length <= 3 -> "SHORT_TOKEN_TO_DEVA"
                            history.isNotEmpty() && history.takeLast(2).any { it.any { c -> c in '\u0900'..'\u097f' } } && csScore < 100.0f -> "CONTEXT_CONTRADICTS_LATIN"
                            packedLexicon.findCandidates(r).isEmpty() -> "OUT_OF_VOCAB_ENGLISH_TO_DEVA"
                            else -> "OTHER_MEASURED"
                        }

                        falseNativeTaxonomy[category]!!.add(
                            FalseNativeSample(
                                token = r,
                                expected = exp,
                                committed = top,
                                category = category,
                                csScore = csScore,
                                hasEnglishEvidence = engEvidence,
                                latinRank = latinRank,
                                historyLen = history.size
                            )
                        )
                    }
                }

                if (isExpDeva && topIsDev) { m.devTp++; overallMetrics.devTp++ }
                if (!isExpDeva && topIsDev) { m.devFp++; overallMetrics.devFp++ }
                if (isExpDeva && !topIsDev) {
                    m.devFn++; overallMetrics.devFn++
                    if (topIsLat) { m.falseLatin++; overallMetrics.falseLatin++ }
                }

                history.add(exp)
            }
        }

        fun summarizeSplit(name: String, m: SplitMetrics): Map<String, Any> {
            val latP = if (m.latTp + m.latFp > 0) m.latTp * 100.0 / (m.latTp + m.latFp) else 0.0
            val latR = if (m.latTp + m.latFn > 0) m.latTp * 100.0 / (m.latTp + m.latFn) else 0.0
            val latF1 = if (latP + latR > 0) 2 * latP * latR / (latP + latR) else 0.0
            val fnRate = m.falseNative * 100.0 / m.total
            val t1Rate = m.exactTop1 * 100.0 / m.total
            val t3Rate = m.exactTop3 * 100.0 / m.total
            println(String.format("  %-25s (N=%5d): ExactT1=%5.2f%%, LatP=%5.2f%%, LatR=%5.2f%%, LatF1=%5.2f%%, FalseNative=%5.2f%%",
                name, m.total, t1Rate, latP, latR, latF1, fnRate))
            return mapOf(
                "total_tokens" to m.total,
                "exact_top1" to t1Rate,
                "exact_top3" to t3Rate,
                "latin_precision" to latP,
                "latin_recall" to latR,
                "latin_f1" to latF1,
                "false_native_rate" to fnRate,
                "false_native_count" to m.falseNative,
                "false_latin_count" to m.falseLatin
            )
        }

        println("\nPart 7 Sentence-Initial vs Contextual Split:")
        val initialSummary = summarizeSplit("SENTENCE_INITIAL", initialMetrics)
        val contextualSummary = summarizeSplit("NON_INITIAL_CONTEXTUAL", contextualMetrics)
        val overallSummary = summarizeSplit("OVERALL_35008", overallMetrics)

        println("\nPart 6 False Native Conversion Taxonomy:")
        val totalFalseNatives = overallMetrics.falseNative.toDouble()
        val taxonomyReport = mutableMapOf<String, Any>()

        for ((catName, samples) in falseNativeTaxonomy) {
            val n = samples.size
            val pctOfFn = if (totalFalseNatives > 0) n * 100.0 / totalFalseNatives else 0.0
            val avgCs = if (n > 0) samples.map { it.csScore }.average() else 0.0
            val engEvidencePct = if (n > 0) samples.count { it.hasEnglishEvidence } * 100.0 / n else 0.0
            val avgLatinRank = if (n > 0) samples.map { it.latinRank.toDouble() }.average() else 0.0

            println(String.format("  %-32s N=%4d (%5.2f%% of FN) | avgCs=%5.1f | engEvid=%5.1f%% | avgLatRank=%4.2f",
                catName, n, pctOfFn, avgCs, engEvidencePct, avgLatinRank))

            taxonomyReport[catName] = mapOf(
                "count" to n,
                "pct_of_false_native" to pctOfFn,
                "avg_cs_score" to avgCs,
                "eng_evidence_rate" to engEvidencePct,
                "avg_latin_rank" to avgLatinRank,
                "sample_tokens" to samples.take(10).map { mapOf("token" to it.token, "expected" to it.expected, "committed" to it.committed) }
            )
        }

        outReport["part7_initial_vs_contextual"] = mapOf(
            "sentence_initial" to initialSummary,
            "non_initial_contextual" to contextualSummary,
            "overall" to overallSummary
        )
        outReport["part6_false_native_taxonomy"] = taxonomyReport

        val outFile = File(rootDir, "scratch/production_validation/step8_5_evaluation_results.json")
        outFile.writeText(mapToJson(outReport), Charsets.UTF_8)
        println("\nWrote Step 8.5 authoritative Kotlin results to ${outFile.name}")
    }
}
