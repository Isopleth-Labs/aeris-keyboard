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
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.text.Normalizer

/**
 * Step 9.1 Part 4: CAP8 Extra-Hit Audit Test.
 *
 * Compares production CAP6 V2 against CAP8 on all 4,924 unknown names,
 * isolates the ~291 extra gold hits exposed by CAP8, extracts their costs,
 * rankings, displaced candidates, and classifies their exclusion causes.
 */
class Step9_1_Cap8ExtraHitAuditTest {

    companion object {
        lateinit var rootDir: File
        lateinit var packedLexicon: PackedTransliterationLexicon
        lateinit var ngramModel: HindiNgramModel
        lateinit var codeSwitchModel: CodeSwitchModel
        lateinit var properNames: ProperNameLexicon
        lateinit var phonoGen: RomanPhonologicalCandidateGenerator
        lateinit var rankerV3: LearnedCandidateRanker
        lateinit var contextualRankerV3: ContextualHindiRanker
        val neuralCache = mutableMapOf<String, List<NeuralCandidate>>()

        lateinit var unknownNameItems: List<UnknownItem>

        data class UnknownItem(
            val id: String,
            val raw: String,
            val canonical: String,
            val acceptableVariants: Set<String>,
            val category: String
        )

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

            val unkFile = File(rootDir, "scratch/production_validation/step6_canonical_4924_unknown_names.json")
            val unkArray = Json.parseToJsonElement(unkFile.readText(Charsets.UTF_8)).jsonArray
            val uList = mutableListOf<UnknownItem>()
            for ((idx, elem) in unkArray.withIndex()) {
                val obj = elem.jsonObject
                val stableId = String.format("UNK_%04d", idx + 1)
                val rawRoman = obj["roman"]!!.jsonPrimitive.content.trim().lowercase()
                val canonical = Normalizer.normalize(obj["canonical"]!!.jsonPrimitive.content.trim(), Normalizer.Form.NFC)
                val acceptableVariants = obj["acceptable_variants"]?.jsonArray?.map {
                    Normalizer.normalize(it.jsonPrimitive.content.trim(), Normalizer.Form.NFC)
                }?.toSet() ?: setOf(canonical)
                val category = obj["category"]?.jsonPrimitive?.content ?: "UNKNOWN"
                uList.add(UnknownItem(stableId, rawRoman, canonical, acceptableVariants, category))
            }
            unknownNameItems = uList
        }
    }

    data class ExtraHitRecord(
        val id: String,
        val raw: String,
        val canonical: String,
        val acceptableVariants: List<String>,
        val category: String,
        val cap8GoldRank: Int,
        val cap8GoldText: String,
        val phoneticCost: Float,
        val cap6Candidates: List<CandidateInfo>,
        val displacedByCandidate: String,
        val displacedByCost: Float,
        val classification: String
    )

    data class CandidateInfo(
        val text: String,
        val cost: Float
    )

    @Test
    fun testAuditCap8ExtraHits() {
        val genCap6 = UnknownNamePhoneticGenerator(
            maxHypotheses = 6, beamWidth = 12,
            enableRetroflexFlapR = true, enableWordFinalY = true,
            enableRetroflexGeminates = true, enableStemSchwaBalance = false
        )
        val genCap8 = UnknownNamePhoneticGenerator(
            maxHypotheses = 8, beamWidth = 14,
            enableRetroflexFlapR = true, enableWordFinalY = true,
            enableRetroflexGeminates = true, enableStemSchwaBalance = false
        )

        val modelCap6 = HindiTransliterationModel(
            customLexicon = packedLexicon,
            contextualRanker = contextualRankerV3,
            properNameLexicon = properNames,
            phonologicalGenerator = phonoGen,
            neuralCandidateProvider = { word -> neuralCache[word] ?: emptyList() },
            unknownNameGenerator = genCap6
        )

        val modelCap8 = HindiTransliterationModel(
            customLexicon = packedLexicon,
            contextualRanker = contextualRankerV3,
            properNameLexicon = properNames,
            phonologicalGenerator = phonoGen,
            neuralCandidateProvider = { word -> neuralCache[word] ?: emptyList() },
            unknownNameGenerator = genCap8
        )

        var oracleCap6 = 0
        var oracleCap8 = 0
        val extraHitRecords = mutableListOf<ExtraHitRecord>()
        val classCounts = mutableMapOf<String, Int>()

        for (item in unknownNameItems) {
            val latticeCap6 = modelCap6.buildCandidateLattice(item.raw, emptyList(), null)
            val rankedCap6 = contextualRankerV3.rank(
                lattice = latticeCap6,
                rawLatinInput = item.raw,
                precedingWords = emptyList(),
                language = TransliterationLanguage.HINDI,
                enforceSmartRawLatinVisible = false
            )
            val textsCap6 = rankedCap6.map { it.commitText }
            val hitCap6 = textsCap6.any { it in item.acceptableVariants }
            if (hitCap6) oracleCap6++

            val latticeCap8 = modelCap8.buildCandidateLattice(item.raw, emptyList(), null)
            val rankedCap8 = contextualRankerV3.rank(
                lattice = latticeCap8,
                rawLatinInput = item.raw,
                precedingWords = emptyList(),
                language = TransliterationLanguage.HINDI,
                enforceSmartRawLatinVisible = false
            )
            val textsCap8 = rankedCap8.map { it.commitText }
            val hitCap8 = textsCap8.any { it in item.acceptableVariants }
            if (hitCap8) oracleCap8++

            // Check if item is in CAP8 but not CAP6
            if (hitCap8 && !hitCap6) {
                // Inspect generator hypotheses directly
                val hypos8 = genCap8.generateHypotheses(item.raw)
                val goldHypo8 = hypos8.firstOrNull { it.devanagariText in item.acceptableVariants }
                val goldRankInGen = if (goldHypo8 != null) hypos8.indexOf(goldHypo8) + 1 else -1

                val hypos6 = genCap6.generateHypotheses(item.raw)
                val cap6Info = hypos6.map { CandidateInfo(it.devanagariText, it.phoneticCost) }

                val displacedBy = if (cap6Info.isNotEmpty()) cap6Info.last().text else ""
                val displacedCost = if (cap6Info.isNotEmpty()) cap6Info.last().cost else 0.0f
                val goldCost = goldHypo8?.phoneticCost ?: 0.0f

                val classification = classifyCrowding(
                    raw = item.raw,
                    goldText = goldHypo8?.devanagariText ?: item.canonical,
                    goldCost = goldCost,
                    goldRank = goldRankInGen,
                    cap6Texts = cap6Info.map { it.text }
                )
                classCounts[classification] = (classCounts[classification] ?: 0) + 1

                extraHitRecords.add(
                    ExtraHitRecord(
                        id = item.id,
                        raw = item.raw,
                        canonical = item.canonical,
                        acceptableVariants = item.acceptableVariants.toList(),
                        category = item.category,
                        cap8GoldRank = goldRankInGen,
                        cap8GoldText = goldHypo8?.devanagariText ?: item.canonical,
                        phoneticCost = goldCost,
                        cap6Candidates = cap6Info,
                        displacedByCandidate = displacedBy,
                        displacedByCost = displacedCost,
                        classification = classification
                    )
                )
            }
        }

        println("CAP6 Oracle Hits: $oracleCap6 / 4924 (${String.format("%.2f", oracleCap6 * 100.0 / 4924)}%)")
        println("CAP8 Oracle Hits: $oracleCap8 / 4924 (${String.format("%.2f", oracleCap8 * 100.0 / 4924)}%)")
        println("Extra CAP8 Hits: ${extraHitRecords.size}")

        println("\nCAP8 Extra-Hit Classification Breakdown:")
        for ((cls, count) in classCounts.entries.sortedByDescending { it.value }) {
            println(String.format("  %-30s : %3d (%5.2f%%)", cls, count, count * 100.0 / extraHitRecords.size))
        }

        // Export to scratch
        val outDir = File(rootDir, "scratch/production_validation")
        outDir.mkdirs()
        val outFile = File(outDir, "step9_1_cap8_extra_hits.json")

        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"step\": \"STEP_9_1_CAP8_EXTRA_HIT_AUDIT\",\n")
        sb.append("  \"cap6_oracle\": $oracleCap6,\n")
        sb.append("  \"cap8_oracle\": $oracleCap8,\n")
        sb.append("  \"extra_hits_count\": ${extraHitRecords.size},\n")
        sb.append("  \"classification_summary\": {\n")
        var cIdx = 0
        for ((cls, count) in classCounts.entries.sortedByDescending { it.value }) {
            val comma = if (cIdx++ == classCounts.size - 1) "" else ","
            sb.append("    \"$cls\": $count$comma\n")
        }
        sb.append("  },\n")
        sb.append("  \"items\": [\n")
        for ((idx, rec) in extraHitRecords.withIndex()) {
            val comma = if (idx == extraHitRecords.size - 1) "" else ","
            val varsJson = rec.acceptableVariants.joinToString(", ") { "\"$it\"" }
            val candsJson = rec.cap6Candidates.joinToString(", ") { "{\"text\": \"${it.text}\", \"cost\": ${it.cost}}" }
            sb.append("    {\n")
            sb.append("      \"id\": \"${rec.id}\",\n")
            sb.append("      \"raw\": \"${rec.raw}\",\n")
            sb.append("      \"canonical\": \"${rec.canonical}\",\n")
            sb.append("      \"acceptable_variants\": [$varsJson],\n")
            sb.append("      \"category\": \"${rec.category}\",\n")
            sb.append("      \"cap8_gold_rank\": ${rec.cap8GoldRank},\n")
            sb.append("      \"cap8_gold_text\": \"${rec.cap8GoldText}\",\n")
            sb.append("      \"phonetic_cost\": ${rec.phoneticCost},\n")
            sb.append("      \"cap6_candidates\": [$candsJson],\n")
            sb.append("      \"displaced_by_candidate\": \"${rec.displacedByCandidate}\",\n")
            sb.append("      \"displaced_by_cost\": ${rec.displacedByCost},\n")
            sb.append("      \"classification\": \"${rec.classification}\"\n")
            sb.append("    }$comma\n")
        }
        sb.append("  ]\n")
        sb.append("}\n")

        outFile.writeText(sb.toString(), Charsets.UTF_8)
        println("Exported CAP8 extra hit audit to ${outFile.absolutePath}")

        assertEquals("Gross extra hit count must be exactly 294", 294, extraHitRecords.size)
        assertEquals("Net oracle delta must be exactly 291", 291, oracleCap8 - oracleCap6)
    }

    private fun classifyCrowding(
        raw: String,
        goldText: String,
        goldCost: Float,
        goldRank: Int,
        cap6Texts: List<String>
    ): String {
        val vowelVariants = cap6Texts.count { c ->
            stripMatras(c) == stripMatras(goldText)
        }
        if (vowelVariants >= 2) {
            return "VOWEL_VARIANT_CROWDING"
        }

        val retroflexVariants = cap6Texts.count { c ->
            normalizeDentalRetroflex(c) == normalizeDentalRetroflex(goldText)
        }
        if (retroflexVariants >= 2) {
            return "RETROFLEX_VARIANT_CROWDING"
        }

        val schwaVariants = cap6Texts.count { c ->
            c.replace("्", "") == goldText.replace("्", "")
        }
        if (schwaVariants >= 2) {
            return "SCHWA_VARIANT_CROWDING"
        }

        val stemMatches = cap6Texts.count { c ->
            c.length >= 3 && goldText.length >= 3 && c.substring(0, 3) == goldText.substring(0, 3)
        }
        if (stemMatches >= 4) {
            return "DUPLICATE_FAMILY_CROWDING"
        }

        if (goldRank == 7) return "COST_RANKED_7"
        if (goldRank == 8) return "COST_RANKED_8"

        return "OTHER_MEASURED"
    }

    private fun stripMatras(s: String): String {
        return s.filter { it !in '\u093e'..'\u094c' && it != '\u094d' }
    }

    private fun normalizeDentalRetroflex(s: String): String {
        return s.replace("ट", "त")
            .replace("ठ", "थ")
            .replace("ड", "द")
            .replace("ढ", "ध")
            .replace("ण", "न")
            .replace("ड़", "र")
    }
}
