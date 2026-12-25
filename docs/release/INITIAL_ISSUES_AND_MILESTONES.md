# Aeris GitHub Issues & Milestones Authority

This document defines the authoritative, initial issue backlog and milestone structure for Aeris Keyboard (`Isopleth-Labs/aeris-keyboard`, formerly `amitkumar-bit/aeris-keyboard`).

---

## 1. Initial Milestones

| Milestone | Description | Due / Phase Target |
| :--- | :--- | :--- |
| **M1 — Flagship Touch Core** | Tactile touch-to-glyph actuation coherence, two-thumb arbitrated ordering, optical edge geometry. | Touch Core Finalization |
| **M2 — UI / Haptic / Prediction Polish** | Calibrated haptic waveforms, low-latency prediction ranking, Hindi/Hinglish vocabulary tuning. | Polish & Optimization |
| **M3 — Store Launch** | Signed release artifacts, Play Console setup, privacy & data safety audit, store listing assets. | Store Distribution |

---

## 2. Issue Backlog Specifications

### Issue 1: P0 — Contact response coherence
- **Milestone**: M1 — Flagship Touch Core
- **Labels**: `P0`, `touch`, `performance`
- **Problem**:
  When typing at rapid cadences (>40 WPM), touch contact initiation (`ACTION_DOWN`) and departure (`ACTION_UP`) events occasionally produce disjoint visual feedback states where key highlighting lags behind the physical thumb motion.
- **Evidence**:
  - Trace logs demonstrate that key un-highlight visual clearing fluctuates under multi-pointer load.
  - Surface redraw requests during rapid down-up transitions occasionally batch across two display vsync periods.
- **Acceptance Criteria**:
  - Touch down to visual highlight latency strictly <= 8ms on a 120Hz display.
  - Key un-highlight must commit on the immediate next display frame after pointer release without lingering.
  - Zero stuck highlight states during rapid two-finger drumming on adjacent keys.
- **Known Constraints**:
  - Must render via unified `AerisKeyboardSurface` hardware canvas; no separate View invalidations.
  - Invariant `visualBounds != touchBounds` separation must remain intact.

---

### Issue 2: P0 — Two-thumb semantic ordering
- **Milestone**: M1 — Flagship Touch Core
- **Labels**: `P0`, `typing`, `touch`
- **Problem**:
  During fast alternating two-thumb typing, overlapping touch intervals (where Thumb B touches down a few milliseconds before Thumb A lifts) can invert the intended character order if pointer arbitration strictly relies on `ACTION_UP`.
- **Evidence**:
  - Typing "the" rapidly can register as "teh" or "hte" when the second thumb touches down before the first completes its upward stroke.
  - Temporal overlap window spans 15ms to 45ms during continuous burst typing.
- **Acceptance Criteria**:
  - Actuation order must preserve the chronological intention determined by touch down timestamp (`eventTime`) and spatial confidence, not purely release timing.
  - Overlapping thumb down events must correctly commit the preceding keystroke before registering the succeeding keystroke.
  - Regression test suite covering alternating left/right thumb touch streams passes 100%.
- **Known Constraints**:
  - Touch event timestamps from `MotionEvent.getEventTime()` must be used rather than system wall clock time.
  - Zero latency penalty added to single-finger typing.

---

### Issue 3: P1 — Key geometry / optical target sizing
- **Milestone**: M1 — Flagship Touch Core
- **Labels**: `P1`, `touch`, `ui`
- **Problem**:
  Keys situated near the display edges (e.g., 'Q', 'P', 'A', 'L', and outer punctuation) exhibit a higher miss-rate than center keys due to thumb reach geometry and bezel proximity.
- **Evidence**:
  - Spatial error ellipses show outward bias on edge keys.
  - Center keys have symmetric landing distributions while outer keys cluster 2-4dp inward or outward.
- **Acceptance Criteria**:
  - Implement dynamic edge-padding expansion in `touch-engine` hit testing without altering visible key bounding boxes.
  - Effective touch hitbox for edge keys expands into keyboard horizontal margins.
  - Error rate on 'Q' and 'P' in rapid typing reduced to match center row keys.
- **Known Constraints**:
  - Permanent invariant: Visual bounds (`visualBounds`) must remain strictly unchanged at 10dp corner radius and standard column proportions. Only `touchBounds` may expand.

---

### Issue 4: P1 — Haptic physical quality
- **Milestone**: M2 — UI / Haptic / Prediction Polish
- **Labels**: `P1`, `haptics`
- **Problem**:
  Default system vibration feedback produces a generic buzzy sensation on devices with advanced linear resonant actuators (LRA / haptic engines).
- **Evidence**:
  - Single generic vibration millisecond duration triggers motor spin-up lag and lingering rumble.
  - Lack of amplitude modulation leads to muddy tactile sensation during fast typing bursts.
- **Acceptance Criteria**:
  - Use `VibrationEffect.createPredefined(EFFECT_CLICK)` or `createWaveform` with calibrated amplitudes on API 29+.
  - Haptic impulse duration <= 12ms with sharp cutoff.
  - Consecutive strokes within 50ms modulate amplitude slightly to prevent resonant motor buildup.
- **Known Constraints**:
  - Must gracefully fall back to legacy `Vibrator` patterns on API 26-28 devices.
  - Must respect system-wide haptic feedback disabled setting and user in-app preference.

---

### Issue 5: P1 — Prediction / word quality
- **Milestone**: M2 — UI / Haptic / Prediction Polish
- **Labels**: `P1`, `prediction`, `typing`
- **Problem**:
  Candidate suggestions sometimes prioritize low-frequency archaic dictionary entries over high-frequency conversational words, especially during mixed Hinglish typing.
- **Evidence**:
  - Typing conversational Hindi phrases in Roman script (e.g. "kya kar rahe ho") occasionally ranks formal dictionary unigrams above common spoken conversational phrasing.
  - Bigram transitional probabilities do not sufficiently weight recent conversational context.
- **Acceptance Criteria**:
  - Frequent conversational vocabulary must rank first in top-3 suggestion rail.
  - Autocorrect rollback on backspace must reliably restore the exact typed literal characters.
  - In sensitive password/PIN/phone fields, suggestion rail must remain strictly collapsed at 0dp.
- **Known Constraints**:
  - Model and lexicon must execute 100% locally on-device with zero network requests.
  - Vocabulary learning must remain in transient RAM and never persist sensitive data to disk.

---

### Issue 6: Release — Play Store launch readiness
- **Milestone**: M3 — Store Launch
- **Labels**: `release`
- **Problem**:
  Final pre-launch verification required before initial Google Play Store internal track release.
- **Evidence**:
  - Fastlane lanes and release validation workflows are implemented, but manual initial Play Console app creation and API linking are pending maintainer credentials.
- **Acceptance Criteria**:
  - Signed release AAB successfully built with upload key.
  - AndroidManifest.xml verified free of `android.permission.INTERNET`.
  - Data Safety declaration confirmed: zero data collected or shared.
  - Store listing metadata (en-US title, short/full descriptions) validated.
  - Manual initial upload of release bundle to Play Console Internal Testing track.
- **Known Constraints**:
  - Never commit signing keystores or passwords to Git.
  - Production track release requires explicit human confirmation.
