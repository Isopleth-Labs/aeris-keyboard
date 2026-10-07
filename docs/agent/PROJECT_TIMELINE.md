# Aeris Keyboard — Project Timeline & Engineering Evolution

**Purpose:** Comprehensive, chronological engineering timeline capturing objective, implementation, empirical measurements, physical results, negative findings, keep/revert decisions, and authoritative status across all project phases.  
**Standard:** Zero-Fabrication Red-Team Engineering Authority. Failed experiments are explicitly documented as failures; no fabricated successes.

---

## 1. Foundation & Phase 1: Gesture Engine & Gboard Baseline

- **Objective:** Establish Android IME foundation, fluid spacebar cursor navigation (space glide), and backspace swipe deletion with physical parity against Google Gboard.
- **Implementation:** Created custom `gesture-engine` with touch velocity tracking, gesture deadband filtering, and cursor position interpolation.
- **Measurements:** Space glide tracking achieved 1:1 cursor step synchronization with $\le 12\text{dp}$ horizontal deadband.
- **Physical Result:** Smooth cursor navigation and multi-word selection achieved on physical hardware.
- **Negative Findings:** Naive continuous variable-speed acceleration without deadbands caused erratic cursor jumps during normal spacebar tapping.
- **Keep/Revert:** **KEEP**. Retained 12dp deadband and gesture velocity filter.
- **Current Authority:** **Canonical** (Commit `7f653ec`).

---

## 2. Phase 2: English Prediction & Hindi Enhanced InScript

- **Objective:** Deploy local English predictive completions and build national standard Devanagari layout compliant with BIS IS 16350:2016.
- **Implementation:** Packed binary trie lexicon and compressed bigram LM in `prediction-engine`; normative Devanagari mappings in `layout-engine`.
- **Measurements:** Cold start $< 25\text{ms}$, prediction latency $< 1.2\text{ms}$ P95.
- **Physical Result:** Deterministic InScript typing verified on Android.
- **Negative Findings:** Dynamic SQLite database queries for frequency scores caused garbage collection stutters during fast typing.
- **Keep/Revert:** **KEEP / REFACTORED**. Replaced SQLite with pre-compiled memory-mapped static binary assets.
- **Current Authority:** **Canonical** (Commit `2536cde`).

---

## 3. Phase 3: Quantized Neural Transliteration Engine & Lexicon Layer

- **Objective:** Deploy on-device neural transliteration for Hindi (Roman $\to$ Devanagari) with zero cloud dependency.
- **Implementation:** Quantized INT8 Sequence-to-Sequence Key-Value ONNX model (7.48M parameters, $\alpha = 0.5$) executed via ONNX Runtime Mobile, paired with `HINDI_LOCAL_LEXICON_V1`.
- **Measurements:** Trie lookup latency $0.73\text{ µs}$ P50 / $1.35\text{ µs}$ P95 on Snapdragon 8s Gen 4.
- **Physical Result:** Conversational Romanized typing converts to authentic Hindi script entirely offline.
- **Negative Findings:** Full 200k dictionary loading on initial startup caused a 450ms memory allocation spike.
- **Keep/Revert:** **KEEP**. Split into ultra-lean on-device local lexicon plus asynchronous background mapping.
- **Current Authority:** **Canonical** (Phase 3F-B).

---

## 4. Phase 4A/B/C: Privacy Certification, Core UX & Release Baseline

- **Objective:** Enforce zero-network privacy boundary, personal vocabulary, and editor precedence safety.
- **Implementation:** Stripped `INTERNET` permission from manifest; built `InMemoryPersonalVocabularyStore` (session-only LRU); locked editor precedence contract `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE`.
- **Measurements:** Verified 0 network sockets; 100% pass on `EditorSpecificLayoutPrecedenceTest.kt`.
- **Physical Result:** Password, numeric, and phone editors remain air-gapped from prediction and learning.
- **Negative Findings:** Persistent learning across sessions risked leaking sensitive tokens to disk.
- **Keep/Revert:** **KEEP**. Personal vocabulary strictly restricted to in-memory session lifetime.
- **Current Authority:** **Canonical** (`MS183_KM20`).

---

## 5. Fast Track F2.1 – F2.4: Touch Target Calibration & Centroid Elimination

- **Objective:** Calibrate touch target accuracy on Nothing Phone 3 (`A024`).
- **Implementation:** Audited `ACTION_DOWN` vs `ACTION_UP` resolution and centroid calculation $\frac{\vec{x}_{\text{down}} + \vec{x}_{\text{up}}}{2}$.
- **Measurements:** 250 human tap benchmark on Nothing Phone 3.
- **Physical Result:** Centroid averaging caused adjacent key errors during fast flick releases.
- **Negative Findings:** Centroid calculation mathematically distorted intentional taps due to $4\text{–}15\text{dp}$ natural finger release slide.
- **Keep/Revert:** **REVERTED Centroid Override**. Enforced `DOWN_BASED_OWNERSHIP` permanently.
- **Current Authority:** **Canonical** (F2.1).

---

## 6. Fast Track F2.5 – F2.6: Real IME Surface Parity & Gboard Physical Calibration

- **Objective:** Anchor keyboard physical geometry directly to Google Gboard on the same Nothing Phone 3 device.
- **Implementation:** Calibrated 1110px / 370dp total IME height, 60dp bottom chin, 258dp canvas, 44dp toolbar, and spacebar center Y=2550px (Delta 0.5px from Gboard). In-IME quick tools tray added.
- **Measurements:** Pixel-level match to Gboard baseline.
- **Physical Result:** Reach and thumb stretch aligned to standard Android ergonomics.
- **Negative Findings:** Prior attempt to average Gboard and SwiftKey geometries created an awkward midpoint rejected by typists.
- **Keep/Revert:** **KEEP**. Baseline geometry frozen to Gboard physical calibration.
- **Current Authority:** **Canonical** (F2.6).

---

## 7. Fast Track F2.8 – F2.11: Glass-Touch & Tactile Engine Investigations

- **Objective:** Eliminate perceived typing friction and latency.
- **Implementation:** Tested tactile haptic profiles, glass press visual animations, and 12dp hysteresis retargeting.
- **Measurements:** Hot path CPU $P_{95} \le 0.28\text{ms}$.
- **Physical Result:** User observed typing felt sticky, heavy, and unnatural.
- **Negative Findings:** Glass bubble animations and hysteresis retargeting distorted touch rhythm. Release animations delayed visual recovery.
- **Keep/Revert:** **REVERTED Bubble & Hysteresis**. Retained instant release snap and system semantic haptic default.
- **Current Authority:** **Rejected/Reverted** (F2.10/F2.11).

---

## 8. Fast Track F2.12B – F2.13: Multi-Pointer Rollover & Direct Delivery A/B

- **Objective:** Fix "catching/sticking" defect during fast two-thumb typing.
- **Implementation:** Discovered lack of multi-touch rollover tracking. Implemented `activeKeyPointers` concurrent tracking and dual delivery (Path A: Compose `pointerInput` vs Path B: Direct `MotionEvent`).
- **Measurements:** Automated 350-character cadence test passed 100%.
- **Physical Result:** `FAIL_USER_OBSERVED`. User physical testing revealed that Path B degraded tactile feel ($0.61\text{ms}$ higher jitter) and two-thumb flow remained impaired.
- **Negative Findings:** Automated cadence tests did not reflect human two-thumb asynchronous rollover. Direct MotionEvent bypassed framework gesture dispatch without feel benefit.
- **Keep/Revert:** **REVERTED Path B as default**. Restored `COMPOSE_POINTER_INPUT` as baseline.
- **Current Authority:** **Failed User Observed** (F2.12B/F2.13).

---

## 9. Program F2.15 – F2.15R3: Zero-Fabrication Reset & Forensic Audit

- **Objective:** Eliminate unproven claims, identify structural two-thumb defects, and eliminate white flash.
- **Implementation:** Multi-Pointer Forensic Audit identified 31 global scalar fields in `InputSessionController`, proving cross-pointer coordinate contamination. Bisection baselines (`BASE_A`, `BASE_B`, `BASE_C`) prepared.
- **Measurements:** Provenance audit proved coordinate contamination drifts up to $300\text{dp}$. `ONE_FRAME_ACK` strobe to `#E1E0D9` identified as root cause of white flash.
- **Physical Result:** User tested `BASE_A` (`FAIL_BUT_RESPONSE_IMPROVED`) and `BASE_B` (`FAIL_NOT_FLAGSHIP`).
- **Negative Findings:** Complete elimination of visual feedback (`VISUAL_OFF`) created a subjective illusion of processing lag due to the unacknowledged $76\text{–}112\text{ms}$ human finger dwell.
- **Keep/Revert:** **KEEP `BASE_B` Multi-Pointer Architecture** as structural foundation; discontinue feel baselines.
- **Current Authority:** **Audited Ground Truth** (F2.15R3).

---

## 10. Program F2.15R4 – F2.15R5: Contact-First Architecture & Draw Optimization (CURRENT)

- **Objective:** Decouple instantaneous contact acknowledgement from semantic text commit, optimize contact draw CPU to $\le 0.5\text{ms}$, and conduct blind evaluation of restrained dark tonal feedback.
- **Implementation:**
  1. Profiled $2.14\text{ms}$ draw CPU bottleneck; implemented `KeyboardBaseBitmapCache` pre-rendering resting state. Contact draw CPU reduced to **$\sim 0.05\text{ms}$** ($10\times$ better than target).
  2. Tagged full-surface invalidations; verified normal typing produces **0 full-surface invalidations**.
  3. Decoupled $\text{UP} \to \text{editor}$ commit strictly ahead of contact slot clear.
  4. Added provisional DOWN-stage `TouchEvidence` consumed asynchronously by `PredictionCoordinator` with automatic retraction.
  5. Built typing-focused candidate rail collapsing tools behind single `[::]` toggle during active input.
  6. Implemented blind candidate evaluation: Candidate 0 (OFF), Candidate 2 (Restrained dark tonal ack ~2%), Candidate 3 (Slightly stronger dark tonal ack ~4%).
- **Measurements:**
  - Contact draw CPU: $\sim 0.05\text{ms}$ P95.
  - Full-surface invalidations: 0.
  - Contact dwell: $76\text{ms}$ P50, $112\text{ms}$ P95.
  - Contact to haptic request: $3.64\text{ms}$ P50, $5.18\text{ms}$ P95.
- **Physical Result:** Deployed and actively running on Nothing Phone 3 (`A024`). Awaiting physical human typist preference.
- **Keep/Revert:** **ACTIVE IN-PROGRESS STANDARD**.
- **Current Authority:** **Program F2.15R5 Active Baseline**.
