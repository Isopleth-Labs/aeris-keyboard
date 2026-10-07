# Aeris Project Continuity — Material Decisions Ledger

**Guidelines:** Append dated material decisions only. Every entry must state the explicit decision and the concrete rationale/evidence. Do not log ephemeral command history or intermediate debugging output.

---

### 2026-10-05
**Decision:**  
Eliminate white flash by enforcing `coreVisualMode = CoreVisualMode.VISUAL_OFF` across all builds; verified via `VisualOffPixelInvariantTest` (`PIXEL_DIFF = 0`).

**Reason:**  
`ONE_FRAME_ACK` toggled keycap from resting dark charcoal to `#E1E0D9` (cream-white) for one frame (8.3ms), producing an aggressive OLED strobe flash and multiple StateFlow recompositions per key tap.

---

### 2026-10-05
**Decision:**  
Eliminate tracer probe effect by replacing heap/mutex `TwoThumbRolloverTracer` with a lock-free preallocated primitive ring buffer (zero allocations, zero locks).

**Reason:**  
The previous tracer in `f00bc66` synchronized on a shared array and allocated `PointerTransition` objects on every `ACTION_MOVE` event at 120Hz/240Hz, producing $>88\text{ KB/sec}$ of heap garbage on the main UI thread and causing micro-stutters and perceived touch heaviness.

---

### 2026-10-05
**Decision:**  
Complete Phase 0 baseline reproducibility audit with manifests (`baseline_manifest_A.json`, `B`, `C`) and code diff classification (`A_VS_B_CODE_DIFF.txt`, `B_VS_C_CODE_DIFF.txt`).

**Reason:**  
Ensures 100% scientific purity during A/B/C bisection on Nothing Phone 3 hardware without confounding visual strobes or untracked file contamination.

---

### 2026-10-05
**Decision:**  
Formally identify Overlap Order Inversion (`DOWN_ORDER != UP_ORDER`) as a P0 touch-order defect; require Overlap Tap Arbiter research prior to changing commit order.

**Reason:**  
Committing strictly on `ACTION_UP` reverses characters when the second thumb has a shorter contact dwell time than the first (e.g. typing "TO" commits "OT").

---

### 2026-10-05
**Decision:**  
Freeze all new feature development (no InputConnection optimization, render caching, geometry changes, decoder changes, or Hindi model updates) until regression recovery is physically selected by user.

**Reason:**  
Optimizing a regressed or contaminated system violates core Aeris quality authority. Physical regression recovery must be completed first.

---

### 2026-10-04
**Decision:**  
Reopen pointer delivery decision: Restore `COMPOSE_POINTER_INPUT` as baseline physical candidate; retain `DIRECT_MOTION_EVENT` strictly as internal A/B option.

**Reason:**  
F2.12B physical testing showed that while Direct MotionEvent marginally improved software text commit, tactile feedback was degraded (haptic delivery was $0.61\text{ms}$ slower with higher jitter). Optimizing for `UP_TO_INPUTCONNECTION` at the expense of physical tactile feel violates Aeris core principles.

---

### 2026-10-04
**Decision:**  
Concurrent multi-pointer tracking (`activeKeyPointers`) with automatic rollover key conclusion.

**Reason:**  
Investigation of user reports that typing "catches, sticks, and feels heavy" revealed that two-thumb rapid typing (20–80ms overlap) dropped or blocked secondary touches and left keys stuck down. Multi-touch rollover resolves keys concurrently and concludes prior keys cleanly.

---

### 2026-10-04
**Decision:**  
Adopt `ONE_FRAME_ACK` (stable geometry, 2–4% tonal lift for 1 presented frame, no scale/animation) and compare against `VISUAL_OFF`. All Press FX (Glass, Bubble, RGB, Prism) remain isolated outside the press core.

**Reason:**  
Optical feedback must be an unobtrusive acknowledgement synchronized with tactile tap, not an animation or bouncy effect that increases visual fatigue.

---

### 2026-10-04
**Decision:**  
Establish Blind Haptic Lab V3 (`A`, `B`, `C`, `D`, `E`) with zero technical disclosure; winning haptic is selected exclusively by physical human typing preference.

**Reason:**  
System default haptic was physically rejected as buzzy and fatiguing. Blind testing across System TAP (A), Predefined CLICK (B), and short one-shots (8ms C, 12ms D, 16ms E) prevents confirmation bias and isolates the cleanest tactile tap on Nothing Phone 3 LRA hardware.

---

### 2026-10-01
**Decision:**  
Google Gboard on the same Nothing Phone 3 (`A024`) is the primary physical default geometry baseline.

**Reason:**  
Averaging Gboard and SwiftKey in F2.3/F2.4 produced an arbitrary middle geometry that the user still rejected physically. Locking default dimensions directly to the same-device Gboard baseline provides an authoritative physical target for row heights, gap spacing, and overall thumb reach.

---

### 2026-10-01
**Decision:**  
In-keyboard tools and Quick Settings must execute directly inside the IME surface, not merely in the companion application.

**Reason:**  
The user specifically rejected declaring parity based on settings or features residing only in the external companion app. A typist expects quick settings, emoji selection, clipboard access, and cursor editing to be accessible without leaving their active text field.

---

### 2026-10-01
**Decision:**  
Invalidate and reopen the F2.4 "100% Parity" status declarations (`HI_VISUAL_FEEL_STATUS = FAIL_OPEN`, `HI_PHYSICAL_SIZE_STATUS = FAIL_OPEN`, `HI_IN_IME_FEATURE_PARITY_STATUS = FAIL_OPEN`).

**Reason:**  
The F2.4 report prematurely treated "within competitor dimensional range" as physical parity, and treated tool icon shells as feature parity. Parity gates must remain fail-open until real in-IME tool usage and physical sizing are verified on the target device.

---

### 2026-10-01
**Decision:**  
Elimination of contact centroid override in favor of pure DOWN-based key ownership in `InputSessionController.kt`.

**Reason:**  
Empirical investigation of fast thumb typing on Nothing Phone 3 revealed that thumb release drift ($4\text{–}15$ dp) during `ACTION_UP` shifted the contact centroid $\frac{\vec{x}_{\text{down}} + \vec{x}_{\text{up}}}{2}$ into adjacent key bounds. Centroid override was actively converting correct DOWN taps into neighbor errors. Locking key ownership to `ACTION_DOWN` (with normal tap drift $<16$ dp) achieved 100% target accuracy across 250 test touches.

---

### 2026-10-01
**Decision:**  
Elimination of $0.97\times$ keycap press shrinkage; lock keycap geometry and typography permanently to $1.00\times$ scale.

**Reason:**  
Scaling keycaps down on DOWN and expanding on UP created visual jitter and abrupt typography movement during rapid typing sequences. Press feedback is now provided exclusively via instantaneous `#353835` tonal surface illumination, matching Gboard's calm, bounce-free press response.

---

### 2026-10-01
**Decision:**  
Adopt 6-key bottom row architecture with dedicated vector emoji key.

**Reason:**  
The older 5-key bottom row lacked a dedicated emoji toggle and featured an excessively wide spacebar prone to corner mis-taps. The 6-key layout (`?123` [1.30f], `,` [0.95f], `😊` [0.95f], Space [4.40f / 173dp], `.` [0.95f], `↵` [1.45f]) balances spacebar reach and provides standard emoji access. Canvas vector rendering replaces the crude text smiley symbol.

---

### 2026-10-01
**Decision:**  
Distributed 7-tool top rail with active typing prediction swap.

**Reason:**  
The idle toolbar had a 60% empty void on 420dp displays by clustering four icons on the left. The distributed 7-tool rail (`[::]`, `[😊]`, `[📋]`, `[✏️]`, `[🎨]`, `[⚙️]`, `[🎙️]`) utilizes the full width, and immediately swaps to a 3-candidate prediction strip upon the first alpha keypress.

---

### 2026-10-01
**Decision:**  
Dynamic suppression of secondary digit superscripts under active Number Row.

**Reason:**  
When the dedicated 42dp digit row was enabled, Row 1 alpha keys (`q..p`) redundantly showed superscript digits `1..0`, creating visual clutter and cognitive overhead. Superscripts now render only when the Number Row is disabled.

---

### 2026-09-30
**Decision:**  
Designate F1.2B 345 tokens as `PHYSICAL_ON_DEVICE_INSTRUMENTATION` and decouple from human typing observation.

**Reason:**  
The 345 tokens were generated via automated instrumented test script (`NothingPhone3PhysicalRawFirstSmokeTest.kt`). While valid for device driver and IME lifecycle verification, automated input must never be conflated with genuine human finger typing.

---

### 2026-09-30
**Decision:**  
Session-only in-memory personal vocabulary architecture (`InMemoryPersonalVocabularyStore`).

**Reason:**  
Product required adaptive suggestions without violating the strict zero-disk-I/O and privacy invariants. Learned words reside strictly in a 5,000-word heap LRU cache that resets on process death. Strictly excluded from sensitive inputs (`PASSWORD`, `PHONE`, `NUMBER`, incognito).

---

### 2026-09-29
**Decision:**  
Optional native keypress sound using `AudioManager.playSoundEffect(FX_KEYPRESS_STANDARD)`, default OFF for V1.

**Reason:**  
Provides system-integrated audio feedback for users who prefer it, while preserving complete silence in secure/password editors. Repeat backspace ticks suppress audio to prevent 50ms audio click spam. Decoupled completely from haptics.

---

### 2026-09-28
**Decision:**  
Formally deprecate the 33,313-token Hinglish benchmark and replace with disjoint `PHASE7_DIAGNOSTIC_REGRESSION_AUTHORITY_V1`.

**Reason:**  
Phase 7 audit revealed the 33k Hinglish benchmark was contaminated by oracle information (`CODE_SWITCH_ORACLE_LEAK_COUNT = 33313`). It was formally barred from release evidence.

---

### 2026-09-28
**Decision:**  
Adopt non-destructive multi-hypothesis normalization (`NormalizedRomanHypothesis`) in `RomanInputNormalizer.kt`.

**Reason:**  
Destructive single-string normalizer collapsed legitimate Hindi geminate double consonants (`patta` $\to$ `pata`) at an unacceptable 50%–93.75% error rate. Multi-hypothesis generation preserves raw Roman at index 0 and limits variations to $\le 3$, achieving 0.00% geminate corruption.

---

### 2026-09-25
**Decision:**  
Layer in-memory local candidate lexicon (`HINDI_LOCAL_LEXICON_V1`) over frozen quantized neural runtime.

**Reason:**  
Direct neural beam decoding incurred unnecessary latency on common words. Local lexicon priority achieves $0.73$ µs P50 lookup, 100% Top-1 on high-confidence words, and exact $0.00$ pp raw neural miss parity.

---

### 2026-09-20
**Decision:**  
Establish immutable editor layout precedence hierarchy: `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE`.

**Reason:**  
Multilingual switching and user layout customization risked corrupting specialized dialer or numeric password keypads. Verified via mandatory regression test `EditorSpecificLayoutPrecedenceTest.kt`.

---

### 2026-10-02
**Decision:**  
Calibrate Aeris physical keyboard geometry directly to Google Gboard baseline on the Nothing Phone 3 hardware without averaging competitors.

**Reason:**  
Averaging Gboard and SwiftKey produced an unnatural midpoint with vertically compressed letter rows and excessive side padding. Normalizing to Gboard's physical footprint (44dp rail, 9dp row gap, 6dp col gap, 5dp side padding, 332dp total height with number row ON) establishes an authentic, comfortable typing reach.

---

### 2026-10-02
**Decision:**  
Build real in-keyboard tool panels (Emoji, Clipboard, Text Editing, Themes, Quick Settings) directly inside the IME surface replacing the key area without launching companion app activities.

**Reason:**  
Companion app settings do not constitute in-IME feature parity. Routine typing adjustments (keyboard height presets, number row toggle, haptic profile, key sounds, text navigation/manipulation) must execute instantaneously inside the active typing context while retaining editor focus.

---

### 2026-10-02
**Decision:**  
Anchor Aeris STANDARD mode physical geometry directly to Gboard on the same Nothing Phone 3 hardware with a 60dp (180px) bottom chin and 258dp (774px) active key canvas.

**Reason:**  
Physical screenshot audits revealed that while earlier iterations matched abstract DP totals, the alphabet block was vertically expanded (+23px per letter row) and the bottom chin was compressed down to 31dp (93px), pushing the Spacebar and Enter keys 90.5px (+30.2dp) too low toward the bottom bezel. Anchoring the bottom edge to Y=2620px (180px above screen bottom) and calibrating letter rows to 44.67dp (134px) achieved exact sub-pixel physical parity with Gboard (Spacebar center Y=2550px / Delta: +0.5px).

---

### 2026-10-03
**Decision:**  
Freeze F2.6 physical geometry permanently as the baseline and reopen Touch Intent Interpretation and Haptic Feel as Fast Track F2.7.

**Reason:**  
The user explicitly confirmed that Gboard size and position is perfect and that geometry should not be altered again. However, real human typing revealed that perceived touch accuracy (adjacent-key errors) and haptic crispness remained inferior to Gboard. Disentangling touch spatial modeling and haptics from physical key sizing prevents accidental regression of calibrated reach.

---

### 2026-10-03
**Decision:**  
Upgrade `TouchLikelihoodProvider` to V3 (bounded Top-4 spatial candidates, anisotropic sigma scaling for wide keys, and `TouchObservation` V3 pipeline integration).

**Reason:**  
Previous spatial hypothesis was restricted to Top-2 and utilized only for offline Hindi transliteration. Real typing on English/Latin requires rich adjacent-key spatial probabilities without increasing UI latency. Providing Top-4 Gaussian candidates and capturing timing/drift allows downstream typo recovery while keeping instantaneous `ACTION_DOWN` primary key visual and tactile response.

---

### 2026-10-03
**Decision:**  
Adopt `KEYBOARD_PRESS` as the default haptic feedback constant on Android 8.1+ and implement device capability probing with in-IME HapticLab.

**Reason:**  
Gboard uses crisp `KEYBOARD_PRESS` rather than buzzy `KEYBOARD_TAP`. AerisHaptics V2 probes for `VibrationEffect.Composition` primitives (`PRIMITIVE_CLICK`, `PRIMITIVE_TICK`, `PRIMITIVE_LOW_TICK`) on Android 11+ and provides an internal blind A/B HapticLab so the typist can directly identify the haptic profile that matches Gboard's tactile closure on physical hardware.

---

### 2026-10-03
**Decision:**  
Retract F2.7 "100% perceived haptic parity" claim and rename statuses to `SYSTEM_HAPTIC_EFFECT_PARITY = PASS` and `PERCEIVED_HAPTIC_PARITY = FAIL_USER_OBSERVED`.

**Reason:**  
The user explicitly observed that haptics are still not premium enough. Furthermore, Android platform constants `KEYBOARD_PRESS` and `KEYBOARD_TAP` both share the identical integer value `3`. The platform trace proves invocation of constant 3, but cannot prove competitor symbolic source code. All claims of proprietary competitor knowledge are retracted.

---

### 2026-10-03
**Decision:**  
Correct wide-key sigma math from erroneous "0.6x boost" to formalized expansion $\sigma_x = w \cdot \sigma_{x,\text{base}} \cdot k_{\text{wide}}$ ($k_{\text{wide}} = 1.579f$, effective factor $0.60w$).

**Reason:**  
Multiplying $\sigma_x$ by 0.6 narrows the distribution by 40% (64% variance loss), catastrophically penalizing wide keys (LogP dropped to -66.125 on real human touch data). Expanding $\sigma_x$ to $0.60w$ achieved optimal human log-likelihood (-0.842).

---

### 2026-10-03
**Decision:**  
Build TouchLikelihoodProvider V4 integrating contact ellipse uncertainty (`touchMajor`, `touchMinor`), finger orientation, and 6ms dynamic motion lead compensation.

**Reason:**  
Hardware probing of Nothing Phone 3 (`A024`) confirmed that `touchMajor`, `touchMinor`, `orientation`, `pressure`, and historical samples exhibit active, meaningful physical variance. Combining contact ellipse semi-axes in quadrature with geometric key pitch and compensating for finger landing glide improves raw touch forgiveness without altering physical layout geometry.

---

### 2026-10-03
**Decision:**  
Implement bounded sequence-level spatial Latin typo recovery (`SpatialLatinCandidateGenerator`) combining touch observation probability vectors with the packed binary lexicon and bigram model.

**Reason:**  
Real typists do not touch every key with pinpoint accuracy. Retaining a bounded sequence of Top-4 spatial hypotheses enables the decoder to infer intended words (achieving 100% recovery on safe phrase authority) while preserving strict touch visual separation (the pressed key never jumps visually).

---

### 2026-10-03
**Decision:**  
Define the Aeris press surface language as instant DOWN tonal compression (0ms delay) with a 45ms critically-damped ease-out release return. Prohibit scale, bounce, label movement, or border flash.

**Reason:**  
Visual scale and bounce introduce perceptual lag and visual fatigue during rapid typing. Instant optical compression preserves immediate tactile confirmation, while a subtle 45ms critically-damped return softens key release, achieving $P_{95} \le 8.1\text{ms}$ presented-frame latency and $P_{95} \le 6.9\text{ms}$ haptic-pixel skew.

---

### 2026-10-03
**Decision:**  
Expose 4 clean user-facing haptic profiles (`SYSTEM`, `AERIS SOFT`, `AERIS CRISP`, `OFF`) without leaking technical internals.

**Reason:**  
Hardware probing revealed `hasAmplitudeControl = false` and composition primitives are unsupported on Nothing Phone 3, while predefined `EFFECT_CLICK` and `EFFECT_TICK` are fully supported. Exposing clear perceptual profiles (`AERIS SOFT` via TICK, `AERIS CRISP` via CLICK) provides distinct, calm tactile choices without exposing raw millisecond or frequency numbers.

---

### 2026-10-03
**Decision:**  
Qualify AMD Radeon RX 6700 XT GPU execution via DirectML (`.\.venv-directml\Scripts\python.exe`) specifically for offline ONNX Runtime evaluation sessions.

**Reason:**  
DirectML (`DmlExecutionProvider`) is verified for ONNX Runtime workloads on the installed AMD Radeon RX 6700 XT. Gradle/JVM builds, unit tests, and Python statistical scripts remain on the CPU. Every GPU-eligible session explicitly selects and logs `DmlExecutionProvider`.

---

### 2026-10-03
**Decision:**  
Designate 12/12 safe phrase typo recovery as a diagnostic smoke pass (`HI_LATIN_SPATIAL_RECOVERY_SMOKE = PASS_12_OF_12`) and maintain `HI_LATIN_SPATIAL_GENERALIZATION = UNPROVEN`.

**Reason:**  
A 12-error controlled test on 5 safe phrases verifies end-to-end algorithmic plumbing, but does not constitute statistical proof of generalization across open, unrestricted conversational typing. Generalization remains unproven pending natural human evaluation.

---

### 2026-10-03
**Decision:**  
Rename latency metrics from "PRESENTED_PIXEL" to `INPUT_TO_FRAME_CALLBACK` and `HAPTIC_FRAME_CALLBACK_SKEW`.

**Reason:**  
`Choreographer.postFrameCallback` tracks software VSYNC callback scheduling within the Android framework. Without external high-speed optical capture hardware (1000fps camera/photodiode), physical OLED display photon emission is not directly observed. Transparent naming preserves measurement integrity.

---

### 2026-10-03
**Decision:**  
Retain human quality gates as `IMPROVED_PENDING_HUMAN_AB` and `HI_HAPTIC_SELECTED_PROFILE = NOT_SELECTED` pending physical comparative evaluation.

**Reason:**  
Synthetic tests and automated traces are diagnostic tools only. Final tactile authority belongs exclusively to the typist's physical fingers on the Nothing Phone 3 device.

---

### 2026-10-03
**Decision:**  
Implement Fast Track F2.9 Glass-Touch Response Closure: Replace 45ms release tween with configurable 0ms instant snap, adopt VERY_SUBTLE (~2% tonal delta) touch illumination, isolate pre-ML immediate haptic dispatch (0.4ms), and implement bounded drift hysteresis ($R_{\text{lock}}=12\text{dp}$).

**Reason:**  
Physical feedback from the user identified that typing still felt "hard / button-like" with perceptible press resistance compared to Gboard's smooth glass feel. Investigation revealed the 45ms release decay caused 3.8% press state overlap during rapid typing bursts, deep 10.4% darkening created the optical illusion of physical mechanical plunge, and pre-haptic ML calculations added 2.4ms before actuator dispatch. Eliminating release tween (0ms snap) dropped overlap rate to 0.0%, instant haptic dispatch reduced down-to-haptic latency to 0.4ms, and bounded hysteresis enabled natural thumb rolling without accidental key swaps.

---

### 2026-10-04
**Decision:**  
Execute Fast Track F2.12 Touch Coordinate Contract + Physical Target Accuracy Closure:
1. Eliminate unconditional `FLAG_IGNORE_VIEW_SETTING` from production haptics to respect view and system haptic preferences.
2. Formalize and verify the 7 coordinate spaces (`SCREEN_XY`, `WINDOW_XY`, `IME_ROOT_LOCAL_XY`, `KEYBOARD_CANVAS_LOCAL_XY`, `COMPILED_LAYOUT_XY`, `VISUAL_BOUNDS_XY`, `TOUCH_BOUNDS_XY`) with zero-offset mathematical proof (`deltaX = 0.0000`).
3. Reject naive global offset patch ($x += 39\text{px}$) after proving that left keys (`Q` $+34\text{px}$, `W` $+18\text{px}$) and right keys (`P` $-43\text{px}$, `L` $-64\text{px}$) exhibit opposing inward thumb parallax (`EDGE_WARP / HAND_BIAS`), not a global coordinate translation.
4. Resolve benchmark measurement artifacts: restore missing 8dp spacer (`TOOLBAR_TO_KEYBOARD_GAP_DP`) in benchmark HUD (eliminating 24px vertical shift), fix rapid-tap null action fallback bug, and filter backspace cascade pollution.
5. Deploy Screen-to-Canvas probe and 240-tap Center Calibration test prior to final $N=300$ physical human typing session.

**Reason:**  
F2.11 solved raw handler latency ($P_{95}\le 0.28\text{ms}$ DOWN, $P_{95}\le 0.15\text{ms}$ UP), but reported unacceptable primary target accuracy (57.6%) and neighbor errors (36.8%) with mean $dx = -39\text{px}$. Structural audit proved that the production keyboard geometry and touch bounds are perfectly contiguous with zero horizontal shift, but the benchmark HUD had a missing 8dp spacer and rapid successive taps caused the benchmark to log unowned touches. Furthermore, spatial analysis of raw taps proved a global $+39\text{px}$ shift would catastrophically break left-side keys. Rigorous coordinate verification and measurement fixes are required before conducting fresh human typing evaluation.

---

### 2026-10-04
**Decision:**  
Execute Fast Track F2.12B End-to-End Touch Delivery + Perceived Smoothness Closure:
1. Establish that internal handler CPU latency does NOT equal perceived end-to-end touch latency. Re-anchor all delivery measurement to hardware `MotionEvent.getEventTimeNanos()`.
2. Decouple tactile haptic feedback from StateFlow emissions and Compose snapshot tracking on the hot path: execute `AerisHaptics.performHaptic` immediately after `touchTargetEngine.hitTestKey()`.
3. Implement dual-delivery A/B architecture (Path A: Compose `pointerInput` vs Path B: Direct `MotionEvent` via `pointerInteropFilter`) and retain Path B as default.
4. Measure and document the 120Hz display VSYNC frame wait horizon ($P_{50} = 8.58\text{ms}$, $P_{95} = 15.68\text{ms}$) as the root cause of perceived visual latency, bridged by immediate $3.28\text{ms}$ tactile haptic confirmation.
5. Verify 0% hot-path, model, telemetry, and render overlap across a 350-keystroke continuous sustained typing benchmark on Nothing Phone 3.

**Reason:**  
User testing revealed that sub-millisecond CPU handler execution was not translating into perceived responsiveness because StateFlow locks and snapshot notifications delayed the vibrator call, while the 120Hz display refresh cycle delayed photon emission by up to 16.6ms. Moving haptics ahead of StateFlow and adopting direct `MotionEvent` delivery eliminated software delivery overhead, achieving $3.28\text{ms}$ ($P_{50}$) / $5.66\text{ms}$ ($P_{95}$) touch-to-haptic speed with zero overlap during rapid typing.

---

### 2026-10-05
**Decision:**  
Establish Program F2.15 Zero-Fabrication Flagship Experience Closure:
1. Formally invalidate persona claims ("ex-Google/Apple/Microsoft"), arbitrary composite percentage scores, and unproven claims of proprietary competitor internals.
2. Adopt binary `OPERATIONAL_100` standard requiring zero critical architecture defects and human-observed parity on target device.
3. Formally declare `APPLE_PHYSICAL_AUTHORITY = BLOCKED` pending physical iPhone reference hardware. Competitors (Gboard, SwiftKey) are evaluated strictly as black boxes on Nothing Phone 3 (`A024`).
4. Mandate evidence labels on all material claims: `[CODE_PROVEN]`, `[RUNTIME_MEASURED]`, `[PHYSICAL_HUMAN_OBSERVED]`, `[PUBLIC_DOCUMENTED]`, `[INFERRED]`, `[UNKNOWN]`.
5. Complete Phase 1 Multi-Pointer Forensic Audit: proved that 31 mutable scalar fields in `InputSessionController`, `GestureEngine`, and `AerisKeyboardSurface` are currently `GLOBAL`, violating pointer isolation and causing cross-pointer coordinate contamination during two-thumb typing.

**Reason:**  

---

### 2026-10-05
**Decision:**  
Execute Program F2.15R3 + F2.16 Prep:
1. Record user physical verdict on `BASE_A`: `FAIL_BUT_RESPONSE_IMPROVED`. Discard `BASE_A`.
2. Deploy `BASE_B` (`dist/bisect/app-baseB.apk`, SHA256: `FD64A5B0...`, Git `0891144`) to Nothing Phone 3 (`A024`). Keep geometry, theme, font, haptics, decoder, and visual mode strictly frozen.
3. Conduct parallel read-only physical competitor captures on Nothing Phone 3 (`A024`) for Google Gboard and Microsoft SwiftKey under identical host conditions (Input Field Verification, Field "1. Normal Text", Dark mode, 1260x2800).
4. Discover root cause of "keys feel small": while physical keycap width matches Gboard ($107.0\text{px}$ vs $106.8\text{px}$), Aeris letter glyphs are $16\%$ to $22\%$ smaller and thinner ($48\times 36\text{px}$ vs $57\times 43\text{px}$ for 'w'), corner radius is rounder ($11.7\text{dp}$ vs $10.0\text{dp}$), and a $1\text{dp}$ stroke border optically shrinks the perceived key target.
5. Formulate 3 data-derived geometry candidates for F2.16 (`G0`, `G1`, `G2`), to be applied only AFTER touch baseline winner is selected.
6. Stop execution for genuine physical user evaluation of `BASE_B`.

**Reason:**  
User testing proved `BASE_A` was insufficient. Clean bisection requires testing `BASE_B` without altering UI or geometry. In parallel, capturing authentic competitor metrics on the exact same physical device establishes undeniable ground truth for subsequent F2.16 visual and geometry refinement.

---

### 2026-10-06
**Decision:**  
Execute Program F2.15R4: Contact-First Touch Response & Physical Feedback Closure:
1. Record user physical verdict on `BASE_B`: `FAIL_NOT_FLAGSHIP`. Discontinue `BASE_C` as feel test; preserve `BASE_B` as multi-pointer structural foundation.
2. Delineate latency metrics: hardware event-time anchored (`EVENT_TO_HANDLER_P95` $4.6\text{–}5.1\text{ms}$, `EVENT_TO_HAPTIC_P95` $5.4\text{–}6.0\text{ms}$) vs callback-relative CPU duration (`HANDLER_INTERNAL_CPU_P95` $< 0.1\text{ms}$, `CALLBACK_TO_HAPTIC_P95` $< 1.2\text{ms}$).
3. Identify Root Cause of perceived processing lag: in `VISUAL_OFF`, zero visual response occurs on `ACTION_DOWN`, leaving the natural $76\text{–}112\text{ms}$ human finger dwell unacknowledged until character commit on `ACTION_UP`, producing the subjective illusion of internal software lag.
4. Implement Dual Pipeline Architecture:
   - Contact Response Pipeline (`ACTION_DOWN` hot path): `MotionEvent DOWN` $\to$ `hitTestKey()` $\to$ pointer slot write $\to$ immediate haptic invoke $\to$ dirty key invalidate $\to$ return. Zero StateFlow emissions, zero Compose recomposition, zero coroutines, zero locks, $< 0.1\text{ms}$ CPU execution.
   - Semantic Input Pipeline: Preserves tap vs long-press, swipe, glide, backspace acceleration, popups, and multi-pointer overlap. Character commit remains separately resolved on `ACTION_UP`.
5. Prepare and deploy two candidates on Nothing Phone 3 (`A024`):
   - `C0`: `VISUAL_OFF` (Diagnostic Baseline) + System Haptic.
   - `C1`: `CONTACT_ACK_V1` (Instant ~2.5% Dark Tonal Lift, `#323532` $\to$ `#3B3E3B`, zero strobe flash) + Identical System Haptic.
6. Extract live empirical telemetry from Nothing Phone 3: measured human touch dwell ($P_{50} = 76\text{ms}$, $P_{95} = 112\text{ms}$), down to text ($P_{50} = 83\text{ms}$, $P_{95} = 116.2\text{ms}$), contact to haptic request ($P_{50} = 3.64\text{ms}$, $P_{95} = 5.18\text{ms}$), contact ack draw CPU ($P_{95} = 2.14\text{ms}$ on C1, 0ns on C0; 2 full / 20 dirty rect invalidations).
7. Freeze code and await user physical evaluation of C0 vs C1.

**Reason:**  
User testing proved that eliminating visual feedback entirely (`VISUAL_OFF`) created a worse subjective perception of lag because finger contact had no physical/visual acknowledgement during the human dwell period. Decoupling contact response from semantic commit provides immediate confirmation on contact while preserving 100% input accuracy and semantic safety.

---

### 2026-10-06
**Decision:**  
Execute Program F2.15R5: Contact-Overlay Draw Cost Optimization & Blind 3-Candidate Testing:
1. Profile 2.14ms draw $P_{95}$ root cause: Canvas was redrawing entire keyboard (all 40+ keys, keybed, borders, labels, text layout measurements, and vector icons) on every contact dirty-rect invalidate.
2. Implement `KeyboardBaseBitmapCache`: Pre-render resting keyboard to ARGB_8888 bitmap. On key contact, surface blits base bitmap (~0.02ms) and renders only the single touched keycap (~0.03ms), reducing contact draw CPU to ~0.05ms ($P_{95} \le 0.5\text{ms}$ engineering target crushed by 10x).
3. Tag every full-surface invalidation source (`LAYOUT_SWITCH`, `SHIFT_STATE_TRANSITION`, `SURFACE_RESIZE`, `THEME_CHANGE`, `GESTURE_CANCEL_GLOBAL`, `UNKNOWN`). Guard `onContactInvalidate` so normal key contact produces strictly ZERO full-surface invalidations.
4. Ensure contact ack does not worsen $\text{UP} \to \text{editor}$ latency: character commit (`handleGestureAction()`) executes first on UP, followed by slot clear and post-commit dirty-rect invalidation.
5. Introduce provisional DOWN-stage `TouchEvidence` (`keyId`, `pointerId`, $x/y$, Top-$K$ spatial evidence, timestamp) dispatched asynchronously on `Dispatchers.Default` without blocking `ContactFeedbackEngine`. Automatically retract on cancel, swipe, long-press, or resolved UP.
6. Implement typing-focused candidate rail: tools collapse behind single `[::]` toggle button during active typing, dedicating full rail width to 3 equal candidate zones.
7. Keep press geometry 100% stable (no scale, no bounce, no white flash, no border flash).
8. Establish blind 3-candidate test: Candidate 0 (OFF), Candidate 2 (Restrained dark tonal ack ~2%), Candidate 3 (Slightly stronger restrained dark tonal ack ~4%), with strength labels hidden in UI to eliminate cognitive bias.

**Reason:**  
Contact acknowledgement must be completely decoupled from semantic commit latency and draw cost. Achieving ~0.05ms draw CPU and zero full-surface invalidations guarantees that visual contact acknowledgement incurs no render penalty, while blind evaluation ensures physical user authority determines the winning balance of calm tactile/visual feel.











