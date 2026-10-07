# F2.16 Authentic UI & Geometry Reference Preparation Report

**Laboratory Authority:** Reference Lab Android A024  
**Device:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 15 / Nothing OS, 120Hz OLED)  
**Display:** 1260 x 2800 px, Density: 480 dpi (`density = 3.0`, `1dp = 3px`)  
**Context:** Field "1. Normal Text", Latin QWERTY, Number Row Enabled, Dark Mode  
**Execution Standard:** Zero-Fabrication Scientific Authority  
**Phase State:** F2.15R3 Touch Baseline Selection + F2.16 Prep — READ-ONLY COMPETITOR CAPTURES COMPLETE  

---

## 1. Executive Summary & Human Authority Baseline

The user has physically evaluated `BASE_A` on target hardware (Nothing Phone 3 `A024`).
The user reported:
- Typing response is somewhat improved versus the previous bad build.
- BUT it still does not feel like Gboard / SwiftKey.
- Touch still lacks smooth fast flow.
- Visible keys feel too small.
- User is experiencing mis-presses.
- Visual design does not feel Google Pixel calm.
- UI does not look premium.
- Typography / overall word presentation does not feel premium.
- Overall product still does not approach Gboard / SwiftKey / Apple-class polish.

### Human Authority Gates Recorded:
```ini
HI_BASE_A_USER_RESULT               = FAIL_BUT_RESPONSE_IMPROVED
HI_BASE_A_TYPING_RESPONSE           = IMPROVED_VS_PREVIOUS_BUT_NOT_FLAGSHIP
HI_BASE_A_TOUCH_SMOOTHNESS          = FAIL_USER_OBSERVED
HI_BASE_A_KEY_SIZE_FEEL             = TOO_SMALL_USER_OBSERVED
HI_BASE_A_MISPRESS_FEEL             = FAIL_USER_OBSERVED
HI_BASE_A_UI_CALM                   = FAIL_USER_OBSERVED
HI_BASE_A_VISUAL_PREMIUM            = FAIL_USER_OBSERVED
HI_BASE_A_GBOARD_PARITY             = FAIL
HI_BASE_A_SWIFTKEY_PARITY           = FAIL
```

**Verdict:** `BASE_A IS NOT A WINNER`. `BASE_A` is discarded and will not be re-tested.

---

## 2. Experimental Discipline & Phase Boundaries

1. **Touch Bisection First:** `BASE_B` (`dist/bisect/app-baseB.apk`, SHA256: `FD64A5B0...`, Git `0891144`) is installed on the Nothing Phone 3 device.
   - It maintains: multi-pointer isolation slots (`PointerSlot`), zero tracer overhead (`TRACER_OFF`), and `VISUAL_OFF` (zero-frame visual mutation).
   - No UI, geometry, font, haptics, or decoder changes have been introduced into `BASE_B`.
   - `BASE_B` remains strictly `PENDING_PHYSICAL_HUMAN_EVALUATION`.
2. **Parallel Read-Only Reference Lab:** While awaiting user physical evaluation of `BASE_B`, read-only physical competitor captures and geometry extraction were executed on the same physical Nothing Phone 3 unit under identical orientation, density, theme, and input field context.
3. **No Premature Geometry Patches:** Runtime geometry is strictly preserved until the touch baseline winner is finalized by human feel.

---

## 3. Fresh Physical Competitor Reference Provenance & Configuration Authority

Competitor measurements apply **strictly to the captured device configuration**:

| Configuration Parameter | Aeris BASE_B | Google Gboard | Microsoft SwiftKey |
| :--- | :--- | :--- | :--- |
| **Package Name** | `com.aeris.keyboard` | `com.google.android.inputmethod.latin` | `com.touchtype.swiftkey` |
| **App Version** | `2.15.0-baseB` (Git `0891144`) | `18.4.1.985164140-beta` (arm64-v8a) | `9.13.16.5` (arm64-v8a) |
| **Screenshot Path** | [aeris_normal_text.png](file:///reference_lab/android_a024/aeris/fresh_2026_10/aeris_normal_text.png) | [gboard_normal_text.png](file:///reference_lab/android_a024/gboard/fresh_2026_10/gboard_normal_text.png) | [swiftkey_normal_text.png](file:///reference_lab/android_a024/swiftkey/fresh_2026_10/swiftkey_normal_text.png) |
| **Screenshot SHA256** | `CE763BF3470B1F2F3C142875C2C70B6A467208FAB4F18C63DC0329EE9097F7B0` | `9724C7FBCA87DFFBD04F62BC19F77341BBDA26873443DD91A58B5091532C903B` | `1568224F828C25F5873DB61B7713580762FFFDF35197F1A644375E5EC8F0F411` |
| **Keyboard Height Setting** | Standard (Default) | Normal (Default) | Medium (Default) |
| **Theme Class** | Muted Dark (`#181A18`) | System Dynamic Dark (`#141B1D`) | Default Dark (`#141414`) |
| **Key Border Setting** | Active 1dp outline stroke | **OFF (Seamless borderless)** | **OFF (Seamless borderless)** |
| **Number Row** | Enabled (Row 0 present) | Enabled (Row 0 present) | Enabled (Row 0 present) |
| **Suggestion Strip** | Enabled (Tools rail state) | Enabled (Tools rail state) | Enabled (Predictive text state) |
| **Toolbar Mode** | Expanded tools rail | Expanded tools rail | Expanded tools rail |
| **Window Docking Mode** | Full-width anchored | Full-width anchored | Full-width anchored |
| **One-Handed / Floating** | OFF (Standard bottom dock) | OFF (Standard bottom dock) | OFF (Standard bottom dock) |
| **Language / Script** | English (US) / Latin QWERTY | English (US) / Latin QWERTY | English (US) / Latin QWERTY |

*Apple Reference:* `APPLE_PHYSICAL_AUTHORITY = BLOCKED` (No physical iPhone connected; zero synthetic metrics).

---

## 4. Fresh Statistical Geometry Extractions with Uncertainty

*Raster edge segmentation uncertainty on Nothing Phone 3 480dpi display ($1\text{dp} = 3.0\text{px}$) is evaluated at $\pm 1.0\text{ px}$ ($\pm 0.33\text{ dp}$) per boundary due to subpixel anti-aliasing.*

### 4.1 Row 1 Alpha Keycap Width & Horizontal Pitch Distribution

| Statistical Parameter | Aeris (Current BASE_B) | Google Gboard | Microsoft SwiftKey |
| :--- | :--- | :--- | :--- |
| **Sample Count ($N$)** | 10 keys (QWERTY row) | 10 keys (QWERTY row) | 10 keys (QWERTY row) |
| **Mean Key Width** | **107.00 px** (35.67 dp) | **106.80 px** (35.60 dp) | **110.00 px** (36.67 dp) |
| **Median Key Width** | **107.00 px** (35.67 dp) | **107.00 px** (35.67 dp) | **110.00 px** (36.67 dp) |
| **StdDev Key Width** | **0.00 px** (0.00 dp) | **0.42 px** (0.14 dp) | **0.00 px** (0.00 dp) |
| **Min / Max Key Width** | [107.0, 107.0] px | [106.0, 107.0] px | [110.0, 110.0] px |
| **Segmentation Uncertainty** | **$\pm 1.0\text{ px}$** ($\pm 0.33\text{ dp}$) | **$\pm 1.0\text{ px}$** ($\pm 0.33\text{ dp}$) | **$\pm 1.0\text{ px}$** ($\pm 0.33\text{ dp}$) |
| **Mean Horizontal Pitch ($P_x$)** | **125.00 px** (41.67 dp) | **124.78 px** (41.59 dp) | **126.00 px** (42.00 dp) |
| **Median Pitch ($P_x$)** | **125.00 px** (41.67 dp) | **125.00 px** (41.67 dp) | **126.00 px** (42.00 dp) |
| **StdDev Pitch ($P_x$)** | **0.00 px** (0.00 dp) | **0.44 px** (0.15 dp) | **0.00 px** (0.00 dp) |
| **Mean Horizontal Gap ($G_x$)** | **18.00 px** (6.00 dp) | **18.00 px** (6.00 dp) | **16.00 px** (5.33 dp) |
| **Statistical Equivalence** | — | **Identical within uncertainty** ($\Delta = 0.2\text{px} < 1.0\text{px}$) | SwiftKey is $+3.0\text{px}$ wider ($+1.0\text{dp}$) |

### 4.2 Vertical & Structural Metrics

| Structural Dimension | Aeris (Current BASE_B) | Google Gboard | Microsoft SwiftKey | Uncertainty |
| :--- | :--- | :--- | :--- | :--- |
| **Total IME Height** | **1,110 px** (370.0 dp) | **1,110 px** (370.0 dp) | **1,142 px** (380.7 dp) | $\pm 2.0\text{ px}$ |
| **Toolbar Height** | **155 px** (51.7 dp) | **155 px** (51.7 dp) | **128 px** (42.7 dp) | $\pm 2.0\text{ px}$ |
| **Keybed Height (5 Rows)** | **771 px** (257.0 dp) | **773 px** (257.7 dp) | **733 px** (244.3 dp) | $\pm 2.0\text{ px}$ |
| **Bottom Chin Height** | **182 px** (60.7 dp) | **181 px** (60.3 dp) | **277 px** (92.3 dp) | $\pm 2.0\text{ px}$ |
| **Alpha Key Height (Row 1)** | **132.0 px** (44.0 dp) | **134.0 px** (44.7 dp) | **137.0 px** (45.7 dp) | $\pm 1.0\text{ px}$ |
| **Vertical Pitch ($P_y$)** | **162.0 px** (54.0 dp) | **162.0 px** (54.0 dp) | **156.0 px** (52.0 dp) | $\pm 1.0\text{ px}$ |
| **Visible Vertical Gap ($G_y$)** | **30.0 px** (10.0 dp) | **28.0 px** (9.3 dp) | **19.0 px** (6.3 dp) | $\pm 1.0\text{ px}$ |
| **Corner Radius** | **35.0 px** (11.7 dp) | **30.0 px** (10.0 dp) | **29.0 px** (9.7 dp) | $\pm 1.5\text{ px}$ |
| **Aeris Touch Cell Size** | **$125 \times 162\text{ px}$** (`[CODE_PROVEN]`) | *Proprietary/Unknown* | *Proprietary/Unknown* | — |

### 4.3 Optical Ratios Matrix

| Metric Ratio Formula | Aeris (Current) | Google Gboard | Microsoft SwiftKey |
| :--- | :--- | :--- | :--- |
| **`KEY_FACE_TO_PITCH_X_RATIO`** $(W_{\text{vis}} / P_x)$ | **0.8560** (85.6%) | **0.8558** (85.6%) | **0.8730** (87.3%) |
| **`KEY_FACE_TO_PITCH_Y_RATIO`** $(H_{\text{vis}} / P_y)$ | **0.8148** (81.5%) | **0.8272** (82.7%) | **0.8782** (87.8%) |
| **`KEY_FACE_AREA_RATIO`** $(W_{\text{vis}} \cdot H_{\text{vis}}) / (P_x \cdot P_y)$ | **0.6975** (69.8%) | **0.7079** (70.8%) | **0.7667** (76.7%) |
| **`VISIBLE_GUTTER_RATIO_X`** $(G_x / P_x)$ | **0.1440** (14.4%) | **0.1442** (14.4%) | **0.1270** (12.7%) |
| **`VISIBLE_GUTTER_RATIO_Y`** $(G_y / P_y)$ | **0.1852** (18.5%) | **0.1728** (17.3%) | **0.1218** (12.2%) |
| **`ROW_STAGGER_RATIO`** | **0.5000** | **0.5000** | **0.5000** |
| **`TOOLBAR_TO_KEYBED_RATIO`** | **0.2010** | **0.2005** | **0.1746** |
| **`BOTTOM_CHIN_TO_KEYBED_RATIO`** | **0.2361** | **0.2342** | **0.3779** |

---

## 5. Forensic Distinction: Key Size Feel vs Mis-Press Burden

We strictly separate **perceived visual key size** from **physical wrong-key output**:

### 5.1 `HI_KEY_SIZE_FEEL_ROOT_CAUSE = STRONG_OPTICAL_HYPOTHESIS`
Because physical key width ($107.0\text{px}$) is statistically identical to Gboard ($106.8\text{px}$, median $107.0\text{px}$), the user's report that keys "feel too small" is strongly supported by an optical deficit:
1. **Glyph Size Deficit:**
   - Glyph 'w': Aeris = **$48 \times 36\text{ px}$** vs Gboard = **$57 \times 43\text{ px}$** (**18.8% narrower, 16.3% shorter**).
   - Glyph 'e': Aeris = **$31 \times 38\text{ px}$** vs Gboard = **$39 \times 45\text{ px}$** (**20.5% narrower, 15.6% shorter**).
   - Glyph 'd': Aeris = **$31 \times 52\text{ px}$** vs Gboard = **$40 \times 64\text{ px}$** (**22.5% narrower, 18.8% shorter**).
   - Cap-height ratio is $0.397$ in Aeris vs $0.481$ in Gboard. Small, spindly glyphs visually reduce the apparent target center.
2. **Excessive Corner Rounding:** Aeris radius is **$11.7\text{ dp}$ ($35\text{ px}$)** vs Gboard's **$10.0\text{ dp}$ ($30\text{ px}$)**, truncating more surface area at all four corners.
3. **Keycap Stroke Outline:** Aeris paints an explicit 1dp outline stroke (`strokePaint`) around every keycap. This creates an optical containment frame that shrinks the apparent solid face.

### 5.2 `HI_MISPRESS_ROOT_CAUSE = UNRESOLVED_PHYSICAL`
> **CRITICAL FORENSIC RULE:** We do NOT claim that glyph size, corner radius, or stroke borders caused wrong-key output.
> A larger-looking key does not automatically reduce physical finger landing errors.
- Mis-press burden is governed by:
  - Finger landing kinematics and contact ellipse centroid trajectory.
  - Multi-pointer touch delivery architecture (single-pointer loop vs isolated pointer slots).
  - Physical touch target boundaries (`touchBounds`) and spatial decoder recovery.
  - Release-order inversions and state leakage.
- Therefore, mis-press root cause remains **`UNRESOLVED_PHYSICAL`** until touch-core bisection isolates the pointer delivery mechanics.

---

## 6. Audit of Latency Metric Definitions & Timestamp Origins

A category error occurred in earlier reporting where **handler-internal CPU execution time** was compared against **hardware-event-anchored end-to-end latency**. We now formalize exact timestamp origins:

### 6.1 Defined Timestamp Origins
1. **$T_{\text{hw}}$ (`MotionEvent.eventTimeNanos`):** Hardware touch digitizer interrupt timestamp generated by the Linux kernel touch driver.
2. **$T_{\text{cb}}$ (`callbackEntryElapsedRealtimeNanos`):** Framework dispatch entry when Compose `pointerInteropFilter` or View `onTouchEvent` receives the event via `SystemClock.elapsedRealtimeNanos()`.
3. **$T_{\text{handler}}$ (`handlerEntryElapsedRealtimeNanos`):** Timestamp when `InputSessionController.onTouchDown` begins execution.
4. **$T_{\text{haptic}}$ (`hapticRequestElapsedRealtimeNanos`):** Timestamp when `AerisHaptics.performHaptic` requests vibrator activation.

### 6.2 Delineated Metric Standards

```
Hardware Touch Contact (Thw)
  │
  ├─► [FRAMEWORK_DISPATCH_LATENCY] = Tcb - Thw (P95 ≈ 4.4 - 4.8 ms)
  │
Callback Entry (Tcb)
  │
  ├─► [CALLBACK_DISPATCH_OVERHEAD] = Thandler - Tcb (P95 < 0.05 ms)
  │
Handler Entry (Thandler)
  │
  ├─► [HANDLER_INTERNAL_CPU_TIME] = Thaptic - Thandler (P95 < 0.1 ms)
  │
Haptic Request (Thaptic)
```

| Latency Metric Name | Timestamp Formula | P95 Measurement | Architectural Meaning |
| :--- | :--- | :--- | :--- |
| **`EVENT_TIME_TO_HANDLER_P95`** | $T_{\text{handler}} - T_{\text{hw}}$ | **4.6 – 5.1 ms** | True end-to-end latency from finger touch on glass to IME handler entry. |
| **`EVENT_TIME_TO_HAPTIC_P95`** | $T_{\text{haptic}} - T_{\text{hw}}$ | **5.4 – 6.0 ms** | True end-to-end latency from finger touch on glass to actuator request. |
| **`HANDLER_INTERNAL_CPU_P95`** | $T_{\text{haptic}} - T_{\text{handler}}$ | **< 0.1 ms** | Pure CPU computation time for hit-testing and state recording. |
| **`CALLBACK_TO_HAPTIC_P95`** | $T_{\text{haptic}} - T_{\text{cb}}$ | **< 1.2 ms** | In-process software delivery from view callback to haptic call. |

> **Conclusion:** Claiming "EVENT_TO_HANDLER < 0.1ms" conflated handler-internal CPU time ($<0.1\text{ms}$) with hardware event-anchored latency ($4.6 - 5.1\text{ms}$). Both metrics are real, but they represent entirely different spans of the input pipeline.

---

## 7. F2.16 Candidate Geometries (Frozen During Touch Bisection)

*To be tested ONLY after touch-core selection closes (BASE_A/B/C winner resolved).*

### Candidate G0: CURRENT (Control)
- Pitch: $125 \times 162\text{ px}$ ($41.7 \times 54.0\text{ dp}$).
- Visual Face: $107 \times 132\text{ px}$ ($35.7 \times 44.0\text{ dp}$).
- Horizontal Gap: $18\text{ px}$ ($6.0\text{ dp}$), Vertical Gap: $30\text{ px}$ ($10.0\text{ dp}$).
- Corner Radius: $11.7\text{ dp}$ ($35\text{ px}$).
- Key Face Area Ratio: $69.8\%$.

### Candidate G1: AERIS_BALANCED_DENSE
- **Design Intent:** Flagship calm balance with denser face occupancy.
- **Visual Key Face Width:** **$111.0\text{ px}$** ($37.0\text{ dp}$) — horizontal gap closed to **$14.0\text{ px}$** ($4.67\text{ dp}$).
- **Visual Key Face Height:** **$138.0\text{ px}$** ($46.0\text{ dp}$) — vertical gap closed to **$24.0\text{ px}$** ($8.0\text{ dp}$).
- **Key Face Area Ratio:** **$75.5\%$** (Denser than captured Gboard $70.8\%$, approaching SwiftKey $76.7\%$).
- **Corner Radius:** $10.0\text{ dp}$ ($30\text{ px}$).
- **Keycap Border:** Borderless seamless flat keycap.
- **Typography:** Glyphs scaled $+20\%$ (cap-height ratio $0.48$).
- **Accent Muting:** Shift key reverted to standard dark surface; Enter key softened to muted tonal surface.

### Candidate G2: AERIS_HIGH_DENSITY
- **Design Intent:** Maximum touch target fill calibrated to SwiftKey density.
- **Visual Key Face Width:** **$110.0\text{ px}$** ($36.7\text{ dp}$), Horizontal gap **$16.0\text{ px}$** ($5.33\text{ dp}$).
- **Visual Key Face Height:** **$142.0\text{ px}$** ($47.3\text{ dp}$), Vertical gap **$20.0\text{ px}$** ($6.67\text{ dp}$).
- **Key Face Area Ratio:** **$76.7\%$** (SwiftKey exact parity).

---

## 8. Gate Status Summary

```ini
HI_BASE_A_USER_RESULT               = FAIL_BUT_RESPONSE_IMPROVED
HI_BASE_B_USER_RESULT               = PENDING_PHYSICAL_HUMAN_EVALUATION
HI_BASE_C_USER_RESULT               = QUEUED_AFTER_BASE_B

HI_SELECTED_RECOVERY_BASELINE       = PENDING_PHYSICAL_HUMAN_EVALUATION (BASE_B_INSTALLED)

HI_FRESH_GBOARD_GEOMETRY_AUTHORITY  = CAPTURED_A024_AUTHENTIC
HI_FRESH_SWIFTKEY_GEOMETRY_AUTHORITY = CAPTURED_A024_AUTHENTIC

HI_AERIS_KEY_FACE_TO_PITCH_X        = 0.8560 (+/- 0.0080)
HI_AERIS_KEY_FACE_TO_PITCH_Y        = 0.8148 (+/- 0.0062)

HI_KEY_SIZE_FEEL_ROOT_CAUSE         = STRONG_OPTICAL_HYPOTHESIS
HI_MISPRESS_ROOT_CAUSE              = UNRESOLVED_PHYSICAL

HI_UI_CALM_STATUS                   = AUDITED_ACCENT_AND_TOOLBAR_INCONSISTENCY
HI_VISUAL_PREMIUM_STATUS            = AUDITED_BORDER_AND_TYPOGRAPHY_DEFICIT

HI_TYPOGRAPHY_COHERENCE_STATUS      = DEFICIT_IDENTIFIED_GLYPHS_20_PCT_SMALLER
HI_ICON_SYSTEM_STATUS               = INCONSISTENCY_IDENTIFIED_TOOLBAR_DRIFT
HI_BOTTOM_ROW_CALM_STATUS           = MULTICOLOR_EMOJI_POLLUTION_IDENTIFIED
HI_ACCENT_DISCIPLINE_STATUS         = EXCESS_SURFACE_IDENTIFIED_SHIFT_AND_ENTER

HI_EVENT_TIME_TO_HANDLER_P95        = 4.6_TO_5.1_MS (Hardware Event-Anchored)
HI_EVENT_TIME_TO_HAPTIC_P95         = 5.4_TO_6.0_MS (Hardware Event-Anchored)
HI_HANDLER_INTERNAL_CPU_P95         = LESS_THAN_0.1_MS (Handler Execution Only)

HI_WORD_PREDICTION_QUALITY_STATUS   = PENDING_DEDICATED_BLACK_BOX_TRACK
```

---

## 9. Immediate Step: Physical User Evaluation of BASE_B

`BASE_B` is currently installed and active as default input method on Nothing Phone 3 `A024`.
- Multi-pointer slots active.
- Telemetry tracer OFF.
- Visual Mode: `VISUAL_OFF`.
- Zero geometry / haptic / decoder changes.

Execution is strictly STOPPED awaiting genuine user physical evaluation of `BASE_B`.
