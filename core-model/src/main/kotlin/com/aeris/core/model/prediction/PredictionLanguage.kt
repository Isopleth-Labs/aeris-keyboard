package com.aeris.core.model.prediction

import kotlinx.serialization.Serializable

@Serializable
enum class PredictionLanguage(val standardTag: String, val displayName: String) {
    ENGLISH("en-US", "English (US)"),
    HINDI("hi-IN", "Hindi (हिन्दी)");

    companion object {
        fun fromTag(rawTag: String?): PredictionLanguage {
            if (rawTag.isNullOrBlank()) return ENGLISH
            val normalized = rawTag.trim().replace('_', '-')
            val parts = normalized.split('-')
            val primary = parts[0].lowercase()
            val subtags = parts.drop(1).map { it.lowercase() }

            val isLatinScript = subtags.contains("latn")

            return when (primary) {
                "hi" -> {
                    // hi-Latn / hi-Latn-IN must NEVER route to HindiPredictionModel (Devanagari script)
                    // Reserved for Phase 2B.2 Hinglish
                    if (isLatinScript) {
                        ENGLISH
                    } else {
                        HINDI
                    }
                }
                "en" -> ENGLISH
                else -> ENGLISH
            }
        }
    }
}
