package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.LexiconClassification
import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Single curated lexicon entry with provenance, confidence, and semantic classification.
 */
data class CuratedLexiconEntry(
    val latinToken: String,
    val nativeText: String,
    val classification: LexiconClassification,
    val confidence: Int,
    val variantGroup: String = "",
    val category: String = "",
    val provenance: String = "AERIS_CURATED_LEXICON"
) {
    val baseScore: Int get() = confidence
}

/**
 * Fast in-memory lookup table for Aeris Curated Lexicon loaded from compact AERC binary format.
 *
 * Runtime Invariant:
 * Zero TSV parsing at runtime. Source TSVs are compiled by language-pack-tools into
 * compact binary AERC v1 artifacts.
 */
class AerisCuratedLexicon(
    private val entriesByLatin: Map<String, List<CuratedLexiconEntry>>
) {

    fun findEntries(latinToken: String): List<CuratedLexiconEntry> {
        val clean = latinToken.lowercase().trim()
        return entriesByLatin[clean] ?: emptyList()
    }

    internal fun sortedKeys(): List<String> = entriesByLatin.keys.sorted()

    val size: Int get() = entriesByLatin.values.sumOf { it.size }
    val uniqueLatinTokens: Int get() = entriesByLatin.size

    companion object {
        const val DEFAULT_RESOURCE = "/com/aeris/engine/input/transliteration/hi_curated.aerc"

        private const val MAGIC_A = 'A'.code.toByte()
        private const val MAGIC_E = 'E'.code.toByte()
        private const val MAGIC_R = 'R'.code.toByte()
        private const val MAGIC_C = 'C'.code.toByte()

        /**
         * Loads curated lexicon from compiled AERC v1 binary input stream.
         */
        fun fromBinaryStream(inputStream: InputStream): AerisCuratedLexicon {
            val bytes = inputStream.readBytes()
            return fromBinaryBytes(bytes)
        }

        /**
         * Loads curated lexicon from compiled AERC v1 binary byte array.
         */
        fun fromBinaryBytes(bytes: ByteArray): AerisCuratedLexicon {
            if (bytes.size < 12) {
                return AerisCuratedLexicon(emptyMap())
            }

            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)

            // Verify Magic: 'A', 'E', 'R', 'C'
            val m0 = buffer.get()
            val m1 = buffer.get()
            val m2 = buffer.get()
            val m3 = buffer.get()
            if (m0 != MAGIC_A || m1 != MAGIC_E || m2 != MAGIC_R || m3 != MAGIC_C) {
                throw IllegalArgumentException("Invalid AERC magic header")
            }

            val version = buffer.short
            if (version != 1.toShort()) {
                throw IllegalArgumentException("Unsupported AERC binary version: $version")
            }

            // Language tag
            val langLen = buffer.short.toInt() and 0xFFFF
            val langBytes = ByteArray(langLen)
            buffer.get(langBytes)

            // Script tag
            val scriptLen = buffer.short.toInt() and 0xFFFF
            val scriptBytes = ByteArray(scriptLen)
            buffer.get(scriptBytes)

            // Entry count
            val entryCount = buffer.int
            if (entryCount <= 0) {
                return AerisCuratedLexicon(emptyMap())
            }

            // Index table: entryCount * 8 bytes (keyOffset, dataOffset)
            val indexTableBytes = entryCount * 8
            val payloadStart = buffer.position() + indexTableBytes
            buffer.position(payloadStart)

            val classifications = LexiconClassification.values()
            val map = HashMap<String, MutableList<CuratedLexiconEntry>>(entryCount)

            for (i in 0 until entryCount) {
                // Key
                val keyLen = buffer.short.toInt() and 0xFFFF
                val keyBytes = ByteArray(keyLen)
                buffer.get(keyBytes)
                val key = String(keyBytes, Charsets.UTF_8)

                // Candidates
                val candCount = buffer.get().toInt() and 0xFF
                val list = ArrayList<CuratedLexiconEntry>(candCount)

                for (c in 0 until candCount) {
                    val targetLen = buffer.short.toInt() and 0xFFFF
                    val targetBytes = ByteArray(targetLen)
                    buffer.get(targetBytes)
                    val target = String(targetBytes, Charsets.UTF_8)

                    val clsOrdinal = buffer.get().toInt() and 0xFF
                    val cls = if (clsOrdinal in classifications.indices) classifications[clsOrdinal] else LexiconClassification.CONTEXTUAL_BONUS

                    val confidence = buffer.get().toInt() and 0xFF

                    val vgLen = buffer.short.toInt() and 0xFFFF
                    val vgBytes = ByteArray(vgLen)
                    buffer.get(vgBytes)
                    val variantGroup = String(vgBytes, Charsets.UTF_8)

                    val catLen = buffer.short.toInt() and 0xFFFF
                    val catBytes = ByteArray(catLen)
                    buffer.get(catBytes)
                    val category = String(catBytes, Charsets.UTF_8)

                    list.add(
                        CuratedLexiconEntry(
                            latinToken = key,
                            nativeText = target,
                            classification = cls,
                            confidence = confidence,
                            variantGroup = variantGroup,
                            category = category,
                            provenance = "AERIS_CURATED_LEXICON"
                        )
                    )
                }
                map[key] = list
            }

            return AerisCuratedLexicon(map)
        }

        /**
         * Loads default Hindi curated lexicon embedded in input-engine resources.
         */
        fun loadDefaultHindiLexicon(): AerisCuratedLexicon {
            val stream = AerisCuratedLexicon::class.java.getResourceAsStream(DEFAULT_RESOURCE)
                ?: return AerisCuratedLexicon(emptyMap())
            return stream.use { fromBinaryStream(it) }
        }
    }
}
