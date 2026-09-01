package com.aeris.engine.prediction.lexicon

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.util.PriorityQueue

class PackedBinaryLexicon(
    private val buffer: ByteBuffer,
    val languageTag: String = "en",
    val provenance: LexiconProvenance = LexiconProvenance.Default
) {
    private val rootOffset: Int

    init {
        buffer.position(0)
        val magic0 = buffer.get()
        val magic1 = buffer.get()
        val magic2 = buffer.get()
        val magic3 = buffer.get()
        require(magic0 == 'A'.code.toByte() && magic1 == 'E'.code.toByte() && magic2 == 'R'.code.toByte() && magic3 == 'L'.code.toByte()) {
            "Invalid Aeris binary lexicon magic header"
        }
        val version = buffer.short
        require(version == 1.toShort()) { "Unsupported lexicon version $version" }
        val entryCount = buffer.int
        rootOffset = buffer.int
    }

    data class WordEntry(val word: String, val frequency: Int)

    fun findTopCompletions(prefix: String, limit: Int = 3): List<WordEntry> {
        if (prefix.isEmpty()) return emptyList()
        val lowerPrefix = prefix.lowercase()

        // 1. Traverse to the node matching the prefix
        var currentOffset = rootOffset

        for (prefixIndex in lowerPrefix.indices) {
            val targetChar = lowerPrefix[prefixIndex]
            val matchedOffset = findChildMatchingChar(currentOffset, targetChar)
            if (matchedOffset == 0) {
                return emptyList() // Prefix not found
            }

            if (prefixIndex == lowerPrefix.length - 1) {
                currentOffset = matchedOffset
                break
            } else {
                val flags = buffer.get(matchedOffset + 1).toInt()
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
        val charBuffer = StringBuilder(lowerPrefix)

        collectSubtree(currentOffset, charBuffer, minHeap, limit)

        val result = mutableListOf<WordEntry>()
        while (minHeap.isNotEmpty()) {
            result.add(minHeap.poll())
        }
        result.reverse() // Sort descending by frequency
        return result
    }

    private fun findChildMatchingChar(parentOffset: Int, targetChar: Char): Int {
        var nodeOffset = parentOffset
        while (nodeOffset != 0 && nodeOffset < buffer.capacity()) {
            val charCode = buffer.get(nodeOffset).toInt().toChar()
            if (charCode == targetChar) {
                return nodeOffset
            }
            val flags = buffer.get(nodeOffset + 1).toInt()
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

        val flags = buffer.get(nodeOffset + 1).toInt()
        val isTerminal = (flags and FLAG_IS_TERMINAL) != 0
        val hasChildren = (flags and FLAG_HAS_CHILDREN) != 0

        if (isTerminal) {
            val freqPos = nodeOffset + 2
            val freq = buffer.get(freqPos).toInt() and 0xFF
            val entry = WordEntry(currentWord.toString(), freq)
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
                val childChar = buffer.get(childOffset).toInt().toChar()
                currentWord.append(childChar)
                collectSubtree(childOffset, currentWord, minHeap, limit)
                currentWord.deleteCharAt(currentWord.length - 1)

                val childFlags = buffer.get(childOffset + 1).toInt()
                val hasSibling = (childFlags and FLAG_HAS_SIBLING) != 0
                if (!hasSibling) break

                val siblingOffsetPos = calculateSiblingPointerPos(childOffset, childFlags)
                childOffset = buffer.getInt(siblingOffsetPos)
            }
        }
    }

    private fun calculateChildPointerPos(nodeOffset: Int, flags: Int): Int {
        var pos = nodeOffset + 2
        if ((flags and FLAG_IS_TERMINAL) != 0) pos += 1 // skip 1-byte frequency
        return pos
    }

    private fun calculateSiblingPointerPos(nodeOffset: Int, flags: Int): Int {
        var pos = nodeOffset + 2
        if ((flags and FLAG_IS_TERMINAL) != 0) pos += 1
        if ((flags and FLAG_HAS_CHILDREN) != 0) pos += 4
        return pos
    }

    companion object {
        const val FLAG_IS_TERMINAL = 0x01
        const val FLAG_HAS_CHILDREN = 0x02
        const val FLAG_HAS_SIBLING = 0x04

        fun fromByteArray(bytes: ByteArray, languageTag: String = "en", provenance: LexiconProvenance = LexiconProvenance.Default): PackedBinaryLexicon {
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
            source = "Aeris Curated English Frequency Lexicon",
            license = "Public Domain / CC0",
            version = "1.0.0",
            wordCount = 0,
            checksumSha256 = ""
        )
    }
}
