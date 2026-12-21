# Aeris Tools Information Architecture & Panel Hierarchy

**Status**: ACTIVE ARCHITECTURE SPECIFICATION (F2.17)  
**Authority**: Emil Kowalski Design Engineering Rules & Aeris Pixel-Calm Reference  
**Target Hardware**: Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 17)

---

## 1. Tool Access Architecture & State Model

Aeris strictly rejects permanent icon clutter on high-frequency typing surfaces. The keyboard operates across three disciplined visual states:

```
1. IDLE (No composing text):
┌─────────────────────────────────────────────────────────────┐
│ [::]                                                    🎙  │
└─────────────────────────────────────────────────────────────┘
  (One compact Tools affordance + Calm Negative Space + Quiet Voice)

2. TYPING (Active composition / predictions):
┌─────────────────────────────────────────────────────────────┐
│ [::]  candidate_1       candidate_2       candidate_3       │
└─────────────────────────────────────────────────────────────┘
  (Tools collapsed behind [::] + 3 Dominant Prediction Zones)

3. TOOLS OPEN (Utility mode):
┌─────────────────────────────────────────────────────────────┐
│ [×]                     Tools                     [⚙]       │
│                                                             │
│       [P1 Grid]        [P2 Cards]        [P3 Hybrid]        │
│                                                             │
│ [Clipboard]     [Text editing]     [Emoji]                  │
│ [Theme]         [Language]         [Resize]                 │
│                                                             │
└─────────────────────────────────────────────────────────────┘
```

### Access Contract
- **Tools is One Tap Away**: Tapping `[::]` in either Idle or Typing state immediately opens the Tools panel.
- **Settings is Two Taps Max**: `Tools -> [⚙] Settings` in the top-right header guarantees deterministic reach with zero hidden overflow menus.
- **Instant Dismissal**: Tapping `[×]` or resuming keybed typing instantly dismisses the Tools panel with responsive ease-out motion.

---

## 2. Fixed Header Spatial Invariants

The Tools panel header maintains strict spatial anchoring to avoid disorientation:
- **Height**: $48\text{ dp}$ nominal (touch bounds $48\text{dp}$ min).
- **Left Control**: Close `[×]` (or Back `[←]` when navigating inside a sub-tool like Clipboard or Text Editing).
- **Center Element**: Orientation title (`Tools` or current sub-tool name) and live Prototype Switcher pills.
- **Right Control**: Settings gear `[⚙]`. **Permanent invariant position** across all keyboard states. Never shifts, moves, or hides behind overflow.

---

## 3. Shipping Feature Matrix (Zero Dead Tiles Policy)

In accordance with strict anti-clutter invariants, Aeris displays **only fully implemented shipping features**. Unimplemented features (Voice, Floating, Translate, GIF, Stickers, Cloud sync) are strictly prohibited from appearing as dead tiles or disabled placeholders.

| Feature ID | Title | Semantic Subtitle | Implementation Target |
| :--- | :--- | :--- | :--- |
| `CLIPBOARD` | Clipboard | History & pins | `InKeyboardClipboardPanel.kt` |
| `TEXT_EDITING` | Text editing | Select, cut, d-pad | `InKeyboardTextEditingPanel.kt` |
| `EMOJI` | Emoji | Symbols & faces | `InKeyboardEmojiPanel.kt` |
| `THEME` | Theme | Sage, charcoal | `InKeyboardThemePanel.kt` |
| `LANGUAGE` | Language | Switch layout | `sessionController.cycleNextLanguage()` |
| `RESIZE` | Resize | Height scale | `RuntimeKeyboardConfigStore.setHeightPreset()` |

---

## 4. The Three Layout Prototypes (Emil Prototype Principle)

To allow physical user validation on real hardware (Nothing Phone 3) without committing to an unverified model, Aeris provides three genuinely distinct layout prototypes switchable via live header pills:

### P1 — QUIET GRID
- **Grid Layout**: 3 columns (`GridCells.Fixed(3)`).
- **Visual Character**: Minimalist, open, breathable Japanese aesthetic.
- **Container**: No container box or border at rest.
- **Item Hierarchy**: Centered $24\text{dp}$ `AerisIcon` $\rightarrow$ $6\text{dp}$ vertical gap $\rightarrow$ short $12\text{sp}$ title.
- **Interaction**: Subtle tonal pressed highlight on tap.

### P2 — PREMIUM CARDS
- **Grid Layout**: 2 columns (`GridCells.Fixed(2)`).
- **Visual Character**: Tactile, structured Material 3 Expressive card surface.
- **Container**: Rounded container (`RoundedCornerShape(12.dp)`), tonal `keySurface` fill.
- **Item Hierarchy**: Leading $24\text{dp}$ `AerisIcon` $\rightarrow$ $10\text{dp}$ horizontal gap $\rightarrow$ Column with bold $13\text{sp}$ title + $10.5\text{sp}$ live state subtitle (e.g. "Standard", "History & pins").
- **Interaction**: Clear physical tap boundaries with instant pointer-down acknowledgment.

### P3 — HYBRID REACH
- **Layout Model**: Ergonomic thumb-reach split.
- **Upper Reach Zone (2x2 Cards)**: The four highest-frequency tools (`Clipboard`, `Text editing`, `Emoji`, `Theme`) as prominent tactile cards.
- **Lower Reach Zone (Horizontal Bar)**: Secondary configuration tools (`Language`, `Resize`) organized into a quiet, compact horizontal utility row ($36\text{–}40\text{dp}$ height).
- **Ergonomic Rationale**: Minimizes finger travel distance on large screens while maintaining clear utility hierarchy.

---

## 5. Thumb Reach Analysis (Nothing Phone 3 / A024)

On the $6.77"$ display ($1260 \times 2800\text{ px}$ @ 480dpi):
- **Lower Central Zone ($0\text{–}120\text{dp}$ above chin)**: Easiest single-thumb sweep reach for both left and right hands. Allocated to primary productivity tools (Clipboard, Text editing, Emoji).
- **Upper Center Zone ($120\text{–}200\text{dp}$)**: Comfortable reach during intentional utility engagement.
- **Top Right Corner ($200\text{dp}+$ above chin)**: Lower physical reach frequency, but maximum spatial consistency for system settings. The Settings gear is intentionally placed here following standard Android platform convention.
