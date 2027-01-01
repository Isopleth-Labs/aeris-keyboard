package com.aeris.engine.prediction.coordinator

import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.PredictionResult
import com.aeris.core.model.prediction.SuggestionState
import com.aeris.engine.prediction.PredictionEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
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

    // Draining two thumb releases can enqueue two revisions in one turn.
    // The newer request invalidates the older one even before collection.
    private val requestFlow = MutableSharedFlow<PredictionRequest>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    private val provisionalEvidenceMap = ConcurrentHashMap<Int, TouchEvidence>()
    private val provisionalEvidenceFlow = MutableSharedFlow<Pair<Int, TouchEvidence?>>(extraBufferCapacity = 16)

    @Volatile
    private var currentSessionGeneration: Long? = null

    @Volatile
    private var currentCompositionRevision: Long = 0L

    @Volatile
    private var latestDispatchedSequence: Long = 0L

    init {
        // Level 1 Stale Protection: coroutine cancellation / collectLatest
        coroutineScope.launch {
            requestFlow.collectLatest { request ->
                val result = predictionEngine.predict(request)
                processPredictionResult(result)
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

    fun submitRequest(request: PredictionRequest) {
        synchronized(this) {
            if (!request.policy.predictionsAllowed) {
                currentSessionGeneration = null
                _suggestionState.value = SuggestionState.Idle
                return
            }
            currentSessionGeneration = request.sessionGeneration
            currentCompositionRevision = request.compositionRevision
            latestDispatchedSequence = request.requestSequence
        }

        requestFlow.tryEmit(request)
    }

    fun reset() {
        synchronized(this) {
            currentSessionGeneration = null
            currentCompositionRevision = 0L
            latestDispatchedSequence = 0L
            _suggestionState.value = SuggestionState.Idle
        }
        provisionalEvidenceMap.clear()
    }

    private fun processPredictionResult(result: PredictionResult) {
        // Level 2 Stale Protection: Exact generation, revision & sequence validation immediately before publishing
        synchronized(this) {
            if (result.sessionGeneration != currentSessionGeneration ||
                result.compositionRevision != currentCompositionRevision ||
                result.requestSequence != latestDispatchedSequence
            ) {
                return
            }
            // Publish under the same lock as validation and reset. A reset
            // between those operations must never resurrect stale candidates.
            val hasCandidates = result.candidates.isNotEmpty()
            _suggestionState.value = SuggestionState(
                candidates = result.candidates,
                composingPrefix = "",
                isVisible = hasCandidates,
                sessionGeneration = result.sessionGeneration,
                compositionRevision = result.compositionRevision
            )
        }
    }
}
