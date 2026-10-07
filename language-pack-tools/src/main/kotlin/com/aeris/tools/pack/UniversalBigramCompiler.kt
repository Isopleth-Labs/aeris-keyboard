package com.aeris.tools.pack

import com.aeris.engine.prediction.indic.IndicUnicodeNormalizer
import com.aeris.engine.prediction.lm.SparseBigramModel
import com.aeris.engine.prediction.token.UnicodeWordTokenizer
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest

data class CompiledBigramArtifact(
    val bytes: ByteArray,
    val contextCount: Int,
    val transitionCount: Int,
    val sha256: String
)

object UniversalBigramCompiler {

    /**
     * Compiles raw bigram pairs (e.g. from TSV: prevWord \t nextWord \t count) into a binary AERB v1 model.
     */
    fun compileFromPairLines(
        lines: List<String>,
        config: LanguagePackCompilerConfig
    ): CompiledBigramArtifact {
        val transitionCounts = mutableMapOf<String, MutableMap<String, Int>>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split("\t", " ")
            if (parts.size >= 2) {
                val prev = IndicUnicodeNormalizer.normalizeForLookup(parts[0].trim())
                val next = IndicUnicodeNormalizer.normalizeForLookup(parts[1].trim())
                val count = if (parts.size >= 3) parts[2].trim().toIntOrNull() ?: 10 else 10

                if (prev.isNotEmpty() && next.isNotEmpty() && config.isCleanWord(prev) && config.isCleanWord(next)) {
                    val nextMap = transitionCounts.getOrPut(prev) { mutableMapOf() }
                    nextMap[next] = (nextMap[next] ?: 0) + count
                }
            }
        }

        return serializeTransitions(transitionCounts, config)
    }

    /**
     * Extracts and compiles bigrams directly from natural text sentences/corpus.
     * Implements: source corpus -> tokenizer -> normalization -> filtering -> counting -> thresholding -> compile.
     */
    fun compileFromSentences(
        sentences: List<String>,
        config: LanguagePackCompilerConfig
    ): CompiledBigramArtifact {
        val transitionCounts = mutableMapOf<String, MutableMap<String, Int>>()

        for (sentence in sentences) {
            val trimmed = sentence.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue

            val tokens = UnicodeWordTokenizer.tokenize(trimmed)
            var prevWord: String? = null

            for (token in tokens) {
                // If sentence boundary, reset previous word
                if (token.type == com.aeris.engine.prediction.indic.IndicTokenType.DEVANAGARI_PUNCTUATION ||
                    token.text in listOf(".", "!", "?")
                ) {
                    prevWord = null
                    continue
                }

                if (token.type == com.aeris.engine.prediction.indic.IndicTokenType.DEVANAGARI_WORD) {
                    val currentWord = IndicUnicodeNormalizer.normalizeForLookup(token.text)
                    if (config.isCleanWord(currentWord)) {
                        if (prevWord != null) {
                            val nextMap = transitionCounts.getOrPut(prevWord) { mutableMapOf() }
                            nextMap[currentWord] = (nextMap[currentWord] ?: 0) + 1
                        }
                        prevWord = currentWord
                    } else {
                        prevWord = null
                    }
                }
            }
        }

        return serializeTransitions(transitionCounts, config)
    }

    private fun serializeTransitions(
        transitionCounts: Map<String, Map<String, Int>>,
        config: LanguagePackCompilerConfig
    ): CompiledBigramArtifact {
        // Filter by minBigramCount, sort, and cap at maxBigramNextWordsPerWord
        val filteredTransitions = mutableMapOf<String, List<Pair<String, Int>>>()

        for ((prev, nextMap) in transitionCounts) {
            val validNexts = nextMap.entries
                .filter { it.value >= config.minBigramCount }
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(config.maxBigramNextWordsPerWord)
                .map { it.key to it.value.coerceIn(1, 255) }

            if (validNexts.isNotEmpty()) {
                filteredTransitions[prev] = validNexts
            }
        }

        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)

        dos.writeInt(SparseBigramModel.MAGIC)
        dos.writeShort(SparseBigramModel.FORMAT_VERSION.toInt())
        dos.writeInt(filteredTransitions.size)

        var totalTransitions = 0
        // Deterministic ordering of previous words
        for (prevWord in filteredTransitions.keys.sorted()) {
            val nextList = filteredTransitions.getValue(prevWord)
            dos.writeUTF(prevWord)
            dos.writeShort(nextList.size)
            for ((nextWord, score) in nextList) {
                dos.writeUTF(nextWord)
                dos.writeShort(score)
                totalTransitions++
            }
        }

        dos.flush()
        val bytes = baos.toByteArray()
        val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        return CompiledBigramArtifact(
            bytes = bytes,
            contextCount = filteredTransitions.size,
            transitionCount = totalTransitions,
            sha256 = sha256
        )
    }
}
