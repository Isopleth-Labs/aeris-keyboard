package com.aeris.core.model.layout

import kotlinx.serialization.Serializable

@Serializable
enum class KeyShape {
    SOFT_RECT,
    ROUNDED_RECT,
    CIRCLE,
    PILL,
    BEVELED_RECT
}

@Serializable
enum class LayoutPresetId(val displayName: String, val description: String) {
    AERIS_DEFAULT("Aeris", "Warm calm surface, compact airy keys, restrained sage accent"),
    HINDI_TRANSLITERATION("Hindi Transliteration", "Type Hindi naturally using English letters"),
    HINDI_DEFAULT("Hindi (InScript)", "Official Indian National Standard InScript keyboard layout for Hindi Devanagari"),
    HINDI_INSCRIPT("Hindi (InScript)", "Official Indian National Standard InScript keyboard layout for Hindi Devanagari"),
    HINDI_ENHANCED_INSCRIPT("Enhanced InScript", "Standard Indian layout"),
    HINDI_KRUTIDEV_UNICODE("KrutiDev Familiar", "Familiar legacy key positions, Unicode output"),
    HINDI_REMINGTON("Remington", "Traditional Hindi typing layout"),
    HINDI_PHONETIC("Hindi Phonetic (ITRANS)", "Audited ITRANS transliteration mapping Latin phonetic keystrokes to Devanagari"),
    HINDI_PHONETIC_ITRANS("Hindi Phonetic (ITRANS)", "Audited ITRANS transliteration mapping Latin phonetic keystrokes to Devanagari"),
    HINDI_AERIS("Aeris", "Optimized for modern touch typing"),
    HINDI_COMPACT("Compact", "Dense one-hand friendly layout"),
    HINDI_12KEY("12-Key", "Compact multi-tap / predictive layout")
}

@Serializable
enum class GeometryProfile(val displayName: String, val description: String) {
    G0_CURRENT("Profile Base", "Baseline geometry with 10dp radius and outline border"),
    G1_BALANCED_DENSE("Profile X", "Blind candidate X for within-user physical evaluation"),
    G2_ERGO_DENSE("Profile Y", "Blind candidate Y for within-user physical evaluation")
}

@Serializable
data class KeyGeometry(
    val keyHeightDp: Float = 53.67f,
    val horizontalGapDp: Float = 6.0f,
    val verticalGapDp: Float = 9.0f,
    val outerHorizontalPaddingDp: Float = 2.0f,
    val outerVerticalPaddingDp: Float = 0.0f,
    val cornerRadiusDp: Float = 9.0f,
    val keyShape: KeyShape = KeyShape.SOFT_RECT,
    val profile: GeometryProfile = GeometryProfile.G1_BALANCED_DENSE
)
