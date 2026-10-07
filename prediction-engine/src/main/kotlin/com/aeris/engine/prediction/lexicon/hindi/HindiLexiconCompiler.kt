package com.aeris.engine.prediction.lexicon.hindi

import com.aeris.engine.prediction.indic.IndicUnicodeNormalizer
import com.aeris.engine.prediction.lexicon.BinaryLexiconBuilder
import com.aeris.engine.prediction.lexicon.LexiconProvenance
import com.aeris.engine.prediction.lexicon.PackedBinaryLexicon
import java.io.InputStream
import java.security.MessageDigest

/**
 * Production pipeline compiler for Aeris Hindi Binary Lexicon (`hi.lex`).
 */
object HindiLexiconCompiler {

    const val SOURCE_NAME = "Aeris Curated Hindi Frequency Lexicon (UD Indic / CLDR / Wikipedia)"
    const val LICENSE = "CC0 / MIT / Public Domain"
    const val VERSION = "1.0.0-bootstrap"

    /**
     * Parses TSV lines (word \t frequency) and compiles into a PackedBinaryLexicon (AERL v2).
     */
    fun compileFromTsvLines(
        lines: List<String>,
        source: String = SOURCE_NAME,
        license: String = LICENSE,
        version: String = VERSION
    ): PackedBinaryLexicon {
        val pairs = mutableListOf<Pair<String, Int>>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split("\t", " ")
            if (parts.isNotEmpty()) {
                val rawWord = parts[0].trim()
                val freq = if (parts.size > 1) parts[1].trim().toIntOrNull() ?: 200 else 200
                if (rawWord.isNotEmpty()) {
                    pairs.add(rawWord to freq)
                }
            }
        }

        return compileVocabulary(pairs, source, license, version)
    }

    /**
     * Compiles a list of raw (word, frequency) pairs into a PackedBinaryLexicon (AERL v2).
     */
    fun compileVocabulary(
        vocabulary: List<Pair<String, Int>>,
        source: String = SOURCE_NAME,
        license: String = LICENSE,
        version: String = VERSION
    ): PackedBinaryLexicon {
        val builder = BinaryLexiconBuilder(version = 2)

        // 1. NFC normalization, zero-width stripping, Indic validation, deduplication
        val normalized = vocabulary
            .map { (word, freq) -> IndicUnicodeNormalizer.normalizeForLookup(word) to freq.coerceIn(1, 255) }
            .filter { (word, _) -> IndicUnicodeNormalizer.isCleanDevanagariWord(word) }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, freqs) -> freqs.maxOrNull() ?: 1 }
            .toList()
            .sortedBy { it.first }

        // 2. Assign sequential wordId
        var wordId = 1
        for ((word, freq) in normalized) {
            builder.insert(word, freq, wordId++)
        }

        // 3. Build binary data
        val bytes = builder.build()

        // 4. Calculate SHA-256 Checksum
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        val checksumHex = digest.joinToString("") { "%02x".format(it) }

        val provenance = LexiconProvenance(
            source = source,
            license = license,
            version = version,
            wordCount = normalized.size,
            checksumSha256 = checksumHex
        )

        return PackedBinaryLexicon.fromByteArray(bytes, "hi-IN", provenance)
    }

    /**
     * Compiles from an input stream.
     */
    fun compileFromStream(inputStream: InputStream): PackedBinaryLexicon {
        val lines = inputStream.bufferedReader(Charsets.UTF_8).readLines()
        return compileFromTsvLines(lines)
    }
}
