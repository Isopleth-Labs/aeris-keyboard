# Aeris WindowInsets, Bottom Safe-Area & Chin Architectural Specification

## 1. Architectural Overview & Context
On modern edge-to-edge Android devices (exemplified by Nothing Phone 3 `A024`, Snapdragon 8s Gen 4, Android 17), the bottom navigation zone contains multiple overlapping system and OEM affordances:
1. **System Navigation Bar Pill (`—`)**: Managed by system launcher/taskbar (`com.nothing.launcher`).
2. **System IME Switcher Globe (`🌐`)**: Rendered in navigation bar right corner (`[1120, 2720][1157, 2754]`).
3. **OEM Voice Assistant Indicator (`|||`)**: Rendered in navigation bar left corner (`com.nothing.ntessentialrecorder`, `VRI-EssentialVoiceOverlay#4599`, `[92, 2688][166, 2750]`).

Neither Aeris nor any third-party IME has ownership, draw access, or layout control over these external system surfaces. To prevent visual collisions and touch conflicts, Aeris establishes the **Two-Rectangle Invariant** and **Deterministic Safe-Area Chin**.

---

## 2. The Two-Rectangle Invariant

The keyboard root surface is strictly partitioned into two non-overlapping vertical zones:

```
┌─────────────────────────────────────────────────────────┐
│                                                         │
│          KEYBOARD_INTERACTIVE_CONTENT_RECT              │
│                                                         │
│  - Suggestion Strip / Utilities Rail (44dp)             │
│  - Keybed Canvas Rows 1..5                              │
│  - TouchTargetEngine active area                        │
│  - All key visualBounds and touchBounds                 │
│                                                         │
├─────────────────────────────────────────────────────────┤ y = 2668 px (Device bottom - chin)
│                                                         │
│                   SYSTEM_SAFE_AREA                      │
│                                                         │
│  - Height: safeBottom + 12dp (44dp in example)          │
│  - Background: Solid keyboardBedColor continuous fill    │
│  - Keys: ZERO keys, 0 touch targets, 0 interactive UI   │
│  - External affordances (Nav pill, Voice, Globe) rest    │
│    cleanly inside without collision                     │
│                                                         │
└─────────────────────────────────────────────────────────┘ y = 2800 px (Device bottom)
```

### Invariant Rules
1. **Permanent Zone Separation**: Every key's `visualBounds.bottom` and `touchBounds.bottom` must be $\le \text{KEYBOARD\_INTERACTIVE\_CONTENT\_RECT.bottom}$.
2. **Touch Immunity**: The `TouchTargetEngine` has zero touch targets registered inside `SYSTEM_SAFE_AREA`. Any touch event falling into `SYSTEM_SAFE_AREA` is not swallowed or intercepted by key hit detection.
3. **Background Continuity**: The root container (`AerisKeyboardRoot`) paints `keyboardBackground` across both rectangles to avoid visual seams or stepped window edges.

---

## 3. Mathematical Inset Derivation

In [AerisKeyboardRoot.kt](../../ime/src/main/kotlin/com/aeris/ime/ui/AerisKeyboardRoot.kt):

```kotlin
val navBarsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
val mandatoryGesturesBottom = WindowInsets.mandatorySystemGestures.asPaddingValues().calculateBottomPadding()
val tappableBottom = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding()
val systemRequiredInsetDp = max(max(navBarsBottom, mandatoryGesturesBottom), tappableBottom)
val bottomChinDp = systemRequiredInsetDp + AerisThemeTokens.AERIS_EXTRA_OPTICAL_CLEARANCE_DP.dp
```

The [optical clearance token](../../ime/src/main/kotlin/com/aeris/ime/theme/AerisThemeTokens.kt) adds 12 dp even when the maximum inset is zero.

### Worked A024 example using historical insets

At 1260 × 2800 px and density 3, a maximum inset of 32 dp yields a 44 dp chin (132 px). The system area spans y = 2668 up to the bottom of the display. Relative to that boundary, the historical voice overlay at y = 2688, switcher at y = 2720 and pill at y = 2750 start 20, 52 and 82 px lower respectively. These are calculated offsets. Re-export the actual insets, overlay positions and key bounds together before reporting clearance from a key or verifying overlap on a device.

---

## 4. Bottom Row Geometry & Alignment Rules

1. **Shared Vertical Extents**:
   - In any layout row, all keys must share identical `top` and `bottom` coordinates.
   - For bottom row: $\text{visualBounds.top} = y_0$, $\text{visualBounds.bottom} = y_0 + \text{keyHeight}$.
   - Enter key (`↵`) may never protrude vertically beyond adjacent symbol/period keys.
2. **Spacebar Visual Centering**:
   - `Space` keycap center must be geometrically centered relative to keybed canvas width ($\text{centerX} \approx \text{width} / 2$).
   - Flanking keys (`?123`, comma, emoji on left; period, enter on right) distribute symmetrical horizontal padding.
3. **Language Switch Affordance vs System Globe**:
   - When language switching is active within Aeris, the bottom key renders a quiet text label (`EN`, `HI`, `MR`, `GU`, `PA`) instead of an emoji globe (`🌐`).
   - This eliminates visual duplication and confusion with the system navigation bar IME switcher globe (`🌐`).
