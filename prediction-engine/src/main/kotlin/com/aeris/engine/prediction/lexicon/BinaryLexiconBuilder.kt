package com.aeris.engine.prediction.lexicon

class BinaryLexiconBuilder {

    private class BuilderNode(val char: Char) {
        var isTerminal: Boolean = false
        var frequency: Int = 0
        val children = mutableMapOf<Char, BuilderNode>()
    }

    private val rootChildren = mutableMapOf<Char, BuilderNode>()

    fun insert(word: String, frequency: Int) {
        if (word.isEmpty()) return
        val lower = word.lowercase()
        var currentMap = rootChildren
        var currentNode: BuilderNode? = null

        for (ch in lower) {
            val node = currentMap.getOrPut(ch) { BuilderNode(ch) }
            currentNode = node
            currentMap = node.children
        }

        currentNode?.let {
            it.isTerminal = true
            it.frequency = frequency.coerceIn(0, 255)
        }
    }

    fun build(): ByteArray {
        val buffer = ResizableBuffer(32768)

        // 1. Write Header
        buffer.writeByte('A'.code)
        buffer.writeByte('E'.code)
        buffer.writeByte('R'.code)
        buffer.writeByte('L'.code)

        buffer.writeShort(1) // Version 1
        buffer.writeInt(countEntries(rootChildren)) // Entry count

        // Placeholder for root offset (at pos 10)
        val rootOffsetPos = buffer.size
        buffer.writeInt(0)

        // 2. Serialize nodes
        val rootOffset = buffer.size
        serializeNodeList(rootChildren.values.toList(), buffer)

        // Patch root offset
        buffer.putInt(rootOffsetPos, rootOffset)

        return buffer.toByteArray()
    }

    private fun serializeNodeList(nodes: List<BuilderNode>, buffer: ResizableBuffer) {
        if (nodes.isEmpty()) return

        val nodeOffsets = IntArray(nodes.size)

        for (i in nodes.indices) {
            nodeOffsets[i] = buffer.size
            val node = nodes[i]
            val hasChildren = node.children.isNotEmpty()
            val hasSibling = i < nodes.size - 1

            var flags = 0
            if (node.isTerminal) flags = flags or PackedBinaryLexicon.FLAG_IS_TERMINAL
            if (hasChildren) flags = flags or PackedBinaryLexicon.FLAG_HAS_CHILDREN
            if (hasSibling) flags = flags or PackedBinaryLexicon.FLAG_HAS_SIBLING

            buffer.writeByte(node.char.code)
            buffer.writeByte(flags)

            if (node.isTerminal) {
                buffer.writeByte(node.frequency)
            }
            if (hasChildren) {
                buffer.writeInt(0) // Child offset placeholder
            }
            if (hasSibling) {
                buffer.writeInt(0) // Sibling offset placeholder
            }
        }

        for (i in nodes.indices) {
            val node = nodes[i]
            val nodeOffset = nodeOffsets[i]
            val hasChildren = node.children.isNotEmpty()
            val hasSibling = i < nodes.size - 1

            var pointerPos = nodeOffset + 2
            if (node.isTerminal) pointerPos += 1

            if (hasChildren) {
                val childOffsetPos = pointerPos
                pointerPos += 4

                val childStartOffset = buffer.size
                serializeNodeList(node.children.values.toList(), buffer)

                buffer.putInt(childOffsetPos, childStartOffset)
            }

            if (hasSibling) {
                val siblingOffsetPos = pointerPos
                val siblingOffset = nodeOffsets[i + 1]
                buffer.putInt(siblingOffsetPos, siblingOffset)
            }
        }
    }

    private fun countEntries(nodes: Map<Char, BuilderNode>): Int {
        var count = 0
        for (node in nodes.values) {
            if (node.isTerminal) count++
            count += countEntries(node.children)
        }
        return count
    }

    private class ResizableBuffer(initialCapacity: Int = 16384) {
        private var array = ByteArray(initialCapacity)
        var size: Int = 0
            private set

        fun writeByte(b: Int) {
            ensureCapacity(size + 1)
            array[size++] = b.toByte()
        }

        fun writeShort(s: Int) {
            ensureCapacity(size + 2)
            array[size++] = (s ushr 8).toByte()
            array[size++] = s.toByte()
        }

        fun writeInt(v: Int) {
            ensureCapacity(size + 4)
            array[size++] = (v ushr 24).toByte()
            array[size++] = (v ushr 16).toByte()
            array[size++] = (v ushr 8).toByte()
            array[size++] = v.toByte()
        }

        fun putInt(offset: Int, v: Int) {
            array[offset] = (v ushr 24).toByte()
            array[offset + 1] = (v ushr 16).toByte()
            array[offset + 2] = (v ushr 8).toByte()
            array[offset + 3] = v.toByte()
        }

        fun toByteArray(): ByteArray {
            return array.copyOf(size)
        }

        private fun ensureCapacity(minCapacity: Int) {
            if (minCapacity > array.size) {
                var newCapacity = array.size * 2
                if (newCapacity < minCapacity) newCapacity = minCapacity
                array = array.copyOf(newCapacity)
            }
        }
    }
}
