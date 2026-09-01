package com.aeris.engine.prediction

import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.PredictionResult

interface PredictionEngine {
    /**
     * Executes asynchronous, non-blocking prediction for the given request context.
     * Returns a PredictionResult containing ranked candidates or empty list if cancelled/stale.
     */
    suspend fun predict(request: PredictionRequest): PredictionResult
}
