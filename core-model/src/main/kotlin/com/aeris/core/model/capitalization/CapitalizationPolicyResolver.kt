package com.aeris.core.model.capitalization

import com.aeris.core.model.session.CapitalizationFlags
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.InputClass
import com.aeris.core.model.session.InputVariation
import com.aeris.core.model.session.ShiftState

enum class ManualShiftState {
    AUTO,
    MANUAL_SHIFTED,
    FORCE_LOWERCASE,
    CAPS_LOCKED
}

object CapitalizationPolicyResolver {

    const val ANDROID_CAP_MODE_CHARACTERS = 0x00001000
    const val ANDROID_CAP_MODE_WORDS = 0x00002000
    const val ANDROID_CAP_MODE_SENTENCES = 0x00004000

    fun getAndroidRequestedModes(flags: CapitalizationFlags): Int {
        var modes = 0
        if (flags.capCharacters) modes = modes or ANDROID_CAP_MODE_CHARACTERS
        if (flags.capWords) modes = modes or ANDROID_CAP_MODE_WORDS
        if (flags.capSentences) modes = modes or ANDROID_CAP_MODE_SENTENCES
        return modes
    }

    /**
     * Resolves the effective ShiftState based on:
     * 1. Keypad / sensitive / non-text editor constraints
     * 2. Manual user shift state precedence (Caps Lock, One-Shot Shift, Force Lowercase)
     * 3. Active language / profile isolation (suppressed for Indic scripts)
     * 4. Android cursor caps mode as primary production authority
     * 5. Optional local text fallback if cursorCapsMode is unavailable / not provided
     */
    fun resolveEffectiveShiftState(
        editorContext: EditorContext,
        manualShiftState: ManualShiftState,
        activeLanguageTag: String,
        cursorCapsMode: Int,
        textBeforeCursorFallback: CharSequence? = null
    ): ShiftState {
        // 1. Sensitive, Keypad, and Non-Text Policy Precedence
        val isKeypad = editorContext.layoutMode.isKeypad
        val isSensitive = editorContext.isSensitive ||
                editorContext.variation == InputVariation.PASSWORD ||
                editorContext.variation == InputVariation.VISIBLE_PASSWORD
        val isNonText = editorContext.inputClass != InputClass.TEXT ||
                editorContext.variation == InputVariation.EMAIL ||
                editorContext.variation == InputVariation.URI ||
                editorContext.variation == InputVariation.FILTER

        if (isKeypad) {
            // Keypad (Phone / Number) strictly suppresses shift
            return ShiftState.OFF
        }

        if (isSensitive || isNonText) {
            // Password or non-text: auto-caps are completely suppressed.
            // Only user manual shift in text password is respected.
            return when (manualShiftState) {
                ManualShiftState.CAPS_LOCKED -> ShiftState.CAPS_LOCKED
                ManualShiftState.MANUAL_SHIFTED -> ShiftState.SHIFTED
                else -> ShiftState.OFF
            }
        }

        // 2. Precedence Level 1: MANUAL_CAPS_LOCK
        // Must remain active until explicitly disabled by user.
        if (manualShiftState == ManualShiftState.CAPS_LOCKED) {
            return ShiftState.CAPS_LOCKED
        }

        // 3. Precedence Level 2: MANUAL_ONE_SHOT_SHIFT
        // User explicitly tapped Shift -> must produce uppercase for next character.
        if (manualShiftState == ManualShiftState.MANUAL_SHIFTED) {
            return ShiftState.SHIFTED
        }

        // 4. Precedence Level 3: FORCE_LOWERCASE
        // User explicitly tapped Shift when auto-shifted -> forces lowercase for next character.
        if (manualShiftState == ManualShiftState.FORCE_LOWERCASE) {
            return ShiftState.OFF
        }

        // 5. Language Isolation:
        // Automatic Android capitalization applies ONLY where the active typing profile uses Latin case semantics.
        // Frozen Indic profiles (hi-IN, mr-IN, gu-IN, pa-IN) suppress automatic capitalization.
        val isLatinTyping = activeLanguageTag.startsWith("en", ignoreCase = true)
        if (!isLatinTyping) {
            return ShiftState.OFF
        }

        // 6. Production Authority: Android cursor caps mode
        val flags = editorContext.capitalizationFlags

        // CAP_CHARACTERS continuous uppercase
        if (flags.capCharacters || (cursorCapsMode and ANDROID_CAP_MODE_CHARACTERS) != 0) {
            return ShiftState.AUTO_CAP_CHARACTERS
        }

        // Check if Android returned caps mode for words or sentences
        if ((cursorCapsMode and ANDROID_CAP_MODE_WORDS) != 0 ||
            (cursorCapsMode and ANDROID_CAP_MODE_SENTENCES) != 0) {
            return ShiftState.SHIFTED
        }

        // 7. Deterministic Fallback if cursorCapsMode == 0 and fallback text provided
        if (textBeforeCursorFallback != null && flags.hasAny) {
            if (flags.capWords && isWordStartFallback(textBeforeCursorFallback)) {
                return ShiftState.SHIFTED
            }
            if (flags.capSentences && isSentenceStartFallback(textBeforeCursorFallback)) {
                return ShiftState.SHIFTED
            }
        }

        return ShiftState.OFF
    }

    /**
     * Deterministic fallback utility for word boundary when Android cursor context is not available.
     */
    fun isWordStartFallback(text: CharSequence): Boolean {
        if (text.isEmpty()) return true
        val lastChar = text.last()
        return Character.isWhitespace(lastChar)
    }

    /**
     * Deterministic fallback utility for sentence start when Android cursor context is not available.
     */
    fun isSentenceStartFallback(text: CharSequence): Boolean {
        if (text.isEmpty()) return true
        var i = text.length - 1
        while (i >= 0 && Character.isWhitespace(text[i])) {
            if (text[i] == '\n') return true
            i--
        }
        if (i < 0) return true
        val hadWhitespace = (i < text.length - 1)
        if (!hadWhitespace) return false

        while (i >= 0 && (text[i] == '"' || text[i] == '\'' || text[i] == ')' || text[i] == ']' || text[i] == '}')) {
            i--
        }
        if (i < 0) return true
        val term = text[i]
        if (term == '.' || term == '?' || term == '!') {
            if (term == '.' && i > 0 && Character.isDigit(text[i - 1])) {
                return false
            }
            return true
        }
        return false
    }
}
