package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.core.model.transliteration.TransliterationMode
import com.aeris.core.model.transliteration.TransliterationRequest
import com.aeris.core.model.transliteration.TransliterationResult

/**
 * Generic multilingual transliteration coordinator for Aeris.
 *
 * Implements a pluggable model registry architecture supporting present (Hindi)
 * and future (Marathi, Gujarati, Punjabi, Bengali) Indic transliteration models.
 *
 * State Invariants:
 * 1. [rawLatinInput] is the single source of truth for composition editing.
 * 2. In [TransliterationMode.LOCKED_LANGUAGE], language never auto-switches.
 * 3. [resolvedScriptText] is the authoritative visual state displayed to the user.
 * 4. Boundary commits use the currently displayed visual state.
 * 5. Unregistered or disabled languages fail safely without exception.
 */
class MultilingualTransliterationEngine(
    initialModels: List<TransliterationModel> = emptyList(),
    initialLanguage: TransliterationLanguage = TransliterationLanguage.HINDI,
    initialMode: TransliterationMode = TransliterationMode.LOCKED_LANGUAGE
) {
    private val modelRegistry = mutableMapOf<TransliterationLanguage, TransliterationModel>()
    private val _enabledLanguages = mutableSetOf<TransliterationLanguage>()

    private var mode: TransliterationMode = initialMode
    private var lockedLanguage: TransliterationLanguage? = if (initialMode == TransliterationMode.LOCKED_LANGUAGE) initialLanguage else null
    private var currentLanguage: TransliterationLanguage = initialLanguage
    private var languageScores: Map<TransliterationLanguage, Float> = mapOf(initialLanguage to 1.0f)

    private val rawLatinBuffer = StringBuilder()
    private var currentResolvedScriptText: String = ""
    private var currentCandidateAlternatives: List<TransliterationCandidate> = emptyList()
    private var revision: Long = 0L

    private val committedHistory = ArrayDeque<String>(8)
    private var lastCommittedScript: CodeSwitchModel.Script = CodeSwitchModel.Script.OTHER

    val rawLatinInput: String get() = rawLatinBuffer.toString()
    val isComposing: Boolean get() = rawLatinBuffer.isNotEmpty()
    val compositionRevision: Long get() = revision
    val activeLanguage: TransliterationLanguage get() = currentLanguage
    val activeMode: TransliterationMode get() = mode
    val activeLockedLanguage: TransliterationLanguage? get() = lockedLanguage
    val enabledLanguages: Set<TransliterationLanguage> get() = _enabledLanguages.toSet()
    val resolvedScriptText: String get() = currentResolvedScriptText
    val candidateAlternatives: List<TransliterationCandidate> get() = currentCandidateAlternatives
    val precedingCommittedWords: List<String> get() = committedHistory.toList()
    val lastScript: CodeSwitchModel.Script get() = lastCommittedScript

    init {
        for (m in initialModels) {
            registerModel(m)
        }
        _enabledLanguages.add(initialLanguage)
    }

    fun registerModel(model: TransliterationModel) {
        modelRegistry[model.language] = model
        _enabledLanguages.add(model.language)
    }

    fun unregisterModel(language: TransliterationLanguage) {
        modelRegistry.remove(language)
        _enabledLanguages.remove(language)
    }

    fun setMode(newMode: TransliterationMode, locked: TransliterationLanguage? = null) {
        mode = newMode
        lockedLanguage = if (newMode == TransliterationMode.LOCKED_LANGUAGE) {
            locked ?: currentLanguage
        } else null
        if (lockedLanguage != null) {
            currentLanguage = lockedLanguage!!
            languageScores = mapOf(currentLanguage to 1.0f)
        }
    }

    fun setEnabledLanguages(languages: Set<TransliterationLanguage>) {
        _enabledLanguages.clear()
        _enabledLanguages.addAll(languages)
    }

    /**
     * Transition Semantics: FINALIZE_AND_RESET
     * Finalizes and returns the currently displayed resolvedScriptText,
     * then completely resets the raw buffer and candidates.
     */
    fun finalizeAndReset(separator: String = ""): TransliterationBoundaryResult {
        val textToCommit = currentResolvedScriptText
        if (textToCommit.isNotBlank()) {
            recordCommittedToken(textToCommit)
        }
        resetEmptyState()
        return TransliterationBoundaryResult(
            textToCommit = textToCommit,
            separatorToCommit = separator,
            candidatesToClear = true
        )
    }

    /**
     * Records a committed token in the bounded recent history buffer for
     * cross-boundary contextual ranking and code-switch tracking.
     */
    fun recordCommittedToken(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) return
        if (committedHistory.size >= 8) {
            committedHistory.removeFirst()
        }
        committedHistory.addLast(clean)
        lastCommittedScript = CodeSwitchModel.default().detectScript(clean)
    }

    /**
     * Clears committed token history (e.g. on editor switch or explicit session reset).
     */
    fun clearTokenHistory() {
        committedHistory.clear()
        lastCommittedScript = CodeSwitchModel.Script.OTHER
    }

    /**
     * Updates the currently displayed resolved script text when an external candidate
     * (e.g. from neural inference or local lexicon) is applied as the top composing candidate.
     */
    fun setComposingScriptText(text: String) {
        currentResolvedScriptText = text
    }

    /**
     * Transition Semantics: CANCEL_AND_RESET
     * Cancels active composition without committing text,
     * then resets the raw buffer and candidates.
     */
    fun cancelAndReset(): TransliterationBoundaryResult {
        resetEmptyState()
        clearTokenHistory()
        return TransliterationBoundaryResult(
            textToCommit = "",
            separatorToCommit = "",
            candidatesToClear = true
        )
    }

    /**
     * Transition Semantics: RESET_EMPTY_STATE
     * Resets Latin input buffer, script text, and candidate alternatives to empty.
     */
    fun resetEmptyState() {
        rawLatinBuffer.clear()
        currentResolvedScriptText = ""
        currentCandidateAlternatives = emptyList()
        revision++
    }

    fun reset() {
        resetEmptyState()
    }

    /**
     * Transitions the active target language with atomic FINALIZE_AND_RESET semantics.
     * Guarantees previously displayed script text is finalized and never lost.
     */
    fun switchTargetLanguage(newTarget: TransliterationLanguage): TransliterationBoundaryResult {
        val boundary = finalizeAndReset()
        currentLanguage = newTarget
        if (mode == TransliterationMode.LOCKED_LANGUAGE) {
            lockedLanguage = newTarget
        }
        languageScores = mapOf(newTarget to 1.0f)
        return boundary
    }

    fun onCharacterInput(char: Char): TransliterationOutput {
        rawLatinBuffer.append(char)
        revision++
        return evaluate()
    }

    /** Use the already validated preview, including its touch evidence, once per keystroke. */
    fun acceptEvaluatedCharacter(char: Char, result: TransliterationResult) {
        if (!result.isComposing || result.targetLanguage != currentLanguage ||
            result.rawLatinInput.length != rawLatinBuffer.length + 1 ||
            result.rawLatinInput.last() != char || !result.rawLatinInput.startsWith(rawLatinBuffer)
        ) return
        rawLatinBuffer.append(char)
        revision++
        currentResolvedScriptText = result.resolvedScriptText
        currentCandidateAlternatives = result.candidateAlternatives
    }

    fun onBackspace(): TransliterationOutput {
        revision++
        if (rawLatinBuffer.isNotEmpty()) {
            rawLatinBuffer.deleteCharAt(rawLatinBuffer.length - 1)
        }
        if (rawLatinBuffer.isEmpty()) {
            currentResolvedScriptText = ""
            currentCandidateAlternatives = emptyList()
            return TransliterationOutput.empty(currentLanguage, revision)
        }
        val keepHindi = currentLanguage == TransliterationLanguage.HINDI &&
            currentResolvedScriptText.any { it in '\u0900'..'\u097F' }
        val output = evaluate()
        if (!keepHindi || output.resolvedScriptText.any { it in '\u0900'..'\u097F' }) return output
        // Keep Roman alternatives selectable without switching the editor back to Latin.
        val native = output.candidateAlternatives.firstOrNull { c ->
            c.commitText.any { it in '\u0900'..'\u097F' }
        }?.commitText ?: modelRegistry[currentLanguage]?.transliteratePrefix(output.rawLatinInput)
        if (native == null || native.none { it in '\u0900'..'\u097F' }) return output
        currentResolvedScriptText = native
        return output.copy(resolvedScriptText = native)
    }

    fun onBoundaryAction(separator: String = ""): TransliterationBoundaryResult {
        return finalizeAndReset(separator)
    }

    /**
     * Evaluates a controller-owned [TransliterationRequest] producing a [TransliterationResult]
     * carrying identical session coordinates for staleness validation.
     */
    fun evaluateRequest(request: TransliterationRequest): TransliterationResult {
        val targetLanguage = request.targetLanguage
        val input = request.rawLatinInput

        if (input.isEmpty()) {
            return TransliterationResult(
                sessionGeneration = request.sessionGeneration,
                compositionRevision = request.compositionRevision,
                requestSequence = request.requestSequence,
                targetLanguage = targetLanguage,
                rawLatinInput = "",
                resolvedScriptText = "",
                candidateAlternatives = emptyList(),
                isComposing = false
            )
        }

        val model = modelRegistry[targetLanguage]
        if (model == null) {
            return TransliterationResult(
                sessionGeneration = request.sessionGeneration,
                compositionRevision = request.compositionRevision,
                requestSequence = request.requestSequence,
                targetLanguage = targetLanguage,
                rawLatinInput = input,
                resolvedScriptText = input,
                candidateAlternatives = emptyList(),
                isComposing = true
            )
        }

        val candidates = if (request.touchSequence.isNotEmpty() && model is HindiTransliterationModel) {
            model.transliterateWithTouch(
                rawLatinInput = input,
                precedingWords = precedingCommittedWords,
                touchStream = request.touchSequence.map { it.evidence },
                enforceSmartRawLatinVisible = (mode == TransliterationMode.AUTO)
            )
        } else {
            model.transliterate(input, precedingCommittedWords)
        }
        val topText = candidates.firstOrNull()?.commitText ?: model.transliteratePrefix(input)

        return TransliterationResult(
            sessionGeneration = request.sessionGeneration,
            compositionRevision = request.compositionRevision,
            requestSequence = request.requestSequence,
            targetLanguage = targetLanguage,
            rawLatinInput = input,
            resolvedScriptText = topText,
            candidateAlternatives = candidates,
            isComposing = true
        )
    }

    private fun evaluate(): TransliterationOutput {
        val input = rawLatinBuffer.toString()
        if (input.isEmpty()) {
            currentResolvedScriptText = ""
            currentCandidateAlternatives = emptyList()
            return TransliterationOutput.empty(currentLanguage, revision)
        }

        val targetLanguage = when (mode) {
            TransliterationMode.LOCKED_LANGUAGE -> lockedLanguage ?: currentLanguage
            TransliterationMode.AUTO -> currentLanguage // Production auto-detection stub
        }

        val model = modelRegistry[targetLanguage]
        if (model == null) {
            // Fail safely if model not registered
            currentResolvedScriptText = input
            currentCandidateAlternatives = emptyList()
            return TransliterationOutput(
                rawLatinInput = input,
                currentLanguage = targetLanguage,
                languageConfidence = 0.0f,
                resolvedScriptText = input,
                candidateAlternatives = emptyList(),
                compositionRevision = revision,
                isComposing = true
            )
        }

        val candidates = model.transliterate(input, precedingCommittedWords)
        val topText = candidates.firstOrNull()?.commitText ?: model.transliteratePrefix(input)

        currentResolvedScriptText = topText
        currentCandidateAlternatives = candidates

        return TransliterationOutput(
            rawLatinInput = input,
            currentLanguage = targetLanguage,
            languageConfidence = languageScores[targetLanguage] ?: 1.0f,
            resolvedScriptText = topText,
            candidateAlternatives = candidates,
            compositionRevision = revision,
            isComposing = true
        )
    }
}
