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
import kotlin.system.measureTimeMillis

/**
 * Step 9.1 Bounded Hypothesis Retention Benchmark Test.
 *
 * Evaluates internal candidate pools (POOL6, POOL8, POOL10, POOL12) and
 * bounded retention policies returning strictly <= 6 candidates to CandidateLattice.
 *
 * Canonical Ranking Authority: Kotlin Production Runtime Only (LearnedCandidateRanker V3).
 */
class Step9_1_RetentionBenchmarkTest {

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
        lateinit var negativeControlItems: List<String>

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

            val negFile = File(rootDir, "scratch/production_validation/name_negative_control_authority_v1.json")
            val negJson = Json.parseToJsonElement(negFile.readText(Charsets.UTF_8)).jsonObject
            val negArray = negJson["items"]!!.jsonArray
            val nList = mutableListOf<String>()
            for (elem in negArray) {
                val raw = elem.jsonObject["token"]!!.jsonPrimitive.content.trim().lowercase()
                nList.add(raw)
            }
            negativeControlItems = nList
        }
    }

    /**
     * Generator with an internal pool of size [internalPoolSize] and a bounded retention policy
     * returning strictly <= [maxHypotheses] (CAP6).
     */
    class BoundedRetentionGenerator(
        val internalPoolSize: Int,
        maxHypotheses: Int = 6,
        beamWidth: Int = 14,
        val retentionPolicy: (raw: String, pool: List<PhoneticNameHypothesis>, cap: Int) -> List<PhoneticNameHypothesis>
    ) : UnknownNamePhoneticGenerator(
        maxHypotheses = internalPoolSize,
        beamWidth = beamWidth,
        enableRetroflexFlapR = true,
        enableWordFinalY = true,
        enableRetroflexGeminates = true,
        enableStemSchwaBalance = false
    ) {
        val outputCap = maxHypotheses

        override fun generateHypotheses(
            rawRoman: String,
            precedingWords: List<String>
        ): List<PhoneticNameHypothesis> {
            val rawPool = super.generateHypotheses(rawRoman, precedingWords)
            return retentionPolicy(rawRoman, rawPool, outputCap)
        }

        fun generateRawPool(rawRoman: String): List<PhoneticNameHypothesis> {
            return super.generateHypotheses(rawRoman, emptyList())
        }
    }

    data class PolicyBenchmarkResult(
        val name: String,
        val internalPoolSize: Int,
        val outputCap: Int,
        val poolOracle: Int,
        val postRetentionGenOracle: Int,
        val latticeOracle: Int,
        val top10: Int,
        val top5: Int,
        val top3: Int,
        val top1: Int,
        val mrr: Float,
        val rankHistRank1: Int,
        val rankHistRank2_3: Int,
        val rankHistRank4_5: Int,
        val rankHistRank6_10: Int,
        val rankHistRank11Plus: Int,
        val rankHistMiss: Int,
        val meanCands: Float,
        val p50Cands: Float,
        val p95Cands: Float,
        val p99Cands: Float,
        val maxCands: Int,
        val negPollutionPure: Int,
        val negTop3RawLatinRate: Float,
        val elapsedMs: Long
    )

    // Helper functions for diversity features
    private fun getConsonantSkeleton(s: String): String {
            return s.filter { it !in '\u093e'..'\u094c' && it != '\u094d' && it != '\u0902' }
        }

        fun getDentalRetroflexSkeleton(s: String): String {
            return getConsonantSkeleton(s)
                .replace("ट", "त")
                .replace("ठ", "थ")
                .replace("ड", "द")
                .replace("ढ", "ध")
                .replace("ण", "न")
                .replace("ड़", "र")
        }

        /**
         * Cost-based simple truncation.
         */
        val policyCostTop = { _: String, pool: List<PhoneticNameHypothesis>, cap: Int ->
            pool.sortedBy { it.phoneticCost }.take(cap)
        }

        /**
         * Consonant skeleton diversity filter.
         * Caps representation from any single vowel-variant family to [maxPerSkeleton].
         * Remaining slots are filled by deferred candidates in cost order.
         */
        fun policySkeletonDiversity(maxPerSkeleton: Int): (String, List<PhoneticNameHypothesis>, Int) -> List<PhoneticNameHypothesis> {
            return { _, pool, cap ->
                val sorted = pool.sortedBy { it.phoneticCost }
                if (sorted.size <= cap) {
                    sorted
                } else {
                    val selected = mutableListOf<PhoneticNameHypothesis>()
                    val deferred = mutableListOf<PhoneticNameHypothesis>()
                    val counts = mutableMapOf<String, Int>()

                    for (c in sorted) {
                        val skel = getConsonantSkeleton(c.devanagariText)
                        val cnt = counts.getOrDefault(skel, 0)
                        if (cnt < maxPerSkeleton && selected.size < cap) {
                            selected.add(c)
                            counts[skel] = cnt + 1
                        } else {
                            deferred.add(c)
                        }
                    }

                    for (c in deferred) {
                        if (selected.size >= cap) break
                        selected.add(c)
                    }
                    selected
                }
            }
        }

        /**
         * Dental/Retroflex diversity filter.
         */
        fun policyDentalRetroflexDiversity(maxPerGroup: Int): (String, List<PhoneticNameHypothesis>, Int) -> List<PhoneticNameHypothesis> {
            return { _, pool, cap ->
                val sorted = pool.sortedBy { it.phoneticCost }
                if (sorted.size <= cap) {
                    sorted
                } else {
                    val selected = mutableListOf<PhoneticNameHypothesis>()
                    val deferred = mutableListOf<PhoneticNameHypothesis>()
                    val counts = mutableMapOf<String, Int>()

                    for (c in sorted) {
                        val grp = getDentalRetroflexSkeleton(c.devanagariText)
                        val cnt = counts.getOrDefault(grp, 0)
                        if (cnt < maxPerGroup && selected.size < cap) {
                            selected.add(c)
                            counts[grp] = cnt + 1
                        } else {
                            deferred.add(c)
                        }
                    }

                    for (c in deferred) {
                        if (selected.size >= cap) break
                        selected.add(c)
                    }
                    selected
                }
            }
        }

        val policySuffixDedup = { _: String, pool: List<PhoneticNameHypothesis>, cap: Int ->
            val sorted = pool.sortedBy { it.phoneticCost }
            if (sorted.size <= cap) {
                sorted
            } else {
                val selected = mutableListOf<PhoneticNameHypothesis>()
                val deferred = mutableListOf<PhoneticNameHypothesis>()
                val seenSuffixEquivs = mutableSetOf<String>()

                for (c in sorted) {
                    val equiv = c.devanagariText
                        .replace("बाजार", "बाज़ार")
                        .replace("गांव", "गाँव")
                        .replace("कंडी", "कांडी")
                        .replace("पाण्डेय", "पांडेय")
                        .replace("गिरी", "गिरि")
                    if (seenSuffixEquivs.add(equiv) && selected.size < cap) {
                        selected.add(c)
                    } else {
                        deferred.add(c)
                    }
                }
                for (c in deferred) {
                    if (selected.size >= cap) break
                    selected.add(c)
                }
                selected
            }
        }

        val policySuffixDedupPreserveTop2 = { _: String, pool: List<PhoneticNameHypothesis>, cap: Int ->
            val sorted = pool.sortedBy { it.phoneticCost }
            if (sorted.size <= cap) {
                sorted
            } else {
                val selected = mutableListOf<PhoneticNameHypothesis>()
                val deferred = mutableListOf<PhoneticNameHypothesis>()
                val seenSuffixEquivs = mutableSetOf<String>()

                for (i in 0 until minOf(2, sorted.size)) {
                    val c = sorted[i]
                    selected.add(c)
                    val equiv = c.devanagariText
                        .replace("बाजार", "बाज़ार")
                        .replace("गांव", "गाँव")
                        .replace("कंडी", "कांडी")
                        .replace("पाण्डेय", "पांडेय")
                        .replace("गिरी", "गिरि")
                    seenSuffixEquivs.add(equiv)
                }

                for (i in 2 until sorted.size) {
                    val c = sorted[i]
                    val equiv = c.devanagariText
                        .replace("बाजार", "बाज़ार")
                        .replace("गांव", "गाँव")
                        .replace("कंडी", "कांडी")
                        .replace("पाण्डेय", "पांडेय")
                        .replace("गिरी", "गिरि")
                    if (seenSuffixEquivs.add(equiv) && selected.size < cap) {
                        selected.add(c)
                    } else {
                        deferred.add(c)
                    }
                }
                for (c in deferred) {
                    if (selected.size >= cap) break
                    selected.add(c)
                }
                selected
            }
        }

        fun policySoftPenalty(penalty: Float): (String, List<PhoneticNameHypothesis>, Int) -> List<PhoneticNameHypothesis> {
            return { _, pool, cap ->
                val sorted = pool.sortedBy { it.phoneticCost }
                if (sorted.size <= cap) {
                    sorted
                } else {
                    val adjustedList = mutableListOf<Pair<PhoneticNameHypothesis, Float>>()
                    val skeletonCounts = mutableMapOf<String, Int>()
                    for (c in sorted) {
                        val skel = getConsonantSkeleton(c.devanagariText)
                        val cnt = skeletonCounts.getOrDefault(skel, 0)
                        val effCost = c.phoneticCost + (if (cnt >= 2) penalty * (cnt - 1) else 0.0f)
                        adjustedList.add(c to effCost)
                        skeletonCounts[skel] = cnt + 1
                    }
                    adjustedList.sortedBy { it.second }.take(cap).map { it.first }
                }
            }
        }

    private fun evaluateConfiguration(
        policyName: String,
        generator: BoundedRetentionGenerator
    ): PolicyBenchmarkResult {
        val model = HindiTransliterationModel(
            customLexicon = packedLexicon,
            contextualRanker = contextualRankerV3,
            properNameLexicon = properNames,
            phonologicalGenerator = phonoGen,
            neuralCandidateProvider = { word -> neuralCache[word] ?: emptyList() },
            unknownNameGenerator = generator
        )

        var poolOracleHits = 0
        var postRetentionGenOracleHits = 0
        var latticeOracleHits = 0
        var top10Hits = 0
        var top5Hits = 0
        var top3Hits = 0
        var top1Hits = 0

        var sumReciprocalRank = 0.0
        var histRank1 = 0
        var histRank2_3 = 0
        var histRank4_5 = 0
        var histRank6_10 = 0
        var histRank11Plus = 0
        var histMiss = 0

        val candCounts = mutableListOf<Int>()

        val elapsed = measureTimeMillis {
            for (item in unknownNameItems) {
                // Measure raw pool Oracle
                val rawPool = generator.generateRawPool(item.raw)
                val inPool = rawPool.any { it.devanagariText in item.acceptableVariants }
                if (inPool) poolOracleHits++

                // Measure retained generator Oracle
                val retained = generator.generateHypotheses(item.raw)
                val inRetained = retained.any { it.devanagariText in item.acceptableVariants }
                if (inRetained) postRetentionGenOracleHits++

                // Production lattice build & rank
                val lattice = model.buildCandidateLattice(item.raw, emptyList(), null)
                val ranked = contextualRankerV3.rank(
                    lattice = lattice,
                    rawLatinInput = item.raw,
                    precedingWords = emptyList(),
                    language = TransliterationLanguage.HINDI,
                    enforceSmartRawLatinVisible = false
                )

                val candTexts = ranked.map { it.commitText }
                candCounts.add(candTexts.size)

                val goldPresent = candTexts.any { it in item.acceptableVariants }
                if (goldPresent) {
                    latticeOracleHits++
                    val rank = candTexts.indexOfFirst { it in item.acceptableVariants } + 1
                    sumReciprocalRank += 1.0 / rank

                    if (rank == 1) {
                        top1Hits++
                        histRank1++
                    } else if (rank in 2..3) {
                        histRank2_3++
                    } else if (rank in 4..5) {
                        histRank4_5++
                    } else if (rank in 6..10) {
                        histRank6_10++
                    } else {
                        histRank11Plus++
                    }

                    if (rank in 1..10) top10Hits++
                    if (rank in 1..5) top5Hits++
                    if (rank in 1..3) top3Hits++
                } else {
                    histMiss++
                }
            }
        }

        candCounts.sort()
        val n = candCounts.size
        val meanC = candCounts.average().toFloat()
        val p50 = candCounts[n / 2].toFloat()
        val p95 = candCounts[(n * 0.95).toInt()].toFloat()
        val p99 = candCounts[(n * 0.99).toInt()].toFloat()
        val maxC = candCounts.last()
        val mrr = (sumReciprocalRank / n).toFloat()

        // Evaluate Negative Controls
        var negPure = 0
        var negRawLatinTop3 = 0
        for (raw in negativeControlItems) {
            val lattice = model.buildCandidateLattice(raw, emptyList(), null)
            val ranked = contextualRankerV3.rank(
                lattice = lattice,
                rawLatinInput = raw,
                precedingWords = emptyList(),
                language = TransliterationLanguage.HINDI,
                enforceSmartRawLatinVisible = true
            )

            if (ranked.isNotEmpty()) {
                val top1Text = ranked[0].commitText
                val latCand = lattice.get(top1Text)
                if (latCand != null && latCand.sources.contains(CandidateSource.UNKNOWN_NAME_PHONETIC) && latCand.sources.size == 1) {
                    negPure++
                }
            }
            if (ranked.take(3).any { it.source.contains("RAW_LATIN") || it.commitText.equals(raw, ignoreCase = true) }) {
                negRawLatinTop3++
            }
        }

        return PolicyBenchmarkResult(
            name = policyName,
            internalPoolSize = generator.internalPoolSize,
            outputCap = generator.outputCap,
            poolOracle = poolOracleHits,
            postRetentionGenOracle = postRetentionGenOracleHits,
            latticeOracle = latticeOracleHits,
            top10 = top10Hits,
            top5 = top5Hits,
            top3 = top3Hits,
            top1 = top1Hits,
            mrr = mrr,
            rankHistRank1 = histRank1,
            rankHistRank2_3 = histRank2_3,
            rankHistRank4_5 = histRank4_5,
            rankHistRank6_10 = histRank6_10,
            rankHistRank11Plus = histRank11Plus,
            rankHistMiss = histMiss,
            meanCands = meanC,
            p50Cands = p50,
            p95Cands = p95,
            p99Cands = p99,
            maxCands = maxC,
            negPollutionPure = negPure,
            negTop3RawLatinRate = (negRawLatinTop3 * 100.0f / negativeControlItems.size),
            elapsedMs = elapsed
        )
    }

    @Test
    fun testBenchmarkRetentionPolicies() {
        val policiesToTest = listOf(
            // 1. Current Baseline V2: Pool 6, Cost Top 6
            "A. CURRENT_TOP6_BY_GENERATOR_COST" to BoundedRetentionGenerator(
                internalPoolSize = 6, maxHypotheses = 6, beamWidth = 12,
                retentionPolicy = policyCostTop
            ),
            // 2. Pool 8 - Cost Top 6
            "B. TOP6_FROM_POOL8_BY_GENERATOR_COST" to BoundedRetentionGenerator(
                internalPoolSize = 8, maxHypotheses = 6, beamWidth = 14,
                retentionPolicy = policyCostTop
            ),
            // 3. Pool 8 - Diversity Vowel Skeleton Cap 2
            "C. DIVERSITY_AWARE_TOP6_FROM_POOL8_VOWEL_CAP2" to BoundedRetentionGenerator(
                internalPoolSize = 8, maxHypotheses = 6, beamWidth = 14,
                retentionPolicy = policySkeletonDiversity(2)
            ),
            // 4. Pool 8 - Diversity Vowel Skeleton Cap 3
            "C1. DIVERSITY_AWARE_TOP6_FROM_POOL8_VOWEL_CAP3" to BoundedRetentionGenerator(
                internalPoolSize = 8, maxHypotheses = 6, beamWidth = 14,
                retentionPolicy = policySkeletonDiversity(3)
            ),
            // 5. Pool 10 - Diversity Vowel Skeleton Cap 2
            "D. DIVERSITY_AWARE_TOP6_FROM_POOL10_VOWEL_CAP2" to BoundedRetentionGenerator(
                internalPoolSize = 10, maxHypotheses = 6, beamWidth = 16,
                retentionPolicy = policySkeletonDiversity(2)
            ),
            // 6. Pool 10 - Diversity Vowel Skeleton Cap 3
            "D1. DIVERSITY_AWARE_TOP6_FROM_POOL10_VOWEL_CAP3" to BoundedRetentionGenerator(
                internalPoolSize = 10, maxHypotheses = 6, beamWidth = 16,
                retentionPolicy = policySkeletonDiversity(3)
            ),
            // 7. Pool 12 - Diversity Vowel Skeleton Cap 2
            "E. DIVERSITY_AWARE_TOP6_FROM_POOL12_VOWEL_CAP2" to BoundedRetentionGenerator(
                internalPoolSize = 12, maxHypotheses = 6, beamWidth = 18,
                retentionPolicy = policySkeletonDiversity(2)
            ),
            // 8. Pool 8 - Dental/Retroflex Diversity Cap 2
            "F. DIVERSITY_AWARE_TOP6_FROM_POOL8_RETROFLEX_CAP2" to BoundedRetentionGenerator(
                internalPoolSize = 8, maxHypotheses = 6, beamWidth = 14,
                retentionPolicy = policyDentalRetroflexDiversity(2)
            ),
            // 9. Pool 8 - Suffix Spelling Dedup
            "G. SUFFIX_DEDUP_TOP6_FROM_POOL8" to BoundedRetentionGenerator(
                internalPoolSize = 8, maxHypotheses = 6, beamWidth = 14,
                retentionPolicy = policySuffixDedup
            ),
            // 9b. Pool 8 - Suffix Spelling Dedup with Top-2 Protection
            "G1. SUFFIX_DEDUP_TOP2_PROT_TOP6_FROM_POOL8" to BoundedRetentionGenerator(
                internalPoolSize = 8, maxHypotheses = 6, beamWidth = 14,
                retentionPolicy = policySuffixDedupPreserveTop2
            ),
            // 10. Pool 8 - Soft Penalty 0.05
            "H. SOFT_PENALTY_005_TOP6_FROM_POOL8" to BoundedRetentionGenerator(
                internalPoolSize = 8, maxHypotheses = 6, beamWidth = 14,
                retentionPolicy = policySoftPenalty(0.05f)
            ),
            // 11. Pool 10 - Soft Penalty 0.05
            "I. SOFT_PENALTY_005_TOP6_FROM_POOL10" to BoundedRetentionGenerator(
                internalPoolSize = 10, maxHypotheses = 6, beamWidth = 16,
                retentionPolicy = policySoftPenalty(0.05f)
            )
        )

        val results = mutableListOf<PolicyBenchmarkResult>()

        for ((pName, generator) in policiesToTest) {
            println("Evaluating policy: $pName ...")
            val r = evaluateConfiguration(policyName = pName, generator = generator)
            results.add(r)
            println(String.format("  PoolOracle: %d (%.2f%%) -> LatticeOracle: %d (%.2f%%) | Top10: %d | Top3: %d | Top1: %d | MRR: %.4f | MeanC: %.2f | NegPure: %d | Time: %dms",
                r.poolOracle, r.poolOracle * 100.0 / 4924,
                r.latticeOracle, r.latticeOracle * 100.0 / 4924,
                r.top10, r.top3, r.top1, r.mrr, r.meanCands, r.negPollutionPure, r.elapsedMs))
        }

        // Export benchmark results
        val outDir = File(rootDir, "scratch/production_validation")
        outDir.mkdirs()
        val outFile = File(outDir, "step9_1_retention_benchmark_results.json")

        val sb = StringBuilder()
        sb.append("[\n")
        for ((idx, r) in results.withIndex()) {
            val comma = if (idx == results.size - 1) "" else ","
            sb.append("  {\n")
            sb.append("    \"name\": \"${r.name}\",\n")
            sb.append("    \"internal_pool_size\": ${r.internalPoolSize},\n")
            sb.append("    \"output_cap\": ${r.outputCap},\n")
            sb.append("    \"pool_oracle\": ${r.poolOracle},\n")
            sb.append("    \"pool_oracle_pct\": ${r.poolOracle * 100.0 / 4924},\n")
            sb.append("    \"post_retention_gen_oracle\": ${r.postRetentionGenOracle},\n")
            sb.append("    \"post_retention_gen_oracle_pct\": ${r.postRetentionGenOracle * 100.0 / 4924},\n")
            sb.append("    \"lattice_oracle\": ${r.latticeOracle},\n")
            sb.append("    \"lattice_oracle_pct\": ${r.latticeOracle * 100.0 / 4924},\n")
            sb.append("    \"top10\": ${r.top10},\n")
            sb.append("    \"top10_pct\": ${r.top10 * 100.0 / 4924},\n")
            sb.append("    \"top5\": ${r.top5},\n")
            sb.append("    \"top5_pct\": ${r.top5 * 100.0 / 4924},\n")
            sb.append("    \"top3\": ${r.top3},\n")
            sb.append("    \"top3_pct\": ${r.top3 * 100.0 / 4924},\n")
            sb.append("    \"top1\": ${r.top1},\n")
            sb.append("    \"top1_pct\": ${r.top1 * 100.0 / 4924},\n")
            sb.append("    \"mrr\": ${r.mrr},\n")
            sb.append("    \"rank_histogram\": {\n")
            sb.append("      \"rank_1\": ${r.rankHistRank1},\n")
            sb.append("      \"rank_2_3\": ${r.rankHistRank2_3},\n")
            sb.append("      \"rank_4_5\": ${r.rankHistRank4_5},\n")
            sb.append("      \"rank_6_10\": ${r.rankHistRank6_10},\n")
            sb.append("      \"rank_11_plus\": ${r.rankHistRank11Plus},\n")
            sb.append("      \"miss\": ${r.rankHistMiss}\n")
            sb.append("    },\n")
            sb.append("    \"mean_cands\": ${r.meanCands},\n")
            sb.append("    \"p50_cands\": ${r.p50Cands},\n")
            sb.append("    \"p95_cands\": ${r.p95Cands},\n")
            sb.append("    \"p99_cands\": ${r.p99Cands},\n")
            sb.append("    \"max_cands\": ${r.maxCands},\n")
            sb.append("    \"neg_pollution_pure\": ${r.negPollutionPure},\n")
            sb.append("    \"neg_top3_raw_latin_rate\": ${r.negTop3RawLatinRate},\n")
            sb.append("    \"elapsed_ms\": ${r.elapsedMs}\n")
            sb.append("  }$comma\n")
        }
        sb.append("]\n")

        outFile.writeText(sb.toString(), Charsets.UTF_8)
        println("Exported retention benchmark to ${outFile.absolutePath}")

        // Invariant check: output cap must remain 6, lattice mean candidate count must not increase
        for (r in results) {
            assertEquals("Output cap must be 6", 6, r.outputCap)
            assertTrue("Mean candidate count must not exceed 16.0", r.meanCands <= 16.0f)
            assertTrue("Max candidate count must not exceed 28", r.maxCands <= 28)
            assertEquals("Negative pure pollution must be 0", 0, r.negPollutionPure)
            assertEquals("RAW_LATIN top-3 visibility must be 100%", 100.0f, r.negTop3RawLatinRate, 0.01f)
        }
    }
}
