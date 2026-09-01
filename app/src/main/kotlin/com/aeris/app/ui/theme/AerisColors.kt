package com.aeris.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// ──────────────────────────────────────────────
// Aeris Brand Palette — Raw Values
// ──────────────────────────────────────────────
val AerisSageLight = Color(0xFF748C70)
val AerisSageDark = Color(0xFF98A984)
val AerisSagePressed = Color(0xFF63795F)

val AerisWarmBgLight = Color(0xFFF7F5F0)
val AerisSurfaceLight = Color(0xFFFBFAF7)
val AerisSurfaceVariantLight = Color(0xFFEEECE6)
val AerisOutlineLight = Color(0xFFDEDDD7)
val AerisTextPrimaryLight = Color(0xFF252622)
val AerisTextSecondaryLight = Color(0xFF6C6D68)
val AerisTextDisabledLight = Color(0xFFA3A49E)

val AerisCharcoalBgDark = Color(0xFF1F211F)
val AerisSurfaceDark = Color(0xFF242624)
val AerisSurfaceVariantDark = Color(0xFF292B29)
val AerisOutlineDark = Color(0xFF3E403C)
val AerisTextPrimaryDark = Color(0xFFF2F2ED)
val AerisTextSecondaryDark = Color(0xFFB5B7B1)
val AerisTextDisabledDark = Color(0xFF6A6C67)

// ──────────────────────────────────────────────
// Semantic Design Token Model
// ──────────────────────────────────────────────
@Immutable
data class AerisCustomColors(
    // Surface hierarchy (page → section → key → action)
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,

    // Content hierarchy
    val textPrimary: Color,
    val textSecondary: Color,
    val textDisabled: Color,

    // Accent
    val sageAccent: Color,
    val sagePressed: Color,

    // Outline
    val outline: Color,
    val outlineSubtle: Color,  // For dividers between setting rows
    val outlineSelected: Color // For selected / focused borders
)

val AerisLightCustomColors = AerisCustomColors(
    background = AerisWarmBgLight,
    surface = AerisSurfaceLight,
    surfaceVariant = AerisSurfaceVariantLight,
    textPrimary = AerisTextPrimaryLight,
    textSecondary = AerisTextSecondaryLight,
    textDisabled = AerisTextDisabledLight,
    sageAccent = AerisSageLight,
    sagePressed = AerisSagePressed,
    outline = AerisOutlineLight,
    outlineSubtle = AerisOutlineLight.copy(alpha = 0.45f),
    outlineSelected = AerisSageLight.copy(alpha = 0.5f)
)

val AerisDarkCustomColors = AerisCustomColors(
    background = AerisCharcoalBgDark,
    surface = AerisSurfaceDark,
    surfaceVariant = AerisSurfaceVariantDark,
    textPrimary = AerisTextPrimaryDark,
    textSecondary = AerisTextSecondaryDark,
    textDisabled = AerisTextDisabledDark,
    sageAccent = AerisSageDark,
    sagePressed = AerisSageLight,
    outline = AerisOutlineDark,
    outlineSubtle = AerisOutlineDark.copy(alpha = 0.5f),
    outlineSelected = AerisSageDark.copy(alpha = 0.5f)
)

fun aerisLightColorScheme(): ColorScheme = lightColorScheme(
    primary = AerisSageLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEBEDE3),
    onPrimaryContainer = Color(0xFF172012),
    background = AerisWarmBgLight,
    onBackground = AerisTextPrimaryLight,
    surface = AerisSurfaceLight,
    onSurface = AerisTextPrimaryLight,
    surfaceVariant = AerisSurfaceVariantLight,
    onSurfaceVariant = AerisTextSecondaryLight,
    outline = AerisOutlineLight,
    outlineVariant = AerisOutlineLight.copy(alpha = 0.6f)
)

fun aerisDarkColorScheme(): ColorScheme = darkColorScheme(
    primary = AerisSageDark,
    onPrimary = Color(0xFF172012),
    primaryContainer = Color(0xFF333C2E),
    onPrimaryContainer = Color(0xFFE5EDE0),
    background = AerisCharcoalBgDark,
    onBackground = AerisTextPrimaryDark,
    surface = AerisSurfaceDark,
    onSurface = AerisTextPrimaryDark,
    surfaceVariant = AerisSurfaceVariantDark,
    onSurfaceVariant = AerisTextSecondaryDark,
    outline = AerisOutlineDark,
    outlineVariant = AerisOutlineDark.copy(alpha = 0.6f)
)

val LocalAerisCustomColors = staticCompositionLocalOf { AerisLightCustomColors }
