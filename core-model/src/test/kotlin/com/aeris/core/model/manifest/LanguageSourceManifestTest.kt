package com.aeris.core.model.manifest

import com.aeris.core.model.prediction.PredictionLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageSourceManifestTest {

    @Test
    fun testSpdxLicensePolicyEvaluation() {
        // 1. Allowed commercial-friendly licenses
        assertEquals(SpdxLicensePolicy.LicenseEvaluation.ALLOWED, SpdxLicensePolicy.evaluate("CC0-1.0"))
        assertEquals(SpdxLicensePolicy.LicenseEvaluation.ALLOWED, SpdxLicensePolicy.evaluate("MIT"))
        assertEquals(SpdxLicensePolicy.LicenseEvaluation.ALLOWED, SpdxLicensePolicy.evaluate("Apache-2.0"))
        assertEquals(SpdxLicensePolicy.LicenseEvaluation.ALLOWED, SpdxLicensePolicy.evaluate("BSD-3-Clause"))

        // 2. Rejected non-commercial / copyleft licenses
        assertEquals(SpdxLicensePolicy.LicenseEvaluation.REJECTED, SpdxLicensePolicy.evaluate("CC-BY-NC-4.0"))
        assertEquals(SpdxLicensePolicy.LicenseEvaluation.REJECTED, SpdxLicensePolicy.evaluate("CC-BY-NC-SA-4.0"))
        assertEquals(SpdxLicensePolicy.LicenseEvaluation.REJECTED, SpdxLicensePolicy.evaluate("GPL-3.0-only"))

        // 3. Unknown / unreviewed licenses fail-closed
        assertEquals(SpdxLicensePolicy.LicenseEvaluation.UNKNOWN_REQUIRES_REVIEW, SpdxLicensePolicy.evaluate(null))
        assertEquals(SpdxLicensePolicy.LicenseEvaluation.UNKNOWN_REQUIRES_REVIEW, SpdxLicensePolicy.evaluate(""))
        assertEquals(SpdxLicensePolicy.LicenseEvaluation.UNKNOWN_REQUIRES_REVIEW, SpdxLicensePolicy.evaluate("Custom-Random-License"))
    }

    @Test
    fun testLanguageSourceManifestCreationAndPinnedVersions() {
        val hindiManifest = LanguageSourceManifest(
            languageTag = "hi-IN",
            scriptTag = "Deva",
            status = LanguagePackStatus.MAPPING_VERIFIED,
            keyboardSources = listOf(
                SourceReference(
                    authority = SourceAuthority.NATIONAL_STANDARD,
                    title = "BIS IS 16350:2016 Enhanced InScript Keyboard Layout for Indian Scripts",
                    uri = "https://www.bis.gov.in/other/Keyboards_14062016.pdf",
                    version = "IS 16350:2016",
                    licenseSpdx = null,
                    retrievedDate = "2026-09-02"
                ),
                SourceReference(
                    authority = SourceAuthority.GOVERNMENT_TECHNOLOGY_BODY,
                    title = "MeitY TDIL Enhanced InScript Layout Specification",
                    uri = "http://tdil-dc.in",
                    version = "2016",
                    licenseSpdx = null,
                    retrievedDate = "2026-09-02"
                )
            ),
            unicodeVersion = "17.0",
            cldrVersion = "48.2",
            lexiconSources = listOf(
                SourceReference(
                    authority = SourceAuthority.ACADEMIC_RESEARCH_BODY,
                    title = "AI4Bharat IndicCorp v2 (Hindi)",
                    uri = "https://huggingface.co/datasets/ai4bharat/IndicCorpV2",
                    version = "2.0",
                    licenseSpdx = "CC0-1.0",
                    retrievedDate = "2026-09-02"
                )
            ),
            transliterationSources = listOf(
                SourceReference(
                    authority = SourceAuthority.ACADEMIC_RESEARCH_BODY,
                    title = "AI4Bharat IndicXlit (Hindi)",
                    uri = "https://github.com/AI4Bharat/IndicXlit",
                    version = "1.0",
                    licenseSpdx = "MIT",
                    retrievedDate = "2026-09-02"
                )
            ),
            compilerVersion = "aeris-pack-compiler-v1.0.0",
            sourceRevision = "rev-20260902-hi",
            generatedArtifactSha256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            retrievedDate = "2026-09-02"
        )

        assertEquals("hi-IN", hindiManifest.languageTag)
        assertEquals("Deva", hindiManifest.scriptTag)
        assertEquals("17.0", hindiManifest.unicodeVersion)
        assertEquals("48.2", hindiManifest.cldrVersion)
        assertEquals(2, hindiManifest.keyboardSources.size)

        // License compliance check on all lexicon and transliteration sources
        for (src in hindiManifest.lexiconSources) {
            assertEquals(SpdxLicensePolicy.LicenseEvaluation.ALLOWED, SpdxLicensePolicy.evaluate(src.licenseSpdx))
        }
        for (src in hindiManifest.transliterationSources) {
            assertEquals(SpdxLicensePolicy.LicenseEvaluation.ALLOWED, SpdxLicensePolicy.evaluate(src.licenseSpdx))
        }
    }

    @Test
    fun testKeyMappingProvenanceClassification() {
        val mappings = listOf(
            KeyMappingProvenance(output = "क", provenance = MappingProvenance.STANDARD, sourceId = "bis-is16350-2016"),
            KeyMappingProvenance(output = "ल", provenance = MappingProvenance.PLATFORM_ADAPTATION, sourceId = "aeris-mobile-hi-v1", notes = "Relocated to unshifted row 3 for mobile thumb ergonomics"),
            KeyMappingProvenance(output = "◌ि", provenance = MappingProvenance.AERIS_EXTENSION, sourceId = "aeris-dotted-circle-v1", notes = "Dotted circle visual display aid; committed as pure \\u093F")
        )

        assertEquals(MappingProvenance.STANDARD, mappings[0].provenance)
        assertEquals(MappingProvenance.PLATFORM_ADAPTATION, mappings[1].provenance)
        assertEquals(MappingProvenance.AERIS_EXTENSION, mappings[2].provenance)
    }

    @Test
    fun testRuntimeLanguagePackManifestIsCompact() {
        val runtimeManifest = LanguagePackManifest(
            languageId = PredictionLanguage.HINDI,
            languageTag = "hi-IN",
            scriptTag = "Deva",
            packVersion = 1,
            dataFormatVersion = 1,
            artifactSha256 = "abc123456789"
        )

        assertEquals(PredictionLanguage.HINDI, runtimeManifest.languageId)
        assertEquals("hi-IN", runtimeManifest.languageTag)
        assertEquals(1, runtimeManifest.packVersion)
    }
}
