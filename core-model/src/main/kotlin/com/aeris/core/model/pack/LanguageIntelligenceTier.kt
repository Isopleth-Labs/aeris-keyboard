package com.aeris.core.model.pack

import kotlinx.serialization.Serializable

/**
 * Aeris Tiered Downloadable Language Intelligence levels.
 *
 * Distinguishes core base footprint from optional downloadable depth.
 */
@Serializable
enum class LanguageIntelligenceTier(
    val tierLevel: Int,
    val displayName: String,
    val targetWordformScale: String,
    val isIncludedInBase: Boolean
) {
    CORE_INCLUDED(
        tierLevel = 0,
        displayName = "Core Language",
        targetWordformScale = "~50K Roman mappings + essential core vocabulary",
        isIncludedInBase = true
    ),
    LEVEL_1_ENHANCED(
        tierLevel = 1,
        displayName = "Enhanced",
        targetWordformScale = ">= 150K validated native wordforms",
        isIncludedInBase = false
    ),
    LEVEL_2_ADVANCED(
        tierLevel = 2,
        displayName = "Advanced",
        targetWordformScale = "300K - 400K+ native wordforms",
        isIncludedInBase = false
    ),
    LEVEL_3_PROFESSIONAL(
        tierLevel = 3,
        displayName = "Professional",
        targetWordformScale = "500K - 700K+ validated wordforms",
        isIncludedInBase = false
    ),
    LEVEL_4_LITERARY(
        tierLevel = 4,
        displayName = "Literary & Classical",
        targetWordformScale = "Specialist literary, poetic & classical vocabulary",
        isIncludedInBase = false
    ),
    LEVEL_5_COMPREHENSIVE(
        tierLevel = 5,
        displayName = "Comprehensive",
        targetWordformScale = "Maximum vocabulary & writing coverage (>= 1M validated wordforms)",
        isIncludedInBase = false
    )
}
