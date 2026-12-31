package com.aeris.ime.session

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.PredictionResult
import com.aeris.engine.input.transliteration.CodeSwitchModel
import com.aeris.engine.input.transliteration.HindiNgramModel
import com.aeris.engine.input.transliteration.HindiTransliterationModel
import com.aeris.engine.input.transliteration.SpatialRomanHypothesisGenerator
import com.aeris.engine.prediction.lexicon.EnglishLexiconData
import com.aeris.engine.prediction.lm.HindiBigramData

/**
 * Roman Hindi suggestions on ordinary Latin QWERTY. All input belongs to this
 * request. Only dictionary data survives. No path from here to evaluateWordCommit.
 */
internal class HinglishPredictor(private val hindi: HindiTransliterationModel) {
    private val conversation = HindiNgramModel.bootstrapConversational()
    private val words = HinglishIndex(hindi, conversation)
    private val english = EnglishLexiconData.createPackedLexicon()
    private val switch = CodeSwitchModel.default()
    private val contentPrefixes = switch.contentWords
        .filter { it.length > 2 }
        .sortedWith(compareByDescending<String> { english.getWordFrequency(it) }.thenBy { it.length }.thenBy { it })
        .groupBy { it.take(2) }
    private val touch = SpatialRomanHypothesisGenerator()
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
        var loan = false
        var action = false
        val active get() = native.size - lastSignal <= 2
        val last get() = native.lastOrNull().orEmpty()
        val previous get() = native.getOrNull(native.size - 2).orEmpty()
    }

    private fun history(previous: List<String>): Context {
        val state = Context()
        for (token in previous.takeLast(4)) {
            state.loan = false
            state.action = false
            if (!plain(token)) {
                state.native.clear()
                state.lastSignal = -10
                continue
            }
            val key = token.lowercase()
            val englishWord = isEnglish(key)
            // After a borrowed noun or verb mixed text often continues with
            // a Hindi light verb. Exclude function words and homographs.
            state.action = key in actions
            val borrowedNoun = words.roman(key)?.category == "LOANWORD" && key !in nonNouns
            state.loan = key in switch.contentWords && !switch.isAmbiguousCrossScript(key) &&
                (state.active || (state.native.isEmpty() && (state.action || borrowedNoun)))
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

    // Case-marked pronouns do not govern subject agreement. A separated
    // dative (आप को) has the same role as its joined spelling (आपको).
    private fun agreementSubject(state: Context): String? =
        state.native.indices.reversed().firstOrNull {
            state.native[it] in subjects && state.native.getOrNull(it + 1) !in caseMarkers
        }?.let { state.native[it] }

    private fun endsInDative(words: List<String>, endExclusive: Int = words.size): Boolean =
        words.getOrNull(endExclusive - 1) in dative ||
            (words.getOrNull(endExclusive - 1) == "को" &&
                words.getOrNull(endExclusive - 2) in subjects)

    // Morphosyntactic preferences. These are orderings, never corpus counts.
    // Resolve every output through an actual dictionary entry.
    private fun copula(state: Context, ending: String): List<String> {
        val subject = agreementSubject(state)
        return when {
            subject == "मैं" -> listOf("हूँ", "हूं", "था")
            subject == "तुम" -> listOf("हो", "थे", "हैं")
            subject == "हम" || subject == "आप" || ending == "रहे" || ending.endsWith("ते") ->
                listOf("हैं", "थे", "हो")
            else -> listOf("है", "था", "हूँ")
        }
    }

    private fun pluralAddress(state: Context): Boolean =
        agreementSubject(state) in pluralSubjects

    private fun next(state: Context): List<String> {
        if (!state.active && !state.loan) return emptyList()
        val last = state.last
        val recent = words.native(last)
        val result = linkedSetOf<String>()
        fun offer(native: String) {
            val spelling = words.native(native)?.roman ?: return
            if (native != last) result.add(spelling)
        }
        fun prefer(vararg native: String) = native.forEach(::offer)
        when {
            state.loan && state.action -> prefer("कर", "करो", "करना", "किया", "करने")
            state.loan || recent?.category == "LOANWORD" -> prefer("है", "का", "में", "को", "कर")
            last.isEmpty() -> prefer("है", "का", "को")
            recent?.category == "ASPECT" -> copula(state, last).forEach(::offer)
            endsInDative(state.native) -> prefer("लगता", "पता", "नहीं")
            last == "कैसे" || last == "कहाँ" -> when {
                "आप" in state.native -> prefer("हैं", "थे")
                "तुम" in state.native -> prefer("हो", "थे")
                else -> prefer("हो", "है", "हैं")
            }
            last == "क्या" && state.previous in subjects -> prefer("कर", "करना", "चाहते")
            last == "कर" && state.previous == "क्या" -> {
                if (pluralAddress(state)) prefer("रहे", "रही", "रहा")
                else prefer("रहा", "रही", "रहे")
            }
            recent?.category == "NEGATION" && endsInDative(state.native, state.native.size - 1) ->
                prefer("लगता", "पता", "चाहिए")
            recent?.category == "NEGATION" -> prefer("है", "हो", "करना")
            last == "हो" -> prefer("गया", "गई", "रहा")
            last == "कर" -> prefer("दो", "रहा", "लो")
            last == "है" -> prefer("कि", "क्या", "ना")
            last.endsWith("ता") || last.endsWith("ती") || last.endsWith("ते") -> {
                if (words.native(last.dropLast(2) + "ना") != null) copula(state, last).forEach(::offer)
            }
        }
        for (word in conversation.nextInConversation(state.previous, last)) offer(word)
        if (recent?.category == "VERB" && words.roman(recent.roman + "na")?.category == "VERB") {
            if (pluralAddress(state)) {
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
            "POSTPOSITION" -> prefer("साथ", "बाद", "भी")
        }
        if (result.size < 3 && last.isNotEmpty() && recent != null) {
            // Grammatical backoff only when the previous word was recognized.
            // Avoid repeating arbitrary English fallback text on an empty rail.
            prefer("है", "भी", "का")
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

    // The physical primary keys must still spell this revision of the buffer.
    // A backspace, cursor move or shortcut can otherwise reuse unrelated taps.
    private fun nearKey(key: String, request: PredictionRequest): String? {
        val taps = request.touchSequence
        if (taps.size != key.length || taps.none { it.isAmbiguous } ||
            taps.indices.any { !taps[it].primaryLabel.equals(key[it].toString(), true) }) return null
        for (hypothesis in touch.generateHypotheses(taps.map { it.evidence })) {
            val pos = hypothesis.changedPositions.singleOrNull() ?: continue
            if (!taps[pos].isAmbiguous || taps[pos].isCleanTap) continue
            val alternate = hypothesis.hypothesisRoman.lowercase()
            if (alternate.length != key.length || alternate == key) continue
            val mapped = words.roman(alternate) ?: continue
            if (mapped.attested && mapped.category != "LOANWORD") return mapped.roman
        }
        return null
    }

    fun blend(request: PredictionRequest, base: PredictionResult): PredictionResult {
        val raw = request.composingPrefix
        if (raw.isNotEmpty() && !plain(raw)) return base
        val key = raw.lowercase()
        val state = history(request.precedingWords)
        val original = base.candidates
        // Spatial scores have their own offset. A high-scoring neighbor is
        // still a guess, unlike a direct dictionary hit on the typed letters.
        val strongEnglish = original.any {
            it.source == "phrase" || it.source == "context_prefix" ||
                (it.score >= 300 && it.source !in spatialSources)
        }
        val currentEnglish = key.isNotEmpty() && isEnglish(key)
        val mixed = state.active || state.loan
        if (!mixed && (key.length < 2 || currentEnglish || strongEnglish)) return base
        if (!state.active && state.loan && original.isNotEmpty() &&
            (strongEnglish || key.isEmpty() || (!state.action && key.length < 2))) return base

        var expansion = if (currentEnglish) null else words.expand(key)
        val exact = words.roman(key)
        val context = next(state)
        val options = linkedSetOf<String>()
        fun add(text: String) {
            if (text != key && text.length <= 26 && options.size < 5) options.add(text)
        }

        if (key.isEmpty()) {
            for (word in context) add(word)
        } else {
            expansion?.let(::add)
            for (word in context) if (word.startsWith(key)) add(word)
            // Complete a progressive form when part of the ending is already present.
            if (key.length >= 3 && key.endsWith('r') && !currentEnglish) {
                words.expand(key + "a")?.takeIf { ' ' in it }?.let(::add)
            }
            if (state.active && key.length >= 2) {
                // A confirmed stem can also be recovered from a contextual
                // habitual form. This lets a short prefix complete a phrase.
                val habitual = context.firstOrNull { it.startsWith(key) && it.endsWith("ta") }
                val stem = if (exact?.category == "VERB") exact.roman else habitual?.dropLast(2)
                if (stem != null && stem.startsWith(key) && words.roman(stem)?.category == "VERB" &&
                    words.roman(stem + "na")?.category == "VERB") {
                    val aspect = if (pluralAddress(state)) "rahe" else "raha"
                    words.expand(stem + aspect)?.takeIf { ' ' in it }?.let(::add)
                }
            }
            for (word in words.prefix(key)) {
                if (word.category == "LOANWORD") continue
                if (!state.active && !word.attested && key.length < 4) continue
                add(word.roman)
            }
        }
        var near: String? = null
        if (key.length in 4..18 && options.isEmpty() && exact == null && !currentEnglish &&
            !strongEnglish && request.policy.correctionsAllowed && request.touchSequence.isNotEmpty()) {
            near = nearKey(key, request)
            near?.let {
                expansion = it
                add(it)
            }
        }
        // Recovery only when an ordinary completion would otherwise be missing.
        // Reuse the bounded native index, then require an attested Latin mapping.
        if (key.length in 4..18 && options.isEmpty() && exact == null && !currentEnglish &&
            !strongEnglish && request.policy.correctionsAllowed &&
            (state.active || original.all { it.source == "typing_edit" })) {
            val match = hindi.romanSuggestions?.alternative(key, "", emptyList())
            if (match != null && match.source in editSources) {
                words.native(match.text)?.takeIf { it.attested && it.category != "LOANWORD" }?.let {
                    expansion = it.roman
                    add(it.roman)
                }
            }
        }
        val contextualMatch = context.any { it.startsWith(key) && it != key }
        if (state.loan && !state.active && !state.action && !contextualMatch &&
            original.isNotEmpty() && expansion == null) return base
        // A two-letter prefix can belong to either script. Do not crowd out a
        // full English shortlist on weak evidence. Domain terms can be missing
        // from the smaller English trie, but present in the code-switch lexicon.
        val borrowed = if (key.length >= 2) contentPrefixes[key.take(2)].orEmpty()
            .firstOrNull { it.length > key.length && it.startsWith(key) } else null
        if (options.isEmpty() && borrowed == null) return base
        if (key.length == 2 && expansion == null && !contextualMatch && original.size >= 3) {
            val leading = options.firstOrNull()?.let { words.roman(it) }
            // A common personal pronoun deserves a slot even alongside an
            // English content word ("mu" can introduce both music and mujhe).
            if ((leading == null || (leading.native !in dative && leading.native !in subjects)) &&
                borrowed != null && original.any { it.commitText.lowercase() in switch.contentWords }) return base
            if ((!state.active || borrowed != null) && leading?.category !in highSignal) return base
        }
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
                value == near -> "hinglish_touch"
                value == expansion -> "hinglish_expansion"
                value in context -> "hinglish_context"
                else -> "hinglish_prefix"
            }
            place(PredictionCandidate(text, text, kind, source, 250 - candidates.size, "hi-Latn-IN", "Latn"))
        }

        fun loanword(word: String) {
            val text = if (raw.firstOrNull()?.isUpperCase() == true) word.replaceFirstChar { it.titlecase() } else word
            place(PredictionCandidate(text, text, CandidateKind.COMPLETION, "code_switch_english",
                210, request.policy.languageTag, "Latn"))
        }

        // Retain clear English choices. In ambiguous two-letter starts, reserve
        // only one slot for Roman Hindi until the user provides more evidence.
        val personal = original.firstOrNull { it.kind == CandidateKind.PERSONAL }
        val keepEnglish = strongEnglish || currentEnglish ||
            (key.isNotEmpty() && personal != null) ||
            (!state.active && original.any { it.kind == CandidateKind.COMPLETION }) ||
            (key.isEmpty() && original.isNotEmpty())
        // Reserve one learned match even if the delegate ranked it second or
        // third. It occupies the existing English slot, leaving space for an
        // explicit expansion and the literal spelling when both are offered.
        if (personal != null) place(personal)
        else if (keepEnglish) original.firstOrNull()?.let(::place)
        if (!state.active && key.length == 2 && expansion == null && !contextualMatch) {
            original.getOrNull(1)?.let(::place)
        }
        if (borrowed != null && !contextualMatch && expansion == null && !currentEnglish) {
            if (state.active || original.size < 3) loanword(borrowed)
        }
        options.firstOrNull()?.let(::roman)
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
        val spatialSources = setOf("spatial_touch", "spatial_completion", "repeated_letter")
        val editSources = setOf("roman_repeat", "roman_missing", "roman_extra", "roman_swap")
        // AERIS_EXTENSION. Restrict cold light-verb backoff to actions, a
        // subset of CodeSwitchModel.contentWords. Greetings are not actions.
        val nonNouns = setOf("hello", "love", "ready", "online", "offline", "thanks", "welcome", "yes", "sorry")
        val actions = setOf(
            "check", "verify", "call", "send", "update", "share", "save", "book", "pay", "upload",
            "download", "install", "start", "stop", "fix", "help", "connect", "open", "cancel", "confirm",
            "review", "delete", "select", "click", "copy", "paste", "search", "type", "join", "test"
        )
        val highSignal = setOf<String?>("ASPECT", "AUXILIARY", "NEGATION", "PRONOUN", "QUESTION")
        val caseMarkers = setOf("को", "से", "ने", "का", "की", "के", "में", "पर")
        val pluralSubjects = setOf("आप", "तुम", "हम")
        val subjects = setOf("मैं", "तुम", "आप", "हम", "वह", "यह")
        val dative = setOf("मुझे", "तुम्हें", "उसे", "हमें", "आपको", "मुझको")
    }
}
