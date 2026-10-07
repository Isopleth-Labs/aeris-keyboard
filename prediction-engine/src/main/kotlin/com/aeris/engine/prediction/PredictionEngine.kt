package com.aeris.engine.prediction

import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.PredictionResult
import com.aeris.engine.prediction.autocorrect.AutocorrectCandidate

interface PredictionEngine {
    suspend fun predict(request: PredictionRequest): PredictionResult
    fun evaluateWordCommit(token: String, policy: PredictionPolicy): AutocorrectCandidate?
    fun learnWord(word: String, policy: PredictionPolicy)
    fun clearPersonalVocabulary() {}
    val personalVocabularySize: Int get() = 0
}
