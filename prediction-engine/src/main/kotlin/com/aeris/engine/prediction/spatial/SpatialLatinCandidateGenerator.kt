package com.aeris.engine.prediction.spatial

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionLanguage
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.touch.TouchObservation
import com.aeris.engine.prediction.lexicon.PackedBinaryLexicon
import com.aeris.engine.prediction.lm.SparseBigramModel

/**
 * Fast Track F2.8 — Sequence-Level Spatial Latin Typo Recovery Engine.
 *
 * Infers intended English tokens by combining bounded spatial touch probability sequences
 * with the Packed Binary Lexicon and Sparse Bigram Model.
 *
 * Invariants:
 * 1. Substitutions use the supplied Top-K. Repeated-letter recovery checks at most six positions.
 * 2. Deterministic scoring: Lexicon Frequency - (Spatial Cost * Scale) + Bigram Context Boost.
 * 3. Does not alter raw physical touch visual feedback.
 * 4. All lookups use the local packed lexicon.
 */
class SpatialLatinCandidateGenerator(
    private val lexicon: PackedBinaryLexicon,
    private val bigramModel: SparseBigramModel? = null,
    private val maxSingleTouchSpatialCost: Float = 3.0f,
    private val maxDoubleTouchSpatialCost: Float = 4.2f,
    private val spatialCostMultiplier: Float = 20.0f
) {

    /**
     * Generate spatial candidate alternatives for an active composing Latin prefix.
     *
     * @param prefix Composing literal string currently in the buffer.
     * @param touchSequence Bounded sequence of physical touch observations.
     * @param precedingWords Preceding committed words in the sentence for bigram context.
     * @param policy Active prediction policy.
     * @param limit Maximum number of spatial candidates to return (default 3).
     */
    fun generateCandidates(
        prefix: String,
        touchSequence: List<TouchObservation>,
        precedingWords: List<String>,
        policy: PredictionPolicy,
        limit: Int = 3
    ): List<PredictionCandidate> {
        if (!policy.predictionsAllowed || prefix.length < 2 || touchSequence.isEmpty()) {
            return emptyList()
        }

        val rawLower = prefix.lowercase()
        val alignedTouches = touchSequence.takeLast(rawLower.length)
        if (alignedTouches.isEmpty()) return emptyList()

        // Map touches to candidate key alternatives per character position
        data class AltCandidate(val pos: Int, val char: Char, val spatialCost: Float)
        val candidateAlts = mutableListOf<AltCandidate>()

        val offset = rawLower.length - alignedTouches.size
        for (i in alignedTouches.indices) {
            val charPos = offset + i
            val obs = alignedTouches[i]
            for (candidate in obs.evidence.candidateKeys) {
                // The physical owner stays first. Other keys may tie it or have a
                // higher likelihood, both represented by zero cost after clamping.
                if (candidate.key.id != obs.evidence.primaryKey.id &&
                    candidate.spatialCost in 0f..maxSingleTouchSpatialCost
                ) {
                    val label = candidate.key.commitText ?: candidate.key.primaryLabel
                    val altChar = label.lowercase().firstOrNull()
                    if (altChar != null && altChar.isLetter() && altChar != rawLower[charPos]) {
                        candidateAlts.add(AltCandidate(charPos, altChar, candidate.spatialCost))
                    }
                }
            }
        }

        // A missed second strike leaves no alternate touch to substitute.
        // Offer exact dictionary matches only, never change the committed token.
        val checkRepeat = policy.predictionLanguage == PredictionLanguage.ENGLISH &&
            policy.correctionsAllowed && rawLower.length in 3..6 &&
            rawLower.length == touchSequence.size && rawLower.all { it in 'a'..'z' } &&
            alignedTouches.indices.all { i ->
                alignedTouches[i].evidence.primaryLabel.equals(rawLower[i].toString(), ignoreCase = true)
            } && !lexicon.containsWord(rawLower)
        if (candidateAlts.isEmpty() && !checkRepeat) return emptyList()

        val lastPrecedingWord = precedingWords.lastOrNull()?.trim()?.lowercase()
        val hypotheses = mutableMapOf<String, Float>() // word -> totalSpatialCost

        // 1. Single-substitution spatial hypotheses
        for (alt in candidateAlts) {
            val sb = StringBuilder(rawLower)
            sb.setCharAt(alt.pos, alt.char)
            val hyp = sb.toString()
            if (hyp != rawLower) {
                hypotheses[hyp] = alt.spatialCost
            }
        }

        // 2. Double-substitution spatial hypotheses (only if prefix length >= 4 and pool has capacity)
        if (rawLower.length >= 4 && candidateAlts.size >= 2) {
            for (i in 0 until candidateAlts.size - 1) {
                for (j in i + 1 until candidateAlts.size) {
                    val a1 = candidateAlts[i]
                    val a2 = candidateAlts[j]
                    if (a1.pos != a2.pos) {
                        val combinedCost = a1.spatialCost + a2.spatialCost
                        if (combinedCost <= maxDoubleTouchSpatialCost) {
                            val sb = StringBuilder(rawLower)
                            sb.setCharAt(a1.pos, a1.char)
                            sb.setCharAt(a2.pos, a2.char)
                            val hyp = sb.toString()
                            if (hyp != rawLower && (!hypotheses.containsKey(hyp) || combinedCost < hypotheses[hyp]!!)) {
                                hypotheses[hyp] = combinedCost
                            }
                        }
                    }
                }
            }
        }

        if (checkRepeat) {
            for (i in rawLower.indices) {
                val letter = rawLower[i]
                if (rawLower.getOrNull(i - 1) == letter || rawLower.getOrNull(i + 1) == letter) continue
                val doubled = rawLower.replaceRange(i, i, letter.toString())
                if (lexicon.containsWord(doubled)) hypotheses[doubled] = maxSingleTouchSpatialCost
            }
        }

        if (hypotheses.isEmpty()) return emptyList()

        // 3. Evaluate hypotheses against the Packed Binary Lexicon
        val candidateMap = mutableMapOf<String, PredictionCandidate>()

        for ((hypWord, spatialCost) in hypotheses) {
            val isExactWord = lexicon.containsWord(hypWord)
            val topCompletions = if (!isExactWord && hypWord.length >= 3) {
                lexicon.findTopCompletions(hypWord, limit = 2)
            } else emptyList()

            if (isExactWord) {
                val freq = lexicon.getWordFrequency(hypWord).coerceAtLeast(10)
                var score = (freq - (spatialCost * spatialCostMultiplier).toInt()).coerceAtLeast(1)

                // Bigram context boost if this word follows the preceding word
                if (!lastPrecedingWord.isNullOrBlank() && bigramModel != null) {
                    val bigramHits = bigramModel.predictNextWords(lastPrecedingWord, limit = 5)
                    if (bigramHits.any { it.commitText.equals(hypWord, ignoreCase = true) }) {
                        score += 50
                    }
                }

                // High priority typo recovery score offset (ensures spatial recovery surfaces in top-3)
                val finalScore = (score + 180).coerceAtLeast(100)

                val formatted = formatCasing(hypWord, prefix)
                candidateMap[hypWord] = PredictionCandidate(
                    displayText = formatted,
                    commitText = formatted,
                    kind = CandidateKind.CORRECTION,
                    source = if (hypWord.length > rawLower.length) "repeated_letter" else "spatial_touch",
                    score = finalScore,
                    languageTag = policy.languageTag
                )
            } else {
                for (entry in topCompletions) {
                    val freq = entry.frequency
                    var score = (freq - (spatialCost * spatialCostMultiplier).toInt()).coerceAtLeast(1)
                    if (!lastPrecedingWord.isNullOrBlank() && bigramModel != null) {
                        val bigramHits = bigramModel.predictNextWords(lastPrecedingWord, limit = 5)
                        if (bigramHits.any { it.commitText.equals(entry.word, ignoreCase = true) }) {
                            score += 40
                        }
                    }
                    val finalScore = (score + 120).coerceAtLeast(50)
                    val formatted = formatCasing(entry.word, prefix)
                    if (!candidateMap.containsKey(entry.word.lowercase())) {
                        candidateMap[entry.word.lowercase()] = PredictionCandidate(
                            displayText = formatted,
                            commitText = formatted,
                            kind = CandidateKind.COMPLETION,
                            source = "spatial_completion",
                            score = finalScore,
                            languageTag = policy.languageTag
                        )
                    }
                }
            }
        }

        return candidateMap.values
            .sortedWith(
                compareByDescending<PredictionCandidate> { it.score }
                    .thenBy { it.displayText }
            )
            .take(limit)
    }

    private fun formatCasing(candidate: String, rawPrefix: String): String {
        if (rawPrefix.isEmpty()) return candidate
        val isAllUpper = rawPrefix.all { it.isUpperCase() } && rawPrefix.length > 1
        val isTitleCase = rawPrefix.first().isUpperCase()

        return when {
            isAllUpper -> candidate.uppercase()
            isTitleCase -> candidate.replaceFirstChar { it.uppercase() }
            else -> candidate.lowercase()
        }
    }
}
