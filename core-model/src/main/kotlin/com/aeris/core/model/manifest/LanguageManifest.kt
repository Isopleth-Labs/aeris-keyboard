package com.aeris.core.model.manifest

import com.aeris.core.model.prediction.PredictionLanguage
import kotlinx.serialization.Serializable

/**
 * Lifecycle and validation status of a language pack.
 */
@Serializable
enum class LanguagePackStatus {
    PLANNED,
    SOURCES_IDENTIFIED,
    LICENSE_VERIFIED,
    MAPPING_VERIFIED,
    DATA_COMPILED,
    PHYSICALLY_VERIFIED,
    RELEASE_READY
}

/**
 * Audit and freeze status for official InScript keyboard layouts.
 */
@Serializable
enum class InScriptMappingStatus {
    PLANNED,
    HINDI_INSCRIPT_SOURCE_VERIFIED,
    HINDI_INSCRIPT_MAPPING_VERIFIED,
    HINDI_INSCRIPT_PHYSICALLY_VERIFIED,
    HINDI_INSCRIPT_FROZEN
}

/**
 * Provenance category for each individual character, variant, or layout decision.
 */
@Serializable
enum class MappingProvenance {
    /** Exactly sourced from official national/government standard (e.g. BIS IS 16350:2016). */
    STANDARD,

    /** Same semantic mapping adapted for mobile touch geometry (e.g. 11-column grid). */
    PLATFORM_ADAPTATION,

    /** Long-press variant, shortcut, dotted circle display, or custom Aeris behavior. */
    AERIS_EXTENSION
}

/**
 * Authority category for data provenance.
 */
@Serializable
enum class SourceAuthority {
    NATIONAL_STANDARD,            // BIS, ANSI, DIN, ISO
    GOVERNMENT_TECHNOLOGY_BODY,   // MeitY TDIL, C-DAC GIST
    INTERNATIONAL_STANDARDS_BODY, // Unicode Consortium, ISO, W3C
    ACADEMIC_RESEARCH_BODY,       // AI4Bharat, IIT, university research lab
    INDUSTRY_REFERENCE            // Google Gboard, C-DAC UVKIL (reference only)
}

/**
 * Detailed provenance reference for an individual data source.
 */
@Serializable
data class SourceReference(
    val authority: SourceAuthority,
    val title: String,
    val uri: String,
    val version: String? = null,
    val revision: String? = null,
    val licenseSpdx: String? = null,
    val sourceSha256: String? = null,
    val retrievedDate: String
)

/**
 * Fine-grained provenance attached to an individual key mapping or variant.
 */
@Serializable
data class KeyMappingProvenance(
    val output: String,
    val provenance: MappingProvenance,
    val sourceId: String,
    val notes: String? = null
)

/**
 * Lightweight, runtime-safe metadata packaged into shipping app artifacts.
 */
@Serializable
data class LanguagePackManifest(
    val languageId: PredictionLanguage,
    val languageTag: String,
    val scriptTag: String,
    val packVersion: Int,
    val dataFormatVersion: Int,
    val artifactSha256: String
)

/**
 * Complete build-time provenance record stored in language-packs/ repository.
 */
@Serializable
data class LanguageSourceManifest(
    val languageTag: String,
    val scriptTag: String,
    val status: LanguagePackStatus = LanguagePackStatus.PLANNED,
    val inscriptStatus: InScriptMappingStatus? = null,
    val keyboardSources: List<SourceReference> = emptyList(),
    val unicodeVersion: String,
    val cldrVersion: String,
    val lexiconSources: List<SourceReference> = emptyList(),
    val transliterationSources: List<SourceReference> = emptyList(),
    val compilerVersion: String,
    val sourceRevision: String? = null,
    val generatedArtifactSha256: String? = null,
    val retrievedDate: String
)

/**
 * SPDX License Policy Validator.
 * Fail-closed policy: only explicitly allowed commercial-friendly licenses pass.
 */
object SpdxLicensePolicy {
    val ALLOWED_SPDX = setOf(
        "CC0-1.0",
        "MIT",
        "Apache-2.0",
        "BSD-2-Clause",
        "BSD-3-Clause",
        "ISC",
        "Unlicense",
        "ODC-By-1.0"
    )

    val REJECTED_FOR_DISTRIBUTION = setOf(
        "CC-BY-NC-1.0",
        "CC-BY-NC-2.0",
        "CC-BY-NC-3.0",
        "CC-BY-NC-4.0",
        "CC-BY-NC-SA-1.0",
        "CC-BY-NC-SA-2.0",
        "CC-BY-NC-SA-3.0",
        "CC-BY-NC-SA-4.0",
        "GPL-2.0-only",
        "GPL-3.0-only",
        "AGPL-3.0-only"
    )

    enum class LicenseEvaluation {
        ALLOWED,
        REJECTED,
        UNKNOWN_REQUIRES_REVIEW
    }

    fun evaluate(spdxId: String?): LicenseEvaluation {
        if (spdxId.isNullOrBlank()) return LicenseEvaluation.UNKNOWN_REQUIRES_REVIEW
        val normalized = spdxId.trim()
        return when {
            normalized in ALLOWED_SPDX -> LicenseEvaluation.ALLOWED
            normalized in REJECTED_FOR_DISTRIBUTION || normalized.contains("NC", ignoreCase = true) -> LicenseEvaluation.REJECTED
            else -> LicenseEvaluation.UNKNOWN_REQUIRES_REVIEW
        }
    }
}
