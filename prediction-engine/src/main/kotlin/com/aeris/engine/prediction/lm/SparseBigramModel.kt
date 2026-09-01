package com.aeris.engine.prediction.lm

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate

class SparseBigramModel(
    private val transitions: Map<String, Array<BigramTransition>>
) {
    data class BigramTransition(
        val nextWord: String,
        val score: Int
    )

    fun predictNextWords(previousWord: String, limit: Int = 3): List<PredictionCandidate> {
        if (previousWord.isBlank()) return emptyList()
        val lower = previousWord.trim().lowercase()
        val targets = transitions[lower] ?: return emptyList()

        return targets
            .take(limit)
            .map { transition ->
                PredictionCandidate(
                    displayText = transition.nextWord,
                    commitText = transition.nextWord,
                    kind = CandidateKind.NEXT_WORD,
                    source = "bigram_lm",
                    score = transition.score,
                    languageTag = "en",
                    replacementSpanLength = 0
                )
            }
    }

    companion object {
        fun createDefaultEnglishModel(): SparseBigramModel {
            val map = mapOf(
                "how" to arrayOf(
                    BigramTransition("are", 250),
                    BigramTransition("is", 220),
                    BigramTransition("can", 180)
                ),
                "how are" to arrayOf(
                    BigramTransition("you", 255),
                    BigramTransition("things", 190)
                ),
                "are" to arrayOf(
                    BigramTransition("you", 250),
                    BigramTransition("we", 200),
                    BigramTransition("they", 180)
                ),
                "you" to arrayOf(
                    BigramTransition("are", 240),
                    BigramTransition("can", 220),
                    BigramTransition("have", 200),
                    BigramTransition("know", 190)
                ),
                "i" to arrayOf(
                    BigramTransition("am", 250),
                    BigramTransition("will", 230),
                    BigramTransition("have", 220),
                    BigramTransition("would", 200),
                    BigramTransition("think", 190),
                    BigramTransition("want", 180)
                ),
                "thank" to arrayOf(
                    BigramTransition("you", 255),
                    BigramTransition("for", 200)
                ),
                "thanks" to arrayOf(
                    BigramTransition("for", 240),
                    BigramTransition("a", 200),
                    BigramTransition("again", 180)
                ),
                "good" to arrayOf(
                    BigramTransition("morning", 240),
                    BigramTransition("night", 220),
                    BigramTransition("day", 200),
                    BigramTransition("job", 190)
                ),
                "the" to arrayOf(
                    BigramTransition("first", 220),
                    BigramTransition("best", 210),
                    BigramTransition("same", 200),
                    BigramTransition("new", 190)
                ),
                "what" to arrayOf(
                    BigramTransition("is", 240),
                    BigramTransition("are", 220),
                    BigramTransition("do", 210),
                    BigramTransition("about", 190)
                ),
                "let" to arrayOf(
                    BigramTransition("me", 250),
                    BigramTransition("us", 220)
                ),
                "see" to arrayOf(
                    BigramTransition("you", 250),
                    BigramTransition("what", 190)
                )
            )
            return SparseBigramModel(map)
        }
    }
}
