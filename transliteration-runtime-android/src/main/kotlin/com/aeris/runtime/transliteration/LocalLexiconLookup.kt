package com.aeris.runtime.transliteration

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer

/**
 * Aeris Transliteration Local Lexicon Lookup Layer.
 *
 * Provides sub-millisecond, memory-resident lookup of high-confidence Roman-to-Indic
 * word mappings derived strictly from approved corpora.
 *
 * Invariants:
 * 1. Zero Keystroke Disk I/O: All lookups operate against in-memory indexed structures.
 * 2. Non-blocking: Sub-0.2ms P50 latency.
 * 3. Immutable: Thread-safe read-only lookup.
 * 4. Transparent Provenance: Every entry maintains source confidence classification.
 */

enum class LexiconConfidenceClass {
    LEXICON_UNIQUE_HIGH_CONFIDENCE,
    LEXICON_AMBIGUOUS,
    LEXICON_MISS
}

data class LexiconCandidate(
    val nativeTarget: String,
    val provenance: List<String> = emptyList(),
    val sourceCount: Int = 1,
    val confidence: Double = 100.0,
    val targetFrequency: Int = 1
)

data class LexiconEntry(
    val romanNormalized: String,
    val candidates: List<LexiconCandidate>,
    val totalFrequency: Int,
    val numberOfDistinctTargets: Int,
    val dominantShare: Double,
    val confidenceClass: LexiconConfidenceClass
)

class LocalLexiconIndex(
    val entries: Map<String, LexiconEntry>
) {
    val size: Int get() = entries.size

    fun lookup(normalizedRoman: String): LexiconEntry? {
        return entries[normalizedRoman]
    }

    fun contains(normalizedRoman: String): Boolean {
        return entries.containsKey(normalizedRoman)
    }

    fun getConfidenceClass(normalizedRoman: String): LexiconConfidenceClass {
        return entries[normalizedRoman]?.confidenceClass ?: LexiconConfidenceClass.LEXICON_MISS
    }

    fun toJson(): String {
        val root = JSONObject()
        root.put("version", "1.0")
        root.put("total_entries", entries.size)
        val entriesObj = JSONObject()
        for ((roman, entry) in entries) {
            val eObj = JSONObject()
            eObj.put("roman", entry.romanNormalized)
            eObj.put("total_frequency", entry.totalFrequency)
            eObj.put("distinct_targets", entry.numberOfDistinctTargets)
            eObj.put("dominant_share", entry.dominantShare)
            eObj.put("confidence_class", entry.confidenceClass.name)

            val candsArr = JSONArray()
            for (cand in entry.candidates) {
                val cObj = JSONObject()
                cObj.put("target", cand.nativeTarget)
                cObj.put("frequency", cand.targetFrequency)
                cObj.put("source_count", cand.sourceCount)
                cObj.put("confidence", cand.confidence)
                cObj.put("provenance", JSONArray(cand.provenance))
                candsArr.put(cObj)
            }
            eObj.put("candidates", candsArr)
            entriesObj.put(roman, eObj)
        }
        root.put("entries", entriesObj)
        return root.toString(2)
    }

    companion object {
        val EMPTY = LocalLexiconIndex(emptyMap())

        fun fromJson(jsonStr: String): LocalLexiconIndex {
            val root = JSONObject(jsonStr)
            val entriesObj = root.getJSONObject("entries")
            val map = HashMap<String, LexiconEntry>(entriesObj.length())
            for (roman in entriesObj.keys()) {
                val eObj = entriesObj.getJSONObject(roman)
                val candsArr = eObj.getJSONArray("candidates")
                val candidates = mutableListOf<LexiconCandidate>()
                for (i in 0 until candsArr.length()) {
                    val cObj = candsArr.getJSONObject(i)
                    val provArr = cObj.optJSONArray("provenance")
                    val provList = mutableListOf<String>()
                    if (provArr != null) {
                        for (p in 0 until provArr.length()) {
                            provList.add(provArr.getString(p))
                        }
                    }
                    candidates.add(
                        LexiconCandidate(
                            nativeTarget = cObj.getString("target"),
                            provenance = provList,
                            sourceCount = cObj.optInt("source_count", 1),
                            confidence = cObj.optDouble("confidence", 100.0),
                            targetFrequency = cObj.optInt("frequency", 1)
                        )
                    )
                }
                val confClass = LexiconConfidenceClass.valueOf(eObj.getString("confidence_class"))
                map[roman] = LexiconEntry(
                    romanNormalized = roman,
                    candidates = candidates,
                    totalFrequency = eObj.getInt("total_frequency"),
                    numberOfDistinctTargets = eObj.getInt("distinct_targets"),
                    dominantShare = eObj.getDouble("dominant_share"),
                    confidenceClass = confClass
                )
            }
            return LocalLexiconIndex(map)
        }

        fun buildFromAuthorizedSources(
            repairFile: File,
            coreFunctionFile: File,
            exclusionFile: File? = null
        ): LocalLexiconIndex {
            val exclusions = mutableSetOf<Pair<String, String>>()
            if (exclusionFile != null && exclusionFile.exists()) {
                exclusionFile.forEachLine { line ->
                    val t = line.trim()
                    if (t.isNotEmpty() && !t.startsWith("#")) {
                        val p = t.split("\t")
                        if (p.size >= 2) {
                            exclusions.add(p[0].trim().lowercase() to Normalizer.normalize(p[1].trim(), Normalizer.Form.NFC))
                        }
                    }
                }
            }

            data class RawRecord(
                var targetFrequency: Int = 0,
                var sourceCount: Int = 0,
                var confidence: Double = 0.0,
                val provenance: MutableSet<String> = mutableSetOf()
            )

            val rawMap = mutableMapOf<String, MutableMap<String, RawRecord>>()

            fun addEntry(romanRaw: String, targetRaw: String, count: Int, prov: String, conf: Double) {
                val roman = romanRaw.trim().lowercase()
                val target = Normalizer.normalize(targetRaw.trim(), Normalizer.Form.NFC)
                if (roman.isEmpty() || target.isEmpty()) return
                if (exclusions.contains(roman to target)) return

                val targetMap = rawMap.getOrPut(roman) { mutableMapOf() }
                val rec = targetMap.getOrPut(target) { RawRecord() }
                rec.targetFrequency += count
                rec.sourceCount = maxOf(rec.sourceCount, 1)
                rec.confidence = maxOf(rec.confidence, conf)
                rec.provenance.add(prov)
            }

            if (repairFile.exists()) {
                repairFile.forEachLine { line ->
                    val t = line.trim()
                    if (t.isNotEmpty() && !t.startsWith("#")) {
                        val p = t.split("\t")
                        if (p[0] != "roman" && p.size >= 5) {
                            val count = p[2].trim().toIntOrNull() ?: 1
                            val conf = p[4].trim().toDoubleOrNull() ?: 90.0
                            addEntry(p[0], p[1], count, p[3].trim(), conf)
                        }
                    }
                }
            }

            if (coreFunctionFile.exists()) {
                coreFunctionFile.forEachLine { line ->
                    val t = line.trim()
                    if (t.isNotEmpty() && !t.startsWith("#")) {
                        val p = t.split("\t")
                        if (p[0] != "ROMAN_FORM" && p.size >= 6) {
                            addEntry(p[0], p[1], 10, p[5].trim(), 99.0)
                        }
                    }
                }
            }

            val entries = HashMap<String, LexiconEntry>(rawMap.size)
            for ((roman, targetMap) in rawMap) {
                val sorted = targetMap.entries.sortedWith(
                    compareByDescending<Map.Entry<String, RawRecord>> { it.value.confidence }
                        .thenByDescending { it.value.targetFrequency }
                )
                val totalFreq = targetMap.values.sumOf { it.targetFrequency }
                val numDistinct = targetMap.size
                val topTarget = sorted.first()
                val domShare = if (totalFreq > 0) topTarget.value.targetFrequency.toDouble() / totalFreq else 0.0

                val trustedProvenances = setOf(
                    "AERIS_CORE_LEXICON_V1",
                    "HINDI_CORE_FUNCTION_LEXICON_V1",
                    "HI_TRANSLITERATION_BOOTSTRAP",
                    "STOPWORDS_ISO_HI_V1"
                )
                val isTrusted = topTarget.value.provenance.any { it in trustedProvenances }
                val confGe90 = topTarget.value.confidence >= 90.0

                val confClass = if (numDistinct == 1) {
                    if (isTrusted && confGe90) {
                        LexiconConfidenceClass.LEXICON_UNIQUE_HIGH_CONFIDENCE
                    } else {
                        LexiconConfidenceClass.LEXICON_AMBIGUOUS
                    }
                } else {
                    val secondTarget = sorted[1]
                    val confGap = topTarget.value.confidence - secondTarget.value.confidence
                    if (isTrusted && confGe90 && confGap >= 15.0) {
                        LexiconConfidenceClass.LEXICON_UNIQUE_HIGH_CONFIDENCE
                    } else {
                        LexiconConfidenceClass.LEXICON_AMBIGUOUS
                    }
                }

                val candidates = sorted.map { (tgt, rec) ->
                    LexiconCandidate(
                        nativeTarget = tgt,
                        provenance = rec.provenance.toList().sorted(),
                        sourceCount = rec.sourceCount,
                        confidence = rec.confidence,
                        targetFrequency = rec.targetFrequency
                    )
                }

                entries[roman] = LexiconEntry(
                    romanNormalized = roman,
                    candidates = candidates,
                    totalFrequency = totalFreq,
                    numberOfDistinctTargets = numDistinct,
                    dominantShare = domShare,
                    confidenceClass = confClass
                )
            }

            return LocalLexiconIndex(entries)
        }
    }
}
