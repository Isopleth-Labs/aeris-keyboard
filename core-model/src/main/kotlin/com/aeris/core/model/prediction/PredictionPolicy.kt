package com.aeris.core.model.prediction

data class PredictionPolicy(
    val predictionsAllowed: Boolean = true,
    val correctionsAllowed: Boolean = true,
    val learningAllowed: Boolean = true,
    val languageTag: String = "en",
    val predictionLanguage: PredictionLanguage = PredictionLanguage.fromTag(languageTag)
) {
    companion object {
        val Default = PredictionPolicy()
        val Suppressed = PredictionPolicy(
            predictionsAllowed = false,
            correctionsAllowed = false,
            learningAllowed = false,
            languageTag = "en",
            predictionLanguage = PredictionLanguage.ENGLISH
        )
    }
}
