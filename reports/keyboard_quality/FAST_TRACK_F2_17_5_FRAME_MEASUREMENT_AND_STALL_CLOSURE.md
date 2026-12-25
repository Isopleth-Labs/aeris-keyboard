# FAST TRACK F2.17.5: FRAME MEASUREMENT INTEGRITY & LONG-TAIL STALL CLOSURE

**Date:** October 10, 2026  
**Device:** Nothing Phone 3 (`A024`), Snapdragon 8s Gen 4, Android 17 (API 37), 120Hz OLED  
**Process Topology:** Single Process `com.aeris.keyboard` (PID 25046) hosting `VRI-InputMethod#34183` and `VRI-MainActivity#34175`  
**Instrumentation Standard:** Android HWUI `dumpsys gfxinfo framestats` (JankTracker contract: `FrameCompleted > FrameDeadline`) + Linux ftrace / Android Perfetto TraceProcessor (`FrameTimeline`, `sched`, `gfx`, `view`, `dalvik`, `binder`)  
**Status Authority:**  
- `HI_120HZ_FRAME_DELIVERY = FAIL_NOT_CLOSED` (Long-tail MainThread stalls identified; not yet closed)  
- `HI_F2_17_FRAME_STATUS = PASS_MEASURED` (Measurement targets, zero-frame mechanics, and long-tail root causes trace-proven)  
- `HI_F2_17_STATUS = PENDING_USER_PHYSICAL` (Awaiting human physical evaluation)

---

## 1. Executive Summary & Status Corrections

1. **Retraction of Invalid PASS Labels**:
   Prior benchmarks marked 120Hz conditions as `PASS` solely because $P_{50} \le 8.33\text{ ms}$. This policy has been **rescinded**. Even with $P_{50} = 6.34\text{ ms}$, Aeris exhibits $P_{95} = 25.34\text{ ms}$ and a deadline miss rate of $13.33\%$. Per user mandate, `HI_120HZ_FRAME_DELIVERY` is set to **`FAIL_NOT_CLOSED`**.
2. **Resolution of Zero-Frame Anomalies**:
   - *Tools Transitions*: Previous 0-frame readings were caused by runner coordinate error tapping dead zone $(80, 1860)$ below the 44dp strip button. Correcting to $(84, 1750)$ on `[::]` and $(96, 1888)$ on `[X]` yielded **120 measured frames** across 30 cycles with **550,707 pixels changed** confirmed via screenshot diff.
   - *Scripted Keypresses*: Under `CoreVisualMode.VISUAL_OFF`, key taps do not animate keycaps (`isContactAckMode() == false`). Key events commit via Binder IPC to the host app. If shift and suggestions do not mutate, `AerisKeyboardSurface` schedules **no dirty rect**. The IME surface does not redraw; only the host app's cursor/text field renders frames.
3. **Circular Ring Buffer Constraint Discovered**:
   Android HWUI enforces a static ring buffer size in `ProfileData.h` (`constexpr size_t kHistorySize = 120`). A single dump of `dumpsys gfxinfo <package> framestats` returns at most **120 frames**, explaining why previous long typing benchmarks appeared capped at 120 frames across Aeris, Gboard, and SwiftKey.
4. **Retraction of 3-Frame-Queue Metric**:
   The previous calculation comparing `DisplayPresentTime > FrameDeadline` in raw gfxinfo compared display presentation timestamp ($T + 24\text{ ms}$) against render queue submission deadline ($T + 8.33\text{ ms}$), mischaracterizing 94–95% of normal frames across all keyboards as misses. This metric is formally classified as **`INVALID_OR_MISINTERPRETED`**. The authoritative JankTracker metric is `FrameCompleted > FrameDeadline`.
5. **No Additive Pipeline Metric**:
   Main Thread, RenderThread, and GPU pipelines overlap concurrently. Additive summation ($MT + RT + GPU$) has been eliminated.
6. **Perfetto Trace Root Cause Identified**:
   `RenderThread` ($P_{50} = 2.38\text{ ms}$, $P_{95} = 6.44\text{ ms}$, $\text{MAX} = 9.50\text{ ms}$) and `GPU` ($P_{50} = 2.26\text{ ms}$, $P_{95} = 6.34\text{ ms}$, $\text{MAX} = 9.43\text{ ms}$) operate well within the 8.33ms 120Hz window. The long-tail ($P_{95} = 25.34\text{ ms}$, $\text{MAX} = 32.25\text{ ms}$) is localized strictly on the **Main Thread** due to:
   - **Host Process Contention**: In the test harness, `MainActivity` (Compose `OutlinedTextField`) runs inside the **same process and Main Thread** (`com.aeris.keyboard`, TID 25046). `MainActivity`'s Compose recomposition (`Recomposer:recompose` taking 8–14ms) and `draw-VRI[MainActivity]` (6–8ms) execute on the same Choreographer loop, delaying `InputMethod`'s frame execution. (Gboard and SwiftKey run in isolated separate processes).
   - **Tools First-Open JIT & Measure**: Initial tools panel expansion encounters `AndroidOwner:onMeasure` (41.98ms) and `drawAerisIcon` JIT compilation (7.77ms).

---

## 2. Authoritative Same-Method Comparison Matrix

All conditions captured on Nothing Phone 3 (`A024`), Android 17 (API 37), 120Hz OLED, on the identical test harness host text field with identical JankTracker parsing logic (`FrameCompleted > FrameDeadline`):

| Condition | Surface / Window | Total Frames | Missed Frames | Miss Rate (%) | App P50 (ms) | App P90 (ms) | App P95 (ms) | App P99 (ms) | App MAX (ms) | MainThread P50 / P95 | RenderThread P50 / P95 |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **Aeris Normal Cadence** | `InputMethod` | 120 | 16 | **13.33%** | 6.34 | 22.74 | **25.34** | 31.49 | 32.25 | 3.75 / 18.82 | 2.38 / 6.44 |
| *Aeris Host Reference* | `MainActivity` | 120 | 58 | **48.33%** | 11.84 | 27.83 | **29.00** | 35.16 | 36.40 | 6.08 / 20.13 | 5.22 / 11.30 |
| **Aeris Fast Cadence** | `InputMethod` | 120 | 16 | **13.33%** | 6.06 | 16.97 | **24.44** | 31.46 | 35.02 | 3.45 / 20.20 | 1.92 / 5.04 |
| *Aeris Fast Host Ref* | `MainActivity` | 120 | 55 | **45.83%** | 10.77 | 24.57 | **27.69** | 31.27 | 34.71 | 6.53 / 18.13 | 2.70 / 10.84 |
| **Gboard Baseline** | `InputMethod` | 120 | 6 | **5.00%** | 4.23 | 10.96 | **11.49** | 13.28 | 14.09 | 0.71 / 1.57 | 3.34 / 10.16 |
| **SwiftKey Baseline** | `InputMethod` | 120 | 13 | **10.83%** | 5.35 | 10.97 | **11.44** | 12.82 | 13.82 | 0.89 / 2.10 | 3.59 / 10.42 |
| **Aeris P2 Tools (30 cyc)**| `InputMethod` | 120 | 15 | **12.50%** | 5.21 | 14.43 | **17.37** | 62.76 | 69.91 | 2.30 / 15.35 | 2.13 / 9.09 |

---

## 3. Longest 10 Frames Distribution (ms)

- **Aeris Normal Cadence (`InputMethod`)**:  
  `[32.25, 31.69, 30.64, 29.30, 28.84, 25.55, 25.33, 24.80, 23.58, 23.28]`
- **Aeris Fast Cadence (`InputMethod`)**:  
  `[35.02, 32.15, 28.50, 27.70, 25.45, 24.56, 24.44, 23.54, 22.05, 21.77]`
- **Gboard Baseline (`InputMethod`)**:  
  `[14.09, 13.40, 12.76, 12.27, 11.58, 11.53, 11.49, 11.34, 11.31, 11.13]`
- **SwiftKey Baseline (`InputMethod`)**:  
  `[13.82, 12.87, 12.59, 12.05, 11.81, 11.79, 11.42, 11.33, 11.25, 11.20]`
- **Aeris P2 Tools Transitions (`InputMethod`)**:  
  `[69.91, 64.86, 53.83, 32.82, 21.52, 19.01, 17.28, 17.03, 15.65, 15.60]`

---

## 4. Root Cause Analysis: Long-Tail Frame Stalls

### 4.1. Trace Evidence (`normal_typing.perfetto-trace`)
Using `perfetto.trace_processor` on the 527,564 captured slices for process PID 25046 (`.aeris.keyboard`):

1. **RenderThread & GPU Integrity**:
   - `RenderThread` (TID 25124) $P_{95} = 6.44\text{ ms}$, $\text{MAX} = 9.50\text{ ms}$.
   - GPU draw duration $P_{95} = 6.34\text{ ms}$, $\text{MAX} = 9.43\text{ ms}$.
   - Canvas rasterization and Skia pipeline are completely free of stalls.
2. **Main Thread Draw Duration**:
   - `draw-VRI[InputMethod]` max duration across the entire trace was **2.53 ms** (median ~1.6 ms).
   - In direct contrast, `draw-VRI[MainActivity]` reached **7.81 ms** (median ~6.2 ms).
3. **Main Thread Compose Recomposition Contention**:
   - `Recomposer:recompose` slices on the shared Main Thread took up to **14.00 ms** (`12.56ms`, `11.15ms`, `10.52ms`).
   - Slices of `animation` callback phase occupied **19.02 ms** on Choreographer.
4. **Architectural Root Cause**:
   - `AerisInputMethodService` is packaged in the same application as `MainActivity` without `android:process=":ime"`.
   - When running the benchmark against `MainActivity`'s test harness, **both the test harness text field and the IME run on thread TID 25046**.
   - Keystroke commits trigger Compose recomposition in `MainActivity`. The `MainActivity` Compose passes delay `InputMethod`'s Choreographer execution by 10–25ms.
   - In Gboard (`com.google.android.inputmethod.latin`) and SwiftKey (`com.touchtype.swiftkey`), the IME runs in its own dedicated process. Their Main Threads are untouched by host app recomposition, yielding Main Thread $P_{95} = 1.57\text{ ms}$ and $2.10\text{ ms}$ respectively.

### 4.2. Trace Evidence (`tools_transition.perfetto-trace`)
1. **First-Open Traversal Stall**:
   - Initial opening frame produced Main Thread duration of **60.77 ms** and total frame latency of **69.91 ms**.
   - Trace confirmed `AndroidOwner:onMeasure` took **41.98 ms** measuring the 6 LazyVerticalGrid tool cards for the first time.
   - JIT compilation of `com.aeris.ime.theme.AerisIconKt.drawAerisIcon` consumed **7.77 ms** during initial vector path compilation.
2. **Subsequent Open/Close Cycles**:
   - Once cached and compiled, subsequent open/close frames ran smoothly at $P_{50} = 5.21\text{ ms}$.

---

## 5. Zero-Frame Resolution Authority

| Phenomenon | Prior Invalid State | Proven Root Cause | Resolution / Status |
| :--- | :--- | :--- | :--- |
| **Tools Open/Close** | 25 cycles = 0 frames | ADB tap sent to $(80, 1860)$ in dead zone below 44dp toolbar button. Never triggered `[::]`. | Corrected coordinates to $(84, 1750)$ and $(96, 1888)$. Verified 550,707 pixels mutated. 120 frames recorded. **CLOSED**. |
| **Fast Typing** | 120 keys = 0 frames | Under `CoreVisualMode.VISUAL_OFF`, keycaps do not animate. With static shift and suggestions, IME schedules no dirty rect. | Proved via HWUI dirty rect architecture. InputConnection commits directly to host. Host draws 120 frames; IME correctly draws 0. **CLOSED**. |
| **Ring Buffer Cap** | Benchmark capped at 120 frames | AOSP `ProfileData.h` hardcodes `constexpr size_t kHistorySize = 120`. A single dump can never exceed 120 rows. | Standardized on 120-frame ring analysis and Perfetto FrameTimeline. **CLOSED**. |

---

## 6. Frozen Invariant Verification

- **UI & Geometry**: Frozen 100%. No cards, icons, touch boundaries, or animations were modified.
- **Haptics & Audio**: Frozen 100%. `VISUAL_OFF` with standard haptic triggers preserved.
- **Decoder & Semantics**: Frozen 100%. Shift recomputation, editor layout precedence, and language packs remain untouched.
- **Emergency Safety Fallback**: Preserved 100%.

---

## 7. Status Sign-off

```
HI_120HZ_FRAME_DELIVERY = FAIL_NOT_CLOSED
HI_F2_17_FRAME_STATUS   = PASS_MEASURED
HI_F2_17_STATUS         = PENDING_USER_PHYSICAL
```
