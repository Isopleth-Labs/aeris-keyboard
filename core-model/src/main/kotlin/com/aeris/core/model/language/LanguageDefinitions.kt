package com.aeris.core.model.language

import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlinx.serialization.Serializable

/**
 * Canonical definition for a supported language in Aeris.
 */
@Serializable
data class SupportedLanguage(
    val languageTag: String,
    val displayName: String,
    val nativeName: String,
    val shortLabel: String,
    val scriptTag: String,
    val transliterationLanguage: TransliterationLanguage?
)

/**
 * Authoritative registry of supported languages for Aeris V1.
 */
object LanguageDefinitions {

    val ENGLISH_US = SupportedLanguage(
        languageTag = "en-US",
        displayName = "English (US)",
        nativeName = "English (US)",
        shortLabel = "EN",
        scriptTag = "Latn",
        transliterationLanguage = null
    )

    val HINDI = SupportedLanguage(
        languageTag = "hi-IN",
        displayName = "Hindi (India)",
        nativeName = "हिन्दी",
        shortLabel = "हि",
        scriptTag = "Deva",
        transliterationLanguage = TransliterationLanguage.HINDI
    )

    val MARATHI = SupportedLanguage(
        languageTag = "mr-IN",
        displayName = "Marathi (India)",
        nativeName = "मराठी",
        shortLabel = "म",
        scriptTag = "Deva",
        transliterationLanguage = TransliterationLanguage.MARATHI
    )

    val GUJARATI = SupportedLanguage(
        languageTag = "gu-IN",
        displayName = "Gujarati (India)",
        nativeName = "ગુજરાતી",
        shortLabel = "ગુ",
        scriptTag = "Gujr",
        transliterationLanguage = TransliterationLanguage.GUJARATI
    )

    val PUNJABI = SupportedLanguage(
        languageTag = "pa-IN",
        displayName = "Punjabi (India)",
        nativeName = "ਪੰਜਾਬੀ",
        shortLabel = "ਪੰ",
        scriptTag = "Guru",
        transliterationLanguage = TransliterationLanguage.PUNJABI
    )

    val ALL_SUPPORTED_LANGUAGES: List<SupportedLanguage> = listOf(
        ENGLISH_US,
        HINDI,
        MARATHI,
        GUJARATI,
        PUNJABI
    )

    /** Production default enabled languages for Milestone 1 (English and Hindi). */
    val DEFAULT_ENABLED_LANGUAGE_TAGS: List<String> = listOf("en-US", "hi-IN")
    const val DEFAULT_CURRENT_LANGUAGE_TAG: String = "en-US"

    fun getByTag(tag: String?): SupportedLanguage? {
        if (tag == null) return null
        return ALL_SUPPORTED_LANGUAGES.firstOrNull { it.languageTag.equals(tag, ignoreCase = true) }
    }

    fun isIndic(tag: String?): Boolean {
        val lang = getByTag(tag) ?: return false
        return lang.transliterationLanguage != null
    }
}
