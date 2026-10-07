package com.aeris.engine.prediction.autocorrect

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.engine.prediction.lexicon.PackedBinaryLexicon

data class AutocorrectCandidate(
    val original: String,
    val correction: String,
    val confidence: Int,
    val source: String
)

class AutocorrectEngine(
    private val lexicon: PackedBinaryLexicon,
    private val confidenceThreshold: Int = 80
) {

    /**
     * Finds a high-confidence autocorrect replacement for a finished word token upon separator commit.
     * Conservative rule: Prioritize precision. False corrections are more damaging than missed corrections.
     */
    fun evaluateWordCommit(
        token: String,
        policy: PredictionPolicy = PredictionPolicy.Default
    ): AutocorrectCandidate? {
        if (!policy.correctionsAllowed || token.length < 2) return null

        // 1. Safety Guard: Never autocorrect tokens with digits, URLs, emails, or symbols
        if (token.any { it.isDigit() || it in listOf('@', '.', '/', '_', '-', ':', '#', '+', '%', '&', '?', '!', '\\', '$', '=') }) {
            return null
        }

        // 2. Safety Guard: Never autocorrect all-uppercase acronyms (e.g. API, SQL, URL, HTML, CPU, ASAP, FYI)
        if (token.length >= 2 && token.all { it.isUpperCase() }) {
            return null
        }

        // 3. Safety Guard: Never autocorrect mixed camelCase identifiers (e.g. userName, myFunction)
        if (token.drop(1).any { it.isUpperCase() } && !token.all { it.isUpperCase() }) {
            return null
        }

        val lower = token.lowercase()

        // 4. Safety Guard: If it's a known valid word in the lexicon and NOT in known corrections, NEVER alter
        if (lexicon.containsWord(lower) && !KnownCorrectionTable.containsCorrection(lower)) {
            return null
        }

        // 5. Check KnownCorrectionTable (Highest confidence bootstrap)
        val knownCorrection = KnownCorrectionTable.findCorrection(token)
        if (knownCorrection != null && knownCorrection != token) {
            return AutocorrectCandidate(
                original = token,
                correction = knownCorrection,
                confidence = 95,
                source = "known_correction_table"
            )
        }

        return null
    }

    /**
     * Generates a CorrectionCandidate for the suggestion rail if a high-confidence correction is available.
     */
    fun generateCorrectionCandidate(
        prefix: String,
        policy: PredictionPolicy = PredictionPolicy.Default
    ): PredictionCandidate? {
        if (!policy.correctionsAllowed || prefix.length < 2) return null

        val candidate = evaluateWordCommit(prefix, policy) ?: return null
        if (candidate.confidence < confidenceThreshold) return null

        return PredictionCandidate(
            displayText = candidate.correction,
            commitText = candidate.correction,
            kind = CandidateKind.CORRECTION,
            source = candidate.source,
            score = 250, // High ranking priority
            languageTag = policy.languageTag
        )
    }
}
