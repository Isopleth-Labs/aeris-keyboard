# Aeris Language Model Packaging Strategy & App Size Authority

## 1. Executive Summary & Purpose

This specification establishes the **permanent architectural invariants and packaging policies** for the Aeris Keyboard's multilingual models, native vocabulary assets, and runtime engines. 

The primary objective is to deliver **high multilingual accuracy without bloating the base APK footprint**, guaranteeing that a monolingual or bilingual user is never burdened with storage or memory overhead for unselected languages.

---

## 2. Training Data vs. Runtime Data Separation

### A1. Training Data is Strictly Language-Specific
- Multilingual datasets (such as AI4Bharat Aksharantar, IndicCorp v2, and Samanantar) must be partitioned and isolated by target language.
- The full ~26M multilingual pair corpus must **never** be treated or reported as Hindi data.
- Each language subset must retain an independent, traceable training manifest recording:
  - `languageTag`: Canonical BCP-47 tag (e.g. `hi-IN`, `mr-IN`, `gu-IN`).
  - `source`: Primary source identifier (e.g. `IndicCorp`, `Samanantar`, `Dakshina`).
  - `sourceVersion`: Pinned release tag or commit hash.
  - `license`: Explicit SPDX license identifier (e.g. `CC0-1.0`, `CC-BY-4.0`).
  - `pairCount`: Exact number of training pairs in the language slice.
  - `sourceSha256`: SHA-256 digest of the raw source file.
  - `normalizedArtifactSha256`: SHA-256 digest of the normalized stream.
  - `normalizationVersion`: Pinned normalization specification (e.g. `aeris-indic-norm-v1`).

### A2. Zero Training Data Shipping Invariant
The user release APK/AAB must **never** contain:
- Raw training datasets (e.g. `hin_train.json`, raw Aksharantar TSVs).
- 26M multilingual training pairs or raw mining dumps.
- The 10K reference test benchmark or evaluation sets (`AERIS_FINAL_ROMAN_HINDI_EVAL.tsv`, `AERIS_REALWORLD_ROMAN_HINDI_EVAL.tsv`).
- Teacher PyTorch checkpoints (`indicxlit.pt`, fairseq checkpoints).
- Python training pipelines, distillation scripts, or compiler tooling.

**Only compact, compiled, and quantised binary runtime artifacts may ship in release builds.**

---

## 3. Base App Size Policy & Budgets

Every production release build must measure and enforce strict size boundaries:

| Tier | Size Boundary | Policy & Remediation |
| :--- | :---: | :--- |
| **Ideal Target** | **60–100 MB** | Optimum target for global Android distribution and low-bandwidth users. |
| **Preferred Max** | **$\le$ 150 MB** | Standard release threshold. Any regression beyond 150 MB requires approval. |
| **Absolute Hard Ceiling** | **250 MB** | Hard architectural barrier. Releases $\ge 250$ MB are rejected at CI. |

> [!WARNING]
> Do **not** intentionally consume the full 250 MB budget. Space is reserved for future system headroom, accessibility features, and offline core capabilities.

### Mandatory Release Metrics Reporting
Every production build must publish measured:
1. `APK / AAB Size`: Total compressed download footprint.
2. `Installed Size`: Disk space consumed on physical Android `/data/app`.
3. `Model Size`: Total footprint of bundled ONNX/TFLite neural weights.
4. `Lexicon Size`: Compressed size of bundled radix tries (`.lex`) and bigrams (`.bin`).
5. `Native Core Size`: Uncompressed `.so` libraries (ARM64-v8a, armeabi-v7a).
6. `Peak Runtime Memory`: RSS / PSS during a 100-keystroke typing burst.

---

## 4. Base Hindi Experience (Bundled In-App)

The initial base installation of Aeris provides a fully functional, offline-first Hindi typing experience containing:
1. **Compact Neural Transliteration Student Model**: A quantised (INT8) mobile transformer student model delivering fast Roman$\rightarrow$Hindi conversion.
2. **~50K Validated Curated Mappings**: Derived high-utility Roman$\rightarrow$Hindi transliteration pairs compiled into compact binary format.
3. **Small Essential Native Core**: Essential vocabulary and frequency data for common Hindi words.
4. **Akshara Algorithmic Fallback**: Zero-I/O algorithmic fallback guaranteeing immediate prefix rendering and emergency resilience.
5. **Basic Prediction & Context Resources**: Unigram frequency list and essential bigram transitions.

All base Hindi typing features must function **100% offline immediately upon first app launch**, with zero network round-trips.

---

## 5. Multilingual Model Packaging Study: Option A vs. Option B

Before additional languages (Marathi, Gujarati, Punjabi, etc.) ship in Aeris, an empirical architectural study must compare two packaging strategies:

```
┌────────────────────────────────────────────────────────┐
│                      OPTION A                          │
│        Separate Compact Models per Language            │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────┐  │
│  │ Hindi INT8   │  │ Marathi INT8 │  │ Gujarati INT8│  │
│  │ Student ~7MB │  │ Student ~7MB │  │ Student ~7MB │  │
│  └──────────────┘  └──────────────┘  └──────────────┘  │
│  Pros: Zero cross-lingual interference, downloadable    │
│  Cons: Linear storage scaling if user downloads many    │
└────────────────────────────────────────────────────────┘
                           vs
┌────────────────────────────────────────────────────────┐
│                      OPTION B                          │
│     Shared Multilingual Backbone + Small Adapters      │
│  ┌──────────────────────────────────────────────────┐  │
│  │       Shared Indic Encoder-Decoder (~15MB)        │  │
│  └──────────────────────────────────────────────────┘  │
│     ┌────────────┐    ┌────────────┐    ┌────────────┐  │
│     │ Hi Adapter │    │ Mr Adapter │    │ Gu Adapter │  │
│     │   (~2MB)   │    │   (~2MB)   │    │   (~2MB)   │  │
│     └────────────┘    └────────────┘    └────────────┘  │
│  Pros: Sub-linear scaling for 5+ languages             │
│  Cons: Potential capacity dilution & interference       │
└────────────────────────────────────────────────────────┘
```

### Measured Comparison Dimensions
1. **Accuracy**: Top-1 and Top-3 accuracy on native language evaluation sets.
2. **Cross-Language Interference**: Degradation of Hindi accuracy when adapting to Marathi/Gujarati.
3. **Download Size**: Bytes transferred for monolingual vs. multilingual users.
4. **RAM Consumption**: Peak PSS during language switching.
5. **Cold Load Latency**: Time to instantiate inference session from flash.
6. **Inference Latency**: p50, p95, and p99 millisecond execution time per token.

**Decision Invariant**: Hindi-only users must never pay storage or RAM penalties for unselected Indic languages.

---

## 6. Optional Downloadable Language Packs & Safety Contract

### A6. Independent Language Packs
Future languages (Marathi, Gujarati, Punjabi, etc.) are distributed as optional, independently downloadable language packs unless Option B is empirically proven superior.
- Downloaded language packs must function **100% offline** post-installation.
- Removing a language pack must completely reclaim all allocated disk space without leaving orphaned caches.

### A7. Pack Metadata Schema (`DownloadableLanguagePackManifest`)
Every downloadable language intelligence pack requires an immutable metadata manifest:

```kotlin
data class DownloadableLanguagePackManifest(
    val packId: String,                    // e.g. "aeris.pack.hi.enhanced"
    val languageTag: String,               // e.g. "hi"
    val tier: LanguageIntelligenceTier,    // e.g. LEVEL_1_ENHANCED
    val packVersion: String,               // e.g. "1.0.0"
    val schemaVersion: Int,                // e.g. 1
    val minimumAerisVersion: Int,          // e.g. 10
    val constituentModules: List<String>,  // e.g. ["hi-general", "hi-formal"]
    val sourceManifest: List<PackSourceEntry>,
    val licenseManifest: List<PackLicenseEntry>,
    val artifactSha256: String,            // Exact 64-char hex SHA-256
    val compressedSizeBytes: Long,         // Pre-download transfer size
    val installedSizeBytes: Long           // Final unpacked footprint
)
```

### A8. Runtime Pack Management Architecture (`LanguagePackManager`)
The manifest definition is decoupled from physical download execution. Physical lifecycle operations are handled by the future `LanguagePackManager`:

1. **Staging**: Downloads archive into an isolated staging directory (`cacheDir/pack_staging/<packId>`).
2. **Checksum Verification**: Calculates SHA-256 of downloaded archive. Rejects and deletes file if hash does not match `artifactSha256`.
3. **Atomic Activation**: Unpacks into target directory (`filesDir/packs/<packId>`) and atomically updates the active pack registry via an atomic file rename.
4. **Crash / Rollback Safety**: If installation is interrupted or corrupt, the system falls back to the bundled core assets with zero user disruption.
5. **Removal**: Atomic directory unlinking and memory cache invalidation.
