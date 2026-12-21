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
├─────────────────────────────────────────────────────────┤ y = 2620 px (Device bottom - chin)
│                                                         │
│                   SYSTEM_SAFE_AREA                      │
│                                                         │
│  - Height: safeBottom + 28dp (60dp total on A024)       │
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

In [AerisKeyboardRoot.kt](file:///ime/src/main/kotlin/com/aeris/ime/ui/AerisKeyboardRoot.kt):

```kotlin
// 1. Resolve raw WindowInsets
val insets = WindowInsets
val navBottom = insets.navigationBars.asPaddingValues().calculateBottomPadding()
val gestureBottom = insets.mandatorySystemGestures.asPaddingValues().calculateBottomPadding()
val tappableBottom = insets.tappableElement.asPaddingValues().calculateBottomPadding()

// 2. Compute safe bottom floor
val safeBottom = maxOf(navBottom, gestureBottom, tappableBottom)

// 3. Compute total chin with ergonomic breathing margin
val bottomChinDp = if (safeBottom > 0.dp) {
    safeBottom + 28.dp // On Nothing Phone 3 (A024): 32dp + 28dp = 60dp (180px)
} else {
    16.dp // Fallback floating chin for fully immersive or gesture-hidden displays
}
```

### Empirical Physical Verification (Nothing Phone 3 `A024`)
- Display: $1260 \times 2800$ px @ 480 dpi (`density = 3.0`).
- `safeBottom`: 32 dp (96 px).
- `bottomChinDp`: 60 dp (180 px).
- `SYSTEM_SAFE_AREA`: $y \in [2620, 2800]$ px.
- Keyboard bottom keys (`?123`, `Space`, `Enter`): $y \in [2428, 2572]$ px.
- **Clearance to nearest overlay (Voice overlay at $y=2688$)**: **116 px (38.7 dp)**.
- **Clearance to IME switcher ($y=2720$)**: **150 px (50.0 dp)**.
- **Clearance to Nav pill ($y=2750$)**: **178 px (59.3 dp)**.
- **Bottom Overlap Pixel Count**: **0 px (100% collision free)**.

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
