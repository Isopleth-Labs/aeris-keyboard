package com.aeris.engine.prediction.lm

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.engine.prediction.indic.IndicUnicodeNormalizer

/**
 * Bootstrap Bigram Language Model for Hindi Devanagari Script.
 *
 * Explicitly labeled as a Bootstrap Curated Model for Phase 2B.1,
 * pending large-scale statistical Indic corpus training in later phases.
 */
class BootstrapHindiBigramModel(
    private val transitions: Map<String, List<Pair<String, Int>>> = DEFAULT_BOOTSTRAP_TRANSITIONS
) {

    fun predictNextWords(previousWord: String, limit: Int = 3): List<PredictionCandidate> {
        if (previousWord.isBlank()) return emptyList()
        val normalized = IndicUnicodeNormalizer.normalizeForLookup(previousWord)

        val matches = transitions[normalized] ?: return emptyList()

        return matches
            .take(limit)
            .map { (word, freq) ->
                PredictionCandidate(
                    displayText = word,
                    commitText = word,
                    kind = CandidateKind.NEXT_WORD,
                    source = "hindi_bootstrap_bigram",
                    score = freq,
                    languageTag = "hi-IN"
                )
            }
    }

    companion object {
        val DEFAULT_BOOTSTRAP_TRANSITIONS: Map<String, List<Pair<String, Int>>> = mapOf(
            "आप" to listOf("कैसे" to 250, "हैं" to 248, "क्या" to 245, "कहाँ" to 240, "बहुत" to 235),
            "मैं" to listOf("भी" to 248, "घर" to 245, "जा" to 242, "करता" to 240, "नहीं" to 238),
            "हम" to listOf("सब" to 250, "लोग" to 245, "भी" to 240, "साथ" to 238, "करेंगे" to 235),
            "तुम" to listOf("कहाँ" to 245, "कब" to 240, "क्या" to 240, "कैसे" to 238, "हो" to 235),
            "वह" to listOf("भी" to 245, "कहाँ" to 240, "गया" to 238, "था" to 235, "है" to 230),
            "यह" to listOf("एक" to 250, "बहुत" to 248, "सही" to 245, "काम" to 240, "है" to 238),
            "भारत" to listOf("की" to 252, "का" to 250, "सरकार" to 248, "में" to 245, "देश" to 240),
            "नमस्ते" to listOf("जी" to 255, "आप" to 248, "भाई" to 240),
            "नमस्कार" to listOf("जी" to 255, "आप" to 248),
            "धन्यवाद" to listOf("जी" to 255, "आपका" to 250, "बहुत" to 245),
            "बहुत" to listOf("अच्छा" to 252, "बढ़िया" to 248, "धन्यवाद" to 245, "कम" to 240, "सुंदर" to 238),
            "क्या" to listOf("हाल" to 250, "बात" to 248, "हुआ" to 245, "आप" to 242, "है" to 240),
            "शुभ" to listOf("प्रभात" to 250, "कामनाएं" to 248, "दिन" to 245, "रात्रि" to 240),
            "सुप्रभात" to listOf("जी" to 250, "आप" to 245),
            "काम" to listOf("कर" to 250, "हो" to 248, "गया" to 245, "पर" to 240, "नहीं" to 238),
            "समय" to listOf("पर" to 250, "सीमा" to 245, "नहीं" to 240, "का" to 238, "है" to 235),
            "समाज" to listOf("का" to 250, "में" to 248, "और" to 245, "के" to 240),
            "समस्या" to listOf("का" to 250, "है" to 248, "समाधान" to 245, "नहीं" to 240),
            "भाषा" to listOf("हिंदी" to 252, "का" to 248, "और" to 245, "की" to 240, "में" to 238),
            "घर" to listOf("पर" to 250, "जा" to 248, "से" to 245, "में" to 240, "आया" to 235),
            "अच्छा" to listOf("है" to 252, "लगा" to 248, "काम" to 245, "दिन" to 240),
            "सब" to listOf("कुछ" to 252, "लोग" to 248, "ठीक" to 245, "साथ" to 240),
            "कोई" to listOf("बात" to 252, "नहीं" to 250, "समस्या" to 245, "काम" to 240),
            "कुछ" to listOf("भी" to 250, "नहीं" to 248, "काम" to 245, "नया" to 240),
            "दिन" to listOf("रात" to 250, "भर" to 248, "में" to 245, "का" to 240),
            "रात" to listOf("को" to 250, "भर" to 245, "में" to 240, "हुई" to 235),
            "पानी" to listOf("पीना" to 250, "का" to 245, "में" to 240, "भर" to 235),
            "खाना" to listOf("खाना" to 250, "बनाना" to 248, "खाया" to 245, "है" to 240),
            "दोस्त" to listOf("है" to 250, "के" to 245, "से" to 240, "को" to 238),
            "परिवार" to listOf("के" to 250, "का" to 248, "में" to 245, "साथ" to 240)
        )
    }
}
