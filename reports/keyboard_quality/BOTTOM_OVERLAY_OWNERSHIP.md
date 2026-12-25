# Bottom Overlay Ownership Audit (Nothing Phone 3 / A024)

**Device**: Nothing Phone 3 (A024), Android 17, Build Nothing OS  
**Display**: 1260 × 2800 px @ 480 dpi (Density scale = 3.0)  
**Date**: 2026-10-08  
**Verification Method**: `dumpsys window`, `dumpsys SurfaceFlinger`, `ps -A`, high-resolution pixel scan of A024 screencaps.

---

## 1. Executive Summary

During the visual inspection of the deployed F2.16 G1 build on the physical Nothing Phone 3, three affordances were observed competing with and visually colliding with the bottom row of the keyboard:
1. A **white globe icon** at the bottom-right.
2. A **yellow waveform voice/microphone indicator** at the bottom-left.
3. A **navigation gesture pill** at the bottom-center.

Through window manager and SurfaceFlinger layer inspection, **none of these elements are rendered by Aeris**. All three are platform/system-level affordances rendered by Nothing OS system services and launcher taskbar components. Because the Aeris F2.16 G1 window only accounted for standard `navigationBarsPadding` (24dp / 72px) without accounting for gesture safe-area bounds (32dp / 96px) and optical bottom-row breathing clearance, Aeris keycaps reached down to `y = 2716 px`, directly colliding with these system controls.

---

## 2. Element Ownership Matrix

| Element | Owner Package / Process | Window / Layer | Physical Bounding Rect (px) | Bounding Rect (dp @ 3.0x) | Can Aeris Control It? | Should Aeris Reserve Space For It? |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **System IME Switcher (White Globe)** | `com.nothing.launcher` (`u0a10216`) | `Window{2cd7a5e u0 Taskbar}` (`ty=NAVIGATION_BAR`), layer `VRI-Taskbar#73` | `[1120, 2720][1157, 2754]` | `[373.3, 906.7][385.7, 918.0]` | **NO** (System Taskbar component) | **YES** (Must reserve chin clearance) |
| **System Voice Affordance (Yellow Waveform)** | `com.nothing.ntessentialrecorder` (`pid=23828`, `uid=1000`) | Layer `VRI-EssentialVoiceOverlay#4599`, `VRI-EssentialVoiceOverlay#6` | `[92, 2688][166, 2750]` | `[30.7, 896.0][55.3, 916.7]` | **NO** (System essential recorder overlay) | **YES** (Must reserve chin clearance) |
| **System Navigation Gesture Pill** | `com.nothing.launcher` (`u0a10216`) | `Window{2cd7a5e u0 Taskbar}`, layer `VRI-Taskbar#73` | `[558, 2750][701, 2761]` | `[186.0, 916.7][233.7, 920.3]` | **NO** (System navigation pill) | **YES** (Must reserve chin clearance) |

---

## 3. Window & Inset Audit Details

### 3.1 Nothing OS Window Manager Frames
```text
Window #3 Window{2cd7a5e u0 Taskbar}:
  package=com.nothing.launcher appop=NONE ty=NAVIGATION_BAR
  Frames: parent=[0,0][1260,2800] display=[0,0][1260,2800] frame=[0,2728][1260,2800]
  Provided Insets:
    navigationBars: frame=[0,2728][1260,2800] -> bottom = 72 px (24 dp)
    mandatorySystemGestures: frame=[0,2704][1260,2800] -> bottom = 96 px (32 dp)
    tappableElement: frame=[0,0][0,0] -> bottom = 0 px
```

### 3.2 Aeris IME Window Frame
```text
Window #8 Window{7a273e2 u0 InputMethod}:
  package=com.aeris.keyboard ty=INPUT_METHOD
  Frames: frame=[0,1784][1260,2800]
  Provided Insets: ime frame=[0,1784][1260,2800], bottom = 1016 px
```

---

## 4. Root Cause of Collision in F2.16 G1

1. **Unfitted Edge-to-Edge IME Window**:
   - `AerisInputMethodService` has `fitSides=LEFT TOP RIGHT`. The bottom of the window extends completely down to `y = 2800`.
2. **Insufficient Inset Accounting**:
   - `AerisKeyboardRoot.kt` previously applied `.navigationBarsPadding() + .padding(bottom = 4.dp)`.
   - `navigationBars.bottom` is only `72 px` (`24 dp`).
   - Total chin was `24 dp + 4 dp = 28 dp` (`84 px`).
   - Bottom row keys reached `y = 2800 - 84 = 2716 px`.
3. **Collision Geometry**:
   - `EssentialVoiceOverlay` starts at `y = 2688 px`. Keycaps extending to `y = 2716 px` directly invaded its top region by **28 px**.
   - `System IME Switcher` starts at `y = 2700..2720 px`. Enter key extending to `y = 2700..2716 px` directly collided with the system switcher globe.

---

## 5. Architectural Remediation Plan (F2.16.1)

1. **Calculate Safe-Area Bottom from Actual Insets**:
   $$\text{safeBottom} = \max(\text{navigationBars.bottom}, \text{mandatorySystemGestures.bottom}, \text{tappableElement.bottom})$$
   On A024: $\max(72\text{px}, 96\text{px}, 0\text{px}) = 96\text{px}$ ($32\text{dp}$).
2. **Optical System Chin**:
   - In Gboard and SwiftKey, an additional breathing gap of $24\text{dp}$ to $28\text{dp}$ is added above the gesture region to isolate keycaps from gesture triggers and system icons.
   - Total system chin: $32\text{dp} + 28\text{dp} = 60\text{dp}$ ($180\text{px}$).
   - Keycaps stop strictly at $y \le 2800 - 180 = 2620\text{px}$.
3. **Two-Rectangle Contract**:
   - `IME_WINDOW_RECT`: `[0, 1784][1260, 2800]`.
   - `KEYBOARD_INTERACTIVE_CONTENT_RECT`: `[0, 1784][1260, 2620]`.
   - `SYSTEM_SAFE_AREA`: `[0, 2620][1260, 2800]`.
   - Keyboard background color extends into `SYSTEM_SAFE_AREA` (chin), but 0 keycaps or interactive controls may enter it.
4. **Duplicate Language Key Remediation**:
   - Aeris bottom row currently displays a globe icon `🌐`, competing with the system Taskbar globe at the bottom right.
   - Replace Aeris bottom row key label with a quiet text abbreviation (`EN` / `HI` / `MR` / `GU` / `PA`).
