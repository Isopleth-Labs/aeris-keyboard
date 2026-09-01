package com.aeris.ime.haptics

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import com.aeris.core.model.config.HapticIntensity

enum class HapticFeedbackType {
    TAP,
    CURSOR_TICK,
    LONG_PRESS,
    CAPS_LOCK,
    DELETE_COMMIT
}

object AerisHaptics {

    fun performHaptic(
        view: View?,
        type: HapticFeedbackType,
        intensity: HapticIntensity = HapticIntensity.BALANCED,
        isEnabled: Boolean = true
    ) {
        if (!isEnabled || view == null) return
        try {
            val constant = when (type) {
                HapticFeedbackType.TAP -> {
                    when (intensity) {
                        HapticIntensity.LIGHT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) HapticFeedbackConstants.TEXT_HANDLE_MOVE else HapticFeedbackConstants.CLOCK_TICK
                        HapticIntensity.BALANCED, HapticIntensity.SYSTEM -> HapticFeedbackConstants.KEYBOARD_TAP
                        HapticIntensity.PRECISE -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) HapticFeedbackConstants.KEYBOARD_PRESS else HapticFeedbackConstants.KEYBOARD_TAP
                        HapticIntensity.STRONG -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
                    }
                }
                HapticFeedbackType.CURSOR_TICK -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        HapticFeedbackConstants.TEXT_HANDLE_MOVE
                    } else {
                        HapticFeedbackConstants.CLOCK_TICK
                    }
                }
                HapticFeedbackType.LONG_PRESS -> {
                    HapticFeedbackConstants.LONG_PRESS
                }
                HapticFeedbackType.CAPS_LOCK -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        HapticFeedbackConstants.CONFIRM
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        HapticFeedbackConstants.KEYBOARD_PRESS
                    } else {
                        HapticFeedbackConstants.KEYBOARD_TAP
                    }
                }
                HapticFeedbackType.DELETE_COMMIT -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        HapticFeedbackConstants.KEYBOARD_PRESS
                    } else {
                        HapticFeedbackConstants.KEYBOARD_TAP
                    }
                }
            }
            view.performHapticFeedback(constant)
        } catch (_: Exception) {}
    }
}
