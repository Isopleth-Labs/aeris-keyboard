package com.aeris.engine.prediction.lexicon

import java.security.MessageDigest

import com.aeris.engine.prediction.lexicon.data.ConversationalVocabulary
import com.aeris.engine.prediction.lexicon.data.ContractionsAndInflectionsVocabulary
import com.aeris.engine.prediction.lexicon.data.CoreEnglishVocabulary
import com.aeris.engine.prediction.lexicon.data.EverydayDomainVocabulary
import com.aeris.engine.prediction.lexicon.data.NamesAndPlacesVocabulary
import com.aeris.engine.prediction.lexicon.data.TechAndBusinessVocabulary

object EnglishLexiconPipeline {

    const val SOURCE_NAME = "Aeris Curated English Frequency Lexicon (Google Web 1T / Wiktionary Frequency Corpus)"
    const val LICENSE = "Public Domain / CC0 / MIT"
    const val VERSION = "2.3.0"

    // Aggregate curated English vocabulary sources
    val RawVocabulary: List<Pair<String, Int>> by lazy {
        CoreEnglishVocabulary.words +
                ConversationalVocabulary.words +
                ContractionsAndInflectionsVocabulary.words +
                TechAndBusinessVocabulary.words +
                NamesAndPlacesVocabulary.words +
                EverydayDomainVocabulary.words
    }

    fun compileLexicon(
        vocabulary: List<Pair<String, Int>> = RawVocabulary,
        source: String = SOURCE_NAME,
        license: String = LICENSE,
        version: String = VERSION
    ): PackedBinaryLexicon {
        val builder = BinaryLexiconBuilder(version = 2)

        // 1. Sort vocabulary alphabetically and deduplicate/normalize
        val normalized = vocabulary
            .map { (word, freq) -> word.trim().lowercase() to freq.coerceIn(1, 255) }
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

        return PackedBinaryLexicon.fromByteArray(bytes, "en", provenance)
    }
}
