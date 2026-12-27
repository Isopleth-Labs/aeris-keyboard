package com.aeris.ime.session

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.transliteration.LexiconClassification
import com.aeris.engine.input.transliteration.AerisCuratedLexicon
import com.aeris.engine.input.transliteration.HindiTransliterationModel
import com.aeris.engine.prediction.DefaultPredictionEngine
import com.aeris.engine.prediction.lexicon.hindi.HindiLexiconData
import com.aeris.ime.session.HindiPreviewAlternatives.Edit
import java.text.Normalizer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HindiPreviewAlternativesTest {
    private val model = HindiTransliterationModel(useCuratedFallback = true)

    @Test fun tableIsDerivedFromDistinctVerifiedWordsOnly() {
        val data = checkNotNull(javaClass.getResourceAsStream(AerisCuratedLexicon.DEFAULT_RESOURCE))
            .use { AerisCuratedLexicon.fromBinaryStream(it) }
        val words = mutableMapOf<Pair<String, String>, MutableSet<String>>()
        fun nfc(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC)
        for (key in data.sortedKeys()) {
            val entry = data.findEntries(key).singleOrNull() ?: continue
            if (entry.confidence < 90 ||
                entry.classification != LexiconClassification.VERIFIED_UNAMBIGUOUS_BONUS) continue
            val a = nfc(model.transliteratePrefix(key))
            val b = nfc(entry.nativeText)
            if (a == b || (a + b).any { it !in '\u0900'..'\u097f' }) continue
            val left = a.commonPrefixWith(b).length
            val suffix = a.drop(left).commonSuffixWith(b.drop(left)).length
            val from = a.substring(left, a.length - suffix)
            val replacement = b.substring(left, b.length - suffix)
            if (maxOf(from.length, replacement.length) == 1) {
                words.getOrPut(from to replacement) { mutableSetOf() }.add(b)
            }
        }
        val table = words.filterValues { it.size >= 2 }.map { (pair, targets) ->
            Edit(pair.first, pair.second, targets.size)
        }.sortedWith(compareBy<Edit> { it.before }.thenBy { it.after })
        assertEquals(table, HindiPreviewAlternatives.edits)
    }

    @Test fun onlyDictionaryWordsAreOfferedWithoutChangingThePreview() = runBlocking {
        val engine = HindiRailPredictionEngine(DefaultPredictionEngine(), model)
        val policy = PredictionPolicy(true, false, false, "hi-IN")
        for ((input, expected) in mapOf("theek" to "ठीक", "dhanyavaad" to "धन्यवाद",
            "ji" to "जी", "ganga" to "गंगा")) {
            val top = model.transliterate(input).first()
            assertEquals("PLATFORM_ADAPTATION", top.source)
            val live = PredictionCandidate(top.commitText, top.commitText, CandidateKind.TRANSLITERATION,
                top.source, top.transliterationScore, "hi-IN", "Deva")
            val raw = PredictionCandidate(input, input, CandidateKind.COMPLETION, "RAW_LATIN", 1, "en", "Latn")
            val req = PredictionRequest(1, 1, 1, top.commitText, emptyList(), policy, listOf(live, raw))
            val result = engine.predict(req)
            assertEquals(input, listOf(input, top.commitText, expected), result.candidates.map { it.commitText })
            assertEquals("native_analogy", result.candidates[2].source)
            assertTrue(HindiLexiconData.getPackedLexicon().containsWord(expected))
            assertSame(live, result.candidates[1])
            assertEquals(top, model.transliterate(input).first())
            val fromNeural = req.copy(explicitCandidates = listOf(live.copy(source = "NEURAL_HYBRID"), raw))
            assertTrue(engine.predict(fromNeural).candidates.none { it.source == "native_analogy" })
        }
    }

    @Test fun guardKnownWordsAcronymsDigitsMixedScriptsAndLongInputs() {
        val index = HindiPreviewAlternatives
        assertNull(index.find("aage", "आगे", emptyList()))
        for (raw in listOf("THEEK", "tHeek", "t2eek", "tहeek", "a".repeat(19))) {
            assertNull(index.find(raw, "थीक", emptyList()))
        }
        assertNull(index.find("theek", "थीk", emptyList()))
        assertEquals("ठीक", index.find("Theek", "थीक", emptyList()))
    }
}
