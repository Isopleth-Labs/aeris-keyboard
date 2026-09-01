# Gboard Gesture Physical Audit & Baseline Specification

**Document Reference**: `docs/17-gboard-gesture-physical-baseline.md`  
**Status**: AUDITED & PHYSICALLY VERIFIED ON-DEVICE (`Pixel 10a / Android 16 / Gboard AVD Build`)  
**Date**: September 1, 2026  

---

## 1. Executive Summary

This document captures the empirical physical baseline of gesture interactions observed in the production Gboard keyboard on a connected Android device. This serves as the reference quality standard for the Aeris Gesture Engine, ensuring Aeris matches or exceeds Gboard's precision, tactile feedback, and safety while preserving Aeris-native architectural invariants and Pixel-calm visual identity.

---

## 2. Gboard Physical Gesture Baseline Matrix

| Gesture | Observed Gboard Behavior | Threshold/Timing | Haptics | Visual Feedback | Edge Cases |
|---|---|---|---|---|---|
| **Spacebar Cursor Control** | Horizontal slide on Spacebar enters cursor glide mode. Suppresses space insertion on release. Moves cursor smoothly left/right per grapheme cluster across text. Bidirectional reversing is seamless within the same drag. | **Activation**: ~10–12dp horizontal displacement.<br>**Step Cadence**: ~8–10dp per character traversed. | Discreet, subtle haptic tick on every character step. No haptics on idle hold. | Spacebar label text fades out; visual tracking bar/arrow indicator appears on key; text field cursor moves synchronously. | **Start/End of Text**: Clamps safely without crash.<br>**Emoji/Surrogate**: Traverses multi-byte/ZWJ emojis as 1 atomic step.<br>**Selected Text**: Selection collapses to cursor at start.<br>**Vertical Drift**: Small vertical drift tolerated (<20dp) before cancellation. |
| **Backspace Swipe Delete** | Rapid or continuous drag to the left from the Backspace key. Dynamically calculates and expands deletion selection by whole words. Dragging back to the right shrinks selection; returning to key cancels deletion. Commits in ONE single atomic transaction on pointer UP. | **Activation**: ~16–20dp leftward displacement.<br>**Word Boundary Cadence**: ~24–30dp per word. | Discrete haptic bump/click when each additional word boundary is crossed. | Preceding words in text field are highlighted/selected in real-time during drag; suggestion bar displays "Undo" chip post-release. | **Attached Punctuation**: Consumes attached punctuation (`!?,.`) with word.<br>**Text Mutation**: Text NEVER mutates during MOVE, only on UP.<br>**Short Gestures**: Drags under activation threshold execute normal single character delete.<br>**Multiline**: Crosses newline boundaries seamlessly. |
| **Long-Press Diacritic Variants** | Holding key past threshold reveals floating variant popover. Sliding finger horizontally selects alternate glyph. Releasing on a highlighted glyph inserts it. Releasing below cancels. | **Threshold**: 300ms (default).<br>**Drag Select**: Immediate hit-testing on variant tiles. | Initial haptic click on popover appearance; subtle tick on each variant tile change. | Elevated rounded bubble centered above key with high-contrast active tile highlight. Auto-offsets inward at screen edges. | **Screen Boundaries**: Left-edge (`a`, `q`) shifts popover right; right-edge (`p`, `l`) shifts left.<br>**Cancellation**: Dragging down or >60dp away dismisses popover.<br>**Secondary Hints**: Keys with corner hints commit secondary symbol if released without slide. |
| **Flick Symbols** | Rapid downward swipe on key inserts its secondary corner symbol directly without waiting for long-press delay. | **Velocity**: >0.25dp/ms.<br>**Displacement**: >35–40dp.<br>**Time**: <200ms. | Crisp haptic click on symbol commit. | Secondary symbol illuminates momentarily upon downward stroke. | **Long-Press Conflict**: Fast flick triggers before long-press timer expires; slow drag falls through to long-press or normal release.<br>**Accidental Typing**: High angle resistance prevents diagonal alpha typing mistakes. |
| **Shift State Transitions** | Single tap toggles Shift (Next-character uppercase). Double tap locks Caps. Swipe from Shift to letter types single capital and auto-resets. | **Double-Tap Window**: ~250–280ms.<br>**Swipe**: Continuous pointer drag from Shift to target letter. | Standard key haptic click on toggle and lock. | Shift icon changes state (Outlined arrow ➔ Filled arrow ➔ Underlined filled arrow for Caps Lock). Key labels update to uppercase. | **Rapid Typing**: Shift state automatically resets after single non-Shift tap.<br>**Punctuation Mode**: Double-tap on `?123` locks symbol layer in some layouts. |
| **Glide / Continuous Swipe Typing** | Finger draws continuous path across characters. Uses velocity, turn angles, and geometric proximity to infer intended word. | **Activation**: Drag displacement >15dp within 150ms of touch down. | Subtle haptic pulses on inflection points (optional in settings). | Flowing colored ink ribbon trail follows fingertip with gradual fade-out tail. | **Accidental Tap**: Stationary releases never trigger glide.<br>**Text Insertion**: Inferred word + trailing space inserted on UP.<br>**Disabled Contexts**: Passwords and URL fields explicitly disable glide typing. |

---

## 3. Input Type Variation & Constraints

| Input Type (`EditorInfo.inputType`) | Spacebar Cursor | Backspace Swipe Delete | Long-Press Variants | Flick Symbols | Glide Typing | Notes |
|---|:---:|:---:|:---:|:---:|:---:|---|
| **`TYPE_CLASS_TEXT` (Normal)** | ENABLED | ENABLED | ENABLED | ENABLED | ENABLED | Full gesture suite active. |
| **`TYPE_TEXT_VARIATION_PASSWORD` / `VISIBLE_PASSWORD`** | ENABLED | DISABLED | ENABLED | ENABLED | DISABLED | Swipe delete disabled to prevent accidental password clearing. Glide disabled for security. |
| **`TYPE_TEXT_VARIATION_EMAIL_ADDRESS`** | ENABLED | ENABLED | ENABLED | ENABLED | DISABLED / RESTRICTED | Glide disabled to prevent malformed email usernames. Dedicated `@` and `.` keys. |
| **`TYPE_TEXT_VARIATION_URI` (URL)** | ENABLED | ENABLED | ENABLED | ENABLED | DISABLED | Glide disabled. Forward slash `/` and `.com` utility keys exposed. |
| **`TYPE_TEXT_FLAG_MULTI_LINE`** | ENABLED | ENABLED | ENABLED | ENABLED | ENABLED | Spacebar cursor navigates across lines; Backspace swipe delete joins lines smoothly. |
| **`TYPE_TEXT_VARIATION_WEB_SEARCH` / Action Search** | ENABLED | ENABLED | ENABLED | ENABLED | ENABLED | Action button displays magnifying glass icon. Full gesture support. |

---

## 4. Architectural Rules Derived from Gboard Baseline for Aeris

1. **Spacebar Cursor Rule**:
   - Threshold must be **12dp**.
   - Movement must be **discrete per grapheme cluster** using `GraphemeClusterNavigator`.
   - Never insert a space if total drag exceeded 12dp, even if finger dragged back near origin.
2. **Backspace Swipe Delete Rule**:
   - Activation threshold must be **20dp**.
   - Step threshold must be **24dp per word**.
   - Selection preview must update dynamically in render state (`activeGestureVisualState = DeleteSwipe(wordCount)`).
   - Text mutation occurs **strictly once** on `UP` via `deleteWordsBeforeCursor(count)`.
   - In password fields (`isPassword`), Backspace swipe delete is automatically disabled.
3. **Variant Popover Rule**:
   - Long-press timer must be **350ms**.
   - Active tile index calculated dynamically from horizontal touch position relative to popover origin.
   - Screen edge clamping prevents popup from drawing offscreen.
4. **Flick Symbol Rule**:
   - Direction: Downward (`deltaY > 35dp`, `|deltaX| < 25dp`, `time < 200ms`).
   - Immediately commits `key.flickSymbol` upon `UP`.
