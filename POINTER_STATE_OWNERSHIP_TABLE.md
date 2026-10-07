# Pointer State Ownership Audit Table

**Document Authority:** F2.15R2 Forensic Engineering & Input Architecture  
**Target Hardware:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 15/17, 120Hz Display)  
**Standard:** Strict Multi-Pointer Isolation & Rollover Safety  
**Classification Types:** `GLOBAL`, `PER_POINTER`, `PER_OVERLAP_CLUSTER`, `PER_SESSION`

---

## 1. Executive Summary of Findings

During rapid two-thumb typing, touches frequently overlap in time (e.g., Thumb 1 contacts key **T** before Thumb 2 contacts key **O**, with both thumbs simultaneously contacting the screen for 20–80ms).

An exhaustive audit of mutable state across [InputSessionController.kt](file:///ime/src/main/kotlin/com/aeris/ime/session/InputSessionController.kt), [GestureEngine.kt](file:///gesture-engine/src/main/kotlin/com/aeris/engine/gesture/GestureEngine.kt), and [AerisKeyboardSurface.kt](file:///ime/src/main/kotlin/com/aeris/ime/ui/AerisKeyboardSurface.kt) revealed that while [GestureEngine.kt](file:///gesture-engine/src/main/kotlin/com/aeris/engine/gesture/GestureEngine.kt) successfully partitioned pointer states into `Array(10) { PointerGestureState() }`, **[InputSessionController.kt](file:///ime/src/main/kotlin/com/aeris/ime/session/InputSessionController.kt) retained multiple accidental GLOBAL mutable variables.**

### Critical Defect Summary (`[CODE_PROVEN]`)
1. **P0 Cross-Pointer Evidence Overwrite:** `latestTouchObservation` was maintained as a single global variable on `InputSessionController`. When P2 touched down, P2's touch likelihood distribution overwrote `latestTouchObservation`. When P1 subsequently lifted, P1 was evaluated against P2's spatial coordinates and probabilities.
2. **P0 Global Hysteresis Contamination:** Alongside per-track hysteresis fields, `InputSessionController` maintained global `hysteresisInitialKey`, `hysteresisActiveKey`, and `hysteresisCandidateKey`. P2's touch down contaminated the hysteresis baseline for P1.
3. **P0 Active Key Collision:** `activePressedKey` was stored as a single global variable. P2 down replaced P1's active key reference.
4. **P0 Overlap Order Inversion:** Character commitment occurs strictly upon `ACTION_UP` inside `onTouchUp`. If P2 has a shorter contact dwell time than P1, P2 commits before P1, inverting typing intent (e.g. typing "TO" outputs "OT").

---

## 2. Interaction State Audit & Classification Matrix

| Field Name | Owning Component | Current Implementation Scope | Intended Architectural Scope | Defect Severity | Forensic Analysis & Failure Mechanism |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `downKey` | `GestureEngine` | `PER_POINTER` (`p.downKeyId`) | `PER_POINTER` | **SAFE** | Isolated in `PointerGestureState`. |
| `downKey` / `activePressedKey` | `InputSessionController` | **`GLOBAL`** (`activePressedKey`) + `PER_POINTER` (`track.downKey`) | `PER_POINTER` | **P0 BUG** | `activePressedKey` is overwritten by P2 on down. Fallback resolution in `ensureTouchObservation` retrieves P2's key for P1. |
| `downX` / `downY` | `GestureEngine` | `PER_POINTER` (`p.downXDp/Y`) | `PER_POINTER` | **SAFE** | Isolated in `PointerGestureState`. |
| `downX` / `downY` | `InputSessionController` | **`GLOBAL`** (`lastDownX/Y`) + `PER_POINTER` (`track.downX/Y`) | `PER_POINTER` | **P1 BUG** | Global `lastDownX/Y` used as fallback when pointer slot is recycled or inactive. Overwritten by P2. |
| `currentX` / `currentY` | `GestureEngine` | `PER_POINTER` (`p.lastXDp/Y`) | `PER_POINTER` | **SAFE** | Updated per pointer ID. |
| `currentX` / `currentY` | `InputSessionController` | `PER_POINTER` (`track.currentX/Y`) | `PER_POINTER` | **SAFE** | Maintained per pointer track. |
| `downTime` | `GestureEngine` | `PER_POINTER` (`p.downTimeMs`) | `PER_POINTER` | **SAFE** | Stored in `PointerGestureState`. |
| `downTime` | `InputSessionController` | **`GLOBAL`** (`lastDownTimeMs`) + `PER_POINTER` (`track.downTimeMs`) | `PER_POINTER` | **P1 BUG** | `lastDownTimeMs` is overwritten by P2; used in `TouchObservation` creation for P1. |
| `pointerId` | `GestureEngine` & `Session` | `PER_POINTER` | `PER_POINTER` | **SAFE** | Passed explicitly through dispatch pipeline. |
| `gestureState` | `GestureEngine` | `PER_POINTER` (`p.currentState`) | `PER_POINTER` | **SAFE** | Isolated state machine per pointer slot. |
| `tapEligibility` | `GestureEngine` | `PER_POINTER` | `PER_POINTER` | **SAFE** | Evaluated on pointer state (`PRESSED` or `TAP_CANDIDATE`). |
| `longPressState` | `GestureEngine` | `PER_POINTER` (`p.longPressFired`) | `PER_POINTER` | **SAFE** | Tracked per slot. |
| `longPressRunnable` | `AerisKeyboardSurface` | **`GLOBAL`** (Single Runnable) | `PER_POINTER` | **P1 BUG** | If P1 triggers long press timer, P2 touch down can cancel or interfere with P1's scheduled runnable. |
| `cancelState` | `GestureEngine` | `PER_POINTER` | `PER_POINTER` | **SAFE** | `ACTION_CANCEL` updates slot state. |
| `hysteresisInitialKey` | `InputSessionController` | **`GLOBAL`** (`hysteresisInitialKey`) + `PER_POINTER` (`track.hysteresisInitialKey`) | `PER_POINTER` | **P0 BUG** | Global mirrors exist on controller; fallback queries read global state corrupted by P2. |
| `hysteresisActiveKey` | `InputSessionController` | **`GLOBAL`** (`hysteresisActiveKey`) + `PER_POINTER` (`track.hysteresisActiveKey`) | `PER_POINTER` | **P0 BUG** | P2 down sets `hysteresisActiveKey = key2`. P1 move checks against `key2` instead of `key1`. |
| `hysteresisCandidate` | `InputSessionController` | **`GLOBAL`** (`hysteresisCandidateKey`) + `PER_POINTER` | `PER_POINTER` | **P0 BUG** | Global candidate and timestamp overwritten on concurrent finger movement. |
| `pressedVisualState` | `RenderState` | **`GLOBAL`** (`pressedKeyId: KeyId?`) | `PER_OVERLAP_CLUSTER` or `VISUAL_OFF` | **P0 BUG (Under ONE_FRAME_ACK)** | Only 1 key ID can be visually represented. In `VISUAL_OFF`, forced to `null` to eliminate visual strobe. |
| `hapticFired` | `InputSessionController` | `PER_POINTER` (Triggered on DOWN) | `PER_POINTER` | **SAFE** | Single-fire assertion: exactly 1 request per valid touch-down. No haptic on MOVE or UP. |
| `commitState` / `commitOrder` | `InputSessionController` | **`ACTION_UP` STRICT RELEASE ORDER** | **`PER_OVERLAP_CLUSTER` (Arbiter)** | **P0 ARCHITECTURAL BUG** | Overlap Order Inversion: If P1 down precedes P2 down, but P2 lifts before P1, output is inverted. |
| `releaseState` | `InputSessionController` | `PER_POINTER` (`activeKeyPointers`) | `PER_POINTER` | **SAFE** | Slots removed upon UP. |
| `latestTouchObservation`| `InputSessionController` | **`GLOBAL`** (`latestTouchObservation`) | `PER_POINTER` | **P0 BUG** | Cross-pointer evidence contamination during spatial decoder candidate ranking. |
| `backspaceRepeatJob` | `InputSessionController` | **`GLOBAL`** (`backspaceRepeatJob`) | `PER_POINTER` | **P1 BUG** | Tied to `activeBackspacePointerId`. Cancels cleanly, but needs explicit pointer affinity. |
| `hasRepeatedDuringHold`| `InputSessionController` | **`GLOBAL`** (`hasRepeatedDuringCurrentHold`) | `PER_POINTER` | **P1 BUG** | Global flag reset can interfere if second thumb interacts while backspace is held. |
| `transliterationTouches`| `InputSessionController` | **`GLOBAL`** (`currentTransliterationTouches`) | `PER_SESSION` | **SAFE** | Linear token sequence accumulator for active composition word. |

---

## 3. Required Remediation Architecture (Phase 6 / OverlapCluster Model)

To eliminate all P0 defects identified above:
1. **Eradicate Global Touch Mirrors:** Remove all global `activePressedKey`, `lastDownX/Y`, `hysteresisInitialKey`, `hysteresisActiveKey`, and `latestTouchObservation` variables from `InputSessionController.kt`. All access MUST resolve strictly through `getPointerTrack(pointerId)`.
2. **Per-Pointer Touch Observation:** `TouchObservation` must be stored directly inside `PointerSlot` (e.g. `track.touchObservation`), guaranteeing that Thumb 1 and Thumb 2 never overwrite each other's spatial likelihood vectors.
3. **Per-Pointer Long Press Runners:** Schedule long-press detection independently per pointer slot ID.
4. **Design Overlap Tap Arbiter (Phase 6/7):** Preserve user down-intent order for character taps within an overlap cluster without delaying release or breaking gesture semantics.
