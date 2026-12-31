package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import java.text.Normalizer

/**
 * Contextual Hindi Ranker — HINDI_DECODER_V2 Component 5.
 *
 * Multi-signal deterministic ranker that replaces the previous flat-score ranking
 * with context-aware scoring. This is the core quality improvement driver.
 *
 * Score Formula:
 * ```
 * finalScore = exactMatchBonus
 *            + lexicalConfidence
 *            + unigramFrequency
 *            + bigramScore(prev → candidate)
 *            + trigramScore(prev2, prev1 → candidate)
 *            + neuralScoreContribution
 *            + romanVariantConfidence
 *            + properNamePrior
 *            - errorChannelPenalty
 *            - ambiguityPenalty
 *            + codeSwitchPrior
 *            + phonologicalScore
 *            + aksharaFallbackScore
 * ```
 *
 * Design:
 * - Each component is independently inspectable via [RankerDebugOutput].
 * - Compact offline language-model assets only; no cloud calls.
 * - Consumes [CandidateLattice] and produces sorted candidates.
 * - Deterministic: same inputs → same output, always.
 */
class ContextualHindiRanker(
    private val ngramModel: HindiNgramModel? = null,
    private val codeSwitchModel: CodeSwitchModel = CodeSwitchModel.default(),
    val learnedRanker: LearnedCandidateRanker? = null
) {

    /**
     * Debug output for inspecting individual score components per candidate.
     * Only populated in test/debug builds.
     */
    data class RankerDebugOutput(
        val text: String,
        val exactMatchBonus: Float,
        val lexicalConfidence: Float,
        val unigramScore: Float,
        val bigramScore: Float,
        val trigramScore: Float,
        val neuralContribution: Float,
        val romanVariantBonus: Float,
        val properNamePrior: Float,
        val errorPenalty: Float,
        val ambiguityPenalty: Float,
        val codeSwitchPrior: Float,
        val phonologicalScore: Float,
        val aksharaScore: Float,
        val spatialScore: Float = 0f,
        val unknownNameScore: Float = 0f,
        val finalScore: Float,
        // Step 7 Feature Trace Diagnostics (Zero hidden terms)
        val rawFeatures: Map<String, Float> = emptyMap(),
        val calibratedFeatures: Map<String, Float> = emptyMap(),
        val contributions: Map<String, Float> = emptyMap()
    )

    /** Scoring weights — calibrated integer-domain weights for deterministic scoring. */
    object Weights {
        const val EXACT_MATCH_BONUS = 50f
        const val LEXICAL_CONFIDENCE_SCALE = 1.0f
        const val UNIGRAM_SCALE = 0.3f
        const val BIGRAM_SCALE = 1.2f
        const val TRIGRAM_SCALE = 1.5f
        const val NEURAL_SCORE_SCALE = 0.8f
        const val NEURAL_RANK_BOOST_TOP1 = 20f
        const val NEURAL_RANK_BOOST_TOP2 = 10f
        const val ROMAN_VARIANT_BONUS = 15f

        // --- Step 7 Calibrated Weights ---
        const val CALIBRATED_EXACT_MATCH_SCALE = 35f
        const val CALIBRATED_LEXICAL_SCALE = 50f
        const val CALIBRATED_PROPER_NAME_SCALE = 30f
        const val CALIBRATED_COLLOQUIAL_SCALE = 8f
        const val CALIBRATED_UNKNOWN_NAME_ISOLATED_SCALE = 8f
        const val CALIBRATED_UNKNOWN_NAME_CONTEXT_SCALE = 22f
        const val CALIBRATED_SPATIAL_SCALE = 12f
        const val CALIBRATED_CODE_SWITCH_SCALE = 25f

        /**
         * Deprecated temporary engineering prior for colloquial variant candidates.
         * Replaced in Step 7 by continuous exponential decay [CALIBRATED_COLLOQUIAL_SCALE].
         */
        const val TEMP_COLLOQUIAL_VARIANT_BONUS = 0f

        /**
         * Deprecated temporary engineering prior for chat abbreviation candidates.
         */
        const val TEMP_CHAT_ABBREVIATION_BONUS = 0f

        @Deprecated("Renamed to TEMP_COLLOQUIAL_VARIANT_BONUS as this is an uncalibrated prior.", ReplaceWith("TEMP_COLLOQUIAL_VARIANT_BONUS"))
        const val COLLOQUIAL_VARIANT_BONUS = TEMP_COLLOQUIAL_VARIANT_BONUS

        @Deprecated("Renamed to TEMP_CHAT_ABBREVIATION_BONUS as this is an uncalibrated prior.", ReplaceWith("TEMP_CHAT_ABBREVIATION_BONUS"))
        const val CHAT_ABBREVIATION_BONUS = TEMP_CHAT_ABBREVIATION_BONUS

        const val PROPER_NAME_PRIOR = 30f
        const val ERROR_CHANNEL_PENALTY_SCALE = 25f
        const val AMBIGUITY_PENALTY = 10f
        const val CODE_SWITCH_PRIOR = 5f
        const val PHONOLOGICAL_SCALE = 0.5f
        const val AKSHARA_FALLBACK_BASELINE = 30f
        const val ENCLITIC_START_PENALTY = 60f
        const val CROSS_SCRIPT_COLLISION_PENALTY = 150f

        /**
         * Deprecated temporary engineering prior for unknown proper-name phonetic candidates.
         * Replaced in Step 7 by calibrated phonetic quality [CALIBRATED_UNKNOWN_NAME_ISOLATED_SCALE].
         */
        const val TEMP_UNKNOWN_NAME_PHONETIC_PRIOR = 35f

        /**
         * Deprecated temporary engineering prior for spatial touch evidence.
         * Replaced in Step 7 by calibrated Gaussian likelihood [CALIBRATED_SPATIAL_SCALE].
         */
        const val TEMP_SPATIAL_WEIGHT = 10f
        const val TEMP_SPATIAL_PENALTY_SCALE = 5f
    }

    private val encliticParticles = setOf("ही", "भी", "तो")

    /**
     * Rank candidates from a [CandidateLattice] using multi-signal scoring.
     *
     * @param lattice The candidate lattice with merged multi-source candidates.
     * @param rawLatinInput The original Roman input (for exact-match detection).
     * @param precedingWords Previous committed words for n-gram context.
     * @param language Target transliteration language.
     * @param debug If true, populates [debugOutputs] with per-candidate breakdowns.
     * @return Sorted list of [TransliterationCandidate], highest score first.
     */
    fun rank(
        lattice: CandidateLattice,
        rawLatinInput: String,
        precedingWords: List<String>,
        language: TransliterationLanguage = TransliterationLanguage.HINDI,
        debug: Boolean = false,
        enforceSmartRawLatinVisible: Boolean = false
    ): List<TransliterationCandidate> {
        if (lattice.isEmpty) return emptyList()

        val debugOutputs = if (debug) mutableListOf<RankerDebugOutput>() else null
        val lastWord = precedingWords.lastOrNull()?.trim() ?: ""
        val secondLastWord = if (precedingWords.size >= 2) precedingWords[precedingWords.size - 2].trim() else ""

        val csScore = codeSwitchModel.computeCodeSwitchScore(rawLatinInput, precedingWords)
        val isAmbiguous = codeSwitchModel.isAmbiguousCrossScript(rawLatinInput)

        for (candidate in lattice.candidates()) {
            val isLatin = CandidateSource.RAW_LATIN in candidate.sources
            val isEnglishMatch = isLatin && codeSwitchModel.isCommonEnglishWord(candidate.text)

            // 1. Exact match bonus: candidate came from exact lexicon match or recognized English word or Proper Name
            val isExact = (CandidateSource.EXACT_LEXICON in candidate.sources && candidate.romanEditCost == 0f) ||
                    CandidateSource.PROPER_NAME in candidate.sources || isEnglishMatch
            val exactBonus = if (isExact) Weights.EXACT_MATCH_BONUS else 0f

            // 2. Lexical confidence (normalized to 0..100)
            val rawLex = if (isLatin) {
                if (isEnglishMatch) {
                    if (isAmbiguous && csScore < 100f) {
                        40f // Ambiguous word without English collocation: lower Latin prior
                    } else {
                        100f // Pure English word or English collocation: full lexicon confidence
                    }
                } else 0f
            } else {
                if (candidate.lexicalConfidence > 100) {
                    (candidate.lexicalConfidence * 0.5f).coerceIn(0f, 100f)
                } else {
                    candidate.lexicalConfidence.toFloat().coerceIn(0f, 100f)
                }
            }
            val lexConf = rawLex * Weights.LEXICAL_CONFIDENCE_SCALE

            // 3. Unigram frequency from n-gram model
            val unigramScore = if (ngramModel != null) {
                ngramModel.unigramScore(candidate.text) * Weights.UNIGRAM_SCALE
            } else 0f

            // 4. Bigram: P(candidate | lastWord)
            val bigramScore = if (ngramModel != null && lastWord.isNotEmpty()) {
                ngramModel.bigramScore(lastWord, candidate.text) * Weights.BIGRAM_SCALE
            } else 0f

            // 5. Trigram: P(candidate | secondLastWord, lastWord)
            val triScore = if (ngramModel != null && lastWord.isNotEmpty() && secondLastWord.isNotEmpty()) {
                ngramModel.trigramScore(secondLastWord, lastWord, candidate.text) * Weights.TRIGRAM_SCALE
            } else 0f

            // 6. Neural contribution (score + rank bonus)
            val neuralContrib = if (candidate.neuralScore > 0) {
                val rankBoost = when (candidate.neuralRank) {
                    0 -> Weights.NEURAL_RANK_BOOST_TOP1
                    1 -> Weights.NEURAL_RANK_BOOST_TOP2
                    else -> 0f
                }
                (candidate.neuralScore * Weights.NEURAL_SCORE_SCALE) + rankBoost
            } else 0f

            // 7. Roman variant bonus (input normalization or error channel found this)
            val romanBonus = if (CandidateSource.ROMAN_VARIANT in candidate.sources) {
                Weights.ROMAN_VARIANT_BONUS
            } else 0f

            // 7b. Colloquial variant prior (Step 7 calibrated continuous decay)
            val colloquialBonus = if (CandidateSource.COLLOQUIAL_VARIANT in candidate.sources) {
                (kotlin.math.exp(-0.5 * candidate.romanEditCost.toDouble()) * Weights.CALIBRATED_COLLOQUIAL_SCALE).toFloat()
            } else 0f

            // 7c. Chat abbreviation prior (temporary engineering prior)
            val chatBonus = if (CandidateSource.CHAT_ABBREVIATION in candidate.sources) {
                Weights.TEMP_CHAT_ABBREVIATION_BONUS
            } else 0f

            // 8. Proper name prior
            val namePrior = if (CandidateSource.PROPER_NAME in candidate.sources) {
                Weights.PROPER_NAME_PRIOR
            } else 0f

            // 8b. Unknown proper name phonetic prior (Step 7 calibrated phonetic quality)
            val unknownNameScore = if (CandidateSource.UNKNOWN_NAME_PHONETIC in candidate.sources) {
                val hasNameContext = precedingWords.any { it.lowercase() in UnknownNamePhoneticGenerator.NAME_CONTEXT_TRIGGERS }
                val phonoQ = kotlin.math.exp(-1.5 * maxOf(0.0, candidate.phoneticCost.toDouble())).toFloat()
                if (hasNameContext) {
                    (Weights.CALIBRATED_UNKNOWN_NAME_ISOLATED_SCALE + Weights.CALIBRATED_UNKNOWN_NAME_CONTEXT_SCALE) * phonoQ
                } else {
                    Weights.CALIBRATED_UNKNOWN_NAME_ISOLATED_SCALE * phonoQ
                }
            } else 0f

            // 9. Error channel penalty (higher edit cost = more penalty)
            val errorPenalty = if (CandidateSource.ERROR_CHANNEL in candidate.sources && candidate.romanEditCost > 0f) {
                candidate.romanEditCost * Weights.ERROR_CHANNEL_PENALTY_SCALE
            } else 0f

            // 10. Ambiguity penalty (multiple sources disagree)
            val ambiguityPenalty = if (candidate.sources.size == 1 && candidate.sources.first() == CandidateSource.AKSHARA_FALLBACK) {
                Weights.AMBIGUITY_PENALTY // Only Akshara — likely lower quality
            } else 0f

            // 11. Code-switch prior (calculated via CodeSwitchModel)
            val csPrior = if (CandidateSource.RAW_LATIN in candidate.sources) {
                csScore
            } else 0f

            // 12. Phonological score
            val phonoScore = candidate.phonologicalScore * Weights.PHONOLOGICAL_SCALE

            // 13. Akshara fallback
            val aksharaScore = if (CandidateSource.AKSHARA_FALLBACK in candidate.sources) {
                Weights.AKSHARA_FALLBACK_BASELINE
            } else 0f

            // 14. Enclitic start penalty: Hindi enclitic particles (ही, भी, तो) cannot begin a sentence
            val encliticPenalty = if (precedingWords.isEmpty() && candidate.text in encliticParticles) {
                Weights.ENCLITIC_START_PENALTY
            } else 0f

            // 15. Cross-script collision penalty: if context clearly indicates an English collocation
            // for an ambiguous token, suppress false transliteration to Devanagari
            val collisionPenalty = if (CandidateSource.RAW_LATIN !in candidate.sources &&
                codeSwitchModel.isAmbiguousCrossScript(rawLatinInput) &&
                csScore >= 100f) {
                Weights.CROSS_SCRIPT_COLLISION_PENALTY
            } else 0f

            // 16. Spatial touch evidence modulation (Step 7 calibrated Gaussian likelihood ratio)
            val spatialScore = if (CandidateSource.SPATIAL_TOUCH in candidate.sources) {
                if (candidate.spatialCost < 5f) {
                    (kotlin.math.exp(-candidate.spatialCost.toDouble()) * Weights.CALIBRATED_SPATIAL_SCALE).toFloat()
                } else 0f
            } else 0f

            // Composite score: Learned linear ranker or calibrated baseline sum
            val finalScore = if (learnedRanker != null) {
                learnedRanker.scoreCandidate(candidate, rawLatinInput, precedingWords, isSmartMode = enforceSmartRawLatinVisible)
            } else {
                exactBonus + lexConf + unigramScore + bigramScore + triScore +
                    neuralContrib + romanBonus + colloquialBonus + chatBonus + namePrior + unknownNameScore -
                    errorPenalty - ambiguityPenalty + csPrior + phonoScore + aksharaScore -
                    encliticPenalty - collisionPenalty + spatialScore
            }

            candidate.finalScore = finalScore
            candidate.contextScore = bigramScore + triScore

            val rawFeats = mapOf(
                "lexicalConfidence" to candidate.lexicalConfidence.toFloat(),
                "neuralScore" to candidate.neuralScore.toFloat(),
                "neuralRank" to candidate.neuralRank.toFloat(),
                "romanEditCost" to candidate.romanEditCost,
                "phoneticCost" to candidate.phoneticCost,
                "spatialCost" to candidate.spatialCost,
                "csScore" to csScore
            )
            val calFeats = mapOf(
                "f_exact" to (if (isExact) 1.0f else 0.0f),
                "f_lexical" to (rawLex / 100.0f).coerceIn(0f, 1f),
                "f_spatial" to (if (candidate.spatialCost < 5f) kotlin.math.exp(-candidate.spatialCost.toDouble()).toFloat() else 0f),
                "f_colloquial" to (if (CandidateSource.COLLOQUIAL_VARIANT in candidate.sources) kotlin.math.exp(-0.5 * candidate.romanEditCost.toDouble()).toFloat() else 0f)
            )
            val contribs = mapOf(
                "exactBonus" to exactBonus,
                "lexConf" to lexConf,
                "context" to (unigramScore + bigramScore + triScore),
                "neuralContrib" to neuralContrib,
                "namePrior" to namePrior,
                "colloquialBonus" to colloquialBonus,
                "unknownNameScore" to unknownNameScore,
                "spatialScore" to spatialScore,
                "csPrior" to csPrior
            )

            debugOutputs?.add(
                RankerDebugOutput(
                    text = candidate.text,
                    exactMatchBonus = exactBonus,
                    lexicalConfidence = lexConf,
                    unigramScore = unigramScore,
                    bigramScore = bigramScore,
                    trigramScore = triScore,
                    neuralContribution = neuralContrib,
                    romanVariantBonus = romanBonus,
                    properNamePrior = namePrior,
                    errorPenalty = errorPenalty,
                    ambiguityPenalty = ambiguityPenalty,
                    codeSwitchPrior = csPrior,
                    phonologicalScore = phonoScore,
                    aksharaScore = aksharaScore,
                    spatialScore = spatialScore,
                    unknownNameScore = unknownNameScore,
                    finalScore = finalScore,
                    rawFeatures = rawFeats,
                    calibratedFeatures = calFeats,
                    contributions = contribs
                )
            )
        }

        // Store debug output for test inspection
        lastDebugOutputs = debugOutputs

        // Sort deterministically:
        // 1. Descending by final score
        // 2. Descending by source provenance priority (exact lexicon > proper name > ...)
        // 3. Descending by lexical confidence
        // 4. Ascending by Unicode text (stable, platform-independent lexicographical order)
        val candidates = lattice.candidates()
            .sortedWith(
                compareByDescending<CandidateLattice.LatticeCandidate> { it.finalScore }
                    .thenByDescending { sourcePriority(it.sources) }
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
        // in the top 3 suggestion strip slots so users can always select what they typed.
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

    /** Debug outputs from the last [rank] call (only populated when debug=true). */
    var lastDebugOutputs: List<RankerDebugOutput>? = null
        private set

    companion object {
        /**
         * Source precedence tie-breaker when final scores are identical.
         * Prioritizes exact lexicon and proper names over synthetic fallbacks.
         */
        fun sourcePriority(sources: Set<CandidateSource>): Int {
            return when {
                CandidateSource.EXACT_LEXICON in sources -> 10
                CandidateSource.PROPER_NAME in sources -> 9
                CandidateSource.ROMAN_VARIANT in sources -> 8
                CandidateSource.NEURAL_BEAM in sources -> 7
                CandidateSource.COLLOQUIAL_VARIANT in sources -> 6
                CandidateSource.CHAT_ABBREVIATION in sources -> 5
                CandidateSource.SPATIAL_TOUCH in sources -> 4
                CandidateSource.UNKNOWN_NAME_PHONETIC in sources -> 3
                CandidateSource.ERROR_CHANNEL in sources -> 2
                CandidateSource.PHONOLOGICAL in sources -> 1
                CandidateSource.AKSHARA_FALLBACK in sources -> 0
                else -> -1
            }
        }
    }
}
