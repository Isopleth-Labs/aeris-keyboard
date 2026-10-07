package com.aeris.ime.sound

import com.aeris.core.model.key.KeyType
import com.aeris.engine.gesture.GestureAction

/**
 * Deterministic sound-policy decision: should this logical keyboard action produce
 * exactly one key-click sound?
 *
 * This is a pure function with zero side effects.
 * Callers use the boolean result to gate [KeySoundPlayer.playStandardKeyClick].
 *
 * Invariant: ONE_LOGICAL_TEXT_COMMIT <= ONE_SOUND.
 */
object KeySoundPolicy {

    /**
     * Returns `true` if exactly one key-click should be played for the given action.
     *
     * @param action           The resolved gesture action.
     * @param soundEnabled     `RuntimeKeyboardConfig.soundOnKeypress`.
     * @param isSensitiveField `true` for password, visible-password, web-password and
     *                         any other editor context classified as sensitive.
     * @param backspaceRepeated `true` when the backspace key has already fired
     *                          repeat ticks during the current hold. When `true`,
     *                          the release-tap must NOT produce a click because the
     *                          hold was a repeat gesture, not a quick tap.
     * @param backspaceTransferredToSwipe `true` when the hold transferred to swipe-delete.
     */
    fun shouldPlaySound(
        action: GestureAction,
        soundEnabled: Boolean,
        isSensitiveField: Boolean,
        backspaceRepeated: Boolean = false,
        backspaceTransferredToSwipe: Boolean = false
    ): Boolean {
        if (!soundEnabled || isSensitiveField) return false

        return when (action) {
            is GestureAction.TapKey -> {
                if (action.keyType == KeyType.BACKSPACE) {
                    // Quick-tap backspace: sound only when not repeated and not swipe-transferred
                    !backspaceRepeated && !backspaceTransferredToSwipe
                } else {
                    // All other key taps: one click per logical commit
                    true
                }
            }

            is GestureAction.CommitVariant -> {
                // Variant commit is a text-commit action → one click.
                true
            }

            // DoubleTapKey: shift/caps-lock is meta-only, not a text commit.
            // Other double-tap actions: the constituent TapKey already produced the sound
            // for the first commit; the double-tap fires only meta recognition (caps lock).
            // Therefore: ZERO sound from DoubleTapKey to enforce ONE_LOGICAL_TEXT_COMMIT <= ONE_SOUND.
            is GestureAction.DoubleTapKey -> false

            // All gesture-continuous, navigation, meta, and popup actions: ZERO sound.
            is GestureAction.StartCursorGlide -> false
            is GestureAction.MoveCursor -> false
            is GestureAction.EndCursorGlide -> false
            is GestureAction.StartDeleteSwipe -> false
            is GestureAction.UpdateDeleteSwipe -> false
            is GestureAction.CommitDeleteSwipe -> false
            is GestureAction.CancelDeleteSwipe -> false
            is GestureAction.LongPressActivated -> false
            is GestureAction.VariantSelectionChanged -> false
            is GestureAction.FlickSymbol -> true
            is GestureAction.None -> false
            is GestureAction.CancelGesture -> false
        }
    }
}
