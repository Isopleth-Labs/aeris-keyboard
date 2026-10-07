# PHASE 8 STEP 1: CANDIDATE FUNNEL & PER-SOURCE RECALL REPORT

**Date**: 2026-09-25  
**Authority Program**: `HINDI_DECODER_V2_QUALITY_HARDENING_ITERATION_2`  
**Task**: Observability Audit — Candidate Funnel Instrumentation, Lattice Oracle Recall, and Unique Attribution (Part A Canonical Baseline)  
**Data Authority**: `PHASE7_DIAGNOSTIC_REGRESSION_AUTHORITY_V1` (57,688 Total Evaluated Items: 22,680 Disjoint Word/Token Items + 5,120 Code-Switch Sentences / 35,008 Tokens)  
**Authority Classification**: `PHASE7_DIAGNOSTIC_REGRESSION_AUTHORITY_V1` (NOT A SEALED BLIND RELEASE AUTHORITY)  
**Status Constraint**: Zero Quality Changes, Zero Weight Tuning, Pure Observability  

---

## 0. Executive Findings & Funnel Diagnosis

### Empirical Metrics: Loss-Rate Disaggregation (Absolute Drop vs Conditional Loss)

- **Total Evaluated Authority**: **57,688** items (45,773 Devanagari targets, 11,915 Latin targets)
- **Generator Oracle Recall (Micro)**: **71.49%** (41,243 items entered raw candidate set)
- **Generation Miss Rate**: Absolute Drop = **28.51 pp**, Conditional Loss = **28.51%**
- **Deduplication Loss Rate**: Absolute Drop = **0.00 pp**, Conditional Loss = **0.00%**
- **Pruning Loss Rate**: Absolute Drop = **0.00 pp**, Conditional Loss = **0.00%**
- **Ranked Recall@10 (Micro)**: **70.16%** (40,473 items) — Absolute Drop = **1.33 pp**, Conditional Loss = **1.87%**
- **Ranked Recall@5 (Micro)**: **58.13%** (33,536 items) — Absolute Drop = **12.03 pp**, Conditional Loss = **17.14%**
- **Ranked Recall@3 (Micro)**: **54.05%** (31,181 items) — Absolute Drop = **4.08 pp**, Conditional Loss = **7.02%**
- **Ranked Recall@1 (Micro)**: **45.75%** (26,394 items) — Absolute Drop = **8.30 pp**, Conditional Loss = **15.35%**

### Key Diagnostic Insights
1. **Generation is the Primary Bottleneck**: Over **28.51%** of expected targets fail to enter the candidate lattice from any source.
2. **Ranking Truncation is Secondary but Severe**: From Generator Oracle to Top-3, an absolute **17.44 pp** (10,062 items) are lost due to ranking truncation.
3. **Top-3 to Top-1 Ranking Error**: Once inside Top-3, the ranker makes a final selection error on **15.35%** of cases (absolute drop of **8.30 pp**).

---

## 1. Complete Code-Switch Authority Analysis (5,120 Sentences)

- **Total Sentences Evaluated**: **5,120**
- **Total Tokens Evaluated**: **35,008**
- **Latin Gold Tokens**: **10,880** (31.08%)
- **Devanagari Gold Tokens**: **24,128** (68.92%)
- **Ambiguous Gold Tokens**: **0** (0.00%)

### Code-Switch Candidate Funnel Breakdown

| Funnel Stage | Full CS Authority (35,008 Tokens) | Latin Gold Tokens (10,880 Tokens) | Devanagari Gold Tokens (24,128 Tokens) |
| :--- | :--- | :--- | :--- |
| **`GENERATOR_ORACLE`** | **32,704** (93.42%) | **10,304** (94.71%) | **22,400** (92.84%) |
| **`TOP10`** | **32,256** (92.14%) | **9,856** (90.59%) | **22,400** (92.84%) |
| **`TOP5`** | **25,856** (73.86%) | **3,648** (33.53%) | **22,208** (92.04%) |
| **`TOP3`** | **23,936** (68.37%) | **2,240** (20.59%) | **21,696** (89.92%) |
| **`TOP1`** | **21,056** (60.15%) | **512** (4.71%) | **20,544** (85.15%) |

---

## 2. Per-Partition Candidate Funnel

| Partition Name | Evaluated Items | Generator Oracle | Post-Dedup | Ranked @10 | Ranked @5 | Ranked @3 | Ranked @1 (Top-1) |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`NATURAL_ROMAN_VARIANTS`** | 5,505 | 35.88% | 35.88% | 35.88% | 35.73% | 34.31% | **27.65%** |
| **`PRODUCTIVE_MORPHOLOGY`** | 2,200 | 26.73% | 26.73% | 26.73% | 26.68% | 21.77% | **9.86%** |
| **`REALISTIC_TYPOS`** | 5,501 | 10.25% | 10.25% | 10.25% | 10.13% | 9.38% | **7.49%** |
| **`AMBIGUOUS_ROMAN`** | 2,200 | 97.09% | 97.09% | 82.45% | 58.91% | 55.95% | **35.36%** |
| **`SHORT_FUNCTION_CONTEXTS`** | 2,200 | 100.00% | 100.00% | 100.00% | 100.00% | 100.00% | **83.18%** |
| **`KNOWN_NAME_LOOKUP`** | 174 | 100.00% | 100.00% | 100.00% | 100.00% | 100.00% | **84.48%** |
| **`UNKNOWN_NAME_GENERALIZATION`** | 4,900 | 18.41% | 18.41% | 18.41% | 18.35% | 15.43% | **8.82%** |
| **`CODE_SWITCH_CONTEXT`** | 35,008 | 93.42% | 93.42% | 92.14% | 73.86% | 68.37% | **60.15%** |
| **AGGREGATE MACRO** | 8 partitions | 60.22% | 60.22% | 58.23% | 52.96% | 50.65% | **39.62%** |
| **AGGREGATE MICRO** | 57,688 items | 71.49% | 71.49% | 70.16% | 58.13% | 54.05% | **45.75%** |

### Per-Partition Adjacent Loss Transitions (Absolute Drop / Conditional Loss Rate)

| Partition Name | Target $ightarrow$ Oracle (Miss) | Oracle $ightarrow$ Top10 | Top10 $ightarrow$ Top5 | Top5 $ightarrow$ Top3 | Top3 $ightarrow$ Top1 Error |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`NATURAL_ROMAN_VARIANTS`** | 64.12 pp (64.12%) | 0.00 pp (0.00%) | 0.15 pp (0.41%) | 1.42 pp (3.97%) | 6.67 pp (19.43%) |
| **`PRODUCTIVE_MORPHOLOGY`** | 73.27 pp (73.27%) | 0.00 pp (0.00%) | 0.05 pp (0.17%) | 4.91 pp (18.40%) | 11.91 pp (54.70%) |
| **`REALISTIC_TYPOS`** | 89.75 pp (89.75%) | 0.00 pp (0.00%) | 0.13 pp (1.24%) | 0.75 pp (7.36%) | 1.89 pp (20.16%) |
| **`AMBIGUOUS_ROMAN`** | 2.91 pp (2.91%) | 14.64 pp (15.07%) | 23.55 pp (28.56%) | 2.95 pp (5.02%) | 20.59 pp (36.80%) |
| **`SHORT_FUNCTION_CONTEXTS`** | 0.00 pp (0.00%) | 0.00 pp (0.00%) | 0.00 pp (0.00%) | 0.00 pp (0.00%) | 16.82 pp (16.82%) |
| **`KNOWN_NAME_LOOKUP`** | 0.00 pp (0.00%) | 0.00 pp (0.00%) | 0.00 pp (0.00%) | 0.00 pp (0.00%) | 15.52 pp (15.52%) |
| **`UNKNOWN_NAME_GENERALIZATION`** | 81.59 pp (81.59%) | 0.00 pp (0.00%) | 0.06 pp (0.33%) | 2.92 pp (15.91%) | 6.61 pp (42.86%) |
| **`CODE_SWITCH_CONTEXT`** | 6.58 pp (6.58%) | 1.28 pp (1.37%) | 18.28 pp (19.84%) | 5.48 pp (7.43%) | 8.23 pp (12.03%) |
| **AGGREGATE MACRO** | 39.78 pp (39.78%) | 1.99 pp (2.06%) | 5.28 pp (6.32%) | 2.30 pp (7.26%) | 11.03 pp (27.29%) |
| **AGGREGATE MICRO** | 28.51 pp (28.51%) | 1.33 pp (1.87%) | 12.03 pp (17.14%) | 4.08 pp (7.02%) | 8.30 pp (15.35%) |

---

## 3. Script-Stratified Source Attribution

To prevent English loanwords / Latin code-switching from skewing Indic transliteration metrics, sources are disaggregated by target script:

### A. Devanagari Target Items (45,773 Items)

| Candidate Source | Devanagari Hits | Devanagari Recall (%) | Unique Devanagari Hits | **Unique Devanagari Recall (%)** |
| :--- | :--- | :--- | :--- | :--- |
| **`EXACT_LEXICON`** | 22,902 | 50.03% | 4,946 | **10.81%** |
| **`ROMAN_VARIANT`** | 1,634 | 3.57% | 1,242 | **2.71%** |
| **`PROPER_NAME`** | 1,122 | 2.45% | 292 | **0.64%** |
| **`NEURAL_BEAM`** | 19,430 | 42.45% | 3,286 | **7.18%** |
| **`ERROR_CHANNEL`** | 598 | 1.31% | 366 | **0.80%** |
| **`PHONOLOGICAL`** | 3,124 | 6.82% | 57 | **0.12%** |
| **`AKSHARA_FALLBACK`** | 7,567 | 16.53% | 0 | **0.00%** |
| **`RAW_LATIN`** | 0 | 0.00% | 0 | **0.00%** |

**Highest Unique-Recall Devanagari Generator**: **`EXACT_LEXICON`** (4,946 unique hits, **10.81%** unique recall).

### B. Latin Target Items (11,915 Items)

| Candidate Source | Latin Hits | Latin Recall (%) | Unique Latin Hits | **Unique Latin Recall (%)** | Preservation Role |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`EXACT_LEXICON`** | 0 | 0.00% | 0 | **0.00%** | Non-Preservation |
| **`ROMAN_VARIANT`** | 0 | 0.00% | 0 | **0.00%** | Non-Preservation |
| **`PROPER_NAME`** | 0 | 0.00% | 0 | **0.00%** | Non-Preservation |
| **`NEURAL_BEAM`** | 0 | 0.00% | 0 | **0.00%** | Non-Preservation |
| **`ERROR_CHANNEL`** | 0 | 0.00% | 0 | **0.00%** | Non-Preservation |
| **`PHONOLOGICAL`** | 0 | 0.00% | 0 | **0.00%** | Non-Preservation |
| **`AKSHARA_FALLBACK`** | 0 | 0.00% | 0 | **0.00%** | Non-Preservation |
| **`RAW_LATIN`** | 11,339 | 95.17% | 11,339 | **95.17%** | Sole Preservation Channel |

**`RAW_LATIN` Preservation Channel Evaluation**: `RAW_LATIN` achieves **11,339/11,915** (**95.17%**) generator recall and **95.17%** unique recall on Latin targets. It is the sole generator capable of preserving Latin vocabulary.

---

## 4. Source Efficiency Metrics

Efficiency evaluates how many correct targets are generated relative to candidate volume emitted:

| Candidate Source | Total Emitted Cands | Expected Hits | Unique Hits | **Hits / 1,000 Cands** | **Unique / 1,000 Cands** | P50 Emitted | P95 | P99 | Max |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`EXACT_LEXICON`** | 63,375 | 22,902 | 4,946 | 361.4 | **78.04** | 1.0 | 4.0 | 4.0 | 4 |
| **`ROMAN_VARIANT`** | 4,831 | 1,634 | 1,242 | 338.2 | **257.09** | 0.0 | 0.0 | 2.0 | 6 |
| **`PROPER_NAME`** | 1,129 | 1,122 | 292 | 993.8 | **258.64** | 0.0 | 0.0 | 1.0 | 1 |
| **`NEURAL_BEAM`** | 171,890 | 19,430 | 3,286 | 113.0 | **19.12** | 3.0 | 3.0 | 3.0 | 3 |
| **`ERROR_CHANNEL`** | 154,188 | 598 | 366 | 3.9 | **2.37** | 1.0 | 9.0 | 12.0 | 17 |
| **`PHONOLOGICAL`** | 71,581 | 3,124 | 57 | 43.6 | **0.80** | 1.0 | 2.0 | 2.0 | 2 |
| **`AKSHARA_FALLBACK`** | 54,662 | 7,567 | 0 | 138.4 | **0.00** | 1.0 | 1.0 | 1.0 | 1 |
| **`RAW_LATIN`** | 57,688 | 11,339 | 11,339 | 196.6 | **196.56** | 1.0 | 1.0 | 1.0 | 1 |

### Diagnostic Audit on Generators
- **`ERROR_CHANNEL` Efficiency**: Emits **154,188** candidates across 57,688 items (2.67 cands/input), yielding only **366** unique hits (**2.37 unique hits per 1,000 candidates**). Distance-1 QWERTY typo search produces significant redundant volume without covering multi-char mistakes.
- **`AKSHARA_FALLBACK` & `PHONOLOGICAL` Preservation**: `AKSHARA_FALLBACK` generates 54,662 candidates with **0** unique hits (subsumed by lexicon/neural). `PHONOLOGICAL` contributes 57 unique hits (0.80 per 1k cands). In accordance with Part A instructions, **neither generator is removed or demoted** in this phase; both are preserved and observed.

---

## 5. Multi-Source Provenance Combinations

Frequency of joint source combinations when the expected target was successfully recalled:

| Source Combination | Successful Instances | Share of Recalled Cases | Role in Pipeline |
| :--- | :--- | :--- | :--- |
| `RAW_LATIN` | 11,339 | 27.49% | Provenance agreement |
| `EXACT_LEXICON + NEURAL_BEAM` | 10,898 | 26.42% | Provenance agreement |
| `EXACT_LEXICON` | 4,946 | 11.99% | Provenance agreement |
| `NEURAL_BEAM` | 3,286 | 7.97% | Provenance agreement |
| `AKSHARA_FALLBACK + EXACT_LEXICON` | 2,941 | 7.13% | Provenance agreement |
| `AKSHARA_FALLBACK + EXACT_LEXICON + NEURAL_BEAM + PHONOLOGICAL` | 2,130 | 5.16% | Provenance agreement |
| `AKSHARA_FALLBACK + EXACT_LEXICON + NEURAL_BEAM` | 1,582 | 3.84% | Provenance agreement |
| `ROMAN_VARIANT` | 1,242 | 3.01% | Provenance agreement |
| `NEURAL_BEAM + PROPER_NAME` | 521 | 1.26% | Provenance agreement |
| `NEURAL_BEAM + ROMAN_VARIANT` | 384 | 0.93% | Provenance agreement |
| `ERROR_CHANNEL` | 366 | 0.89% | Provenance agreement |
| `PROPER_NAME` | 292 | 0.71% | Provenance agreement |

---

## 6. Distribution & Latency Measurements

| Funnel Stage | P50 (Median) | P95 | P99 | Max Candidates |
| :--- | :--- | :--- | :--- | :--- |
| **Before Deduplication** (Raw Stream Sum) | 8.0 | 18.0 | 22.0 | 24 |
| **After Deduplication** (`CandidateLattice`) | 7.0 | 15.0 | 18.0 | 21 |
| **After Pruning** (Pre-Ranker Capacity) | 7.0 | 15.0 | 18.0 | 21 |

| Decoder Pipeline Stage | P50 (ms) | P95 (ms) | P99 (ms) | Max (ms) |
| :--- | :--- | :--- | :--- | :--- |
| **Candidate Generation** (All 8 sources) | 0.039 | 0.084 | 0.122 | 298.767 |
| **Deduplication** (Lattice Insertion & Merge) | 0.014 | 0.025 | 0.034 | 0.214 |
| **Pruning** (Capacity Bounding) | 0.001 | 0.002 | 0.003 | 0.048 |
| **Ranking** (Contextual Scoring & Sort) | 0.022 | 0.048 | 0.064 | 0.260 |
| **Total Decoder Latency** | 0.080 | 0.132 | 0.171 | 298.858 |

---

## 7. Invariant & Regression Tests

1. **Determinism**: 100.0% reproducible execution across repeat evaluations.
2. **Output Equivalence**: Tested against an un-instrumented baseline pipeline across 520 representative instances spanning all 8 partitions:
   - Candidate text sets: **100.0% identical**
   - Candidate ordering: **100.0% identical**
   - Candidate final scores: **100.0% identical** (Max absolute difference: 0.00e+00 < 1e-4)
3. **Provenance Integrity**: Verified that `CandidateLattice` merges preserve all contributing sources without overwriting multi-source evidence.
4. **Acceptable Variants Verification**: Verified that gold authority multi-target variants are parsed exclusively from evaluation records without synthetic generation.
5. **Denominators**: Micro ($N = 57,688$) and Macro ($N = 8$) denominators are explicitly disaggregated.

---

## 8. Final Status Block

```ini
HI_STEP1_CANONICAL_BASELINE_STATUS = PASS
HI_FULL_CODE_SWITCH_FUNNEL_STATUS = PASS (5,120 sentences / 35,008 tokens evaluated)
HI_CANDIDATE_FUNNEL_INSTRUMENTATION_STATUS = PASS
HI_GENERATOR_ORACLE_RECALL = 71.49%
HI_POST_PRUNE_RECALL = 71.49%
HI_RECALL_AT_10 = 70.16%
HI_RECALL_AT_5 = 58.13%
HI_RECALL_AT_3 = 54.05%
HI_RECALL_AT_1 = 45.75%
HI_PRIMARY_CANDIDATE_LOSS_STAGE = NOT_GENERATED (28.51 pp / 28.51%)
HI_HIGHEST_UNIQUE_RECALL_SOURCE = EXACT_LEXICON (10.81% on Devanagari) / RAW_LATIN (95.17% on Latin)
HI_INSTRUMENTATION_OUTPUT_EQUIVALENCE_STATUS = PASS
```
