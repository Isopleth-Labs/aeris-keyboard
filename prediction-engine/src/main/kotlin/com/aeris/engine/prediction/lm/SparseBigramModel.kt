package com.aeris.engine.prediction.lm

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.engine.prediction.indic.IndicUnicodeNormalizer
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.InputStream

/**
 * High-performance, deterministic Sparse Bigram Language Model for Aeris.
 *
 * Implements strict previous-word conditioning:
 * previous completed token -> next-word candidate list
 *
 * Ranking is strictly deterministic:
 * Ordered descending by bigram transition score, tie-break by Unicode code points.
 */
class SparseBigramModel(
    private val transitions: Map<String, List<Pair<String, Int>>>,
    val languageTag: String = "hi-IN"
) {

    fun predictNextWords(
        previousWord: String,
        limit: Int = 3,
        allowBackoff: Boolean = false
    ): List<PredictionCandidate> {
        if (previousWord.isBlank()) return emptyList()
        val normalized = if (languageTag.startsWith("hi")) {
            IndicUnicodeNormalizer.normalizeForLookup(previousWord)
        } else {
            previousWord.trim().lowercase()
        }

        val hasDirectMatch = transitions.containsKey(normalized)
        val matches = transitions[normalized] ?: if (allowBackoff && languageTag.startsWith("en")) {
            listOf("the" to 200, "to" to 190, "and" to 180)
        } else {
            return emptyList()
        }

        val sourceTag = if (hasDirectMatch) "sparse_bigram" else "unigram_backoff"

        return matches
            .sortedWith(
                compareByDescending<Pair<String, Int>> { it.second }
                    .thenBy { it.first }
            )
            .take(limit)
            .map { (word, freq) ->
                PredictionCandidate(
                    displayText = word,
                    commitText = word,
                    kind = CandidateKind.NEXT_WORD,
                    source = sourceTag,
                    score = freq,
                    languageTag = languageTag
                )
            }
    }

    val uniqueContextCount: Int get() = transitions.size
    val totalTransitionCount: Int get() = transitions.values.sumOf { it.size }
    val contexts: Set<String> get() = transitions.keys

    companion object {
        const val MAGIC = 0x41455242 // "AERB" (Aeris Bigram)
        const val FORMAT_VERSION: Short = 1

        /**
         * Decodes a binary compiled bigram model (AERB v1).
         */
        fun fromBinaryStream(inputStream: InputStream, languageTag: String = "hi-IN"): SparseBigramModel {
            val dis = DataInputStream(inputStream)
            val magic = dis.readInt()
            require(magic == MAGIC) { "Invalid AERB magic header: 0x%08X".format(magic) }

            val version = dis.readShort()
            require(version == FORMAT_VERSION) { "Unsupported AERB version: $version" }

            val contextCount = dis.readInt()
            val map = HashMap<String, List<Pair<String, Int>>>(contextCount)

            for (i in 0 until contextCount) {
                val prevWord = dis.readUTF()
                val transitionCount = dis.readShort().toInt() and 0xFFFF
                val nextList = ArrayList<Pair<String, Int>>(transitionCount)

                for (j in 0 until transitionCount) {
                    val nextWord = dis.readUTF()
                    val freq = dis.readShort().toInt() and 0xFFFF
                    nextList.add(nextWord to freq)
                }
                map[prevWord] = nextList
            }

            return SparseBigramModel(map, languageTag)
        }

        fun fromByteArray(bytes: ByteArray, languageTag: String = "hi-IN"): SparseBigramModel {
            return fromBinaryStream(ByteArrayInputStream(bytes), languageTag)
        }

        /**
         * Retains full parity for baseline English prediction.
         */
        fun createDefaultEnglishModel(): SparseBigramModel {
            val map = mapOf(
                "how" to listOf("are" to 250, "is" to 220, "can" to 180),
                "how are" to listOf("you" to 255, "things" to 190),
                "are" to listOf("you" to 250, "we" to 200, "they" to 180),
                "you" to listOf("are" to 240, "can" to 220, "have" to 200, "know" to 190),
                "i" to listOf("am" to 250, "will" to 230, "have" to 220, "would" to 200, "think" to 190, "want" to 180),
                "am" to listOf("not" to 250, "doing" to 220, "going" to 200),
                "thank" to listOf("you" to 255, "for" to 200),
                "thanks" to listOf("for" to 240, "a" to 200, "again" to 180),
                "good" to listOf("morning" to 240, "night" to 220, "day" to 200, "job" to 190),
                "the" to listOf("first" to 220, "best" to 210, "same" to 200, "new" to 190),
                "what" to listOf("is" to 240, "are" to 220, "do" to 210, "about" to 190),
                "let" to listOf("me" to 250, "us" to 220),
                "see" to listOf("you" to 250, "what" to 190),
                "would" to listOf("you" to 250, "be" to 220),
                "can" to listOf("you" to 250, "i" to 220),
                "could" to listOf("you" to 250, "be" to 220),
                "please" to listOf("let" to 250, "find" to 220),
                "sounds" to listOf("good" to 250, "great" to 220),
                "look" to listOf("forward" to 250, "at" to 220),
                "nice" to listOf("to" to 250, "work" to 220),
                "great" to listOf("job" to 250, "work" to 220),
                "it" to listOf("is" to 250, "was" to 220),
                "that" to listOf("is" to 250, "was" to 220),
                "we" to listOf("are" to 250, "have" to 220),
                "they" to listOf("are" to 250, "have" to 220),
                "no" to listOf("problem" to 250, "worries" to 220),
                "have" to listOf("a" to 250, "been" to 220),
                "in" to listOf("the" to 250, "a" to 220),
                "on" to listOf("the" to 250, "a" to 220),
                "at" to listOf("the" to 250, "all" to 220),
                "to" to listOf("the" to 250, "be" to 220),
                "for" to listOf("the" to 250, "you" to 220),
                "with" to listOf("the" to 250, "you" to 220)
            )
            return SparseBigramModel(map, languageTag = "en")
        }
    }
}
