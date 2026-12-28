package com.aeris.ime.session

import com.aeris.engine.input.transliteration.ChatAbbreviationGenerator
import com.aeris.engine.input.transliteration.ColloquialVariantGenerator
import com.aeris.engine.input.transliteration.HindiTransliterationModel
import com.aeris.engine.input.transliteration.HindiNgramModel
import com.aeris.engine.prediction.lexicon.hindi.HindiLexiconData

/**
 * Immutable spelling index for the Latin rail. Build only on a prediction worker.
 * No test examples, input strings or user history enter the index.
 */
internal class HinglishIndex(
    hindi: HindiTransliterationModel,
    conversation: HindiNgramModel = HindiNgramModel.bootstrapConversational()
) {
    data class Word(
        val roman: String,
        val native: String,
        val category: String,
        val frequency: Int,
        val attested: Boolean
    )

    private val byNative = HashMap<String, Word>()
    private val byKey = HashMap<String, Word>()
    private val sorted: List<String>
    private val compressed: Map<String, Word>
    private val shortStems: Map<String, Word>
    private val shortLists: Map<String, List<Word>>
    private val order = compareByDescending<Word> { it.frequency }
        .thenByDescending { it.attested }.thenBy { it.roman.length }.thenBy { it.roman }

    init {
        val lexicon = HindiLexiconData.getPackedLexicon()
        // The native word list omits some very common bare verbs. Combine its
        // ordering with the independent conversational prior only at index time.
        fun priority(native: String, frequency: Int, attested: Boolean): Int {
            val conversational = conversation.unigramScore(native).toInt()
            val value = maxOf(frequency, conversational * 3)
            return value + conversational / 2 + if (attested) 18 else 0
        }
        // Accept a preferred form only if that spelling maps to the same native word.
        // Variant group identifiers themselves are never user-facing words.
        val preferred = mutableMapOf<String, String>()
        hindi.visitRomanSpellings { raw, native, group, category ->
            if (raw.length in 2..24 && raw.all { it in 'a'..'z' } && raw !in byKey) {
                val word = Word(raw, native, category, priority(native, lexicon.getWordFrequency(native), true), true)
                byKey[raw] = word
                byNative.putIfAbsent(native, word)
                if (category.isNotBlank()) preferred[raw] = group
            }
        }
        for ((raw, group) in preferred) {
            val target = byKey[group] ?: continue
            if (byKey[raw]?.native == target.native) {
                byNative[target.native] = target
                byKey[raw] = target
            }
        }
        // A word must be in the native lexicon. Generated forms are for retrieval
        // only. They never rewrite a letter, trigger autocorrect or change mode.
        lexicon.visitWords { native, frequency ->
            if (native !in byNative) {
                val spelling = RomanSearchKey.of(native)
                if (spelling != null) {
                    val word = Word(spelling, native, "", priority(native, frequency, false), false)
                    byNative[native] = word
                    val previous = byKey[spelling]
                    if (previous == null || (!previous.attested && previous.frequency < word.frequency)) {
                        byKey[spelling] = word
                    }
                }
            }
        }
        // Preserve only unambiguous reductions. E.g. two different spellings
        // of one native word are fine, two different words suppress the key.
        fun compactIndex(rootsOnly: Boolean): Map<String, Word> {
            val entries = HashMap<String, Word>()
            val ambiguous = HashSet<String>()
            for (word in byKey.values) {
                val key = word.roman
                if (key.length !in 3..18) continue
                if (rootsOnly && (word.category != "VERB" || byKey[key + "na"]?.category != "VERB")) continue
                val short = key.first() + key.substring(1, key.lastIndex).replace("a", "") + key.last()
                if (short == key || short.length < (if (rootsOnly) 2 else 3) || short in byKey) continue
                val existing = entries.putIfAbsent(short, word)
                if (existing != null && existing.native != word.native) ambiguous.add(short)
            }
            for (key in ambiguous) entries.remove(key)
            return entries
        }
        compressed = compactIndex(false)
        shortStems = compactIndex(true)
        sorted = byKey.keys.sorted()
        // Bound the large one- and two-letter ranges. A longer prefix uses binary search.
        val lists = mutableMapOf<String, MutableList<Word>>()
        for (word in byKey.values.distinct().sortedWith(order)) {
            for (i in 1..minOf(2, word.roman.length - 1)) {
                val list = lists.getOrPut(word.roman.take(i)) { mutableListOf() }
                if (list.size < 8) list.add(word)
            }
        }
        shortLists = lists
    }

    val spellingCount get() = byKey.size
    fun roman(key: String): Word? = byKey[key]
    fun native(text: String): Word? = byNative[text]

    fun prefix(key: String): List<Word> {
        if (key.length < 3) return shortLists[key].orEmpty()
        val at = sorted.binarySearch(key)
        val start = if (at < 0) -at - 1 else at + 1
        val options = ArrayList<Word>(8)
        for (i in start until minOf(start + 40, sorted.size)) {
            val spelling = sorted[i]
            if (!spelling.startsWith(key)) break
            val word = byKey.getValue(spelling)
            if (word.roman.length > key.length && word.roman.startsWith(key) && word !in options) {
                options.add(word)
            }
        }
        return options.sortedWith(order).take(8)
    }

    /** Normalize confirmed abbreviations before interpreting a joined aspect. */
    fun expand(key: String): String? {
        if (key.length !in 2..24) return null
        var single: String? = null
        var phrase: String? = null
        ColloquialVariantGenerator.visitShortenings(key) { form, _ ->
            if (' ' in form) {
                if (phrase == null && form.split(' ').all { it in byKey }) phrase = form
            } else if (single == null && form in byKey) single = form
        }
        phrase?.let { return it }
        single?.let { return it }
        val entry = byKey[key]
        if (entry != null && entry.roman != key) return entry.roman
        val chat = ChatAbbreviationGenerator.generate(key).firstOrNull {
            it.category == ChatAbbreviationGenerator.SemanticCategory.HINDI_CHAT_COMPRESSION &&
                it.variantRoman in byKey
        }
        if (chat != null) return chat.variantRoman
        if (entry != null) return null
        if (key.length < 4) return compressed[key]?.roman

        // AERIS_EXTENSION. Split only a recognized verb stem plus a compact
        // progressive ending. Both output words must have dictionary evidence.
        for ((ending, aspect) in aspects) {
            if (key.length < ending.length + 2 || !key.endsWith(ending)) continue
            val left = key.dropLast(ending.length)
            // A known contraction wins over a synthetic search key. E.g.
            // kr + ra has a verified expansion even if "kr" is also indexed.
            var shortened: Word? = null
            ColloquialVariantGenerator.visitShortenings(left) { form, _ ->
                val word = byKey[form]
                if (shortened == null && word?.category == "VERB") shortened = word
            }
            val head = shortened ?: byKey[left] ?: shortStems[left] ?: continue
            val tail = byKey[aspect] ?: continue
            if (head.category == "VERB" && tail.category == "ASPECT" &&
                byKey[head.roman + "na"]?.category == "VERB") {
                return head.roman + " " + tail.roman
            }
        }
        return compressed[key]?.roman
    }

    companion object {
        private val aspects = listOf(
            "raha" to "raha", "rahi" to "rahi", "rahe" to "rahe",
            "rha" to "raha", "rhi" to "rahi", "rhe" to "rahe",
            "ra" to "raha", "ri" to "rahi", "re" to "rahe"
        )
    }
}

/**
 * AERIS_EXTENSION for search, not an ITRANS keyboard or a reversible converter.
 * Devanagari consonant/vowel distinctions follow CLDR 48.2 Devanagari-InterIndic
 * and InterIndic-Latin. Fold to chat ASCII, prefer dictionary spellings upstream,
 * drop final inherent a and the medial schwa of common verb inflections.
 */
internal object RomanSearchKey {
    private val consonants = arrayOf(
        "k", "kh", "g", "gh", "ng", "ch", "chh", "j", "jh", "ny",
        "t", "th", "d", "dh", "n", "t", "th", "d", "dh", "n", "n",
        "p", "ph", "b", "bh", "m", "y", "r", "r", "l", "l", "l", "v",
        "sh", "sh", "s", "h"
    )

    private fun vowel(c: Char, last: Boolean) = when (c) {
        'अ' -> "a"
        'आ', 'ा' -> if (last) "a" else "aa"
        'इ', 'ि' -> "i"
        'ई', 'ी' -> if (last) "i" else "ee"
        'उ', 'ु' -> "u"
        'ऊ', 'ू' -> if (last) "u" else "oo"
        'ऋ', 'ृ' -> "ri"
        'ए', 'े', 'ॅ' -> "e"
        'ऐ', 'ै' -> "ai"
        'ओ', 'ो', 'ॉ' -> "o"
        'औ', 'ौ' -> "au"
        else -> null
    }

    fun of(word: String): String? {
        if (word.length !in 2..22) return null
        val result = StringBuilder()
        var i = 0
        while (i < word.length) {
            val c = word[i++]
            when {
                c in 'क'..'ह' -> {
                    val hasDot = word.getOrNull(i) == '़'
                    if (hasDot) i++
                    val onset = consonants[c - 'क']
                    result.append(if (hasDot) when (c) {
                        'क' -> "q"
                        'ज' -> "z"
                        'फ' -> "f"
                        else -> onset
                    } else onset)
                    val next = word.getOrNull(i) ?: break
                    val sign = vowel(next, i == word.lastIndex)
                    when {
                        next == '्' -> i++
                        sign != null && next >= 'ा' -> { result.append(sign); i++ }
                        // Only drop the medial vowel after an earlier syllable.
                        i > 1 && word.length - i == 2 && next in "तनल" && word.last() in "ाीे" -> Unit
                        else -> result.append('a')
                    }
                }
                c == 'ं' || c == 'ँ' -> result.append(if (i < word.length && word[i] in 'प'..'म') 'm' else 'n')
                else -> result.append(vowel(c, i == word.lastIndex) ?: return null)
            }
        }
        return result.toString().takeIf { it.length in 2..24 }
    }
}
