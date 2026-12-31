package com.aeris.engine.prediction.coordinator

import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.PredictionResult
import com.aeris.core.model.prediction.SuggestionState
import com.aeris.engine.prediction.PredictionEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

import com.aeris.core.model.touch.TouchEvidence
import java.util.concurrent.ConcurrentHashMap

@OptIn(ExperimentalCoroutinesApi::class)
class PredictionCoordinator(
    private val predictionEngine: PredictionEngine,
    private val coroutineScope: CoroutineScope
) {
    private val _suggestionState = MutableStateFlow(SuggestionState.Idle)
    val suggestionState: StateFlow<SuggestionState> = _suggestionState.asStateFlow()

    // Retain the newest request even before the collector starts. Identity
    // distinguishes a reset followed by reuse of the same editor coordinates.
    private class Pending(val request: PredictionRequest)
    private val pending = MutableStateFlow<Pending?>(null)
    private val provisionalEvidenceMap = ConcurrentHashMap<Int, TouchEvidence>()
    private val provisionalEvidenceFlow = MutableSharedFlow<Pair<Int, TouchEvidence?>>(extraBufferCapacity = 16)

    init {
        coroutineScope.launch {
            pending.collectLatest { work ->
                if (work != null) processPredictionResult(work, predictionEngine.predict(work.request))
            }
        }
        // Asynchronous consumption of provisional DOWN evidence without blocking ContactFeedbackEngine
        coroutineScope.launch {
            provisionalEvidenceFlow.collect { (pointerId, evidence) ->
                onProvisionalEvidenceDispatched(pointerId, evidence)
            }
        }
    }

    /**
     * Dispatches provisional TouchEvidence on ACTION_DOWN asynchronously.
     * Non-blocking O(1) buffer emit.
     */
    fun onProvisionalTouchEvidence(evidence: TouchEvidence) {
        provisionalEvidenceMap[evidence.pointerId] = evidence
        provisionalEvidenceFlow.tryEmit(evidence.pointerId to evidence)
    }

    /**
     * Retracts provisional evidence on cancel, swipe, or long-press.
     */
    fun retractProvisionalEvidence(pointerId: Int) {
        provisionalEvidenceMap.remove(pointerId)
        provisionalEvidenceFlow.tryEmit(pointerId to null)
    }

    /**
     * Replaces provisional evidence (e.g. drift or alternative resolution).
     */
    fun replaceProvisionalEvidence(pointerId: Int, newEvidence: TouchEvidence) {
        provisionalEvidenceMap[pointerId] = newEvidence
        provisionalEvidenceFlow.tryEmit(pointerId to newEvidence)
    }

    fun getProvisionalEvidence(pointerId: Int): TouchEvidence? = provisionalEvidenceMap[pointerId]

    private fun onProvisionalEvidenceDispatched(pointerId: Int, evidence: TouchEvidence?) {
        // Asynchronously process provisional spatial evidence without blocking tactile feedback
    }

    fun submitRequest(request: PredictionRequest) = synchronized(this) {
        if (!request.policy.predictionsAllowed) {
            pending.value = null
            _suggestionState.value = SuggestionState.Idle
        } else {
            pending.value = Pending(request)
        }
    }

    fun reset() = synchronized(this) {
        pending.value = null
        provisionalEvidenceMap.clear()
        _suggestionState.value = SuggestionState.Idle
    }

    private fun processPredictionResult(work: Pending, result: PredictionResult) = synchronized(this) {
        val request = work.request
        if (pending.value !== work || result.sessionGeneration != request.sessionGeneration ||
            result.compositionRevision != request.compositionRevision ||
            result.requestSequence != request.requestSequence
        ) return@synchronized

        // Validation and publication share the reset lock.
        _suggestionState.value = SuggestionState(
            candidates = result.candidates,
            composingPrefix = request.composingPrefix,
            isVisible = result.candidates.isNotEmpty(),
            sessionGeneration = result.sessionGeneration,
            compositionRevision = result.compositionRevision
        )
    }
}
