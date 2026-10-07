package com.aeris.core.model.transliteration

import kotlinx.serialization.Serializable

/**
 * Operating mode for multilingual transliteration.
 *
 * - [AUTO]: Automatic language detection among enabled languages (future milestone).
 * - [LOCKED_LANGUAGE]: Fixed active language (e.g. Hindi in MT-1).
 */
@Serializable
enum class TransliterationMode {
    AUTO,
    LOCKED_LANGUAGE
}
