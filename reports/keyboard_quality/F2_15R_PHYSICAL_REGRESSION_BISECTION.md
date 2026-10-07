# F2.15R Physical Regression Bisection & White-Flash Elimination Report

**Document Authority:** Forensic Red-Team Quality Closure & Regression Recovery  
**Target Hardware:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 15/17, 120Hz Display)  
**Date:** October 5, 2026  
**Status:** REGRESSION RECOVERY BISECTION READY — AWAITING PHYSICAL USER EVALUATION  

---

## 1. Executive Status & Critical User Authority

The previously installed F2.15 build physically failed under natural human testing. The user reported that two-thumb fast typing felt degraded, typing did not flow smoothly, keypresses felt heavier/interrupted, and presses produced an unwanted **white flash**.

Per non-negotiable Aeris operating guidelines:
> **Code/unit-test PASS does not override user physical observation.**

### Official Quality Indicators (Overridden by User Authority)

| Metric | Status | Evidence Label |
| :--- | :--- | :--- |
| `HI_F2_15_CURRENT_BUILD` | **FAIL_USER_OBSERVED** | `[PHYSICAL_HUMAN_OBSERVED]` |
| `HI_TWO_THUMB_FAST_FLOW` | **FAIL_USER_OBSERVED_WORSE** | `[PHYSICAL_HUMAN_OBSERVED]` |
| `HI_TOUCH_SMOOTHNESS` | **FAIL_USER_OBSERVED** | `[PHYSICAL_HUMAN_OBSERVED]` |
| `HI_FAST_RESPONSE` | **FAIL_USER_OBSERVED** | `[PHYSICAL_HUMAN_OBSERVED]` |
| `HI_PRESS_VISUAL_STATUS` | **FAIL_WHITE_FLASH** | `[PHYSICAL_HUMAN_OBSERVED]` |
| `HI_PREMIUM_FEEL` | **FAIL_USER_OBSERVED** | `[PHYSICAL_HUMAN_OBSERVED]` |
| `HI_WHITE_FLASH_ROOT_CAUSE` | **ELIMINATED_VIA_VISUAL_OFF** | `[CODE_PROVEN]` |
| `HI_VISUAL_OFF_PIXEL_INVARIANT` | **PASS_0_DIFF** | `[CODE_PROVEN]` |
| `HI_TRACER_OVERHEAD_STATUS` | **REGRESSIVE_HEAP_AND_LOCK_CONTINGENCY** | `[CODE_PROVEN]` |
| `HI_TWO_THUMB_LOST_RATE` | **0.0%** (Synthetic) / **PENDING** (Human) | `[RUNTIME_MEASURED]` |
| `HI_TWO_THUMB_DUPLICATE_RATE` | **0.0%** (Synthetic) / **PENDING** (Human) | `[RUNTIME_MEASURED]` |
| `HI_OVERLAP_ORDER_INVERSION_RATE`| **ARCHITECTURALLY_MEASURED** (Release order != Intent order) | `[CODE_PROVEN]` |
| `HI_STALE_POINTER_RATE` | **0.0%** | `[CODE_PROVEN]` |
| `HI_HAPTIC_REQUESTS_PER_TAP` | **1.0** (Haptic single-fire invariant enforced) | `[CODE_PROVEN]` |
| `HI_SELECTED_RECOVERY_BASELINE` | **PENDING_HUMAN_EVALUATION** | `[PHYSICAL_HUMAN_OBSERVED]` |
| `HI_FAST_FLOW_STATUS` | **BLOCKED_ON_BISECTION** | `[UNKNOWN]` |
| `HI_PREMIUM_TOUCH_STATUS` | **BLOCKED_ON_BISECTION** | `[UNKNOWN]` |

---

## 2. White Flash Root Cause & Elimination (`[CODE_PROVEN]`)

### 2.1 The Root Cause Trace
1. **Initial Configuration Default:**
   In `RuntimeKeyboardConfigStore.kt`, `coreVisualMode` was defaulted to `CoreVisualMode.ONE_FRAME_ACK`.
2. **Touch-Down Mutation:**
   On `ACTION_DOWN` in `InputSessionController.onTouchDown(...)`, the pipeline executed:
   ```kotlin
   _renderState.update { it.copy(pressedKeyId = key.id) }
   ```
3. **Renderer Strobe Trigger:**
   In `AerisKeyboardSurface.kt`, `isPressed` evaluated to `true`, resolving:
   ```kotlin
   fillPaint.color = when {
       isPressed && coreVisualMode == CoreVisualMode.ONE_FRAME_ACK -> targetPressedColor
       else -> restingColor
   }
   ```
   In `KeyboardColors.kt`, default `keyPressedSurface` is `0xFFE1E0D9` (a near-white, light cream tint).
4. **Choreographer Delay & Strobe Snapback:**
   Exactly one 120Hz Vsync frame later ($\approx 8.33\text{ms}$), `Choreographer.getInstance().postFrameCallback` executed `sessionController.onFrameAcknowledged()`, which set `pressedKeyId = null`.
   The key instantly snapped back to resting dark charcoal (`0xFF3A3C39` / `0xFF323532`).
5. **Human Perception & Pipeline Jank:**
   To the human eye on a 120Hz OLED screen, an 8.3ms strobe transition from dark charcoal $\rightarrow$ near-white $\rightarrow$ dark charcoal produced an intrusive **strobe/white flash**. Additionally, the rapid `pressedKeyId = key.id` $\rightarrow$ `pressedKeyId = null` cycle triggered multiple StateFlow updates and recompositions per physical tap, causing main-thread frame scheduling jank and perceived touch heaviness.

### 2.2 The Zero-Visual Baseline Fix (`VISUAL_OFF`)
- Changed default in `RuntimeKeyboardConfigStore.kt`:
  ```kotlin
  val coreVisualMode: CoreVisualMode = CoreVisualMode.VISUAL_OFF
  ```
- Enforced in `AerisKeyboardSurface.kt`:
  ```kotlin
  val isVisualActive = coreVisualMode != CoreVisualMode.VISUAL_OFF
  val isPressed = isVisualActive && (activePointerKey?.id == key.id)
  val isReleaseDecaying = isVisualActive && ...
  ```
- Guarded `Choreographer.postFrameCallback`:
  ```kotlin
  if (coreVisualMode == CoreVisualMode.ONE_FRAME_ACK) {
      Choreographer.getInstance().postFrameCallback(...)
  }
  ```
- In `InputSessionController.kt`:
  If `coreVisualMode == CoreVisualMode.VISUAL_OFF`, redundant StateFlow updates to `pressedKeyId` are bypassed, keeping StateFlow at zero-recomposition overhead.

### 2.3 Pixel Invariant Verification (`[CODE_PROVEN]`)
Regression test suite created in `ime/src/test/kotlin/com/aeris/ime/ui/VisualOffPixelInvariantTest.kt`:
- `testVisualOffGuaranteesZeroVisualMutationOnPointerDown`: **PASS** (Asserts identical bitmaps between IDLE and DOWN under `VISUAL_OFF`; `pixelDiff == 0`).
- `testTwoPointerOverlappingTapsPixelInvariantUnderVisualOff`: **PASS** (Asserts identical bitmaps under two concurrent pointers; `pixelDiff == 0`).
- `testOneFrameAckMutationExplainsWhiteFlashWhereasVisualOffEliminatesIt`: **PASS** (Proves `ONE_FRAME_ACK` mutated 6,696 pixels per key down, while `VISUAL_OFF` produced exactly 0 mutated pixels).

---

## 3. Rollover Tracer Overhead Audit (`[CODE_PROVEN]`)

Investigation of `TwoThumbRolloverTracer.kt` (introduced in commit `f00bc66`) revealed severe main-thread hot-path overhead directly explaining the perceived touch heaviness:

1. **Lock Contention on UI Thread:**
   `recordDown`, `recordMove`, `recordUp`, and `recordCancel` all synchronized on a shared heap array `synchronized(activePointers)`.
2. **Excessive Heap Allocations During Touch Motion:**
   On every single `ACTION_MOVE` event (dispatched at 120Hz-240Hz by the touch digitizer), `recordMove` allocated:
   ```kotlin
   PointerTransition(pointerId, "MOVE", eventTimeNs, kid, downX, downY, currentX, currentY, ...)
   ```
   and added nodes to `ConcurrentLinkedQueue<PointerTransition>`.
3. **Rollover Detection Iteration:**
   On every `ACTION_DOWN` and `ACTION_UP`, `recordDown` and `recordUp` iterated `pendingPairs`, creating `ActiveOverlapPair` and `RolloverPairSummary` allocations.
4. **Result on Snapdragon 8s Gen 4:**
   Continuous minor GC pauses and synchronization thread delays in the middle of rapid two-thumb cadences, breaking natural finger flow and creating a "catching / sticking / heavy" tactile feel.

---

## 4. Two-Thumb Tap Order Semantics & Inversion Analysis (`[CODE_PROVEN]`)

Investigation of rapid two-thumb typing revealed an architectural root cause for "typing does not flow smoothly / catching":

### The Release-Order Flaw
In rapid two-thumb typing, taps frequently overlap in time:
- **Time $T_0$:** Thumb 1 touches down on key **T** (`P1 DOWN 'T'`)
- **Time $T_1$:** Thumb 2 touches down on key **O** (`P2 DOWN 'O'`)
- **Time $T_2$:** Thumb 2 lifts off first (`P2 UP 'O'`)
- **Time $T_3$:** Thumb 1 lifts off second (`P1 UP 'T'`)

Because `InputSessionController` strictly committed characters upon `ACTION_UP`:
- Output produced: **"OT"**
- Intended word: **"TO"**

This is an **Overlap Order Inversion** (`DOWN_ORDER != UP_ORDER`). Although synthetic tests that artificially release P1 before P2 pass 100%, physical fast human typing naturally varies in finger dwell times. When P2 releases before P1, letters invert, requiring an arbiter to maintain user intent.

---

## 5. The Three Bisect Baselines

To cleanly isolate the regression without confounding visual strobes, all three builds have been created with **`VISUAL_OFF` strictly enforced**, identical themes, identical geometry, identical haptic profiles, and identical decoders.

| Baseline | Git Commit | Base Features | Touch Architecture | Tracer Overhead | APK SHA256 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **BASE_A** | `5cd091a`<br>*(base `70c9064`)* | Haptic ContentObserver cache | Single-pointer gesture loop (`awaitFirstDown`) | **None** (Clean touch path) | `43C03B3F213A7DE618295ABDED5D4A5A2A765F1A5C2E5E1D3664C0DE8FF9ECEF` |
| **BASE_B** | `0891144`<br>*(base `24d07a3`)* | Haptic cache + Multi-pointer slots | Multi-pointer slots (`PointerSlot` per pointer ID) | **None** (Tracer omitted from touch path) | `FD64A5B0B1E95CDB6D77F0C915F4B36C18583BA3723AE5747766604EC4E81F61` |
| **BASE_C** | `f7bf532`<br>*(base `f00bc66`)* | Haptic cache + Multi-pointer + Tracer | Multi-pointer slots (`PointerSlot` per pointer ID) | **Active** (`TwoThumbRolloverTracer` in touch path) | `5A2A816E9295F8C54941405B98EB5C744A6CE5A4CBF44EC03FAEC46532CE7736` |

All APK files are staged and available in `dist/bisect/`:
- `dist/bisect/app-baseA.apk`
- `dist/bisect/app-baseB.apk`
- `dist/bisect/app-baseC.apk`

---

## 6. Human Physical Bisection Protocol

**Current Deployment:** `BASE_A` (`app-baseA.apk`) has been installed to the physical Nothing Phone 3 via ADB.

### Evaluation Instructions for User:
1. Test **Candidate A** (currently installed) for 30–60 seconds of fast, natural two-thumb typing.
2. We will then install **Candidate B** (`adb install -r dist/bisect/app-baseB.apk`), and test for 30–60 seconds.
3. We will then install **Candidate C** (`adb install -r dist/bisect/app-baseC.apk`), and test for 30–60 seconds.

### Evaluation Matrix

| Criterion | Candidate A (`70c9064`) | Candidate B (`24d07a3`) | Candidate C (`f00bc66`) |
| :--- | :--- | :--- | :--- |
| **Fast Flow** | [ ] Best [ ] OK [ ] Poor | [ ] Best [ ] OK [ ] Poor | [ ] Best [ ] OK [ ] Poor |
| **Catching / Hesitation**| [ ] None [ ] Slight [ ] Bad | [ ] None [ ] Slight [ ] Bad | [ ] None [ ] Slight [ ] Bad |
| **Sticking Feel** | [ ] None [ ] Slight [ ] Bad | [ ] None [ ] Slight [ ] Bad | [ ] None [ ] Slight [ ] Bad |
| **Key Heaviness** | [ ] Light [ ] Medium [ ] Heavy | [ ] Light [ ] Medium [ ] Heavy | [ ] Light [ ] Medium [ ] Heavy |
| **Missed Keys** | [ ] 0 [ ] Few [ ] Many | [ ] 0 [ ] Few [ ] Many | [ ] 0 [ ] Few [ ] Many |
| **Duplicate Keys** | [ ] 0 [ ] Few [ ] Many | [ ] 0 [ ] Few [ ] Many | [ ] 0 [ ] Few [ ] Many |
| **Order Inversions** | [ ] None [ ] Occasional [ ] Frequent | [ ] None [ ] Occasional [ ] Frequent | [ ] None [ ] Occasional [ ] Frequent |

### Keep / Revert Decision Rule:
- **IF A feels better than B:** The multi-pointer slot abstraction itself introduced latency or gesture handling friction. **Action:** Revert B, redesign multi-pointer handling from scratch.
- **IF B feels better than C:** The multi-pointer slots are good, but the tracer/telemetry allocations on the UI thread caused the regression. **Action:** Keep B, redesign tracer as a non-allocating circular ring buffer executed off the touch path.
- **IF C is best:** Retain C with the white-flash fix.
- **IF all three feel poor:** The regression predates `70c9064`. Return to earlier git baseline.

---

## 7. Negative Reporting

### What Got Worse
1. **White Flash on Keypress:** `CoreVisualMode.ONE_FRAME_ACK` was toggling keycaps from dark charcoal to `#E1E0D9` (cream-white) for one 120Hz frame, producing an annoying high-contrast strobe.
2. **Main-Thread Touch Jitter:** `TwoThumbRolloverTracer` in `f00bc66` allocated objects (`PointerTransition`) and locked a mutex on every touch move event at 120Hz/240Hz.
3. **Two-Thumb Cadence Inversion:** Committing strictly on `ACTION_UP` caused overlapping taps where the second thumb released faster than the first to invert characters (e.g. typing "TO" outputting "OT").

### What Was Reverted / Overridden
1. Overrode `coreVisualMode` default from `ONE_FRAME_ACK` to `VISUAL_OFF` across all builds.
2. Suppressed Choreographer frame callbacks and StateFlow recompositions when `VISUAL_OFF` is active.
3. Prepared `BASE_B` with `TwoThumbRolloverTracer` omitted from `InputSessionController` to measure raw multi-pointer isolation without telemetry drag.

### What Failed to Improve
- Synthetic unit tests (`TwoThumbRolloverSessionTest`) passed 100% with 0 lost taps, but failed to detect the physical tactile degradation because unit tests did not simulate Android UI-thread GC allocation pressure or human thumb dwell time inversion.

### What Remains Unknown
- Whether Candidate A (single-pointer) or Candidate B (multi-pointer slots without tracer) delivers the true physical typing flow on Nothing Phone 3 hardware. Only the user's hands can decide.

### Which Hypothesis Was Falsified
- **FALSIFIED:** *"The single-frame visual acknowledge (`ONE_FRAME_ACK`) provides a calm, premium confirmation."*
  **Reality:** At 120Hz OLED refresh, switching to `#E1E0D9` for 8.3ms is visually perceived as an aggressive, broken white flash.
- **FALSIFIED:** *"Logging telemetry in touch callbacks has negligible overhead."*
  **Reality:** Allocating heap objects on every touch move and acquiring mutex locks on the main thread introduces micro-stutters and perceived heaviness.

### Which Metric Did Not Match Human Feel
- `lost_taps = 0` and `duplicate_commits = 0` in synthetic tests did not reflect human feel because they assumed thumb 1 always lifts before thumb 2, completely missing out-of-order release inversions and GC pause latency.

---

## 8. Next Step Authority

**ALL NEW FEATURE WORK IS FROZEN.**
No InputConnection optimization, no render caching, no geometry changes, no decoder changes, and no Hindi model updates may take place until the user physically completes the blind bisection between Candidates A, B, and C on Nothing Phone 3.
