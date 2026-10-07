package com.aeris.core.model.transliteration

import kotlinx.serialization.Serializable

/**
 * Canonical language identity for multilingual transliteration across Aeris.
 * Shared across core-model, settings, input-engine, IME, and prediction subsystems.
 */
@Serializable
enum class TransliterationLanguage(
    val languageTag: String,
    val scriptTag: String,
    val displayName: String
) {
    HINDI("hi-IN", "Deva", "Hindi"),
    MARATHI("mr-IN", "Deva", "Marathi"),
    GUJARATI("gu-IN", "Gujr", "Gujarati"),
    PUNJABI("pa-IN", "Guru", "Punjabi"),
    BENGALI("bn-IN", "Beng", "Bengali"),
    TAMIL("ta-IN", "Taml", "Tamil"),
    TELUGU("te-IN", "Telu", "Telugu"),
    KANNADA("kn-IN", "Knda", "Kannada"),
    MALAYALAM("ml-IN", "Mlym", "Malayalam")
}
