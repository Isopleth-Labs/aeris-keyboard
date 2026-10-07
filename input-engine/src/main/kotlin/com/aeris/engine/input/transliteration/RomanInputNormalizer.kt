package com.aeris.engine.input.transliteration

/**
 * Normalization operation applied to a Roman input sequence.
 */
enum class NormalizationOp {
    /** Raw unmodified input (cost = 0.0). */
    NONE,

    /** Expressive elongation collapsed to canonical length (e.g. "kyaaa" -> "kya"). */
    ELONGATION_COLLAPSE,

    /** Expressive elongation collapsed preserving vowel length matra (e.g. "kyaaa" -> "kyaa", "soooch" -> "sooch"). */
    LENGTH_PRESERVING_COLLAPSE,

    /** Ambiguous doubled consonant collapse (e.g. "patta" -> "pata" with cost > 0). */
    GEMINATE_COLLAPSE,

    /** Multiple non-adjacent expressive runs collapsed. */
    MULTI_RUN_COLLAPSE
}

/**
 * A single bounded normalization hypothesis with provenance.
 *
 * @param rawRoman The original unmodified Roman input.
 * @param normalizedRoman The normalized Roman form.
 * @param operation The structural operation applied.
 * @param cost Cost penalty associated with this normalization hypothesis (0.0 for raw).
 * @param changedSpans List of character index ranges in [rawRoman] that were modified.
 */
data class NormalizationHypothesis(
    val rawRoman: String,
    val normalizedRoman: String,
    val operation: NormalizationOp,
    val cost: Float,
    val changedSpans: List<IntRange> = emptyList()
)

/**
 * Result of normalization containing the raw input and bounded hypotheses.
 *
 * @param rawRoman The original unmodified Roman input.
 * @param hypotheses Bounded ordered list of normalization hypotheses.
 */
data class NormalizationResult(
    val rawRoman: String,
    val hypotheses: List<NormalizationHypothesis>
) {
    /**
     * Ordered list of unique candidate strings across hypotheses.
     * Guaranteed: rawRoman is always included in this list.
     */
    val normalizedCandidates: List<String>
        get() = hypotheses.map { it.normalizedRoman }.distinct()

    /** True if any hypothesis performed a non-NONE normalization. */
    val wasNormalized: Boolean
        get() = hypotheses.any { it.operation != NormalizationOp.NONE }
}

/**
 * Character run metadata in a Roman input sequence.
 */
internal data class CharRun(
    val char: Char,
    val length: Int,
    val startIndex: Int,
    val endIndex: Int // exclusive
)

/**
 * Roman Input Normalizer for Hindi Transliteration (HINDI_DECODER_V2 Component 1).
 *
 * Normalizes colloquial Roman spelling variations **before** candidate generation.
 * This handles expressive elongation patterns common in Hindi chat:
 * - `kyaaa` -> `kya` / `kyaa`
 * - `bahuttt` -> `bahut`
 * - `acchaaa` -> `accha` / `acchaa` (strictly protects doubled consonants)
 * - `hellooo` -> `hello`
 * - `pleaseee` -> `please`
 *
 * Non-Destructive Invariants:
 * 1. RAW ROMAN INPUT MUST REMAIN THE SOURCE OF TRUTH — raw input is always preserved
 *    as a primary hypothesis with cost = 0.0 and operation = NONE.
 * 2. Does NOT commit normalization to editor text — only affects candidate lookup.
 * 3. Preserves legitimate doubled consonants (`accha`, `patta`, `ganna`, `pakka`).
 * 4. Preserves legitimate Hindi vowel length distinctions (`aa` != `a`, `ee` != `e`).
 * 5. Maximum 3 non-identical normalized alternatives per input (<= 4 total hypotheses).
 * 6. Deduplicates identical hypotheses and prevents combinatorial explosion.
 * 7. Bounded allocation: safe against pathological inputs (e.g. 5,000+ repeating chars).
 * 8. Stateless and thread-safe.
 */
object RomanInputNormalizer {

    /**
     * Maximum repetition count for any single character before it is considered
     * expressive elongation. Characters repeated more than this threshold are
     * collapsed to the threshold count.
     */
    private const val MAX_CHAR_REPEAT = 2

    /** Maximum allowed normalized hypotheses per input (excluding raw input). */
    const val MAX_NORMALIZED_ALTERNATIVES = 3

    /**
     * Legitimate Hindi-Roman doubled consonant bigrams that must NOT be collapsed
     * during elongation normalization. These represent real phonological distinctions
     * in Devanagari:
     * - `cc` -> च्च (as in accha)
     * - `dd` -> ड्ड / द्द
     * - `kk` -> क्क (as in pakka)
     * - `ll` -> ल्ल (as in alla, dillagi)
     * - `mm` -> म्म (as in chammach)
     * - `nn` -> न्न (as in anna, ganna)
     * - `pp` -> प्प
     * - `rr` -> र्र
     * - `ss` -> स्स (as in gussa, hissa)
     * - `tt` -> त्त / ट्ट (as in patta, kutta)
     */
    val LEGITIMATE_DOUBLED_CONSONANTS = setOf(
        'c', 'd', 'k', 'l', 'm', 'n', 'p', 'r', 's', 't'
    )

    /**
     * Vowels that have legitimate Hindi length distinctions in Roman form.
     * `a`/`aa`, `e`/`ee`, `o`/`oo`, `i`/`ii`, `u`/`uu` all represent different matras.
     * Two repetitions are always valid; three or more is elongation.
     */
    val HINDI_LENGTH_VOWELS = setOf('a', 'e', 'i', 'o', 'u')

    /**
     * Normalize a Roman input, producing bounded normalization hypotheses.
     *
     * @param rawRoman Raw ASCII keystrokes from user (e.g. "kyaaa", "bahuttt", "patta").
     * @param includeAmbiguousGeminates If true, generates ambiguous single-consonant
     *        alternative hypotheses for doubled consonants (e.g. "patta" -> "pata" with cost > 0).
     *        If false, preserves doubled consonants without generating alternative collapse.
     * @return [NormalizationResult] containing bounded hypotheses.
     */
    fun normalize(
        rawRoman: String,
        includeAmbiguousGeminates: Boolean = false
    ): NormalizationResult {
        val input = rawRoman.lowercase().trim()
        if (input.length <= 2) {
            val rawHypo = NormalizationHypothesis(
                rawRoman = input,
                normalizedRoman = input,
                operation = NormalizationOp.NONE,
                cost = 0.0f
            )
            return NormalizationResult(rawRoman = input, hypotheses = listOf(rawHypo))
        }

        val runs = extractRuns(input)
        val hasElongation = runs.any { it.length > MAX_CHAR_REPEAT }
        val hasDoubledConsonants = runs.any { it.length == 2 && it.char in LEGITIMATE_DOUBLED_CONSONANTS }

        if (!hasElongation && (!includeAmbiguousGeminates || !hasDoubledConsonants)) {
            val rawHypo = NormalizationHypothesis(
                rawRoman = input,
                normalizedRoman = input,
                operation = NormalizationOp.NONE,
                cost = 0.0f
            )
            return NormalizationResult(rawRoman = input, hypotheses = listOf(rawHypo))
        }

        return generateBoundedHypotheses(input, runs, includeAmbiguousGeminates)
    }

    /**
     * Explicit API for generating all bounded hypotheses (including ambiguous geminates).
     */
    fun generateHypotheses(rawRoman: String): NormalizationResult {
        return normalize(rawRoman, includeAmbiguousGeminates = true)
    }

    /**
     * Extract consecutive character runs with index spans.
     */
    internal fun extractRuns(input: String): List<CharRun> {
        if (input.isEmpty()) return emptyList()
        val runs = ArrayList<CharRun>()
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            var runLength = 1
            while (i + runLength < input.length && input[i + runLength] == ch) {
                runLength++
            }
            runs.add(CharRun(ch, runLength, i, i + runLength))
            i += runLength
        }
        return runs
    }

    /**
     * Generate bounded non-destructive hypotheses:
     * - Raw input is always preserved (cost = 0.0, operation = NONE).
     * - At most 3 non-identical alternatives.
     * - Geminates (runs of length 2) are protected from destructive corruption.
     */
    private fun generateBoundedHypotheses(
        input: String,
        runs: List<CharRun>,
        includeAmbiguousGeminates: Boolean
    ): NormalizationResult {
        val hypotheses = ArrayList<NormalizationHypothesis>(4)
        val seenStrings = HashSet<String>(4)

        // 1. Raw Roman is always Hypothesis 0 (or primary baseline)
        val rawHypo = NormalizationHypothesis(
            rawRoman = input,
            normalizedRoman = input,
            operation = NormalizationOp.NONE,
            cost = 0.0f
        )

        val hasElongation = runs.any { it.length > MAX_CHAR_REPEAT }

        if (hasElongation) {
            // Elongation Case (e.g. kyaaa, bahuttt, acchaaa, soooo)

            // A. Minimal canonical form: collapse 3+ runs to 1 (protect length-2 geminates!)
            val (shortStr, spans1) = buildCollapsedString(runs) { ch, rLen ->
                when {
                    rLen >= 3 -> 1
                    // Protect legitimate doubled consonants (e.g. 'cc' in 'acchaaa')
                    rLen == 2 && ch in LEGITIMATE_DOUBLED_CONSONANTS -> 2
                    rLen == 2 && ch in HINDI_LENGTH_VOWELS -> 2
                    else -> minOf(rLen, 2)
                }
            }
            if (shortStr != input && seenStrings.add(shortStr)) {
                hypotheses.add(
                    NormalizationHypothesis(
                        rawRoman = input,
                        normalizedRoman = shortStr,
                        operation = NormalizationOp.ELONGATION_COLLAPSE,
                        cost = 0.8f,
                        changedSpans = spans1
                    )
                )
            }

            // B. Vowel-length preserving form: collapse 3+ vowels to 2 (e.g. kyaaa -> kyaa, soooo -> soo)
            val hasElongatedVowels = runs.any { it.length >= 3 && it.char in HINDI_LENGTH_VOWELS }
            if (hasElongatedVowels && hypotheses.size < MAX_NORMALIZED_ALTERNATIVES) {
                val (vowelStr, spans2) = buildCollapsedString(runs) { ch, rLen ->
                    when {
                        rLen >= 3 && ch in HINDI_LENGTH_VOWELS -> 2
                        rLen >= 3 -> 1
                        rLen == 2 && ch in LEGITIMATE_DOUBLED_CONSONANTS -> 2
                        rLen == 2 && ch in HINDI_LENGTH_VOWELS -> 2
                        else -> minOf(rLen, 2)
                    }
                }
                if (vowelStr != input && seenStrings.add(vowelStr)) {
                    hypotheses.add(
                        NormalizationHypothesis(
                            rawRoman = input,
                            normalizedRoman = vowelStr,
                            operation = NormalizationOp.LENGTH_PRESERVING_COLLAPSE,
                            cost = 0.5f,
                            changedSpans = spans2
                        )
                    )
                }
            }

            // C. Geminate-preserving consonant form: collapse 3+ consonants to 2 for geminate consonants
            val hasElongatedGeminate = runs.any { it.length >= 3 && it.char in LEGITIMATE_DOUBLED_CONSONANTS }
            if (hasElongatedGeminate && hypotheses.size < MAX_NORMALIZED_ALTERNATIVES) {
                val (gemStr, spans3) = buildCollapsedString(runs) { ch, rLen ->
                    when {
                        rLen >= 3 && ch in LEGITIMATE_DOUBLED_CONSONANTS -> 2
                        rLen >= 3 -> 1
                        else -> minOf(rLen, 2)
                    }
                }
                if (gemStr != input && seenStrings.add(gemStr)) {
                    hypotheses.add(
                        NormalizationHypothesis(
                            rawRoman = input,
                            normalizedRoman = gemStr,
                            operation = NormalizationOp.LENGTH_PRESERVING_COLLAPSE,
                            cost = 0.6f,
                            changedSpans = spans3
                        )
                    )
                }
            }

            // Always append raw input at the end of candidates for elongation cases
            hypotheses.add(rawHypo)
        } else if (includeAmbiguousGeminates) {
            // Ambiguous Geminate Case without 3+ elongation (e.g. patta, pakka, ganna, accha)
            // Raw form is Hypothesis 0 with cost = 0.0
            hypotheses.add(rawHypo)
            seenStrings.add(input)

            // Generate alternative collapsed form (patta -> pata) with cost > 0
            val (singleConsStr, spans) = buildCollapsedString(runs) { ch, rLen ->
                if (rLen == 2 && ch in LEGITIMATE_DOUBLED_CONSONANTS) 1 else rLen
            }
            if (singleConsStr != input && seenStrings.add(singleConsStr)) {
                hypotheses.add(
                    NormalizationHypothesis(
                        rawRoman = input,
                        normalizedRoman = singleConsStr,
                        operation = NormalizationOp.GEMINATE_COLLAPSE,
                        cost = 1.2f, // Positive cost ensures raw input has priority
                        changedSpans = spans
                    )
                )
            }
        } else {
            hypotheses.add(rawHypo)
        }

        return NormalizationResult(rawRoman = input, hypotheses = hypotheses)
    }

    private inline fun buildCollapsedString(
        runs: List<CharRun>,
        emitCountFn: (Char, Int) -> Int
    ): Pair<String, List<IntRange>> {
        val sb = StringBuilder(runs.size * 2)
        val changedSpans = ArrayList<IntRange>()
        for (run in runs) {
            val emit = emitCountFn(run.char, run.length)
            if (emit != run.length) {
                changedSpans.add(IntRange(run.startIndex, run.endIndex - 1))
            }
            repeat(emit) { sb.append(run.char) }
        }
        return Pair(sb.toString(), changedSpans)
    }

    /**
     * Quick check: does the input contain any character repeated more than
     * [MAX_CHAR_REPEAT] times consecutively?
     */
    internal fun hasExcessiveRepetition(input: String): Boolean {
        if (input.length < 3) return false
        var count = 1
        for (i in 1 until input.length) {
            if (input[i] == input[i - 1]) {
                count++
                if (count > MAX_CHAR_REPEAT) return true
            } else {
                count = 1
            }
        }
        return false
    }

    /**
     * Legacy internal helper for backward-compatibility tests:
     * Collapse consecutive character runs to at most [maxVowelRepeat] for vowels
     * and [maxConsonantRepeat] for consonants.
     */
    internal fun collapseRepetitions(
        input: String,
        maxVowelRepeat: Int,
        maxConsonantRepeat: Int
    ): String {
        if (input.isEmpty()) return input

        val result = StringBuilder(input.length)
        var i = 0

        while (i < input.length) {
            val ch = input[i]

            var runLength = 1
            while (i + runLength < input.length && input[i + runLength] == ch) {
                runLength++
            }

            val isVowel = ch in HINDI_LENGTH_VOWELS
            val isLegitimateDoubled = ch in LEGITIMATE_DOUBLED_CONSONANTS

            val maxAllowed = when {
                isVowel -> maxVowelRepeat
                isLegitimateDoubled && maxConsonantRepeat >= 2 -> maxOf(maxConsonantRepeat, 2)
                else -> maxConsonantRepeat
            }

            val emitCount = minOf(runLength, maxAllowed)
            repeat(emitCount) { result.append(ch) }

            i += runLength
        }

        return result.toString()
    }
}
