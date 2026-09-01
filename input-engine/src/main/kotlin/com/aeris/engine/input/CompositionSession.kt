package com.aeris.engine.input

import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionRequest

class CompositionSession(
    private var sessionGeneration: Long = 1L
) {
    private var compositionRevision: Long = 0L
    private var requestSequence: Long = 0L

    private val currentComposingBuffer = StringBuilder()
    private val precedingWordsHistory = mutableListOf<String>()
    private var isSensitiveContext: Boolean = false

    val currentGeneration: Long get() = sessionGeneration
    val currentRevision: Long get() = compositionRevision

    fun startNewSession(isSensitive: Boolean): Long {
        sessionGeneration++
        compositionRevision = 0L
        requestSequence = 0L
        currentComposingBuffer.clear()
        precedingWordsHistory.clear()
        isSensitiveContext = isSensitive
        return sessionGeneration
    }

    fun onCharacterTyped(char: String): PredictionRequest {
        compositionRevision++
        currentComposingBuffer.append(char)
        requestSequence++

        return createPredictionRequest()
    }

    fun onBackspace(): PredictionRequest {
        compositionRevision++
        if (currentComposingBuffer.isNotEmpty()) {
            currentComposingBuffer.deleteCharAt(currentComposingBuffer.length - 1)
        }
        requestSequence++

        return createPredictionRequest()
    }

    fun onWordSeparator(separator: String): PredictionRequest {
        compositionRevision++
        if (currentComposingBuffer.isNotEmpty()) {
            val finishedWord = currentComposingBuffer.toString().trim()
            if (finishedWord.isNotEmpty()) {
                precedingWordsHistory.add(finishedWord)
                if (precedingWordsHistory.size > 5) {
                    precedingWordsHistory.removeAt(0)
                }
            }
            currentComposingBuffer.clear()
        }
        requestSequence++

        return createPredictionRequest()
    }

    fun onExternalCursorOrSelectionChange() {
        compositionRevision++
        currentComposingBuffer.clear()
        requestSequence++
    }

    fun resetComposingState() {
        compositionRevision++
        currentComposingBuffer.clear()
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

    fun createCandidateAcceptancePlan(
        candidate: PredictionCandidate,
        addTrailingSpace: Boolean = true
    ): CandidateAcceptancePlan {
        val currentPrefix = currentComposingBuffer.toString()
        val replacementLength = if (candidate.replacementSpanLength > 0) {
            candidate.replacementSpanLength
        } else {
            currentPrefix.length
        }

        val textToCommit = if (addTrailingSpace) {
            "${candidate.commitText} "
        } else {
            candidate.commitText
        }

        // Update internal context state
        compositionRevision++
        currentComposingBuffer.clear()
        precedingWordsHistory.add(candidate.commitText.trim())
        if (precedingWordsHistory.size > 5) {
            precedingWordsHistory.removeAt(0)
        }
        requestSequence++

        return CandidateAcceptancePlan(
            charsToDeleteBeforeCursor = replacementLength,
            textToCommit = textToCommit,
            postAcceptanceRequest = createPredictionRequest()
        )
    }

    private fun createPredictionRequest(): PredictionRequest {
        return PredictionRequest(
            sessionGeneration = sessionGeneration,
            compositionRevision = compositionRevision,
            requestSequence = requestSequence,
            composingPrefix = currentComposingBuffer.toString(),
            precedingWords = precedingWordsHistory.toList(),
            languageTag = "en",
            isSensitiveContext = isSensitiveContext
        )
    }
}

data class CandidateAcceptancePlan(
    val charsToDeleteBeforeCursor: Int,
    val textToCommit: String,
    val postAcceptanceRequest: PredictionRequest
)
