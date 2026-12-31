package com.aeris.ime.session

import com.aeris.ime.BuildConfig

/**
 * DEBUG / ANDROIDTEST-only live pipeline tracer for Aeris Hindi Transliteration.
 *
 * Invariants:
 * 1. Zero disk persistence, zero telemetry, zero analytics.
 * 2. Disabled completely in release/production builds (calls no-op).
 * 3. Thread-safe in-memory ring buffer for test inspection.
 */
object TransliterationDebugTracer {

    @Volatile
    var isEnabled: Boolean = false
        @Synchronized set(value) {
            field = BuildConfig.DEBUG && value
            if (!field) traceBuffer.clear()
        }

    enum class BoundaryDecision {
        SPACE,
        PUNCTUATION,
        CANDIDATE_CLICK,
        BACKSPACE,
        LAYER_SWITCH,
        ENTER
    }

    enum class FailureCategory {
        NONE,
        RAW_INPUT_OR_SEGMENTATION_ERROR,
        UNSEEN_ROMAN_KEY,
        LEXICON_MISSING,
        LEXICON_WRONG_MAPPING,
        ROMAN_VARIANT_MISSING,
        AMBIGUOUS_RANKING_ERROR,
        NEURAL_TOP1_RANKING_ERROR,
        NEURAL_TOP3_COVERAGE_FAILURE,
        MERGE_RANKING_ERROR,
        COMMIT_PIPELINE_ERROR,
        MALFORMED_SCRIPT_OUTPUT,
        HINGLISH_SMART_MODE_CLASSIFICATION_ERROR
    }

    data class TokenTraceRecord(
        val rawLatinInput: String,
        val normalizedRomanInput: String,
        val boundaryDecision: BoundaryDecision,
        val activeLanguageTag: String,
        val activeTransliterationMode: String,
        val neuralGreedyCandidate: String?,
        val beam3Candidates: List<String>,
        val localHindiLexiconHitCandidates: List<String>,
        val finalMergedCandidateList: List<String>,
        val selectedOrCommittedCandidate: String,
        val compositionRevision: Long,
        val sessionGeneration: Long,
        val failureCategory: FailureCategory = FailureCategory.NONE
    )

    private val traceBuffer = ArrayDeque<TokenTraceRecord>()
    private const val MAX_TRACE_SIZE = 500

    @Synchronized
    fun recordToken(record: TokenTraceRecord) {
        if (!isEnabled) return
        if (traceBuffer.size == MAX_TRACE_SIZE) traceBuffer.removeFirst()
        traceBuffer.addLast(record)
    }

    @Synchronized
    fun getRecords(): List<TokenTraceRecord> {
        return traceBuffer.toList()
    }

    @Synchronized
    fun clear() {
        traceBuffer.clear()
    }

    /**
     * Classifies a token output against expected target and produces exactly one primary failure bucket.
     * Follows Aeris seq2seq terminology invariants:
     * - Never define failure as 'absent from neural vocabulary'.
     * - UNSEEN_ROMAN_KEY: absence from curated production Roman-key authority.
     * - NEURAL_TOP3_COVERAGE_FAILURE: expected target absent from production neural Beam3.
     * - NEURAL_TOP1_RANKING_ERROR: expected target exists at neural rank 2–3.
     * - MERGE_RANKING_ERROR: target present in neural Beam3 or lexicon, but lost during merge.
     */
    fun classifyFailure(
        expectedTarget: String,
        rawInput: String,
        committedOutput: String,
        top1: String?,
        top3: List<String>,
        lexiconCandidates: List<String>,
        isMalformed: Boolean,
        isHinglishEnglishTarget: Boolean = false,
        isKnownRomanKey: Boolean = true
    ): FailureCategory {
        if (committedOutput == expectedTarget) {
            return FailureCategory.NONE
        }

        if (isMalformed) {
            return FailureCategory.MALFORMED_SCRIPT_OUTPUT
        }

        if (isHinglishEnglishTarget) {
            if (committedOutput != rawInput && !top3.contains(rawInput)) {
                return FailureCategory.HINGLISH_SMART_MODE_CLASSIFICATION_ERROR
            }
        }

        if (committedOutput != top1 && top1 == expectedTarget) {
            return FailureCategory.COMMIT_PIPELINE_ERROR
        }

        if (!isKnownRomanKey) {
            return FailureCategory.UNSEEN_ROMAN_KEY
        }

        if (top1 != expectedTarget && top3.contains(expectedTarget)) {
            if (lexiconCandidates.contains(expectedTarget)) {
                return FailureCategory.AMBIGUOUS_RANKING_ERROR
            }
            return FailureCategory.NEURAL_TOP1_RANKING_ERROR
        }

        if (!top3.contains(expectedTarget)) {
            if (lexiconCandidates.isNotEmpty() && !lexiconCandidates.contains(expectedTarget)) {
                return FailureCategory.LEXICON_WRONG_MAPPING
            }
            if (lexiconCandidates.isEmpty()) {
                return FailureCategory.NEURAL_TOP3_COVERAGE_FAILURE
            }
            return FailureCategory.MERGE_RANKING_ERROR
        }

        return FailureCategory.NONE
    }
}
