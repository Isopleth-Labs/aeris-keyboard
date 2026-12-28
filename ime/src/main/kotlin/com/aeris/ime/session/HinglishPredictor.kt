package com.aeris.ime.session

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.PredictionResult
import com.aeris.engine.input.transliteration.CodeSwitchModel
import com.aeris.engine.input.transliteration.HindiNgramModel
import com.aeris.engine.input.transliteration.HindiTransliterationModel
import com.aeris.engine.prediction.lexicon.EnglishLexiconData
import com.aeris.engine.prediction.lm.HindiBigramData

/**
 * Roman Hindi suggestions on ordinary Latin QWERTY. All input belongs to this
 * request. Only dictionary data survives. No path from here to evaluateWordCommit.
 */
internal class HinglishPredictor(hindi: HindiTransliterationModel) {
    private val words = HinglishIndex(hindi)
    private val english = EnglishLexiconData.createPackedLexicon()
    private val switch = CodeSwitchModel.default()
    private val conversation = HindiNgramModel.bootstrapConversational()
    private val pairs = HindiBigramData.getBigramModel()
    val spellingCount get() = words.spellingCount

    private fun isEnglish(key: String) = english.containsWord(key) ||
        switch.isCommonEnglishWord(key) || switch.isAmbiguousCrossScript(key)

    private fun plain(text: String) = text.length in 1..24 && text.indices.all {
        text[it] in 'a'..'z' || (it == 0 && text[it] in 'A'..'Z')
    }

    private class Context {
        val native = ArrayList<String>(6)
        var lastSignal = -10
        val active get() = native.size - lastSignal <= 2
        val last get() = native.lastOrNull().orEmpty()
        val previous get() = native.getOrNull(native.size - 2).orEmpty()
    }

    private fun history(previous: List<String>): Context {
        val state = Context()
        for (token in previous.takeLast(4)) {
            if (!plain(token)) {
                state.native.clear()
                state.lastSignal = -10
                continue
            }
            val key = token.lowercase()
            val englishWord = isEnglish(key)
            val expanded = if (!englishWord || state.active) words.expand(key) else null
            val phrase = expanded ?: key
            for (part in phrase.split(' ')) {
                val word = words.roman(part)
                state.native.add(word?.native.orEmpty())
                if (!englishWord && word != null && word.category != "LOANWORD" &&
                    (word.attested || part.length >= 4)) {
                    state.lastSignal = state.native.size
                }
            }
        }
        return state
    }

    // Morphosyntactic preferences. These are orderings, never corpus counts.
    // Resolve every output through an actual dictionary entry.
    private fun copula(state: Context, ending: String): List<String> {
        val subject = state.native.lastOrNull { it in subjects }
        return when {
            subject == "मैं" -> listOf("हूँ", "हूं", "था")
            subject == "तुम" -> listOf("हो", "थे", "हैं")
            subject == "हम" || subject == "आप" || ending == "रहे" -> listOf("हैं", "थे", "हो")
            else -> listOf("है", "था", "हूँ")
        }
    }

    private fun next(state: Context): List<String> {
        if (!state.active || state.last.isEmpty()) return emptyList()
        val last = state.last
        val recent = words.native(last)
        val result = linkedSetOf<String>()
        fun offer(native: String) {
            val spelling = words.native(native)?.roman ?: return
            if (native != last) result.add(spelling)
        }
        fun prefer(vararg native: String) = native.forEach(::offer)
        when {
            recent?.category == "ASPECT" -> copula(state, last).forEach(::offer)
            last in dative -> prefer("लगता", "पता", "नहीं")
            last == "कैसे" || last == "कहाँ" -> when {
                "आप" in state.native -> prefer("हैं")
                "तुम" in state.native -> prefer("हो")
            }
            recent?.category == "NEGATION" -> prefer("है", "हो", "करना")
            recent?.category == "LOANWORD" -> prefer("कर", "का", "में")
            last.endsWith("ता") || last.endsWith("ती") || last.endsWith("ते") -> {
                if (words.native(last.dropLast(2) + "ना") != null) copula(state, last).forEach(::offer)
            }
        }
        for (word in conversation.nextInConversation(state.previous, last)) offer(word)
        if (recent?.category == "VERB" && words.roman(recent.roman + "na")?.category == "VERB") {
            if ("आप" in state.native || "तुम" in state.native || "हम" in state.native) {
                prefer("रहे", "रही", "रहा")
            } else {
                prefer("रहा", "रही", "रहे")
            }
        }
        for (candidate in pairs.predictNextWords(last, limit = 10)) offer(candidate.commitText)
        if (result.size < 3) when (recent?.category) {
            "ADJECTIVE", "NOUN", "TIME", "PLACE" -> prefer("है", "में", "का")
            "PRONOUN", "QUESTION" -> prefer("क्या", "नहीं", "भी")
            "VERB", "MODAL" -> prefer("है", "था", "हैं")
        }
        return result.toList()
    }

    /** An optional multi-word alternative in explicit Hindi mode. */
    fun nativePhrase(raw: String): String? {
        if (!plain(raw)) return null
        val phrase = words.expand(raw.lowercase()) ?: return null
        if (' ' !in phrase) return null
        val left = words.roman(phrase.substringBefore(' ')) ?: return null
        val right = words.roman(phrase.substringAfter(' ')) ?: return null
        return left.native + " " + right.native
    }

    fun blend(request: PredictionRequest, base: PredictionResult): PredictionResult {
        val raw = request.composingPrefix
        if (raw.isNotEmpty() && !plain(raw)) return base
        val key = raw.lowercase()
        val state = history(request.precedingWords)
        val original = base.candidates
        val strongEnglish = original.any { it.score >= 300 || it.source == "phrase" || it.source == "context_prefix" }
        val currentEnglish = key.isNotEmpty() && isEnglish(key)
        if (!state.active && (key.length < 2 || currentEnglish || strongEnglish)) return base

        val expansion = if (currentEnglish) null else words.expand(key)
        val exact = words.roman(key)
        val context = next(state)
        val options = linkedSetOf<String>()
        fun add(text: String) {
            if (text != key && text.length <= 26 && options.size < 5) options.add(text)
        }

        if (key.isEmpty()) {
            for (word in context) add(word)
        } else {
            if (expansion != null && !currentEnglish) add(expansion)
            for (word in context) if (word.startsWith(key)) add(word)
            // Complete a progressive form when part of the ending is already present.
            if (state.active && key.length >= 3 && key.endsWith('r')) {
                words.expand(key + "a")?.takeIf { ' ' in it }?.let(::add)
            }
            if (state.active && exact?.category == "VERB" &&
                words.roman(exact.roman + "na")?.category == "VERB") {
                val aspect = if (state.last == "आप" || state.last == "तुम") "rahe" else "raha"
                val full = words.expand(key + aspect)
                if (full != null && ' ' in full) add(full)
            }
            for (word in words.prefix(key)) {
                if (word.category == "LOANWORD") continue
                if (!state.active && !word.attested && key.length < 4) continue
                add(word.roman)
            }
        }
        if (options.isEmpty()) return base
        val kind = if (key.isEmpty()) CandidateKind.NEXT_WORD else CandidateKind.COMPLETION
        val candidates = ArrayList<PredictionCandidate>(3)
        fun place(c: PredictionCandidate) {
            if (candidates.size < 3 && candidates.none { it.commitText.equals(c.commitText, true) }) {
                candidates.add(c)
            }
        }
        fun roman(value: String) {
            val text = if (raw.firstOrNull()?.isUpperCase() == true) {
                value.replaceFirstChar { it.titlecase() }
            } else value
            val source = when {
                value == expansion -> "hinglish_expansion"
                value in context -> "hinglish_context"
                else -> "hinglish_prefix"
            }
            place(PredictionCandidate(text, text, kind, source, 250 - candidates.size, "hi-Latn-IN", "Latn"))
        }

        // Retain clear English choices. In ambiguous two-letter starts, reserve
        // only one slot for Roman Hindi until the user provides more evidence.
        val keepEnglish = strongEnglish || currentEnglish ||
            (key.isNotEmpty() && original.firstOrNull()?.kind == CandidateKind.PERSONAL) ||
            (!state.active && original.any { it.kind == CandidateKind.COMPLETION }) ||
            (key.isEmpty() && original.isNotEmpty())
        if (keepEnglish) original.firstOrNull()?.let(::place)
        if (!state.active && key.length == 2 && expansion == null) original.getOrNull(1)?.let(::place)
        roman(options.first())
        if (expansion != null && !currentEnglish && expansion != key) {
            place(PredictionCandidate(raw, raw, CandidateKind.COMPLETION, "RAW_LATIN", 100, "hi-Latn-IN", "Latn"))
        } else if (state.active && original.isNotEmpty() && key.isNotEmpty() && !keepEnglish) {
            original.firstOrNull { it.kind != CandidateKind.CORRECTION }?.let(::place)
        }
        for (option in options) if (candidates.size < 3) roman(option)
        for (candidate in original) {
            if (candidate.source != "typing_edit" || expansion == null) place(candidate)
        }
        return base.copy(candidates = candidates)
    }

    private companion object {
        val subjects = setOf("मैं", "तुम", "आप", "हम", "वह", "यह")
        val dative = setOf("मुझे", "तुम्हें", "उसे", "हमें", "आपको", "मुझको")
    }
}
