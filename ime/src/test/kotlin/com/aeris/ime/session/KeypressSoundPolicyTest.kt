package com.aeris.ime.session

import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.session.InputVariation
import com.aeris.engine.gesture.GestureAction
import com.aeris.ime.sound.KeySoundPlayer
import com.aeris.ime.sound.KeySoundPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Deterministic JVM tests for Phase 4C-5: Optional Keypress Sound.
 *
 * Uses [FakeKeySoundPlayer] — no real [android.media.AudioManager] or speaker needed.
 * Tests validate the boolean policy gates and call/no-call counts through injection.
 */
class KeypressSoundPolicyTest {

    /**
     * Counting fake that records how many times playback was invoked.
     */
    private class FakeKeySoundPlayer : KeySoundPlayer {
        var playCount = 0
            private set

        override fun playStandardKeyClick() {
            playCount++
        }

        fun reset() { playCount = 0 }
    }

    private lateinit var fakePlayer: FakeKeySoundPlayer
    private lateinit var controller: InputSessionController

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        fakePlayer = FakeKeySoundPlayer()
        controller = InputSessionController(
            keySoundPlayer = fakePlayer
        )
        controller.startSession({ null }, null)
    }

    @After
    fun tearDown() {
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    // ── Helpers ──────────────────────────────────────────────────────

    private fun characterTap(label: String = "a"): GestureAction.TapKey {
        return GestureAction.TapKey(
            keyId = KeyId("key_$label"),
            keyType = KeyType.CHARACTER,
            commitText = label
        )
    }

    private fun backspaceTap(): GestureAction.TapKey {
        return GestureAction.TapKey(
            keyId = KeyId("key_backspace"),
            keyType = KeyType.BACKSPACE,
            commitText = null
        )
    }

    // ── 1. soundDisabledProducesZeroPlaybackCalls ────────────────────

    @Test
    fun soundDisabledProducesZeroPlaybackCalls() {
        // Default config: soundOnKeypress = false
        assertFalse(RuntimeKeyboardConfigStore.config.value.soundOnKeypress)

        controller.handleGestureAction(characterTap())
        assertEquals(0, fakePlayer.playCount)
    }

    // ── 2. soundEnabledCharacterTapProducesExactlyOnePlayback ────────

    @Test
    fun soundEnabledCharacterTapProducesExactlyOnePlayback() {
        RuntimeKeyboardConfigStore.setSoundOnKeypress(true)

        controller.handleGestureAction(characterTap())
        assertEquals(1, fakePlayer.playCount)
    }

    // ── 3. backspaceQuickTapProducesExactlyOnePlayback ───────────────

    @Test
    fun backspaceQuickTapProducesExactlyOnePlayback() {
        RuntimeKeyboardConfigStore.setSoundOnKeypress(true)

        // Quick-tap backspace: not repeated, not swipe-transferred
        controller.handleGestureAction(
            backspaceTap(),
            backspaceRepeated = false,
            backspaceTransferredToSwipe = false
        )
        assertEquals(1, fakePlayer.playCount)
    }

    // ── 4. backspaceRepeatProducesZeroAdditionalPlayback ─────────────

    @Test
    fun backspaceRepeatProducesZeroAdditionalPlayback() {
        RuntimeKeyboardConfigStore.setSoundOnKeypress(true)

        // Simulates a backspace release after repeat ticks have occurred
        controller.handleGestureAction(
            backspaceTap(),
            backspaceRepeated = true,
            backspaceTransferredToSwipe = false
        )
        assertEquals(0, fakePlayer.playCount)
    }

    // ── 5. swipeDeleteProducesZeroPlayback ───────────────────────────

    @Test
    fun swipeDeleteProducesZeroPlayback() {
        RuntimeKeyboardConfigStore.setSoundOnKeypress(true)

        controller.handleGestureAction(GestureAction.StartDeleteSwipe(keyId = KeyId("key_backspace")))
        controller.handleGestureAction(GestureAction.UpdateDeleteSwipe(deltaX = -50f, wordsToDelete = 2))
        controller.handleGestureAction(GestureAction.CommitDeleteSwipe(wordsToDelete = 2))
        assertEquals(0, fakePlayer.playCount)
    }

    // ── 6. cursorGlideProducesZeroPlayback ───────────────────────────

    @Test
    fun cursorGlideProducesZeroPlayback() {
        RuntimeKeyboardConfigStore.setSoundOnKeypress(true)

        controller.handleGestureAction(GestureAction.StartCursorGlide(keyId = KeyId("key_space")))
        controller.handleGestureAction(GestureAction.MoveCursor(steps = 3, isLeft = true, deltaX = -30f))
        controller.handleGestureAction(GestureAction.EndCursorGlide(keyId = KeyId("key_space")))
        assertEquals(0, fakePlayer.playCount)
    }

    // ── 7. variantCommitProducesExactlyOnePlayback ───────────────────

    @Test
    fun variantCommitProducesExactlyOnePlayback() {
        RuntimeKeyboardConfigStore.setSoundOnKeypress(true)

        controller.handleGestureAction(GestureAction.CommitVariant(keyId = KeyId("key_a"), variant = "ä"))
        assertEquals(1, fakePlayer.playCount)
    }

    // ── 8. shiftAndCapsActionsProduceZeroPlayback ────────────────────

    @Test
    fun shiftAndCapsActionsProduceZeroPlayback() {
        RuntimeKeyboardConfigStore.setSoundOnKeypress(true)

        // DoubleTapKey on shift (caps lock) → zero sound
        controller.handleGestureAction(
            GestureAction.DoubleTapKey(
                keyId = KeyId("key_shift"),
                keyType = KeyType.SHIFT,
                commitText = null
            )
        )
        assertEquals(0, fakePlayer.playCount)
    }

    // ── 9. doubleTapDoesNotDuplicateSound ────────────────────────────

    @Test
    fun doubleTapDoesNotDuplicateSound() {
        RuntimeKeyboardConfigStore.setSoundOnKeypress(true)

        // A DoubleTapKey on a character key should NOT produce additional sound
        // because the constituent TapKey already produced the sound for the first commit.
        controller.handleGestureAction(
            GestureAction.DoubleTapKey(
                keyId = KeyId("key_a"),
                keyType = KeyType.CHARACTER,
                commitText = "a"
            )
        )
        assertEquals(0, fakePlayer.playCount)
    }

    // ── 10. sensitiveEditorProducesZeroPlayback ──────────────────────

    @Test
    fun sensitiveEditorProducesZeroPlayback() {
        RuntimeKeyboardConfigStore.setSoundOnKeypress(true)

        // Policy check directly: isSensitive = true → no sound
        val shouldPlay = KeySoundPolicy.shouldPlaySound(
            action = characterTap(),
            soundEnabled = true,
            isSensitiveField = true
        )
        assertFalse(shouldPlay)
    }

    // ── 11. nullOrUnavailableAudioServiceDoesNotCrash ────────────────

    @Test
    fun nullOrUnavailableAudioServiceDoesNotCrash() {
        // Controller with no player (null) should never crash
        val controllerNoSound = InputSessionController(keySoundPlayer = null)
        controllerNoSound.startSession({ null }, null)

        RuntimeKeyboardConfigStore.setSoundOnKeypress(true)
        // This must not throw
        controllerNoSound.handleGestureAction(characterTap())
    }

    // ── 12. hapticAndSoundSettingsRemainIndependent ──────────────────

    @Test
    fun hapticAndSoundSettingsRemainIndependent() {
        // Start: both defaults
        val initial = RuntimeKeyboardConfigStore.config.value
        assertTrue(initial.vibrateOnKeypress)   // haptic default ON
        assertFalse(initial.soundOnKeypress)     // sound default OFF

        // Enable sound → haptic must remain ON
        RuntimeKeyboardConfigStore.setSoundOnKeypress(true)
        val afterSoundOn = RuntimeKeyboardConfigStore.config.value
        assertTrue(afterSoundOn.soundOnKeypress)
        assertTrue(afterSoundOn.vibrateOnKeypress)

        // Disable haptic → sound must remain ON
        RuntimeKeyboardConfigStore.setVibrateOnKeypress(false)
        val afterHapticOff = RuntimeKeyboardConfigStore.config.value
        assertTrue(afterHapticOff.soundOnKeypress)
        assertFalse(afterHapticOff.vibrateOnKeypress)

        // Disable sound → haptic must remain OFF (not restored)
        RuntimeKeyboardConfigStore.setSoundOnKeypress(false)
        val afterSoundOff = RuntimeKeyboardConfigStore.config.value
        assertFalse(afterSoundOff.soundOnKeypress)
        assertFalse(afterSoundOff.vibrateOnKeypress)
    }

    // ── 13. soundDefaultIsOffForLegacyConfig ─────────────────────────

    @Test
    fun soundDefaultIsOffForLegacyConfig() {
        // Simulate deserializing an old config that has no soundOnKeypress field.
        // kotlinx.serialization defaults missing fields → false.
        val legacyJson = """{"presetId":"AERIS_DEFAULT","vibrateOnKeypress":true}"""
        val loaded = RuntimeKeyboardConfigStore.deserializeConfig(legacyJson)
        assertFalse("Legacy config without soundOnKeypress must default to false", loaded.soundOnKeypress)
    }

    // ── 14. soundSettingPersistsAcrossConfigStoreRecreation ──────────

    @Test
    fun soundSettingPersistsAcrossConfigStoreRecreation() {
        // Enable sound and serialize
        RuntimeKeyboardConfigStore.setSoundOnKeypress(true)
        val json = RuntimeKeyboardConfigStore.serializeConfig()

        // Reset to defaults (simulates process recreation)
        RuntimeKeyboardConfigStore.resetToDefaults()
        assertFalse(RuntimeKeyboardConfigStore.config.value.soundOnKeypress)

        // Load from serialized → sound must be restored
        RuntimeKeyboardConfigStore.loadFromSerialized(json)
        assertTrue(RuntimeKeyboardConfigStore.config.value.soundOnKeypress)
    }
}
