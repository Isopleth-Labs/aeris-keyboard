package com.aeris.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalContext
import com.aeris.core.model.render.ThemeMode

object AerisTheme {
    val colors: AerisCustomColors
        @Composable
        @ReadOnlyComposable
        get() = LocalAerisCustomColors.current

    val spacing: AerisSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalAerisSpacing.current

    val shapes: AerisShapes
        @Composable
        @ReadOnlyComposable
        get() = LocalAerisShapes.current
}

@Composable
fun AerisTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val isSystemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM, ThemeMode.DYNAMIC -> isSystemDark
    }

    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> aerisDarkColorScheme()
        else -> aerisLightColorScheme()
    }

    val customColors = if (isDark) AerisDarkCustomColors else AerisLightCustomColors
    val spacing = AerisSpacing()
    val shapes = AerisShapes()

    CompositionLocalProvider(
        LocalAerisCustomColors provides customColors,
        LocalAerisSpacing provides spacing,
        LocalAerisShapes provides shapes
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AerisTypography,
            shapes = shapes.toMaterialShapes(),
            content = content
        )
    }
}
