package com.aeris.core.model.pack

import kotlinx.serialization.Serializable

/**
 * Immutable metadata specification for an Aeris downloadable language intelligence pack.
 *
 * Strict Invariant (User Rule A7 / Rule 5):
 * Defines identity, schema, hashes, size budgets, source and license metadata.
 * Does NOT execute installation by itself — physical staging, checksum verification,
 * atomic activation, and rollback are governed by the future [LanguagePackManager].
 */
@Serializable
data class DownloadableLanguagePackManifest(
    val packId: String,
    val languageTag: String,
    val tier: LanguageIntelligenceTier,
    val packVersion: String,
    val schemaVersion: Int,
    val minimumAerisVersion: Int,
    val constituentModules: List<String>,
    val sourceManifest: List<PackSourceEntry>,
    val licenseManifest: List<PackLicenseEntry>,
    val artifactSha256: String,
    val compressedSizeBytes: Long,
    val installedSizeBytes: Long
) {
    init {
        require(packId.isNotBlank()) { "packId must not be blank" }
        require(languageTag.isNotBlank()) { "languageTag must not be blank" }
        require(packVersion.isNotBlank()) { "packVersion must not be blank" }
        require(schemaVersion >= 1) { "schemaVersion must be >= 1" }
        require(minimumAerisVersion >= 1) { "minimumAerisVersion must be >= 1" }
        require(artifactSha256.length == 64) { "artifactSha256 must be a valid 64-character hex string" }
        require(compressedSizeBytes > 0) { "compressedSizeBytes must be > 0" }
        require(installedSizeBytes >= compressedSizeBytes) { "installedSizeBytes must be >= compressedSizeBytes" }
    }
}

@Serializable
data class PackSourceEntry(
    val sourceId: String,
    val sourceName: String,
    val authority: String,
    val versionOrCommit: String,
    val uri: String,
    val sourceSha256: String
)

@Serializable
data class PackLicenseEntry(
    val sourceId: String,
    val spdxLicenseId: String,
    val attributionText: String? = null,
    val licenseTextUri: String? = null
)
