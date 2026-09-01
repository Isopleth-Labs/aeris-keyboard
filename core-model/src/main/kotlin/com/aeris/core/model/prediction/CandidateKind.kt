package com.aeris.core.model.prediction

import kotlinx.serialization.Serializable

@Serializable
enum class CandidateKind {
    COMPLETION,
    NEXT_WORD,
    CORRECTION,
    PERSONAL,
    TRANSLITERATION
}
