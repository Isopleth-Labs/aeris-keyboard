package com.aeris.ime.session

import com.aeris.engine.prediction.lexicon.hindi.HindiLexiconData

/**
 * AERIS_EXTENSION. Derived from hi_curated.aerc and the existing Akshara
 * preview, never from evaluation sentences or keyboard history.
 *
 * HindiPreviewAlternativesTest regenerates this table. Store the small counts
 * here so the first keystroke does not have to transliterate the dictionary.
 * Each edit must occur in at least two DISTINCT verified target words.
 */
internal object HindiPreviewAlternatives {
    data class Edit(val before: String, val after: String, val support: Int)

    val edits = listOf(
        Edit("", "\u0901", 4),
        Edit("", "\u093e", 34),
        Edit("", "\u094d", 9),
        Edit("\u0902", "\u0928", 4),
        Edit("\u0905", "\u0906", 7),
        Edit("\u091a", "\u091b", 5),
        Edit("\u091c", "\u091d", 2),
        Edit("\u0924", "\u091f", 2),
        Edit("\u0925", "\u0920", 6),
        Edit("\u0928", "\u0902", 7),
        Edit("\u093f", "\u0940", 27),
        Edit("\u0941", "", 2),
        Edit("\u0941", "\u0942", 4),
        Edit("\u0947", "", 5),
        Edit("\u0948", "\u0908", 2),
        Edit("\u094b", "\u094c", 2),
        Edit("\u094d", "", 7)
    )

    private val bySource = edits.groupBy { it.before.firstOrNull() }

    // One edit, one dictionary terminal, one optional tap. Keep an existing
    // native word intact. Only a plain ASCII or title case input is eligible.
    fun find(raw: String, shown: String, context: List<String>): String? {
        if (raw.length !in 2..18 || raw.indices.any { raw[it] !in 'a'..'z' &&
                (it != 0 || raw[it] !in 'A'..'Z') } ||
            shown.length !in 2..18 || shown.any { it !in '\u0900'..'\u097f' }) return null
        val lexicon = HindiLexiconData.getPackedLexicon()
        if (lexicon.containsWord(shown)) return null
        var best: String? = null
        var top = 0
        var tied = false
        val text = StringBuilder(shown)
        fun check(at: Int, edit: Edit) {
            text.replace(at, at + edit.before.length, edit.after)
            val frequency = lexicon.exactFrequency(text)
            if (frequency > 0) {
                val word = text.toString()
                val score = frequency + edit.support + if (word in context) 40 else 0
                if (score > top) {
                    top = score
                    best = word
                    tied = false
                } else if (score == top && word != best) {
                    tied = true
                }
            }
            text.replace(at, at + edit.after.length, edit.before)
        }
        for (i in shown.indices) {
            for (edit in bySource[shown[i]].orEmpty()) check(i, edit)
            // Dependent signs require a preceding letter.
            if (shown[i] in '\u0915'..'\u0939') {
                for (edit in bySource[null].orEmpty()) check(i + 1, edit)
            }
        }
        return if (tied) null else best
    }
}
