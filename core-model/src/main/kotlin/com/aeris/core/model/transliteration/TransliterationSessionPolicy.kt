package com.aeris.core.model.transliteration

import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.EditorLayoutMode
import kotlinx.serialization.Serializable

/**
 * Categorical explanation for the transliteration policy decision.
 */
@Serializable
enum class TransliterationPolicyReason {
    SUPPRESSED_BY_EDITOR_MODE,
    NATIVE_LAYOUT_OWNERSHIP,
    PRESET_HINDI_TRANSLITERATION,
    ENABLED_LOCKED_TARGET,
    ENABLED_AUTO_MODE,
    DISABLED_BY_USER_CONFIG,
    UNSUPPORTED_LAYOUT
}

/**
 * Pure, stateless input parameters evaluated by [TransliterationSessionPolicy].
 * Note: Does NOT store session generation (session generation is owned by the session controller).
 */
@Serializable
data class TransliterationSessionPolicyInput(
    val activeLayoutPreset: LayoutPresetId,
    val activeLanguageBinding: String,
    val editorLayoutMode: EditorLayoutMode,
    val transliterationEnabled: Boolean,
    val transliterationMode: TransliterationMode,
    val lockedTargetLanguage: TransliterationLanguage
)

/**
 * Pure policy evaluation output determining whether transliteration is active
 * and what the effective target language is.
 *
 * Precedence Order (Locked):
 * 1. EDITOR_LAYOUT_MODE (PHONE, NUMBER, PASSWORD/PIN suppress transliteration)
 * 2. EXPLICIT NATIVE/SPECIALIZED LAYOUT (InScript, KrutiDev, Remington, ITRANS own session)
 * 3. DEDICATED TRANSLITERATION PRESET (HINDI_TRANSLITERATION runs regardless of English toggle)
 * 4. ENGLISH QWERTY TRANSLITERATION CONFIG (AERIS_DEFAULT toggle ON/OFF + target language)
 */
@Serializable
data class TransliterationSessionPolicy(
    val enabled: Boolean,
    val effectiveTargetLanguage: TransliterationLanguage?,
    val reason: TransliterationPolicyReason
) {
    companion object {
        private val NATIVE_EXPLICIT_PRESETS = setOf(
            LayoutPresetId.HINDI_DEFAULT,
            LayoutPresetId.HINDI_INSCRIPT,
            LayoutPresetId.HINDI_ENHANCED_INSCRIPT,
            LayoutPresetId.HINDI_KRUTIDEV_UNICODE,
            LayoutPresetId.HINDI_REMINGTON,
            LayoutPresetId.HINDI_PHONETIC,
            LayoutPresetId.HINDI_PHONETIC_ITRANS,
            LayoutPresetId.HINDI_AERIS,
            LayoutPresetId.HINDI_COMPACT,
            LayoutPresetId.HINDI_12KEY
        )

        fun resolve(input: TransliterationSessionPolicyInput): TransliterationSessionPolicy {
            // 1. EDITOR_LAYOUT_MODE Precedence:
            // PHONE, NUMBER, PASSWORD/PIN always suppress transliteration
            if (input.editorLayoutMode == EditorLayoutMode.PHONE ||
                input.editorLayoutMode == EditorLayoutMode.NUMBER ||
                input.editorLayoutMode == EditorLayoutMode.PASSWORD
            ) {
                return TransliterationSessionPolicy(
                    enabled = false,
                    effectiveTargetLanguage = null,
                    reason = TransliterationPolicyReason.SUPPRESSED_BY_EDITOR_MODE
                )
            }

            // 2. EXPLICIT NATIVE/SPECIALIZED LAYOUT Precedence:
            // Native Devanagari layouts own the session; transliteration is completely bypassed
            if (input.activeLayoutPreset in NATIVE_EXPLICIT_PRESETS) {
                return TransliterationSessionPolicy(
                    enabled = false,
                    effectiveTargetLanguage = null,
                    reason = TransliterationPolicyReason.NATIVE_LAYOUT_OWNERSHIP
                )
            }

            // 3. DEDICATED TRANSLITERATION PRESET Precedence:
            // Dedicated preset runs regardless of English toggle
            if (input.activeLayoutPreset == LayoutPresetId.HINDI_TRANSLITERATION) {
                return TransliterationSessionPolicy(
                    enabled = true,
                    effectiveTargetLanguage = TransliterationLanguage.HINDI,
                    reason = TransliterationPolicyReason.PRESET_HINDI_TRANSLITERATION
                )
            }

            // 4. ENGLISH QWERTY TRANSLITERATION CONFIG:
            // English/Latin QWERTY (e.g. AERIS_DEFAULT)
            if (input.activeLayoutPreset == LayoutPresetId.AERIS_DEFAULT) {
                if (!input.transliterationEnabled) {
                    return TransliterationSessionPolicy(
                        enabled = false,
                        effectiveTargetLanguage = null,
                        reason = TransliterationPolicyReason.DISABLED_BY_USER_CONFIG
                    )
                }

                return when (input.transliterationMode) {
                    TransliterationMode.LOCKED_LANGUAGE -> TransliterationSessionPolicy(
                        enabled = true,
                        effectiveTargetLanguage = input.lockedTargetLanguage,
                        reason = TransliterationPolicyReason.ENABLED_LOCKED_TARGET
                    )
                    TransliterationMode.AUTO -> TransliterationSessionPolicy(
                        enabled = true,
                        effectiveTargetLanguage = input.lockedTargetLanguage,
                        reason = TransliterationPolicyReason.ENABLED_AUTO_MODE
                    )
                }
            }

            // Fallback for any other unknown/unsupported layout
            return TransliterationSessionPolicy(
                enabled = false,
                effectiveTargetLanguage = null,
                reason = TransliterationPolicyReason.UNSUPPORTED_LAYOUT
            )
        }
    }
}
