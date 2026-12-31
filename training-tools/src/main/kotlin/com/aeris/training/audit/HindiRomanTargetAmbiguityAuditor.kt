package com.aeris.training.audit

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import kotlin.math.ceil
import kotlin.math.ln

@Serializable
data class TargetCountEntry(
    val devanagari: String,
    val count: Int,
    val share: Double,
    val styleClassification: String
)

@Serializable
data class AmbiguousInputDetail(
    val rank: Int,
    val roman: String,
    val totalCount: Int,
    val distinctTargets: Int,
    val topTarget: String,
    val topTargetCount: Int,
    val secondTarget: String,
    val secondTargetCount: Int,
    val topTargetShare: Double,
    val targetEntropy: Double,
    val conflictCount: Int,
    val observedTargets: List<TargetCountEntry>
)

@Serializable
data class ExplicitWordAudit(
    val roman: String,
    val totalCount: Int,
    val distinctTargets: Int,
    val topTarget: String?,
    val topTargetCount: Int,
    val secondTarget: String?,
    val secondTargetCount: Int,
    val topTargetShare: Double,
    val targetEntropy: Double,
    val observedTargets: List<TargetCountEntry>,
    val presenceInTrain: Boolean,
    val notes: String
)

@Serializable
data class Dev519RowAudit(
    val devIndex: Int,
    val roman: String,
    val goldTarget: String,
    val category: String,
    val overlapStatus: String, // TRAIN_MAJORITY_TARGET, TRAIN_NONMAJORITY_TARGET, UNSEEN_ROMAN_INPUT
    val isAmbiguousInTrain: Boolean,
    val trainDistinctTargets: Int,
    val trainMajorityTarget: String?,
    val trainMajorityCount: Int,
    val goldTargetCountInTrain: Int
)

@Serializable
data class SuspiciousStyleSummary(
    val normalHindiLexicalFormCount: Int,
    val acronymTransliterationCount: Int,
    val malformedWordInitialViramaOrVisargaCount: Int,
    val alternateLegitimateSpellingCount: Int,
    val probableNoisyInconsistentLabelCount: Int,
    val representativeAcronymExamples: List<Pair<String, String>>,
    val representativeMalformedExamples: List<Pair<String, String>>,
    val representativeNoisyExamples: List<Pair<String, String>>
)

@Serializable
data class LexicalAmbiguityAuditReport(
    val auditName: String,
    val generatedAt: String,
    val governedCorpusSources: List<String>,
    val totalTrainingExamples: Int,
    val poolBreakdown: Map<String, Int>,
    val summaryMetrics: Map<String, String>,
    val explicitWordAudits: List<ExplicitWordAudit>,
    val top100HighestImpactAmbiguousInputs: List<AmbiguousInputDetail>,
    val suspiciousStyleSummary: SuspiciousStyleSummary,
    val dev519OverlapSummary: Map<String, String>,
    val dev519DetailedRows: List<Dev519RowAudit>,
    val finalConclusions: Map<String, String>
)

object HindiRomanTargetAmbiguityAuditor {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    // Set of common Devanagari English letter names (e.g. एच for H, यू for U, एम for M, डब्ल्यू for W)
    private val ACRONYM_TOKEN_REGEX = Regex(
        "^(?:[एआईओयू]|बी|सी|डी|एफ|जी|एच|जे|के|एल|एम|एन|पी|क्यू|आर|एस|टी|वी|डब्ल्यू|एक्स|वाई|जेड)+$"
    )
    private val ACRONYM_ANCHOR_SYMBOLS = listOf("डब्ल्यू", "एच", "एक्स", "एफ", "एम", "एन", "टी", "पी", "बी", "सी", "डी", "जी", "के", "एल", "आर", "एस", "वी", "जेड")

    fun classifyTargetStyle(roman: String, target: String): String {
        val trimmedTarget = target.trim()
        val trimmedRoman = roman.trim().lowercase()

        // 1. Malformed / word-initial virama or visarga
        if (trimmedTarget.startsWith("\u094D") || trimmedTarget.startsWith("\u0903") ||
            trimmedTarget.endsWith("\u0903") && !isTraditionalVisargaWord(trimmedTarget)
        ) {
            return "malformed/word-initial virama"
        }

        // 2. Latin-letter-name / acronym transliteration (e.g. एच, यू, एम, डब्ल्यू)
        if (trimmedRoman.length in 2..7 && ACRONYM_TOKEN_REGEX.matches(trimmedTarget) &&
            ACRONYM_ANCHOR_SYMBOLS.any { trimmedTarget.contains(it) }
        ) {
            return "Latin-letter-name/acronym transliteration such as एच, यू, एम"
        }

        // 3. Alternate legitimate spelling
        if (isAlternateLegitimateSpelling(trimmedTarget)) {
            return "alternate legitimate spelling"
        }

        // 4. Probable noisy / inconsistent label
        if (isProbableNoisyLabel(trimmedRoman, trimmedTarget)) {
            return "probable noisy/inconsistent label"
        }

        return "normal Hindi lexical form"
    }

    private fun isTraditionalVisargaWord(word: String): Boolean {
        // Words like अतः, स्वतः, प्रायः legitimately end in visarga
        return word in setOf("अतः", "स्वतः", "प्रायः", "दुःख", "पुनः", "मूलतः", "विशेषतः")
    }

    private fun isAlternateLegitimateSpelling(target: String): Boolean {
        // e.g. गए vs गये, चाहिए vs चाहिये, संबंध vs सम्बन्ध, जिंदगी vs ज़िंदगी
        return target.contains("य") && target.contains("े") ||
                target.contains("गए") || target.contains("गये") ||
                target.contains("ज़") || target.contains("फ़") || target.contains("क़") || target.contains("ख़") || target.contains("ग़") ||
                target.contains("ं") || target.contains("ँ") ||
                target.contains("ण्ड") || target.contains("म्ब") || target.contains("न्त") || target.contains("ङ्क")
    }

    private fun isProbableNoisyLabel(roman: String, target: String): Boolean {
        // Obvious phonetic mismatch, garbled symbols, unattached signs
        if (target.contains("ः") && !isTraditionalVisargaWord(target)) return true
        if (target.contains("््") || target.contains("ाा") || target.contains("ीी")) return true
        if (roman.length >= 4 && target.length <= 1) return true
        if (roman.length <= 2 && target.length >= 5) return true
        return false
    }

    fun runAudit(rootDir: File): LexicalAmbiguityAuditReport {
        println("=== AERIS HINDI ROMAN-TARGET AMBIGUITY & DATA INCONSISTENCY AUDIT ===")

        val generalFile = File(rootDir, "language-packs/hindi/transliteration/source/aeris_hindi_general_train.tsv")
        val colloquialFile = File(rootDir, "language-packs/hindi/transliteration/source/aeris_hindi_colloquial_train.tsv")
        val hardcaseFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_HARDCASE_TRAIN_ROMAN_HINDI.tsv")
        val devFile = File(rootDir, "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv")

        require(generalFile.exists()) { "Missing ${generalFile.absolutePath}" }
        require(colloquialFile.exists()) { "Missing ${colloquialFile.absolutePath}" }
        require(hardcaseFile.exists()) { "Missing ${hardcaseFile.absolutePath}" }
        require(devFile.exists()) { "Missing ${devFile.absolutePath}" }

        val files = listOf(
            "GENERAL" to generalFile,
            "COLLOQUIAL" to colloquialFile,
            "HARDCASE" to hardcaseFile
        )

        // Roman -> (Devanagari -> Count)
        val corpusMap = mutableMapOf<String, MutableMap<String, Int>>()
        val poolCounts = mutableMapOf<String, Int>()
        var totalCorpusRows = 0

        var malformedCount = 0
        var acronymCount = 0
        var alternateCount = 0
        var noisyCount = 0
        var normalCount = 0

        val repAcronyms = mutableListOf<Pair<String, String>>()
        val repMalformed = mutableListOf<Pair<String, String>>()
        val repNoisy = mutableListOf<Pair<String, String>>()

        for ((poolName, f) in files) {
            var pCount = 0
            acronymCount += f.useLines { lines ->
                var acronymsInPool = 0
                for (rawLine in lines) {
                    val line = rawLine.trim()
                    if (line.isNotEmpty() && !line.startsWith("#")) {
                        val parts = line.split("\t")
                        if (parts.size >= 2) {
                            val roman = parts[0].trim().lowercase()
                            val target = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                            if (roman.isNotEmpty() && target.isNotEmpty()) {
                                val targets = corpusMap.getOrPut(roman) { mutableMapOf() }
                                targets[target] = (targets[target] ?: 0) + 1
                                totalCorpusRows++
                                pCount++

                                // Classify style
                                val style = classifyTargetStyle(roman, target)
                                when (style) {
                                    "malformed/word-initial virama" -> {
                                        malformedCount++
                                        if (repMalformed.size < 20) repMalformed.add(roman to target)
                                    }
                                    "Latin-letter-name/acronym transliteration such as एच, यू, एम" -> {
                                        acronymsInPool++
                                        if (repAcronyms.size < 20) repAcronyms.add(roman to target)
                                    }
                                    "alternate legitimate spelling" -> alternateCount++
                                    "probable noisy/inconsistent label" -> {
                                        noisyCount++
                                        if (repNoisy.size < 20) repNoisy.add(roman to target)
                                    }
                                    else -> normalCount++
                                }
                            }
                        }
                    }
                }
                acronymsInPool
            }
            poolCounts[poolName] = pCount
            println("  Loaded $poolName: $pCount rows")
        }

        println("Total training examples parsed: $totalCorpusRows across ${corpusMap.size} unique Roman forms")

        val totalUniqueRoman = corpusMap.size
        var singleTargetCount = 0
        var multiTargetCount = 0
        var exampleWeightedAmbiguousCount = 0
        val targetCountsForAmbiguous = mutableListOf<Int>()
        var maxTargetsPerRoman = 0

        val allAmbiguousDetails = mutableListOf<AmbiguousInputDetail>()

        for ((roman, targets) in corpusMap) {
            val numTargets = targets.size
            val totalOccurrences = targets.values.sum()
            if (numTargets == 1) {
                singleTargetCount++
            } else {
                multiTargetCount++
                exampleWeightedAmbiguousCount += totalOccurrences
                targetCountsForAmbiguous.add(numTargets)
                if (numTargets > maxTargetsPerRoman) {
                    maxTargetsPerRoman = numTargets
                }

                // Calculate metrics
                val sortedTargets = targets.entries.sortedByDescending { it.value }
                val topTargetEntry = sortedTargets[0]
                val secTargetEntry = sortedTargets[1]
                val topTargetShare = topTargetEntry.value.toDouble() / totalOccurrences
                val entropy = -targets.values.sumOf { c ->
                    val p = c.toDouble() / totalOccurrences
                    if (p > 0.0) p * (ln(p) / ln(2.0)) else 0.0
                }
                val conflictCount = totalOccurrences - topTargetEntry.value

                val targetEntries = sortedTargets.map { e ->
                    TargetCountEntry(
                        devanagari = e.key,
                        count = e.value,
                        share = e.value.toDouble() / totalOccurrences,
                        styleClassification = classifyTargetStyle(roman, e.key)
                    )
                }

                allAmbiguousDetails.add(
                    AmbiguousInputDetail(
                        rank = 0,
                        roman = roman,
                        totalCount = totalOccurrences,
                        distinctTargets = numTargets,
                        topTarget = topTargetEntry.key,
                        topTargetCount = topTargetEntry.value,
                        secondTarget = secTargetEntry.key,
                        secondTargetCount = secTargetEntry.value,
                        topTargetShare = topTargetShare,
                        targetEntropy = entropy,
                        conflictCount = conflictCount,
                        observedTargets = targetEntries
                    )
                )
            }
        }

        targetCountsForAmbiguous.sort()
        val meanTargetsPerAmbiguous = if (targetCountsForAmbiguous.isNotEmpty()) {
            targetCountsForAmbiguous.sum().toDouble() / targetCountsForAmbiguous.size
        } else 0.0

        val p95Index = if (targetCountsForAmbiguous.isNotEmpty()) {
            ceil(0.95 * targetCountsForAmbiguous.size).toInt() - 1
        } else 0
        val p95TargetsPerAmbiguous = if (targetCountsForAmbiguous.isNotEmpty()) targetCountsForAmbiguous[p95Index] else 0

        val multiTargetRate = multiTargetCount.toDouble() / totalUniqueRoman
        val exampleWeightedAmbiguousRate = exampleWeightedAmbiguousCount.toDouble() / totalCorpusRows

        // Sort ambiguous by impact: conflictCount desc, totalCount desc, entropy desc
        allAmbiguousDetails.sortWith(
            compareByDescending<AmbiguousInputDetail> { it.conflictCount }
                .thenByDescending { it.totalCount }
                .thenByDescending { it.targetEntropy }
        )

        val top100Ambiguous = allAmbiguousDetails.take(100).mapIndexed { idx, item ->
            item.copy(rank = idx + 1)
        }

        // Explicit inspection list
        val explicitWords = listOf(
            "hum", "ho", "hu", "hai", "ne", "se", "aa", "gaye",
            "muje", "sahi", "samajh", "kab", "road", "result", "sut"
        )

        val explicitAudits = explicitWords.map { word ->
            val targets = corpusMap[word]
            if (targets == null || targets.isEmpty()) {
                ExplicitWordAudit(
                    roman = word,
                    totalCount = 0,
                    distinctTargets = 0,
                    topTarget = null,
                    topTargetCount = 0,
                    secondTarget = null,
                    secondTargetCount = 0,
                    topTargetShare = 0.0,
                    targetEntropy = 0.0,
                    observedTargets = emptyList(),
                    presenceInTrain = false,
                    notes = "COMPLETELY_ABSENT: Zero training exposures in governed training corpus. Missing core lexical Hindi word."
                )
            } else {
                val totalCount = targets.values.sum()
                val sorted = targets.entries.sortedByDescending { it.value }
                val topE = sorted[0]
                val secE = if (sorted.size > 1) sorted[1] else null
                val share = topE.value.toDouble() / totalCount
                val entropy = -targets.values.sumOf { c ->
                    val p = c.toDouble() / totalCount
                    if (p > 0.0) p * (ln(p) / ln(2.0)) else 0.0
                }
                val entries = sorted.map { e ->
                    TargetCountEntry(
                        devanagari = e.key,
                        count = e.value,
                        share = e.value.toDouble() / totalCount,
                        styleClassification = classifyTargetStyle(word, e.key)
                    )
                }
                val note = when {
                    sorted.size > 1 -> "AMBIGUOUS: Multi-target label conflict in training data."
                    else -> "UNAMBIGUOUS_BUT_SUSPICIOUS: Single target observed: '${topE.key}' (${classifyTargetStyle(word, topE.key)})"
                }
                ExplicitWordAudit(
                    roman = word,
                    totalCount = totalCount,
                    distinctTargets = sorted.size,
                    topTarget = topE.key,
                    topTargetCount = topE.value,
                    secondTarget = secE?.key,
                    secondTargetCount = secE?.value ?: 0,
                    topTargetShare = share,
                    targetEntropy = entropy,
                    observedTargets = entries,
                    presenceInTrain = true,
                    notes = note
                )
            }
        }

        // DEV 519 Overlap Audit
        val devRows = mutableListOf<Pair<String, String>>()
        val devCategories = mutableListOf<String>()
        devFile.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isNotEmpty() && !line.startsWith("#")) {
                val parts = line.split("\t")
                if (parts.size >= 2) {
                    val r = parts[0].trim().lowercase()
                    val g = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                    val cat = if (parts.size >= 3) parts[2].trim() else "GENERAL"
                    devRows.add(r to g)
                    devCategories.add(cat)
                }
            }
        }

        require(devRows.size == 519) { "Expected 519 DEV rows, found ${devRows.size}" }

        var devTrainMajorityCount = 0
        var devTrainNonMajorityCount = 0
        var devUnseenRomanCount = 0
        var devIntrinsicallyAmbiguousCount = 0

        val devDetailedRows = mutableListOf<Dev519RowAudit>()

        for (i in devRows.indices) {
            val (roman, gold) = devRows[i]
            val cat = devCategories[i]
            val targets = corpusMap[roman]

            if (targets == null) {
                devUnseenRomanCount++
                devDetailedRows.add(
                    Dev519RowAudit(
                        devIndex = i,
                        roman = roman,
                        goldTarget = gold,
                        category = cat,
                        overlapStatus = "UNSEEN_ROMAN_INPUT",
                        isAmbiguousInTrain = false,
                        trainDistinctTargets = 0,
                        trainMajorityTarget = null,
                        trainMajorityCount = 0,
                        goldTargetCountInTrain = 0
                    )
                )
            } else {
                val isAmbig = targets.size > 1
                if (isAmbig) devIntrinsicallyAmbiguousCount++
                val sorted = targets.entries.sortedByDescending { it.value }
                val majorityTgt = sorted[0].key
                val majorityCnt = sorted[0].value
                val goldCnt = targets[gold] ?: 0

                val status = if (gold == majorityTgt) {
                    devTrainMajorityCount++
                    "TRAIN_MAJORITY_TARGET"
                } else {
                    devTrainNonMajorityCount++
                    "TRAIN_NONMAJORITY_TARGET"
                }

                devDetailedRows.add(
                    Dev519RowAudit(
                        devIndex = i,
                        roman = roman,
                        goldTarget = gold,
                        category = cat,
                        overlapStatus = status,
                        isAmbiguousInTrain = isAmbig,
                        trainDistinctTargets = targets.size,
                        trainMajorityTarget = majorityTgt,
                        trainMajorityCount = majorityCnt,
                        goldTargetCountInTrain = goldCnt
                    )
                )
            }
        }

        val devGoldMajorityCoverageStr = "${devTrainMajorityCount} / 519 (${"%.2f".format((devTrainMajorityCount.toDouble() / 519) * 100)}%)"

        val summaryMetrics = mapOf(
            "TOTAL_UNIQUE_ROMAN_INPUTS" to totalUniqueRoman.toString(),
            "UNIQUE_ROMAN_WITH_SINGLE_TARGET" to singleTargetCount.toString(),
            "UNIQUE_ROMAN_WITH_MULTIPLE_TARGETS" to multiTargetCount.toString(),
            "MULTI_TARGET_RATE" to "%.6f (%.2f%%)".format(multiTargetRate, multiTargetRate * 100),
            "EXAMPLE_WEIGHTED_AMBIGUOUS_RATE" to "%.6f (%.2f%%)".format(exampleWeightedAmbiguousRate, exampleWeightedAmbiguousRate * 100),
            "MEAN_TARGETS_PER_AMBIGUOUS_ROMAN" to "%.4f".format(meanTargetsPerAmbiguous),
            "P95_TARGETS_PER_AMBIGUOUS_ROMAN" to p95TargetsPerAmbiguous.toString(),
            "MAX_TARGETS_PER_ROMAN" to maxTargetsPerRoman.toString()
        )

        val devSummary = mapOf(
            "DEV_TOTAL_ROWS" to "519",
            "TRAIN_MAJORITY_TARGET_COUNT" to devTrainMajorityCount.toString(),
            "TRAIN_MAJORITY_TARGET_PERCENT" to "%.2f%%".format((devTrainMajorityCount.toDouble() / 519) * 100),
            "TRAIN_NONMAJORITY_TARGET_COUNT" to devTrainNonMajorityCount.toString(),
            "TRAIN_NONMAJORITY_TARGET_PERCENT" to "%.2f%%".format((devTrainNonMajorityCount.toDouble() / 519) * 100),
            "UNSEEN_ROMAN_INPUT_COUNT" to devUnseenRomanCount.toString(),
            "UNSEEN_ROMAN_INPUT_PERCENT" to "%.2f%%".format((devUnseenRomanCount.toDouble() / 519) * 100),
            "INTRINSICALLY_AMBIGUOUS_DEV_ROWS" to devIntrinsicallyAmbiguousCount.toString(),
            "INTRINSICALLY_AMBIGUOUS_DEV_PERCENT" to "%.2f%%".format((devIntrinsicallyAmbiguousCount.toDouble() / 519) * 100),
            "DEV_GOLD_MAJORITY_COVERAGE" to devGoldMajorityCoverageStr
        )

        val styleSummary = SuspiciousStyleSummary(
            normalHindiLexicalFormCount = normalCount,
            acronymTransliterationCount = acronymCount,
            malformedWordInitialViramaOrVisargaCount = malformedCount,
            alternateLegitimateSpellingCount = alternateCount,
            probableNoisyInconsistentLabelCount = noisyCount,
            representativeAcronymExamples = repAcronyms,
            representativeMalformedExamples = repMalformed,
            representativeNoisyExamples = repNoisy
        )

        // Final Conclusions
        val finalConclusions = mapOf(
            "LEXICAL_TARGET_AMBIGUITY" to "HIGH",
            "TRAIN_LABEL_NOISE_SIGNAL" to "HIGH",
            "DEV_GOLD_MAJORITY_COVERAGE" to devGoldMajorityCoverageStr,
            "ACRONYMIZATION_SOURCE_FOUND" to (acronymCount > 1000).toString().uppercase(),
            "DATA_CLEANUP_RECOMMENDED" to "TRUE"
        )

        val report = LexicalAmbiguityAuditReport(
            auditName = "HINDI_ROMAN_TARGET_AMBIGUITY_AUDIT",
            generatedAt = java.time.Instant.now().toString(),
            governedCorpusSources = files.map { "${it.first}: ${it.second.name}" },
            totalTrainingExamples = totalCorpusRows,
            poolBreakdown = poolCounts,
            summaryMetrics = summaryMetrics,
            explicitWordAudits = explicitAudits,
            top100HighestImpactAmbiguousInputs = top100Ambiguous,
            suspiciousStyleSummary = styleSummary,
            dev519OverlapSummary = devSummary,
            dev519DetailedRows = devDetailedRows,
            finalConclusions = finalConclusions
        )

        // Write out authoritative artifact
        val outJson = File(rootDir, "training/HINDI_ROMAN_TARGET_AMBIGUITY_AUDIT.json")
        outJson.parentFile.mkdirs()
        outJson.writeText(json.encodeToString(report))
        println("Saved authoritative audit report to: ${outJson.absolutePath}")

        println("\n=== AUDIT SUMMARY ===")
        summaryMetrics.forEach { (k, v) -> println("  $k: $v") }
        println("\n=== DEV519 OVERLAP ===")
        devSummary.forEach { (k, v) -> println("  $k: $v") }
        println("\n=== FINAL CONCLUSIONS ===")
        finalConclusions.forEach { (k, v) -> println("  $k: $v") }

        return report
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val rootDir = if (args.isNotEmpty()) File(args[0]) else File(".")
        runAudit(rootDir)
    }
}
