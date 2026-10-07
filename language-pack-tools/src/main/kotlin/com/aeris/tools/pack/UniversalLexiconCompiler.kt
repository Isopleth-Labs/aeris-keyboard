package com.aeris.tools.pack

import com.aeris.engine.prediction.indic.IndicUnicodeNormalizer
import com.aeris.engine.prediction.lexicon.BinaryLexiconBuilder
import com.aeris.engine.prediction.lexicon.PackedBinaryLexicon
import java.security.MessageDigest

data class CompiledLexiconArtifact(
    val bytes: ByteArray,
    val wordCount: Int,
    val sha256: String
)

object UniversalLexiconCompiler {

    fun compileFromTsvLines(
        lines: List<String>,
        config: LanguagePackCompilerConfig
    ): CompiledLexiconArtifact {
        val wordFreqMap = mutableMapOf<String, Int>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split("\t", " ")
            if (parts.isNotEmpty()) {
                val rawWord = parts[0].trim()
                val freq = if (parts.size > 1) parts[1].trim().toIntOrNull() ?: 200 else 200
                if (rawWord.isNotEmpty()) {
                    val normalized = IndicUnicodeNormalizer.normalizeForLookup(rawWord)
                    if (normalized.isNotEmpty() && config.isCleanWord(normalized)) {
                        val clampedFreq = freq.coerceIn(config.minFrequency, 255)
                        // Keep highest frequency if duplicated
                        val existing = wordFreqMap[normalized] ?: 0
                        if (clampedFreq > existing) {
                            wordFreqMap[normalized] = clampedFreq
                        }
                    }
                }
            }
        }

        val sortedEntries = wordFreqMap.entries
            .sortedByDescending { it.value }
            .take(config.maxEntries)

        val builder = BinaryLexiconBuilder(version = 2)
        var wordId = 1
        for (entry in sortedEntries) {
            builder.insert(entry.key, entry.value, wordId++)
        }

        val bytes = builder.build()
        val sha256 = computeSha256(bytes)

        return CompiledLexiconArtifact(
            bytes = bytes,
            wordCount = sortedEntries.size,
            sha256 = sha256
        )
    }

    private fun computeSha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
