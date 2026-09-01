package com.aeris.ime.theme

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.core.content.ContextCompat
import com.aeris.core.model.render.DynamicPalette
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.render.ThemeMode

object AerisThemeTokens {

    // --- 1. SAGE (Default Aeris Light) ---
    val SAGE = KeyboardColors(
        keyboardBackground = 0xFFF5F3EE,
        keyBedSurface = 0xFFF0EEE8,
        keySurface = 0xFFFBFAF7,
        specialKeySurface = 0xFFECEAE4,
        keyPressedSurface = 0xFFE1E0D9,
        actionKeySurface = 0xFF91A17D,
        actionKeyPressed = 0xFF82916F,
        labelColor = 0xFF252622,
        secondaryLabelColor = 0xFF6C6D68,
        textAccent = 0xFFFFFFFF,
        suggestionSurface = 0xFFF5F3EE,
        suggestionPill = 0xFFECEAE4,
        suggestionText = 0xFF252622,
        dividerColor = 0xFFDEDDD7,
        keyBorderColor = 0x16000000
    )

    // --- 2. PEACH ---
    val PEACH = KeyboardColors(
        keyboardBackground = 0xFFF8F2ED,
        keyBedSurface = 0xFFF4EDE7,
        keySurface = 0xFFFCF7F3,
        specialKeySurface = 0xFFF2E4DC,
        keyPressedSurface = 0xFFEBD8CE,
        actionKeySurface = 0xFFB99B88,
        actionKeyPressed = 0xFFAA8C79,
        labelColor = 0xFF302824,
        secondaryLabelColor = 0xFF72655F,
        textAccent = 0xFFFFFFFF,
        suggestionSurface = 0xFFF8F2ED,
        suggestionPill = 0xFFF2E4DC,
        suggestionText = 0xFF302824,
        dividerColor = 0xFFEFE0D7,
        keyBorderColor = 0x16000000
    )

    // --- 3. MIST BLUE ---
    val MIST_BLUE = KeyboardColors(
        keyboardBackground = 0xFFEFF2F6,
        keyBedSurface = 0xFFEBEEF3,
        keySurface = 0xFFF7F9FA,
        specialKeySurface = 0xFFE1E7EC,
        keyPressedSurface = 0xFFD5DEE5,
        actionKeySurface = 0xFF879BAA,
        actionKeyPressed = 0xFF788D9D,
        labelColor = 0xFF252B30,
        secondaryLabelColor = 0xFF606A72,
        textAccent = 0xFFFFFFFF,
        suggestionSurface = 0xFFEFF2F6,
        suggestionPill = 0xFFE1E7EC,
        suggestionText = 0xFF252B30,
        dividerColor = 0xFFDFE6EC,
        keyBorderColor = 0x16000000
    )

    // --- 4. LAVENDER ---
    val LAVENDER = KeyboardColors(
        keyboardBackground = 0xFFF4F0F6,
        keyBedSurface = 0xFFF0ECF3,
        keySurface = 0xFFFAF7FA,
        specialKeySurface = 0xFFEAE2EB,
        keyPressedSurface = 0xFFDED3E0,
        actionKeySurface = 0xFFA08DA3,
        actionKeyPressed = 0xFF907E94,
        labelColor = 0xFF2D282E,
        secondaryLabelColor = 0xFF6E6570,
        textAccent = 0xFFFFFFFF,
        suggestionSurface = 0xFFF4F0F6,
        suggestionPill = 0xFFEAE2EB,
        suggestionText = 0xFF2D282E,
        dividerColor = 0xFFE7DEE9,
        keyBorderColor = 0x16000000
    )

    // --- 5. DARK (Pixel Charcoal Tonal) ---
    val DARK = KeyboardColors(
        keyboardBackground = 0xFF1F211F,
        keyBedSurface = 0xFF252724,
        keySurface = 0xFF3A3C39,
        specialKeySurface = 0xFF30322F,
        keyPressedSurface = 0xFF4B4E49,
        actionKeySurface = 0xFF98A984,
        actionKeyPressed = 0xFFA9B994,
        labelColor = 0xFFF1F2ED,
        secondaryLabelColor = 0xFFE5E6E1,
        textAccent = 0xFF182015,
        suggestionSurface = 0xFF1F211F,
        suggestionPill = 0xFF30322F,
        suggestionText = 0xFFF1F2ED,
        dividerColor = 0xFF2D302C,
        keyBorderColor = 0x10FFFFFF
    )

    fun resolveTheme(
        context: Context,
        themeMode: ThemeMode,
        dynamicPalette: DynamicPalette = DynamicPalette.SAGE
    ): KeyboardColors {
        return when (themeMode) {
            ThemeMode.LIGHT -> SAGE
            ThemeMode.DARK -> DARK
            ThemeMode.SYSTEM -> {
                val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                if (isNight) DARK else SAGE
            }
            ThemeMode.DYNAMIC -> getPaletteColors(context, dynamicPalette)
        }
    }

    fun getPaletteColors(context: Context, palette: DynamicPalette): KeyboardColors {
        return when (palette) {
            DynamicPalette.SAGE -> SAGE
            DynamicPalette.PEACH -> PEACH
            DynamicPalette.MIST_BLUE -> MIST_BLUE
            DynamicPalette.LAVENDER -> LAVENDER
            DynamicPalette.WALLPAPER -> resolveWallpaperPalette(context)
        }
    }

    private fun resolveWallpaperPalette(context: Context): KeyboardColors {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val seedColor = ContextCompat.getColor(context, android.R.color.system_accent1_500)
                // Restrain and sanitize wallpaper seed to calm Aeris tonal hierarchy
                val bgTint = blendColor(0xFFFFFFFF.toInt(), seedColor, 0.05f)
                val bedTint = blendColor(0xFFFFFFFF.toInt(), seedColor, 0.07f)
                val keyTint = blendColor(0xFFFFFFFF.toInt(), seedColor, 0.02f)
                val specialTint = blendColor(0xFFFFFFFF.toInt(), seedColor, 0.12f)
                val pressedTint = blendColor(0xFFFFFFFF.toInt(), seedColor, 0.20f)
                val actionTint = blendColor(0xFF7A8B70.toInt(), seedColor, 0.35f) // Clamped to calm sage baseline

                return KeyboardColors(
                    keyboardBackground = bgTint.toLong() and 0xFFFFFFFFL,
                    keyBedSurface = bedTint.toLong() and 0xFFFFFFFFL,
                    keySurface = keyTint.toLong() and 0xFFFFFFFFL,
                    specialKeySurface = specialTint.toLong() and 0xFFFFFFFFL,
                    keyPressedSurface = pressedTint.toLong() and 0xFFFFFFFFL,
                    actionKeySurface = actionTint.toLong() and 0xFFFFFFFFL,
                    actionKeyPressed = darkenColor(actionTint, 0.88f).toLong() and 0xFFFFFFFFL,
                    labelColor = 0xFF282B26,
                    secondaryLabelColor = 0xFF666B63,
                    textAccent = 0xFFFFFFFF,
                    suggestionSurface = bgTint.toLong() and 0xFFFFFFFFL,
                    suggestionPill = specialTint.toLong() and 0xFFFFFFFFL,
                    suggestionText = 0xFF282B26,
                    dividerColor = specialTint.toLong() and 0xFFFFFFFFL,
                    keyBorderColor = 0x18000000
                )
            } catch (_: Exception) {}
        }
        return SAGE
    }

    private fun blendColor(baseColor: Int, overlayColor: Int, ratio: Float): Int {
        val inverse = 1f - ratio
        val a = 255
        val r = (((baseColor ushr 16) and 0xFF) * inverse + ((overlayColor ushr 16) and 0xFF) * ratio).toInt().coerceIn(0, 255)
        val g = (((baseColor ushr 8) and 0xFF) * inverse + ((overlayColor ushr 8) and 0xFF) * ratio).toInt().coerceIn(0, 255)
        val b = ((baseColor and 0xFF) * inverse + (overlayColor and 0xFF) * ratio).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun darkenColor(color: Int, factor: Float): Int {
        val a = (color ushr 24) and 0xFF
        val r = (((color ushr 16) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val g = (((color ushr 8) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val b = ((color and 0xFF) * factor).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}
