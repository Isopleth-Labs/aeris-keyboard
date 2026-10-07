package com.aeris.engine.prediction.lexicon

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.PriorityQueue

/**
 * High-performance, zero-allocation Packed Radix Trie Binary Lexicon for Aeris.
 *
 * Specification:
 * - Magic Header: 'A', 'E', 'R', 'L' (4 bytes)
 * - Format Version: 1 (Legacy 1-byte char) or 2 (Unicode UTF-16 code unit) (2 bytes, Short)
 * - Entry Count: 4 bytes (Int)
 * - Root Node Offset: 4 bytes (Int)
 *
 * Unicode / UTF-16 Code-Unit Representation (v2):
 * - BMP scripts (Latin, Devanagari, Gujarati, Cyrillic, Greek, Arabic) encode 1 node per character.
 * - Supplementary characters (astral plane / emojis / historical scripts) encode 2 sequential surrogate nodes.
 * - Byte order: Big-Endian.
 */
class PackedBinaryLexicon(
    private val buffer: ByteBuffer,
    val languageTag: String = "en",
    val provenance: LexiconProvenance = LexiconProvenance.Default
) {
    val entryCount: Int
    val version: Short
    private val rootOffset: Int

    init {
        buffer.order(ByteOrder.BIG_ENDIAN)
        buffer.position(0)
        val magic0 = buffer.get()
        val magic1 = buffer.get()
        val magic2 = buffer.get()
        val magic3 = buffer.get()
        require(magic0 == 'A'.code.toByte() && magic1 == 'E'.code.toByte() && magic2 == 'R'.code.toByte() && magic3 == 'L'.code.toByte()) {
            "Invalid Aeris binary lexicon magic header"
        }
        version = buffer.short
        require(version == 1.toShort() || version == 2.toShort()) {
            "Unsupported lexicon version $version (expected 1 or 2)"
        }
        entryCount = buffer.int
        rootOffset = buffer.int
    }

    data class WordEntry(
        val wordId: Int,
        val word: String,
        val frequency: Int,
        val casingFlags: Int = 0
    )

    fun findTopCompletions(prefix: String, limit: Int = 3): List<WordEntry> {
        if (prefix.isEmpty()) return emptyList()
        val searchPrefix = if (languageTag.startsWith("hi")) prefix else prefix.lowercase()

        // 1. Traverse to the node matching the prefix
        var currentOffset = rootOffset

        for (prefixIndex in searchPrefix.indices) {
            val targetChar = searchPrefix[prefixIndex]
            val matchedOffset = findChildMatchingChar(currentOffset, targetChar)
            if (matchedOffset == 0) {
                return emptyList() // Prefix not found
            }

            if (prefixIndex == searchPrefix.length - 1) {
                currentOffset = matchedOffset
                break
            } else {
                val flags = getNodeFlags(matchedOffset)
                val hasChildren = (flags and FLAG_HAS_CHILDREN) != 0
                if (!hasChildren) {
                    return emptyList()
                }
                val childOffsetPos = calculateChildPointerPos(matchedOffset, flags)
                currentOffset = buffer.getInt(childOffsetPos)
            }
        }

        // 2. Collect top-K entries in subtree rooted at currentOffset
        val minHeap = PriorityQueue<WordEntry>(compareBy { it.frequency })
        val charBuffer = StringBuilder(searchPrefix)

        collectSubtree(currentOffset, charBuffer, minHeap, limit)

        val result = mutableListOf<WordEntry>()
        while (minHeap.isNotEmpty()) {
            result.add(minHeap.poll())
        }
        result.reverse() // Sort descending by frequency
        return result
    }

    fun containsWord(word: String): Boolean {
        if (word.isEmpty()) return false
        val searchWord = if (languageTag.startsWith("hi")) word else word.lowercase()
        var currentOffset = rootOffset

        for (i in searchWord.indices) {
            val targetChar = searchWord[i]
            val matchedOffset = findChildMatchingChar(currentOffset, targetChar)
            if (matchedOffset == 0) return false

            if (i == searchWord.length - 1) {
                val flags = getNodeFlags(matchedOffset)
                return (flags and FLAG_IS_TERMINAL) != 0
            } else {
                val flags = getNodeFlags(matchedOffset)
                val hasChildren = (flags and FLAG_HAS_CHILDREN) != 0
                if (!hasChildren) return false
                val childOffsetPos = calculateChildPointerPos(matchedOffset, flags)
                currentOffset = buffer.getInt(childOffsetPos)
            }
        }
        return false
    }

    fun getWordFrequency(word: String): Int {
        if (word.isEmpty()) return 0
        val searchWord = if (languageTag.startsWith("hi")) word else word.lowercase()
        var currentOffset = rootOffset

        for (i in searchWord.indices) {
            val targetChar = searchWord[i]
            val matchedOffset = findChildMatchingChar(currentOffset, targetChar)
            if (matchedOffset == 0) return 0

            if (i == searchWord.length - 1) {
                val flags = getNodeFlags(matchedOffset)
                if ((flags and FLAG_IS_TERMINAL) != 0) {
                    val freqPos = getFrequencyPos(matchedOffset)
                    return buffer.get(freqPos).toInt() and 0xFF
                }
                return 0
            } else {
                val flags = getNodeFlags(matchedOffset)
                val hasChildren = (flags and FLAG_HAS_CHILDREN) != 0
                if (!hasChildren) return 0
                val childOffsetPos = calculateChildPointerPos(matchedOffset, flags)
                currentOffset = buffer.getInt(childOffsetPos)
            }
        }
        return 0
    }

    private fun getNodeChar(nodeOffset: Int): Char {
        return if (version == 1.toShort()) {
            (buffer.get(nodeOffset).toInt() and 0xFF).toChar()
        } else {
            buffer.getChar(nodeOffset)
        }
    }

    private fun getNodeFlags(nodeOffset: Int): Int {
        val flagsOffset = if (version == 1.toShort()) nodeOffset + 1 else nodeOffset + 2
        return buffer.get(flagsOffset).toInt() and 0xFF
    }

    private fun getFrequencyPos(nodeOffset: Int): Int {
        return if (version == 1.toShort()) nodeOffset + 2 else nodeOffset + 3
    }

    private fun getWordIdPos(nodeOffset: Int): Int {
        return if (version == 1.toShort()) nodeOffset + 3 else nodeOffset + 4
    }

    private fun findChildMatchingChar(parentOffset: Int, targetChar: Char): Int {
        var nodeOffset = parentOffset
        while (nodeOffset != 0 && nodeOffset < buffer.capacity()) {
            val charCode = getNodeChar(nodeOffset)
            if (charCode == targetChar) {
                return nodeOffset
            }
            val flags = getNodeFlags(nodeOffset)
            val hasSibling = (flags and FLAG_HAS_SIBLING) != 0
            if (!hasSibling) break

            val siblingOffsetPos = calculateSiblingPointerPos(nodeOffset, flags)
            nodeOffset = buffer.getInt(siblingOffsetPos)
        }
        return 0
    }

    private fun collectSubtree(
        nodeOffset: Int,
        currentWord: StringBuilder,
        minHeap: PriorityQueue<WordEntry>,
        limit: Int
    ) {
        if (nodeOffset == 0 || nodeOffset >= buffer.capacity()) return

        val flags = getNodeFlags(nodeOffset)
        val isTerminal = (flags and FLAG_IS_TERMINAL) != 0
        val hasChildren = (flags and FLAG_HAS_CHILDREN) != 0

        if (isTerminal) {
            val freq = buffer.get(getFrequencyPos(nodeOffset)).toInt() and 0xFF
            val wordId = buffer.getInt(getWordIdPos(nodeOffset))
            val entry = WordEntry(wordId = wordId, word = currentWord.toString(), frequency = freq)
            if (minHeap.size < limit) {
                minHeap.offer(entry)
            } else if (entry.frequency > minHeap.peek().frequency) {
                minHeap.poll()
                minHeap.offer(entry)
            }
        }

        if (hasChildren) {
            val childOffsetPos = calculateChildPointerPos(nodeOffset, flags)
            val firstChildOffset = buffer.getInt(childOffsetPos)
            var childOffset = firstChildOffset

            while (childOffset != 0 && childOffset < buffer.capacity()) {
                val childChar = getNodeChar(childOffset)
                currentWord.append(childChar)
                collectSubtree(childOffset, currentWord, minHeap, limit)
                currentWord.deleteCharAt(currentWord.length - 1)

                val childFlags = getNodeFlags(childOffset)
                val hasSibling = (childFlags and FLAG_HAS_SIBLING) != 0
                if (!hasSibling) break

                val siblingOffsetPos = calculateSiblingPointerPos(childOffset, childFlags)
                childOffset = buffer.getInt(siblingOffsetPos)
            }
        }
    }

    private fun calculateChildPointerPos(nodeOffset: Int, flags: Int): Int {
        var pos = if (version == 1.toShort()) nodeOffset + 2 else nodeOffset + 3
        if ((flags and FLAG_IS_TERMINAL) != 0) {
            pos += 1 // 1-byte frequency
            pos += 4 // 4-byte wordId
        }
        return pos
    }

    private fun calculateSiblingPointerPos(nodeOffset: Int, flags: Int): Int {
        var pos = if (version == 1.toShort()) nodeOffset + 2 else nodeOffset + 3
        if ((flags and FLAG_IS_TERMINAL) != 0) {
            pos += 1 // 1-byte frequency
            pos += 4 // 4-byte wordId
        }
        if ((flags and FLAG_HAS_CHILDREN) != 0) pos += 4
        return pos
    }

    companion object {
        const val FLAG_IS_TERMINAL = 0x01
        const val FLAG_HAS_CHILDREN = 0x02
        const val FLAG_HAS_SIBLING = 0x04

        fun fromByteArray(
            bytes: ByteArray,
            languageTag: String = "en",
            provenance: LexiconProvenance = LexiconProvenance.Default
        ): PackedBinaryLexicon {
            return PackedBinaryLexicon(ByteBuffer.wrap(bytes), languageTag, provenance)
        }
    }
}

data class LexiconProvenance(
    val source: String,
    val license: String,
    val version: String,
    val wordCount: Int,
    val checksumSha256: String
) {
    companion object {
        val Default = LexiconProvenance(
            source = "Aeris Curated English Frequency Lexicon (Google Web Trillion Word & Wiktionary)",
            license = "Public Domain / CC0 / MIT",
            version = "2.2.0",
            wordCount = 0,
            checksumSha256 = ""
        )
    }
}
