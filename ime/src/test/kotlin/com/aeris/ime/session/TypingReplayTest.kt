package com.aeris.ime.session

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.engine.input.transliteration.HindiTransliterationModel
import com.aeris.engine.input.transliteration.MultilingualTransliterationEngine
import com.aeris.core.model.transliteration.TransliterationRequest
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.engine.prediction.DefaultPredictionEngine
import com.aeris.engine.prediction.PredictionEngine
import com.aeris.engine.prediction.lexicon.EnglishLexiconPipeline
import com.aeris.engine.prediction.model.EnglishPredictionModel
import com.aeris.engine.prediction.model.HindiPredictionModel
import com.aeris.engine.prediction.lexicon.hindi.HindiLexiconData
import com.aeris.engine.prediction.lm.HindiBigramData
import com.aeris.engine.prediction.indic.IndicUnicodeNormalizer
import com.aeris.engine.prediction.indic.IndicTokenType
import com.aeris.engine.prediction.lexicon.PackedBinaryLexicon
import com.aeris.engine.prediction.token.UnicodeWordTokenizer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.text.Normalizer

/**
 * A repeatable developer diagnostic. Only bundled fixtures, no editor, user
 * history or network. The sentence set is not an independent blind corpus.
 */
class TypingReplayTest {
    private val whitespace = Regex("\\s+")
    private val policy = PredictionPolicy(true, false, false, "hi-IN")

    private class Counts {
        var tokens = 0
        var shown = 0
        var visible = 0
        var native = 0
        var nativeShown = 0
        var nativeVisible = 0
        var literal = 0
        var analogyOffered = 0
        var analogyCorrect = 0
        val elapsedUs = mutableListOf<Long>()

        fun report(variant: String) {
            elapsedUs.sort()
            println("Aeris replay $variant tokens=$tokens preview=$shown visible=$visible native=$native " +
                "nativePreview=$nativeShown nativeVisible=$nativeVisible literal=$literal " +
                "analogyOffered=$analogyOffered analogyCorrect=$analogyCorrect " +
                "hostMedianUs=" + elapsedUs[elapsedUs.size / 2] + " hostP95Us=" + elapsedUs[elapsedUs.size * 95 / 100])
        }
    }

    private fun nfc(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC)
    private suspend fun runSentence(
        inputs: List<String>, targets: List<String>, model: HindiTransliterationModel,
        rail: PredictionEngine, keepRoman: Boolean, counts: Counts
    ) {
        val history = mutableListOf<String>()
        for ((i, raw) in inputs.withIndex()) {
            val start = System.nanoTime()
            val ranked = model.transliterate(raw, history)
            val shown = ranked.firstOrNull()?.commitText ?: model.transliteratePrefix(raw)
            val explicit = ranked.map {
                PredictionCandidate(it.commitText, it.commitText, CandidateKind.TRANSLITERATION,
                    it.source, it.transliterationScore, "hi-IN", "Deva")
            }.toMutableList()
            if (keepRoman && explicit.none { it.commitText == raw }) {
                explicit.add(PredictionCandidate(raw, raw, CandidateKind.COMPLETION, "RAW_LATIN", 100, "en", "Latn"))
            }
            val request = PredictionRequest(1, i.toLong(), i.toLong(), shown, history.toList(), policy, explicit)
            val result = rail.predict(request)
            counts.elapsedUs.add((System.nanoTime() - start) / 1000)

            // No reference script or previous correct word enters the request.
            history.add(shown)
            if (history.size > 5) history.removeAt(0)
            val target = nfc(targets[i])
            val visible = result.candidates.map { nfc(it.commitText) }
            assertTrue(visible.size <= 3)
            counts.tokens++
            if (nfc(shown) == target) counts.shown++
            if (target in visible) counts.visible++
            if (nfc(raw) in visible) counts.literal++
            result.candidates.firstOrNull { it.source == "native_analogy" }?.let {
                counts.analogyOffered++
                if (nfc(it.commitText) == target) counts.analogyCorrect++
            }
            if (target.any { it in '\u0900'..'\u097F' }) {
                counts.native++
                if (nfc(shown) == target) counts.nativeShown++
                if (target in visible) counts.nativeVisible++
            }
        }
    }

    @Test fun compareOfflinePreviewsAndVisibleChoices() = runBlocking {
        val path = "input-engine/src/test/resources/com/aeris/engine/input/transliteration/hi_sentence_benchmark.tsv"
        val fixture = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, path) }.first { it.isFile }
        val rows = fixture.readLines().drop(1).filter { it.isNotBlank() }
        assertEquals(200, rows.size)
        val baseline = HindiTransliterationModel()
        val updated = HindiTransliterationModel(useCuratedFallback = true)
        val delegate = DefaultPredictionEngine()
        val bridge = HindiRailPredictionEngine(delegate, updated)
        val before = Counts()
        val after = Counts()
        for ((index, line) in rows.withIndex()) {
            val fields = line.split('\t')
            val roman = fields[2].trim().split(whitespace)
            val native = fields[3].trim().split(whitespace)
            assertEquals(roman.size, native.size)
            // Alternate order. These are host diagnostics, never a frame-time gate.
            if (index % 2 == 0) runSentence(roman, native, baseline, delegate, false, before)
            runSentence(roman, native, updated, bridge, true, after)
            if (index % 2 != 0) runSentence(roman, native, baseline, delegate, false, before)
        }
        before.report("reference")
        after.report("updated")
        assertEquals(843, after.tokens)
        assertEquals(after.tokens, after.literal)
        assertTrue(after.nativeShown >= before.nativeShown)
        assertTrue(after.nativeVisible >= before.nativeVisible)
    }

    @Test fun compareSynchronousCharacterWork() {
        val fixture = "input-engine/src/test/resources/com/aeris/engine/input/transliteration/hi_sentence_benchmark.tsv"
        val words = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, fixture) }.first { it.isFile }.readLines().drop(1)
            .flatMap { it.split('\t')[2].trim().split(whitespace) }
        val ref = MultilingualTransliterationEngine(listOf(HindiTransliterationModel()))
        val current = MultilingualTransliterationEngine(listOf(HindiTransliterationModel(useCuratedFallback = true)))
        val before = ArrayList<Long>()
        val after = ArrayList<Long>()
        fun replay(word: String, engine: MultilingualTransliterationEngine, reuse: Boolean, times: MutableList<Long>) {
            engine.resetEmptyState()
            for ((i, letter) in word.withIndex()) {
                val step = TransliterationRequest(1, i.toLong(), i.toLong(), TransliterationLanguage.HINDI,
                    engine.rawLatinInput + letter)
                val start = System.nanoTime()
                val result = engine.evaluateRequest(step)
                if (reuse) check(engine.adoptCharacter(letter, result))
                else engine.onCharacterInput(letter)
                times.add(System.nanoTime() - start)
            }
            assertEquals(word, engine.rawLatinInput)
        }
        // Both sides share the optimized reader and lazy fallback. This isolates
        // the old double evaluation versus adoption with curated misses enabled.
        for (round in 0..2) {
            if (round == 1) {
                before.clear()
                after.clear()
            }
            for ((i, word) in words.withIndex()) {
                if ((i + round) % 2 == 0) replay(word, ref, false, before)
                replay(word, current, true, after)
                if ((i + round) % 2 != 0) replay(word, ref, false, before)
            }
        }
        before.sort()
        after.sort()
        val n = after.size
        assertEquals(before.size, n)
        println("Aeris replay character samples=$n referenceMedianNs=" + before[n / 2] +
            " updatedMedianNs=" + after[n / 2] + " referenceP95Ns=" + before[n * 95 / 100] +
            " updatedP95Ns=" + after[n * 95 / 100])
    }

    @Test fun independentHindiPrefixReplay() {
        val path = "prediction-engine/src/test/resources/com/aeris/engine/prediction/quality/hindi_independent_held_out_corpus.txt"
        val fixture = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, path) }.first { it.isFile }
        val model = HindiPredictionModel()
        val lexicon = HindiLexiconData.getPackedLexicon()
        val bigrams = HindiBigramData.getBigramModel()
        var trials = 0
        var firstBefore = 0
        var firstAfter = 0
        var visibleBefore = 0
        var visibleAfter = 0
        for (line in fixture.readLines()) {
            if (line.isBlank() || line.trimStart().startsWith("#")) continue
            val words = UnicodeWordTokenizer.tokenize(line)
                .filter { it.type == IndicTokenType.DEVANAGARI_WORD }
                .map { IndicUnicodeNormalizer.normalizeForLookup(it.text) }
            for ((previous, target) in words.zipWithNext()) {
                if (target.length < 2 || !IndicUnicodeNormalizer.isDevanagariBase(target.first())) continue
                val prefix = target.take(1)
                // Reproduce the original top-six shortlist and flat context bonus.
                val next = bigrams.predictNextWords(previous, limit = 5).map { it.commitText }
                val prior = lexicon.findTopCompletions(prefix, 6)
                    .sortedWith(compareByDescending<PackedBinaryLexicon.WordEntry> {
                        it.frequency + (if (it.word == prefix) 30 else 0) + (if (it.word in next) 40 else 0)
                    }.thenBy { it.word }).take(3).map { nfc(it.word) }
                val updated = model.predictCompletions(prefix, listOf(previous), policy, 6).take(3).map { it.commitText }
                trials++
                if (prior.firstOrNull() == target) firstBefore++
                if (updated.firstOrNull() == target) firstAfter++
                if (target in prior) visibleBefore++
                if (target in updated) visibleAfter++
            }
        }
        println("Aeris replay prefix trials=$trials oldFirst=$firstBefore newFirst=$firstAfter " +
            "oldVisible=$visibleBefore newVisible=$visibleAfter")
        assertTrue(trials > 0)
    }

    /**
     * Latin QWERTY only. Replay the same already typed Roman words on both
     * paths, with no personal learning. Neither side sees a target script.
     * A hit must be the exact case-folded spelling before its last letter.
     */
    @Test fun measureRomanHinglishBeforeTheFinalLetter() = runBlocking {
        val path = "input-engine/src/test/resources/com/aeris/engine/input/transliteration/hi_sentence_benchmark.tsv"
        val rows = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, path) }.first { it.isFile }.readLines().drop(1).filter { it.isNotBlank() }
        val baseline = DefaultPredictionEngine()
        val model = HindiTransliterationModel(useCuratedFallback = true)
        val rail = HindiRailPredictionEngine(baseline, model)
        rail.prepareRoman()
        class Stats {
            var trials = 0
            var prior = 0
            var now = 0
            var oldEmpty = 0
            var newEmpty = 0
            var lost = 0
            var oldTop = 0
            var newTop = 0
            fun track(expected: String, a: List<String>, b: List<String>) {
                trials++
                if (a.isEmpty()) oldEmpty++
                if (b.isEmpty()) newEmpty++
                if (expected in a) prior++
                if (expected in b) now++
                if (expected in a && expected !in b) lost++
                if (expected == a.firstOrNull()) oldTop++
                if (expected == b.firstOrNull()) newTop++
            }
            fun log(label: String) {
                println("Aeris replay $label trials=$trials oldHits=$prior hits=$now oldEmpty=$oldEmpty " +
                    "empty=$newEmpty oldTop=$oldTop top=$newTop lost=$lost")
            }
        }
        val prefix = Stats()
        val next = Stats()
        val english = Stats()
        val partial = Stats()
        val times = ArrayList<Long>()
        var seq = 0L
        for (line in rows) {
            val fields = line.split('\t')
            val inputs = fields[2].trim().split(whitespace)
            val targets = fields[3].trim().split(whitespace)
            val history = mutableListOf<String>()
            for ((i, word) in inputs.withIndex()) {
                val expected = word.lowercase()
                for (j in 0 until word.length) {
                    if (j == 0 && history.isEmpty()) continue
                    seq++
                    val request = PredictionRequest(1, seq, seq, word.take(j), history.takeLast(5),
                        PredictionPolicy(languageTag = "en-US", learningAllowed = false))
                    val a = baseline.predict(request).candidates.map { it.commitText.lowercase() }
                    val start = System.nanoTime()
                    val predicted = rail.predict(request)
                    times.add(System.nanoTime() - start)
                    val b = predicted.candidates.map { it.commitText.lowercase() }
                    val isHindi = targets[i].any { it in '\u0900'..'\u097f' }
                    if (isHindi && j == 0) next.track(expected, a, b)
                    if (isHindi && j > 0) partial.track(expected, a, b)
                    if (j == 2) (if (isHindi) prefix else english).track(expected, a, b)
                }
                history.add(word)
            }
        }
        prefix.log("romanTwo")
        next.log("romanNext")
        english.log("mixedEnglish")
        partial.log("romanAll")
        times.sort()
        println("Aeris replay romanTime samples=" + times.size + " keys=" +
            HinglishIndex(model).spellingCount + " medianNs=" + times[times.size / 2] +
            " p95Ns=" + times[times.size * 95 / 100])
        // Independent vocabulary diagnostic. Only the Roman spelling column
        // is read. One vote per distinct spelling and no previous-word hints.
        val vocabularyFile = "language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv"
        val vocabulary = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, vocabularyFile) }.first { it.isFile }
            .readLines().filterNot { it.startsWith("#") }.map { it.substringBefore('\t').lowercase() }
            .filter { it.length in 4..24 && it.all { ch -> ch in 'a'..'z' } }.distinct()
        val unfinished = Stats()
        for (expected in vocabulary) {
            seq++
            val request = PredictionRequest(1, seq, seq, expected.dropLast(1), emptyList(),
                PredictionPolicy(languageTag = "en-US", learningAllowed = false))
            val before = baseline.predict(request).candidates.map { it.commitText.lowercase() }
            val after = rail.predict(request).candidates.map { it.commitText.lowercase() }
            unfinished.track(expected, before, after)
        }
        unfinished.log("romanWord")
        assertTrue(unfinished.now > unfinished.prior)
        assertTrue(english.now >= english.prior)
        assertTrue(prefix.now > prefix.prior)
        assertTrue(prefix.newEmpty < prefix.oldEmpty)
        assertTrue(next.now > next.prior)
        assertTrue(next.newEmpty < next.oldEmpty)
        assertTrue(partial.newEmpty < partial.oldEmpty)
        assertEquals(0, rail.personalVocabularySize)
    }

    @Test fun syntheticEnglishEdits() {
        val model = EnglishPredictionModel()
        val words = EnglishLexiconPipeline.RawVocabulary.map { it.first.lowercase() }
            .filter { it.length in 5..10 && it.all { c -> c in 'a'..'z' } }.distinct().sorted()
        var edits = 0
        var before = 0
        var after = 0
        for (word in words) {
            val i = word.length / 2
            val swapped = word.replaceRange(i, i + 2, word.substring(i, i + 2).reversed())
            for (mistake in listOf(word.removeRange(i, i + 1), word.replaceRange(i, i, "x"), swapped)) {
                if (mistake == word) continue
                edits++
                val choices = model.predictCompletions(mistake, emptyList(), PredictionPolicy.Default).take(3)
                // In this isolated no-context, no-touch case the fallback only
                // runs when the original model has zero results.
                if (choices.any { it.commitText == word && it.source != "typing_edit" }) before++
                if (choices.any { it.commitText == word }) after++
            }
        }
        println("Aeris replay english words=" + words.size + " edits=$edits reference=$before updated=$after")
        assertTrue(edits > 0)
        assertTrue(after > before)
    }
}
