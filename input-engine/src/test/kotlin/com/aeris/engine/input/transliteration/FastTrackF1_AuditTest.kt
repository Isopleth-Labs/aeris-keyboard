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

/**
 * Fast Track F1 Audit Test:
 * Re-runs baseline V2 with frozen V3 ranker across the 35,008 code-switching tokens.
 * Extracts, audits, and classifies all 5,632 false native cases.
 */
class FastTrackF1_AuditTest {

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

    data class FalseNativeDetail(
        val token: String,
        val expected: String,
        val committed: String,
        val isSentenceInitial: Boolean,
        val history: List<String>,
        val csScore: Float,
        val isCommonEnglish: Boolean,
        val isAmbiguousCs: Boolean,
        val inAerx: Boolean,
        val latinRank: Int,
        val top1Score: Int,
        val latinScore: Int,
        val sentenceId: String
    )

    @Test
    fun auditAllFalseNatives() {
        val csFile = File(rootDir, "language-packs/hindi/transliteration/held_out_authority/code_switch_context_sentences.tsv")
        require(csFile.exists()) { "Code switch sentences missing" }
        val csLines = csFile.readLines().filter { it.isNotBlank() && !it.startsWith("id\t") }

        val falseNatives = mutableListOf<FalseNativeDetail>()
        var totalTokens = 0
        var totalExpectedLatin = 0

        for (line in csLines) {
            val parts = line.split("\t")
            if (parts.size < 4) continue
            val sid = parts[0].trim()
            val rWords = parts[2].trim().split(" ")
            val dWords = parts[3].trim().split(" ")
            val history = mutableListOf<String>()

            for (i in 0 until minOf(rWords.size, dWords.size)) {
                val r = rWords[i].trim().lowercase()
                val exp = Normalizer.normalize(dWords[i].trim(), Normalizer.Form.NFC)
                if (r.isEmpty() || exp.isEmpty()) continue

                totalTokens++
                val isExpLatin = exp.any { it in 'a'..'z' || it in 'A'..'Z' }
                if (isExpLatin) totalExpectedLatin++

                val cands = v2LearnedV3.transliterateSmart(r, history)
                val topCand = cands.firstOrNull()
                val top = topCand?.commitText ?: ""
                val topIsDev = top.any { it in '\u0900'..'\u097f' }

                if (isExpLatin && topIsDev) {
                    val latinIdx = cands.indexOfFirst {
                        it.source.contains("RAW_LATIN") || it.commitText.equals(r, ignoreCase = true)
                    }
                    val latinCand = if (latinIdx >= 0) cands[latinIdx] else null
                    val csScore = codeSwitchModel.computeCodeSwitchScore(r, history)
                    val isCommonEng = codeSwitchModel.isCommonEnglishWord(r)
                    val isAmbig = codeSwitchModel.isAmbiguousCrossScript(r)
                    val inAerx = packedLexicon.findCandidates(r).isNotEmpty()

                    falseNatives.add(
                        FalseNativeDetail(
                            token = r,
                            expected = exp,
                            committed = top,
                            isSentenceInitial = (i == 0),
                            history = history.toList(),
                            csScore = csScore,
                            isCommonEnglish = isCommonEng,
                            isAmbiguousCs = isAmbig,
                            inAerx = inAerx,
                            latinRank = if (latinIdx >= 0) latinIdx + 1 else -1,
                            top1Score = topCand?.transliterationScore ?: 0,
                            latinScore = latinCand?.transliterationScore ?: 0,
                            sentenceId = sid
                        )
                    )
                }

                history.add(exp)
            }
        }

        println("================================================================================")
        println("  FAST TRACK F1: FALSE NATIVE AUDIT SUMMARY")
        println("================================================================================")
        println("Total Tokens: $totalTokens")
        println("Expected Latin: $totalExpectedLatin")
        println("Total False Natives: ${falseNatives.size} (${falseNatives.size * 100.0 / totalTokens}%)")

        val initialCount = falseNatives.count { it.isSentenceInitial }
        val contextCount = falseNatives.count { !it.isSentenceInitial }
        println("Sentence-Initial False Natives: $initialCount (${initialCount * 100.0 / 5120}%)")
        println("Contextual False Natives: $contextCount (${contextCount * 100.0 / 29888}%)")

        val tokenCounts = falseNatives.groupBy { it.token }.mapValues { it.value.size }.toList().sortedByDescending { it.second }
        println("\nDistinct False Native Tokens: ${tokenCounts.size}")
        println("Top False Native Tokens:")
        for ((tok, count) in tokenCounts.take(30)) {
            val sample = falseNatives.first { it.token == tok }
            println(String.format("  %-15s : %4d times | init=%b | inAerx=%b | isEng=%b | isAmbig=%b | topDev=%s (sc=%d) | latSc=%d | latRank=%d",
                tok, count, sample.isSentenceInitial, sample.inAerx, sample.isCommonEnglish, sample.isAmbiguousCs, sample.committed, sample.top1Score, sample.latinScore, sample.latinRank))
        }

        // Export full audit to scratch
        val outDir = File(rootDir, "scratch/production_validation")
        outDir.mkdirs()
        val outFile = File(outDir, "f1_false_native_audit.json")
        val sb = StringBuilder()
        sb.append("[\n")
        for ((idx, fn) in falseNatives.withIndex()) {
            val comma = if (idx == falseNatives.size - 1) "" else ","
            sb.append("  {\n")
            sb.append("    \"token\": \"${fn.token}\",\n")
            sb.append("    \"expected\": \"${fn.expected}\",\n")
            sb.append("    \"committed\": \"${fn.committed}\",\n")
            sb.append("    \"is_initial\": ${fn.isSentenceInitial},\n")
            sb.append("    \"cs_score\": ${fn.csScore},\n")
            sb.append("    \"is_common_english\": ${fn.isCommonEnglish},\n")
            sb.append("    \"is_ambiguous_cs\": ${fn.isAmbiguousCs},\n")
            sb.append("    \"in_aerx\": ${fn.inAerx},\n")
            sb.append("    \"latin_rank\": ${fn.latinRank},\n")
            sb.append("    \"top1_score\": ${fn.top1Score},\n")
            sb.append("    \"latin_score\": ${fn.latinScore},\n")
            sb.append("    \"sentence_id\": \"${fn.sentenceId}\"\n")
            sb.append("  }$comma\n")
        }
        sb.append("]\n")
        outFile.writeText(sb.toString(), Charsets.UTF_8)
        println("\nExported complete audit to ${outFile.absolutePath}")
    }
}
