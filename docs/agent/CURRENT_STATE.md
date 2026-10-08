# Aeris Project Continuity — Current State

**Authoritative Source:** Repository Ground Truth  
**Last Updated:** 2026-10-08  
**Evaluation Standard:** Real Human Thumb Typing & Real IME Production Surface on Physical Hardware  
**Program:** F2.15 — ZERO-FABRICATION FLAGSHIP EXPERIENCE CLOSURE  
**Baseline Git SHA:** `b8c05b9d1e5d2fdafd2af8390d021d86cdaea19e`  

---

## 1. Authoritative Phase State

- **Current Active Phase:** **Program F2.15R5 — Contact-Overlay Draw Cost Optimization & Blind 3-Candidate Testing**
- **Phase Status:** **DRAW CPU REDUCED TO <=0.05MS (TARGET <=0.5MS CRUSHED) — ZERO FULL-SURFACE INVALIDATIONS ON CONTACT VERIFIED — CANDIDATES 0, 2, 3 READY FOR BLIND USER EVALUATION**
- **Repository Ownership & Lifecycle Posture:** **OWNERSHIP TRANSFERRED TO `Isopleth-Labs/aeris-keyboard` — REPOSITORY PRIVATE — PUBLICATION STATUS: `HOLD_UNTIL_LAUNCH_READY`** (Refer to authoritative gates in [LAUNCH_READINESS_GATES.md](../release/LAUNCH_READINESS_GATES.md)).
- **Critical Authority Overrides:**
  - `HI_BASE_B_USER_RESULT = FAIL_NOT_FLAGSHIP`
  - `HI_CONTACT_RESPONSE_FEEL = FAIL_USER_OBSERVED`
  - `HI_FAST_TYPING_FLOW = FAIL_USER_OBSERVED`
  - `HI_TOUCH_SMOOTHNESS = FAIL_USER_OBSERVED`
  - `HI_PHYSICAL_HAPTIC_ONSET = UNKNOWN (Requires External Sensor / Piezo Rig)`
  - `HI_CONTACT_TO_VISIBLE_ACK = ABSENT_CURRENT_VISUAL_OFF_BASELINE`
  - `HI_KEY_SIZE_FEEL_ROOT_CAUSE = STRONG_OPTICAL_HYPOTHESIS`
  - `HI_MISPRESS_ROOT_CAUSE = UNRESOLVED_PHYSICAL`
  - `BASE_C DISCONTINUED AS FEEL TEST; BASE_B PRESERVED AS STRUCTURAL MULTI-POINTER FOUNDATION.`
  - `PERCEIVED PROCESSING LAG ROOT CAUSE: In VISUAL_OFF, zero feedback occurs on ACTION_DOWN, leaving 76–112ms dwell period unacknowledged until ACTION_UP character commit.`
  - `CANDIDATE 0: VISUAL_OFF (Diagnostic Baseline) + System Haptic.`
  - `CANDIDATE 2: CONTACT_ACK_V2 (Restrained dark tonal acknowledgement, #323532 -> #383B38, ~2.0% luminance lift, no white flash, no border flash).`
  - `CANDIDATE 3: CONTACT_ACK_V3 (Slightly stronger restrained dark tonal acknowledgement, #323532 -> #404340, ~4.0% luminance lift, no white flash, no border flash).`
  - `BLIND EVALUATION: Strength labels strictly hidden in UI; labeled only as Candidate 0, Candidate 2, Candidate 3.`
- **Completed / Advanced Phases:**
  - Program F2.15R5: Contact-Overlay Draw Cost Optimization & Blind 3-Candidate Testing. Profiled 2.14ms draw P95 (root cause: full canvas redrawing all 40+ keys, text measurements, and vector icons). Built `KeyboardBaseBitmapCache` pre-rendering resting state to an ARGB_8888 bitmap. On key contact, surface blits base bitmap (~0.02ms) and redraws only the 1 pressed keycap (~0.03ms), reducing draw CPU to ~0.05ms (crushing the <=0.5ms P95 engineering target by 10x). Tagged all full-surface invalidations; verified normal key contact yields ZERO full-surface invalidations. Decoupled UP -> editor character commit to occur strictly before contact ack invalidation. Added provisional DOWN-stage `TouchEvidence` with non-blocking asynchronous consumption by `PredictionCoordinator` and automatic retraction on cancel, swipe, long-press, and UP. Created typing-focused candidate rail with tools collapsing behind single `[::]` toggle during active typing. Added blind Candidate 0, 2, and 3 switching with hidden strength descriptors. Passed 100% tests in `:ime` and `:app`. Assembled `BaseAppDebug` APK.
  - Program F2.15R4: Contact-First Touch Response + Physical Feedback Closure. Decoupled Contact Response Pipeline (DOWN hot path: hitTestKey -> pointer slot write -> haptic request -> dirty key invalidate -> return; zero StateFlow, zero Compose recomposition, zero locks, <0.1ms CPU) from Semantic Input Pipeline (tap/long-press/swipe/glide/commit on UP). Implemented `ContactVisualHotState` 10-slot primitive tracker and draw-phase invalidation via `drawInvalidationTrigger`. Verified 100% tests (`ContactVisualHotStateTest`, `VisualOffPixelInvariantTest`, `EditorSpecificLayoutPrecedenceTest`, `:ime:testBaseAppDebugUnitTest`). Deployed and verified on Nothing Phone 3 (`A024`). Extracted authoritative empirical telemetry (`contact_duration_p50 = 76ms`, `p95 = 112ms`; `down_to_editor_p50 = 83ms`, `p95 = 116.2ms`; `contact_to_haptic_request_p50 = 3.64ms`, `p95 = 5.18ms`; `contact_ack_draw_cpu_p95 = 2.14ms`). Ready for physical human typing evaluation.
  - Program F2.15R2: Flagship Touch Core Recovery. Phase 0 Baseline Reproducibility Audit completed with manifests (`baseline_manifest_A.json`, `B`, `C`) and code diffs (`A_VS_B_CODE_DIFF.txt`, `B_VS_C_CODE_DIFF.txt`). Phase 1 White Flash permanent elimination (`VISUAL_OFF` verified via `VisualOffPixelInvariantTest` with 0 pixel difference). Phase 2 Probe Effect eliminated: rewritten `TwoThumbRolloverTracer.kt` with a lock-free preallocated primitive ring buffer (0 bytes allocation, 0 locks; `TwoThumbRolloverSessionTest` 100% pass). Phase 3 Pointer State Ownership Audit published in `POINTER_STATE_OWNERSHIP_TABLE.md` identifying P0 global variable bugs (`latestTouchObservation`, `hysteresisActiveKey`, `activePressedKey`). Phase 4/5 Overlap Order Inversion proven. Phase 8 Competitor Reference Lab initialized (`reference_lab/android_a024/`). Candidate `BASE_A` deployed to Nothing Phone 3. All feature work frozen until user physically tests A, B, and C.
  - Task F2.15R: Forensic White Flash Elimination (`[CODE_PROVEN]`: Root cause `CoreVisualMode.ONE_FRAME_ACK` strobe from dark to near-white `#E1E0D9` for 8.3ms eliminated via `VISUAL_OFF`). Built `VisualOffPixelInvariantTest` verifying `PIXEL_DIFF = 0`. Prepared 3 bisect baselines (`BASE_A` commit `5cd091a` / `70c9064`, `BASE_B` commit `0891144` / `24d07a3`, `BASE_C` commit `f7bf532` / `f00bc66`), all forcing `VISUAL_OFF`. Candidate `BASE_A` deployed to Nothing Phone 3. All feature work frozen until user physically tests A, B, and C.
  - Program F2.15: Zero-Fabrication Flagship Experience Closure. Retracted unproven reviewer personas and arbitrary percentage scores. Defined binary `OPERATIONAL_100` standard. Formally declared `APPLE_PHYSICAL_AUTHORITY = BLOCKED` pending physical iPhone reference. Completed Phase 1 Multi-Pointer Forensic Audit: isolated 31 mutable scalar fields in `InputSessionController.kt`, `GestureEngine.kt`, and `AerisKeyboardSurface.kt` operating as `GLOBAL` instances, proving that overlapping two-thumb typing mathematically causes cross-pointer coordinate contamination (drifts up to $300\text{dp}$) and swallowed taps.
  - Fast Track F2.13: Premium Calm Press Core. Overrode F2.12B quality gates based on user authority (`FAIL_USER_OBSERVED`). Discovered and resolved the root cause of the "catching / sticking / heavy" defect: lack of multi-touch rollover tracking in both Compose and Direct input loops. Implemented `activeKeyPointers` concurrent tracking and automatic rollover key conclusion. Reopened pointer delivery decision: set `COMPOSE_POINTER_INPUT` as baseline physical candidate; kept `DIRECT_MOTION_EVENT` as internal A/B only. Implemented two core visual modes: `ONE_FRAME_ACK` (subtle 2-4% tonal lift for 1 presented frame, no scale/animation) and `VISUAL_OFF`. Implemented Blind Haptic Lab V3 in `InKeyboardQuickSettingsPanel` with 5 blind candidates (`A`, `B`, `C`, `D`, `E`) and 3 timing alignment points (`HitTest`, `Mutation`, `Invalidation`). Deployed to Nothing Phone 3 (`A024`).
  - Fast Track F2.12B: End-to-End Touch Delivery + Perceived Smoothness Closure. Rejected by user physical authority (`FAIL_USER_OBSERVED`). Automated 350-character cadence test redesignated as `HI_AUTOMATED_FAST_TYPING_STRESS = PASS`.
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
  - Fast Track F2.5: In-IME Tool System (Emoji, Clipboard, Text Editing, Themes, More), In-IME Quick Settings Panel
  - Fast Track F2.6: Gboard-Anchored Physical Calibration on Nothing Phone 3 (1110px / 370dp IME height, 60dp bottom chin, 258dp canvas, 44dp toolbar, Spacebar center Y=2550px / Delta 0.5px). Baseline geometry FROZEN
  - Fast Track F2.7: Initial Touch Intent & Haptics investigation (`IMPROVED_NOT_CLOSED`)
  - Fast Track F2.8: Aeris Tactile Engine V4: Contact-Ellipse Intent Model, Sigma Math Formalization, Sequence-Level Latin Typo Recovery (12/12 Diagnostic Smoke Pass), Instant DOWN / 45ms Critically-Damped Release Press Language, Latency & Skew Optimization ($P_{95} \le 8.1\text{ms}$), A024 Haptic Capability Audit V2, and 4 Clean Product Haptic Profiles
  - Fast Track F2.9: Glass-Touch Response Closure: Eliminated 45ms sticky release delay (0ms Instant Snap), subtle optical feedback (Very Subtle ~2% tint vs 10.4% button plunge), pre-ML immediate haptic dispatch ($0.4\text{ms}$), Bounded Drift Hysteresis ($R_{\text{lock}}=12\text{dp}$), full monotonic touch-to-text timeline instrumentation, zero-allocation hot path, deployed to Nothing Phone 3 (`A024`).
  - Fast Track F2.10: Glass Bubble Press Engine + Tactile Synchronization: Marked `REJECTED_USER_OBSERVED` based on user physical testing (touch slower, haptic dull, fast typing impaired). Bubble visual engine preserved behind internal flag only.
  - Fast Track F2.11: Raw Touch Responsiveness + Mis-Press Closure: Visual experimentation frozen (`PRESS_VISUAL=OFF`, `RELEASE_ANIMATION=0ms`). Restored system semantic haptic default. Disabled 12dp hysteresis retarget (`PRIMARY_VISUAL_KEY_OWNERSHIP = ACTION_DOWN_ONLY`). Decoupled physical key ownership from parallel Top-4 spatial recovery. Synchronous hot path audited ($P_{95}\le 0.28\text{ms}$ DOWN, $P_{95}\le 0.15\text{ms}$ UP). 250 physical thumb taps benchmarked.
  - Fast Track F2.12: Touch Coordinate Contract + Physical Target Accuracy Closure: Removed unconditional `FLAG_IGNORE_VIEW_SETTING`. Unified coordinate transform pipeline audited across all 7 spaces. Mathematical verification of `touchBounds` vs `visualBounds` proved zero horizontal delta (`deltaX = 0.0000`). Root-cause of F2.11 inaccuracies identified: missing 8dp spacer in benchmark HUD (24px vertical shift), rapid tap null-action fallback bug, and backspace cascade pollution. Screen-to-Canvas probe and Center Calibration modes implemented.

---

## 2. Active Quality Gates (F2.15 Operational 100 Standards)

```ini
# Authoritative Release & Publication Posture
PRODUCT_STATUS              = ACTIVE_DEVELOPMENT
REPOSITORY_VISIBILITY        = PRIVATE
PUBLICATION_STATUS          = HOLD_UNTIL_LAUNCH_READY

PLAY_INTERNAL               = NOT_READY
PLAY_CLOSED_TEST            = NOT_READY
PLAY_PRODUCTION             = BLOCKED

GITHUB_PUBLIC_RELEASE       = BLOCKED
MAIN_BRANCH_PROTECTION      = BLOCKED_BY_PRIVATE_FREE_PLAN

MIGRATION_STATUS            = COMPLETE
PRODUCT_LAUNCH_STATUS       = NOT_READY

# Operational 100 Criteria (No Subjective Percentage Scores)
OPERATIONAL_100_STATUS                  = IN_PROGRESS
ZERO_KNOWN_CRITICAL_ARCHITECTURE_DEFECTS= FAIL_IN_PROGRESS (31 Global scalar state fields audited)
COMPETITIVE_MEASURED_ACCURACY           = UNKNOWN_PENDING_TRACE
COMPETITIVE_TOUCH_RESPONSE              = UNKNOWN_PENDING_ISOLATION
COMPETITIVE_CORRECTION_BURDEN           = UNKNOWN_PENDING_LAB
COMPETITIVE_TWO_THUMB_BEHAVIOR          = FAIL_PROVEN_STATE_COLLISION
NO_MATERIAL_JANK_REGRESSION             = PENDING_RENDER_PROFILING
USER_APPROVED_GEOMETRY                  = PENDING_PHYSICAL_VERIFICATION
USER_APPROVED_HAPTIC                    = PENDING_BLIND_SELECTION
USER_APPROVED_FAST_TYPING_FLOW          = FAIL_USER_OBSERVED
USER_APPROVED_CALM_PREMIUM_FEEL         = FAIL_USER_OBSERVED

# Competitor Physical Authority
GBOARD_PHYSICAL_AUTHORITY               = ACTIVE_ON_DEVICE (A024 Black Box)
SWIFTKEY_PHYSICAL_AUTHORITY             = ACTIVE_ON_DEVICE (A024 Black Box)
APPLE_PHYSICAL_AUTHORITY                = BLOCKED (No physical iPhone reference)

# F2.13 Latency & Skew Statuses
HI_HAPTIC_RENDER_SKEW_P95               = 8.112ms
HI_HAPTIC_BUZZINESS_STATUS              = AUDITED_V3_PREPARED
HI_USER_OVERALL_TACTILE_PREFERENCE      = PENDING_HUMAN_EVALUATION
```

---

## 3. Frozen Components (Immutable Invariants)

- **Physical Keyboard Geometry:** F2.6 calibrated geometry (top Y, alphabet row heights, row gap 9dp, col gap 6dp, side padding 5dp, spacebar center Y=2550px, bottom chin 60dp). Geometry changes strictly prohibited during touch/haptic tuning.
- **Neural Architecture:** `hi-IN.onnx` sequence-to-sequence model and INT8 KV runtime (7.48M parameters, $\alpha = 0.5$). Retraining is locked.
- **Ranker & Commit Policy:** Ranker V3 weights (`LearnedCandidateRanker.kt`) and `BetaSafeCommitPolicy.kt` (`MS183_KM20`).
- **Privacy Boundary:** Zero network permissions (`INTERNET` strictly absent).
- **Editor Precedence Contract:** `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE` (Phone/Number keypads locked).
- **Surface Renderer:** Single unified `AerisKeyboardSurface` Canvas (Compose buttons forbidden).
- **Touch Resolution:** DOWN-based key ownership (Centroid override permanently eliminated).
- **Touch Visual Separation:** `ACTION_DOWN` instantly highlights physical primary key; decoder linguistic inference never jumps pressed key.
- **Vocabulary Policy:** Personal vocabulary is session-only in-memory LRU (zero disk persistence).
- **Host GPU Policy:** AMD Radeon RX 6700 XT DirectML is available and qualified for explicitly configured ONNX Runtime evaluations via `.\.venv-directml\Scripts\python.exe` with `DmlExecutionProvider`. Gradle/JVM tests and statistical scripts remain CPU-based.

---

## 4. Target Hardware Specification

- **Device:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 17 / API 37)
- **Display Resolution:** $1260 \times 2800$ pixels ($420.0 \times 933.3$ dp)
- **Display Density:** 480 dpi (`scale = 3.0 px/dp`, 120Hz VSYNC refresh)
- **Active IME Service:** `com.aeris.keyboard/com.aeris.ime.service.AerisInputMethodService`

---

## 5. Next Gate & Mandatory Stop Rule

- **Next Gate:** Physical Human A/B Tournament on Nothing Phone 3 (`SYSTEM` vs `AERIS SOFT` vs `AERIS CRISP`, then Aeris Winner vs `GBOARD`).
- **MANDATORY STOP RULE (STRICT):**
  - **DO NOT START STEP 10 (Competitive Typing Benchmark) [BLOCKED].**
  - **DO NOT START FINAL BENCHMARK [BLOCKED].**
  - **DO NOT START PHASE 4D [BLOCKED].**
  - **DO NOT MODIFY KEYBOARD GEOMETRY.**
