package com.aeris.core.model.layout

import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.ImeAction
import com.aeris.core.model.session.NumericConfig
import kotlinx.serialization.Serializable

/**
 * LayoutOptions defines user-customizable visual key matrix options
 * and runtime context configurations that affect layout resolution.
 */
@Serializable
data class LayoutOptions(
    val showNumberRow: Boolean = false,
    val showNumberRowForPasswords: Boolean = true,
    val showEmojiKey: Boolean = false,
    val showLanguageSwitchKey: Boolean = true,
    val showCommaKey: Boolean = true,
    val showPeriodKey: Boolean = true,
    val isPasswordContext: Boolean = false,
    val isEmailContext: Boolean = false,
    val isUriContext: Boolean = false,
    val layoutMode: EditorLayoutMode = EditorLayoutMode.TEXT,
    val numericConfig: NumericConfig = NumericConfig(),
    val imeAction: ImeAction = ImeAction.NONE,
    val activeLanguageTag: String = "en-US",
    val enabledLanguageTags: List<String> = listOf("en-US", "hi-IN"),
    val geometryProfile: GeometryProfile = GeometryProfile.G1_BALANCED_DENSE,
    val heightPreset: com.aeris.core.model.config.KeyboardHeightPreset =
        com.aeris.core.model.config.KeyboardHeightPreset.STANDARD
) {
    /**
     * Resolves effective number row visibility based on general preference
     * and password-field override.
     */
    val effectiveShowNumberRow: Boolean
        get() = showNumberRow || (showNumberRowForPasswords && isPasswordContext)
}
