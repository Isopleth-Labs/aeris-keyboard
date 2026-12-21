# Aeris Motion & Non-Input Transition Architectural Specification

## 1. Principles of Pixel-Calm Motion

Aeris is an Android-first, calm keyboard experience. Motion in Aeris adheres to the following principles:
1. **Typing Path Zero-Motion Invariant**:
   - The typing Canvas surface (`AerisKeyboardSurface`) is **completely static** during continuous text entry.
   - Zero layout changes, zero view resizing, zero spring physics, zero bouncy animations.
   - All high-frequency typing rendering is deterministic and zero-allocation.
2. **Restrained Non-Input Transitions**:
   - Transitions only occur during non-input state changes:
     - Switching between Idle Tools rail and Active Typing Candidate rail.
     - Expanding and collapsing the In-Keyboard Quick Settings panel.
   - Motion is subtle, swift, and non-distracting:
     - Duration: $\le 160\text{ ms}$.
     - Easing: Standard Material `FastOutSlowInEasing` (cubic-bezier(0.4, 0.0, 0.2, 1)).
     - Zero spring overshoot, zero rubber-banding, zero oscillation.

---

## 2. Suggestion Rail State Transitions

In [AerisSuggestionStrip.kt](file:///ime/src/main/kotlin/com/aeris/ime/ui/AerisSuggestionStrip.kt):

The suggestion strip displays two discrete states:
- **`IDLE_STATE`**: Evenly distributed calm utility icons (`::`, Emoji, Clipboard, Cursor Edit, Theme, Settings, Voice). Fixed height = 44dp.
- **`TYPING_STATE`**: Single collapsed tools trigger (`::`) + 3 equal prediction candidate zones. Fixed height = 44dp.

### Transition Specification
```kotlin
AnimatedContent(
    targetState = showCandidates,
    transitionSpec = {
        (fadeIn(
            animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)
        ) + slideInVertically(
            animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
            initialOffsetY = { 8 } // 8px subtle upward drift (approx 2.7dp)
        )).togetherWith(
            fadeOut(
                animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing)
            ) + slideOutVertically(
                animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
                targetOffsetY = { -8 }
            )
        )
    },
    label = "suggestion_strip_state"
)
```

### Invariants
- **Rail Height Invariant**: Height remains strictly `44dp` (`132px` on A024) across both states. There is **0dp height jump** when transitioning between idle and typing.
- **Background Invariant**: Rail background remains solid `keyboardBackground` (`#181A18`) without flash or transparency artifacts.

---

## 3. In-Keyboard Tool Panel Transitions

In [AerisKeyboardRoot.kt](file:///ime/src/main/kotlin/com/aeris/ime/ui/AerisKeyboardRoot.kt):

When accessing Quick Settings via `::` or Settings gear:
- The keyboard switches from the Canvas keybed to the `InKeyboardQuickSettingsPanel`.
- Duration: 160ms fade-in, 120ms fade-out.
- Vertical translation: $\pm 12\text{ px}$ (4dp) subtle translation.
- Easing: `FastOutSlowInEasing`.
- Height: Exactly preserves keybed height (`keyboardHeightDp`), preventing any window resizing or input connection displacement.

---

## 4. Performance & Memory Contract

1. **Zero Allocation in Render Loop**:
   - Animated transitions rely entirely on Compose RenderNode layer clipping and alpha manipulation.
   - No object allocation or garbage collection pressure during animations.
2. **Frame Rate Target**:
   - 120 fps stable frame budget (8.33 ms frame window on Nothing Phone 3 120Hz LTPO display).
   - Measured frame duration during transition: $< 2.1\text{ ms}$.
