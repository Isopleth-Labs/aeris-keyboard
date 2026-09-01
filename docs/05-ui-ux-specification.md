# 05 — UI/UX Specification

> **Aeris Keyboard — UI/UX Specification**
> Version 0.1 · 2026-08-31

---

## 1. Design Philosophy

Aeris Keyboard's visual identity is **calm, industrial, and intentional**. Every pixel serves a purpose. The keyboard should feel like a precision instrument — not a toy, not a social app, not a billboard.

### Design Pillars

| Pillar               | Meaning                                                        |
|----------------------|----------------------------------------------------------------|
| **Calm Motion**      | Subtle transitions and adaptive feedback keep you in flow      |
| **Precision Touch**  | Every key responds with accuracy and intention                 |
| **Private by Design**| A keyboard that respects your space and your data              |

### Anti-Patterns (Never Do)

- ❌ Bright, attention-grabbing colors
- ❌ Bouncy, playful animations
- ❌ Emoji/sticker-focused UI
- ❌ Social feed or recommendation cards
- ❌ Ads or promotional banners
- ❌ Gamification elements
- ❌ Notification badges on the keyboard

---

## 2. Color System

### 2.1 Dynamic Color (Default)

Aeris adapts to the user's wallpaper using Material You Dynamic Color. The palette is **desaturated** — Aeris takes the system's dynamic tones and pulls them toward neutral.

```
Dynamic Color Processing:
  System dynamic tone → Desaturate by 30% → Apply Aeris neutral curve

Result: Colors feel calm and cohesive, never loud.
```

### 2.2 Static Color Palette

For devices without Dynamic Color, or when users select a static theme:

```
LIGHT THEME
├── Background:       #F5F5F0  (warm off-white)
├── Key surface:      #FFFFFF  (white)
├── Key surface alt:  #E8E8E3  (muted warm gray)
├── Key text:         #1A1A1A  (near-black)
├── Accent:           #6B7F5A  (sage green)
├── Accent surface:   #D4DEC8  (light sage)
├── Suggestion text:  #3D3D3D  (dark gray)
├── Divider:          #E0E0DB  (subtle warm gray)
└── Secure indicator: #8B7355  (warm bronze)

DARK THEME
├── Background:       #1A1A1A  (near-black)
├── Key surface:      #2D2D2D  (dark gray)
├── Key surface alt:  #3A3A3A  (medium dark gray)
├── Key text:         #E8E8E3  (warm off-white)
├── Accent:           #8FA875  (sage green, lifted)
├── Accent surface:   #3D4A33  (dark sage)
├── Suggestion text:  #B8B8B3  (warm light gray)
├── Divider:          #404040  (subtle dark divider)
└── Secure indicator: #C4A882  (warm bronze, lifted)
```

### 2.3 Color Dot Selector

Users select from curated accent color options displayed as solid dots:

```
● Sage green (default)
● Forest green
● Warm sand
● Dusty rose
● Slate blue
● Charcoal
```

---

## 3. Typography

### 3.1 System-Native Typography

Aeris deliberately does **not** bundle proprietary fonts (e.g., Google Sans). Instead, it adopts the host device's native system typography:
- **Google Pixel**: Pixel system font
- **Samsung Galaxy**: One UI system font
- **Sony Xperia / Others**: Roboto / System default

```
Standard keys:    System Medium, 18sp
Small keys:       System Medium, 14sp  (Xperia Compact)
Special keys:     System Medium, 12sp  (Shift, Backspace labels)
Number row:       System Regular, 14sp
Long-press popup: System Regular, 16sp
```

### 3.2 Suggestion Bar

```
Primary suggestion:    Roboto Medium, 14sp
Secondary suggestions: Roboto Regular, 14sp
Autocorrect highlight: Roboto Bold, 14sp (with subtle underline)
```

### 3.3 Settings App

```
Section headers:  Outfit SemiBold, 14sp, accent color
Setting titles:   Outfit Regular, 16sp
Setting descriptions: Outfit Regular, 13sp, secondary text color
```

---

## 4. Key Geometry

### 4.1 Key Shapes

Four key shape options, all with subtle rounded corners:

```
┌──────────┐   ┌──────────┐   ┌──────────┐   ╭──────────╮
│          │   │          │   │          │   │          │
│  Square  │   │ Rounded  │   │ Squircle │   │  Pill    │
│          │   │          │   │          │   │          │
└──────────┘   └──────────┘   └──────────┘   ╰──────────╯
  radius: 4dp    radius: 8dp   radius: 12dp   radius: 50%
```

### 4.2 Key Dimensions (Default)

```
QWERTY Precision:
  Key width:     1fr (flexible, fills row evenly)
  Key height:    48dp
  Key spacing:   3dp (horizontal), 4dp (vertical)
  Keyboard padding: 4dp all sides

Xperia Compact:
  Key width:     1fr (tighter spacing)
  Key height:    44dp
  Key spacing:   2dp (horizontal), 3dp (vertical)
  Keyboard padding: 3dp all sides

Typewriter:
  Key width:     1fr
  Key height:    52dp (taller for typewriter feel)
  Key spacing:   4dp (horizontal), 5dp (vertical)
  Keyboard padding: 6dp all sides
```

### 4.3 Adjustable Geometry

Users can adjust:

| Control       | Range        | Default | Step  |
|---------------|-------------|---------|-------|
| Key height    | 36dp — 64dp | 48dp    | 2dp   |
| Key spacing   | 0dp — 8dp   | 3dp     | 1dp   |
| Keyboard height | 180dp — 320dp | 220dp | 10dp |
| Bottom padding | 0dp — 24dp | 4dp     | 2dp   |

Controls use horizontal sliders with haptic detents.

---

## 5. Layout Specifications

### 5.1 QWERTY Precision (Default)

```
┌───────────────────────────────────────────┐
│ ease  │ easier │ easily │ easiness │  ✓  │  ← Suggestion bar
├───┬───┬───┬───┬───┬───┬───┬───┬───┬───┤
│ q │ w │ e │ r │ t │ y │ u │ i │ o │ p │
├───┴┬──┴┬──┴┬──┴┬──┴┬──┴┬──┴┬──┴┬──┴───┤
│  a │ s │ d │ f │ g │ h │ j │ k │  l   │
├────┴┬──┴┬──┴┬──┴┬──┴┬──┴┬──┴┬──┴┬─────┤
│  ⇧  │ z │ x │ c │ v │ b │ n │ m │  ⌫  │
├─────┼───┼───┴───┴───┴───┴───┼───┼──────┤
│?123 │ 🌐│        English US  │ . │  ↵   │
└─────┴───┴────────────────────┴───┴──────┘
```

### 5.2 Xperia Compact Layout

```
┌───────────────────────────────────────────┐
│ ease  │ easier │ easily │ easiness │  ✓  │
├───┬───┬───┬───┬───┬───┬───┬───┬───┬───┤
│ q │ w │ e │ r │ t │ y │ u │ i │ o │ p │  ← Tighter spacing
├───┴┬──┴┬──┴┬──┴┬──┴┬──┴┬──┴┬──┴┬──┴───┤
│  a │ s │ d │ f │ g │ h │ j │ k │  l   │  ← Smaller keys
├────┴┬──┴┬──┴┬──┴┬──┴┬──┴┬──┴┬──┴┬─────┤
│  ⇧  │ z │ x │ c │ v │ b │ n │ m │  ⌫  │
├─────┼───┼───┼───┴───┴───┴───┼───┼──────┤
│?123 │ 🌐│ , │   English US   │ . │  ↵   │
└─────┴───┴───┴────────────────┴───┴──────┘

Key differences from QWERTY Precision:
  - Smaller key height (44dp vs 48dp)
  - Tighter spacing (2dp vs 3dp)
  - More gesture-reliant (swipe for symbols)
  - Comma key visible on bottom row
```

### 5.3 Toolbar

```
┌──────┬──────┬──────┬──────┬──────┬──────┐
│  ⊕   │  ☺   │  Aa  │      │      │  ⋯  │
│Clip  │Emoji │Edit  │      │      │More  │
└──────┴──────┴──────┴──────┴──────┴──────┘
```

Toolbar sits above the suggestion bar. Quick Tools panel expands to a full grid:

```
┌──────────┬──────────┬──────────┬──────────┐
│ Clipboard│ One-hand │  Resize  │ Floating │
├──────────┼──────────┼──────────┼──────────┤
│Text edit │Translate │   Emoji  │   GIF    │
├──────────┼──────────┼──────────┼──────────┤
│  Voice   │  Theme   │   Undo   │ Settings │
└──────────┴──────────┴──────────┴──────────┘
```

### 5.4 Compose Keyboard Surface Hierarchy

```text
Compose Keyboard Root (ComposeView)
│
├── SuggestionBar          (Compose: AnimatedContent, horizontal scroll)
├── Toolbar / QuickTools   (Compose: Tonal buttons, smooth expand/collapse)
├── AerisKeyboardSurface   (Single Custom Canvas: renders 30+ keys in 1 hardware pass)
├── Emoji / Sticker Panel  (Compose: LazyVerticalGrid, search header)
├── Clipboard History      (Compose: Card list, pin actions)
└── Voice / Writing Panel  (Compose: Modal bottom sheet overlay)
```

---

## 6. Animation & Motion

### 6.1 Motion Principles

- **Calm and Subtle** — Animations should not attract attention
- **Fast** — Under 200ms for interactions, under 100ms for key feedback
- **Purposeful** — Every animation communicates state change
- **Reducible** — Respect `prefers-reduced-motion` / Android accessibility settings

### 6.2 Key Press Animation (Calm Micro-Scale)

Key presses prioritize quiet tactile feedback over flashy visuals:

```
PRESS:
  Duration: 40ms
  Scale: 1.0 → 0.96-0.98 (tiny tactile depression)
  Background: neutral surface → subtle tonal highlight
  Easing: FastOutLinearIn

RELEASE:
  Duration: 60ms
  Scale: 0.96-0.98 → 1.0
  Background: pressed → normal surface
  Easing: LinearOutSlowIn
```
*Rule: No bouncing, no glows, no 3D flip effects, no particle explosions.*

### 6.3 Suggestion Bar Transitions

```
New suggestions arrive:
  Duration: 120ms
  Effect: CrossFade (old out, new in)
  Easing: LinearOutSlowIn

Autocorrect applied:
  Duration: 150ms
  Effect: Bold flash on corrected word, then settle
```

### 6.4 Layout Switching

```
Language switch:
  Duration: 150ms
  Effect: Horizontal slide (left for next, right for previous)
  Easing: FastOutSlowIn

Symbol layer toggle:
  Duration: 120ms
  Effect: Vertical slide (up to symbols, down to letters)
  Easing: FastOutSlowIn
```

### 6.5 Keyboard Open/Close

```
OPEN:
  Duration: 200ms
  Effect: Slide up from bottom + fade in
  Easing: DecelerateInterpolator
  
CLOSE:
  Duration: 150ms
  Effect: Slide down + fade out
  Easing: AccelerateInterpolator
```

---

## 7. Haptic Feedback

### 7.1 Semantic Platform Haptics

Aeris uses Android's official semantic `HapticFeedbackConstants` via `View.performHapticFeedback()` without custom vibration waveform spam:

| Action | Semantic Constant | Feel |
|---|---|---|
| Key tap | `KEYBOARD_TAP` / `VIRTUAL_KEY` | Crisp, short tick |
| Long press | `LONG_PRESS` / `CONFIRM` | Defined tactile confirmation |
| Gesture activate | `GESTURE_THRESHOLD_ACTIVATE` | Subtle detent tick |
| Backspace word delete | Sequential light ticks | Fast rhythmic pulses |
| Secure Mode enter | `CONFIRM` | Solid confirmation pulse |

### 7.2 Haptic Settings

- Haptic intensity slider: 0% (off) — 100% (full)
- Sound feedback toggle (separate from haptic)
- Per-action haptic customization (advanced setting)

---

## 8. Accessibility

### 8.1 Requirements

| Requirement                | Implementation                                    |
|----------------------------|----------------------------------------------------|
| Screen reader support      | Full TalkBack labels on all keys and controls      |
| Minimum touch target       | 44dp × 44dp (WCAG 2.1)                            |
| Color contrast             | 4.5:1 minimum for text (WCAG AA)                  |
| High contrast mode         | Pure black/white theme option                       |
| Large text support          | Respects system font size up to 200%                |
| Reduced motion             | Disable all animations when system setting enabled  |
| Switch access              | Compatible with Android Switch Access               |
| Custom key height           | Adjustable up to 64dp for motor accessibility       |

### 8.2 Content Descriptions

Every interactive element must have a content description:
- Keys: "Letter Q", "Shift", "Backspace", "Space"
- Suggestions: "Suggestion: easier"
- Tools: "Clipboard", "Emoji picker"
- Indicators: "Secure Typing Mode is active"

---

## 9. Settings App Design (Material 3 Expressive)

### 9.1 Visual Style & Standards

The Settings app is built exclusively with **Jetpack Compose + Material 3 Expressive**:
- **Pixel-Native Feel**: Large clean headers, tonal container cards, and smooth modal bottom sheets.
- **Edge-to-Edge**: Fully transparent system bars respecting `WindowInsets` across all Android versions (API 35+ ready).
- **Predictive Back Navigation**: Integrated cross-screen gesture transitions.
- **Dynamic Color**: Seamlessly adapts to system Material You wallpaper palette.
- **System Typography & Haptics**: Uses platform native typography and semantic detents for sliders.

### 9.2 Layout Editor

```
┌─────────────────────────────────────────────┐
│  Layout Editor                     [Save]   │
├─────────────────────────────────────────────┤
│                                             │
│  ┌─────────────────────────────────────┐    │
│  │     LIVE PREVIEW OF KEYBOARD       │    │
│  │     (updates as you change         │    │
│  │      settings below)               │    │
│  └─────────────────────────────────────┘    │
│                                             │
│  Key Shape      [○ ○ ● ○]                  │
│  Key Height     ──────●──── (48dp)          │
│  Key Spacing    ────●────── (3dp)           │
│  Number Row     [ON]                        │
│  Bottom Padding ──●──────── (4dp)           │
│                                             │
│  [Import Layout]  [Export Layout]  [Reset]  │
└─────────────────────────────────────────────┘
```

---

## 10. Privacy UI

### 10.1 Privacy & Security Panel

```
Privacy & Security                         🛡️

  On-device processing                     ✓
  Everything runs locally.

  No internet permission                   ✓
  Aeris never connects online.

  No tracking                              ✓
  No analytics. No profiling.

  Secure typing mode                       ✓
  Sensitive fields stay protected.

  Local clipboard                          ✓
  Your clipboard never leaves.

  Local learning                           ✓
  Learns from you, privately.

  🌿 Private by design. Always.
```

### 10.2 Secure Typing Mode Indicator

When active, a lock icon (🔒) appears in the suggestion bar area with a subtle background tint:

```
┌──────────────────────────────────────────┐
│ 🔒 Secure Typing Mode                    │  ← Replaces suggestion bar
├──┬──┬──┬──┬──┬──┬──┬──┬──┬──────────────┤
│q │w │e │r │t │y │u │i │o │ p            │
...
```

---

## 11. Responsive Behavior

### 11.1 One-Handed Mode

```
NORMAL                          ONE-HANDED (RIGHT)
┌──────────────────────┐       ┌──────────────────────┐
│ q w e r t y u i o p  │       │     ◄ q w e r t y u i│
│  a s d f g h j k l   │       │       a s d f g h j k│
│ ⇧ z x c v b n m ⌫   │       │      ⇧ z x c v b n m │
│?123 🌐  Space   . ↵  │       │     ?123 🌐 Space . ↵ │
└──────────────────────┘       └──────────────────────┘
                                 ▲ Arrow to switch sides
```

### 11.2 Floating Mode

Keyboard becomes a floating, draggable overlay:
- Adjustable size (50% — 90% of screen width)
- Draggable to any position
- Opacity adjustable (50% — 100%)
- Close/dock button always visible

### 11.3 Tablet / Landscape

```
LANDSCAPE / TABLET
┌────────────────────────────────────────────────────────┐
│     q   w   e   r   t   y   u   i   o   p             │
│      a   s   d   f   g   h   j   k   l                 │
│    ⇧   z   x   c   v   b   n   m   ⌫                  │
│  ?123  🌐  ,          Space          .    ↵             │
└────────────────────────────────────────────────────────┘

SPLIT (TABLET)
┌──────────────────────┐  ┌──────────────────────┐
│ q  w  e  r  t        │  │        y  u  i  o  p │
│  a  s  d  f  g       │  │       h  j  k  l     │
│ ⇧  z  x  c  v       │  │       b  n  m  ⌫     │
│?123 🌐  ,   [Space]  │  │  [Space]   .    ↵    │
└──────────────────────┘  └──────────────────────┘
```

---

## Document References

| Document                    | Relationship                                    |
|-----------------------------|-------------------------------------------------|
| PRD                         | Design pillars and product identity               |
| Feature Specification       | Feature-level behavior for each UI component      |
| Architecture Specification  | KeyRenderer and LayoutEngine implementation       |

---

*This specification defines the pixel-level experience of Aeris Keyboard. All implementations must deliver the calm, precise, and private experience defined here.*
