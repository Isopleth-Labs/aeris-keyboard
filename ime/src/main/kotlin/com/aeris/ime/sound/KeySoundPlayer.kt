package com.aeris.ime.sound

import android.media.AudioManager

/**
 * Minimal V1 key-sound playback abstraction.
 *
 * Production implementation captures [AudioManager] once from the IME service context.
 * Test implementation counts calls without requiring a real speaker.
 *
 * Contract:
 * - [playStandardKeyClick] is the ONLY playback operation for V1.
 * - Callers are responsible for policy gating (sound enabled, sensitive editor, etc.).
 * - Implementations must never throw; audio failure is silently swallowed.
 */
interface KeySoundPlayer {
    fun playStandardKeyClick()
}

/**
 * Production [KeySoundPlayer] backed by [AudioManager.playSoundEffect].
 *
 * The [AudioManager] reference is resolved once during IME initialisation and held
 * for the process lifetime. This avoids per-keypress [Context.getSystemService] lookups.
 *
 * Uses [AudioManager.FX_KEYPRESS_STANDARD] exclusively — no custom audio engine,
 * SoundPool, MediaPlayer, or bundled WAV/MP3 assets.
 */
class SystemKeySoundPlayer(
    private val audioManager: AudioManager?
) : KeySoundPlayer {

    override fun playStandardKeyClick() {
        if (audioManager == null) return
        try {
            audioManager.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)
        } catch (_: RuntimeException) {
            // Audio service unavailable, permission denied, or dead object.
            // Never crash the IME for a cosmetic audio failure.
        }
    }
}
