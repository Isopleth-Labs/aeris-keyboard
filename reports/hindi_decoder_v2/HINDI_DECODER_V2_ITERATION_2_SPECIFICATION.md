# HINDI DECODER V2 — QUALITY HARDENING ITERATION 2 SPECIFICATION
## Advanced Probabilistic Evidence Fusion, Multi-Source Recall & Evaluation Hygiene

**Date**: 2026-09-24  
**Authority**: Senior Mobile Keyboard Engineering & Language Input Architecture  
**Subject**: Architectural Specification & Implementation Blueprint for Iteration 2  
**Baseline**: Post-Phase 7 Clean Validation Findings (Held-Out Top-1: 34.08%, Top-3: 47.67%, Latin Recall: 6.38%, Geminate Corruption: 50.00%)

---

## 0. Architectural Principles & Paradigm Pivot

Phase 7 proved that **candidate generation on unseen/noisy input is the primary ceiling (52.33% of targets never enter Top-3)**, while known-vocabulary failure is an issue of **uncalibrated score fusion (frequency priors overpowering context)**.

Iteration 2 transitions Aeris from an ad-hoc sequential pipeline (raw string $\rightarrow$ rewrite string $\rightarrow$ error correct $\rightarrow$ transliterate $\rightarrow$ filter script) into a **probabilistic evidence fusion architecture** reflecting established principles in mature soft-keyboard systems (Gboard, SwiftKey, Apple):

```text
                        ┌──────────────────────────────────────────────┐
                        │ Physical MotionEvents (Touch Coordinates)    │
                        └──────────────────────┬───────────────────────┘
                                               │
                                               ▼
                                 [TouchLikelihoodProvider]
                                 P(touch_pos | intended_key)
                                               │
Raw Roman Character Sequence                   │
        │                                      │
        ▼                                      │
[Roman Hypothesis Layer]                       │
  ├─ Raw Roman Input (Cost = 0)                │
  ├─ Bounded Normalization Hypotheses          │
  │    (Cost = λ_norm; max 2-4 branches)       │
  └─ Textual Error Channel Hypotheses          │
       (Cognitive/spelling/phonetic errors)    │
        │                                      │
        └──────────────────────┬───────────────┘
                               │
                               ▼
            ┌──────────────────────────────────────┐
            │ Candidate Generation Layer (Recall)  │
            ├──────────────────────────────────────┤
            │ ├─ AERX Exact Match                  │
            │ ├─ AERX Colloquial Variants          │
            │ ├─ Adaptive Beam Neural (hi-IN.onnx) │
            │ ├─ Indian Phonological Syllabifier   │
            │ ├─ Proper Names (Known & Unseen)     │
            │ └─ RAW_LATIN (Verbatim preservation) │
            └──────────────────┬───────────────────┘
                               │
                               ▼
            ┌──────────────────────────────────────┐
            │ Unified CandidateLattice             │
            │ (Preserves complete provenance,      │
            │  script, feature scores, normalized) │
            └──────────────────┬───────────────────┘
                               │
                               ▼
            ┌──────────────────────────────────────┐
            │ Candidate Pruner (Top 8–16)          │
            └──────────────────┬───────────────────┘
                               │
                               ▼
            ┌──────────────────────────────────────┐
            │ Calibrated Feature Ranker            │
            │ (Trained on DEV: Touch + Lexical +   │
            │  Neural + Context + Script + Costs)  │
            └──────────────────┬───────────────────┘
                               │
                               ▼
            ┌──────────────────────────────────────┐
            │ Contextual Reranker (Downstream)     │
            │ (Evaluated against latency budget)   │
            └──────────────────┬───────────────────┘
                               │
                               ▼
            ┌──────────────────────────────────────┐
            │ Calibrated Confidence & Action Gate  │
            │ (Margin Δ = Top1 - Top2, ECE)        │
            └──────────────────┬───────────────────┘
                               │
        ┌──────────────────────┼──────────────────────┐
        ▼                      ▼                      ▼
  [HIGH CONFIDENCE]    [MARGIN MARGINAL]      [LOW CONFIDENCE / OOV]
  Auto-Commit Top-1    Offer Top-3 Strip      Preserve Verbatim Latin
                       Devanagari Candidates  as Default / Strip Choice
```

### Core Invariants Maintained
1. **Touch vs Visual Geometry Separation**: `visualBounds != touchBounds` remains permanently enforced. TouchTargetEngine produces spatial likelihoods without coupling keyboard UI to decoder logic.
2. **100% Offline & Private**: Zero network dependencies, zero background cloud telemetry, zero personal data egress.
3. **No Destructive Transformations**: Raw input and original character evidence survive intact throughout the pipeline.
4. **Asymmetric Error Cost**: $\text{Cost}(\text{False Autocorrection}) \gg \text{Cost}(\text{Missed Correction})$. Leaving weird input verbatim is far less damaging to user trust than auto-committing an unintended Devanagari word.

---

## 1. Evaluation Hygiene & Dataset Tri-Partition Discipline

### A. Preventing Benchmark Overfitting
Tuning feature weights, normalizer thresholds, and error penalties against the same held-out dataset converts the test authority into training data through human feedback loops.

To prevent benchmark overfitting, the evaluation data is strictly partitioned into **three disjoint authorities**:

| Dataset Partition | Size / Composition | Role & Access Restriction | Update Frequency |
| :--- | :--- | :--- | :--- |
| **TRAIN** | 200,000 Lexicon + Samanantar Subsets + Corpus Sentences | Training language models, feature priors, learned rankers | Offline batch processing |
| **DEV / TUNING** | **5,000 stratified tokens + 1,200 sentences** | Active parameter tuning, threshold calibration, normalizer rules, error costs | Used continuously during engineering cycles |
| **FROZEN TEST** | **22,680 tokens + 5,120 sentences** | Uninspected validation gate. Zero manual tuning against individual cases | Evaluated ONLY at official milestone gates |
| **FINAL BLIND RELEASE SET** | **3,000 tokens + 1,000 sentences** | Sealed authority. Developers never inspect individual cases | Evaluated once for final Release Candidate sign-off |

### B. Comprehensive Leakage Audit Beyond AERX Keys
Lexical absence from the 711,390 AERX keys (`test Roman ∉ AERX`) does not establish true generalization. All evaluation partitions must be audited against:
1. `AERX_EXACT_OVERLAP` & `AERX_NORMALIZED_OVERLAP`
2. `hi-IN.onnx` Neural Training-Pair Overlap & Normalized Form Overlap
3. N-gram LM Sentence and Phrase Overlap
4. Proper Name Lexicon & Toponym Overlap
5. Normalizer & Error-Channel Fixture Overlap
6. **Morphological Family Overlap**: Distinguish between stem-familiar inflections (`samajh` $\rightarrow$ `samajhkar`) and completely unseen root stems. Both metrics must be reported.

### C. Diagnostic vs Naturalistic Product Benchmark Families
- **Diagnostic Benchmark (22,680 items)**: Artificially balanced across difficult phenomena (typos, unknown names, elongations, morphology, homographs, short function words) to expose engineering defects.
- **Naturalistic Product Benchmark (Sentence Sequences)**: Modeled after real-world frequency distributions in Indian chat, email, payments, and transit. Macro and micro accuracies must be reported separately so that a heavily weighted unknown-name partition does not distort overall product UX estimates.

---

## 2. Candidate Generation Hardening & Funnel Oracle Metrics

### A. The 5-Stage Funnel & Lattice Oracle Recall
To prevent conflating generation failures with ranking or pruning failures, the pipeline instruments the full evaluation funnel:

$$\text{GENERATOR\_ORACLE\_RECALL} \longrightarrow \text{PRUNED\_RECALL@10} \longrightarrow \text{RANKED\_RECALL@10} \longrightarrow \text{TOP3\_RECALL} \longrightarrow \text{TOP1\_ACCURACY}$$

- **`LATTICE_ORACLE_RECALL`**: Percentage of instances where the target Devanagari/Latin word was generated anywhere in the initial candidate lattice before any pruning or ranking.
- **`PRUNED_RECALL@10`**: Oracle presence among the Top-10 candidates retained for ranking.
- **`RANKED_RECALL@10`**: Top-10 recall after ranker scoring.
- **`TOP3_RECALL`**: Presence in the user-visible 3-candidate suggestion strip.
- **`TOP1_ACCURACY`**: Candidate auto-committed on SPACE.

### B. Per-Source Coverage & Unique Recall Matrix
Every candidate tracks its generating channel. At milestone runs, a coverage matrix measures total recall vs **Unique Recall** (correct candidates produced *only* by that channel):

| Candidate Channel | Target Category | Total Recall | Unique Recall | CPU Cost / Keypress | Retention Action |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `AERX_EXACT` | Canonical known words | Monitored | Monitored | $<0.05\text{ ms}$ | Fast path |
| `AERX_VARIANT` | Colloquial variants | Monitored | Monitored | $<0.05\text{ ms}$ | Primary variant |
| `NORMALIZER` | Elongations / Geminates | Monitored | Monitored | $<0.10\text{ ms}$ | Hypothesis branch |
| `ERROR_CHANNEL` | Textual typos / swaps | Monitored | Monitored | $<0.20\text{ ms}$ | Bounded distance-1 |
| `SPATIAL_TOUCH` | Fuzzy touch coordinates | Monitored | Monitored | $<0.15\text{ ms}$ | Touch likelihood |
| `KNOWN_NAMES` | Pinned Indian entities | Monitored | Monitored | $<0.05\text{ ms}$ | Lexical lookup |
| `UNKNOWN_NAMES` | Arbitrary Indian names | Monitored | Monitored | $<0.30\text{ ms}$ | Syllabifier rules |
| `NEURAL_BEAM` | Out-of-vocabulary words | Monitored | Monitored | $1.5 - 4.5\text{ ms}$ | Adaptive beam |
| `RAW_LATIN` | Code-switching / English | Monitored | Monitored | $0.00\text{ ms}$ | Verbatim preservation |

Channels yielding zero unique recall are pruned or refactored.

### C. Adaptive Beam Search Cascade
Rather than statically fixing Beam=3 or increasing to Beam=8 globally (which exhausts mobile CPU and thermal limits), inference follows an adaptive cascade:
1. **Immediate Keypress (Fast Path)**: Exact AERX lookup + greedy neural (Beam=1) $\rightarrow$ instant composing text update ($<2\text{ ms}$).
2. **Debounced (Typing pause $\ge 40\text{ ms}$)**: Beam=3 evaluation for suggestion strip generation.
3. **Word Boundary / Low Confidence**: If Top-1 neural log-prob is weak or $\Delta(\text{Top1}, \text{Top2}) < \tau$, expand to **Beam=5**.
4. **Latency Budget Fallback**: If device is idle and candidate is unresolved, allow **Beam=8**.
Marginal gains ($\text{Beam1} \rightarrow \text{Beam3} \rightarrow \text{Beam5} \rightarrow \text{Beam8}$) are benchmarked strictly against device latency and thermal impact.

---

## 3. Non-Destructive Roman Normalizer

### A. Bounded Hypothesis Generation
Destructive string transformation is permanently abolished. `RomanInputNormalizer` generates discrete hypotheses inside `CandidateLattice`:

```text
Raw Token: "patta"
  ├─ Hypothesis 0: "patta" (NORMALIZATION_NONE, penalty = 0.0)
  │    └─ Lexicon / Transliteration Match → पत्ता (leaf)
  └─ Hypothesis 1: "pata" (REPEAT_COLLAPSE, penalty = 0.7)
       └─ Lexicon / Transliteration Match → पता (address)
```

For expressive elongations:
```text
Raw Token: "bahuttt"
  ├─ Hypothesis 0: "bahuttt" (penalty = 0.0)
  ├─ Hypothesis 1: "bahut"   (penalty = 0.4) → बहुत
  └─ Hypothesis 2: "bahutt"  (penalty = 0.8)
```
- `MAX_NORMALIZATION_HYPOTHESES = 3` (strictly bounded to prevent combinatorial lattice explosion).

### B. Feature-Based Geminate Modeling (No Whitelists)
Rather than maintaining brittle word whitelists, legitimate geminates vs expressive elongations are modeled using sequence-class features:
- **Consonant vs Vowel Run**: Repeated consonants in Indo-Aryan Romanization often represent authentic geminates (`tt` $\rightarrow$ त्त/टट, `cc` $\rightarrow$ च्च, `kk` $\rightarrow$ क्क, `nn` $\rightarrow$ न्न, `mm` $\rightarrow$ म्म). Repeated vowels (`aaa`, `eee`, `uuu`) predominantly indicate emotional elongation.
- **Run Length**: Consonant runs of length 2 are preserved as candidate hypotheses; runs $\ge 3$ (`patttta`) receive aggressive collapse penalties.
- **Phonological Plausibility**: Valid Hindi conjunct clusters are evaluated against phonetic syllable formation rules.

---

## 4. Dual Typo Architecture: Spatial Touch vs Textual Error Channel

Physical motor errors must never be merged with cognitive spelling errors:

```text
Physical Touch Stream (x, y, t)                Keyboard Text String ("bhatat")
               │                                               │
               ▼                                               ▼
    [SpatialTouchChannel]                             [RomanErrorChannel]
  - P(touch | key_center)                           - Cognitive substitution
  - Gaussian distribution per key center            - Phonetic confusion (f/ph, s/sh)
  - Key neighbor overlap probabilities              - Romanization ambiguity (ee/i, oo/u)
  - Evaluated on TOUCH_ERROR_BENCHMARK              - Evaluated on TEXTUAL_TYPO_BENCHMARK
               │                                               │
               └───────────────────────┬───────────────────────┘
                                       │
                                       ▼
                       Candidate Hypotheses in Lattice
```

### A. Spatial Touch Likelihood Provider
- Uses read-only touch coordinates from `TouchTargetEngine`.
- Maps touch $(x, y)$ against calibrated 2D Gaussian density distributions over key visual centers:
  $$P(\text{touch}_i \mid \text{key}_k) = \frac{1}{2\pi \sigma_x \sigma_y} \exp\left( -\frac{(x_i - \mu_{x,k})^2}{2\sigma_x^2} - \frac{(y_i - \mu_{y,k})^2}{2\sigma_y^2} \right)$$
- Output: Soft key likelihood distribution (e.g. `r: 0.91, t: 0.06, e: 0.02, f: 0.01`).

### B. Textual Roman Error Channel
- Handles cognitive errors where the user intended a wrong character or phonetically transposed letters.
- Operates on character edit distances with Indo-Aryan phonetic confusion penalties:
  - Consonant aspiration swaps: `k` $\leftrightarrow$ `kh`, `g` $\leftrightarrow$ `gh`, `t` $\leftrightarrow$ `th`, `d` $\leftrightarrow$ `dh`, `p` $\leftrightarrow$ `ph`.
  - Sibilant confusions: `s` $\leftrightarrow$ `sh`, `z` $\leftrightarrow$ `j`.
  - Nasalization markers: `n` $\leftrightarrow$ `m` before stops.

---

## 5. Latent In-Lattice Code-Switching & Multilingual Gates

### A. Unified Candidate Competition
Script selection cannot be a post-processing filter. Every candidate in the lattice carries an explicit `script` tag (`DEVANAGARI` or `LATIN`) and competes under:
$$S(c) = \log P(\text{script}_c \mid \text{context}) + \log P(w_c \mid \text{script}_c, \text{input}, \text{context})$$

```text
Input: "main"
  ├─ Candidate A: "मैं"   (script = DEVANAGARI, lexical_freq = high)
  ├─ Candidate B: "main" (script = LATIN, english_freq = high)
  └─ Candidate C: "मैन"   (script = DEVANAGARI, translit_variant)

Context 1: "main ghar ja raha hu"
  → Script Prior: P(DEVANAGARI | "ghar ja raha hu") = 0.98
  → Winner: "मैं" (Devanagari)

Context 2: "main road band hai"
  → Script Prior: P(LATIN | "road band hai") = 0.94
  → Winner: "main" (Latin preserved)
```

### B. Progressive Quality Gates for Code-Switching
The Latin recall target of $\ge 80\%$ is established as an intermediate iteration milestone, progressing to release-grade standards:

| Milestone Gate | Latin Recall | Latin Precision | Script Selection Accuracy | Scope / Requirement |
| :--- | :--- | :--- | :--- | :--- |
| **Iteration 2 Milestone** | $\ge \mathbf{80.0\%}$ | $\ge 70.0\%$ | $\ge 80.0\%$ | Basic Hinglish viability |
| **Beta Quality Gate** | $\ge \mathbf{95.0\%}$ | $\ge 85.0\%$ | $\ge 95.0\%$ | Competitive with commercial IMEs |
| **Release Candidate** | $\ge \mathbf{97.0\%}$ | $\ge 90.0\%$ | $\ge 97.0\%$ | Zero domain under $90\%$ recall |

All evaluations report: Latin precision/recall, Hindi precision/recall, Macro F1, confusion matrix, and breakdown across 16 domains and short-token categories.

---

## 6. Proper Name Architecture & Phonetic Generalization

Proper names are partitioned into three distinct handling strategies:
1. **Conventional Known Indian Entities**: Looked up in pinned dictionary (`Lucknow` $\rightarrow$ `लखनऊ`, `Kanpur` $\rightarrow$ `कानपुर`, `Sharma` $\rightarrow$ `शर्मा`).
2. **Arbitrary Phonetic Indian Names**: Unseen names (`Manvardhan`, `Himatnagar`, `Sabarkantha`, `Chandkheda`) processed by a **dedicated phonological syllabification rule engine**, generating N-best Devanagari candidates based on akshara boundary detection and schwa-deletion heuristics.
3. **Latin Proper Entities**: Brand names, English entities, and foreign names (`Amazon`, `WhatsApp`, `Michael`, `OpenAI`) preserved in Latin script through code-switch lattice competition.

### Multi-Variant Gold Evaluation
The evaluation harness supports multi-variant gold annotations (`canonicalExpected` + `acceptableVariants[]`) to ensure that legitimate spelling variations in proper nouns (e.g. `गांधी` vs `गान्धी`) are not falsely penalized.

---

## 7. Ranker Feature Calibration & Staged Context Model

### A. Normalized Feature Fusion
Raw dictionary counts (e.g. unigram count $12,493$) must never be summed directly with log-probabilities or edit penalties. All features are normalized to calibrated log-likelihood or zero-mean unit-variance representations before combination:

$$S(c) = w_{\text{lex}} \hat{f}_{\text{lex}}(c) + w_{\text{neural}} \hat{f}_{\text{neural}}(c) + w_{\text{ctx}} \hat{f}_{\text{ctx}}(c) + w_{\text{touch}} \hat{f}_{\text{touch}}(c) - w_{\text{edit}} \text{Cost}_{\text{edit}}(c) - w_{\text{norm}} \text{Cost}_{\text{norm}}(c) + w_{\text{script}} \hat{f}_{\text{script}}(c)$$

### B. Staged Context Modeling
1. **Stage 1: Learned Linear / Logistic Ranker on DEV Data**: Train a lightweight linear model or GBDT feature scorer on the DEV dataset. This resolves whether the 39.74% frequency-prior failures are caused by improper weight calibration without adding model overhead.
2. **Stage 2: Contextual Reranker Evaluation (Downstream)**: If calibrated n-grams and linear ranking still fail to disambiguate contextual inflections, benchmark a mobile contextual reranker.
   - **No Artificial Size Ceiling**: Remove the arbitrary `<500 KB` limit. Establish an engineering performance budget:
     - Compute Latency: $\text{P50} \le 3.0\text{ ms}, \text{P95} \le 8.0\text{ ms}$ on Nothing Phone (3)
     - Memory Overhead: $\le 10\text{ MB}$ PSS
     - APK / AAB Size Contribution: $\le 2.5\text{ MB}$
   - Benchmark candidate architectures: Logistic Ranker vs Small MLP vs GBDT vs Lightweight Quantized Transformer Encoder. Select the smallest architecture meeting quality and latency thresholds.

---

## 8. Calibrated Confidence, Selective Prediction & Verbatim Abstention

### Selective Prediction Curve & Calibration Metrics
Confidence is evaluated through margin calibration ($\Delta = \text{Top1} - \text{Top2}$) and Expected Calibration Error (ECE):
- `EXPECTED_CALIBRATION_ERROR (ECE)`
- `HIGH_CONFIDENCE_ACCURACY` ($\Delta \ge \tau_{\text{high}}$)
- `LOW_CONFIDENCE_FALSE_COMMIT_RATE` ($\Delta < \tau_{\text{low}}$)
- `ABSTENTION_RATE` (% cases where verbatim Roman is retained as default)
- **Selective Prediction Coverage Curve**:
  - Accuracy at 100% Coverage (Forced decision)
  - Accuracy at 95% Coverage (5% abstention)
  - Accuracy at 90% Coverage (10% abstention)
  - Accuracy at 80% Coverage (20% abstention)

When confidence is low or margin is narrow, Aeris preserves the raw Roman input as the primary commit target and offers Devanagari alternatives in the suggestion strip, protecting user flow.

---

## 9. Physical Replay & Display vs Compute Latency Profiling

### A. Real Production Path Replay
Offline string evaluation is superseded by end-to-end event replay through the complete Android framework stack:
$$\text{MotionEvent} \longrightarrow \text{TouchTargetEngine} \longrightarrow \text{InputSessionController} \longrightarrow \text{CandidateLattice} \longrightarrow \text{composing text} \longrightarrow \text{SPACE} \longrightarrow \text{InputConnection.commitText}$$

### B. Latency Attribution Matrix (Nothing Phone 3)
Report display latency separately from compute latency:

| Latency Metric | Measurement Boundary | Target P50 | Target P95 | Target P99 |
| :--- | :--- | :--- | :--- | :--- |
| **`DECODER_COMPUTE_TIME`** | Function call $\rightarrow$ Function return | $\le 2.0\text{ ms}$ | $\le 5.0\text{ ms}$ | $\le 10.0\text{ ms}$ |
| **`KEY_DOWN_TO_COMPOSING_VISIBLE`** | Touch down $\rightarrow$ Editor composing text visible | $\le 5.0\text{ ms}$ | $\le 10.0\text{ ms}$ | $\le 16.0\text{ ms}$ |
| **`KEY_DOWN_TO_TOP1_VISIBLE`** | Touch down $\rightarrow$ Suggestion strip Top-1 rendered | $\le 8.0\text{ ms}$ | $\le 15.0\text{ ms}$ | $\le 22.0\text{ ms}$ |
| **`KEY_DOWN_TO_TOP3_VISIBLE`** | Touch down $\rightarrow$ Full strip (Top-3) rendered | $\le 10.0\text{ ms}$ | $\le 18.0\text{ ms}$ | $\le 25.0\text{ ms}$ |
| **`SPACE_TO_COMMIT`** | SPACE down $\rightarrow$ `commitText` acknowledged | $\le 3.0\text{ ms}$ | $\le 6.0\text{ ms}$ | $\le 10.0\text{ ms}$ |
| **`CANDIDATE_TAP_TO_COMMIT`** | Strip tap $\rightarrow$ `commitText` acknowledged | $\le 3.5\text{ ms}$ | $\le 7.0\text{ ms}$ | $\le 12.0\text{ ms}$ |

### C. Sustained Performance & Soak Profiling
- 10-minute continuous automated typing test
- 30-minute memory soak test (monitoring heap PSS, GC pause frequency, thermal throttling, battery drain)
- AERX memory-mapped page-fault count and ONNX runtime allocator behavior.

---

## 10. Corpus Hygiene & Licensing Provenance Closure

### A. Trailing Virama / Visarga Reinstatement
Before final Hindi completion closure, resolve the false quarantine of legitimate Sanskrit-derived tatsama words:
- `TRAILING_VIRAMA_REVIEW_STATUS`: Re-audit quarantined items; reinstate valid tatsama Hindi words ending in virama or visarga (e.g. `अर्थात्`, `पुनः`, `प्रायः`).
- `TRAILING_VISARGA_REVIEW_STATUS`: Verified against authoritative dictionary.
- `VALID_TATSAMA_REINSTATEMENT_COUNT`: Track reinstated entries.
- `FALSE_QUARANTINE_RATE`: Ensure zero valid words are dropped.

### B. Samanantar License Pinning
Pin exact acquisition provenance for the Samanantar dataset subset:
- Source repository URL and exact commit hash
- Exact file paths and subsets utilized
- Acquisition date and license status verification
- Redistribution compliance statement prior to public binary release.

---

## 11. Staged Execution Plan (16-Step Order)

```ini
[ORDER 0]  Freeze Current Clean TEST Authority & Partition Separate DEV/TUNING Set
[ORDER 1]  Instrument Candidate Funnel & Lattice Oracle Recall Metrics
[ORDER 2]  Implement Non-Destructive Roman Normalization (Hypothesis Generation)
[ORDER 3]  Unify RAW_LATIN & Devanagari Script Competition Inside CandidateLattice
[ORDER 4]  Harden Candidate Generation & Benchmark Adaptive Beam Search Cascade
[ORDER 5]  Split Spatial Touch Channel from Textual Roman Error Channel
[ORDER 6]  Build Dedicated Unknown-Name Phonetic Generation & Multi-Variant Gold Evaluation
[ORDER 7]  Normalize & Calibrate All Existing Ranker Feature Distributions
[ORDER 8]  Train Lightweight Learned Ranker (Linear / GBDT) on DEV Data
[ORDER 9]  Re-Evaluate Candidate vs Ranking Bottlenecks on DEV Funnel
[ORDER 10] Benchmark Contextual Reranker Architectures Against Latency Budget
[ORDER 11] Implement Calibrated Confidence Margin, Selective Prediction & Verbatim Abstention
[ORDER 12] Execute Official Evaluation Against Frozen TEST Authority (Milestone Gate)
[ORDER 13] Physical InputConnection Automated Replay & Display Latency Profiling (Nothing Phone 3)
[ORDER 14] Black-Box Behavioral Usability Benchmark vs Gboard & SwiftKey
[ORDER 15] Evidence-Based Evaluation: Decide Whether Neural Transliteration Retraining is Necessary
```
