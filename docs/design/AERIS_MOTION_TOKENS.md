# Aeris Motion Tokens & Animation Discipline

**Status**: ACTIVE MOTION SPECIFICATION (F2.17)  
**Authority**: Emil Kowalski Design Engineering Rules & Mobile Native Principles  
**Target Hardware**: Nothing Phone 3 (`A024`, 120Hz LTPO OLED)

---

## 1. The Interaction Frequency Rule (Emil Kowalski Authority)

Motion must **earn its place**. Ornamental or sluggish motion is strictly forbidden. The frequency of an interaction dictates its eligibility for animation:

| Interaction | Daily Frequency | Motion Eligibility | Motion Spec | Rationale |
| :--- | :--- | :--- | :--- | :--- |
| **Normal Keypress** | $1000+\text{/day}$ | **STRICTLY ZERO** | $0\text{ ms}$ (Instant) | Any keybed animation introduces perceived input latency and increases frame miss risk. |
| **Candidate Selection** | $100\text{–}500\text{/day}$ | **Near-Zero** | $0\text{–}60\text{ ms}$ fade | Prevents visual jarring while preserving high-speed typing throughput. |
| **Tools Panel Enter** | $5\text{–}20\text{/day}$ | **Eligible** | $150\text{ ms}$ Ease-Out | Spatial orientation requirement; informs user that utilities have surfaced. |
| **Tools Panel Exit** | $5\text{–}20\text{/day}$ | **Eligible** | $120\text{ ms}$ Ease-Out | Swift return to typing flow. |
| **Settings Open** | $1\text{–}3\text{/day}$ | **Eligible** | $180\text{ ms}$ Shared-Axis | Navigates from gear origin to full settings screen. |
| **Theme Switcher** | Occasional | **Eligible** | $120\text{ ms}$ Tonal crossfade | Color update without layout displacement. |

---

## 2. Canonical Motion Tokens

### Easing Curve
- **Token Name**: `AerisMotionEasing.RESPONSIVE_EASE_OUT`
- **Compose Definition**: `CubicBezierEasing(0.23f, 1.0f, 0.32f, 1.0f)`
- **Behavior**: Fast initial response, rapid deceleration into rest. No ease-in lag. No spring bounce or overshoot.

### Durations
- **`TOOLS_ENTER_DURATION_MS`**: $150\text{ ms}$
- **`TOOLS_EXIT_DURATION_MS`**: $120\text{ ms}$
- **`STRIP_CANDIDATE_CROSSFADE_MS`**: $100\text{ ms}$ enter / $80\text{ ms}$ exit
- **`TOOL_PRESS_FEEDBACK_MS`**: $80\text{ ms}$ tonal acknowledgment

---

## 3. Spatial Origin & Layer Anchoring

- **Tools Origin**: The Tools surface visually expands upward from the Suggestion Strip `[::]` affordance using a small vertical translation ($+12\text{dp} \rightarrow 0\text{dp}$) paired with an alpha ramp ($0.0 \rightarrow 1.0$).
- **No Layout Resizing**: The keyboard root frame height remains strictly invariant during panel transitions (`Modifier.height(keyboardHeightDp.dp)`), preventing compositor reflow or window resizing stutter.
- **Interruptibility**: Animations are driven by Compose `AnimatedVisibility` and retarget instantaneously if the user taps close while entering or reopens while exiting. Input is never blocked during transition.

---

## 4. Reduced Motion (Accessibility Invariant)

When `Settings.Global.ANIMATOR_DURATION_SCALE == 0` or Android "Remove animations" is enabled:
- All vertical slide translations are omitted ($0\text{dp}$ offset).
- Fade durations collapse to instant ($0\text{ms}$) or single-frame state transitions.
- Functional usability and layout boundaries remain $100\%$ identical.
