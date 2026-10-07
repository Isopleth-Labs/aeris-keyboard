package com.aeris.core.model.key

import kotlinx.serialization.Serializable

@Serializable
sealed interface KeyVariant {
    val displayLabel: String
    val commitText: String

    /** Alternate phonetic/aspirated forms or related letters (e.g. क -> ख, ग -> घ, ड -> ड़) */
    @Serializable
    data class LongPressVariant(
        override val displayLabel: String,
        override val commitText: String = displayLabel
    ) : KeyVariant

    /** Composite conjunct letters composed of canonical base + virama + consonant */
    @Serializable
    data class ConjunctShortcut(
        override val displayLabel: String,
        override val commitText: String
    ) : KeyVariant

    /** Matra to independent full vowel shortcuts (e.g. ◌ा -> आ, ◌ि -> इ) */
    @Serializable
    data class IndependentVowelShortcut(
        override val displayLabel: String,
        override val commitText: String = displayLabel
    ) : KeyVariant

    /** Advanced typographical & script controls like ZWNJ, ZWJ, Danda */
    @Serializable
    data class AdvancedUnicodeControl(
        override val displayLabel: String,
        override val commitText: String,
        val description: String
    ) : KeyVariant
}
