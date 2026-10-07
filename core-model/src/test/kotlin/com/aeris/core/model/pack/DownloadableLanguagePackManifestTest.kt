package com.aeris.core.model.pack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadableLanguagePackManifestTest {

    @Test
    fun testValidDownloadableManifest() {
        val manifest = DownloadableLanguagePackManifest(
            packId = "aeris.pack.hi.enhanced",
            languageTag = "hi",
            tier = LanguageIntelligenceTier.LEVEL_1_ENHANCED,
            packVersion = "1.0.0",
            schemaVersion = 1,
            minimumAerisVersion = 1,
            constituentModules = listOf("hi-general", "hi-formal"),
            sourceManifest = listOf(
                PackSourceEntry(
                    sourceId = "indiccorp_v2",
                    sourceName = "AI4Bharat IndicCorp v2",
                    authority = "AI4Bharat",
                    versionOrCommit = "v2-2023",
                    uri = "https://ai4bharat.org",
                    sourceSha256 = "888a7b5c8a9f7815d227c0ccf9eb52e45b892298f1b7f1fc81f9d654467561d6"
                )
            ),
            licenseManifest = listOf(
                PackLicenseEntry(
                    sourceId = "indiccorp_v2",
                    spdxLicenseId = "CC0-1.0",
                    attributionText = "AI4Bharat Research Consortium"
                )
            ),
            artifactSha256 = "c2253134199666aacf16b7496d3b9add0e871c131f773529d756c9fddb093012",
            compressedSizeBytes = 4_500_000L,
            installedSizeBytes = 12_800_000L
        )

        assertEquals("aeris.pack.hi.enhanced", manifest.packId)
        assertEquals(LanguageIntelligenceTier.LEVEL_1_ENHANCED, manifest.tier)
        assertFalse(manifest.tier.isIncludedInBase)
        assertTrue(LanguageIntelligenceTier.CORE_INCLUDED.isIncludedInBase)
        assertEquals(2, manifest.constituentModules.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testInvalidCompressedSizeRejection() {
        DownloadableLanguagePackManifest(
            packId = "aeris.pack.hi.invalid",
            languageTag = "hi",
            tier = LanguageIntelligenceTier.LEVEL_1_ENHANCED,
            packVersion = "1.0.0",
            schemaVersion = 1,
            minimumAerisVersion = 1,
            constituentModules = listOf("hi-general"),
            sourceManifest = emptyList(),
            licenseManifest = emptyList(),
            artifactSha256 = "c2253134199666aacf16b7496d3b9add0e871c131f773529d756c9fddb093012",
            compressedSizeBytes = 0L, // Invalid!
            installedSizeBytes = 1000L
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun testInvalidChecksumLengthRejection() {
        DownloadableLanguagePackManifest(
            packId = "aeris.pack.hi.invalid",
            languageTag = "hi",
            tier = LanguageIntelligenceTier.LEVEL_1_ENHANCED,
            packVersion = "1.0.0",
            schemaVersion = 1,
            minimumAerisVersion = 1,
            constituentModules = listOf("hi-general"),
            sourceManifest = emptyList(),
            licenseManifest = emptyList(),
            artifactSha256 = "invalid_short_hash", // Invalid!
            compressedSizeBytes = 1000L,
            installedSizeBytes = 2000L
        )
    }
}
