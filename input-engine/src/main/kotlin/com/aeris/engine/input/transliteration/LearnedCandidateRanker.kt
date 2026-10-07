package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlin.math.exp

/**
 * Learned Candidate Ranker — HINDI_DECODER_V2 Phase 8 Step 8.
 *
 * Lightweight, zero-allocation, deterministic linear ranker that replaces
 * brittle hand-tuned weight heuristics with a learned preference model.
 *
 * Architectural Invariants:
 * 1. 36-dimensional primitive evidence + source interaction feature vectors.
 * 2. Zero external network calls; zero blocking I/O on keypress.
 * 3. Sub-1 microsecond inference per candidate (inline dot product).
 * 4. Deterministic tie-breaking invariant:
 *    finalScore desc -> sourcePriority desc -> lexicalConfidence desc -> text asc.
 * 5. Strict preservation of SMART mode raw Latin visibility contract.
 */
class LearnedCandidateRanker(
    val weights: FloatArray = DEFAULT_WEIGHTS,
    val bias: Float = 0f,
    private val ngramModel: HindiNgramModel? = null,
    private val codeSwitchModel: CodeSwitchModel = CodeSwitchModel.default(),
    private val isHindiLexiconWord: ((String) -> Boolean)? = null,
    val version: Int = if (weights.contentEquals(V2_WEIGHTS)) 2 else 3
) {
    init {
        require(weights.size == FEATURE_COUNT || weights.size == 36) {
            "LearnedCandidateRanker requires $FEATURE_COUNT (or 36) weights, got ${weights.size}"
        }
    }

    companion object {
        const val FEATURE_COUNT = 48

        val CORE_SHORT_WORDS = setOf(
            "hai", "ke", "ka", "ki", "ko", "se", "me", "mein", "par", "ne",
            "bhi", "aur", "ye", "yeh", "wo", "woh", "to", "jo", "kar", "ho",
            "raha", "rahe", "rahi", "tha", "the", "thi", "na", "nahi", "ab", "kab",
            "jab", "tab", "kya", "kyu", "kyun"
        )

        val FEATURE_NAMES = arrayOf(
            "lexical_conf",                    // 0
            "is_exact_match",                  // 1
            "unigram_log",                     // 2
            "bigram_log",                      // 3
            "trigram_log",                     // 4
            "neural_score",                    // 5
            "neural_rank_top1",                // 6
            "neural_rank_top2",                // 7
            "norm_cost",                       // 8
            "typo_cost",                       // 9
            "colloquial_decay",                // 10
            "is_chat_abbr",                    // 11
            "spatial_likelihood",              // 12
            "is_proper_name",                  // 13
            "unknown_name_decay",              // 14
            "has_name_context",                // 15
            "is_devanagari",                   // 16
            "is_latin",                        // 17
            "is_common_english",               // 18
            "code_switch_score",               // 19
            "is_ambiguous_cs",                 // 20
            "candidate_len_norm",              // 21
            "is_smart_mode",                   // 22
            "src_exact_lexicon",               // 23
            "src_roman_variant",               // 24
            "src_neural_beam",                 // 25
            "src_error_channel",               // 26
            "src_phonological",                // 27
            "src_akshara",                     // 28
            "inter_unknownName_x_nameContext", // 29
            "inter_unknownName_x_englishLex",  // 30
            "inter_rawLatin_x_codeSwitch",     // 31
            "inter_colloquial_x_editCost",     // 32
            "inter_properName_x_ordinaryLex",  // 33
            "inter_smart_x_latinScript",       // 34
            "inter_collision_penalty",         // 35
            "is_canonical_lexicon_entry",      // 36
            "is_secondary_lexicon_variant",    // 37
            "lexicon_confidence_ratio",        // 38
            "context_available",               // 39
            "inter_primaryExact_x_modeNatural",// 40
            "inter_primaryExact_x_noContext",  // 41
            "inter_unknownName_x_hindiLex",    // 42
            "inter_unknownName_x_shortToken",  // 43
            "inter_unknownName_x_noNameContext", // 44
            "inter_rawLatin_x_englishContext", // 45
            "inter_colloquial_x_nativeScript", // 46
            "inter_colloquial_x_highFrequency" // 47
        )

        /**
         * V1 36-feature weights frozen as Step 8 baseline for regression testing and compatibility.
         */
        val V1_WEIGHTS = floatArrayOf(
            49.184f, 34.253f, 7.336f, 0.000f, 0.000f, 29.991f, 19.957f, 10.000f,
            -5.000f, -15.075f, 9.977f, 12.000f, 12.000f, 29.998f, 8.000f, 5.000f,
            9.142f, 5.858f, 15.003f, 25.000f, -5.000f, 0.997f, 0.000f, 14.251f,
            10.000f, 9.955f, -5.085f, 5.000f, 2.000f, 22.000f, -50.000f, 35.276f,
            9.990f, 9.999f, 25.856f, -119.998f
        )

        /**
         * Calibrated learned weights trained on leak-free V2 partitions with cost-sensitive safety loss (Step 8.2).
         */
        val V2_WEIGHTS = floatArrayOf(
            39.898f,   //  0: lexical_conf
            32.882f,   //  1: is_exact_match
             0.777f,   //  2: unigram_log
             0.000f,   //  3: bigram_log
             0.000f,   //  4: trigram_log
            25.000f,   //  5: neural_score
            18.000f,   //  6: neural_rank_top1
             8.000f,   //  7: neural_rank_top2
             0.000f,   //  8: norm_cost
             0.000f,   //  9: typo_cost
            14.983f,   // 10: colloquial_decay
            12.000f,   // 11: is_chat_abbr
             0.000f,   // 12: spatial_likelihood
            30.005f,   // 13: is_proper_name
             8.000f,   // 14: unknown_name_decay
            10.000f,   // 15: has_name_context
             1.315f,   // 16: is_devanagari
             3.685f,   // 17: is_latin
            19.898f,   // 18: is_common_english
            25.000f,   // 19: code_switch_score
             0.000f,   // 20: is_ambiguous_cs
            -0.490f,   // 21: candidate_len_norm
             0.000f,   // 22: is_smart_mode
            17.981f,   // 23: src_exact_lexicon
             0.056f,   // 24: src_roman_variant
             0.338f,   // 25: src_neural_beam
            -0.463f,   // 26: src_error_channel
            -0.803f,   // 27: src_phonological
             0.266f,   // 28: src_akshara
            25.000f,   // 29: inter_unknownName_x_nameContext
           -60.000f,   // 30: inter_unknownName_x_englishLex
            34.712f,   // 31: inter_rawLatin_x_codeSwitch
            -0.002f,   // 32: inter_colloquial_x_editCost
             0.003f,   // 33: inter_properName_x_ordinaryLex
            29.620f,   // 34: inter_smart_x_latinScript
          -119.950f,   // 35: inter_collision_penalty
            55.000f,   // 36: is_primary_lexicon_variant
           -25.000f,   // 37: is_secondary_lexicon_variant
            30.000f,   // 38: lexicon_confidence_ratio
             0.000f,   // 39: context_available
            25.000f,   // 40: inter_primaryExact_x_modeNatural
            45.000f,   // 41: inter_primaryExact_x_noContext
           -71.855f,   // 42: inter_unknownName_x_hindiLex
           -59.237f,   // 43: inter_unknownName_x_shortToken
           -36.530f,   // 44: inter_unknownName_x_noNameContext
            34.605f,   // 45: inter_rawLatin_x_noNameContext
            14.991f,   // 46: inter_colloquial_x_modeNatural
            19.987f    // 47: inter_colloquial_x_noContext
        )

        /**
         * Multi-objective learned weights trained on leak-free V3 partitions (Step 8.3).
         * Optimizes Top-1, Top-3 visible survival, code-switch, colloquial, and name safety.
         */
        val V3_WEIGHTS = floatArrayOf(
            41.833f,   //  0: lexical_conf
            31.777f,   //  1: is_exact_match
             4.964f,   //  2: unigram_log
             4.000f,   //  3: bigram_log
             3.000f,   //  4: trigram_log
            25.000f,   //  5: neural_score
            18.000f,   //  6: neural_rank_top1
             8.000f,   //  7: neural_rank_top2
             0.000f,   //  8: norm_cost
             0.000f,   //  9: typo_cost
            16.000f,   // 10: colloquial_decay
            12.002f,   // 11: is_chat_abbr
             0.000f,   // 12: spatial_likelihood
            30.000f,   // 13: is_proper_name
             8.000f,   // 14: unknown_name_decay
            10.000f,   // 15: has_name_context
             5.267f,   // 16: is_devanagari
             3.733f,   // 17: is_latin
            19.780f,   // 18: is_common_english
            25.000f,   // 19: code_switch_score
             0.000f,   // 20: is_ambiguous_cs
            -0.198f,   // 21: candidate_len_norm
             0.000f,   // 22: is_smart_mode
            15.997f,   // 23: src_exact_lexicon
             0.283f,   // 24: src_roman_variant
             0.872f,   // 25: src_neural_beam
             0.068f,   // 26: src_error_channel
            -0.243f,   // 27: src_phonological
             0.214f,   // 28: src_akshara
            25.000f,   // 29: inter_unknownName_x_nameContext
           -60.000f,   // 30: inter_unknownName_x_englishLex
            34.698f,   // 31: inter_rawLatin_x_codeSwitch
            -0.005f,   // 32: inter_colloquial_x_editCost
             0.000f,   // 33: inter_properName_x_ordinaryLex
            14.816f,   // 34: inter_smart_x_latinScript
          -119.896f,   // 35: inter_collision_penalty
            50.000f,   // 36: is_canonical_lexicon_entry
           -20.000f,   // 37: is_secondary_lexicon_variant
            25.000f,   // 38: lexicon_confidence_ratio
             4.000f,   // 39: context_available
            20.000f,   // 40: inter_primaryExact_x_modeNatural
            10.000f,   // 41: inter_primaryExact_x_noContext
           -74.984f,   // 42: inter_unknownName_x_hindiLex
           -59.985f,   // 43: inter_unknownName_x_shortToken
           -25.000f,   // 44: inter_unknownName_x_noNameContext
            24.826f,   // 45: inter_rawLatin_x_englishContext
            20.000f,   // 46: inter_colloquial_x_nativeScript
             9.996f    // 47: inter_colloquial_x_highFrequency
        )

        val DEFAULT_WEIGHTS = V3_WEIGHTS
    }

    /**
     * Extracts the 36-dimensional feature vector into a reusable pre-allocated buffer
     * for zero-allocation runtime performance.
     */
    fun extractFeaturesInto(
        candidate: CandidateLattice.LatticeCandidate,
        rawLatinInput: String,
        precedingWords: List<String>,
        isSmartMode: Boolean,
        outFeats: FloatArray
    ) {
        require(outFeats.size >= 36) { "outFeats buffer must have at least 36 elements" }

        val sources = candidate.sources
        val text = candidate.text
        val isLatin = candidate.sources.contains(CandidateSource.RAW_LATIN) || text.any { it in 'a'..'z' || it in 'A'..'Z' }
        val isDeva = text.any { it in '\u0900'..'\u097f' }
        val isCommonEng = isLatin && codeSwitchModel.isCommonEnglishWord(text)

        val hasNameCtx = precedingWords.any { it.lowercase() in UnknownNamePhoneticGenerator.NAME_CONTEXT_TRIGGERS }
        val csScore = codeSwitchModel.computeCodeSwitchScore(rawLatinInput, precedingWords)
        val isAmbigCs = codeSwitchModel.isAmbiguousCrossScript(rawLatinInput)

        // 0. lexical_conf
        val rawLex = if (isLatin) {
            if (isCommonEng) {
                if (isAmbigCs && csScore < 100f) 40f else 100f
            } else 0f
        } else {
            if (candidate.lexicalConfidence > 100) {
                (candidate.lexicalConfidence * 0.5f).coerceIn(0f, 100f)
            } else {
                candidate.lexicalConfidence.toFloat().coerceIn(0f, 100f)
            }
        }
        outFeats[0] = rawLex / 100f

        // 1. is_exact_match
        val isExact = (CandidateSource.EXACT_LEXICON in sources && candidate.romanEditCost == 0f) ||
                CandidateSource.PROPER_NAME in sources || isCommonEng
        outFeats[1] = if (isExact) 1f else 0f

        // 2. unigram_log
        outFeats[2] = if (ngramModel != null) {
            ngramModel.unigramScore(text) / 100f
        } else if (!isLatin) {
            minOf(1f, text.length / 6f)
        } else 0f

        // 3. bigram_log
        outFeats[3] = if (ngramModel != null && precedingWords.isNotEmpty()) {
            ngramModel.bigramScore(precedingWords.last(), text) / 100f
        } else 0f

        // 4. trigram_log
        outFeats[4] = if (ngramModel != null && precedingWords.size >= 2) {
            ngramModel.trigramScore(precedingWords[precedingWords.size - 2], precedingWords.last(), text) / 100f
        } else 0f

        // 5. neural_score
        outFeats[5] = minOf(1f, candidate.neuralScore / 100f)

        // 6 & 7: neural_rank
        outFeats[6] = if (candidate.neuralRank == 0) 1f else 0f
        outFeats[7] = if (candidate.neuralRank == 1) 1f else 0f

        // 8. norm_cost
        outFeats[8] = if (CandidateSource.ROMAN_VARIANT in sources) candidate.romanEditCost else 0f

        // 9. typo_cost
        outFeats[9] = if (CandidateSource.ERROR_CHANNEL in sources) candidate.romanEditCost else 0f

        // 10. colloquial_decay
        outFeats[10] = if (CandidateSource.COLLOQUIAL_VARIANT in sources) {
            exp(-0.5f * candidate.romanEditCost)
        } else 0f

        // 11. is_chat_abbr
        outFeats[11] = if (CandidateSource.CHAT_ABBREVIATION in sources) 1f else 0f

        // 12. spatial_likelihood
        outFeats[12] = if (CandidateSource.SPATIAL_TOUCH in sources) {
            exp(-0.5f * maxOf(0f, candidate.spatialCost))
        } else 0f

        // 13. is_proper_name
        outFeats[13] = if (CandidateSource.PROPER_NAME in sources) 1f else 0f

        // 14. unknown_name_decay
        outFeats[14] = if (CandidateSource.UNKNOWN_NAME_PHONETIC in sources) {
            exp(-1.5f * maxOf(0f, candidate.phoneticCost))
        } else 0f

        // 15. has_name_context
        outFeats[15] = if (hasNameCtx) 1f else 0f

        // 16. is_devanagari
        outFeats[16] = if (isDeva) 1f else 0f

        // 17. is_latin
        outFeats[17] = if (isLatin) 1f else 0f

        // 18. is_common_english
        outFeats[18] = if (isCommonEng) 1f else 0f

        // 19. code_switch_score
        outFeats[19] = minOf(1.5f, csScore / 100f)

        // 20. is_ambiguous_cs
        outFeats[20] = if (isAmbigCs) 1f else 0f

        // 21. candidate_len_norm
        outFeats[21] = minOf(2.0f, text.length / 10f)

        // 22. is_smart_mode
        outFeats[22] = if (isSmartMode) 1f else 0f

        // 23 to 28: Source one-hots
        outFeats[23] = if (CandidateSource.EXACT_LEXICON in sources) 1f else 0f
        outFeats[24] = if (CandidateSource.ROMAN_VARIANT in sources) 1f else 0f
        outFeats[25] = if (CandidateSource.NEURAL_BEAM in sources) 1f else 0f
        outFeats[26] = if (CandidateSource.ERROR_CHANNEL in sources) 1f else 0f
        outFeats[27] = if (CandidateSource.PHONOLOGICAL in sources) 1f else 0f
        outFeats[28] = if (CandidateSource.AKSHARA_FALLBACK in sources) 1f else 0f

        // 29 to 35: B4 Interactions
        outFeats[29] = outFeats[14] * outFeats[15] // unknownName x nameContext
        outFeats[30] = (if (CandidateSource.UNKNOWN_NAME_PHONETIC in sources) 1f else 0f) * outFeats[18] // unknownName x englishLex
        outFeats[31] = outFeats[17] * outFeats[19] // rawLatin x codeSwitch
        outFeats[32] = outFeats[10] * outFeats[23] // colloquial x exactLex
        outFeats[33] = outFeats[13] * outFeats[2]  // properName x ordinaryLex
        outFeats[34] = outFeats[22] * outFeats[17] // smartMode x latinScript
        outFeats[35] = if (!isLatin && isAmbigCs && csScore >= 100f) 1f else 0f // collision penalty

        // 36 to 47: V2/V3 Safety & Multi-Objective Features
        if (outFeats.size >= 48) {
            val hasCtx = precedingWords.isNotEmpty()

            if (version == 2) {
                // V2 Safety Hardened Features (Regression Authority)
                val isPrimary = (CandidateSource.EXACT_LEXICON in sources && candidate.romanEditCost == 0f && candidate.lexicalConfidence >= 180)
                outFeats[36] = if (isPrimary) 1f else 0f
                val isSecondary = (CandidateSource.EXACT_LEXICON in sources && candidate.lexicalConfidence in 1..150)
                outFeats[37] = if (isSecondary) 1f else 0f
                outFeats[38] = minOf(1f, candidate.lexicalConfidence / 200f)
                outFeats[39] = if (hasCtx) 1f else 0f
                outFeats[40] = outFeats[36] * (1f - outFeats[22])
                outFeats[41] = outFeats[36] * (1f - outFeats[39])
                val inHindiLex = isHindiLexiconWord?.invoke(rawLatinInput) ?: (rawLatinInput in CORE_SHORT_WORDS)
                outFeats[42] = if (CandidateSource.UNKNOWN_NAME_PHONETIC in sources && inHindiLex) 1f else 0f
                outFeats[43] = if (CandidateSource.UNKNOWN_NAME_PHONETIC in sources && rawLatinInput.length <= 3) 1f else 0f
                outFeats[44] = if (CandidateSource.UNKNOWN_NAME_PHONETIC in sources && !hasNameCtx) 1f else 0f
                outFeats[45] = if (outFeats[17] == 1f && outFeats[22] == 1f && !hasNameCtx) 1f else 0f
                outFeats[46] = outFeats[10] * (1f - outFeats[22])
                outFeats[47] = outFeats[10] * (1f - outFeats[39])
            } else {
                // V3 Multi-Objective Corrected Features
                // 36. is_canonical_lexicon_entry
                val isCanonical = candidate.isCanonicalLexiconEntry ||
                    (CandidateSource.EXACT_LEXICON in sources && candidate.romanEditCost == 0f && candidate.lexicalConfidence >= 180)
                outFeats[36] = if (isCanonical) 1f else 0f

                // 37. is_secondary_lexicon_variant
                val ordinal = candidate.lexiconVariantOrdinal
                val isSecondary = (ordinal > 0) ||
                    (CandidateSource.EXACT_LEXICON in sources && candidate.lexicalConfidence in 1..150)
                outFeats[37] = if (isSecondary) 1f else 0f

                // 38. lexicon_confidence_ratio
                outFeats[38] = minOf(1f, candidate.lexicalConfidence / 200f)

                // 39. context_available
                outFeats[39] = if (hasCtx) 1f else 0f

                // 40. inter_primaryExact_x_modeNatural
                outFeats[40] = outFeats[36] * (1f - outFeats[22])

                // 41. inter_primaryExact_x_noContext
                outFeats[41] = outFeats[36] * (1f - outFeats[39])

                // Pure unknown name condition: MUST NOT be in EXACT_LEXICON or PROPER_NAME!
                val isPureUnkName = CandidateSource.UNKNOWN_NAME_PHONETIC in sources &&
                    CandidateSource.EXACT_LEXICON !in sources &&
                    CandidateSource.PROPER_NAME !in sources
                val inHindiLex = isHindiLexiconWord?.invoke(rawLatinInput) ?: (rawLatinInput in CORE_SHORT_WORDS)

                // 42. inter_unknownName_x_hindiLex
                outFeats[42] = if (isPureUnkName && inHindiLex) 1f else 0f

                // 43. inter_unknownName_x_shortToken
                outFeats[43] = if (isPureUnkName && rawLatinInput.length <= 3) 1f else 0f

                // 44. inter_unknownName_x_noNameContext (Modulated by phonetic decay, NOT blanket veto)
                outFeats[44] = if (isPureUnkName && !hasNameCtx) outFeats[14] else 0f

                // 45. inter_rawLatin_x_englishContext (Boost Latin in SMART mode ONLY when English or CS evidence exists)
                val hasEngEvidence = (outFeats[18] == 1f || csScore >= 80f)
                outFeats[45] = if (outFeats[17] == 1f && outFeats[22] == 1f && hasEngEvidence) 1f else 0f

                // 46. inter_colloquial_x_nativeScript (Colloquial variants in native Hindi script)
                outFeats[46] = if (CandidateSource.COLLOQUIAL_VARIANT in sources && isDeva) outFeats[10] else 0f

                // 47. inter_colloquial_x_highFrequency (Colloquial variants with frequency evidence)
                outFeats[47] = if (CandidateSource.COLLOQUIAL_VARIANT in sources) outFeats[2] else 0f
            }
        }
    }

    /**
     * Extracts feature vector into a freshly allocated FloatArray matching weights dimension.
     */
    fun extractFeatures(
        candidate: CandidateLattice.LatticeCandidate,
        rawLatinInput: String,
        precedingWords: List<String>,
        isSmartMode: Boolean
    ): FloatArray {
        val feats = FloatArray(weights.size)
        extractFeaturesInto(candidate, rawLatinInput, precedingWords, isSmartMode, feats)
        return feats
    }

    /**
     * Scores a single candidate using the learned linear dot-product.
     */
    fun scoreCandidate(
        candidate: CandidateLattice.LatticeCandidate,
        rawLatinInput: String,
        precedingWords: List<String>,
        isSmartMode: Boolean
    ): Float {
        val feats = extractFeatures(candidate, rawLatinInput, precedingWords, isSmartMode)
        var score = bias
        val numFeatures = minOf(feats.size, weights.size)
        for (i in 0 until numFeatures) {
            score += feats[i] * weights[i]
        }
        return score
    }

    /**
     * Ranks all candidates in a [CandidateLattice] using the learned ranker.
     * Enforces deterministic tie-breaking and smart raw-Latin visibility.
     */
    fun rank(
        lattice: CandidateLattice,
        rawLatinInput: String,
        precedingWords: List<String>,
        language: TransliterationLanguage = TransliterationLanguage.HINDI,
        isSmartMode: Boolean = false,
        enforceSmartRawLatinVisible: Boolean = false
    ): List<TransliterationCandidate> {
        if (lattice.isEmpty) return emptyList()

        val numFeatures = weights.size
        val tempFeats = FloatArray(numFeatures)

        for (candidate in lattice.candidates()) {
            extractFeaturesInto(candidate, rawLatinInput, precedingWords, isSmartMode, tempFeats)
            var score = bias
            for (i in 0 until numFeatures) {
                score += tempFeats[i] * weights[i]
            }
            candidate.finalScore = score
        }

        // Sort deterministically:
        // 1. Descending by learned final score
        // 2. Descending by source provenance priority
        // 3. Descending by lexical confidence
        // 4. Ascending by Unicode text (stable, platform-independent lexicographical order)
        val candidates = lattice.candidates()
            .sortedWith(
                compareByDescending<CandidateLattice.LatticeCandidate> { it.finalScore }
                    .thenByDescending { ContextualHindiRanker.sourcePriority(it.sources) }
                    .thenByDescending { it.lexicalConfidence }
                    .thenBy { it.text }
            )
            .map { entry ->
                val hasLatin = entry.text.any { it in 'a'..'z' || it in 'A'..'Z' }
                TransliterationCandidate(
                    commitText = entry.text,
                    language = language,
                    script = if (entry.sources.contains(CandidateSource.RAW_LATIN) || hasLatin) "Latn" else "Deva",
                    transliterationScore = entry.finalScore.toInt().coerceIn(0, 255),
                    source = entry.sources.joinToString(",") { it.name }
                )
            }

        // Product Safety Invariant (Phase 8 Step 4B.2 Part 8):
        // In SMART/Hinglish mode, exact RAW_LATIN / verbatim input must remain visible
        // in the top 3 suggestion strip slots.
        if (enforceSmartRawLatinVisible && candidates.size > 3) {
            val latinIndex = candidates.indexOfFirst {
                it.source.contains(CandidateSource.RAW_LATIN.name) || it.commitText.equals(rawLatinInput, ignoreCase = true)
            }
            if (latinIndex > 2) {
                val latinCand = candidates[latinIndex]
                val result = ArrayList<TransliterationCandidate>(candidates.size)
                result.add(candidates[0])
                result.add(candidates[1])
                result.add(latinCand)
                for (i in candidates.indices) {
                    if (i != 0 && i != 1 && i != latinIndex) {
                        result.add(candidates[i])
                    }
                }
                return result
            }
        }

        return candidates
    }
}
