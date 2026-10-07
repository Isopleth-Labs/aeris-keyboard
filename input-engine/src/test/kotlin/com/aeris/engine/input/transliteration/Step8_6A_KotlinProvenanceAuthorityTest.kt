package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.floatOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/**
 * Phase 8 Step 8.6A: Kotlin Candidate-Provenance Authority Closure.
 *
 * Runs all 1,085 frozen name-negative-control items directly through
 * current production Kotlin path:
 * - PackedTransliterationLexicon (AERX)
 * - CandidateLattice
 * - LearnedCandidateRanker V3 (weights frozen)
 * - SMART production policy
 *
 * Exports scratch/production_validation/step8_6a_kotlin_name_provenance_1085.json
 */
class Step8_6A_KotlinProvenanceAuthorityTest {

    companion object {
        lateinit var rootDir: File
        lateinit var packedLexicon: PackedTransliterationLexicon
        lateinit var ngramModel: HindiNgramModel
        lateinit var codeSwitchModel: CodeSwitchModel
        lateinit var properNames: ProperNameLexicon
        lateinit var phonoGen: RomanPhonologicalCandidateGenerator
        lateinit var rankerV3: LearnedCandidateRanker
        lateinit var contextualRankerV3: ContextualHindiRanker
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
            contextualRankerV3 = ContextualHindiRanker(ngramModel, codeSwitchModel, rankerV3)
            v2LearnedV3 = HindiTransliterationModel(
                customLexicon = packedLexicon,
                contextualRanker = contextualRankerV3,
                properNameLexicon = properNames,
                phonologicalGenerator = phonoGen,
                neuralCandidateProvider = { word -> neuralCache[word] ?: emptyList() }
            )
        }
    }

    @Test
    fun testExportStep8_6A_AuthoritativeProvenance() {
        val negFile = File(rootDir, "scratch/production_validation/name_negative_control_authority_v1.json")
        require(negFile.exists()) { "Negative control authority file missing: ${negFile.absolutePath}" }

        val negJson = Json.parseToJsonElement(negFile.readText(Charsets.UTF_8)).jsonObject
        val items = negJson["items"]!!.jsonArray
        assertEquals("Negative control count must be exactly 1085", 1085, items.size)

        val outDir = File(rootDir, "scratch/production_validation")
        outDir.mkdirs()
        val outFile = File(outDir, "step8_6a_kotlin_name_provenance_1085.json")

        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"step\": \"STEP_8_6A_KOTLIN_CANDIDATE_PROVENANCE_AUTHORITY_CLOSURE\",\n")
        sb.append("  \"total_items\": ${items.size},\n")
        sb.append("  \"items\": [\n")

        var pureUnknownNameCount = 0
        var unkPhoneticPresentCount = 0
        var exactLexiconPresentCount = 0
        var properNamePresentCount = 0
        var rawLatinTop1Count = 0
        var rawLatinTop3Count = 0

        val categoryCounts = mutableMapOf<String, Int>()
        val categoryPureUnknown = mutableMapOf<String, Int>()

        for ((idx, itemElem) in items.withIndex()) {
            val obj = itemElem.jsonObject
            val itemId = obj["id"]?.jsonPrimitive?.content ?: String.format("NEG_%04d", idx + 1)
            val rawToken = obj["token"]!!.jsonPrimitive.content.trim().lowercase()
            val category = obj["category"]!!.jsonPrimitive.content
            val mode = "SMART"

            categoryCounts[category] = (categoryCounts[category] ?: 0) + 1

            // Direct authoritative Kotlin execution:
            // 1. Build CandidateLattice
            val lattice = v2LearnedV3.buildCandidateLattice(rawToken, emptyList(), null)
            // 2. Rank via ContextualHindiRanker (SMART mode with RAW_LATIN visibility invariant)
            val ranked = contextualRankerV3.rank(
                lattice = lattice,
                rawLatinInput = rawToken,
                precedingWords = emptyList(),
                language = TransliterationLanguage.HINDI,
                enforceSmartRawLatinVisible = true
            )

            val top1 = ranked.firstOrNull()
            assertNotNull("Ranked candidates must not be empty for '$rawToken'", top1)
            val top1Text = top1!!.commitText
            val top1Script = top1.script

            // Retrieve matching lattice candidate for full signal & metadata inspection
            val latticeCand = lattice.get(top1Text)
            val top1Sources = latticeCand?.sources ?: top1.source.split(",").mapNotNull { s ->
                try { CandidateSource.valueOf(s.trim()) } catch (_: Exception) { null }
            }.toSet()

            val exactLexiconPresent = top1Sources.contains(CandidateSource.EXACT_LEXICON)
            val properNamePresent = top1Sources.contains(CandidateSource.PROPER_NAME)
            val unknownNamePhoneticPresent = top1Sources.contains(CandidateSource.UNKNOWN_NAME_PHONETIC)
            val rawLatinPresent = top1Sources.contains(CandidateSource.RAW_LATIN)

            val isPureUnknownName = unknownNamePhoneticPresent && !exactLexiconPresent && !properNamePresent
            val isCanonicalLexiconEntry = latticeCand?.isCanonicalLexiconEntry ?: false
            val lexiconVariantOrdinal = latticeCand?.lexiconVariantOrdinal ?: -1
            val top1FinalScore = latticeCand?.finalScore ?: top1.transliterationScore.toFloat()
            val candidateCount = ranked.size

            if (isPureUnknownName) {
                pureUnknownNameCount++
                categoryPureUnknown[category] = (categoryPureUnknown[category] ?: 0) + 1
            }
            if (unknownNamePhoneticPresent) unkPhoneticPresentCount++
            if (exactLexiconPresent) exactLexiconPresentCount++
            if (properNamePresent) properNamePresentCount++
            if (rawLatinPresent || top1Text.equals(rawToken, ignoreCase = true)) rawLatinTop1Count++

            val isRawLatinTop3 = ranked.take(3).any {
                it.source.contains(CandidateSource.RAW_LATIN.name) || it.commitText.equals(rawToken, ignoreCase = true)
            }
            if (isRawLatinTop3) rawLatinTop3Count++

            val sourceJsonArray = top1Sources.map { "\"${it.name}\"" }.sorted().joinToString(", ")

            sb.append("    {\n")
            sb.append("      \"id\": \"$itemId\",\n")
            sb.append("      \"raw\": \"$rawToken\",\n")
            sb.append("      \"category\": \"$category\",\n")
            sb.append("      \"mode\": \"$mode\",\n")
            sb.append("      \"top1_text\": \"${top1Text.replace("\"", "\\\"")}\",\n")
            sb.append("      \"top1_script\": \"$top1Script\",\n")
            sb.append("      \"sources\": [$sourceJsonArray],\n")
            sb.append("      \"exact_lexicon_present\": $exactLexiconPresent,\n")
            sb.append("      \"proper_name_present\": $properNamePresent,\n")
            sb.append("      \"unknown_name_phonetic_present\": $unknownNamePhoneticPresent,\n")
            sb.append("      \"raw_latin_present\": $rawLatinPresent,\n")
            sb.append("      \"is_pure_unknown_name\": $isPureUnknownName,\n")
            sb.append("      \"is_canonical_lexicon_entry\": $isCanonicalLexiconEntry,\n")
            sb.append("      \"lexicon_variant_ordinal\": $lexiconVariantOrdinal,\n")
            sb.append("      \"top1_final_score\": $top1FinalScore,\n")
            sb.append("      \"candidate_count\": $candidateCount\n")
            sb.append("    }")
            if (idx < items.size - 1) sb.append(",")
            sb.append("\n")
        }

        sb.append("  ],\n")
        sb.append("  \"summary\": {\n")
        sb.append("    \"total_items\": ${items.size},\n")
        sb.append("    \"pure_unknown_name_count\": $pureUnknownNameCount,\n")
        sb.append("    \"pure_unknown_name_rate\": ${pureUnknownNameCount * 100.0 / items.size},\n")
        sb.append("    \"unknown_name_phonetic_present_count\": $unkPhoneticPresentCount,\n")
        sb.append("    \"unknown_name_phonetic_present_rate\": ${unkPhoneticPresentCount * 100.0 / items.size},\n")
        sb.append("    \"exact_lexicon_present_count\": $exactLexiconPresentCount,\n")
        sb.append("    \"exact_lexicon_present_rate\": ${exactLexiconPresentCount * 100.0 / items.size},\n")
        sb.append("    \"proper_name_present_count\": $properNamePresentCount,\n")
        sb.append("    \"proper_name_present_rate\": ${properNamePresentCount * 100.0 / items.size},\n")
        sb.append("    \"raw_latin_top1_count\": $rawLatinTop1Count,\n")
        sb.append("    \"raw_latin_top1_rate\": ${rawLatinTop1Count * 100.0 / items.size},\n")
        sb.append("    \"raw_latin_top3_count\": $rawLatinTop3Count,\n")
        sb.append("    \"raw_latin_top3_rate\": ${rawLatinTop3Count * 100.0 / items.size}\n")
        sb.append("  }\n")
        sb.append("}\n")

        outFile.writeText(sb.toString(), Charsets.UTF_8)
        println("Authoritative Kotlin 1085-item export complete -> ${outFile.absolutePath}")
        println(String.format("Pure Unknown Name Count: %d / %d (%5.2f%%)",
            pureUnknownNameCount, items.size, pureUnknownNameCount * 100.0 / items.size))
        println(String.format("Unknown Name Phonetic Present Count: %d / %d (%5.2f%%)",
            unkPhoneticPresentCount, items.size, unkPhoneticPresentCount * 100.0 / items.size))
        println(String.format("Exact Lexicon Present Count: %d / %d (%5.2f%%)",
            exactLexiconPresentCount, items.size, exactLexiconPresentCount * 100.0 / items.size))

        println("\nPer-Category Pure Unknown Name Distribution:")
        for ((cat, total) in categoryCounts) {
            val pureCount = categoryPureUnknown[cat] ?: 0
            println(String.format("  %-32s N=%4d | PureUnk=%3d (%5.2f%%)",
                cat, total, pureCount, pureCount * 100.0 / total))
        }
    }
}
