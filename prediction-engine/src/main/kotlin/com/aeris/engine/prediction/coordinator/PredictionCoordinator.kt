package com.aeris.engine.prediction.coordinator

import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.PredictionResult
import com.aeris.core.model.prediction.SuggestionState
import com.aeris.engine.prediction.PredictionEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class PredictionCoordinator(
    private val predictionEngine: PredictionEngine,
    private val coroutineScope: CoroutineScope
) {
    private val _suggestionState = MutableStateFlow(SuggestionState.Idle)
    val suggestionState: StateFlow<SuggestionState> = _suggestionState.asStateFlow()

    private val requestFlow = MutableSharedFlow<PredictionRequest>(extraBufferCapacity = 1)

    private var currentSessionGeneration: Long = 0L
    private var currentCompositionRevision: Long = 0L
    private var latestDispatchedSequence: Long = 0L

    init {
        coroutineScope.launch {
            requestFlow.collectLatest { request ->
                val result = predictionEngine.predict(request)
                processPredictionResult(result)
            }
        }
    }

    fun submitRequest(request: PredictionRequest) {
        currentSessionGeneration = request.sessionGeneration
        currentCompositionRevision = request.compositionRevision
        latestDispatchedSequence = request.requestSequence

        if (request.isSensitiveContext) {
            _suggestionState.value = SuggestionState.Idle
            return
        }

        requestFlow.tryEmit(request)
    }

    fun reset() {
        currentSessionGeneration = 0L
        currentCompositionRevision = 0L
        latestDispatchedSequence = 0L
        _suggestionState.value = SuggestionState.Idle
    }

    private fun processPredictionResult(result: PredictionResult) {
        // Freshness Guard: Discard stale results from previous sessions/revisions
        if (result.sessionGeneration != currentSessionGeneration ||
            result.compositionRevision != currentCompositionRevision ||
            result.requestSequence < latestDispatchedSequence
        ) {
            return
        }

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
