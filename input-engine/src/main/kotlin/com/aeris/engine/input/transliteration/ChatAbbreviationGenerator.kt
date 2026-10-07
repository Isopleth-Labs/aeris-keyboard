package com.aeris.engine.input.transliteration

/**
 * Handles internet and chat abbreviations for the transliteration pipeline
 * (HINDI_DECODER_V2 Component 4B).
 *
 * Differentiates between Hindi chat compressions (targeted for Devanagari conversion)
 * and English/internet abbreviations (targeted for Latin preservation).
 *
 * All transformations are NON-DESTRUCTIVE: raw Roman remains the source-of-truth.
 */
object ChatAbbreviationGenerator {

    const val MAX_HYPOTHESES = 6

    /**
     * Semantic categories for internet and chat abbreviations (Phase 8 Step 4B.2 Part 2).
     */
    enum class SemanticCategory {
        /**
         * Valid lexical slang/chat tokens that must be preserved verbatim in Latin.
         * NEVER auto-rewritten to formal English (e.g. 'bro' must NOT be rewritten to 'brother').
         */
        PRESERVE_VERBATIM,

        /**
         * English abbreviations with optional formal expansions (e.g. 'pls' -> 'please').
         * Raw Latin input is always retained alongside the optional expansion.
         */
        OPTIONAL_EXPAND,

        /**
         * Roman Hindi chat compressions intended for Devanagari transliteration (e.g. 'hn' -> 'haan').
         */
        HINDI_CHAT_COMPRESSION
    }

    data class ChatAbbreviationHypothesis(
        val rawRoman: String,
        val variantRoman: String,
        val abbreviationType: String,
        val cost: Float,
        val scriptHint: String, // "LATIN" or "DEVANAGARI"
        val category: SemanticCategory = SemanticCategory.PRESERVE_VERBATIM
    )

    private data class AbbrevEntry(
        val expanded: String,
        val abbrevType: String,
        val cost: Float,
        val category: SemanticCategory
    )

    // English/Internet abbreviations audited against semantic categories
    private val ENGLISH_ABBREVIATIONS = mapOf(
        // PRESERVE_VERBATIM: Slang/chat tokens valid in their own right; kept verbatim in Latin
        "bro" to AbbrevEntry("bro", "PRESERVE_VERBATIM", 0.05f, SemanticCategory.PRESERVE_VERBATIM),
        "lol" to AbbrevEntry("lol", "PRESERVE_VERBATIM", 0.05f, SemanticCategory.PRESERVE_VERBATIM),
        "omg" to AbbrevEntry("omg", "PRESERVE_VERBATIM", 0.05f, SemanticCategory.PRESERVE_VERBATIM),
        "brb" to AbbrevEntry("brb", "PRESERVE_VERBATIM", 0.05f, SemanticCategory.PRESERVE_VERBATIM),
        "tbh" to AbbrevEntry("tbh", "PRESERVE_VERBATIM", 0.05f, SemanticCategory.PRESERVE_VERBATIM),
        "idk" to AbbrevEntry("idk", "PRESERVE_VERBATIM", 0.05f, SemanticCategory.PRESERVE_VERBATIM),
        "fyi" to AbbrevEntry("fyi", "PRESERVE_VERBATIM", 0.05f, SemanticCategory.PRESERVE_VERBATIM),
        "btw" to AbbrevEntry("btw", "PRESERVE_VERBATIM", 0.05f, SemanticCategory.PRESERVE_VERBATIM),
        "ok" to AbbrevEntry("ok", "PRESERVE_VERBATIM", 0.05f, SemanticCategory.PRESERVE_VERBATIM),
        "yep" to AbbrevEntry("yep", "PRESERVE_VERBATIM", 0.05f, SemanticCategory.PRESERVE_VERBATIM),
        "nope" to AbbrevEntry("nope", "PRESERVE_VERBATIM", 0.05f, SemanticCategory.PRESERVE_VERBATIM),

        // OPTIONAL_EXPAND: Abbreviations capable of expansion; raw Latin remains available
        "pls" to AbbrevEntry("please", "OPTIONAL_EXPAND", 0.1f, SemanticCategory.OPTIONAL_EXPAND),
        "plz" to AbbrevEntry("please", "OPTIONAL_EXPAND", 0.1f, SemanticCategory.OPTIONAL_EXPAND),
        "msg" to AbbrevEntry("message", "OPTIONAL_EXPAND", 0.1f, SemanticCategory.OPTIONAL_EXPAND),
        "pic" to AbbrevEntry("picture", "OPTIONAL_EXPAND", 0.1f, SemanticCategory.OPTIONAL_EXPAND),
        "pics" to AbbrevEntry("pictures", "OPTIONAL_EXPAND", 0.1f, SemanticCategory.OPTIONAL_EXPAND),
        "ty" to AbbrevEntry("thank you", "OPTIONAL_EXPAND", 0.1f, SemanticCategory.OPTIONAL_EXPAND),
        "np" to AbbrevEntry("no problem", "OPTIONAL_EXPAND", 0.1f, SemanticCategory.OPTIONAL_EXPAND),
        "gm" to AbbrevEntry("good morning", "OPTIONAL_EXPAND", 0.1f, SemanticCategory.OPTIONAL_EXPAND),
        "gn" to AbbrevEntry("good night", "OPTIONAL_EXPAND", 0.1f, SemanticCategory.OPTIONAL_EXPAND),
        "thx" to AbbrevEntry("thanks", "OPTIONAL_EXPAND", 0.1f, SemanticCategory.OPTIONAL_EXPAND),
        "tnx" to AbbrevEntry("thanks", "OPTIONAL_EXPAND", 0.1f, SemanticCategory.OPTIONAL_EXPAND)
    )

    // Hindi chat compressions — targeted for Devanagari conversion
    private val HINDI_CHAT_COMPRESSIONS = mapOf(
        "hn" to AbbrevEntry("haan", "HINDI_CHAT_COMPRESSION", 0.2f, SemanticCategory.HINDI_CHAT_COMPRESSION),
        "han" to AbbrevEntry("haan", "HINDI_CHAT_COMPRESSION", 0.15f, SemanticCategory.HINDI_CHAT_COMPRESSION),
        "hmm" to AbbrevEntry("hum", "HINDI_CHAT_COMPRESSION", 0.2f, SemanticCategory.HINDI_CHAT_COMPRESSION),
        "acha" to AbbrevEntry("accha", "HINDI_CHAT_COMPRESSION", 0.15f, SemanticCategory.HINDI_CHAT_COMPRESSION),
        "abi" to AbbrevEntry("abhi", "HINDI_CHAT_COMPRESSION", 0.15f, SemanticCategory.HINDI_CHAT_COMPRESSION),
        "kse" to AbbrevEntry("kaise", "HINDI_CHAT_COMPRESSION", 0.2f, SemanticCategory.HINDI_CHAT_COMPRESSION),
        "kb" to AbbrevEntry("kab", "HINDI_CHAT_COMPRESSION", 0.2f, SemanticCategory.HINDI_CHAT_COMPRESSION),
        "sb" to AbbrevEntry("sab", "HINDI_CHAT_COMPRESSION", 0.2f, SemanticCategory.HINDI_CHAT_COMPRESSION),
        "thn" to AbbrevEntry("thana", "HINDI_CHAT_COMPRESSION", 0.3f, SemanticCategory.HINDI_CHAT_COMPRESSION)
    )

    /**
     * Generate chat abbreviation hypotheses.
     */
    fun generate(rawRoman: String): List<ChatAbbreviationHypothesis> {
        val raw = rawRoman.trim().lowercase()
        if (raw.isEmpty()) return emptyList()

        val hypotheses = mutableListOf<ChatAbbreviationHypothesis>()
        val seen = mutableSetOf<String>()

        fun addHypothesis(
            variant: String,
            abbrevType: String,
            cost: Float,
            scriptHint: String,
            category: SemanticCategory
        ) {
            val v = variant.trim().lowercase()
            if (v.isNotEmpty() && v !in seen && hypotheses.size < MAX_HYPOTHESES) {
                seen.add(v)
                hypotheses.add(
                    ChatAbbreviationHypothesis(
                        rawRoman = raw,
                        variantRoman = v,
                        abbreviationType = abbrevType,
                        cost = cost,
                        scriptHint = scriptHint,
                        category = category
                    )
                )
            }
        }

        // Check English abbreviations / verbatim slang
        val engMatch = ENGLISH_ABBREVIATIONS[raw]
        if (engMatch != null) {
            addHypothesis(
                engMatch.expanded,
                engMatch.abbrevType,
                engMatch.cost,
                "LATIN",
                engMatch.category
            )
        }

        // Check Hindi chat compressions
        val hindiMatch = HINDI_CHAT_COMPRESSIONS[raw]
        if (hindiMatch != null) {
            addHypothesis(
                hindiMatch.expanded,
                hindiMatch.abbrevType,
                hindiMatch.cost,
                "DEVANAGARI",
                hindiMatch.category
            )
        }

        return hypotheses
    }
}
