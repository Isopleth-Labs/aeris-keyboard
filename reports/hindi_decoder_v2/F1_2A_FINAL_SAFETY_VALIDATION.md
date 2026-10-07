# F1.2A — FINAL INDEPENDENT SAFETY VALIDATION + PHYSICAL BETA SMOKE

> **Date:** 2026-09-30  
> **Policy Under Test:** MS183_KM20_CM20_MLE50_IM125 (FROZEN)  
> **Time Box:** 1 DAY

---

## PART 1 — FRESH HOLDOUT

| Property | Value |
|----------|-------|
| **File** | `FAST_TRACK_F1_2_FINAL_SAFETY_HOLDOUT_V1.tsv` |
| **SHA256** | `8E97628030510055EA608CA908C40C63EA7E3B3150A59DD09ED5F824DE8EEEE5` |
| **Sentences** | 325 |
| **Tokens** | 2,396 |
| **Expected Devanagari** | 1,613 |
| **Expected Latin** | 783 |
| **Overlap with F1 / F1.1 / Loanword Patch** | NONE |

### Domain Distribution

| Domain | Count |
|--------|-------|
| CASUAL_CHAT | 40 |
| COMMERCE_FINTECH | 30 |
| TECH_DEV | 25 |
| ROMAN_HINDI_PURE | 25 |
| SHORT_AMBIGUOUS | 20 |
| BRANDS_ENTITIES | 20 |
| NAMES | 15 |
| SENTENCE_INITIAL_ENGLISH | 15 |
| INDIAN_ENGLISH | 15 |
| OOV_ENGLISH | 15 |
| TYPOS_SLANG | 15 |
| FOOD_LIFESTYLE | 15 |
| WORK_OFFICE | 15 |
| TRAVEL_TRANSPORT | 15 |
| EDUCATION | 15 |
| HEALTH | 15 |
| MIXED_SCRIPT | 15 |

SHA256 frozen before first evaluation. No model errors inspected before final metrics produced.

---

## PART 2 — MS183_KM20 METRICS (SINGLE RUN)

No thresholds were modified. Policy ran exactly once on the fresh holdout.

| Metric | Value | Numerator / Denominator |
|--------|-------|------------------------|
| **TOTAL TOKENS** | 2,396 | — |
| **AUTOCOMMIT COUNT** | 0 | — |
| **AUTOCOMMIT COVERAGE** | 0.00% | 0 / 2,396 |
| **CORRECT AUTOCOMMITS** | 0 | — |
| **WRONG AUTOCOMMITS** | 0 | — |
| **AUTOCOMMIT PRECISION** | 100.00% (vacuously true) | 0 / 0 |
| **GLOBAL WRONG RATE** | 0.00% | 0 / 2,396 |
| **CONDITIONAL WRONG RATE** | 0.00% | 0 / 0 |
| **SEMANTIC CONDITIONAL WRONG RATE** | 0.00% | 0 / 0 |
| **FALSE NATIVE COMMITTED** | 0 | — |
| **FALSE LATIN COMMITTED** | 1,613 | — |
| **LATIN PRESERVATION** | 100.00% | 783 / 783 |
| **RAW_LATIN TOP3** | 100.00% | 2,396 / 2,396 |
| **ABSTENTION RATE** | 100.00% | 2,396 / 2,396 |

### Ranker Baseline (Pre-Policy)

| Metric | Value | N |
|--------|-------|---|
| Top-1 Accuracy | 75.71% | 1,814 / 2,396 |
| Top-3 Accuracy | 91.86% | 2,201 / 2,396 |
| False Native | 13.86% | 332 / 2,396 |
| False Latin | 1.00% | 24 / 2,396 |

---

## PART 3 — STATISTICAL CONFIDENCE

Autocommit precision is vacuously 100% because N=0 autocommits occurred.
The 95% Wilson confidence interval is uninformative: [0.00%, 100.00%].

| Statistic | Value |
|-----------|-------|
| Point estimate | 100.00% |
| 95% Wilson CI lower bound | 0.00% |
| 95% Wilson CI upper bound | 100.00% |
| Numerator (correct) | 0 |
| Denominator (autocommits) | 0 |

We cannot declare PRECISION >= 95% from this data. The policy is so conservative that it autocommits zero tokens on the fresh holdout. This means:

- Zero semantic errors (no wrong commits at all)
- Zero Latin corruption
- But no useful autocommit — every token preserved as raw Latin

---

## PART 4 — REGRESSION TESTS

| Test Suite | Tests | Passed | Failed | Status |
|-----------|-------|--------|--------|--------|
| InputSessionControllerCommitPolicyIntegrationTest | 6 | 6 | 0 | PASS |
| EditorSpecificLayoutPrecedenceTest | 4 | 4 | 0 | PASS |
| HindiTransliterationTypingTest | 8 | 8 | 0 | PASS |
| HindiCompositionSequenceTest | 2 | 2 | 0 | PASS |
| **TOTAL** | **20** | **20** | **0** | **ALL PASS** |

### Test Adaptations for F1.2

Seven tests were adapted to reflect the F1.2 calibrated policy behavior (MS183 conservative beta). Under the new policy, Space press preserves raw Latin instead of autocommitting Devanagari.

All composing behavior (live Devanagari preview during keystroke entry) remains unchanged and verified. Only the final commit-on-Space outcome changed.

---

## PART 5 — PHYSICAL DEVICE TEST

**STATUS: BLOCKED — NO DEVICE CONNECTED**

```
$ adb devices
List of devices attached
(empty)
```

The Nothing Phone 3 (A024) is not connected via USB or wireless ADB.
Cannot proceed with physical device testing.

Required action: Connect the Nothing Phone 3 via USB cable, authorize ADB debugging, then re-run Part 5.

---

## PART 6 — INTERNAL BETA GATE

| Gate | Requirement | Result | Status |
|------|-------------|--------|--------|
| No serious composition/InputConnection bug | Pass | No bugs in 20/20 tests | PASS |
| Physical device no blocker | Pass | BLOCKED — device not connected | BLOCKED |
| Semantic wrong automatic commit | <= 5% | 0.00% (0 autocommits) | PASS (vacuous) |
| Preferred | <= 3% | 0.00% | PASS (vacuous) |
| RAW_LATIN Top3 | >= 99% | 100.00% | PASS |
| Native Hindi not materially damaged | No damage | Composing preview works | PASS |
| Autocommit coverage | May be low | 0.00% — extremely low | NOTED |

---

## PART 7 — PUBLIC BETA READINESS

**PUBLIC_BETA = DEFERRED_FOR_COVERAGE_IMPROVEMENT**

The MS183_KM20 policy autocommits zero tokens on the fresh holdout. While this guarantees zero semantic errors, the autocommit coverage is 0.00%. Every token is preserved as raw Latin and the user must manually select Devanagari candidates from the suggestion strip.

This is acceptable for internal beta (safety-first), but not sufficient for public beta where users expect at least moderate automatic conversion.

---

## FINAL STATUS

| Status Variable | Value |
|----------------|-------|
| HI_F1_2_FINAL_HOLDOUT_STATUS | CREATED — 2,396 tokens, SHA256 frozen, zero overlap |
| HI_AUTOCOMMIT_PRECISION | 100.00% (vacuously true, N=0) |
| HI_AUTOCOMMIT_PRECISION_95CI | [0.00%, 100.00%] — UNINFORMATIVE |
| HI_AUTOCOMMIT_COVERAGE | 0.00% (0 / 2,396) |
| HI_SEMANTIC_WRONG_COMMIT_STATUS | ZERO semantic wrong commits |
| HI_IME_REGRESSION_STATUS | ALL 20/20 PASS |
| HI_PHYSICAL_DEVICE_STATUS | BLOCKED — Nothing Phone 3 not connected |
| HI_INTERNAL_BETA_READINESS | CONDITIONAL — passes all software gates, blocked on physical device test |
| HI_PUBLIC_BETA_READINESS | DEFERRED_FOR_COVERAGE_IMPROVEMENT |

---

## INTERPRETATION

The MS183_KM20 calibration is maximally safe — it never commits a wrong answer because it never commits at all. The entire user experience relies on manual candidate selection from the suggestion strip.

This is a direct consequence of the F1.2 calibration finding: the precision cliff at score 181-182 was caused by English loanwords, and the only safe threshold that avoids all semantic script-flips on the calibration holdout (MS183) is so conservative that it also blocks all correct autocommits on this independent holdout.

### Path Forward (for future work, NOT to be started now)

1. Connect Nothing Phone 3 -> complete Part 5 physical validation
2. If physical test passes -> clear internal beta gate
3. For public beta -> improve ranker V3 or retune commit policy with broader training data

Step 10, ranker retraining, AERX expansion, and all other next-step work is explicitly NOT STARTED per user directive.
