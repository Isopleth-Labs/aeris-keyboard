# Aeris Project Continuity — Current State

**Authoritative Source:** Repository Ground Truth  
**Last Updated:** 2026-10-02  
**Evaluation Standard:** Real Human Thumb Typing & Real IME Production Surface on Physical Hardware  

---

## 1. Authoritative Phase State

- **Current Active Phase:** **Fast Track F2.5 — Real IME Surface Parity: Physical Geometry + In-Keyboard Tools + Quick Settings**
- **Completed Phases:**
  - Phase 1: Gesture Engine & Gboard Baseline (`7f653ec`)
  - Phase 2A: English Prediction Core (`2536cde`)
  - Phase 2B / 2B.1b: Hindi Enhanced InScript Core & BIS IS 16350 Traceability
  - Phase 3 (3A–3K): Quantized INT8 KV Neural Engine & Local Lexicon Layer
  - Phase 4A / 4B: Release Safety Baseline & Zero-Network Certification
  - Phase 4C (4C-1–4C-5): Language Switching, Onboarding, Backspace Acceleration, Sentence Auto-Cap, Personal Vocabulary V1 (Session-Only), Optional Keypress Sound
  - Release Blocker R1 & 200k Lexicon (`AERX_SORTED_BINARY`)
  - Phase 8 (Steps 1–8.6): Candidate Funnel, Non-Destructive Normalization, V3 Ranker
  - Fast Track F1 (F1–F1.3): Safe Beta Commit (`MS183_KM20`), Script Intent Modes, On-Device Instrumentation
  - Fast Track F2 (F2–F2.4): Touch Physics, DOWN-Based Ownership, Visual Polish Parity Audit

---

## 2. Open Blockers & Active Gates

- **Active Quality Gates (All FAIL_OPEN):**
  ```ini
  HI_VISUAL_FEEL_STATUS = FAIL_OPEN
  HI_PHYSICAL_SIZE_STATUS = FAIL_OPEN
  HI_IN_IME_FEATURE_PARITY_STATUS = FAIL_OPEN
  HI_TOUCH_ACCURACY_STATUS = FAIL_OPEN
  ```
- **Open Engineering Blockers:**
  1. Default physical geometry calibration directly against same-device Google Gboard on Nothing Phone 3 (`A024`).
  2. Functional in-keyboard tools inside the IME surface (Emoji picker, Clipboard history sandbox, Cursor/Selection D-pad, Theme selector, Voice dictation).
  3. In-keyboard Quick Settings drawer directly inside the IME surface (not merely companion app screens).
  4. Physical device human typing verification.

---

## 3. Frozen Components (Immutable Invariants)

- **Neural Architecture:** `hi-IN.onnx` sequence-to-sequence model and INT8 KV runtime (7.48M parameters, $\alpha = 0.5$). Retraining is locked.
- **Ranker & Commit Policy:** Ranker V3 weights (`LearnedCandidateRanker.kt`) and `BetaSafeCommitPolicy.kt` (`MS183_KM20`).
- **Privacy Boundary:** Zero network permissions (`INTERNET` strictly absent).
- **Editor Precedence Contract:** `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE` (Phone/Number keypads locked).
- **Surface Renderer:** Single unified `AerisKeyboardSurface` Canvas (Compose buttons forbidden).
- **Touch Resolution:** DOWN-based key ownership (Centroid override permanently eliminated).
- **Vocabulary Policy:** Personal vocabulary is session-only in-memory LRU (zero disk persistence).

---

## 4. Target Hardware Specification

- **Device:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 17 / API 37)
- **Display Resolution:** $1260 \times 2800$ pixels ($420.0 \times 933.3$ dp)
- **Display Density:** 480 dpi (`scale = 3.0 px/dp`)
- **Active IME Service:** `com.aeris.keyboard/com.aeris.ime.service.AerisInputMethodService`

---

## 5. Latest Accepted Implementation

- DOWN-based key ownership: Release drift $<16$ dp cannot alter key selection (F2.1).
- $1.00\times$ stable keycap geometry: Eliminated $0.97\times$ press shrink/pop; instant `#353835` tonal response (F2.1).
- 6-key bottom row with vector emoji key and balanced 173dp spacebar (F2.4).
- Distributed 7-tool top rail with active typing prediction swap (F2.4).
- Dynamic suppression of secondary digit superscripts when Number Row is ON (F2.4).
- Optional native keypress sound default OFF, silent in secure editors (Phase 4C-5).

---

## 6. Latest Rejected Claims

- **F2.4 "100% PARITY" Claim:** Rejected by user. Dimensional range tolerance is not physical parity; empty tool shells/icons are not feature parity.
- **F2.3/F2.4 Averaged Geometry:** Averaging Gboard and SwiftKey produced an arbitrary middle geometry rejected physically by user.
- **Stable Centroid Hypothesis:** Proven false in F2.1; thumb release drift converted correct DOWN taps into neighbor errors.
- **100% Proper Name Generalization:** Proven false in Phase 7; unknown name generalization was only 6.70%.
- **100% Latin Preservation on 33k Hinglish Corpus:** Formally deprecated in Phase 7 due to oracle data leakage.

---

## 7. Next Gate & Mandatory Stop Rule

- **Next Gate:** Fast Track F2.5 verification report (`reports/keyboard_quality/FAST_TRACK_F2_5_REAL_IME_SURFACE_PARITY.md`).
- **MANDATORY STOP RULE:**
  - **DO NOT START STEP 10 (Competitive Typing Benchmark).**
  - **DO NOT START FINAL BENCHMARK.**
  - **DO NOT START PHASE 4D.**
