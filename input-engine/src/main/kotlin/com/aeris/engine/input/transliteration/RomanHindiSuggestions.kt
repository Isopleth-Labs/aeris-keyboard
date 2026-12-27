package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.LexiconClassification

/**
 * Bounded lookup over shipped AERC entries, for the prediction worker.
 * No history, typed substring or result is cached.
 */
class RomanHindiSuggestions(private val entries: AerisCuratedLexicon) {
    private val keys = entries.sortedKeys()

    // Only dictionary spellings enter this index. A missed letter can be
    // recovered without a 26-way search at every position.
    private val deletions = buildMap<String, MutableList<String>> {
        for (key in this@RomanHindiSuggestions.keys) {
            if (key.length !in 5..18) continue
            for (i in key.indices) {
                if (i > 0 && key[i] == key[i - 1]) continue
                getOrPut(key.removeRange(i, i + 1)) { mutableListOf() }.add(key)
            }
        }
    }

    data class Match(val text: String, val source: String, val score: Int)

    /** The preview and literal already have slots. Find one additional choice. */
    fun alternative(raw: String, preview: String, nextWords: List<String>): Match? {
        if (raw.length !in 2..24 || raw.any { it !in 'A'..'Z' && it !in 'a'..'z' }) return null
        val input = raw.lowercase()
        var best: Match? = null
        fun consider(key: String, origin: String, base: Int) {
            for (entry in entries.findEntries(key)) {
                val text = entry.nativeText
                if (text == preview || text.isBlank()) continue
                val rank = nextWords.indexOf(text)
                val context = if (rank < 0) 0 else 48 - rank.coerceAtMost(5) * 4
                val penalty = if (entry.classification == LexiconClassification.ALTERNATIVE_ONLY) 35 else 0
                val score = base + context + entry.confidence.coerceAtMost(100) - penalty
                val current = best
                if (current == null || score > current.score || (score == current.score && text < current.text)) {
                    best = Match(text, origin, score)
                }
            }
        }

        consider(input, "roman_exact", 400)
        if (best != null || (1 until raw.length).any { raw[it].isUpperCase() }) return best

        // Search a small sorted range, never scan the whole dictionary per tap.
        val at = keys.binarySearch(input)
        val start = if (at >= 0) at + 1 else -at - 1
        for (i in start until minOf(start + 24, keys.size)) {
            val key = keys[i]
            if (!key.startsWith(input)) break
            val extra = key.length - input.length
            if (extra <= 6) consider(key, "roman_prefix", 180 - extra * 5)
        }
        if (at >= 0 || best != null) return best

        val stretched = (2 until input.length).any {
            input[it] == input[it - 1] && input[it] == input[it - 2]
        }
        if (stretched) {
            for (h in RomanInputNormalizer.normalize(input).hypotheses) {
                if (h.normalizedRoman != input) consider(h.normalizedRoman, "roman_repeat", 300)
            }
            if (best != null) return best
        }
        for (h in ChatAbbreviationGenerator.generate(input)) {
            if (h.category == ChatAbbreviationGenerator.SemanticCategory.HINDI_CHAT_COMPRESSION) {
                consider(h.variantRoman, "roman_chat", 280)
            }
        }
        // The full colloquial generator also runs a series of regex passes.
        // Only the existing, attested shortening table belongs in this path.
        ColloquialVariantGenerator.visitShortenings(input) { spelling, cost ->
            consider(spelling, "roman_variant", 230 - (cost * 50).toInt())
        }
        if (best != null || input.length !in 4..18) return best

        // One edit only. No approximate match enters the commit policy.
        for (key in deletions[input].orEmpty().take(12)) consider(key, "roman_missing", 110)
        val letters = input.toCharArray()
        for (i in input.indices) {
            consider(input.removeRange(i, i + 1), "roman_extra", 100)
            if (i == input.lastIndex || input[i] == input[i + 1]) continue
            letters[i] = input[i + 1]
            letters[i + 1] = input[i]
            consider(letters.concatToString(), "roman_swap", 120)
            letters[i] = input[i]
            letters[i + 1] = input[i + 1]
        }
        return best
    }
}
