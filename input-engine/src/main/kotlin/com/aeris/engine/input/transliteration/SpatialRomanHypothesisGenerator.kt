package com.aeris.engine.input.transliteration

import com.aeris.engine.touch.TouchEvidence

/**
 * Bounded alternative Roman hypothesis derived from touch likelihood evidence
 * (HINDI_DECODER_V2 Phase 8 Step 5).
 *
 * @param rawResolvedRoman Hard-resolved primary Roman input (source of truth).
 * @param hypothesisRoman Alternative Roman string with substituted neighbor keys.
 * @param totalSpatialCost Accumulated spatial log-likelihood cost (0.0 for primary).
 * @param changedPositions Indices where the hypothesis differs from raw input.
 * @param source Candidate source provenance (default [CandidateSource.SPATIAL_TOUCH]).
 */
data class SpatialRomanHypothesis(
    val rawResolvedRoman: String,
    val hypothesisRoman: String,
    val totalSpatialCost: Float,
    val changedPositions: List<Int>,
    val source: CandidateSource = CandidateSource.SPATIAL_TOUCH
) {
    val isPrimary: Boolean get() = changedPositions.isEmpty() && totalSpatialCost == 0.0f
}

/**
 * Generator that produces strictly bounded alternative Roman string hypotheses
 * from a sequence of touch evidence.
 *
 * Invariants:
 * 1. Primary resolved Roman input is ALWAYS preserved as hypothesis #1 with cost 0.0.
 * 2. Strictly bounded candidate set (default max 6 hypotheses, range 4–8) to prevent combinatorial explosion.
 * 3. Does not replace or merge with [RomanErrorChannel] (cognitive vs physical error separation).
 */
class SpatialRomanHypothesisGenerator(
    val maxHypothesesPerToken: Int = 6,
    val maxSingleTouchSpatialCost: Float = 2.2f,
    val maxDoubleTouchSpatialCost: Float = 3.5f
) {

    /**
     * Generate bounded Roman hypotheses from a stream of keystroke touch evidence.
     */
    fun generateHypotheses(touchStream: List<TouchEvidence>): List<SpatialRomanHypothesis> {
        if (touchStream.isEmpty()) return emptyList()

        val primaryChars = touchStream.map { it.primaryLabel }
        val primaryRaw = primaryChars.joinToString("")

        val results = LinkedHashMap<String, SpatialRomanHypothesis>()

        // 1. Primary hypothesis is always present with cost 0.0f
        results[primaryRaw] = SpatialRomanHypothesis(
            rawResolvedRoman = primaryRaw,
            hypothesisRoman = primaryRaw,
            totalSpatialCost = 0.0f,
            changedPositions = emptyList()
        )

        // 2. Identify candidate positions with plausible alternative keys
        data class CandidateAlt(val position: Int, val altChar: String, val cost: Float)
        val alts = ArrayList<CandidateAlt>()

        for (i in touchStream.indices) {
            val ev = touchStream[i]
            val altKey = ev.alternativeKey
            if (altKey != null && altKey.spatialCost <= maxSingleTouchSpatialCost) {
                val altChar = altKey.key.commitText ?: altKey.key.primaryLabel
                if (altChar.isNotEmpty() && altChar != primaryChars[i]) {
                    alts.add(CandidateAlt(i, altChar, altKey.spatialCost))
                }
            }
        }

        if (alts.isEmpty()) {
            return results.values.toList()
        }

        val candidatePool = ArrayList<SpatialRomanHypothesis>()

        // 3. Single-substitution hypotheses
        for (alt in alts) {
            val hypStr = buildString {
                for (idx in primaryChars.indices) {
                    if (idx == alt.position) append(alt.altChar)
                    else append(primaryChars[idx])
                }
            }
            candidatePool.add(
                SpatialRomanHypothesis(
                    rawResolvedRoman = primaryRaw,
                    hypothesisRoman = hypStr,
                    totalSpatialCost = alt.cost,
                    changedPositions = listOf(alt.position)
                )
            )
        }

        // 4. Double-substitution hypotheses (only if token length >= 4 and pool has capacity)
        if (primaryRaw.length >= 4 && alts.size >= 2) {
            for (i in 0 until alts.size - 1) {
                for (j in i + 1 until alts.size) {
                    val alt1 = alts[i]
                    val alt2 = alts[j]
                    val combinedCost = alt1.cost + alt2.cost
                    if (combinedCost <= maxDoubleTouchSpatialCost) {
                        val hypStr = buildString {
                            for (idx in primaryChars.indices) {
                                when (idx) {
                                    alt1.position -> append(alt1.altChar)
                                    alt2.position -> append(alt2.altChar)
                                    else -> append(primaryChars[idx])
                                }
                            }
                        }
                        candidatePool.add(
                            SpatialRomanHypothesis(
                                rawResolvedRoman = primaryRaw,
                                hypothesisRoman = hypStr,
                                totalSpatialCost = combinedCost,
                                changedPositions = listOf(alt1.position, alt2.position)
                            )
                        )
                    }
                }
            }
        }

        // 5. Sort by spatial cost ascending and bounded take
        candidatePool.sortBy { it.totalSpatialCost }

        for (hyp in candidatePool) {
            if (results.size >= maxHypothesesPerToken) break
            if (!results.containsKey(hyp.hypothesisRoman)) {
                results[hyp.hypothesisRoman] = hyp
            }
        }

        return results.values.toList()
    }
}
