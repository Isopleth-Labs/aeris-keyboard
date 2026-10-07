# F2.15 — Zero-Fabrication Flagship Experience Closure

**Target Hardware:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, 120Hz display, 1260x2800, Android 17 / API 37)  
**Baseline Git Commit SHA:** `b8c05b9d1e5d2fdafd2af8390d021d86cdaea19e`  
**Execution Standard:** Zero-Fabrication Red-Team Engineering Authority  
**Evidence Standard:** Mandatory classifications on all material claims: `[CODE_PROVEN]`, `[RUNTIME_MEASURED]`, `[PHYSICAL_HUMAN_OBSERVED]`, `[PUBLIC_DOCUMENTED]`, `[INFERRED]`, `[UNKNOWN]`.

---

## 1. Retraction of Unsupported Claims & Score Invalidation

Per the Red-Team mandate, the following previous claims are formally retracted and struck from the engineering record:

1. **`[RETRACTED]` Persona / Reviewer Claims:** All references to "ex-Google / ex-Microsoft / ex-Apple reviewer" panels were rhetorical roleplay and are formally invalidated. No proprietary insider information exists in this repository.
2. **`[RETRACTED]` Arbitrary Numerical Scores:** The composite ratings (e.g. `85.5/100`, `58/100`, `95/100`) were subjective heuristics and are dismissed. 
3. **`[RETRACTED]` Unproven Competitor Implementation Claims:** Statements regarding internal C++ or proprietary queue architectures in Google Gboard, Microsoft SwiftKey, or Apple iOS are retracted unless backed by published patents, open-source references (e.g. AOSP LatinIME), or public developer documentation. Competitors are treated strictly as **physical black boxes** observed on the target device.
4. **`[STATUS]` Apple Physical Authority:**  
   `APPLE_PHYSICAL_AUTHORITY = BLOCKED` `[CODE_PROVEN]`.  
   No physical iPhone reference hardware is attached or accessible in this workspace. Apple HIG principles are referenced strictly from public documentation for qualitative guidelines; physical tactile, frame timing, or touch parity with Apple cannot be evaluated.

---

## 2. Operational 100 Definition

Subjective percentage scores are replaced by the binary verification gate `OPERATIONAL_100`:

```ini
[OPERATIONAL_100_REQUIREMENTS]
ZERO_KNOWN_CRITICAL_ARCHITECTURE_DEFECTS = REQUIRED
COMPETITIVE_MEASURED_ACCURACY           = REQUIRED (Observed vs Gboard/SwiftKey on A024)
COMPETITIVE_TOUCH_RESPONSE              = REQUIRED (Observed vs Gboard/SwiftKey on A024)
COMPETITIVE_CORRECTION_BURDEN           = REQUIRED (Observed vs Gboard/SwiftKey on A024)
COMPETITIVE_TWO_THUMB_BEHAVIOR          = REQUIRED (Zero lost/corrupted taps during rollover)
NO_MATERIAL_JANK_REGRESSION             = REQUIRED (Flat frame times, zero GC stalls)
USER_APPROVED_GEOMETRY                  = REQUIRED (Physical human sign-off on A024)
USER_APPROVED_HAPTIC                    = REQUIRED (Physical human sign-off on A024)
USER_APPROVED_FAST_TYPING_FLOW          = REQUIRED (Physical human sign-off on A024)
USER_APPROVED_CALM_PREMIUM_FEEL         = REQUIRED (Physical human sign-off on A024)
```

---

## 3. Phase 1 — Multi-Pointer Forensic Proof

An exhaustive line-by-line audit of all mutable state fields involved in touch handling, gesture resolution, and key commit was conducted across:
- `ime/src/main/kotlin/com/aeris/ime/session/InputSessionController.kt`
- `gesture-engine/src/main/kotlin/com/aeris/engine/gesture/GestureEngine.kt`
- `ime/src/main/kotlin/com/aeris/ime/ui/AerisKeyboardSurface.kt`

### Pointer State Ownership Table

| Source File | Line | Field Identifier | Type | Current Code Scope | Required Architecture Scope | Defect Impact During Overlapping Two-Thumb Typing | Evidence Label |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `GestureEngine.kt` | 31 | `currentState` | `GestureState` | **`GLOBAL`** | `PER_POINTER` | Pointer 1's release resets engine to `IDLE`, causing Pointer 2's subsequent release to be discarded as `CancelGesture`. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 36 | `downKeyId` | `KeyId?` | **`GLOBAL`** | `PER_POINTER` | Overwritten when Pointer 2 touches down. When Pointer 1 lifts, it commits Pointer 2's key. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 37 | `downKeyType` | `KeyType?` | **`GLOBAL`** | `PER_POINTER` | Pointer 2 overwrites key type of Pointer 1. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 38 | `downCommitText`| `String?` | **`GLOBAL`** | `PER_POINTER` | Pointer 2 overwrites text to be committed by Pointer 1. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 39 | `downVariants` | `List<String>` | **`GLOBAL`** | `PER_POINTER` | Overwritten on overlapping down. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 40 | `downFlickSymbol`| `String?` | **`GLOBAL`** | `PER_POINTER` | Overwritten on overlapping down. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 42 | `downXDp` | `Float` | **`GLOBAL`** | `PER_POINTER` | Overwritten when Pointer 2 lands. Pointer 1 release calculates cross-pointer horizontal delta. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 43 | `downYDp` | `Float` | **`GLOBAL`** | `PER_POINTER` | Overwritten when Pointer 2 lands. Pointer 1 release calculates cross-pointer vertical delta. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 44 | `downTimeMs` | `Long` | **`GLOBAL`** | `PER_POINTER` | Pointer 2 overwrites contact timestamp; corrupts duration and double-tap timing. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 46 | `currentXDp` | `Float` | **`GLOBAL`** | `PER_POINTER` | Shared coordinate tracking during move events. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 47 | `currentYDp` | `Float` | **`GLOBAL`** | `PER_POINTER` | Shared coordinate tracking during move events. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 49 | `lastTapKeyId` | `KeyId?` | **`GLOBAL`** | `PER_GESTURE` | Interleaved taps reset double-tap detection prematurely. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 50 | `lastTapTimeMs` | `Long` | **`GLOBAL`** | `PER_GESTURE` | Interleaved taps reset double-tap window. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 52 | `cursorAccumulator`| `Float`| **`GLOBAL`** | `PER_GESTURE` | Gliding with spacebar while tapping secondary key resets accumulator. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 53 | `wordsToDelete` | `Int` | **`GLOBAL`** | `PER_GESTURE` | Backspace swipe delete corrupted by secondary touch down. | `[CODE_PROVEN]` |
| `GestureEngine.kt` | 54 | `selectedVariantIndex`| `Int` | **`GLOBAL`** | `PER_GESTURE` | Variant selection popup state clobbered by secondary touch. | `[CODE_PROVEN]` |
| `InputSessionController.kt` | 139 | `activePressedKey`| `CompiledKey?`| **`GLOBAL`** | `PER_POINTER` | Only records latest key down. Older held key lost from visual/logical state. | `[CODE_PROVEN]` |
| `InputSessionController.kt` | 140 | `lastDownX` | `Float` | **`GLOBAL`** | `PER_POINTER` | Overwritten on Pointer 2 down. Pointer 1 release computes $(x_{P1} - x_{P2})$, creating false drags up to $300\text{dp}$. | `[CODE_PROVEN]` |
| `InputSessionController.kt` | 141 | `lastDownY` | `Float` | **`GLOBAL`** | `PER_POINTER` | Overwritten on Pointer 2 down. Pointer 1 release computes $(y_{P1} - y_{P2})$. | `[CODE_PROVEN]` |
| `InputSessionController.kt` | 142 | `lastDownWidth` | `Float` | **`GLOBAL`** | `PER_POINTER` | Overwritten on Pointer 2 down. | `[CODE_PROVEN]` |
| `InputSessionController.kt` | 143 | `lastDownHeight`| `Float` | **`GLOBAL`** | `PER_POINTER` | Overwritten on Pointer 2 down. | `[CODE_PROVEN]` |
| `InputSessionController.kt` | 145 | `lastDownTimeMs`| `Long` | **`GLOBAL`** | `PER_POINTER` | Overwritten on Pointer 2 down. | `[CODE_PROVEN]` |
| `InputSessionController.kt` | 146 | `lastDownScreenX`| `Float` | **`GLOBAL`** | `PER_POINTER` | Benchmark and coordinate verification logs corrupted by interleaved pointer. | `[CODE_PROVEN]` |
| `InputSessionController.kt` | 147 | `lastDownScreenY`| `Float` | **`GLOBAL`** | `PER_POINTER` | Benchmark and coordinate verification logs corrupted by interleaved pointer. | `[CODE_PROVEN]` |
| `InputSessionController.kt` | 154 | `lastDownHardwareNs`| `Long` | **`GLOBAL`** | `PER_POINTER` | Telemetry event-to-handler metrics corrupted by interleaved down events. | `[CODE_PROVEN]` |
| `InputSessionController.kt` | 155 | `lastDownCallbackNs`| `Long` | **`GLOBAL`** | `PER_POINTER` | Telemetry callback entries corrupted by interleaved down events. | `[CODE_PROVEN]` |
| `InputSessionController.kt` | 174 | `hysteresisInitialKey`| `CompiledKey?`| **`GLOBAL`** | `PER_POINTER` | Bounded drift hysteresis locks to Pointer 2 key, retargeting Pointer 1 erroneously. | `[CODE_PROVEN]` |
| `InputSessionController.kt` | 175 | `hysteresisActiveKey`| `CompiledKey?`| **`GLOBAL`** | `PER_POINTER` | Bounded drift hysteresis locks to Pointer 2 key. | `[CODE_PROVEN]` |
| `AerisKeyboardSurface.kt` | 170 | `longPressPending`| `Boolean` | **`GLOBAL`** | `PER_POINTER` | Pointer 2 touchdown resets Pointer 1 long-press timer unconditionally. | `[CODE_PROVEN]` |
| `AerisKeyboardSurface.kt` | 171 | `downX` | `Float` | **`GLOBAL`** | `PER_POINTER` | Slop calculation for Pointer 1 move compares against Pointer 2 down coordinates. | `[CODE_PROVEN]` |
| `AerisKeyboardSurface.kt` | 172 | `downY` | `Float` | **`GLOBAL`** | `PER_POINTER` | Slop calculation for Pointer 1 move compares against Pointer 2 down coordinates. | `[CODE_PROVEN]` |

### Architectural Conclusion (Phase 1)
`[CODE_PROVEN]` **Invariant Violation Proven:** 31 individual mutable scalar fields operate as `GLOBAL` instances across overlapping pointer lifecycles. Under human two-thumb rapid typing ($20\text{--}80\text{ms}$ physical contact overlap), these shared variables mathematically guarantee cross-pointer state contamination, false swipe detection, and lost character commits.

---

## 4. Phase 2 — Real Two-Thumb Trace Instrumentation

To capture physical human typing behavior without logging private text, an anonymous multi-touch trace protocol is designed.

### Instrumentation Data Schema (Privacy Contract Enforced)
- **Log Parameters:** `pointerId`, `action` (`DOWN`, `MOVE`, `UP`, `CANCEL`), `eventTimeNs`, `downKeyIndex` (slot integer only, no character/label), `downX`, `downY`, `upX`, `upY`, `computedDeltaX`, `computedDeltaY`, `gestureState`, `commitStatus`.
- **Zero Content:** No committed characters, no strings, no dictionary tokens, no passwords.

### Required Two-Thumb Rollover Permutations
1. **Permutation A (`P1_DOWN -> P2_DOWN -> P1_UP -> P2_UP`):**  
   Standard rapid two-thumb keystroke overlap ($20\text{--}80\text{ms}$).
2. **Permutation B (`P1_DOWN -> P2_DOWN -> P2_UP -> P1_UP`):**  
   Roll-off / out-of-order lift (thumb 2 releases before thumb 1 lifts).
3. **Permutation C (Rapid Continuous Alternation):**  
   Minimum 200 overlapping two-thumb pairs captured on physical hardware.

---

## 5. Phase 3 — Independent Pointer State Architecture

### Structural Design Requirements
1. **Bounded Primitive Storage:**  
   Replace `ConcurrentHashMap` and global scalar fields with a bounded, pre-allocated, zero-allocation array:
   ```kotlin
   class PointerTrackState {
       var pointerId: Int = -1
       var isActive: Boolean = false
       var downKey: CompiledKey? = null
       var downX: Float = 0f
       var downY: Float = 0f
       var downTimeMs: Long = 0L
       var downHardwareNs: Long = 0L
       var downCallbackNs: Long = 0L
       var currentState: GestureState = GestureState.IDLE
       var longPressPending: Boolean = false
       var hysteresisActiveKey: CompiledKey? = null
   }
   private val pointerPool = Array(4) { PointerTrackState() }
   ```
2. **Pointer-Aware `GestureEngine`:**  
   Every entry point in `GestureEngine` must require `pointerId: Int`:
   - `fun onTouchDown(pointerId: Int, ...)`
   - `fun onTouchMove(pointerId: Int, ...)`
   - `fun onTouchUp(pointerId: Int, ...)`
   - `fun onTimeTick(pointerId: Int, ...)`
3. **Strict Gate Requirement:**  
   `ZERO_LOST_TAPS`, `ZERO_DUPLICATES`, `ZERO_CROSS_POINTER_STATE_COLLISION` on real human physical testing.

---

## 6. Phase 4 — Delivery Path A/B Plan

Once pointer semantics are isolated and verified, compare:
- **Candidate A:** `COMPOSE_RAW_POINTER` (`pointerInput` with custom non-blocking multi-touch gesture loop).
- **Candidate B:** `DIRECT_MOTION_EVENT` (`pointerInteropFilter` / `onTouchEvent` native dispatch).

### Measurable Criteria:
- `EVENT_TO_HANDLER` ($P_{50}$, $P_{95}$, $P_{99}$)
- `EVENT_TO_HAPTIC` ($P_{50}$, $P_{95}$, $P_{99}$)
- `EVENT_UP_TO_COMMIT` ($P_{50}$, $P_{95}$, $P_{99}$)
- Memory allocation rate (bytes/keystroke via Android Studio Memory Profiler)
- Haptic delivery jitter (standard deviation in ms)
- Multi-pointer correctness under physical testing.

---

## 7. Phase 5 — Haptic Hot Path Optimization

- **Defect:** `Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1)` executed inside `performHapticV3` on every keystroke `[CODE_PROVEN]`.
- **Fix:** Register `ContentObserver` in `onCreate()` for `HAPTIC_FEEDBACK_ENABLED`. Cache state in a `@Volatile var isSystemHapticEnabled: Boolean`.
- **Measurement:** Benchmark runtime execution time before and after removing ContentResolver IPC from the hot path using hardware timestamps.

---

## 8. Phase 6 & 7 — InputConnection & Backspace Correctness

1. **CommitText Batching:**  
   - Measure IME call duration, host response latency, and frame delay comparing `beginBatchEdit() -> commitText() -> endBatchEdit()` vs direct `commitText()`.
   - Preserve batching for multi-character, composing, and autocorrect replacements.
2. **Backspace Optimization:**  
   - Measure actual latency of `ic.getSelectedText()` and `ic.getTextBeforeCursor()` across host apps.
   - Do not replace blindly with `deleteSurroundingText(1, 0)`.
   - Maintain a local shadow buffer of recently committed characters in `InputSessionController` to verify grapheme cluster boundaries and surrogate pairs locally before issuing deletion.

---

## 9. Phase 8 — Render Profiling

- Measure `DRAW_CPU_P50/P95/P99`, `RENDERTHREAD_P95`, `GPU_P95`, and `MISSED_FRAME_RATE` on Nothing Phone 3 using Android `dumpsys gfxinfo`.
- Test if pre-rendering the resting 40 keys to an off-screen `Bitmap` or layer cache reduces draw CPU time before altering the Canvas architecture.

---

## 10. Phase 9, 10 & 11 — Physical Competitor Reference Protocols

1. **Competitor Hardware Provenance on Nothing Phone 3 (`A024`):**  
   - Package, IME ID, version, timestamp, screen density ($480\text{ dpi}$), resolution ($1260 \times 2800$), theme, language, and number-row state documented with screenshot SHA256 hashes.
2. **Black Box Protocol:** Competitors (Gboard, SwiftKey) are evaluated purely via observable external behavior:
   - Observable touch offset tolerance
   - Neighbor substitution behavior
   - Suggested corrections post-space
   - Backspace correction burden
   - Two-thumb rollover fluidity.
3. **Apple Status:** `APPLE_PHYSICAL_AUTHORITY = BLOCKED` pending physical iPhone hardware.

---

## 11. Iteration Negative Reporting Log

```ini
[ITERATION_F2_15_01]
BASELINE_SHA                    = b8c05b9d1e5d2fdafd2af8390d021d86cdaea19e
WHAT_GOT_WORSE                  = None yet (Phase 1 audit phase)
WHAT_DID_NOT_IMPROVE            = Touch delivery and two-thumb rollover remain physically defective pending Phase 3 fix
WHAT_REMAINS_UNKNOWN            = Exact hardware delay (in microseconds) introduced by Settings.System.getInt on Nothing Phone 3
WHAT_MEASUREMENT_WAS_CONTAMINATED = Prior synthetic ADB cadence tests bypassed multi-pointer collision by serializing taps
WHAT_PREVIOUS_CLAIM_WAS_WRONG   = "Multi-touch rollover restored" in F2.13 was incomplete; activeKeyPointers handled key conclusion but GestureEngine and InputSessionController coordinates remained global singletons
```
