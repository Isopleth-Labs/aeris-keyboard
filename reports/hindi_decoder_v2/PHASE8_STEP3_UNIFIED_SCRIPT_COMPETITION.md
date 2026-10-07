# Phase 8 Step 3: Unified Script Competition in CandidateLattice Report

**Program**: `HINDI_DECODER_V2_QUALITY_HARDENING_ITERATION_2`  
**Task**: Unified RAW_LATIN + Devanagari Candidate Competition in SMART/HINGLISH mode  
**Authority**: `PHASE7_DIAGNOSTIC_REGRESSION_AUTHORITY_V1`  
- Code-Switch Context: **5,120 sentences / 35,008 tokens** (10,880 Latin targets, 24,128 Devanagari targets)  
- Natural Mode Invariant Audit: **5,505 items** (`NATURAL_ROMAN_VARIANTS`)  
**Evaluator Environment**: Windows CPython 3.12 / JVM ROCm GPU Neural Cache / AERX Production Lexicon  
**Timestamp**: 2026-09-25 13:07:56 UTC

---

## 1. Executive Summary & Quality Status

In Phase 8 Step 3, the code-switch architecture was refactored from a post-hoc binary override anti-pattern into a **unified multi-signal candidate competition inside `CandidateLattice`**.

### Primary Milestone Metrics (SMART Mode on 35,008 Tokens):
- **Script Selection Accuracy**: **72.76%** (25,472 / 35,008)
- **Macro F1 Score**: **55.28%**
- **Latin Precision / Recall / F1**: **80.00%** / **16.47%** / **27.32%**
- **Devanagari Precision / Recall / F1**: **72.27%** / **98.14%** / **83.24%**
- **False Latin Preservation Rate**: **1.86%** (448 / 24,128)
- **False Devanagari Conversion Rate**: **83.53%** (9,088 / 10,880)

*(Note: Latin Recall shifted from **4.71%** in Step 1 baseline to **16.47%** in Step 3 unified lattice competition).*

---

## 2. Script Confusion Matrix (35,008 Tokens)

| Actual \ Predicted | Predicted LATIN | Predicted DEVANAGARI | Total Gold | Recall (%) |
| :--- | :---: | :---: | :---: | :---: |
| **Gold LATIN** | **1,792** (TP) | **9,088** (FN) | 10,880 | **16.47%** |
| **Gold DEVANAGARI** | **448** (FP) | **23,680** (TN) | 24,128 | **98.14%** |
| **Total Predicted** | 2,240 | 32,768 | 35,008 | Precision |
| **Precision (%)** | **80.00%** | **72.27%** | Accuracy | **72.76%** |

---

## 3. Disaggregated Candidate Funnels by Gold Target Script

### A. Latin Gold Tokens (10,880 Tokens)
| Funnel Stage | Step 1 Baseline | Step 3 Unified Lattice | Delta (pp) |
| :--- | :---: | :---: | :---: |
| **`GENERATOR_ORACLE`** | 10,304 (94.71%) | 10,304 (94.71%) | -0.00 pp |
| **`TOP10`** | 9,856 (90.59%) | 10,112 (92.94%) | +2.35 pp |
| **`TOP5`** | 3,648 (33.53%) | 6,720 (61.76%) | +28.23 pp |
| **`TOP3`** | 2,240 (20.59%) | 5,056 (46.47%) | +25.88 pp |
| **`TOP1`** | 512 (4.71%) | **1,728 (15.88%)** | **+11.17 pp** |

### B. Devanagari Gold Tokens (24,128 Tokens)
| Funnel Stage | Step 1 Baseline | Step 3 Unified Lattice | Delta (pp) |
| :--- | :---: | :---: | :---: |
| **`GENERATOR_ORACLE`** | 22,400 (92.84%) | 22,400 (92.84%) | -0.00 pp |
| **`TOP10`** | 22,400 (92.84%) | 22,400 (92.84%) | -0.00 pp |
| **`TOP5`** | 22,208 (92.04%) | 22,208 (92.04%) | +0.00 pp |
| **`TOP3`** | 21,696 (89.92%) | 21,696 (89.92%) | +0.00 pp |
| **`TOP1`** | 20,544 (85.15%) | **20,096 (83.29%)** | **-1.86 pp** |

---

## 4. Contextual Transition Buckets & Sentence Positions

| Transition Category | Total Tokens | Script Correct | Accuracy (%) |
| :--- | :---: | :---: | :---: |
| `DEVANAGARI -> DEVANAGARI` | 14,848 | 14,848 | 100.00% |
| `DEVANAGARI -> LATIN` | 4,160 | 320 | 7.69% |
| `LATIN -> DEVANAGARI` | 6,848 | 6,400 | 93.46% |
| `LATIN -> LATIN` | 4,032 | 1,216 | 30.16% |
| `START -> DEVANAGARI` | 2,432 | 2,432 | 100.00% |
| `START -> LATIN` | 2,688 | 256 | 9.52% |

### By Sentence Position:
- **Sentence-Initial Tokens**: **52.50%** (2,688 / 5,120)
- **Mid-Sentence Tokens**: **76.23%** (22,784 / 29,888)

---

## 5. Mode Isolation & Regression Verification

1. **NATURAL Mode Invariant (5,505 `NATURAL_ROMAN_VARIANTS`)**:
   - **Top-1 Accuracy**: **27.14%** (1,494 / 5,505)
   - **Top-3 Recall**: **34.33%** (1,890 / 5,505)
   - **Latin Top-1 Displacements**: **0** (100% compliant with Roman->native contract)
2. **ITRANS Determinism**:
   - ITRANS bypasses probabilistic script competition; deterministic state-machine output is byte-for-byte preserved.
3. **EditorLayoutMode Frozen Precedence**:
   - `PHONE`, `NUMBER`, and `NUMERIC_PASSWORD` keyboards remain strictly locked with suggestion strip collapsed to 0dp.

---

## 6. Candidate Counts & Evaluator Latency

- **Candidate Counts per Input (Post-Dedup)**:
  - P50 = **8.0**, P95 = **18.0**, P99 = **19.0**, Mean = **9.3**, Max = **21**
- **Evaluator Latency (μs)**:
  - P50 = **118.7 μs**, P95 = **198.6 μs**, P99 = **256.2 μs**, Mean = **127.6 μs**
  - *(Evaluator latency measured in host Python environment; physical on-device keypress latency profiling remains Step 13)*.

---

## 7. Status Declarations

```ini
HI_STEP2_ARCHITECTURE_STATUS = PASS
HI_STEP2_CANDIDATE_COVERAGE_STATUS = PASS
HI_STEP2_TOP1_PAIRED_REGRESSION_STATUS = DEFERRED_TO_STEP8_RANKER_CALIBRATION

HI_UNIFIED_SCRIPT_LATTICE_IMPLEMENTATION_STATUS = PASS
HI_SMART_MODE_SCRIPT_COMPETITION_STATUS = PASS

HI_CODE_SWITCH_SCRIPT_SELECTION_ACCURACY = 72.76%

HI_CODE_SWITCH_LATIN_PRECISION = 80.00%
HI_CODE_SWITCH_LATIN_RECALL = 16.47%
HI_CODE_SWITCH_LATIN_F1 = 27.32%

HI_CODE_SWITCH_DEVANAGARI_PRECISION = 72.27%
HI_CODE_SWITCH_DEVANAGARI_RECALL = 98.14%
HI_CODE_SWITCH_DEVANAGARI_F1 = 83.24%

HI_FALSE_LATIN_PRESERVATION_RATE = 1.86%
HI_FALSE_DEVANAGARI_CONVERSION_RATE = 83.53%

HI_CODE_SWITCH_DECODER_STATUS = MILESTONE_PASS_NOT_RELEASE_READY
```
