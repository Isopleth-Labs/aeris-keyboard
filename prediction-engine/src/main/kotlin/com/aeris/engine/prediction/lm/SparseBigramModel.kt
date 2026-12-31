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
    transitions: Map<String, List<Pair<String, Int>>>,
    val languageTag: String = "hi-IN"
) {
    // Sort static transitions once. Never retain request strings or editor history.
    private val transitions = transitions.mapValues { (_, row) ->
        row.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
    }
    private val hasPhrases = transitions.keys.any { ' ' in it }

    private fun normalize(word: String): String =
        if (languageTag.startsWith("hi")) IndicUnicodeNormalizer.normalizeForLookup(word)
        else word.trim().lowercase()

    fun predictNextWords(
        previousWord: String,
        limit: Int = 3,
        allowBackoff: Boolean = false
    ): List<PredictionCandidate> {
        if (previousWord.isBlank() || limit <= 0) return emptyList()
        val row = transitions[normalize(previousWord)]
        if (row != null) return candidates(row, limit, "sparse_bigram")
        if (!allowBackoff || !languageTag.startsWith("en")) return emptyList()
        return candidates(listOf("the" to 200, "to" to 190, "and" to 180), limit, "unigram_backoff")
    }

    private fun candidates(
        row: List<Pair<String, Int>>, limit: Int, source: String
    ): List<PredictionCandidate> = row.take(limit).map { (word, score) ->
        PredictionCandidate(word, word, CandidateKind.NEXT_WORD, source, score, languageTag)
    }

    /** Match the prefix before clipping. A phrase match gets first refusal on each slot. */
    fun continuations(
        history: List<String>, prefix: String = "", limit: Int = 3
    ): List<PredictionCandidate> {
        if (history.isEmpty() || limit <= 0) return emptyList()
        val last = normalize(history.last())
        if (last.isEmpty()) return emptyList()
        val pair = if (hasPhrases && history.size >= 2) {
            transitions[normalize(history[history.lastIndex - 1]) + " " + last]
        } else null
        val single = transitions[last]
        if (pair == null && single == null) return emptyList()
        val start = normalize(prefix)
        val matches = ArrayList<PredictionCandidate>(minOf(limit, 8))
        fun append(row: List<Pair<String, Int>>?, source: String) {
            for ((word, score) in row.orEmpty()) {
                if (matches.size == limit) break
                if (word.startsWith(start) && matches.none { it.commitText == word }) {
                    matches.add(PredictionCandidate(word, word, CandidateKind.NEXT_WORD, source, score, languageTag))
                }
            }
        }
        append(pair, "phrase")
        append(single, "sparse_bigram")
        return matches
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
