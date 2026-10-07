package com.aeris.core.model.transliteration

import kotlinx.serialization.Serializable

/**
 * Engine-neutral transliteration candidate produced by transliteration models.
 *
 * Retains complete linguistic and source provenance (language, script, confidence score, source tag)
 * across input-engine, to be mapped to prediction types only at the IME/coordinator integration boundary.
 */
@Serializable
data class TransliterationCandidate(
    val commitText: String,
    val language: TransliterationLanguage,
    val script: String,
    val transliterationScore: Int,
    val source: String
)
