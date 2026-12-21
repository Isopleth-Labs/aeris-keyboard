# Aeris Keyboard — Data Provenance & Model Lineage Authority

**Specification Version:** 2.0 (Authoritative)  
**Standard:** Zero-Fabrication Red-Team Engineering Authority  
**Operating Policy:** Aeris Language Source Policy & Provenance Framework (AGENTS.md)  

---

## 1. Core Model & Lexicon Inventories

### 1. AERX Hindi transliteration lexicon
- **Historical inventory only.** The [Hindi vocabulary manifest](reports/hindi_200k_coverage/HINDI_CANONICAL_VOCABULARY_MANIFEST.json) counts 200,000 rows including variants. Its Samanantar commercial-clearance label is unverified. Use the binary counts below and the [publication review](docs/security/PUBLICATION_REVIEW.md) for open distribution questions.
- **Exact Quantified Headwords:**
  - **Unique Canonical Headwords:** `186,304`
  - **Deduplicated Variant Rows:** `13,696`
  - **Total Searchable Roman Keys:** `711,390`
- **PROHIBITION:** Never claim or record "200k unique canonical headwords". The authoritative binary count is strictly `186,304` unique headwords.
- **Format:** `AERX_SORTED_BINARY` packed format for zero-disk-allocation sub-millisecond prefix searches.
- **Distribution Classification:** Redistribution rights pending the [asset review](docs/security/PUBLICATION_REVIEW.md).

### 2. Hindi Neural Transliteration Engine (`hi-IN.onnx`)
- **Model Architecture:** Quantized INT8 Sequence-to-Sequence Key-Value Model (7.48M parameters, $\alpha = 0.5$).
- **Runtime:** ONNX Runtime Mobile INT8 with fallback to DirectML on workstation (`.\.venv-directml`).
- **Provenance:** Trained on AI4Bharat IndicXlit (MIT License) with CLDR transform adaptations.
- **Status:** **FROZEN**. Weight mutations or retraining are strictly prohibited under current program gates.
- **Distribution Classification:** Frozen for development. The MIT license of the teacher software alone does not determine redistribution rights for every derived artifact.

### 3. Hindi Keyboard Layout Standards & Mappings
- **Primary Authority:** BIS IS 16350:2016 Enhanced InScript Standard.
- **Secondary Authorities:** MeitY TDIL Standard Layout Guidelines, C-DAC GIST reference specifications, Unicode CLDR 48.2+ keyboard transforms.
- **Provenance Tags Applied:**
  - `STANDARD`: Exact BIS IS 16350:2016 normative mapping.
  - `PLATFORM_ADAPTATION`: Touch-screen mobile adaptation (e.g., 11-column staggered grid).
  - `AERIS_EXTENSION`: Long-press diacritics and matra shortcuts added by Aeris (never labeled as official InScript).
- **Distribution Classification:** `SAFE_FOR_PRIVATE_AND_PUBLIC_RELEASE`.

### 4. Samanantar and Aksharantar provenance

The [publication review](docs/security/PUBLICATION_REVIEW.md) distinguishes mined Aksharantar pairs from the standalone Samanantar corpus. The Marathi production lexicon contains 49 pairs from this mined subset. Keep the redistribution hold on unverified derivatives and raw data.

- **Status:** **LICENSE UNRESOLVED / PROVENANCE BLOCKED**.
- **Constraint Policy:** Any dataset, derived word-pair table, teacher-model output, or training checkpoint referencing Samanantar must remain strictly:
  `PRIVATE / DISTRIBUTION_BLOCKED`
- **Rule:** Under no circumstance may any Samanantar-derived binary or raw corpus be published or made public until formal copyright & license clearance is executed.

---

## 2. Telemetry & User Input Privacy Boundary

- **Air-Gapped Operation:** Zero network permissions (`android.permission.INTERNET` strictly absent from AndroidManifest).
- **Personal Learning:** Personal vocabulary is strictly an in-memory, session-only LRU cache with zero disk persistence.
- **Editor Context Invariant:** Prediction, autocorrect, and learning are completely disabled during `PHONE`, `NUMBER`, or `NUMERIC PASSWORD` input sessions.
- **Continuous Telemetry:** Telemetry records only anonymized timing deltas, touch bounding boxes, and anonymous pointer rollover metrics. Raw user text, keystroke character logs, and clipboard contents are **STRICTLY FORBIDDEN** from telemetry storage.
