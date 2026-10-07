package com.aeris.tools.pack

import com.aeris.engine.prediction.indic.IndicUnicodeNormalizer
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest

data class CompiledTransliterationArtifact(
    val bytes: ByteArray,
    val entryCount: Int,
    val totalCandidateCount: Int,
    val sha256: String
)

data class TransliterationSourceEntry(
    val romanToken: String,
    val devanagariTarget: String,
    val mappingConfidence: Int,
    val licenseClass: String,
    val provenanceTag: String,
    val lexiconFrequency: Int = 200
)

/**
 * Compiles transliteration pair TSV records into the compact AERX v1 binary format.
 *
 * Pipeline:
 * 1. Provenance & license filtering (fails closed on UNKNOWN).
 * 2. Roman key normalization (lowercase, trim).
 * 3. Devanagari NFC canonical normalization.
 * 4. Alphabetical key sorting to support O(log N) binary search at runtime.
 * 5. Multi-signal candidate ranking: (confidence * 2) + lexiconFrequency.
 */
object TransliterationArtifactCompiler {

    fun compileFromTsvLines(
        lines: List<String>,
        languageTag: String = "hi-IN",
        scriptTag: String = "Deva",
        lexiconFreqMap: Map<String, Int> = emptyMap()
    ): CompiledTransliterationArtifact {
        val grouped = mutableMapOf<String, MutableList<TransliterationSourceEntry>>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split("\t")
            if (parts.size >= 5) {
                val roman = parts[0].trim().lowercase()
                val devanagari = IndicUnicodeNormalizer.normalizeForCommit(parts[1].trim()).value
                val confidence = parts[2].trim().toIntOrNull()?.coerceIn(1, 255) ?: 200
                val licenseClass = parts[3].trim()
                val provenanceTag = parts[4].trim()

                // Provenance Filter: Unknown license fails closed
                if (licenseClass.equals("UNKNOWN", ignoreCase = true)) {
                    continue
                }

                if (roman.isNotEmpty() && devanagari.isNotEmpty()) {
                    val freq = lexiconFreqMap[devanagari] ?: (if (parts.size >= 6) parts[5].trim().toIntOrNull()?.coerceIn(1, 255) ?: 180 else 180)
                    val entry = TransliterationSourceEntry(
                        romanToken = roman,
                        devanagariTarget = devanagari,
                        mappingConfidence = confidence,
                        licenseClass = licenseClass,
                        provenanceTag = provenanceTag,
                        lexiconFrequency = freq
                    )
                    grouped.getOrPut(roman) { mutableListOf() }.add(entry)
                }
            }
        }

        // Sort unique Roman keys alphabetically
        val sortedKeys = grouped.keys.sorted()
        val entryCount = sortedKeys.size
        var totalCandidates = 0

        val dataStream = ByteArrayOutputStream()
        val dos = DataOutputStream(dataStream)

        // Write Magic Header: 'A', 'E', 'R', 'X'
        dos.writeByte('A'.code)
        dos.writeByte('E'.code)
        dos.writeByte('R'.code)
        dos.writeByte('X'.code)
        // Version: Short (1)
        dos.writeShort(1)

        // Language Tag
        val langBytes = languageTag.toByteArray(Charsets.UTF_8)
        dos.writeShort(langBytes.size)
        dos.write(langBytes)

        // Script Tag
        val scriptBytes = scriptTag.toByteArray(Charsets.UTF_8)
        dos.writeShort(scriptBytes.size)
        dos.write(scriptBytes)

        // Entry Count
        dos.writeInt(entryCount)

        // Reserve space for index table: entryCount * 8 bytes (keyOffset: Int, dataOffset: Int)
        val headerSize = dos.size()
        val indexTableSize = entryCount * 8
        val payloadStartOffset = headerSize + indexTableSize

        val keyOffsets = IntArray(entryCount)
        val dataOffsets = IntArray(entryCount)

        val payloadStream = ByteArrayOutputStream()
        val pos = DataOutputStream(payloadStream)

        for ((idx, key) in sortedKeys.withIndex()) {
            keyOffsets[idx] = payloadStartOffset + pos.size()
            val keyBytes = key.toByteArray(Charsets.UTF_8)
            pos.writeShort(keyBytes.size)
            pos.write(keyBytes)

            dataOffsets[idx] = payloadStartOffset + pos.size()
            val candidateList = grouped[key]!!
                // Sort candidates by combined score descending
                .sortedByDescending { (it.mappingConfidence * 2) + it.lexiconFrequency }
                .distinctBy { it.devanagariTarget }
                .take(6)

            pos.writeByte(candidateList.size)
            totalCandidates += candidateList.size

            for (c in candidateList) {
                val targetBytes = c.devanagariTarget.toByteArray(Charsets.UTF_8)
                pos.writeShort(targetBytes.size)
                pos.write(targetBytes)

                pos.writeByte(c.mappingConfidence)
                pos.writeByte(c.lexiconFrequency)

                val sourceBytes = c.provenanceTag.toByteArray(Charsets.UTF_8)
                pos.writeShort(sourceBytes.size)
                pos.write(sourceBytes)
            }
        }

        // Write index table into dataStream
        for (i in 0 until entryCount) {
            dos.writeInt(keyOffsets[i])
            dos.writeInt(dataOffsets[i])
        }

        // Append payload
        dos.write(payloadStream.toByteArray())
        dos.flush()

        val finalBytes = dataStream.toByteArray()
        val sha256 = computeSha256(finalBytes)

        return CompiledTransliterationArtifact(
            bytes = finalBytes,
            entryCount = entryCount,
            totalCandidateCount = totalCandidates,
            sha256 = sha256
        )
    }

    private fun computeSha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(bytes)
        return hash.joinToString("") { "%02x".format(it) }
    }
}
