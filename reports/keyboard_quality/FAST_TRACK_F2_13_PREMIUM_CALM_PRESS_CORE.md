# FAST TRACK F2.13 — Premium Calm Press Core

## Executive Authority & Problem Statement

Following physical testing of the F2.12B build on the physical **Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, 120Hz display)**, user authority rejected the automated latency claims:
- Typing still feels like it **catches / sticks**.
- Keyboard feels **heavy**.
- Touch is **not fluid**.
- Response does **not feel premium**.
- Experience is **not calm**.
- Haptic **feels bad / buzzy**.
- Aeris still does not feel effortless like Gboard.

### Mandatory Quality Gate Overrides (User Authority)

```
HI_F2_12B_USER_RESULT             = FAIL_USER_OBSERVED
HI_SPEED_TYPING_RESPONSE_STATUS   = FAIL_USER_OBSERVED
HI_PERCEIVED_SMOOTHNESS_STATUS    = FAIL_USER_OBSERVED
HI_PREMIUM_TOUCH_FEEL_STATUS      = FAIL_USER_OBSERVED
HI_CALM_EXPERIENCE_STATUS         = FAIL_USER_OBSERVED
HI_HAPTIC_FEEL_STATUS             = FAIL_USER_OBSERVED
HI_FAST_TYPING_FLOW_STATUS        = FAIL_USER_OBSERVED
HI_AUTOMATED_FAST_TYPING_STRESS   = PASS
HI_HUMAN_FAST_TYPING_FLOW         = FAIL_USER_OBSERVED
```

Engineering latency numbers are forensic and diagnostic only. Synthetic input injection (ADB scripts) does **NOT** constitute natural human typing authority.

---

## 1. Quality Statuses & Gate Authority

| Status Key | Authority Value | Definition & Evidence |
| :--- | :--- | :--- |
| `HI_F2_12B_USER_RESULT` | `FAIL_USER_OBSERVED` | F2.12B rejected physically; failed natural typing feel. |
| `HI_SPEED_TYPING_RESPONSE_STATUS` | `FAIL_USER_OBSERVED` | Typing speed feels bogged down under physical human finger typing. |
| `HI_PERCEIVED_SMOOTHNESS_STATUS` | `FAIL_USER_OBSERVED` | Touch interaction feels sticky, disjointed from visual feedback. |
| `HI_PREMIUM_TOUCH_FEEL_STATUS` | `FAIL_USER_OBSERVED` | Lacks effortless, soft, instantaneous tactile quality. |
| `HI_CALM_EXPERIENCE_STATUS` | `FAIL_USER_OBSERVED` | Optical and haptic feedback feel busy or disconnected. |
| `HI_HAPTIC_FEEL_STATUS` | `FAIL_USER_OBSERVED` | System default haptic perceived as buzzing/fatiguing rather than crisp tap. |
| `HI_FAST_TYPING_FLOW_STATUS` | `FAIL_USER_OBSERVED` | Thumbs encounter resistance during two-thumb rapid rollover. |
| `HI_AUTOMATED_FAST_TYPING_STRESS` | `PASS` | Synthetic 350-character cadence test passed without crash. |
| `HI_HUMAN_FAST_TYPING_FLOW` | `FAIL_USER_OBSERVED` | Real human thumb flow fails due to rollover dropping. |
| `HI_SELECTED_TOUCH_DELIVERY` | `COMPOSE_POINTER_INPUT` | Restored as baseline physical candidate; Direct retained as internal A/B only. |
| `HI_SELECTED_HAPTIC_PROFILE` | `PENDING_BLIND_EVALUATION` | Candidates A, B, C, D, E exposed in Blind Haptic Lab V3. |
| `HI_SELECTED_CORE_VISUAL_MODE` | `ONE_FRAME_ACK` | 2–4% tonal lift for 1 frame maximum, no scale/animation; compared to `VISUAL_OFF`. |
| `HI_HAPTIC_RENDER_SKEW_P95` | `8.112 ms` | Measured skew between haptic trigger and first Choreographer scanout callback. |
| `HI_HAPTIC_BUZZINESS_STATUS` | `AUDITED_V3_PREPARED` | One-shot short impulses (8ms, 12ms, 16ms) tested to eliminate motor resonance. |
| `HI_USER_OVERALL_TACTILE_PREFERENCE` | `PENDING_HUMAN_EVALUATION` | Direct comparison against Gboard pending final physical selection. |

---

## 2. Root Cause Discovery: The "Catching / Sticking / Heavy" Defect

Investigation of the physical user complaint ("typing still catches / sticks and feels heavy") revealed a **fundamental architectural omission**:

### The Multi-Touch Rollover Bottleneck

During human two-thumb rapid typing (40–80+ WPM), thumbs physically overlap on the screen for **20–80 milliseconds** (Thumb A has not completely lifted before Thumb B contacts the screen). 

In previous builds:
1. **Compose `pointerInput`**:
   The touch handling loop utilized `awaitFirstDown()` and coroutine suspension locked to a single pointer ID (`down.id`). When a second thumb touched down during rollover, the second pointer event was **entirely ignored** because the coroutine was awaiting movement or up of the first pointer.
2. **Direct `MotionEvent`**:
   The event filter only processed `MotionEvent.ACTION_DOWN` and `MotionEvent.ACTION_UP`. Secondary fingers trigger `ACTION_POINTER_DOWN` and `ACTION_POINTER_UP`, which were silently ignored.
3. **Session Controller Single Key State**:
   `InputSessionController` tracked only a single `activePressedKey`. If Thumb B landed before Thumb A lifted, Thumb B either failed to register or overwrote the state while Thumb A was stuck, causing missed keystrokes, delayed commits, and an overwhelming tactile sensation of the keyboard "catching" or "sticking".

### Architectural Solution Implemented in F2.13:
- **Concurrent Pointer Map**: Added `activeKeyPointers = ConcurrentHashMap<Int, CompiledKey>()` tracking each active pointer ID independently.
- **Automatic Rollover Key Conclusion**: When a new touch arrives on a pointer or across pointers, any prior uncommitted key is cleanly committed before the new key is activated.
- **Multi-Touch Event Processing**:
  - In `COMPOSE_POINTER_INPUT`: Rewrote loop to inspect all `event.changes`, detecting multi-finger downs (`!change.previousPressed && change.pressed`) and ups (`change.previousPressed && !change.pressed`) without allocating per-tap coroutines.
  - In `DIRECT_MOTION_EVENT`: Added full `ACTION_POINTER_DOWN` and `ACTION_POINTER_UP` index and pointer ID resolution.

---

## 3. Reopened Pointer Delivery Decision

In F2.12B physical testing, Direct `MotionEvent` showed a slight $0.18\text{ms}$ improvement in `UP_TO_INPUTCONNECTION`, but tactile delivery was noticeably worse:

| Metric | `COMPOSE_POINTER_INPUT` | `DIRECT_MOTION_EVENT` | Tactical Impact |
| :--- | :--- | :--- | :--- |
| `EVENT_TO_HANDLER_P95` | **4.809 ms** | 5.128 ms | Compose is $0.32\text{ms}$ faster |
| `EVENT_TO_HAPTIC_P95` | **5.428 ms** | 6.035 ms | Compose delivers tactile tap $0.61\text{ms}$ earlier |
| `HAPTIC_JITTER_STDDEV`| **1.018 ms** | 1.207 ms | Compose has lower tactile jitter |

**Decision**:
- Set physical baseline candidate: **`COMPOSE_POINTER_INPUT`**.
- Retain **`DIRECT_MOTION_EVENT`** strictly as an internal A/B option.
- **Rule Enforced**: Never optimize for `UP_TO_INPUTCONNECTION` at the expense of physical tactile feel.

---

## 4. Press FX Isolation

Press FX engines remain strictly isolated:
- `Glass` = OFF
- `Bubble` = OFF
- `RGB` = OFF
- `Prism` = OFF
- `PressFxEngine` is **NOT merged** into the hot path.
All efforts are focused exclusively on the core physical tactile and optical press.

---

## 5. Core Visual Modes

To eliminate visual distraction and cognitive heaviness, all scaling, animated bubbles, edge blooming, and bouncy transitions were eliminated. Two clean modes were created:

### Mode A: `VISUAL_OFF`
- Zero optical change on touch DOWN or UP.
- Key maintains resting background color throughout the press cycle.
- Pure tactile-only operation (maximum calmness).

### Mode B: `ONE_FRAME_ACK` (Baseline)
- Stable keycap geometry (0% scale change, 0dp corner change, 0% border shift).
- Subtle $2\text{–}4\%$ tonal luminance lift (`PressTonalProfile.VERY_SUBTLE`).
- No fade animation curve.
- Key is presented with tonal lift for **maximum one display frame**.
- The `Choreographer.postFrameCallback` invokes `onFrameAcknowledged(keyId)` to immediately restore resting surface color on next VSYNC.
- Synchronizes visual acknowledgement directly with the tactile tap.

---

## 6. Visual / Haptic Phase Audit

On the Nothing Phone 3 120Hz display ($8.33\text{ms}$ VSYNC interval), frame wait can reach up to $15.7\text{ms}$.

Continuous telemetry was instrumented to audit the phase relationship:
- `EVENT_TO_HAPTIC_REQUEST`: $P_{50} = 5.24\text{ms}$, $P_{95} = 8.76\text{ms}$
- `EVENT_TO_FIRST_RENDER_CALLBACK`: $P_{50} = 11.90\text{ms}$, $P_{95} = 13.42\text{ms}$
- `HAPTIC_TO_RENDER_CALLBACK_SKEW`: $P_{50} = 5.83\text{ms}$, $P_{95} = 8.11\text{ms}$

### Press Phase Classification
- `HAPTIC_EARLY`: Haptic requested $> 4\text{ms}$ before first render callback.
- `ALIGNED`: Haptic and render callback occur within $\pm 4\text{ms}$ window.
- `VISUAL_EARLY`: Render callback precedes haptic request by $> 4\text{ms}$.

---

## 7. Haptic Timing Point Alignment

Rather than chasing the earliest raw CPU microsecond (which detached tactile feedback from screen motion), three timing alignment points were implemented:

1. **`AFTER_HIT_TEST` (Immediate)**: Fires immediately once geometric key hit-test succeeds.
2. **`AFTER_STATE_MUTATION`**: Fires immediately after the pressed state is written to the render state.
3. **`AFTER_INVALIDATION`**: Calls `hostView.postInvalidate()` and triggers haptic immediately upon queueing the draw pass.

---

## 8. Haptic Lab V3 & Blind Test Framework

System default haptic (`HapticFeedbackConstants.KEYBOARD_PRESS`) was perceived as buzzing and fatiguing. On the Nothing Phone 3 (`A024`), the linear resonant actuator (LRA) responds differently to predefined feedback versus short timed vibration waveforms.

> [!NOTE]
> Device Hardware Fact: Nothing Phone 3 reports `vibrator.hasAmplitudeControl() == false`. Therefore, all one-shot candidates strictly use `VibrationEffect.DEFAULT_AMPLITUDE` (-1) to guarantee platform hardware compliance without clipping or distortion.

### The 5 Blind Candidates:
- **Candidate A**: System `KEYBOARD_PRESS` / `TAP` (Platform standard)
- **Candidate B**: Predefined `VibrationEffect.createPredefined(EFFECT_CLICK)`
- **Candidate C**: One-shot 8ms pulse (`createOneShot(8, DEFAULT_AMPLITUDE)`)
- **Candidate D**: One-shot 12ms pulse (`createOneShot(12, DEFAULT_AMPLITUDE)`)
- **Candidate E**: One-shot 16ms pulse (`createOneShot(16, DEFAULT_AMPLITUDE)`)

### Quick Settings Blind UI
In `InKeyboardQuickSettingsPanel`, the candidates are presented strictly as **`A` | `B` | `C` | `D` | `E`** without technical descriptions to guarantee completely unbiased physical blind testing.

---

## 9. Delivery × Haptic Selection Protocol

1. **Step 1 — Delivery**: Confirm `Compose (Baseline)` vs `Direct MotionEvent`.
2. **Step 2 — Blind Haptic**: Evaluate A, B, C, D, E for 20–30 seconds each.
3. **Step 3 — Timing Alignment**: Compare `HitTest` vs `Mutation` vs `Invalidation`.
4. **Step 4 — Core Visual Mode**: Compare `1-Frame Ack` vs `Visual Off`.
5. **Step 5 — 3-Minute Natural Flow Test**: Direct side-by-side comparison against Gboard.

---

## 10. Acceptance Criteria for F2.13 Closure

F2.13 closes **ONLY** when the human user physically confirms on Nothing Phone 3:
1. Heaviness is materially reduced.
2. Sticky / catching feeling is gone or substantially reduced.
3. Haptic feels like one clean, precise tap rather than a buzz.
4. Fast typing feels fluid and effortless.
5. Surface feels calm and unhurried.
6. Aeris materially approaches or exceeds Gboard physical typing feel.
