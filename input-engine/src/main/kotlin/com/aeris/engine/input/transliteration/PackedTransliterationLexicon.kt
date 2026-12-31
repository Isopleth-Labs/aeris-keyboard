package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Compact, indexed binary transliteration lexicon reader (Format 'AERX' v1).
 *
 * Platform-neutral:Operates purely over [ByteBuffer] without Android framework dependencies.
 * Employs binary search over sorted Roman keys for efficient runtime candidate retrieval.
 *
 * Binary Specification:
 * - Magic Header: 'A', 'E', 'R', 'X' (4 bytes)
 * - Version: Short (1)
 * - Language Tag: 2-byte length + UTF-8 string
 * - Script Tag: 2-byte length + UTF-8 string
 * - Entry Count: Int (N)
 * - Index Table: N entries * 8 bytes (keyOffset: Int, dataOffset: Int)
 * - String Pool & Candidate Data payload
 */
class PackedTransliterationLexicon(
    private val buffer: ByteBuffer,
    val language: TransliterationLanguage = TransliterationLanguage.HINDI
) {
    val version: Short
    val languageTag: String
    val scriptTag: String
    val entryCount: Int

    private val isProductionFormat: Boolean
    private val indexOffset: Int
    private val productionDataOffset: Int

    init {
        buffer.order(ByteOrder.BIG_ENDIAN)
        buffer.position(0)
        val m0 = buffer.get()
        val m1 = buffer.get()
        val m2 = buffer.get()
        val m3 = buffer.get()
        require(m0 == 'A'.code.toByte() && m1 == 'E'.code.toByte() && m2 == 'R'.code.toByte() && m3 == 'X'.code.toByte()) {
            "Invalid AERX transliteration magic header"
        }

        // Check if production AERX format (UInt32 version = 1, header_len = 24)
        val possibleVerInt = buffer.getInt(4)
        if (possibleVerInt == 1 && buffer.capacity() >= 24 && buffer.getInt(12) == 24) {
            isProductionFormat = true
            version = 1.toShort()
            entryCount = buffer.getInt(8)
            productionDataOffset = buffer.getInt(16)
            indexOffset = 24
            languageTag = "hi"
            scriptTag = "Deva"
        } else {
            isProductionFormat = false
            productionDataOffset = 0
            buffer.position(4)
            version = buffer.short
            require(version == 1.toShort()) { "Unsupported AERX version: $version" }

            val langLen = buffer.short.toInt() and 0xFFFF
            val langBytes = ByteArray(langLen)
            buffer.get(langBytes)
            languageTag = String(langBytes, Charsets.UTF_8)

            val scriptLen = buffer.short.toInt() and 0xFFFF
            val scriptBytes = ByteArray(scriptLen)
            buffer.get(scriptBytes)
            scriptTag = String(scriptBytes, Charsets.UTF_8)

            entryCount = buffer.int
            indexOffset = buffer.position()
        }
    }

    /**
     * Looks up ranked candidates for the given [romanKey].
     * Returns empty list if not found.
     */
    fun findCandidates(romanKey: String): List<TransliterationCandidate> {
        val normalizedKey = romanKey.lowercase().trim()
        if (normalizedKey.isEmpty() || entryCount == 0) return emptyList()

        if (isProductionFormat) {
            val entryIndex = binarySearchProductionKey(normalizedKey)
            if (entryIndex < 0) return emptyList()
            return readProductionCandidatesAt(entryIndex)
        }

        val entryIndex = binarySearchKey(normalizedKey)
        if (entryIndex < 0) return emptyList()

        val dataOffset = getDataOffset(entryIndex)
        return readCandidatesAt(dataOffset)
    }

    private fun binarySearchProductionKey(target: String): Int {
        var low = 0
        var high = entryCount - 1

        while (low <= high) {
            val mid = (low + high) ushr 1
            val idxPos = indexOffset + (mid * 8)
            val off = buffer.getInt(idxPos + 4)
            val entryPos = productionDataOffset + off
            val rLen = buffer.get(entryPos).toInt() and 0xFF
            val cmp = compareKey(entryPos + 1, rLen, target)
            when {
                cmp < 0 -> low = mid + 1
                cmp > 0 -> high = mid - 1
                else -> return mid
            }
        }
        return -1
    }

    private fun readProductionCandidatesAt(entryIndex: Int): List<TransliterationCandidate> {
        val idxPos = indexOffset + (entryIndex * 8)
        val off = buffer.getInt(idxPos + 4)
        val entryPos = productionDataOffset + off
        val slice = buffer.duplicate()
        slice.position(entryPos)

        val rLen = slice.get().toInt() and 0xFF
        slice.position(entryPos + 1 + rLen)

        val pLen = slice.short.toInt() and 0xFFFF
        val pBytes = ByteArray(pLen)
        slice.get(pBytes)
        val primaryText = String(pBytes, Charsets.UTF_8)

        val aLen = slice.short.toInt() and 0xFFFF
        val candidates = mutableListOf<TransliterationCandidate>()
        candidates.add(
            TransliterationCandidate(
                commitText = primaryText,
                language = language,
                script = scriptTag,
                transliterationScore = 200,
                source = "EXACT_LEXICON"
            )
        )

        if (aLen > 0) {
            val aBytes = ByteArray(aLen)
            slice.get(aBytes)
            val aStr = String(aBytes, Charsets.UTF_8)
            val alts = parseAltsJson(aStr)
            for ((altText, conf) in alts) {
                if (altText != primaryText) {
                    candidates.add(
                        TransliterationCandidate(
                            commitText = altText,
                            language = language,
                            script = scriptTag,
                            transliterationScore = conf,
                            source = "EXACT_LEXICON"
                        )
                    )
                }
            }
        }
        return candidates
    }

    private fun parseAltsJson(json: String): List<Pair<String, Int>> {
        if (json.isEmpty() || json == "[]") return emptyList()
        val result = mutableListOf<Pair<String, Int>>()
        if (json.contains("\"text\"")) {
            val regex = Regex("\"text\"\\s*:\\s*\"([^\"]+)\"")
            for (m in regex.findAll(json)) {
                result.add(Pair(m.groupValues[1], 100))
            }
        } else {
            val regex = Regex("\"([^\"]+)\"")
            for (m in regex.findAll(json)) {
                result.add(Pair(m.groupValues[1], 100))
            }
        }
        return result
    }

    /** Enumerate only the small bundled bootstrap dictionary on a worker.
     * Never walk the production dictionary or treat it as a source of aliases. */
    internal fun visitBootstrap(emit: (String, String) -> Unit) {
        if (isProductionFormat || entryCount !in 1..4096) return
        val slice = buffer.duplicate()
        for (i in 0 until entryCount) {
            val offset = getKeyOffset(i)
            val n = buffer.getShort(offset).toInt() and 0xffff
            if (n !in 2..24) continue
            val bytes = ByteArray(n)
            slice.position(offset + 2)
            slice.get(bytes)
            val word = readCandidatesAt(getDataOffset(i)).firstOrNull() ?: continue
            emit(String(bytes, Charsets.UTF_8), word.commitText)
        }
    }

    private fun binarySearchKey(target: String): Int {
        var low = 0
        var high = entryCount - 1

        while (low <= high) {
            val mid = (low + high) ushr 1
            val keyOffset = getKeyOffset(mid)
            val len = buffer.getShort(keyOffset).toInt() and 0xFFFF
            val cmp = compareKey(keyOffset + 2, len, target)
            when {
                cmp < 0 -> low = mid + 1
                cmp > 0 -> high = mid - 1
                else -> return mid
            }
        }
        return -1
    }

    private fun getKeyOffset(entryIndex: Int): Int {
        val pos = indexOffset + (entryIndex * 8)
        return buffer.getInt(pos)
    }

    private fun getDataOffset(entryIndex: Int): Int {
        val pos = indexOffset + (entryIndex * 8) + 4
        return buffer.getInt(pos)
    }

    // ASCII Roman lookup needs no byte arrays, temporary strings or buffer
    // copies per binary-search probe. For any non-ASCII comparison preserve
    // the exact UTF-16 ordering of the compiler and the old reader.
    private fun compareKey(offset: Int, length: Int, target: String): Int {
        for (i in 0 until minOf(length, target.length)) {
            val byte = buffer.get(offset + i).toInt() and 0xff
            val char = target[i].code
            if (byte > 127 || char > 127) {
                val bytes = ByteArray(length)
                val slice = buffer.duplicate()
                slice.position(offset)
                slice.get(bytes)
                return String(bytes, Charsets.UTF_8).compareTo(target)
            }
            if (byte != char) return byte - char
        }
        return length - target.length
    }

    private fun readCandidatesAt(offset: Int): List<TransliterationCandidate> {
        val slice = buffer.duplicate()
        slice.position(offset)
        val candidateCount = slice.get().toInt() and 0xFF
        val candidates = ArrayList<TransliterationCandidate>(candidateCount)

        for (c in 0 until candidateCount) {
            val textLen = slice.short.toInt() and 0xFFFF
            val textBytes = ByteArray(textLen)
            slice.get(textBytes)
            val commitText = String(textBytes, Charsets.UTF_8)

            val confidence = slice.get().toInt() and 0xFF
            val lexiconFreq = slice.get().toInt() and 0xFF

            val sourceLen = slice.short.toInt() and 0xFFFF
            val sourceBytes = ByteArray(sourceLen)
            slice.get(sourceBytes)
            val source = String(sourceBytes, Charsets.UTF_8)

            // Combined multi-signal score: confidence (0..255) + frequency (0..255)
            val combinedScore = (confidence * 2) + lexiconFreq

            candidates.add(
                TransliterationCandidate(
                    commitText = commitText,
                    language = language,
                    script = scriptTag,
                    transliterationScore = combinedScore,
                    source = source
                )
            )
        }
        return candidates
    }

    companion object {
        fun fromByteArray(bytes: ByteArray, language: TransliterationLanguage = TransliterationLanguage.HINDI): PackedTransliterationLexicon {
            return PackedTransliterationLexicon(ByteBuffer.wrap(bytes), language)
        }

        fun fromInputStream(stream: InputStream, language: TransliterationLanguage = TransliterationLanguage.HINDI): PackedTransliterationLexicon {
            val bytes = stream.use { it.readBytes() }
            return fromByteArray(bytes, language)
        }
    }
}
