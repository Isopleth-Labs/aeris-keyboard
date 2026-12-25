package com.aeris.ime.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Reusable icon tokens for the Aeris Keyboard IME surface and toolbar.
 * Ensures consistent optical size, stroke weights, and rounded geometry.
 */
object AerisIconTokens {
    // Optical sizes for keyboard icons
    val small: Dp = 18.dp       // Suggestions strip / secondary toolbar actions
    val medium: Dp = 20.dp      // Shift, Backspace, Globe
    val action: Dp = 20.dp      // Enter / Return / Action key (harmonized with modifier tier)

    // Standard optical stroke weights in dp (scales with density * scaleFactor)
    const val STROKE_LIGHT_DP = 1.40f
    const val STROKE_STANDARD_DP = 1.667f
    const val STROKE_ACTION_DP = 1.667f    // Matched exactly with STROKE_STANDARD_DP for unified optical weight
    const val STROKE_HEAVY_DP = 1.90f
}
