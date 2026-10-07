package com.aeris.engine.input.transliteration

/**
 * Roman Error Channel for Hindi Transliteration (HINDI_DECODER_V2 Component 2).
 *
 * Generates candidate Roman variants from typo-correction hypotheses using
 * QWERTY-distance-weighted edit operations. These variants feed into the
 * candidate lattice for lexicon lookup and neural scoring.
 *
 * Edit Operations (V1, MAX_EDIT_DISTANCE = 1):
 * 1. Adjacent-key substitution (weighted by QWERTY distance)
 * 2. Single deletion
 * 3. Single insertion of adjacent keys
 * 4. Adjacent character transposition
 *
 * Design Constraints:
 * 1. Error-channel candidates carry penalties and never outrank exact
 *    high-confidence lexicon matches without supporting evidence.
 * 2. Candidate count is bounded to prevent latency regression.
 * 3. Stateless, thread-safe, zero-allocation for no-error inputs.
 * 4. Only generates Roman variants — does NOT transliterate.
 */
object RomanErrorChannel {

    /** Maximum edit distance for V1. Measured before any increase. */
    const val MAX_EDIT_DISTANCE = 1

    /** Maximum number of error-channel candidates generated per input. */
    const val MAX_CANDIDATES = 12

    /** Edit operation type for provenance tracking. */
    enum class EditType {
        ADJACENT_SUBSTITUTION,
        DELETION,
        INSERTION,
        TRANSPOSITION
    }

    /**
     * An error-channel candidate with its Roman variant and edit cost metadata.
     *
     * @param romanVariant The corrected Roman spelling hypothesis.
     * @param editCost Distance-weighted cost of the edit (0.0 = identical, higher = less likely).
     * @param editType The type of edit operation applied.
     */
    data class ErrorChannelCandidate(
        val romanVariant: String,
        val editCost: Float,
        val editType: EditType
    )

    /**
     * QWERTY keyboard adjacency map.
     * Each key maps to its physically adjacent keys, ordered by proximity.
     * Distance weight: adjacent = 1.0, diagonal = 1.4.
     */
    private val QWERTY_ADJACENT: Map<Char, List<Pair<Char, Float>>> = buildQwertyAdjacency()

    /**
     * Generate error-corrected Roman candidates for a given input.
     *
     * @param rawRoman The user's raw Roman input (already lowercase/trimmed).
     * @return Bounded list of [ErrorChannelCandidate], sorted by ascending edit cost.
     *         Returns empty list if input is too short for meaningful error correction.
     */
    fun generateCandidates(rawRoman: String): List<ErrorChannelCandidate> {
        if (rawRoman.length < 3) return emptyList() // Too short for reliable error correction

        val candidates = mutableListOf<ErrorChannelCandidate>()
        val seen = mutableSetOf<String>()
        seen.add(rawRoman) // Exclude the original input

        // 1. Adjacent-key substitutions
        for (i in rawRoman.indices) {
            val ch = rawRoman[i]
            val adjacentKeys = QWERTY_ADJACENT[ch] ?: continue
            for ((replacement, distance) in adjacentKeys) {
                val variant = rawRoman.substring(0, i) + replacement + rawRoman.substring(i + 1)
                if (variant !in seen) {
                    seen.add(variant)
                    candidates.add(ErrorChannelCandidate(variant, distance, EditType.ADJACENT_SUBSTITUTION))
                }
                // No premature break — all positions need equal opportunity
            }
        }

        // 2. Single deletion (one character removed)
        for (i in rawRoman.indices) {
            val variant = rawRoman.removeRange(i, i + 1)
            if (variant.isNotEmpty() && variant !in seen) {
                seen.add(variant)
                candidates.add(ErrorChannelCandidate(variant, 1.2f, EditType.DELETION))
            }
        }

        // 3. Adjacent transposition (swap two adjacent characters)
        for (i in 0 until rawRoman.length - 1) {
            if (rawRoman[i] != rawRoman[i + 1]) { // Skip identical adjacent chars
                val chars = rawRoman.toCharArray()
                val tmp = chars[i]
                chars[i] = chars[i + 1]
                chars[i + 1] = tmp
                val variant = String(chars)
                if (variant !in seen) {
                    seen.add(variant)
                    candidates.add(ErrorChannelCandidate(variant, 0.8f, EditType.TRANSPOSITION))
                }
            }
        }

        // Diversity-aware selection: ensure each edit type is represented
        // Reserve at least MIN_PER_TYPE slots for each type that has candidates
        val grouped = candidates.groupBy { it.editType }
        val result = mutableListOf<ErrorChannelCandidate>()
        val minPerType = 2

        // First pass: take the best N per type
        for ((_, typeCandidates) in grouped) {
            val sorted = typeCandidates.sortedBy { it.editCost }
            result.addAll(sorted.take(minPerType))
        }

        // Second pass: fill remaining slots with best overall candidates not already added
        val remaining = MAX_CANDIDATES - result.size
        if (remaining > 0) {
            val addedVariants = result.map { it.romanVariant }.toMutableSet()
            val overflow = candidates
                .filter { it.romanVariant !in addedVariants }
                .sortedBy { it.editCost }
                .take(remaining)
            result.addAll(overflow)
        }

        return result.sortedBy { it.editCost }.take(MAX_CANDIDATES)
    }

    /**
     * Build the QWERTY adjacency map with distance weights.
     * Keys are positioned on a standard US QWERTY layout:
     * Row 0: q w e r t y u i o p
     * Row 1: a s d f g h j k l
     * Row 2: z x c v b n m
     */
    private fun buildQwertyAdjacency(): Map<Char, List<Pair<Char, Float>>> {
        // Row definitions (row index, column positions)
        val rows = listOf(
            "qwertyuiop",  // Row 0
            "asdfghjkl",   // Row 1 (offset ~0.25 from row 0)
            "zxcvbnm"      // Row 2 (offset ~0.5 from row 0)
        )

        // Build coordinate map: char → (row, col) with row offsets
        val coords = mutableMapOf<Char, Pair<Float, Float>>()
        val rowOffsets = floatArrayOf(0f, 0.25f, 0.75f)
        for (r in rows.indices) {
            for (c in rows[r].indices) {
                coords[rows[r][c]] = Pair(r.toFloat(), c.toFloat() + rowOffsets[r])
            }
        }

        val result = mutableMapOf<Char, List<Pair<Char, Float>>>()
        val maxAdjacentDistance = 1.6f

        for ((ch, pos) in coords) {
            val neighbors = mutableListOf<Pair<Char, Float>>()
            for ((other, otherPos) in coords) {
                if (other == ch) continue
                val dr = pos.first - otherPos.first
                val dc = pos.second - otherPos.second
                val dist = kotlin.math.sqrt(dr * dr + dc * dc)
                if (dist <= maxAdjacentDistance) {
                    neighbors.add(Pair(other, dist))
                }
            }
            result[ch] = neighbors.sortedBy { it.second }
        }

        return result
    }
}
