package com.aeris.engine.prediction.lexicon

object EnglishLexiconData {

    val Provenance: LexiconProvenance get() = defaultLexicon.provenance

    private val defaultLexicon: PackedBinaryLexicon by lazy {
        EnglishLexiconPipeline.compileLexicon()
    }

    fun createPackedLexicon(): PackedBinaryLexicon {
        return defaultLexicon
    }
}
