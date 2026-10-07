# MT-1Q3 Hindi Neural Adaptation Pipeline & Distillation Specification

## 1. Context & Executive Mandate

Empirical evaluation of heuristic and phonological candidate generation demonstrated that **rule-based candidate expansion alone cannot satisfy production-quality standards for informal Roman Hindi typing**:

- **Current Real-World Informal Benchmark**:
  - Overall Top-1: `34.95%` (Gate target: $\ge 90.00%$)
  - Overall Top-3: `48.22%` (Gate target: $\ge 97.00%$)
  - Conversational Core: `42.47%` (Gate target: $\ge 95.00%$)
- **Current Operational Governance**:
  - Production IME Activation: **BLOCKED**
  - MT-2 Marathi Transliteration: **BLOCKED**

Rule-stacking is officially terminated. Quality gains must originate from **systematic training data curation, high-fidelity neural adaptation, and compact student distillation**.

---

## 2. Pinned Architecture Freeze (Invariants)

The following existing pipeline components are **strictly frozen** and may not be modified except for confirmed implementation defects:
1. `Akshara Prefix Engine & Fallback`: Frozen deterministic zero-disk baseline.
2. `RomanPhonologicalAnalyzer`: Frozen evidence derivation without string mutation.
3. `RomanPhonologicalCandidateGenerator`: Frozen multi-hypothesis candidate generation.
4. `DeterministicCandidateRanker`: Frozen score accumulation and tie-breaker ordering.
5. `TransliterationSessionPolicy`: Frozen generation/revision tracking and stale-result protection.

---

## 3. Audited Hindi Training Data & Provenance Model

### C2. Exact Hindi-Only Training Volume
The exact training dataset extracted from the pinned Aksharantar source archive (`hin_train.json`, raw SHA-256 `888a7b5c8a9f7815d227c0ccf9eb52e45b892298f1b7f1fc81f9d654467561d6`) contains:

- **Total Pairs**: `1,299,155`
- **Unique Roman Forms**: `1,064,180`
- **Unique Hindi Outputs**: `1,153,742`
- **Distinct (Roman, Hindi) Pairs**: `1,299,144`
- **Duplicate Pairs**: `11`

### C3. Source Subsets & Data Licensing Breakdown
Licensing for training data is **strictly separated from code licenses (MIT/Apache)**:

| Source Dataset | Pair Count | Proportion | Data License | Source Type & Attribution |
| :--- | :---: | :---: | :---: | :--- |
| **IndicCorp** | 956,190 | 73.60% | **CC0-1.0** | Web-mined monolingual corpus (AI4Bharat) |
| **Samanantar** | 152,778 | 11.76% | **CC0-1.0** | Parallel mined pairs (AI4Bharat) |
| **Existing Sources** | 131,773 | 10.14% | **CC0-1.0** | Open research datasets (Xlit-Crowd, IIT-B) |
| **Dakshina** | 24,727 | 1.90% | **CC-BY-4.0** | Gold human transliteration (Google LLC) |
| **Wikidata** | 24,528 | 1.89% | **CC0-1.0** | Structured entities & geographical names |
| **AK-Freq** | 9,159 | 0.70% | **CC-BY-4.0** | Curated high-frequency terms (AI4Bharat) |
| **Total Audit** | **1,299,155** | **100.0%** | **100% Verified** | **Zero unverified / non-compliant rows** |

---

## 4. Benchmark Definitions & Reference Disambiguation

### C1. Disambiguation of Hindi Test Sets
To prevent conflation between native research benchmarks and Aeris composite benchmarks:

1. **`AERIS_HINDI_REFERENCE_BENCHMARK_10112`** (Composite Reference Benchmark, 10,112 rows):
   - Constituent Sub-split A: `Dakshina Hindi Test` (4,451 pairs)
   - Constituent Sub-split B: `AK-Freq Test` (3,647 pairs)
   - Constituent Sub-split C: `AK-NEF Test` (826 pairs)
   - Constituent Sub-split D: `AK-NEI Test` (1,188 pairs)
   - File SHA-256: `12eb3497f09391a31cd5b3457ec12089ae2a6e1b60c92d450b74fa810b03d269`

2. **`AKSHARANTAR_OFFICIAL_HINDI_TEST`** (Official Isolated Aksharantar Test, 5,661 rows):
   - Comprises solely the AI4Bharat-origin splits: `AK-Freq` (3,647) + `AK-NEF` (826) + `AK-NEI` (1,188).
   - Excludes the external Google Dakshina benchmark.

3. **`AERIS_FINAL_ROMAN_HINDI_EVAL`** (Frozen Evaluation Benchmark, 1,021 rows):
   - File SHA-256: `8589a61c18b37bace9ac20d4174004c5e61cbe065001ca76c9e7cc184f920237`

4. **`AERIS_REALWORLD_ROMAN_HINDI_EVAL`** (Real-World Informal Evaluation Benchmark, 309 rows):
   - File SHA-256: `ff7a3f94341d637d60d4f45cfcb6d6f852dfc544fbf8f0471a97fe5150443fa1`

---

## 5. Strict Zero-Leakage Governance (C6 & C7)

### Data Split Authority
- `TRAIN`: Gradient updates and model parameter learning only.
- `DEV`: Hyperparameter selection, checkpoint validation, decoding beam/temperature tuning.
- `REFERENCE_TEST`: Offline comparison against published academic state-of-the-art.
- `AERIS_FINAL_TEST`: Frozen lexical generalization benchmark.
- `AERIS_REALWORLD_TEST`: Frozen informal typing acceptance gatekeeper.

### Automated Leakage Purification
Raw `hin_train.json` was cross-audited against the frozen evaluation sets, identifying 255 overlaps with `FINAL_EVAL` and 55 overlaps with `REALWORLD_EVAL`.

**Purification Rule**: All 310 overlapping pairs are **permanently purged** from candidate training partitions (`AERIS_HINDI_GENERAL_TRAIN` and `AERIS_HINDI_COLLOQUIAL_TRAIN`), ensuring **100% mathematical zero-leakage**.

---

## 6. Training Corpora Architecture

### C4. General Hindi Training Corpus (`AERIS_HINDI_GENERAL_TRAIN`)
- Derived from the purified 1.298M Aksharantar pairs.
- Preserves long-tail, formal, literary, and multi-domain vocabulary.

### C5. Colloquial Hindi Training Corpus (`AERIS_HINDI_COLLOQUIAL_TRAIN`)
- Synthesised and curated colloquial Roman typing patterns covering:
  - SMS vowel shortening (`karege` $\rightarrow$ करेंगे, `samjhe` $\rightarrow$ समझे)
  - Double vowel variations (`aa/a`, `ee/i`, `oo/u`)
  - Nasalization ambiguity (`n` before stop/sibilant, word-final nasalization)
  - Aspiration digraphs (`kh, gh, ch, jh, th, dh, ph, bh`)
  - Retroflex vs. dental consonant variations (`t/d` $\rightarrow$ ट/ड vs. त/द)
  - `v/w` orthographic variation (`vishwa` vs `wapas`)
  - Common English borrowings and loanwords (`school, doctor, mobile, battery`)
  - Contemporary Indian social media and slang expressions
- Strictly isolated from the 309 frozen evaluation items.

---

## 7. Aeris Mobile Student Architecture Candidates (C4 & C9)

Rather than prematurely locking an unverified configuration, Aeris defines **two candidate student architectures** for empirical evaluation against the teacher:

```
┌──────────────────────────────────────┬──────────────────────────────────────┐
│       CANDIDATE STUDENT S (Small)    │      CANDIDATE STUDENT M (Medium)    │
├──────────────────────────────────────┼──────────────────────────────────────┤
│ Embedding Dimension (d_model): 128   │ Embedding Dimension (d_model): 256   │
│ Attention Heads (n_head): 4          │ Attention Heads (n_head): 4          │
│ Feedforward Dimension (d_ff): 512    │ Feedforward Dimension (d_ff): 1024   │
│ Encoder Layers: 3                    │ Encoder Layers: 4                    │
│ Decoder Layers: 3                    │ Decoder Layers: 4                    │
│ Total Parameters: ~2.1 Million       │ Total Parameters: ~7.2 Million       │
│ ESTIMATED_FP32_WEIGHTS: ~8.4 MB      │ ESTIMATED_FP32_WEIGHTS: ~28.8 MB     │
│ ESTIMATED_INT8_WEIGHTS: ~2.2 MB      │ ESTIMATED_INT8_WEIGHTS: ~7.4 MB      │
│ Target Device: Budget / Low-RAM      │ Target Device: Mainstream Mid-to-High│
└──────────────────────────────────────┴──────────────────────────────────────┘
*Note: S/M sizes represent theoretical weights-only estimates. Actual runtime package sizes will be reported upon post-training ONNX export.*
```

### Selection Criteria
The winning architecture will be frozen based on:
1. `Top-1 & Top-3 Accuracy` on Real-World Hindi informal set.
2. `General Reference Retention` on the 10,112 reference set.
3. `Inference Latency` on physical ARM64 CPU ($< 35$ ms budget).
4. `Quantized Artifact Size` ($\le 10$ MB budget).

---

## 8. ~50K Aeris Curated Roman Pack Derivation (C11, C12, C13)

### C11. Derivation Pipeline
The ~50K Roman pack is not hand-crafted; it is systematically extracted through a multi-stage validation filter:

```
Audited 1.299M Pairs
  │
  ▼
[1. NFC Normalization & Case Normalization]
  │
  ▼
[2. Multi-Source Frequency Ranking]
  │
  ▼
[3. Native Lexical Validation against Pinned Wordlists]
  │
  ▼
[4. Teacher / Student Cross-Agreement Filter]
  │
  ▼
[5. Quality Tiering & Ambiguity Classification]
  ├── VERIFIED_CORE (Confidence 100)
  ├── VERIFIED_GENERAL (Confidence 85)
  ├── GENERATED_VALIDATED (Confidence 70)
  ├── CONTEXT_SENSITIVE (Confidence 50)
  └── ALTERNATIVE_ONLY (Confidence 30)
  │
  ▼
Compiled Binary Pack (`hi_translit.aerx`)
```

### C12. Preservation of Canonical 547 V1 Pack
The 547 canonical entries in `AERIS_CURATED_V1` represent human-audited gold standards:
- **Rule**: V1 entries cannot silently disappear or be overridden without an explicit audit log.
- If future empirical evidence demonstrates that a V1 mapping or priority class is suboptimal, the modification must be documented with explicit change provenance.

### C13. Transliteration Pack vs. Native Lexicon Packs
- **50K Roman$\rightarrow$Hindi Pack**: Input engine asset used during Roman keystroke composition to propose Devanagari candidates.
- **150K–1M Native Wordform Packs**: Prediction engine assets used for lexical verification, completion, next-word suggestion, and morphological expansion.

---

## 9. Quality Acceptance Gates & Blocker Matrix

| Gate Parameter | Threshold | Current Status | Governance Action |
| :--- | :---: | :---: | :--- |
| **Real-World Hindi Top-1** | $\ge 90.00\%$ | **34.95% (FAIL)** | Model adaptation required |
| **Real-World Hindi Top-3** | $\ge 97.00\%$ | **48.22% (FAIL)** | Model adaptation required |
| **Conversational Core Top-1** | $\ge 95.00\%$ | **42.47% (FAIL)** | Colloquial training required |
| **Spelling Variants Top-1** | $\ge 90.00\%$ | **46.67% (FAIL)** | Variant training required |
| **Invalid Unicode Sequences** | `= 0` | **0 (PASS)** | Maintained |
| **Latin Character Leakage** | `= 0` | **0 (PASS)** | Maintained |
| **Production Activation** | All gates PASS | **BLOCKED** | Gated on MT-1Q3 student |
| **MT-2 Marathi Expansion** | Hindi PASS | **BLOCKED** | Gated on Hindi completion |
