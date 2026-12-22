package com.aeris.ime.haptics

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.content.Context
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

/**
 * AerisHaptics V2 — F2.7 Touch Intent & Haptic Closure.
 *
 * Upgraded from V1 to provide:
 * 1. Strict single-impulse-per-press discipline (no ACTION_UP double buzz).
 * 2. Device capability probing for VibrationEffect primitives.
 * 3. Support for KEYBOARD_PRESS on Android 8.1+ for crisp, premium feel.
 * 4. Repeat suppression for backspace hold (haptic fires once on initial press,
 *    then only on repeat boundaries — not every character deletion).
 *
 * Invariants:
 * - Haptic fires ONLY on ACTION_DOWN. Never on ACTION_UP or ACTION_MOVE.
 * - Exactly one tactile impulse per key contact event.
 * - Respects system haptic settings when using BALANCED/SYSTEM intensity.
 * - Zero network I/O, zero disk I/O.
 */
object AerisHaptics {

    /**
     * Cached device haptic capability probe result.
     * Avoids repeated reflection/API calls on every key press.
     */
    @Volatile
    private var cachedCapabilities: DeviceHapticCapabilities? = null

    /**
     * Probes the device's haptic capability for VibrationEffect primitives.
     * Results are cached for the process lifetime.
     */
    fun probeCapabilities(context: Context): DeviceHapticCapabilities {
        cachedCapabilities?.let { return it }

        val vibrator = getVibrator(context)
        val hasAmplitudeControl = vibrator?.hasAmplitudeControl() == true

        // Probe for Composition primitives (Android 11+ / API 30+)
        var supportsPrimitiveClick = false
        var supportsPrimitiveTick = false
        var supportsPrimitiveLowTick = false
        var effectClick = "UNKNOWN"
        var effectTick = "UNKNOWN"
        var effectHeavyClick = "UNKNOWN"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vibrator != null) {
            try {
                supportsPrimitiveClick = vibrator.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                )
                supportsPrimitiveTick = vibrator.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_TICK
                )
            } catch (_: Exception) {}

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    supportsPrimitiveLowTick = vibrator.areAllPrimitivesSupported(
                        VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                    )
                } catch (_: Exception) {}
            }

            try {
                val results = vibrator.areEffectsSupported(
                    VibrationEffect.EFFECT_CLICK,
                    VibrationEffect.EFFECT_TICK,
                    VibrationEffect.EFFECT_HEAVY_CLICK
                )
                if (results.size >= 3) {
                    effectClick = when (results[0]) {
                        Vibrator.VIBRATION_EFFECT_SUPPORT_YES -> "YES"
                        Vibrator.VIBRATION_EFFECT_SUPPORT_NO -> "NO"
                        else -> "UNKNOWN"
                    }
                    effectTick = when (results[1]) {
                        Vibrator.VIBRATION_EFFECT_SUPPORT_YES -> "YES"
                        Vibrator.VIBRATION_EFFECT_SUPPORT_NO -> "NO"
                        else -> "UNKNOWN"
                    }
                    effectHeavyClick = when (results[2]) {
                        Vibrator.VIBRATION_EFFECT_SUPPORT_YES -> "YES"
                        Vibrator.VIBRATION_EFFECT_SUPPORT_NO -> "NO"
                        else -> "UNKNOWN"
                    }
                }
            } catch (_: Exception) {}
        }

        val caps = DeviceHapticCapabilities(
            hasVibrator = vibrator?.hasVibrator() == true,
            hasAmplitudeControl = hasAmplitudeControl,
            supportsPrimitiveClick = supportsPrimitiveClick,
            supportsPrimitiveTick = supportsPrimitiveTick,
            supportsPrimitiveLowTick = supportsPrimitiveLowTick,
            effectClickSupport = effectClick,
            effectTickSupport = effectTick,
            effectHeavyClickSupport = effectHeavyClick,
            apiLevel = Build.VERSION.SDK_INT,
            deviceModel = Build.MODEL
        )
        cachedCapabilities = caps
        return caps
    }

    /**
     * Returns cached capabilities or null if not yet probed.
     */
    fun getCachedCapabilities(): DeviceHapticCapabilities? = cachedCapabilities

    /**
     * Executes crisp, low-latency haptic feedback using platform system semantics.
     * Regular typing always respects platform and view haptic settings.
     *
     * INVARIANT: This must be called ONLY on ACTION_DOWN. Never on ACTION_UP.
     */
    fun performHaptic(
        view: View?,
        type: HapticFeedbackType,
        intensity: HapticIntensity = HapticIntensity.BALANCED,
        isEnabled: Boolean = true,
        forceIgnoreViewSetting: Boolean = false
    ): Boolean {
        if (!isEnabled || view == null || intensity == HapticIntensity.OFF || !isSystemHapticEnabled(view.context)) return false
        return try {
            // Light stays quiet through rapid cursor movement and swipe deletion too.
            // Preserve platform feedback for long press and Caps Lock.
            val feedback = if (intensity == HapticIntensity.LIGHT &&
                (type == HapticFeedbackType.CURSOR_TICK || type == HapticFeedbackType.DELETE_COMMIT)
            ) HapticFeedbackType.TAP else type
            val constant = when (feedback) {
                HapticFeedbackType.TAP -> {
                    when (intensity) {
                        HapticIntensity.OFF -> return false
                        HapticIntensity.LIGHT -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
                            } else {
                                HapticFeedbackConstants.CLOCK_TICK
                            }
                        }
                        HapticIntensity.MEDIUM, HapticIntensity.BALANCED, HapticIntensity.SYSTEM -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                                HapticFeedbackConstants.KEYBOARD_PRESS
                            } else {
                                HapticFeedbackConstants.KEYBOARD_TAP
                            }
                        }
                        HapticIntensity.PRECISE -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                                HapticFeedbackConstants.KEYBOARD_PRESS
                            } else {
                                HapticFeedbackConstants.KEYBOARD_TAP
                            }
                        }
                        HapticIntensity.STRONG -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                HapticFeedbackConstants.CONFIRM
                            } else {
                                HapticFeedbackConstants.VIRTUAL_KEY
                            }
                        }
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
            val flags = if (forceIgnoreViewSetting) HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING else 0
            view.performHapticFeedback(constant, flags)
        } catch (_: Exception) { false }
    }

    // Android 15+ stores the keyboard toggle separately. A segment tick is
    // classified as TOUCH, so it must also honor this IME preference.
    private const val KEYBOARD_VIBRATION = "keyboard_vibration_enabled"

    @Volatile
    private var isSystemHapticEnabledCached: Boolean = true

    @Volatile
    private var hasRegisteredObserver: Boolean = false

    /**
     * Initializes the system haptic setting cache and registers a ContentObserver.
     * Must be called during IME service initialization off the touch hot path.
     */
    fun initialize(context: Context) {
        if (hasRegisteredObserver) return
        synchronized(this) {
            if (hasRegisteredObserver) return
            try {
                isSystemHapticEnabledCached = readSystemHapticDirect(context)
                val resolver = context.contentResolver
                val uri = android.provider.Settings.System.getUriFor(
                    android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED
                )
                val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        isSystemHapticEnabledCached = readSystemHapticDirect(context)
                    }
                }
                resolver.registerContentObserver(uri, false, observer)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    resolver.registerContentObserver(
                        android.provider.Settings.System.getUriFor(KEYBOARD_VIBRATION), false, observer
                    )
                }
                hasRegisteredObserver = true
            } catch (_: Exception) {
                isSystemHapticEnabledCached = true
            }
        }
    }

    private fun readSystemHapticDirect(context: Context): Boolean {
        return try {
            val touchEnabled = android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) != 0
            touchEnabled && (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM ||
                android.provider.Settings.System.getInt(context.contentResolver, KEYBOARD_VIBRATION, 1) != 0)
        } catch (_: Exception) {
            true
        }
    }

    fun isSystemHapticEnabled(context: Context?): Boolean {
        if (!hasRegisteredObserver && context != null) {
            initialize(context)
        }
        return isSystemHapticEnabledCached
    }

    /**
     * F2.13 Premium Calm Press Core: Haptic Lab V3 Execution.
     * Candidate A: SYSTEM KEYBOARD_PRESS / TAP
     * Candidate B: predefined EFFECT_CLICK
     * Candidate C: short one-shot vibration 8ms
     * Candidate D: short one-shot vibration 12ms
     * Candidate E: short one-shot vibration 16ms
     */
    fun performHapticV3(
        context: Context?,
        view: View?,
        candidate: com.aeris.core.model.config.HapticCandidateV3,
        isEnabled: Boolean = true
    ): Boolean {
        if (!isEnabled) return false
        if (!isSystemHapticEnabled(context)) return false

        return try {
            when (candidate) {
                com.aeris.core.model.config.HapticCandidateV3.A -> {
                    if (view != null) {
                        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            HapticFeedbackConstants.KEYBOARD_PRESS
                        } else {
                            HapticFeedbackConstants.KEYBOARD_TAP
                        }
                        view.performHapticFeedback(constant, 0)
                    } else false
                }
                com.aeris.core.model.config.HapticCandidateV3.B -> {
                    val vibrator = context?.let { getVibrator(it) } ?: return false
                    if (!vibrator.hasVibrator()) return false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                        vibrator.vibrate(effect)
                        true
                    } else {
                        view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, 0) ?: false
                    }
                }
                com.aeris.core.model.config.HapticCandidateV3.C -> {
                    val vibrator = context?.let { getVibrator(it) } ?: return false
                    if (!vibrator.hasVibrator()) return false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val effect = VibrationEffect.createOneShot(8L, VibrationEffect.DEFAULT_AMPLITUDE)
                        vibrator.vibrate(effect)
                        true
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(8L)
                        true
                    }
                }
                com.aeris.core.model.config.HapticCandidateV3.D -> {
                    val vibrator = context?.let { getVibrator(it) } ?: return false
                    if (!vibrator.hasVibrator()) return false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val effect = VibrationEffect.createOneShot(12L, VibrationEffect.DEFAULT_AMPLITUDE)
                        vibrator.vibrate(effect)
                        true
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(12L)
                        true
                    }
                }
                com.aeris.core.model.config.HapticCandidateV3.E -> {
                    val vibrator = context?.let { getVibrator(it) } ?: return false
                    if (!vibrator.hasVibrator()) return false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val effect = VibrationEffect.createOneShot(16L, VibrationEffect.DEFAULT_AMPLITUDE)
                        vibrator.vibrate(effect)
                        true
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(16L)
                        true
                    }
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Executes a Haptic Lab candidate effect for A/B comparison testing.
     * Uses the Vibrator API directly to exercise specific primitives.
     *
     * @param context Application context for Vibrator access.
     * @param candidate The haptic lab candidate to fire.
     * @return true if the effect was successfully dispatched.
     */
    fun performLabCandidate(context: Context, candidate: HapticLabCandidate): Boolean {
        val vibrator = getVibrator(context) ?: return false
        if (!vibrator.hasVibrator()) return false

        return try {
            when (candidate) {
                HapticLabCandidate.SYSTEM_KEYBOARD_PRESS -> {
                    // Uses View.performHapticFeedback fallback — can't fire without a View here.
                    // This candidate is tested via performHaptic() on a real View.
                    false
                }
                HapticLabCandidate.PRIMITIVE_CLICK_LOW -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val effect = VibrationEffect.startComposition()
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.4f)
                            .compose()
                        vibrator.vibrate(effect)
                        true
                    } else false
                }
                HapticLabCandidate.PRIMITIVE_CLICK_MEDIUM -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val effect = VibrationEffect.startComposition()
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.7f)
                            .compose()
                        vibrator.vibrate(effect)
                        true
                    } else false
                }
                HapticLabCandidate.PRIMITIVE_TICK -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val effect = VibrationEffect.startComposition()
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.5f)
                            .compose()
                        vibrator.vibrate(effect)
                        true
                    } else false
                }
                HapticLabCandidate.PRIMITIVE_LOW_TICK -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val effect = VibrationEffect.startComposition()
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.5f)
                            .compose()
                        vibrator.vibrate(effect)
                        true
                    } else false
                }
                HapticLabCandidate.PREDEFINED_CLICK -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                        vibrator.vibrate(effect)
                        true
                    } else false
                }
                HapticLabCandidate.PREDEFINED_TICK -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                        vibrator.vibrate(effect)
                        true
                    } else false
                }
                HapticLabCandidate.PREDEFINED_HEAVY_CLICK -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
                        vibrator.vibrate(effect)
                        true
                    } else false
                }
                HapticLabCandidate.CURRENT_AERIS -> {
                    // Current production behavior — tested via performHaptic()
                    false
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun getVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }
}

/**
 * Device haptic capability probe result.
 * Immutable snapshot of what the current hardware supports.
 */
data class DeviceHapticCapabilities(
    val hasVibrator: Boolean,
    val hasAmplitudeControl: Boolean,
    val supportsPrimitiveClick: Boolean,
    val supportsPrimitiveTick: Boolean,
    val supportsPrimitiveLowTick: Boolean,
    val effectClickSupport: String = "UNKNOWN",
    val effectTickSupport: String = "UNKNOWN",
    val effectHeavyClickSupport: String = "UNKNOWN",
    val apiLevel: Int,
    val deviceModel: String
) {
    /**
     * True if the device supports any Composition primitives for fine-grained haptics.
     */
    val supportsComposition: Boolean get() = supportsPrimitiveClick || supportsPrimitiveTick
}

/**
 * Haptic Lab candidate effects for internal A/B comparison.
 */
enum class HapticLabCandidate(val displayName: String, val description: String) {
    SYSTEM_KEYBOARD_PRESS(
        "System KEYBOARD_PRESS",
        "Android HapticFeedbackConstants.KEYBOARD_PRESS (API 27+)"
    ),
    PREDEFINED_CLICK(
        "Predefined EFFECT_CLICK",
        "VibrationEffect.createPredefined(EFFECT_CLICK) (API 29+)"
    ),
    PREDEFINED_TICK(
        "Predefined EFFECT_TICK",
        "VibrationEffect.createPredefined(EFFECT_TICK) (API 29+)"
    ),
    PREDEFINED_HEAVY_CLICK(
        "Predefined EFFECT_HEAVY_CLICK",
        "VibrationEffect.createPredefined(EFFECT_HEAVY_CLICK) (API 29+)"
    ),
    PRIMITIVE_CLICK_LOW(
        "Primitive Click (Low)",
        "VibrationEffect.Composition PRIMITIVE_CLICK at 0.4 scale (API 30+)"
    ),
    PRIMITIVE_CLICK_MEDIUM(
        "Primitive Click (Medium)",
        "VibrationEffect.Composition PRIMITIVE_CLICK at 0.7 scale (API 30+)"
    ),
    PRIMITIVE_TICK(
        "Primitive Tick",
        "VibrationEffect.Composition PRIMITIVE_TICK at 0.5 scale (API 30+)"
    ),
    PRIMITIVE_LOW_TICK(
        "Primitive Low Tick",
        "VibrationEffect.Composition PRIMITIVE_LOW_TICK at 0.5 scale (API 31+)"
    ),
    CURRENT_AERIS(
        "Current Aeris",
        "Current production AerisHaptics.performHaptic(TAP, BALANCED)"
    );

    companion object {
        /**
         * Returns only the candidates supported by the current device.
         */
        fun supportedCandidates(caps: DeviceHapticCapabilities): List<HapticLabCandidate> {
            val supported = mutableListOf<HapticLabCandidate>()
            supported.add(CURRENT_AERIS)
            if (caps.apiLevel >= Build.VERSION_CODES.O_MR1) {
                supported.add(SYSTEM_KEYBOARD_PRESS)
            }
            if (caps.effectClickSupport == "YES") {
                supported.add(PREDEFINED_CLICK)
            }
            if (caps.effectTickSupport == "YES") {
                supported.add(PREDEFINED_TICK)
            }
            if (caps.effectHeavyClickSupport == "YES") {
                supported.add(PREDEFINED_HEAVY_CLICK)
            }
            if (caps.supportsPrimitiveClick) {
                supported.add(PRIMITIVE_CLICK_LOW)
                supported.add(PRIMITIVE_CLICK_MEDIUM)
            }
            if (caps.supportsPrimitiveTick) {
                supported.add(PRIMITIVE_TICK)
            }
            if (caps.supportsPrimitiveLowTick) {
                supported.add(PRIMITIVE_LOW_TICK)
            }
            return supported
        }
    }
}
