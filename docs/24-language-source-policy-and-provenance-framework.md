# 24. Aeris Language Source Policy & Provenance Framework

**Author**: Antigravity  
**Status**: APPROVED & LOCKED  
**Date**: September 2, 2026  
**Governance Baseline**: Unicode 17.0 · Unicode CLDR 48.2 · BCP-47  
**Core Invariant**: *"Official standard first. Unicode second. Licensed corpus third. Gboard only for UX verification. Aeris additions clearly labeled."*

---

## 1. Domain-Specific Authority Hierarchy

Data authority is strictly categorized by domain rather than a single universal ranking. Every multilingual asset introduced into Aeris must derive its authority from the corresponding domain body:

```mermaid
graph TD
    subgraph Authority Hierarchy by Domain
        KM[Keyboard Mapping] --> KM1[1. BIS IS 16350:2016 / National Standards]
        KM1 --> KM2[2. MeitY TDIL / C-DAC GIST]
        KM2 --> KM3[3. CLDR Keyboard Repository]
        KM3 --> KM4[4. Aeris Platform Adaptation]

        UC[Unicode & Characters] --> UC1[Unicode Standard 17.0+ / UCD / UAX]

        LOC[Locale & BCP-47] --> LOC1[Unicode CLDR 48.2+ & BCP-47 Standards]

        LEX[Lexicon & Frequency] --> LEX1[AI4Bharat IndicCorp v2 - CC0 1.0]
        LEX1 --> LEX2[Curated & Verified Commercial Corpora]

        XLIT[Transliteration] --> XLIT1[Unicode CLDR Transforms]
        XLIT1 --> XLIT2[AI4Bharat IndicXlit - MIT]

        UX[Mobile UX Reference] --> UX1[Gboard / C-DAC Physical Inspection]
        UX1 -.->|Reference Only - Never Normative| KM4
    end
```

### Domain Authority Rules
1. **Keyboard Layout & Key Mappings**:
   - **Normative Source**: Bureau of Indian Standards (BIS IS 16350:2016 *Enhanced InScript Keyboard Layout for Indian Scripts*).
   - **Government Technology Specifications**: MeitY TDIL, C-DAC GIST.
   - **Machine-Readable Baseline**: Unicode CLDR Keyboard Repository.
2. **Unicode Character Repertoire, Normalization & Segmentation**:
   - **Normative Source**: The Unicode Consortium (Unicode Standard 17.0+, Unicode Character Database UCD, UAX #29 Grapheme Cluster Boundaries, UAX #15 Unicode Normalization Forms).
3. **Locale Identifiers, Scripts & Formatting**:
   - **Normative Source**: Unicode CLDR (v48.2+) and BCP-47 tags (`hi-IN`, `gu-IN`, `pa-Guru-IN`, `hi-Latn-IN`). Raw strings must never be manually guessed.
4. **Lexicon, Vocabulary & Frequency Models**:
   - **Normative Source**: Licensed research datasets (AI4Bharat IndicCorp v2 with explicit `CC0-1.0` licensing). Old IndicCorp v1 (`CC-BY-NC 4.0`) is strictly prohibited for commercial distribution.
5. **Transliteration & Phonetic Mappings**:
   - **Normative Source**: Unicode CLDR transliteration rules and AI4Bharat IndicXlit (`MIT` licensed).
6. **Physical Mobile Device Inspection (Gboard & C-DAC UVKIL)**:
   - **Role**: Behavioral, ergonomic, and sanity reference only. **Never cite physical inspection as normative provenance for keyboard mappings.**

---

## 2. Version Pining Baseline

Aeris language packs **must never use floating strings like `"latest"`**. Every shipping language pack must pin exact versions:
- `unicodeVersion`: e.g. `"17.0"`
- `cldrVersion`: e.g. `"48.2"`
- `compilerVersion`: e.g. `"aeris-pack-compiler-v1.0.0"`
- `sourceRevision`: e.g. `"rev-20260902-hi"`

Any future Unicode or CLDR upgrade requires an explicit migration plan, regeneration, and full regression test execution.

---

## 3. Data Model: Runtime vs Build-Time Provenance

To maintain peak IME performance and zero memory bloat during typing, Aeris separates **runtime metadata** from **build-time legal/provenance records**:

### A. Runtime Metadata (`LanguagePackManifest`)
Packaged directly inside compiled binary `.lex` / `.layout` assets and loaded by `PredictionEngine`:
```kotlin
data class LanguagePackManifest(
    val languageId: PredictionLanguage,
    val languageTag: String,
    val scriptTag: String,
    val packVersion: Int,
    val dataFormatVersion: Int,
    val artifactSha256: String
)
```

### B. Build-Time Provenance Record (`LanguageSourceManifest`)
Stored in `language-packs/<lang>/manifest.json` for compilation, CI verification, and legal traceability:
```kotlin
data class LanguageSourceManifest(
    val languageTag: String,
    val scriptTag: String,
    val status: LanguagePackStatus,
    val keyboardSources: List<SourceReference>,
    val unicodeVersion: String,
    val cldrVersion: String,
    val lexiconSources: List<SourceReference>,
    val transliterationSources: List<SourceReference>,
    val compilerVersion: String,
    val sourceRevision: String?,
    val generatedArtifactSha256: String?,
    val retrievedDate: String
)
```

### C. Structured Source Reference (`SourceReference`)
```kotlin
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
```

---

## 4. Mapping Provenance Classification

Every individual character, matra, conjunct, and variant in an Aeris layout carries one of three explicit provenance tags:

| Provenance Tag | Meaning | Example |
|---|---|---|
| `STANDARD` | Exactly sourced from official national/government standard | `क` on Key `K` from BIS IS 16350:2016 |
| `PLATFORM_ADAPTATION` | Same semantic mapping adapted for mobile touch geometry | `ल` relocated to unshifted Row 3 for thumb access |
| `AERIS_EXTENSION` | Custom Aeris convenience feature or visual aid | Dotted circle `◌ि` visual label; `ZWJ`/`ZWNJ` on Halant long-press |

> [!CAUTION]
> **Strict Prohibition**: Never label an Aeris extension or platform adaptation as official standard InScript. All custom additions must carry `AERIS_EXTENSION` or `PLATFORM_ADAPTATION`.

---

## 5. SPDX License Policy & Fail-Closed Evaluation

Dataset licenses are validated using normalized SPDX identifiers with a strict **fail-closed policy**:

```kotlin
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
        "CC-BY-NC-1.0", "CC-BY-NC-2.0", "CC-BY-NC-3.0", "CC-BY-NC-4.0",
        "CC-BY-NC-SA-1.0", "CC-BY-NC-SA-2.0", "CC-BY-NC-SA-3.0", "CC-BY-NC-SA-4.0",
        "GPL-2.0-only", "GPL-3.0-only", "AGPL-3.0-only"
    )
}
```

- **`ALLOWED`**: Commercial-friendly, permissive licenses proceed to compilation.
- **`REJECTED`**: Non-commercial (`NC`) or restrictive copyleft licenses are automatically rejected.
- **`UNKNOWN_REQUIRES_REVIEW`**: Any unrecognized license fails closed and blocks release until manual legal review.

---

## 6. Language Pack Lifecycle & Status

A language pack moves through strict sequential lifecycle gates:

```text
PLANNED
   ↓ (Identify BIS / MeitY / CLDR sources)
SOURCES_IDENTIFIED
   ↓ (SPDX license allowlist check passes)
LICENSE_VERIFIED
   ↓ (Mapping traceability table constructed & validated)
MAPPING_VERIFIED
   ↓ (Lexicon binary compiled with checksum calculation)
DATA_COMPILED
   ↓ (Physical device inspection & backspace verification)
PHYSICALLY_VERIFIED
   ↓ (All CI release gates pass 100%)
RELEASE_READY
```

---

## 7. Special Language Considerations

### A. Hinglish (Colloquial Hindi in Latin Script)
- **BCP-47 Tag**: `hi-Latn-IN`
- **Script**: `Latn`
- **Standard**: **No national standard exists for Hinglish layout**.
- **Provenance**: `AERIS_EXTENSION` / `PLATFORM_ADAPTATION`.
- **Data Sources**: Curated Romanized Hindi datasets, AI4Bharat IndicXlit (`MIT`), and Aeris multilingual policy.

### B. Distinct Hindi Layout Presets
Each Hindi layout preset must carry its own explicit source record:
- **Enhanced InScript**: BIS IS 16350:2016 / MeitY TDIL (`STANDARD` / `PLATFORM_ADAPTATION`).
- **KrutiDev Familiar Unicode**: KrutiDev 010 typewriter mapping with canonical Unicode output (`PLATFORM_ADAPTATION`).
- **Remington**: Mechanical Remington typewriter standard (`STANDARD`).
- **Aeris Hindi / Compact / Phonepad**: Custom Aeris mobile layouts (`AERIS_EXTENSION`).
- **Phonetic**: Transliteration source mapping (`AI4Bharat IndicXlit` / `CLDR`).

---

## 8. Complete Compilation & CI Release Gate Pipeline

```mermaid
flowchart TD
    S[1. AUTHORITATIVE SOURCES<br/>BIS IS 16350 / Unicode 17.0 / CLDR 48.2 / IndicCorp v2] --> L[2. LICENSE EVALUATION<br/>SpdxLicensePolicy.evaluate = ALLOWED]
    L --> N[3. NORMALIZATION & VALIDATION<br/>NFC Normalization / Canonical Conjunct Decomposition]
    N --> C[4. COMPILER PIPELINE<br/>Generate .lex Trie & .layout Assets with SHA-256]
    C --> T[5. AUTOMATED TEST SUITE<br/>Unicode 18-sequence test / Incremental Backspace / Editor Precedence]
    T --> P[6. PHYSICAL VERIFICATION<br/>Gboard Comparison / Touch Bounds Audit]
    P --> R[7. RELEASE_READY GATE<br/>Pack approved for production distribution]
```

### Release Gate Invariants
A language pack **CANNOT** reach `RELEASE_READY` unless:
1. All sources are recorded with valid URIs and pinned revisions.
2. All dataset licenses evaluate to `ALLOWED` under `SpdxLicensePolicy`.
3. Canonical Unicode composition tests pass with exact code-point assertions.
4. Incremental Backspace decomposition matches Android standard IME behavior.
5. `EditorSpecificLayoutPrecedenceTest.kt` passes 100% (Phone/Number/PIN keypad freeze).
