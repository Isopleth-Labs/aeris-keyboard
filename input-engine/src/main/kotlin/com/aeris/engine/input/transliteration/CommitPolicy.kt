package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationCandidate

/**
 * Phase 8 Step 8.5 Architectural Contract: Decoupling Ranking from Commit Decisions.
 *
 * CandidateRanker is strictly responsible for ordering candidates in the suggestion strip:
 *   [Slot 0, Slot 1, Slot 2, ...]
 *
 * CommitPolicy is strictly responsible for deciding whether the Space key may replace
 * the raw composing text with the top ranked suggestion, or whether the engine must
 * abstain and preserve verbatim raw Latin composing text.
 *
 * NOTE: This file defines the contract interface only. Step 11 confidence and abstention
 * logic are strictly decoupled and must not be implemented here. No hard thresholds are shipped.
 */

enum class CommitAction {
    /** Space autocommits the top ranked candidate. */
    AUTOCOMMIT_TOP1,

    /** Space commits or preserves verbatim raw Latin text, abstaining from candidate replacement. */
    ABSTAIN_PRESERVE_RAW
}

data class CommitDecision(
    val action: CommitAction,
    val selectedText: String,
    val candidateMargin: Float,
    val scriptIntentEvidence: Float,
    val nameIntentEvidence: Float? = null,
    val rationales: List<String> = emptyList()
)

interface CommitPolicy {

    /**
     * Evaluates whether the current typing session is safe to autocommit on Space press.
     *
     * @param rankedCandidates Complete list of ranked candidates from the active ranker.
     * @param rawInput The raw uncommitted composing text typed by the user.
     * @param mode Active transliteration mode ("NATURAL" or "SMART").
     * @param causalContext Ordered sequence of preceding committed tokens in the active sentence.
     * @param scriptIntentEvidence Prior or classifier confidence for script intent (0.0 = pure Devanagari, 1.0 = pure Latin).
     * @param nameIntentEvidence Optional local phonotactic/structural evidence for name intent (0.0 to 1.0).
     */
    fun evaluateCommit(
        rankedCandidates: List<TransliterationCandidate>,
        rawInput: String,
        mode: String,
        causalContext: List<String>,
        scriptIntentEvidence: Float,
        nameIntentEvidence: Float? = null
    ): CommitDecision
}
