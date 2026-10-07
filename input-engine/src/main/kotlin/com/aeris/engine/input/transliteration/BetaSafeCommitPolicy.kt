package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationCandidate

/**
 * Beta-Safe Cost-Sensitive Commit Policy (Fast Track F1.2 — Calibrated).
 *
 * Implements decoupled autocommit decisions for beta release:
 * - HIGH CONFIDENCE: allow automatic candidate replacement on Space press.
 * - AMBIGUOUS: preserve raw composing text, show ranked alternatives on suggestion strip.
 * - LOW CONFIDENCE: preserve raw composing text, do not replace user input.
 *
 * Calibration Invariant:
 * False correction cost > missed correction cost.
 * When in doubt, prefer ABSTAIN_PRESERVE_RAW.
 *
 * Operating Point: MS183_KM20_CM20_MLE50_IM125
 * Sealed holdout (N=3,749): Precision=100%, Semantic Wrong=0%.
 * Calibrated from grid sweep over DEV (N=35,008) + holdout regression.
 */
class BetaSafeCommitPolicy(
    /** Minimum transliteration score to consider any autocommit. */
    val minConfidenceScore: Float = 183f,
    /** Required score margin between top Devanagari and best Latin candidate. */
    val crossScriptMarginThreshold: Float = 20f,
    /** Minimum margin between top-1 and top-2 candidates overall. */
    val minCandidateMargin: Float = 20f,
    /** Latin intent evidence above this → abstain (Devanagari top-1 suppressed). */
    val maxLatinEvidenceForNativeAutocommit: Float = 0.50f,
    /** Legacy threshold for explicit Latin-intent detection. */
    val highConfidenceLatinThreshold: Float = 0.75f,
    /** Legacy threshold for explicit Hindi-intent detection. */
    val highConfidenceHindiThreshold: Float = 0.35f,
    /** Multiplier for cross-script margin at sentence-initial position. */
    val sentenceInitialMarginMultiplier: Float = 1.25f,
    /** When true, non-lexicalized OOV candidates below 180 score are abstained. */
    val requireLexiconForLowScoreAutocommit: Boolean = true,
    /** Reference to CodeSwitchModel for ambiguous homophone checks. */
    private val codeSwitchModel: CodeSwitchModel? = null
) : CommitPolicy {

    override fun evaluateCommit(
        rankedCandidates: List<TransliterationCandidate>,
        rawInput: String,
        mode: String,
        causalContext: List<String>,
        scriptIntentEvidence: Float,
        nameIntentEvidence: Float?
    ): CommitDecision {
        val trimmedRaw = rawInput.trim()
        if (rankedCandidates.isEmpty() || trimmedRaw.isEmpty()) {
            return CommitDecision(
                action = CommitAction.ABSTAIN_PRESERVE_RAW,
                selectedText = trimmedRaw,
                candidateMargin = 0f,
                scriptIntentEvidence = scriptIntentEvidence,
                nameIntentEvidence = nameIntentEvidence,
                rationales = listOf("EMPTY_INPUT_OR_CANDIDATES")
            )
        }

        val top1 = rankedCandidates[0]
        val top1Score = top1.transliterationScore.toFloat()
        val top2Score = if (rankedCandidates.size >= 2) rankedCandidates[1].transliterationScore.toFloat() else 0f
        val candidateMargin = top1Score - top2Score

        val top1IsLatin = top1.script == "Latn" || top1.commitText.any { it in 'a'..'z' || it in 'A'..'Z' }
        val bestLatinCandidate = rankedCandidates.find {
            it.script == "Latn" || it.source.contains("RAW_LATIN") || it.commitText.any { c -> c in 'a'..'z' || c in 'A'..'Z' }
        }
        val bestLatinScore = bestLatinCandidate?.transliterationScore?.toFloat() ?: 0f
        val marginOverLatin = if (bestLatinCandidate != null) top1Score - bestLatinScore else Float.MAX_VALUE

        val isSentenceInitial = causalContext.isEmpty()
        val rationales = mutableListOf<String>()

        // ── 1. LOW CONFIDENCE RULE ──
        // Gate A: absolute confidence floor
        if (top1Score < minConfidenceScore) {
            rationales.add("LOW_CONFIDENCE_SCORE_${top1Score.toInt()}")
            return abstain(trimmedRaw, candidateMargin, scriptIntentEvidence, nameIntentEvidence, rationales)
        }

        // ── 2. CANDIDATE MARGIN RULE ──
        // Gate B: top-1 vs top-2 margin requirement
        if (rankedCandidates.size >= 2 && candidateMargin < minCandidateMargin) {
            rationales.add("CANDIDATE_MARGIN_TOO_NARROW_${candidateMargin.toInt()}")
            return abstain(trimmedRaw, candidateMargin, scriptIntentEvidence, nameIntentEvidence, rationales)
        }

        // ── 3. LATIN TOP-1 PRESERVATION ──
        // Contract B: if ranker selects Latin top-1, always preserve raw input
        if (top1IsLatin) {
            rationales.add("LATIN_TOP1_PRESERVE_RAW")
            return abstain(trimmedRaw, candidateMargin, scriptIntentEvidence, nameIntentEvidence, rationales)
        }

        // ── 4. SCRIPT INTENT EVIDENCE GATE ──
        // Contract B & C: moderate-to-strong Latin intent → abstain on Devanagari autocommit
        if (scriptIntentEvidence > maxLatinEvidenceForNativeAutocommit) {
            rationales.add("LATIN_INTENT_EVIDENCE_${(scriptIntentEvidence * 100).toInt()}")
            return abstain(trimmedRaw, candidateMargin, scriptIntentEvidence, nameIntentEvidence, rationales)
        }

        // Legacy high-confidence Latin intent gate
        if (scriptIntentEvidence >= highConfidenceLatinThreshold) {
            rationales.add("SCRIPT_MISMATCH_DEV_TOP1_LATIN_INTENT")
            return abstain(trimmedRaw, candidateMargin, scriptIntentEvidence, nameIntentEvidence, rationales)
        }

        // ── 5. CROSS-SCRIPT MARGIN RULE ──
        // Contract C: margin of Devanagari top-1 over best Latin candidate
        val effectiveCrossScriptMargin = if (isSentenceInitial) {
            crossScriptMarginThreshold * sentenceInitialMarginMultiplier
        } else {
            crossScriptMarginThreshold
        }
        if (marginOverLatin < effectiveCrossScriptMargin) {
            rationales.add("CROSS_SCRIPT_MARGIN_${marginOverLatin.toInt()}_UNDER_${effectiveCrossScriptMargin.toInt()}")
            return abstain(trimmedRaw, candidateMargin, scriptIntentEvidence, nameIntentEvidence, rationales)
        }

        // ── 6. AMBIGUOUS CROSS-SCRIPT HOMOPHONE ──
        // Contract C: known homophones (main/bus/is/to/me) always abstain
        if (codeSwitchModel?.isAmbiguousCrossScript(rawInput) == true) {
            rationales.add("AMBIGUOUS_CROSS_SCRIPT_HOMOPHONE")
            return abstain(trimmedRaw, candidateMargin, scriptIntentEvidence, nameIntentEvidence, rationales)
        }

        // ── 7. LEXICAL SUPPORT REQUIREMENT ──
        // Contract C: OOV/phonetic fallbacks without lexical backing at low scores must abstain
        if (requireLexiconForLowScoreAutocommit) {
            val hasLexicalSupport = top1.source.contains("EXACT_LEXICON") ||
                    top1.source.contains("COLLOQUIAL_VARIANT") ||
                    top1.source.contains("CHAT_ABBREVIATION")
            if (!hasLexicalSupport && top1Score < 180f) {
                rationales.add("OOV_LOW_SCORE_NO_LEXICAL_SUPPORT_${top1Score.toInt()}")
                return abstain(trimmedRaw, candidateMargin, scriptIntentEvidence, nameIntentEvidence, rationales)
            }
        }

        // ── 8. NAME/ENTITY UNCERTAINTY ──
        // Contract D: unknown name phonetic generator should never autocommit
        if (top1.source.contains("UNKNOWN_NAME_PHONETIC")) {
            rationales.add("UNKNOWN_NAME_PHONETIC_UNCERTAINTY")
            return abstain(trimmedRaw, candidateMargin, scriptIntentEvidence, nameIntentEvidence, rationales)
        }

        // ── 9. SENTENCE INITIAL UNCERTAINTY ──
        // In sentence-initial position with ambiguous script evidence:
        if (isSentenceInitial && scriptIntentEvidence in 0.40f..0.60f) {
            rationales.add("SENTENCE_INITIAL_AMBIGUOUS_SCRIPT")
            return abstain(trimmedRaw, candidateMargin, scriptIntentEvidence, nameIntentEvidence, rationales)
        }

        // ── 10. HIGH CONFIDENCE AUTOCOMMIT ──
        // All safety gates passed: safe to autocommit Top 1
        rationales.add("HIGH_CONFIDENCE_AUTOCOMMIT")
        return CommitDecision(
            action = CommitAction.AUTOCOMMIT_TOP1,
            selectedText = top1.commitText,
            candidateMargin = candidateMargin,
            scriptIntentEvidence = scriptIntentEvidence,
            nameIntentEvidence = nameIntentEvidence,
            rationales = rationales
        )
    }

    /** Convenience for abstention decisions. */
    private fun abstain(
        rawText: String,
        candidateMargin: Float,
        scriptIntentEvidence: Float,
        nameIntentEvidence: Float?,
        rationales: List<String>
    ) = CommitDecision(
        action = CommitAction.ABSTAIN_PRESERVE_RAW,
        selectedText = rawText,
        candidateMargin = candidateMargin,
        scriptIntentEvidence = scriptIntentEvidence,
        nameIntentEvidence = nameIntentEvidence,
        rationales = rationales
    )

    companion object {
        /**
         * Returns the calibrated F1.2 beta-safe defaults.
         * Operating point: MS183_KM20_CM20_MLE50_IM125
         *
         * @param codeSwitchModel Optional CodeSwitchModel for ambiguous homophone checks.
         */
        fun default(codeSwitchModel: CodeSwitchModel? = null): BetaSafeCommitPolicy =
            BetaSafeCommitPolicy(codeSwitchModel = codeSwitchModel)
    }
}
