package com.aeris.engine.input

import com.aeris.core.model.prediction.AutocorrectTransaction
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.SeparatorPolicy
import com.aeris.core.model.touch.TouchObservation

sealed class BackspacePlan {
    data class DeleteOne(val postRequest: PredictionRequest) : BackspacePlan()
    data class RevertAutocorrect(
        val charsToDelete: Int,
        val textToRestore: String,
        val postRequest: PredictionRequest
    ) : BackspacePlan()
}

data class WordSeparatorPlan(
    val charsToDeleteBeforeCursor: Int,
    val textToCommit: String,
    val transaction: AutocorrectTransaction?,
    val postRequest: PredictionRequest
)

data class CandidateAcceptancePlan(
    val charsToDeleteBeforeCursor: Int,
    val textToCommit: String,
    val postAcceptanceRequest: PredictionRequest
)

enum class CompositionSource {
    DIRECT,
    ITRANS,
    TRANSLITERATION
}

class CompositionSession(
    private var sessionGeneration: Long = 1L
) {
    private var compositionRevision: Long = 0L
    private var requestSequence: Long = 0L

    private val currentComposingBuffer = StringBuilder()
    private val currentComposingTouches = mutableListOf<TouchObservation>()
    private val precedingWordsHistory = mutableListOf<String>()
    private var policy: PredictionPolicy = PredictionPolicy.Default

    private var activeAutocorrectTransaction: AutocorrectTransaction? = null

    val currentGeneration: Long get() = sessionGeneration
    val currentRevision: Long get() = compositionRevision
    val activeTransaction: AutocorrectTransaction? get() = activeAutocorrectTransaction

    fun startNewSession(newPolicy: PredictionPolicy): Long {
        sessionGeneration++
        compositionRevision = 0L
        requestSequence = 0L
        currentComposingBuffer.clear()
        currentComposingTouches.clear()
        precedingWordsHistory.clear()
        policy = newPolicy
        activeAutocorrectTransaction = null
        return sessionGeneration
    }

    fun onCharacterTyped(char: String, observation: TouchObservation? = null): PredictionRequest {
        compositionRevision++
        // Invalidate autocorrect revert on meaningful character input
        activeAutocorrectTransaction = null
        currentComposingBuffer.append(char)
        if (observation != null) {
            currentComposingTouches.add(observation)
        }
        requestSequence++

        return createPredictionRequest()
    }

    fun replaceActiveComposition(
        resolvedUnicodeText: String,
        source: CompositionSource = CompositionSource.ITRANS
    ): PredictionRequest {
        compositionRevision++
        activeAutocorrectTransaction = null
        currentComposingBuffer.clear()
        currentComposingTouches.clear()
        currentComposingBuffer.append(resolvedUnicodeText)
        requestSequence++

        return createPredictionRequest()
    }

    fun onBackspace(): BackspacePlan {
        compositionRevision++
        requestSequence++

        val transaction = activeAutocorrectTransaction
        if (transaction != null && transaction.sessionGeneration == sessionGeneration) {
            // Autocorrect Undo: Revert back to original typo token
            val charsToDelete = transaction.correctedToken.length + transaction.separator.length
            val original = transaction.originalToken

            activeAutocorrectTransaction = null
            currentComposingBuffer.clear()
            currentComposingTouches.clear()
            currentComposingBuffer.append(original)

            // Remove the corrected token from history
            if (precedingWordsHistory.isNotEmpty()) {
                precedingWordsHistory.removeAt(precedingWordsHistory.size - 1)
            }

            return BackspacePlan.RevertAutocorrect(
                charsToDelete = charsToDelete,
                textToRestore = original,
                postRequest = createPredictionRequest()
            )
        }

        // Normal backspace: delete from composing buffer if active
        if (currentComposingBuffer.isNotEmpty()) {
            currentComposingBuffer.deleteCharAt(currentComposingBuffer.length - 1)
            if (currentComposingTouches.isNotEmpty()) {
                currentComposingTouches.removeAt(currentComposingTouches.size - 1)
            }
        }

        return BackspacePlan.DeleteOne(
            postRequest = createPredictionRequest()
        )
    }

    fun onWordSeparator(
        separator: String,
        correctionCandidate: String? = null
    ): WordSeparatorPlan {
        compositionRevision++
        requestSequence++

        val rawWord = currentComposingBuffer.toString().trim()

        if (rawWord.isNotEmpty() && correctionCandidate != null && correctionCandidate != rawWord) {
            // High-confidence Autocorrect Commit
            val transaction = AutocorrectTransaction(
                originalToken = rawWord,
                correctedToken = correctionCandidate,
                separator = separator,
                sessionGeneration = sessionGeneration,
                compositionRevision = compositionRevision
            )
            activeAutocorrectTransaction = transaction

            precedingWordsHistory.add(correctionCandidate)
            if (precedingWordsHistory.size > 5) {
                precedingWordsHistory.removeAt(0)
            }
            currentComposingBuffer.clear()
            currentComposingTouches.clear()

            return WordSeparatorPlan(
                charsToDeleteBeforeCursor = rawWord.length,
                textToCommit = correctionCandidate + separator,
                transaction = transaction,
                postRequest = createPredictionRequest()
            )
        }

        // Standard Word Separator Commit
        activeAutocorrectTransaction = null
        if (rawWord.isNotEmpty()) {
            precedingWordsHistory.add(rawWord)
            if (precedingWordsHistory.size > 5) {
                precedingWordsHistory.removeAt(0)
            }
            currentComposingBuffer.clear()
            currentComposingTouches.clear()
        }

        return WordSeparatorPlan(
            charsToDeleteBeforeCursor = 0,
            textToCommit = separator,
            transaction = null,
            postRequest = createPredictionRequest()
        )
    }

    fun onExternalCursorOrSelectionChange() {
        // The old suffix no longer describes the new insertion point.
        precedingWordsHistory.clear()
        compositionRevision++
        currentComposingBuffer.clear()
        currentComposingTouches.clear()
        activeAutocorrectTransaction = null
        requestSequence++
    }

    fun resetComposingState() {
        compositionRevision++
        currentComposingBuffer.clear()
        currentComposingTouches.clear()
        activeAutocorrectTransaction = null
        requestSequence++
    }

    fun getActiveComposingToken(): ComposingToken {
        val text = currentComposingBuffer.toString()
        return ComposingToken(
            text = text,
            replacementLength = text.length,
            isComposingActive = text.isNotEmpty()
        )
    }

    fun getActiveComposingTouches(): List<TouchObservation> = currentComposingTouches.toList()

    fun createCandidateAcceptancePlan(
        candidate: PredictionCandidate,
        separatorPolicy: SeparatorPolicy = SeparatorPolicy.SPACE
    ): CandidateAcceptancePlan {
        activeAutocorrectTransaction = null

        val currentPrefix = currentComposingBuffer.toString()
        val replacementLength = currentPrefix.length

        val textToCommit = when (separatorPolicy) {
            SeparatorPolicy.SPACE -> "${candidate.commitText} "
            SeparatorPolicy.NONE -> candidate.commitText
            SeparatorPolicy.CONTEXTUAL -> "${candidate.commitText} "
        }

        // Update internal context state
        compositionRevision++
        currentComposingBuffer.clear()
        currentComposingTouches.clear()
        // An accepted phrase has multiple real words. A following prediction
        // must see the last component, not a single synthetic phrase token.
        for (word in candidate.commitText.trim().split(' ')) {
            if (word.isEmpty()) continue
            precedingWordsHistory.add(word)
            if (precedingWordsHistory.size > 5) precedingWordsHistory.removeAt(0)
        }
        requestSequence++

        return CandidateAcceptancePlan(
            charsToDeleteBeforeCursor = replacementLength,
            textToCommit = textToCommit,
            postAcceptanceRequest = createPredictionRequest()
        )
    }

    fun getPrecedingWords(): List<String> = precedingWordsHistory.toList()

    fun getCurrentPredictionRequest(): PredictionRequest = createPredictionRequest()

    private fun createPredictionRequest(): PredictionRequest {
        return PredictionRequest(
            sessionGeneration = sessionGeneration,
            compositionRevision = compositionRevision,
            requestSequence = requestSequence,
            composingPrefix = currentComposingBuffer.toString(),
            precedingWords = precedingWordsHistory.toList(),
            policy = policy,
            touchSequence = currentComposingTouches.toList()
        )
    }
}
