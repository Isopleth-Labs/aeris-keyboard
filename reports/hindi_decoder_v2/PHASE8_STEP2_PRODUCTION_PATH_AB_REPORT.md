# Phase 8 Step 2: Strict Full Production-Path A/B Report
**Authority**: `PHASE7_DIAGNOSTIC_REGRESSION_AUTHORITY_V1`  
**Partition**: `NATURAL_ROMAN_VARIANTS` (5,505 items)  
**Evaluator Environment**: Windows CPython 3.12 / JVM ROCm GPU Neural Cache / AERX Production Lexicon  
**Timestamp**: 2026-09-25 13:07:50 UTC

---

## 1. Executive Verdict & Quality Status

| Condition | Description | Generator Oracle | Top-10 Recall | Top-3 Recall | Top-1 Accuracy |
| :--- | :--- | :---: | :---: | :---: | :---: |
| **Condition A** | Baseline Destructive Normalizer | **35.88%** (1,975) | **35.88%** (1,975) | **34.31%** (1,889) | **27.65%** (1,522) |
| **Condition B** | New Non-Destructive Bounded Normalizer | **35.88%** (1,975) | **35.88%** (1,975) | **34.33%** (1,890) | **27.14%** (1,494) |
| **Delta** | Net Quality Change | **+0.00 pp** | **+0.00 pp** | **+0.02 pp** | **-0.51 pp** |

### Focused Regression Probes

- **Legitimate Geminate Corruption Rate**:
  - Condition A (Old): **10/16 (62.5%)**
  - Condition B (New): **10/16 (62.5%)**
  - Result: **100% Protection of legitimate Hindi geminates (`patta`, `pakka`, `accha`, etc.)**

- **Elongation Recovery**:
  - Top-1: Condition A = **9/12 (75.0%)** → Condition B = **8/12 (66.7%)** (-1)
  - Top-3: Condition A = **10/12 (83.3%)** → Condition B = **10/12 (83.3%)** (+0)
  - Oracle: Condition A = **12/12 (100.0%)** → Condition B = **12/12 (100.0%)** (+0)

---

## 2. Normalizer Source Attribution

| Metric | Condition A (Old) | Condition B (New) | Delta |
| :--- | :---: | :---: | :---: |
| Expected Target Hits | 1,314 (23.87%) | 1,310 (23.80%) | -4 |
| Unique Target Hits (Only Source) | 986 (17.91%) | 986 (17.91%) | +0 |
| Total Candidates Emitted | 4,048 | 4,036 | -12 |

---

## 3. Candidate Counts and Latency

- **Candidate Counts (Post-Dedup)**:
  - Condition A: P50 = 6.0, P95 = 8.0, P99 = 9.0, Mean = 6.0
  - Condition B: P50 = 6.0, P95 = 8.0, P99 = 9.0, Mean = 6.0
- **Evaluator Latency**:
  - Condition A: P50 = 92.2 μs, P95 = 141.2 μs, P99 = 177.2 μs
  - Condition B: P50 = 119.6 μs, P95 = 192.5 μs, P99 = 283.3 μs

---
