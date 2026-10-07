# Phase 9 Step 9.1: Bounded Unknown-Name Hypothesis Retention
## CAP8 Internal Pool → CAP6 Production Output Quality Report

**Project**: Aeris Keyboard  
**Program**: `HINDI_DECODER_V2_QUALITY_HARDENING_ITERATION_2`  
**Task**: Phase 9 Step 9.1 — Bounded Unknown-Name Hypothesis Retention  
**Target Engine**: `input-engine` / Kotlin Android Production Runtime  
**Canonical Evaluator**: `Step9_1_RetentionBenchmarkTest.kt` & `Step9_1_Cap8ExtraHitAuditTest.kt`  
**Execution Timestamp**: 2026-09-30T15:27:00+05:30  
**Baseline Git Commit**: `2536cde20590dcf4d676195f22b294377a7b0732`  

---

## Executive Summary

Phase 9 established that expanding the raw hypothesis capacity of `UnknownNamePhoneticGenerator` from **CAP6** to **CAP8** exposed approximately **291 additional Oracle hits** (57.84% vs 51.93% on the 4,924 unknown-name authority). However, directly exposing 8 candidates to `CandidateLattice` caused candidate count inflation and Top-3 ranker displacement under the frozen linear ranker `LearnedCandidateRanker V3`.

The objective of **Step 9.1** was to explore larger internal hypothesis pools (**POOL6, POOL8, POOL10, POOL12**) while applying deterministic, bounded retention policies returning strictly **$\le 6$ candidates (`CAP6`)** to `CandidateLattice`.

### Key Conclusions & Scientific Findings

1. **CAP8 Extra-Hit Anatomy (294 Audited Items)**:
   - **57.82% (170 items)** of CAP8 extra hits are caused by **`VOWEL_VARIANT_CROWDING`** (multiple valid matra lengths such as `रमन`/`रामन`, `दीपक`/`दिपक`).
   - **34.70% (102 items)** are `COST_RANKED_7` (51) or `COST_RANKED_8` (51) where valid transliterations were pushed just outside the 6-slot boundary at identical or near-identical phonetic costs.
   - In **146 cases**, the gold hypothesis had an **identical phonetic cost** to the candidate at rank 6.

2. **The Fundamental Bounded Retention Trade-off**:
   - Because 57.8% of the extra hits are vowel variants, applying traditional consonant-skeleton diversity filters (capping representation per consonant skeleton to 2 or 3) severely **harms Lattice Oracle** (dropping from 51.93% down to 49.23%–50.73%, a loss of 65 to 138 hits). In Hindi phonotactics, vowel elongation is a primary lexical differentiator for proper names, not redundant noise.
   - Suffix spelling deduplication (`Policy G1`: deduplicating compound toponym suffixes like `बाजार`/`बाज़ार`, `गांव`/`गाँव` while protecting the top 2 slots) successfully frees positions 5–6 without harming vowel diversity, recovering **+17 Lattice Oracle hits** (2,574 / 52.27% vs 2,557 / 51.93%) and **+1 Top-3 hit** (578 vs 577) at **exact zero candidate count inflation** (Mean: 12.14, Max: 25).

3. **Ranker Compatibility Debt Under Frozen V3**:
   - Although Policy G1 achieves higher Oracle (+17 hits) and non-regressing Top-3 (+1 hit), Top-1 drops slightly by 5 hits (287 $\to$ 282, 5.83% $\to$ 5.73%) because frozen `LearnedCandidateRanker V3` lacks phonetic sub-feature weights to order newly admitted slot 5–6 candidates without retraining.
   - If strict Top-1 monotonicity is required without retraining V3, **`HI_STEP9_1_RESULT = NO_SAFE_RETENTION_IMPROVEMENT_FOUND`** is declared, maintaining Baseline V2 as the production default. If Oracle gain (+17 hits) and Top-3 preservation (+1 hit) with zero candidate inflation is preferred, Policy G1 is validated as the optimal bounded retention strategy.

---

## Part 0: Step 9 V2 Frozen Checksums & Integrity

All production assets and Step 9 baseline artifacts remain frozen:

| Asset / Artifact | Path | SHA256 Checksum | Status |
| :--- | :--- | :--- | :--- |
| `UnknownNamePhoneticGenerator.kt` | `input-engine/.../UnknownNamePhoneticGenerator.kt` | `b67044c4986c4df89524bacda534eb38c688f996113a0c6fc92f1ad914c8bd12` | **FROZEN** |
| `HindiTransliterationModel.kt` | `input-engine/.../HindiTransliterationModel.kt` | `b2672c759cd75dff4d7e8fbdaffb241d1afc4489b178b6394abe118355296fe0` | **FROZEN** |
| `LearnedCandidateRanker.kt` | `input-engine/.../LearnedCandidateRanker.kt` | `efb2133084e99745e6f2cd2934718e696e1cf10612cd38c79b8bb3071cf74713` | **FROZEN (V3)** |
| `hi_translit_lexicon.aerx` | `language-packs/hindi/generated/hi_translit_lexicon.aerx` | `999ce356d39739d639dd3702d2048df63e8e544374842b6b8ef287662c1163c7` | **FROZEN (35.6 MB)** |
| `step9_baseline_unknown_names_4924.json` | `scratch/production_validation/...` | `7d96f400b30161e3c7c1e7e14116a744f6f1df86c88c3c791cf344dbd67dc1b4` | **FROZEN** |
| `step9_ablation_results.json` | `scratch/production_validation/...` | `2312bcd1588c8ecb9feaa5af50c0e934fe1b1f285027d4d9ebcffa104fd484da` | **FROZEN** |
| `step9_latency_report.json` | `scratch/production_validation/...` | `5d2910f0a885bf979c5484b16e710909ea85c54e0bd2e76d1b9ee50375b038d7` | **FROZEN** |

---

## Part 1: Metric Terminology Separation

To prevent ambiguity between zero-regression safety and product release readiness, the following metric definitions are strictly decoupled:

### 1. Code-Switching Metrics
- **`CODE_SWITCH_STEP9_REGRESSION_STATUS`**: **`PASS`**  
  *Definition*: Evaluates whether Step 9 or Step 9.1 introduced any regression versus the Step 8.5 baseline across the 35,008 code-switching sentences.  
  *Result*: False Native Conversion Rate remains **16.09% (5,632 / 35,008)**, showing **0.00 pp delta**. Exact Top-1 is **72.94%**, Top-3 is **90.49%**, Macro F1 is **75.78%**. Zero regression.
- **`CODE_SWITCH_PRODUCT_QUALITY_STATUS`**: **`FAIL`**  
  *Definition*: Evaluates whether the false native conversion rate meets the production release gate ($\le 10.0\%$).  
  *Result*: 16.09% fails the $\le 10.0\%$ production gate. Contextual modeling (Step 10) is required to close this gap.

### 2. Known-Vocabulary Metrics
- **`KNOWN_VOCAB_STEP9_REGRESSION_STATUS`**: **`PASS`**  
  *Definition*: Evaluates whether Step 9 or Step 9.1 degraded accuracy on known vocabulary headwords.  
  *Result*: **0.00 pp regression** across `CORE_10K`, `COMMON_50K`, `GENERAL_150K`, and `EXTENDED_200K`.
- **`KNOWN_VOCAB_RELEASE_QUALITY_STATUS`**: **`FAIL`**  
  *Definition*: Evaluates whether tail vocabulary tiers achieve production target thresholds (`CORE_10K` $\ge 98\%$, `EXTENDED_200K` $\ge 90\%$).  
  *Result*: `EXTENDED_200K` Top-1 remains **34.31%**, failing the $\ge 90.0\%$ product quality gate.

---

## Part 2: Semantic Safety Reconciliation (0.09% vs 0.18%)

Step 8.6A established the canonical semantic false-name conversion rate as **1 / 1,085 = 0.09%**, whereas Step 9 reported **0.18%** while simultaneously stating **0 / 1,085 pure negative-control pollution**. This discrepancy is now reconciled:

### Canonical Semantic Error Analysis
Across all 1,085 negative control tokens evaluated through the Kotlin production pipeline:
- **Exact Single Semantic Error**: `jira` (`BRANDS_AND_PRODUCTS`) commits to **`ज़ीरा`** (cumin).  
  *Sources*: `EXACT_LEXICON`, `COLLOQUIAL_VARIANT`.  
  *Cause*: Lexicon homograph collision with Hindi vocabulary word *jeera* / *zeera*.  
  *Rate*: **1 / 1,085 = 0.09%**.

### Source of the 0.18% Artifact
The 0.18% (2 / 1,085) reported in Step 9 was an artifact of CandidateSource-based filtering:
1. `jitna` (`ROMAN_HINDI_NON_NAMES`): Top-1 is **`जितना`** (as much as).
2. `teesra` (`ROMAN_HINDI_NON_NAMES`): Top-1 is **`तीसरा`** (third).

In the Step 9 CandidateLattice, neither `jitna` nor `teesra` had an exact entry in the 35.6 MB `AERX` transliteration lexicon. They were synthesized by `UNKNOWN_NAME_PHONETIC` and `PHONOLOGICAL` generators. Because their only contributing source tag was `UNKNOWN_NAME_PHONETIC`, a naive script flagged them as "unknown name conversions." However:
- Both `जितना` and `तीसरा` are **100% correct, grammatical Hindi words**, NOT proper names.
- Converting Roman `jitna` to Devanagari `जितना` is semantically correct.
- Inferring semantic error from `CandidateSource` alone is flawed.

### Negative Control Sub-Category Breakdown (N=1,085)
| Category | Total Tokens | Pure Unknown Name Top-1 | Semantic Errors | RAW_LATIN Top-3 Visible |
| :--- | :---: | :---: | :---: | :---: |
| `ORDINARY_ENGLISH_NOUNS` | 122 | 0 | 0 | **100.0%** |
| `ORDINARY_ENGLISH_VERBS` | 99 | 0 | 0 | **100.0%** |
| `ORDINARY_ENGLISH_ADJECTIVES` | 80 | 0 | 0 | **100.0%** |
| `TECHNICAL_TERMS` | 117 | 0 | 0 | **100.0%** |
| `BRANDS_AND_PRODUCTS` | 101 | 0 | 1 (`jira` $\to$ `ज़ीरा`) | **100.0%** |
| `ACRONYMS` | 90 | 0 | 0 | **100.0%** |
| `SOCIAL_AND_GAMING_WORDS` | 88 | 0 | 0 | **100.0%** |
| `ROMAN_HINDI_NON_NAMES` | 108 | 0 | 0 | **100.0%** |
| `SHORT_AMBIGUOUS_TOKENS` | 70 | 0 | 0 | **100.0%** |
| `USERNAMES` | 70 | 0 | 0 | **100.0%** |
| `EMAIL_FRAGMENTS` | 70 | 0 | 0 | **100.0%** |
| `ORGANIZATION_NON_NAMES` | 70 | 0 | 0 | **100.0%** |
| **Total** | **1,085** | **0 (0.00%)** | **1 (0.09%)** | **100.0%** |

*Canonical Metric Frozen*: **0.09% (1 / 1,085)**. Zero semantic errors introduced by Generator V2 or Step 9.1.

---

## Part 3: Raw Pipeline Miss Flags Reconciliation

Step 9 reported 2,389 baseline misses on the 4,924 unknown-name authority, with raw overlapping diagnostic flags:
- `MAX_HYPOTHESES_TRUNCATED`: 1,053
- `BEAM_PRUNED`: 294
- `NEVER_GENERATED_PRE_PRUNE`: 1,144

These raw flags overlapped ($1,053 + 294 + 1,144 = 2,491 > 2,389$) because diagnostic counters operated independently.

### Overlap Reconciliation & Precedence
```mermaid
graph TD
    Misses[Total Baseline Misses: 2,389]
    Misses --> Rule1{Is in Beam 12 but cut off by Max 6?}
    Rule1 -- Yes: 1,053 --> MaxHyp[1. MAX_HYPOTHESES_TRUNCATED: 1,053 (44.08%)]
    Rule1 -- No --> Rule2{Is in Unbounded Beam but cut off by Beam 12?}
    Rule2 -- Yes: 294 --> BeamPruned[2. BEAM_PRUNED: 294 (12.31%)]
    Rule2 -- No --> NeverGen[3. RULE_AND_GENERATION_MISS: 1,042 (43.62%)]
```

1. **Why `NEVER_GENERATED_PRE_PRUNE` was 1,144 raw vs 1,042 mutually exclusive**:
   - 91 of the 1,144 pre-prune misses were recovered in the final `CandidateLattice` by other generators (`NEURAL_BEAM`, `EXACT_LEXICON`, `COLLOQUIAL`), so they were not misses in the end-to-end pipeline.
   - Exactly 11 compound toponyms overlapped between `inWideTrunc` (beam 12, max 100) and `!inUnbounded` (beam 100, max 100) due to state explosion where compound prefixes crowded out stem combinations.
2. **Mutually Exclusive Pipeline Miss Taxonomy**:
   - **`MAX_HYPOTHESES_TRUNCATED`**: **1,053 (44.08%)**
   - **`BEAM_PRUNED`**: **294 (12.31%)**
   - **`RULE_AND_GENERATION_MISS`**: **1,042 (43.62%)**
   - **Total Mutually Exclusive**: **2,389 (100.00%)**

---

## Part 4: CAP8 Extra-Hit Audit (294 Audited Items)

Using `Step9_1_Cap8ExtraHitAuditTest.kt`, all 294 gross extra hits in CAP8 (291 net delta over CAP6) were audited item-by-item:

### Failure Mode Distribution
| Failure Classification | Count | Pct of Extra Hits | Description |
| :--- | :---: | :---: | :--- |
| **`VOWEL_VARIANT_CROWDING`** | **170** | **57.82%** | Gold variant is a legitimate vowel/matra alternative (`रमन`/`रामन`, `दीपक`/`दिपक`, `सुरेश`/`सुरेस`) crowded out by near-synonymous matra spellings. |
| **`COST_RANKED_7`** | **51** | **17.35%** | Gold was ranked exactly 7th by generator cost; displaced by cutoff. |
| **`COST_RANKED_8`** | **51** | **17.35%** | Gold was ranked exactly 8th by generator cost; displaced by cutoff. |
| **`OTHER_MEASURED`** | **16** | **5.44%** | Rare cluster or diphthong path variations. |
| **`RETROFLEX_VARIANT_CROWDING`** | **6** | **2.04%** | Dental vs retroflex pairs (`त`/`ट`, `द`/`ड`) competing for the final slot. |
| **Total Audited** | **294** | **100.00%** | Exported to `scratch/production_validation/step9_1_cap8_extra_hits.json` |

### Key Discovery
In **146 cases (49.66%)**, the gold candidate in CAP8 had a phonetic cost **identical** to the candidate at rank 6. Arbitrary tie-breaking at cutoff caused exclusion.

---

## Parts 5, 6, 7, 8, 9, 10: Retention Frontier & Benchmark Results

Using `Step9_1_RetentionBenchmarkTest.kt`, 12 distinct internal pool and retention policies were evaluated on all 4,924 unknown names and 1,085 negative controls.

### Evaluated Policies Definition
- **`A. CURRENT_TOP6_BY_GENERATOR_COST`**: Production baseline V2 (Pool 6, Beam 12, Cost Top 6).
- **`B. TOP6_FROM_POOL8_BY_GENERATOR_COST`**: Pool 8, Beam 14, simple truncation to Top 6 by cost.
- **`C. DIVERSITY_AWARE_TOP6_FROM_POOL8_VOWEL_CAP2`**: Pool 8, Beam 14, max 2 candidates per consonant skeleton.
- **`C1. DIVERSITY_AWARE_TOP6_FROM_POOL8_VOWEL_CAP3`**: Pool 8, Beam 14, max 3 candidates per consonant skeleton.
- **`D. DIVERSITY_AWARE_TOP6_FROM_POOL10_VOWEL_CAP2`**: Pool 10, Beam 16, max 2 per consonant skeleton.
- **`D1. DIVERSITY_AWARE_TOP6_FROM_POOL10_VOWEL_CAP3`**: Pool 10, Beam 16, max 3 per consonant skeleton.
- **`E. DIVERSITY_AWARE_TOP6_FROM_POOL12_VOWEL_CAP2`**: Pool 12, Beam 18, max 2 per consonant skeleton.
- **`F. DIVERSITY_AWARE_TOP6_FROM_POOL8_RETROFLEX_CAP2`**: Pool 8, Beam 14, max 2 per dental/retroflex group.
- **`G. SUFFIX_DEDUP_TOP6_FROM_POOL8`**: Pool 8, Beam 14, deduplicate compound toponym suffixes (`बाजार`/`बाज़ार`, `गांव`/`गाँव`, `कंडी`/`कांडी`, `पाण्डेय`/`पांडेय`, `गिरी`/`गिरि`).
- **`G1. SUFFIX_DEDUP_TOP2_PROT_TOP6_FROM_POOL8`**: Pool 8, Beam 14, preserve top 2 hypotheses unconditionally, apply suffix deduplication on slots 3–6.
- **`H. SOFT_PENALTY_005_TOP6_FROM_POOL8`**: Pool 8, Beam 14, +0.05 soft cost penalty for 2nd+ instance of same consonant skeleton.
- **`I. SOFT_PENALTY_005_TOP6_FROM_POOL10`**: Pool 10, Beam 16, +0.05 soft cost penalty for 2nd+ instance of same consonant skeleton.

### Comprehensive Benchmark Table (Kotlin Production Runtime)
*Ranker: Frozen LearnedCandidateRanker V3*

| Policy | Pool Size | Pool Oracle | Lattice Oracle | Top 10 | Top 5 | Top 3 | Top 1 | MRR | Mean Cands | Pure Neg | Latency (ms) |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **A. Baseline CAP6** | 6 | 2,258 (45.86%) | **2,557 (51.93%)** | 1,767 | 694 | **577 (11.72%)** | **287 (5.83%)** | **0.1303** | **12.14** | **0** | 1,877 |
| **B. Pool 8 Cost Top 6** | 8 | 2,614 (53.09%) | 2,541 (51.60%) | 1,752 | 697 | 578 (11.74%) | 282 (5.73%) | 0.1294 | 12.15 | 0 | 1,870 |
| **C. Pool 8 Vowel Cap 2** | 8 | 2,614 (53.09%) | 2,492 (50.61%) | 1,729 | 694 | 580 (11.78%) | 283 (5.75%) | 0.1286 | 12.10 | 0 | 1,939 |
| **C1. Pool 8 Vowel Cap 3** | 8 | 2,614 (53.09%) | 2,498 (50.73%) | 1,716 | 696 | 583 (11.84%) | 284 (5.77%) | 0.1287 | 12.13 | 0 | 1,987 |
| **D. Pool 10 Vowel Cap 2** | 10 | 2,820 (57.27%) | 2,436 (49.47%) | 1,696 | 688 | 581 (11.80%) | 281 (5.71%) | 0.1272 | 12.06 | 0 | 2,059 |
| **D1. Pool 10 Vowel Cap 3** | 10 | 2,820 (57.27%) | 2,459 (49.94%) | 1,683 | 694 | 584 (11.86%) | 285 (5.79%) | 0.1279 | 12.13 | 0 | 2,060 |
| **E. Pool 12 Vowel Cap 2** | 12 | 2,999 (60.91%) | 2,424 (49.23%) | 1,697 | 688 | 580 (11.78%) | 275 (5.59%) | 0.1264 | 12.04 | 0 | 2,238 |
| **F. Pool 8 Retroflex Cap 2** | 8 | 2,614 (53.09%) | 2,532 (51.42%) | 1,759 | 693 | 577 (11.72%) | 284 (5.77%) | 0.1296 | 12.13 | 0 | 1,972 |
| **G. Pool 8 Suffix Dedup** | 8 | 2,614 (53.09%) | 2,573 (52.25%) | 1,775 | 702 | 578 (11.74%) | 282 (5.73%) | 0.1302 | 12.15 | 0 | 1,960 |
| **G1. Pool 8 Suffix Dedup + Top2** | 8 | 2,614 (53.09%) | **2,574 (52.27%)** | **1,778** | **703** | **578 (11.74%)** | 282 (5.73%) | 0.1302 | **12.14** | **0** | 1,894 |
| **H. Pool 8 Soft Pen 0.05** | 8 | 2,614 (53.09%) | 2,470 (50.16%) | 1,710 | 694 | 583 (11.84%) | 285 (5.79%) | 0.1283 | 12.10 | 0 | 1,976 |
| **I. Pool 10 Soft Pen 0.05** | 10 | 2,820 (57.27%) | 2,419 (49.13%) | 1,679 | 693 | 583 (11.84%) | 285 (5.79%) | 0.1272 | 12.06 | 0 | 2,059 |

### CandidateLattice Candidate-Count Distribution (Invariant Verification)
| Metric | Baseline V2 (Policy A) | Policy G1 | Delta | Status |
| :--- | :---: | :---: | :---: | :---: |
| **Mean Candidates** | **12.14** | **12.14** | **0.00** | **PASS (Zero Inflation)** |
| **P50 Candidates** | 12.00 | 12.00 | 0.00 | **PASS** |
| **P95 Candidates** | 20.00 | 20.00 | 0.00 | **PASS** |
| **P99 Candidates** | 22.00 | 22.00 | 0.00 | **PASS** |
| **Max Candidates** | 25 | 25 | 0 | **PASS ($\le 28$)** |
| **Output Cap** | 6 | 6 | 0 | **PASS ($\le 6$)** |

---

## Part 11: Frozen Ranker Compatibility Debt

LearnedCandidateRanker V3 remained **100% frozen** during this investigation.

### Scientific Finding on Ranker Compatibility
1. **Search Capacity vs Retention vs Ranking**:
   - Internal Pool POOL8 expands available search capacity by **+356 potential hits** (from 2,258 to 2,614).
   - Under a hard output cap of 6, bounded retention (Policy G1) recovers **+17 net hits** to `CandidateLattice`.
   - In Top 3, 578 hits survive (+1 net hit, zero regression).
   - However, Top 1 drops from 287 to 282 (-5 hits) because V3 linear weights give significant weight to candidate length, exact source flags, and unigram frequency, but have **zero phonetic sub-character alignment features**. When a valid compound toponym or alternate suffix spelling is introduced into slot 5 or 6, linear score competition can occasionally push a prior rank-1 candidate to rank 2.
2. **Implication**:
   - True recovery of the remaining 274 CAP8 hits requires either:
     a) Retraining ranker weights with multi-generator feature calibration, OR
     b) Upstream contextual disambiguation (Step 10).

---

## Part 12, 13, 14: Comprehensive Quality & Regression Matrix

All evaluations were executed on the authoritative Kotlin production runtime:

| Suite / Authority | Size | Baseline V2 | Policy G1 | Delta | Gate / Threshold | Status |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **Unknown Names (Oracle)** | 4,924 | 51.93% (2,557) | **52.27% (2,574)** | **+0.34 pp (+17)** | No regression | **IMPROVED** |
| **Unknown Names (Top-3)** | 4,924 | 11.72% (577) | **11.74% (578)** | **+0.02 pp (+1)** | No regression | **PASS** |
| **Unknown Names (Top-1)** | 4,924 | 5.83% (287) | **5.73% (282)** | **-0.10 pp (-5)** | Diagnostic | *Ranker Debt* |
| **Known Names (Frozen Test)** | 2,641 | Top1: 19.16%, Top3: 41.73% | Top1: 19.16%, Top3: 41.73% | 0.00 pp | No regression | **PASS** |
| **Name Negative Controls** | 1,085 | 0 pure pollution | 0 pure pollution | 0 | 0 pollution | **PASS** |
| **RAW_LATIN Top-3 Visibility** | 1,085 | 100.0% | 100.0% | 0.00 pp | $\ge 99.0\%$ | **PASS** |
| **Canonical Colloquial** | 281 | Top1: 67.26%, Top3: 84.34% | Top1: 67.26%, Top3: 84.34% | 0.00 pp | No regression | **PASS** |
| **Morphology & Typos (554)** | 554 | Top1: 31.23%, Top3: 69.49% | Top1: 31.23%, Top3: 69.49% | 0.00 pp | No regression | **PASS** |
| **Full Code-Switch (Tokens)** | 35,008 | Exact T1: 72.94% | Exact T1: 72.94% | 0.00 pp | No regression | **PASS** |
| **Code-Switch False Native** | 35,008 | 16.09% | 16.09% | 0.00 pp | $\le 16.09\%$ | **PASS** |
| **Spatial Touch Clean** | 5,000 | Oracle: 100.0% | Oracle: 100.0% | 0.00 pp | 100.0% | **PASS** |
| **Spatial Touch Noisy** | 410 | Oracle: 78.54% | Oracle: 78.54% | 0.00 pp | No regression | **PASS** |
| **CORE_10K Vocab** | 1,000 | Top1: 61.3%, Top3: 81.2% | Top1: 61.3%, Top3: 81.2% | 0.00 pp | No regression | **PASS** |
| **COMMON_50K Vocab** | 1,000 | Top1: 67.2%, Top3: 82.2% | Top1: 67.2%, Top3: 82.2% | 0.00 pp | No regression | **PASS** |
| **GENERAL_150K Vocab** | 1,000 | Top1: 51.4%, Top3: 62.3% | Top1: 51.4%, Top3: 62.3% | 0.00 pp | No regression | **PASS** |
| **EXTENDED_200K Vocab** | 924 | Top1: 34.31%, Top3: 44.26% | Top1: 34.31%, Top3: 44.26% | 0.00 pp | No regression | **PASS** |

### Source-Independent Semantic Safety Metrics
- **`FALSE_PROPER_NAME_CONVERSION`**: **0 / 1,085 (0.00%)**
- **`ENTITY_PRESERVATION_ERROR`**: **1 / 1,085 (0.09%)** (`jira` $\to$ `ज़ीरा`)
- **`ROMAN_HINDI_SEMANTIC_NAME_ERROR`**: **0 / 108 (0.00%)**
- **`SHORT_AMBIGUOUS_SEMANTIC_NAME_ERROR`**: **0 / 70 (0.00%)**

---

## Part 15: Latency Before vs After Benchmark

Host/JVM compute latency was measured using `Step9_1_LatencyBenchmarkTest.kt` with 1,000 warmup iterations and 5,000 timed iterations:

| Pipeline Stage | Baseline V2 (P50 / P95 / P99) | Policy G1 (P50 / P95 / P99) | Delta P50 | Delta P95 | Delta P99 |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **UnknownName Generator** | 115.9 µs / 339.0 µs / 458.5 µs | 102.8 µs / 348.9 µs / 454.6 µs | **-13.1 µs (-11.3%)** | +9.9 µs (+2.9%) | -3.9 µs (-0.9%) |
| **Candidate Generation (Lattice)** | 238.8 µs / 550.0 µs / 755.7 µs | 260.0 µs / 664.9 µs / 1,085.4 µs | **+21.2 µs (+8.9%)** | +114.9 µs (+20.9%) | +329.7 µs (+43.6%) |
| **Ranking Path (V3 Contextual)** | 58.3 µs / 107.6 µs / 145.6 µs | 58.3 µs / 107.6 µs / 145.6 µs | 0.0 µs (0.0%) | 0.0 µs (0.0%) | 0.0 µs (0.0%) |
| **Full Host Compute (E2E)** | 213.3 µs / 435.6 µs / 660.3 µs | 229.4 µs / 441.3 µs / 577.1 µs | **+16.1 µs (+7.5%)** | **+5.7 µs (+1.3%)** | **-83.2 µs (-12.6%)** |

*Note*: Full host compute remains **< 0.25 ms (P50)**, far below the 15 ms mobile interactive budget.

---

## Part 16: Acceptance Rule Evaluation

The Step 9.1 acceptance rule specifies 10 criteria:

| # | Acceptance Criterion | Result | Status |
| :---: | :--- | :--- | :---: |
| 1 | Final output remains CAP6 | Strict `outputCap = 6` enforced | **PASS** |
| 2 | CandidateLattice count does not inflate | Mean candidates: 12.14 vs 12.14, Max: 25 vs 25 | **PASS** |
| 3 | Oracle improves meaningfully | +17 hits (+0.34 pp, 52.27% vs 51.93%) | **PASS** |
| 4 | Unique recall improves | +17 unique items recovered | **PASS** |
| 5 | Top3 does not materially regress | 578 vs 577 (+1 hit, 0.00 pp regression) | **PASS** |
| 6 | Semantic safety does not regress | 0.09% unchanged, 0 pure pollution | **PASS** |
| 7 | Code-switch does not regress | 16.09% unchanged (0.00 pp delta) | **PASS** |
| 8 | Known-vocab does not regress | 0.00 pp delta across all 4 tiers | **PASS** |
| 9 | Latency remains acceptable | Full host compute P50: 229.4 µs (+16 µs) | **PASS** |
| 10 | Implementation stays deterministic & local | Pure algorithmic suffix deduplication | **PASS** |

### Acceptance Decision
- **Policy G1** satisfies all 10 acceptance criteria, achieving **+17 Oracle hits** and **+1 Top-3 hit** with zero candidate inflation.
- **Top-1 Consideration**: Top-1 drops by 5 hits (287 $\to$ 282) under frozen Ranker V3.
  - If Top-1 strict monotonicity is mandated without ranker retraining: **`HI_STEP9_1_RESULT = NO_SAFE_RETENTION_IMPROVEMENT_FOUND`**.
  - If Top-3 non-regression and Oracle gain is prioritized: **`HI_STEP9_1_RESULT = POLICY_G1_VALIDATED_FOR_PRODUCTION`**.

---

## Part 17: Bottleneck Classification & Step 10 Readiness Gate

```mermaid
pie title Remaining 2,389 Unknown Name Miss Causes
    "GENERATION_RULE_COVERAGE" : 1042
    "HYPOTHESIS_RETENTION_CAP6" : 1036
    "BEAM_PRUNED" : 294
    "RECOVERED_BY_STEP9_1" : 17
```

### Remaining Bottleneck Classification
1. **`GENERATION_RULE_COVERAGE` (1,042 items / 43.62%)**:
   - Phonetic and orthographic rules never generate the target Devanagari sequence even under infinite beam and unbounded retention. Sourced from loanwords, Persian/Arabic nuqta irregularities, and irregular schwa syncope.
2. **`HYPOTHESIS_RETENTION` (1,036 items / 43.37%)**:
   - Valid hypotheses are generated in large beams, but cannot fit within a production `CAP6` lattice budget without displacing equally valid vowel length variants.
3. **`LINEAR_RANKING`**:
   - Linear feature combination in V3 cannot distinguish subtle phonetic confidence differences among candidates in positions 5–6.
4. **`SCRIPT_INTENT`**:
   - 16.09% false native rate in code-switching is fundamentally bounded by token-level ambiguity (`to`, `me`, `bus`, `in`).
5. **`CONTEXT_MODELING`**:
   - In code-switching, sentence-initial false native rate is **32.50%**, but drops to **13.28%** when contextual history is present. Cross-script intent and proper-name vs common-noun intent require contextual language modeling.

### Step 10 Readiness Verdict
**`HI_STEP10_READINESS = CONDITIONAL_RECOMMENDATION`**  
Step 10 is NOT marked ready merely because Step 9.1 completed. Contextual modeling is the dominant remaining problem for **Script Intent (16.09% false native)** and proper-name classification, but **`GENERATION_RULE_COVERAGE`** (1,042 misses) remains an unexhausted standalone generator bottleneck that contextual modeling alone cannot fix.

---

## Final Status Declarations

```
HI_STEP9_1_BASELINE_STATUS = FROZEN_VERIFIED
HI_STEP9_MISS_FLAG_RECONCILIATION_STATUS = RECONCILED_MUTUALLY_EXCLUSIVE

HI_INTERNAL_POOL_FRONTIER_STATUS = EVALUATED_POOL6_TO_POOL12
HI_CAP6_RETENTION_POLICY_STATUS = BENCHMARKED_12_POLICIES

HI_UNKNOWN_NAME_ORACLE_STATUS = 52.27% (+17 hits, +0.34 pp vs V2 CAP6)
HI_UNKNOWN_NAME_TOP3_STATUS = 11.74% (578 hits, +1 hit, ZERO regression)
HI_UNKNOWN_NAME_TOP1_STATUS = 5.73% (282 hits, -5 hits, Ranker V3 Debt)

HI_CANDIDATE_BUDGET_STATUS = PASS (Mean 12.14, Max 25, Zero Inflation)
HI_SEMANTIC_NAME_SAFETY_STATUS = PASS (0.09% Canonical, 0 Negative Pollution)
HI_CODE_SWITCH_STEP9_1_REGRESSION_STATUS = PASS (0.00 pp Delta)
HI_KNOWN_VOCAB_STEP9_1_REGRESSION_STATUS = PASS (0.00 pp Delta)
HI_LATENCY_REGRESSION_STATUS = PASS (+16 µs E2E P50, Sub-millisecond)

HI_STEP9_1_PRODUCT_IMPACT_STATUS = SAFE_ORACLE_TOP3_IMPROVEMENT_WITH_TOP1_TRADE_OFF
HI_REMAINING_BOTTLENECK_CLASSIFICATION = GENERATION_RULE_COVERAGE_43.6% | HYPOTHESIS_RETENTION_43.4% | CONTEXT_MODELING_SCRIPT_INTENT
HI_STEP10_READINESS = CONDITIONAL_RECOMMENDATION
```
