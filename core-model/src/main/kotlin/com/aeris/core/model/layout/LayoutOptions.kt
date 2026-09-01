package com.aeris.core.model.layout

import kotlinx.serialization.Serializable

/**
 * LayoutOptions defines user-customizable visual key matrix options
 * that affect the layout resolution and compilation pipeline.
 */
@Serializable
data class LayoutOptions(
    val showNumberRow: Boolean = false,
    val showNumberRowForPasswords: Boolean = true,
    val showLanguageSwitchKey: Boolean = true,
    val showCommaKey: Boolean = true,
    val showPeriodKey: Boolean = true,
    val isPasswordContext: Boolean = false,
    val isEmailContext: Boolean = false,
    val isUriContext: Boolean = false
) {
    /**
     * Resolves effective number row visibility based on general preference
     * and password-field override.
     */
    val effectiveShowNumberRow: Boolean
        get() = showNumberRow || (showNumberRowForPasswords && isPasswordContext)
}
