package com.aeris.engine.prediction.lexicon.hindi

import com.aeris.engine.prediction.lexicon.LexiconProvenance
import com.aeris.engine.prediction.lexicon.PackedBinaryLexicon

/**
 * Production-grade loader for the compiled Hindi binary lexicon asset (`hi.lex`).
 *
 * Employs zero-parsing direct binary memory mapping (AERL v2 UTF-16 Code-Unit Radix Trie).
 */
object HindiLexiconData {

    private const val BINARY_RESOURCE_PATH = "/com/aeris/engine/prediction/lexicon/hindi/hi.lex"
    private const val TSV_RESOURCE_PATH = "/com/aeris/engine/prediction/lexicon/hindi/hi_wordlist.tsv"

    @Volatile
    private var cachedLexicon: PackedBinaryLexicon? = null

    fun getPackedLexicon(): PackedBinaryLexicon {
        return cachedLexicon ?: synchronized(this) {
            cachedLexicon ?: loadLexiconFromResource().also { cachedLexicon = it }
        }
    }

    fun createPackedLexicon(): PackedBinaryLexicon {
        return getPackedLexicon()
    }

    private fun loadLexiconFromResource(): PackedBinaryLexicon {
        val binStream = HindiLexiconData::class.java.getResourceAsStream(BINARY_RESOURCE_PATH)
        if (binStream != null) {
            val bytes = binStream.use { it.readBytes() }
            val provenance = LexiconProvenance(
                source = "Aeris Curated Bootstrap Lexicon (AERIS_CURATED_BOOTSTRAP_TRAINING)",
                license = "CC0-1.0",
                version = "aeris-pack-compiler-v1.0.0",
                wordCount = 1443,
                checksumSha256 = "c2253134199666aacf16b7496d3b9add0e871c131f773529d756c9fddb093012"
            )
            return PackedBinaryLexicon.fromByteArray(bytes, languageTag = "hi-IN", provenance = provenance)
        }

        val tsvStream = HindiLexiconData::class.java.getResourceAsStream(TSV_RESOURCE_PATH)
            ?: error("Failed to load Hindi lexicon resource from $BINARY_RESOURCE_PATH or $TSV_RESOURCE_PATH")

        return tsvStream.use {
            HindiLexiconCompiler.compileFromStream(it)
        }
    }
}
