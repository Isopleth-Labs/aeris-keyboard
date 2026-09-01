# 13 — Custom Layout System Specification

> **Aeris Keyboard — Custom Layout System Specification**
> Version 0.1 · 2026-08-31
>
> *Extends [Architecture Specification (03)](./03-architecture-specification.md) and conforms to [RDA (02)](./02-reference-design-architecture.md) Principle 8: Every keyboard layout uses one common layout schema.*

---

## 1. Purpose

The layout system is a **core pillar** of Aeris Keyboard — not a side feature. It delivers:

- Pixel-like smoothness
- Xperia-style compact precision
- Typewriter-style key feel
- Strong language-specific support
- Deep customization without confusing setup

The system operates at three levels:

| Level | Description | User Effort |
|-------|-------------|-------------|
| **1. Preset layouts** | Ship-ready layouts — tap and go | Zero |
| **2. Editable variants** | Start from a preset, adjust geometry/behavior | Low |
| **3. Fully custom layouts** | Full control over every key, row, and behavior | High |

---

## 2. Layout Categories

Every layout in Aeris belongs to one of ten categories. Each category has its own identity, presets, and best-use scenarios.

### Overview

```
AERIS LAYOUT CATEGORIES
│
├── 1. Standard          Everyday typing, general users
├── 2. Compact           Tighter spacing, more content visible
├── 3. Typewriter        Visually separate keys, tactile look
├── 4. Dense             More keys, less space, productivity focus
├── 5. One-handed        Single-thumb typing on large phones
├── 6. Floating          Movable overlay, multitasking
├── 7. Split             Tablets and foldables
├── 8. Phonepad          12-key nostalgic / regional input
├── 9. Language-specific Designed for how people actually type each language
└── 10. Fully custom     User-built from scratch or from any preset
```

---

### 2.1 Standard Layouts

General-purpose layouts for everyday typing.

| Preset | Description |
|--------|-------------|
| **Standard QWERTY** | Default Android-style full keyboard |
| **Precision QWERTY** | Slightly wider keys, optimized touch targets |
| **Pixel Calm** | Aeris signature — muted tones, calm spacing, smooth motion |
| **Balanced Layout** | Equal key sizes, uniform spacing, neutral feel |

**Best for**: Everyday typing, general users, mixed app usage.

---

### 2.2 Compact Layouts

Tighter key spacing, more screen content visible above keyboard.

| Preset | Description |
|--------|-------------|
| **Xperia Compact** | Sony Xperia-inspired precision compact layout |
| **Compact Precision** | Compact with enhanced touch target expansion |
| **Dense Compact** | Maximum density while remaining usable |
| **Travel Compact** | Minimal height for maximum screen space |

**Best for**: Fast thumb typing, smaller phones, users who prefer dense layouts.

**Key differentiator**: Visible key size is smaller, but actual touch area expands to fill gaps — Xperia-like look without sacrificing accuracy.

---

### 2.3 Typewriter Layouts

Visually distinct keys with stronger tactile appearance.

| Preset | Description |
|--------|-------------|
| **Classic Typewriter** | Round-cornered individual keys, generous spacing |
| **Soft Typewriter** | Softer shadows, muted borders, calm typewriter feel |
| **Typewriter Compact** | Typewriter aesthetics in compact form factor |
| **Mechanical Light** | Mechanical keyboard look, light theme |
| **Mechanical Dark** | Mechanical keyboard look, dark theme |

**Best for**: Users who like individual key feel, power users, aesthetic themes.

---

### 2.4 Dense Productivity Layouts

More keys, less empty space, serious typing focus.

| Preset | Description |
|--------|-------------|
| **BlackBerry Dense** | BlackBerry-inspired dense multi-character layout |
| **Productivity Dense** | Extra row for shortcuts, clipboard, undo/redo |
| **Editor Dense** | Cursor keys, selection tools, formatting shortcuts |
| **Business Dense** | Email shortcuts, @ key prominent, punctuation accessible |

**Best for**: Work typing, email, note-taking, document editing.

---

### 2.5 One-Handed Layouts

Shifted and scaled for single-thumb operation.

| Preset | Description |
|--------|-------------|
| **One-handed Left** | Keyboard pinned to left side (~75% width) |
| **One-handed Right** | Keyboard pinned to right side (~75% width) |
| **Mini Left** | Even smaller (~60% width), left-pinned |
| **Mini Right** | Even smaller (~60% width), right-pinned |

**Best for**: Large phones, commuting, quick replies.

**Switch arrow**: Visible arrow button to flip sides with one tap.

---

### 2.6 Floating Layouts

Keyboard becomes a movable, resizable overlay.

| Preset | Description |
|--------|-------------|
| **Floating Standard** | Full keyboard as a floating window |
| **Floating Compact** | Compact keyboard as a floating window |
| **Floating Mini** | Minimal size floating keyboard |
| **Floating Dense** | Dense layout in floating mode |

**Best for**: Multitasking, tablet use, text editing, drag-and-place typing.

**Behavior**: Draggable to any position, resizable (50%–90% width), adjustable opacity (50%–100%).

---

### 2.7 Split Layouts

Designed for tablets, foldables, and landscape mode.

| Preset | Description |
|--------|-------------|
| **Split Standard** | Standard split with center gap |
| **Split Wide** | Wider split for large tablets |
| **Split Thumb** | Split optimized for thumb reach zones |
| **Split Tablet** | Full tablet-optimized split with number row |

**Best for**: Tablets, foldables, landscape typing.

---

### 2.8 Phonepad Layouts

12-key layouts for Xperia-style old-school mobile typing.

| Preset | Description |
|--------|-------------|
| **12-Key Predictive** | T9-style predictive text |
| **12-Key Multi-tap** | Classic multi-tap (press 2 twice for B) |
| **12-Key Compact** | Smaller 12-key grid |
| **12-Key Large** | Larger 12-key grid for accessibility |

**Best for**: Nostalgic users, one-handed portrait typing, regional language input.

---

### 2.9 Language-Specific Layouts

These are not generic QWERTY remappings. They are designed around how people **actually type** in each language.

#### English

| Preset | Description |
|--------|-------------|
| Standard QWERTY | Default English keyboard |
| Compact QWERTY | Compact English keyboard |
| Typewriter | English typewriter aesthetic |
| Dense Productivity | English with productivity shortcuts |

#### Hindi

| Preset | Description |
|--------|-------------|
| **InScript** | Government of India standard layout |
| **Remington** | Based on Hindi typewriter mapping |
| **KrutiDev Familiar** | Familiar to KrutiDev font users |
| **Hindi Phonetic** | Type Latin → see Devanagari |
| **Compact Hindi** | Compact form of InScript |
| **12-Key Hindi** | Phonepad Hindi input |

#### Punjabi

| Preset | Description |
|--------|-------------|
| **Gurmukhi Standard** | Full Gurmukhi layout |
| **Gurmukhi Compact** | Compact Gurmukhi layout |
| **Punjabi Phonetic** | Type Latin → see Gurmukhi |

#### Gujarati

| Preset | Description |
|--------|-------------|
| **Gujarati Standard** | Full Gujarati layout |
| **Gujarati Compact** | Compact Gujarati layout |
| **Gujarati Phonetic** | Type Latin → see Gujarati script |

#### Marathi

| Preset | Description |
|--------|-------------|
| **Marathi InScript** | InScript for Marathi |
| **Marathi Phonetic** | Phonetic Marathi input |
| **Marathi Compact** | Compact Marathi layout |

#### Bengali

| Preset | Description |
|--------|-------------|
| **Bengali Standard** | Full Bengali layout |
| **Bengali Phonetic** | Phonetic Bengali input |
| **Bengali Compact** | Compact Bengali layout |

#### Tamil

| Preset | Description |
|--------|-------------|
| **Tamil Standard** | Full Tamil layout |
| **Tamil 99** | Tamil 99 keyboard standard |
| **Tamil Phonetic** | Phonetic Tamil input |

#### Telugu

| Preset | Description |
|--------|-------------|
| Telugu Standard | Full Telugu layout |
| Telugu Phonetic | Phonetic Telugu input |

#### Kannada

| Preset | Description |
|--------|-------------|
| Kannada Standard | Full Kannada layout |
| Kannada Phonetic | Phonetic Kannada input |

#### Malayalam

| Preset | Description |
|--------|-------------|
| Malayalam Standard | Full Malayalam layout |
| Malayalam Phonetic | Phonetic Malayalam input |

---

### 2.10 Fully Custom Layouts

The most powerful mode. Users can build a layout from any preset as a starting point.

**Capabilities**:
- Start from any preset
- Duplicate a layout
- Rename a layout
- Change key positions
- Change key sizes
- Hide keys
- Add shortcuts
- Assign symbols
- Create language-specific variants
- Export and import layouts

**User examples**:
- My Layout 1
- My Work Layout
- My Fast Layout
- My One-Hand Layout
- My Hindi Layout

---

## 3. Per-Language Layout Binding

When a user switches language, Aeris loads that language's saved layout automatically.

```
LANGUAGE → LAYOUT BINDING

English    ──► Typewriter
Hindi      ──► KrutiDev Familiar
Gujarati   ──► Compact Phonetic
Punjabi    ──► Gurmukhi Compact
```

### Binding Rules

1. Each language has one **default layout binding**.
2. The binding is set during language setup or in Settings → Languages.
3. When the user switches language (globe key, spacebar long-press, or auto-detection), Aeris loads the bound layout.
4. The transition is **animated** (horizontal slide, 150ms).
5. If no binding exists, fall back to the closest matching preset for that language.
6. If no preset exists for the language, fall back to Standard QWERTY.

### Data Model

```kotlin
data class LanguageLayoutBinding(
    val locale: Locale,
    val layoutId: String,        // ID of the bound layout
    val inputMethod: String,     // e.g., "qwerty", "phonetic", "inscript"
    val isCustom: Boolean        // true if user has customized this binding
)
```

---

## 4. Layout Editor

The layout editor is where users customize their keyboard experience. It is structured into ten sections, each controlling a specific aspect of the layout.

### Editor Architecture

```
LAYOUT EDITOR
│
├── A. Base Layout           Choose the starting layout category
├── B. Key Geometry          Size, spacing, shape of keys
├── C. Key Content           Labels, symbols, hints on each key
├── D. Bottom Row Controls   Which keys appear in the bottom row
├── E. Number & Symbol       Number row, symbol hints, alternate layers
├── F. Gesture Controls      Glide, swipe, flick behavior
├── G. Touch & Feedback      Haptics, sound, preview popups
├── H. Typography & Visuals  Font, theme, surface style
├── I. Smart Typing Rules    Per-layout intelligence settings
└── J. Layout Actions        Save, export, import, share
```

---

### Section A — Base Layout

User selects the starting category:

| Option | Category |
|--------|----------|
| Standard | Standard QWERTY variants |
| Compact | Xperia-style compact variants |
| Typewriter | Typewriter aesthetic variants |
| Dense | Productivity-focused dense variants |
| One-handed | Single-thumb variants |
| Floating | Movable overlay variants |
| Split | Tablet/foldable split variants |
| Phonepad | 12-key variants |
| Custom | Start from any existing layout |

---

### Section B — Key Geometry

Physical dimensions and touch behavior of keys.

| Control | Range | Default | Unit | Step |
|---------|-------|---------|------|------|
| Key width | 0.6 – 1.4 | 1.0 | relative | 0.05 |
| Key height | 36 – 64 | 48 | dp | 2 |
| Horizontal spacing | 0 – 8 | 3 | dp | 1 |
| Vertical spacing | 0 – 8 | 4 | dp | 1 |
| Corner radius | 0 – 24 | 8 | dp | 2 |
| Border thickness | 0 – 3 | 0 | dp | 0.5 |
| Key shadow depth | 0 – 6 | 2 | dp | 1 |
| Row stagger | 0 – 15 | 5 | % | 1 |
| Bottom row height | 40 – 60 | 48 | dp | 2 |
| Touch target size | 40 – 72 | 52 | dp | 2 |
| Visible key size | 28 – 64 | 44 | dp | 2 |
| Adaptive touch expansion | on/off | on | — | — |

> [!IMPORTANT]
> **Visible key size and actual touch area are separate settings internally.** This allows Aeris to maintain a compact Xperia-like look without hurting typing accuracy. The touch target expands to fill gaps between visible keys, providing full-coverage hit testing even when keys appear small.

```
VISIBLE vs TOUCH TARGET

┌─────────────────────────────┐
│  ┌───┐   ┌───┐   ┌───┐     │  Visible keys (small, compact)
│  │ Q │   │ W │   │ E │     │
│  └───┘   └───┘   └───┘     │
│                             │
│ ████████████████████████████│  Touch targets (full coverage)
│ █  Q  ██  W  ██  E  ██ R  █│  No dead zones between keys
│ ████████████████████████████│
└─────────────────────────────┘
```

---

### Section C — Key Content

What appears on each key and what happens on interaction.

| Control | Description | Example |
|---------|-------------|---------|
| Primary label | Main character displayed | `q` |
| Secondary label | Small label (corner position) | `1` |
| Long-press symbol | Character on long-press popup | `à`, `á`, `â` |
| Flick-down symbol | Character on downward flick | `1` |
| Alternate symbol | Symbol layer equivalent | `!` |
| Number hint | Number hint displayed on key | `1` |
| Uppercase label style | How uppercase is shown | `Q` vs `q` (always show case) |
| Symbol hint visibility | Show/hide symbol hints on keys | on/off |
| Hint font size | Size of hint labels | 8–12sp |

### Key Content Data Model

```kotlin
data class KeyContent(
    val primary: String,             // "q"
    val primaryLabel: String?,       // Display override (null = use primary)
    val secondary: String?,          // "1" (shown in corner)
    val longPress: List<String>,     // ["à", "á", "â", "ä", "1"]
    val flickDown: String?,          // "1"
    val flickUp: String?,            // "Q" or custom
    val flickLeft: String?,          // Optional directional flick
    val flickRight: String?,         // Optional directional flick
    val alternate: String?,          // Symbol layer: "!"
    val numberHint: String?,         // "1" (shown as hint)
    val uppercaseStyle: UppercaseStyle,  // TRANSFORM, FIXED, LABEL_ONLY
    val showSymbolHint: Boolean,     // Show alternate symbol as hint
    val hintFontSizeSp: Int          // 8-12
)

enum class UppercaseStyle {
    TRANSFORM,     // Label transforms with shift state (q → Q)
    FIXED,         // Label always shows one case
    LABEL_ONLY     // Label changes but key output follows shift state
}
```

---

### Section D — Bottom Row Controls

The bottom row is the most personalized part of the keyboard.

#### Available Bottom Row Keys

| Key | Description | Default Visibility |
|-----|-------------|-------------------|
| Emoji key | Opens emoji picker | ✅ Visible |
| Language switch key | Globe icon, switches language | ✅ Visible (if 2+ languages) |
| Voice key | Microphone for voice input | ❌ Hidden |
| Clipboard key | Opens clipboard manager | ❌ Hidden |
| Comma key | Dedicated comma | ✅ Visible |
| Full stop key | Dedicated period | ✅ Visible |
| Settings shortcut | Opens settings (long-press) | ❌ Hidden |
| Custom shortcut key | User-assigned action | ❌ Hidden |
| Dedicated number key | Switches to number layer | ❌ Hidden |

#### Adjustable Widths

| Key | Width Range | Default |
|-----|-------------|---------|
| Enter key | 1.0 – 2.0 | 1.5 (relative units) |
| Spacebar | 2.0 – 6.0 | 4.0 (relative units) |

#### Bottom Row Profiles

Pre-built bottom row configurations:

| Profile | Keys Shown |
|---------|------------|
| **Minimal** | ?123, Space, Enter |
| **Standard** | ?123, 🌐, Comma, Space, Period, Enter |
| **Productivity** | ?123, 🌐, Clipboard, Comma, Space, Period, Voice, Enter |
| **Expression** | ?123, 🌐, Emoji, Comma, Space, Period, Voice, Enter |
| **Custom** | User-defined combination |

```
BOTTOM ROW PROFILES

Minimal:
┌──────┬──────────────────────────────┬──────┐
│ ?123 │           Space              │  ↵   │
└──────┴──────────────────────────────┴──────┘

Standard:
┌──────┬────┬────┬──────────────┬────┬──────┐
│ ?123 │ 🌐 │ ,  │    Space     │ .  │  ↵   │
└──────┴────┴────┴──────────────┴────┴──────┘

Productivity:
┌──────┬────┬────┬────┬────────┬────┬────┬──────┐
│ ?123 │ 🌐 │ 📋 │ ,  │ Space  │ .  │ 🎤 │  ↵   │
└──────┴────┴────┴────┴────────┴────┴────┴──────┘

Expression:
┌──────┬────┬────┬────┬────────┬────┬────┬──────┐
│ ?123 │ 🌐 │ 😀 │ ,  │ Space  │ .  │ 🎤 │  ↵   │
└──────┴────┴────┴────┴────────┴────┴────┴──────┘
```

---

### Section E — Number and Symbol Controls

| Control | Options | Default |
|---------|---------|---------|
| Number row | on / off | off |
| Number row in password fields | on / off | on |
| Number row only in selected layouts | per-layout toggle | — |
| Symbol hints on keys | on / off | on |
| Long-press symbols | on / off | on |
| Flick symbols | on / off | off |
| Alternate symbol layers | 1 / 2 / 3 layers | 2 |
| Currency row | on / off | off |
| Math symbol row | on / off | off |

#### Currency Row

```
┌──────┬──────┬──────┬──────┬──────┬──────┬──────┐
│  $   │  €   │  £   │  ¥   │  ₹   │  ₩   │  ₿   │
└──────┴──────┴──────┴──────┴──────┴──────┴──────┘
```

#### Math Symbol Row

```
┌──────┬──────┬──────┬──────┬──────┬──────┬──────┐
│  +   │  −   │  ×   │  ÷   │  =   │  %   │  √   │
└──────┴──────┴──────┴──────┴──────┴──────┴──────┘
```

---

### Section F — Gesture Controls

| Control | Options | Default |
|---------|---------|---------|
| Glide typing | on / off | on |
| Swipe delete | on / off (swipe left on backspace = delete word) | on |
| Spacebar cursor control | on / off (swipe on spacebar moves cursor) | on |
| Flick symbol input | on / off (flick key for secondary symbol) | off |
| Hold-and-drag character variants | on / off (hold key, drag to variant) | on |
| Long-press delay | 150 – 600 ms | 300 ms |
| Flick sensitivity | Low / Medium / High | Medium |
| Gesture trail visibility | on / off (glide trace line) | on |

```
GESTURE INTERACTIONS

Swipe Delete:
  ← swipe on ⌫  →  Delete entire word

Spacebar Cursor:
  ← swipe on Space →  Move cursor left/right

Flick Symbol:
  ↓ flick on Q  →  Input "1"

Hold-and-Drag:
  Hold E → drag to é, è, ê, ë
```

---

### Section G — Touch and Feedback

#### Haptic Controls

| Control | Options | Default |
|---------|---------|---------|
| Haptics | on / off | on |
| Haptic strength | 0% – 100% (slider) | 40% |
| Haptic style | Soft / Crisp / Precise / Strong / System | Crisp |

#### Haptic Style Definitions

| Style | Character | Implementation |
|-------|-----------|----------------|
| **Soft** | Gentle, barely perceptible | VibrationEffect.EFFECT_TICK at 30% |
| **Crisp** | Clean, defined tap | VibrationEffect.EFFECT_CLICK at 50% |
| **Precise** | Sharp, mechanical feel | Custom waveform, short duration |
| **Strong** | Definite, heavy feedback | VibrationEffect.EFFECT_HEAVY_CLICK at 80% |
| **System** | Whatever Android default is | HapticFeedbackConstants.KEYBOARD_TAP |

#### Sound Controls

| Control | Options | Default |
|---------|---------|---------|
| Sound | on / off | off |
| Key sound volume | 0% – 100% | 50% |

#### Preview Controls

| Control | Options | Default |
|---------|---------|---------|
| Key preview | on / off | on |
| Preview style | Popup / Magnify / Highlight / None | Popup |
| Preview size | Small / Medium / Large | Medium |

#### Touch Calibration

| Control | Options | Default |
|---------|---------|---------|
| Touch calibration mode | Standard / Left-lean / Right-lean / Custom | Standard |

Touch calibration adjusts the hit-test offset to account for how users naturally hold their phone:

```
TOUCH CALIBRATION

Standard:         Left-lean:        Right-lean:
  ┌───┐             ┌───┐             ┌───┐
  │ ● │  center     │●  │  left       │  ●│  right
  └───┘             └───┘             └───┘
  Touch point       Touch point       Touch point
  = key center      shifted left      shifted right
```

---

### Section H — Typography and Visuals

#### Font Controls

| Control | Options | Default |
|---------|---------|---------|
| Keyboard font | System / Roboto / Inter / Outfit / Monospace | Roboto |
| Label size | 12 – 24 sp | 18 sp |
| Symbol size | 8 – 16 sp | 12 sp |

#### Theme Controls

| Control | Options | Default |
|---------|---------|---------|
| Theme | Light / Dark / System / Custom | System |
| Dynamic color | on / off | on |

#### Surface Style

| Style | Description |
|-------|-------------|
| **Flat** | No shadow, no border, filled background |
| **Soft** | Subtle shadow, no border, soft elevation |
| **Typewriter** | Distinct border, visible shadow, individual key feel |
| **Glass** | Semi-transparent, blur background, modern look |
| **Dense** | Minimal spacing, thin borders, compact feel |
| **Minimal** | Nearly invisible key boundaries, clean surface |

```
SURFACE STYLES

Flat:          Soft:          Typewriter:
┌────────┐    ╭────────╮    ┌────────┐
│   Q    │    │   Q    │    │   Q    │ ← visible border
│        │    │        │    │        │ ← drop shadow
└────────┘    ╰────────╯    └────────┘
               ░░░░░░░░      ▓▓▓▓▓▓▓▓

Glass:         Dense:         Minimal:
╭╌╌╌╌╌╌╌╌╮    ┌──────┐
│   Q    ▒│    │  Q   │       Q   W   E
│        ▒│    │      │
╰╌╌╌╌╌╌╌╌╯    └──────┘    (no visible boundary)
  blur bg      tight fit
```

#### Additional Visual Controls

| Control | Options | Default |
|---------|---------|---------|
| Border style | None / Thin / Standard / Bold | None |
| Shadow style | None / Soft / Medium / Hard | Soft |
| Background opacity | 50% – 100% | 100% |

---

### Section I — Smart Typing Rules (Per Layout)

> [!IMPORTANT]
> Smart typing settings can be saved **per layout**. This means different layouts can have different intelligence behaviors.

| Control | Options | Default |
|---------|---------|---------|
| Auto-correct | on / off | on |
| Next-word prediction | on / off | on |
| Smart suggestions | on / off | on |
| Emoji suggestions | on / off | off |
| Grammar suggestions | on / off | on |
| Spell check | on / off | on |
| Quick replies | on / off | off |
| Contact suggestions | on / off | off |
| Multilingual prediction | on / off | on (if 2+ languages) |

#### Per-Layout Intelligence Examples

| Layout | Autocorrect | Predictions | Spell Check | Grammar |
|--------|-------------|-------------|-------------|---------|
| **Work Layout** | Moderate | On | On | On |
| **Secure Layout** | Off | Off | Off | Off |
| **Typewriter Layout** | Conservative | Minimal (1 suggestion) | On | Off |
| **Quick Reply Layout** | Aggressive | On + Quick replies | On | Off |
| **Coding Layout** | Off | Off | Off | Off |

---

### Section J — Layout Actions

| Action | Description |
|--------|-------------|
| **Create layout** | Start from a preset or blank |
| **Duplicate layout** | Copy an existing layout as a starting point |
| **Rename layout** | Change the display name |
| **Reset layout** | Restore to the original preset values |
| **Delete layout** | Remove a custom layout (presets cannot be deleted) |
| **Export layout** | Save as `.aeris-layout` JSON file |
| **Import layout** | Load from `.aeris-layout` file |
| **Share layout file** | Share via Android share sheet |
| **Back up all layouts** | Export all custom layouts as encrypted archive |
| **Restore all layouts** | Import from backup archive |

---

## 5. Layout Data Model

### 5.1 Complete Layout Schema

Every saved layout — preset or custom — uses this structure:

```json
{
  "$schema": "aeris-layout-v2",
  "layoutId": "custom_my_work_layout_01",
  "layoutName": "My Work Layout",
  "language": "en_US",
  "layoutCategory": "dense",
  "presetSource": "blackberry_dense",
  "isCustom": true,
  "version": 1,
  "createdAt": "2026-09-01T10:00:00Z",
  "modifiedAt": "2026-09-15T14:30:00Z",
  "exportVersion": 1,

  "geometry": {
    "keyWidth": 1.0,
    "keyHeightDp": 48,
    "horizontalSpacingDp": 3,
    "verticalSpacingDp": 4,
    "cornerRadiusDp": 8,
    "borderThicknessDp": 0,
    "keyShadowDepthDp": 2,
    "rowStaggerPercent": 5,
    "bottomRowHeightDp": 48,
    "touchTargetSizeDp": 52,
    "visibleKeySizeDp": 44,
    "adaptiveTouchExpansion": true
  },

  "keyMap": {
    "rows": [
      {
        "id": "row_1",
        "keys": [
          {
            "id": "key_q",
            "content": {
              "primary": "q",
              "secondary": "1",
              "longPress": ["1", "à", "á", "â", "ä"],
              "flickDown": "1",
              "flickUp": null,
              "alternate": "!",
              "numberHint": "1",
              "uppercaseStyle": "TRANSFORM",
              "showSymbolHint": true,
              "hintFontSizeSp": 10
            },
            "width": 1.0,
            "style": "NORMAL",
            "repeatable": false,
            "action": null
          }
        ]
      }
    ],
    "layers": {
      "default": "...",
      "shift": "...",
      "symbols_1": "...",
      "symbols_2": "...",
      "symbols_3": "..."
    }
  },

  "symbolConfig": {
    "numberRowEnabled": false,
    "numberRowInPasswordFields": true,
    "symbolHintsOnKeys": true,
    "longPressSymbols": true,
    "flickSymbols": false,
    "alternateSymbolLayers": 2,
    "currencyRowEnabled": false,
    "mathSymbolRowEnabled": false
  },

  "bottomRow": {
    "profile": "standard",
    "keys": [
      { "type": "SYMBOL_SWITCH", "width": 1.2 },
      { "type": "LANGUAGE_SWITCH", "width": 1.0 },
      { "type": "COMMA", "width": 1.0 },
      { "type": "SPACE", "width": 4.0, "label": "English US" },
      { "type": "PERIOD", "width": 1.0 },
      { "type": "ENTER", "width": 1.5 }
    ],
    "emojiKey": true,
    "voiceKey": false,
    "clipboardKey": false,
    "settingsShortcut": false,
    "customShortcutKey": null,
    "dedicatedNumberKey": false
  },

  "gestures": {
    "glideTyping": true,
    "swipeDelete": true,
    "spacebarCursorControl": true,
    "flickSymbolInput": false,
    "holdAndDragVariants": true,
    "longPressDelayMs": 300,
    "flickSensitivity": "MEDIUM",
    "gestureTrailVisible": true
  },

  "feedback": {
    "haptics": true,
    "hapticStrengthPercent": 40,
    "hapticStyle": "CRISP",
    "sound": false,
    "soundVolumePercent": 50,
    "keyPreview": true,
    "previewStyle": "POPUP",
    "previewSize": "MEDIUM",
    "touchCalibration": "STANDARD"
  },

  "appearance": {
    "font": "ROBOTO",
    "labelSizeSp": 18,
    "symbolSizeSp": 12,
    "theme": "SYSTEM",
    "dynamicColor": true,
    "surfaceStyle": "SOFT",
    "borderStyle": "NONE",
    "shadowStyle": "SOFT",
    "backgroundOpacityPercent": 100
  },

  "smartTyping": {
    "autoCorrect": true,
    "nextWordPrediction": true,
    "smartSuggestions": true,
    "emojiSuggestions": false,
    "grammarSuggestions": true,
    "spellCheck": true,
    "quickReplies": false,
    "contactSuggestions": false,
    "multilingualPrediction": true
  }
}
```

### 5.2 Kotlin Data Model

```kotlin
data class AerisLayout(
    val layoutId: String,
    val layoutName: String,
    val language: String,                // Locale string
    val layoutCategory: LayoutCategory,
    val presetSource: String?,           // null if built from scratch
    val isCustom: Boolean,
    val version: Int,
    val createdAt: Instant,
    val modifiedAt: Instant,
    val exportVersion: Int,

    val geometry: LayoutGeometry,
    val keyMap: KeyMap,
    val symbolConfig: SymbolConfig,
    val bottomRow: BottomRowConfig,
    val gestures: GestureConfig,
    val feedback: FeedbackConfig,
    val appearance: AppearanceConfig,
    val smartTyping: SmartTypingConfig
)

enum class LayoutCategory {
    STANDARD, COMPACT, TYPEWRITER, DENSE,
    ONE_HANDED, FLOATING, SPLIT, PHONEPAD,
    LANGUAGE_SPECIFIC, CUSTOM
}

data class LayoutGeometry(
    val keyWidth: Float,                 // 0.6 – 1.4, default 1.0
    val keyHeightDp: Int,                // 36 – 64, default 48
    val horizontalSpacingDp: Int,        // 0 – 8, default 3
    val verticalSpacingDp: Int,          // 0 – 8, default 4
    val cornerRadiusDp: Int,             // 0 – 24, default 8
    val borderThicknessDp: Float,        // 0 – 3, default 0
    val keyShadowDepthDp: Int,           // 0 – 6, default 2
    val rowStaggerPercent: Int,          // 0 – 15, default 5
    val bottomRowHeightDp: Int,          // 40 – 60, default 48
    val touchTargetSizeDp: Int,          // 40 – 72, default 52
    val visibleKeySizeDp: Int,           // 28 – 64, default 44
    val adaptiveTouchExpansion: Boolean  // default true
)

enum class HapticStyle { SOFT, CRISP, PRECISE, STRONG, SYSTEM }
enum class PreviewStyle { POPUP, MAGNIFY, HIGHLIGHT, NONE }
enum class TouchCalibration { STANDARD, LEFT_LEAN, RIGHT_LEAN, CUSTOM }
enum class SurfaceStyle { FLAT, SOFT, TYPEWRITER, GLASS, DENSE, MINIMAL }
enum class FlickSensitivity { LOW, MEDIUM, HIGH }
```

---

## 6. User Flows

### 6.1 Quick Setup Flow (First Launch)

When a user starts Aeris for the first time:

```
STEP 1: Choose language(s)
┌─────────────────────────────────┐
│  What languages do you type in? │
│                                 │
│  ✓ English (US)                 │
│  ✓ Hindi                        │
│  ○ Gujarati                     │
│  ○ Punjabi                      │
│  ○ Marathi                      │
│  ○ + Add language               │
│                                 │
│           [Continue]            │
└─────────────────────────────────┘

STEP 2: Choose layout style
┌─────────────────────────────────┐
│  Pick a typing style            │
│                                 │
│  ┌──────┐ ┌──────┐ ┌──────┐   │
│  │ Calm │ │Compact│ │ Type │   │
│  │      │ │      │ │writer│   │
│  └──────┘ └──────┘ └──────┘   │
│  ┌──────┐ ┌──────┐ ┌──────┐   │
│  │  One │ │Dense │ │Phone │   │
│  │ hand │ │      │ │ pad  │   │
│  └──────┘ └──────┘ └──────┘   │
│                                 │
│           [Continue]            │
└─────────────────────────────────┘

STEP 3: Choose size and density
┌─────────────────────────────────┐
│  How do you like your keys?     │
│                                 │
│  Key height   ────●──── (48dp)  │
│  Key spacing  ──●────── (3dp)   │
│                                 │
│  [Preview keyboard here]        │
│                                 │
│           [Continue]            │
└─────────────────────────────────┘

STEP 4: Choose feedback style
┌─────────────────────────────────┐
│  How should keys feel?          │
│                                 │
│  ○ Soft        ○ Crisp          │
│  ○ Precise     ○ Strong         │
│                                 │
│  Haptic strength ───●── (40%)   │
│  Sound  [OFF]                   │
│                                 │
│           [Continue]            │
└─────────────────────────────────┘

STEP 5: Choose privacy mode
┌─────────────────────────────────┐
│  Privacy settings               │
│                                 │
│  Secure Typing Mode   [AUTO]    │
│  Learn from typing    [ON]      │
│  Clipboard history    [ON]      │
│  Crash reporting      [OFF]     │
│                                 │
│           [Finish]              │
└─────────────────────────────────┘
```

**Result**: Aeris creates the user's first personal layout automatically based on these choices.

---

### 6.2 Advanced Layout Editing Flow

For users who want full control:

```
1. Settings → Layouts → [Choose layout]
                │
                ▼
2. Tap "Edit" or "Duplicate"
                │
                ▼
3. LAYOUT EDITOR opens with live preview
                │
    ┌───────────┼───────────┐
    │           │           │
    ▼           ▼           ▼
  Geometry    Content     Behavior
  (B, H)     (C, D, E)   (F, G, I)
                │
                ▼
4. Live preview updates with each change
                │
                ▼
5. [Save] / [Save As New] / [Reset] / [Cancel]
```

---

### 6.3 Layout Import/Export Flow

```
EXPORT:
  Settings → Layouts → [Layout] → Export
    │
    ▼
  Generate .aeris-layout JSON file
    │
    ▼
  Android Share Sheet
    │
    ├── Share via Bluetooth
    ├── Share via messaging app
    ├── Save to Files
    └── Copy to clipboard

IMPORT:
  Open .aeris-layout file (from any source)
    │
    ▼
  Aeris validates schema
    │
    ├── Valid → Preview layout → [Import] / [Cancel]
    └── Invalid → Error message with details
```

---

## 7. Preset Manifest (V1 Launch)

### Global Presets

| Preset Name | Category | Key Height | Spacing | Style |
|-------------|----------|------------|---------|-------|
| Pixel Calm | Standard | 48dp | 3dp | Soft |
| Precision QWERTY | Standard | 50dp | 4dp | Flat |
| Xperia Compact | Compact | 44dp | 2dp | Soft |
| Typewriter Light | Typewriter | 52dp | 5dp | Typewriter |
| Typewriter Dark | Typewriter | 52dp | 5dp | Typewriter |
| BlackBerry Dense | Dense | 42dp | 1dp | Dense |
| One-handed Left | One-handed | 48dp | 3dp | Soft |
| One-handed Right | One-handed | 48dp | 3dp | Soft |
| Floating Compact | Floating | 44dp | 2dp | Soft |
| Split Tablet | Split | 48dp | 3dp | Soft |
| 12-Key Predictive | Phonepad | 56dp | 2dp | Flat |

### Hindi Presets

| Preset Name | Type | Notes |
|-------------|------|-------|
| Hindi InScript | Standard | Government standard Devanagari layout |
| Hindi Remington | Standard | Hindi typewriter mapping |
| Hindi KrutiDev Familiar | Standard | Familiar to KrutiDev users |
| Hindi Phonetic | Phonetic | Type Latin → Devanagari |
| Hindi Compact | Compact | Compact InScript variant |
| Hindi 12-Key | Phonepad | 12-key Hindi input |

### Gujarati Presets

| Preset Name | Type | Notes |
|-------------|------|-------|
| Gujarati Standard | Standard | Full Gujarati layout |
| Gujarati Phonetic | Phonetic | Type Latin → Gujarati |
| Gujarati Compact | Compact | Compact Gujarati |

### Punjabi Presets

| Preset Name | Type | Notes |
|-------------|------|-------|
| Punjabi Gurmukhi | Standard | Full Gurmukhi layout |
| Punjabi Phonetic | Phonetic | Type Latin → Gurmukhi |
| Punjabi Compact | Compact | Compact Gurmukhi |

---

## 8. Release Phasing

### V1 — Must-Have

**Layouts**:
- Standard QWERTY, Precision QWERTY, Pixel Calm
- Xperia Compact
- Typewriter Light, Typewriter Dark
- One-handed Left/Right
- Floating Standard
- 12-Key Predictive

**Language layouts**:
- English (Standard, Compact, Typewriter, Dense)
- Hindi (InScript, Remington, KrutiDev Familiar, Phonetic)
- Gujarati (Phonetic)
- Punjabi (Gurmukhi)

**Customization**:
- Key height, key spacing, corner radius
- Number row toggle
- Bottom row controls (emoji, voice, clipboard toggles)
- Long-press symbols, flick symbols
- Haptic strength + style, sound toggle
- Key preview style
- Save/duplicate/rename/delete custom layout
- Export/import layout as JSON

### V1.5 — Enhancement

- Split layouts
- Dense productivity layouts (BlackBerry Dense, Editor Dense)
- Per-layout smart typing rules
- Per-language saved layout profiles (auto-switch on language change)
- Custom symbol layers
- Extra bottom row profiles
- Advanced preview styles (Magnify, Highlight)
- Layout sharing as `.aeris-layout` pack
- Encrypted layout backup
- Visual touch calibration tool

### V2 — Power

- Full drag-and-drop key rearrangement
- Custom macro key
- Custom shortcut bar
- Build layout from blank canvas
- Tablet-first split editor
- Script-specific specialist layouts
- Layout marketplace / community import
- Advanced phonepad editor
- Power-user automation profiles
- Context-aware auto-layout switching:

```
CONTEXT-AWARE AUTO-SWITCH (V2)

Messaging app      ──► Compact layout
Document editor    ──► Typewriter layout
Password field     ──► Secure Minimal layout
Tablet landscape   ──► Split layout
Banking app        ──► Secure (no intelligence)
Email app          ──► Business Dense
```

---

## 9. Integration with Architecture

### 9.1 Module Mapping

| Layout System Component | Build Module | Notes |
|------------------------|--------------|-------|
| Layout schema + parser | `:layout-engine` | Core schema validation |
| Layout validator | `:layout-engine` | Import validation, security checks |
| Layout resolver | `:ime-core` | Resolves active layout for session |
| Language binding resolver | `:ime-core` | Per-language layout lookup |
| Layout presets (JSON) | `:layout-engine` | Bundled as assets |
| Layout editor UI | `:settings` | Settings Activity |
| Key geometry rendering | `:ime-renderer` | KeyRenderer |
| Touch target calculation | `:ime-touch` | TouchEngine |
| Layout import/export | `:layout-engine` | File I/O with security validation |
| Smart typing per-layout | `:ime-core` | Session configuration |

### 9.2 Architecture Pipeline

The layout system has a strict processing pipeline. Each stage is a separate component with a defined responsibility.

```
LayoutDefinition (JSON / preset / custom)
      │
      ▼
LayoutValidator
      │  Schema validation, security checks, constraint enforcement
      ▼
LayoutResolver
      │  Selects the correct layout for the current session context
      ▼
LanguageBindingResolver
      │  Maps current language to its bound layout
      ▼
LayoutRenderer
      │  Computes visual geometry and draws keys
      ▼
TouchTargetEngine
      │  Computes touch geometry (independent of visual)
      ▼
GestureEngine
      │  Maps gestures to actions based on gesture config
      ▼
InputConnection
         Commits characters to the target app
```

### 9.3 Separation of Concerns

These five aspects of a layout are **independent data structures** stored and processed separately. Mixing them leads to untestable, fragile code.

```
LAYOUT CONCERNS (never conflated)

Visual geometry         What the user sees
  ≠
Touch geometry          What the touch system detects
  ≠
Character mapping       What characters keys produce
  ≠
Gesture mapping         What gestures do on the layout
  ≠
Smart typing policy     What intelligence is active
```

| Concern | Data Source | Consumed By | Modifiable By |
|---------|------------|-------------|---------------|
| Visual geometry | `LayoutGeometry` + `AppearanceConfig` | `LayoutRenderer` (KeyRenderer) | Layout editor Section B, H |
| Touch geometry | `LayoutGeometry.touchTargetSizeDp` + `adaptiveTouchExpansion` | `TouchTargetEngine` | Layout editor Section B |
| Character mapping | `KeyMap` + `KeyContent` | `InputSession`, `CompositionEngine` | Layout editor Section C, E |
| Gesture mapping | `GestureConfig` | `GestureEngine` | Layout editor Section F |
| Smart typing policy | `SmartTypingConfig` | `InputSession` → engine enable/disable | Layout editor Section I |

**Rule**: A change to visual geometry must never alter character mapping. A change to gesture mapping must never affect touch targets. Each concern has its own data path from schema to execution.

### 9.4 RDA Compliance

| RDA Principle | Layout System Compliance |
|---------------|--------------------------|
| **P8**: Common layout schema | ✅ Every layout — preset, language-specific, custom — uses the same `AerisLayout` schema |
| **P7**: Same engine interfaces | ✅ Language-specific layouts use standard `LanguagePack` interface |
| **P9**: Secure Typing Mode | ✅ Per-layout smart typing allows "Secure Layout" with all intelligence off |
| **P5**: UI thread only for keys | ✅ Layout parsing and loading happen on IO thread; only rendering on UI thread |
| **P1**: Typing never waits for AI | ✅ Layout loading is async; fallback to default is instant |
| **P10**: Minimum permissions | ✅ Layout import uses scoped storage; no file-system permissions required |

---

## 10. Schema Versioning

### 10.1 Schema Version Field

Every layout file carries a schema version:

```json
{
  "$schema": "aeris-layout",
  "schemaVersion": 1,
  "layoutId": "custom_my_work_layout_01",
  "..."
}
```

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `schemaVersion` | `Int` | **Yes** | The layout schema version this file conforms to |

### 10.2 Version Lifecycle

| Schema Version | Introduced In | Supports |
|----------------|---------------|----------|
| 1 | V1 | Base layout system — geometry, key map, bottom row, gestures, feedback, appearance, smart typing |
| 2 | V1.5 (planned) | Per-layout smart typing rules, custom symbol layers, bottom row profiles, touch calibration presets |
| 3 | V2 (planned) | Drag-and-drop positions, macro keys, shortcut bar, context-aware triggers |

### 10.3 Migration Rules

```kotlin
object LayoutMigrator {

    fun migrate(layout: RawLayoutJson): Result<AerisLayout> {
        val version = layout.schemaVersion ?: return Result.failure(
            LayoutError.MissingSchemaVersion
        )
        
        return when {
            version == CURRENT_SCHEMA_VERSION -> parse(layout)
            version < CURRENT_SCHEMA_VERSION  -> migrateUp(layout, version)
            version > CURRENT_SCHEMA_VERSION  -> Result.failure(
                LayoutError.SchemaVersionTooNew(version, CURRENT_SCHEMA_VERSION)
            )
            else -> Result.failure(LayoutError.InvalidSchemaVersion(version))
        }
    }
    
    private fun migrateUp(layout: RawLayoutJson, from: Int): Result<AerisLayout> {
        var current = layout
        var currentVersion = from
        
        while (currentVersion < CURRENT_SCHEMA_VERSION) {
            current = migrations[currentVersion]?.invoke(current)
                ?: return Result.failure(LayoutError.NoMigrationPath(currentVersion))
            currentVersion++
        }
        
        return parse(current)
    }
}
```

**Migration guarantees**:
- Every schema version bump includes a migration function from the previous version
- Migrations are **forward-only** (no downgrade)
- Migrations are **non-destructive** — new fields get defaults, removed fields are dropped
- Migrations are **tested** — every version pair has a migration test (see §18)
- If migration fails, the layout is not loaded and the user is notified with graceful fallback

---

## 11. Validation Rules

### 11.1 Validation Pipeline

Every layout — whether loaded from a preset, edited by the user, or imported from a file — passes through the same validation pipeline.

```
Raw JSON
    │
    ▼
┌──────────────────────────────────┐
│  Stage 1: Structural Validation  │
│  • Valid JSON syntax             │
│  • Required fields present       │
│  • Field types correct           │
│  • schemaVersion recognized      │
└──────────────┬───────────────────┘
               │
               ▼
┌──────────────────────────────────┐
│  Stage 2: Semantic Validation    │
│  • No duplicate key IDs          │
│  • No duplicate row IDs          │
│  • Key widths sum to valid total │
│  • Layer references resolve      │
│  • Language IDs are valid locales │
└──────────────┬───────────────────┘
               │
               ▼
┌──────────────────────────────────┐
│  Stage 3: Constraint Validation  │
│  • Values within defined ranges  │
│  • Touch targets ≥ minimum       │
│  • File size within limit        │
│  • Key count within limit        │
│  • Layer count within limit      │
└──────────────┬───────────────────┘
               │
               ▼
┌──────────────────────────────────┐
│  Stage 4: Security Validation    │
│  • No executable code            │
│  • No file path references       │
│  • No HTML/script injection      │
│  • String lengths within bounds  │
│  • No control characters in text │
└──────────────┬───────────────────┘
               │
               ▼
  Valid AerisLayout  or  ValidationError[]
```

### 11.2 Validation Rules Table

| Rule ID | Stage | Rule | Error |
|---------|-------|------|-------|
| V-001 | 1 | JSON must parse without error | `MALFORMED_JSON` |
| V-002 | 1 | `schemaVersion` field must be present | `MISSING_SCHEMA_VERSION` |
| V-003 | 1 | `schemaVersion` must be ≤ `CURRENT_SCHEMA_VERSION` | `SCHEMA_TOO_NEW` |
| V-004 | 1 | `layoutId` must be present and non-empty | `MISSING_LAYOUT_ID` |
| V-005 | 1 | `layoutName` must be present and non-empty | `MISSING_LAYOUT_NAME` |
| V-006 | 1 | All required geometry fields must be present | `INCOMPLETE_GEOMETRY` |
| V-007 | 1 | At least one row with at least one key must exist | `EMPTY_LAYOUT` |
| V-010 | 2 | All `key.id` values must be unique within the layout | `DUPLICATE_KEY_ID` |
| V-011 | 2 | All `row.id` values must be unique within the layout | `DUPLICATE_ROW_ID` |
| V-012 | 2 | Key widths in a row must sum to a value between 8.0 and 14.0 | `INVALID_ROW_WIDTH` |
| V-013 | 2 | Layer references in `layers` map must match defined layer types | `UNKNOWN_LAYER` |
| V-014 | 2 | `language` must be a valid BCP 47 locale string or `"*"` (universal) | `INVALID_LOCALE` |
| V-015 | 2 | `presetSource` (if specified) must reference an existing preset ID | `UNKNOWN_PRESET` |
| V-016 | 2 | Bottom row must contain at least `SPACE` and `ENTER` keys | `INCOMPLETE_BOTTOM_ROW` |
| V-020 | 3 | `keyHeightDp` must be 36–64 | `KEY_HEIGHT_OUT_OF_RANGE` |
| V-021 | 3 | `touchTargetSizeDp` must be ≥ 40 | `TOUCH_TARGET_TOO_SMALL` |
| V-022 | 3 | `visibleKeySizeDp` must be ≥ 20 | `VISIBLE_KEY_TOO_SMALL` |
| V-023 | 3 | `touchTargetSizeDp` must be ≥ `visibleKeySizeDp` | `TOUCH_SMALLER_THAN_VISIBLE` |
| V-024 | 3 | Total key count must be ≤ 120 per layer | `TOO_MANY_KEYS` |
| V-025 | 3 | Total layers must be ≤ 6 | `TOO_MANY_LAYERS` |
| V-026 | 3 | `longPress` array per key must be ≤ 12 entries | `TOO_MANY_LONGPRESS` |
| V-027 | 3 | Layout file size must be ≤ 256 KB | `FILE_TOO_LARGE` |
| V-028 | 3 | `cornerRadiusDp` must be 0–24 | `CORNER_RADIUS_OUT_OF_RANGE` |
| V-029 | 3 | `longPressDelayMs` must be 150–600 | `LONG_PRESS_DELAY_OUT_OF_RANGE` |
| V-030 | 4 | No field may contain `<script>`, `javascript:`, or executable patterns | `EXECUTABLE_CONTENT` |
| V-031 | 4 | No field may contain file path patterns (`/`, `\`, `file://`, `content://`) | `PATH_INJECTION` |
| V-032 | 4 | String field lengths must be ≤ 64 characters (labels) or ≤ 256 characters (descriptions) | `STRING_TOO_LONG` |
| V-033 | 4 | No control characters (U+0000–U+001F except U+000A) in any string | `CONTROL_CHARACTERS` |
| V-034 | 4 | `layoutId` must match pattern `^[a-z0-9_]{1,64}$` | `INVALID_LAYOUT_ID_FORMAT` |

---

## 12. Safe Fallback Behavior

### 12.1 Fallback Chain

If the active layout fails to load, Aeris must recover **instantly** without user intervention.

```
Attempt to load active layout
         │
         ├── Success → Use it
         │
         ▼ Failure
Attempt to load language's default preset
         │
         ├── Success → Use it, notify user
         │
         ▼ Failure
Attempt to load Standard QWERTY (English)
         │
         ├── Success → Use it, notify user
         │
         ▼ Failure (should never happen — this is compiled in)
Load hardcoded emergency QWERTY
         │
         └── Always succeeds (compiled into binary, zero file I/O)
```

### 12.2 Fallback Triggers

| Trigger | Action |
|---------|--------|
| Custom layout JSON is corrupt | Log error, load language default, show non-blocking toast |
| Custom layout fails validation post-update | Attempt migration → if migration fails, load language default |
| Language pack uninstalled | Switch to Standard QWERTY for that language |
| Layout file deleted externally | Detect on next load, fall back to language default |
| OOM during layout parsing | Catch, fall back to cached previous layout or language default |
| Unknown `schemaVersion` (too new) | Show "update Aeris" message, load language default |

### 12.3 Emergency QWERTY

A minimal hardcoded QWERTY layout is compiled into the binary (not loaded from JSON). It is the absolute last resort.

```kotlin
object EmergencyLayout {
    /**
     * Hardcoded QWERTY layout that NEVER depends on file I/O.
     * Used only when all other fallback paths fail.
     * Must not be modifiable, importable, or exportable.
     */
    val layout: AerisLayout = AerisLayout(
        layoutId = "__emergency_qwerty",
        layoutName = "Emergency Keyboard",
        language = "en_US",
        layoutCategory = LayoutCategory.STANDARD,
        presetSource = null,
        isCustom = false,
        version = 1,
        createdAt = Instant.EPOCH,
        modifiedAt = Instant.EPOCH,
        exportVersion = 1,
        geometry = LayoutGeometry(
            keyWidth = 1.0f,
            keyHeightDp = 48,
            horizontalSpacingDp = 3,
            verticalSpacingDp = 4,
            cornerRadiusDp = 8,
            borderThicknessDp = 0f,
            keyShadowDepthDp = 2,
            rowStaggerPercent = 5,
            bottomRowHeightDp = 48,
            touchTargetSizeDp = 52,
            visibleKeySizeDp = 44,
            adaptiveTouchExpansion = true
        ),
        keyMap = DefaultKeyMap.QWERTY,
        symbolConfig = SymbolConfig.DEFAULT,
        bottomRow = BottomRowConfig.STANDARD,
        gestures = GestureConfig.DEFAULT,
        feedback = FeedbackConfig.DEFAULT,
        appearance = AppearanceConfig.DEFAULT,
        smartTyping = SmartTypingConfig.DEFAULT
    )
}
```

### 12.4 Fallback UX

When a fallback occurs:
- A **non-blocking toast** notifies the user: *"Layout couldn't load. Using [fallback name]."*
- The keyboard is **immediately usable** — no blocking modal or dialog
- Settings shows a **warning badge** on the Layouts section
- The failed layout is marked with a warning icon in the layout manager
- User can fix, duplicate, or reimport the broken layout

---

## 13. Conflict Resolution for Language Bindings

### 13.1 Conflict Scenarios

| Scenario | Resolution |
|----------|------------|
| User deletes a layout that is bound to a language | Binding resets to the language's default preset. Toast: *"Hindi layout reset to InScript."* |
| User renames a layout that is bound | Binding updates automatically (bindings store `layoutId`, not `layoutName`) |
| User imports a layout with the same `layoutId` as an existing one | Prompt: *"Replace existing layout?"* with preview comparison before overwriting |
| Two languages bound to same layout, user deletes it | Both bindings reset to their respective language default presets |
| Language pack is uninstalled | Binding retained in DB; if language is selected, prompt to reinstall or use QWERTY |
| Layout created for language later removed | Layout preserved (can be re-bound if language is re-added); never auto-deleted |

### 13.2 Binding Integrity Rules

1. **No orphaned language binding may exist.** Deleting a bound custom layout MUST:
   - Resolve the affected language binding,
   - Assign its default preset,
   - Persist the new binding atomically,
   - Then delete the custom layout.
2. **Bindings reference `layoutId`, never `layoutName`** — renaming a layout cannot break bindings.
3. **Bindings are validated on startup** — any binding pointing to a non-existent layout is reset to default.
4. **Default presets cannot be deleted** — only custom layouts can be deleted.
5. **Binding changes are logged** — auto-resets are recorded in diagnostic logs.

```kotlin
class LanguageBindingResolver(
    private val bindingStore: BindingStore,
    private val layoutStore: LayoutStore
) {
    fun resolveLayout(locale: Locale): AerisLayout {
        val binding = bindingStore.getBinding(locale)
        
        if (binding != null) {
            val layout = layoutStore.getLayout(binding.layoutId)
            if (layout != null) return layout
            
            // Binding points to deleted/corrupt layout — reset
            val defaultPreset = layoutStore.getDefaultPresetForLocale(locale)
            bindingStore.setBinding(locale, defaultPreset.layoutId)
            notifyUser("${locale.displayName} layout reset to ${defaultPreset.layoutName}")
            return defaultPreset
        }
        
        // No binding exists — use default preset
        return layoutStore.getDefaultPresetForLocale(locale)
    }
}
```

---

## 14. Accessibility Constraints

### 14.1 Minimum Touch Target

Aeris strictly separates visible key geometry from the effective touch target. This allows compact Xperia-like visual density without giving up accessibility or typing accuracy.

```text
Visible key:
May be < 48dp

Effective touch target:
Target >= 48dp × 48dp

Dense/compact layouts:
May reduce below target only where keyboard geometry
makes 48dp mathematically impossible.

Absolute hard floor:
40dp × 40dp

Dead zones:
Not permitted
```

| Dimension | Specification | Rule |
|-----------|---------------|------|
| **Visible Key Size** | May be < 48dp (down to 20dp visual) | Configured by user / preset |
| **Target Touch Area** | Target ≥ 48dp × 48dp | Standard Android accessibility target |
| **Dense/Compact Scale** | Allowed < 48dp only if screen width forces it | Math boundary floor |
| **Absolute Hard Floor** | **40dp × 40dp** | Hard validation failure if below |
| **Continuous Coverage** | 100% active touch coverage | Zero dead zones between keys |

> [!IMPORTANT]
> Even if a user sets `visibleKeySizeDp: 28` and `touchTargetSizeDp: 44`, the **adaptive touch expansion** must ensure no dead zones exist. The actual touch detection area for each key extends to the midpoint between adjacent keys.

### 14.2 Accessibility Validation

```kotlin
fun validateAccessibility(layout: AerisLayout): List<AccessibilityWarning> {
    val warnings = mutableListOf<AccessibilityWarning>()
    
    // Absolute hard floor (hard constraint)
    if (layout.geometry.touchTargetSizeDp < 40) {
        warnings.add(AccessibilityWarning.TouchTargetBelowHardFloor(
            actual = layout.geometry.touchTargetSizeDp,
            hardFloor = 40
        ))
    }
    
    // Target 48dp touch area recommendation
    if (layout.geometry.touchTargetSizeDp < 48) {
        warnings.add(AccessibilityWarning.TouchTargetBelowTarget(
            actual = layout.geometry.touchTargetSizeDp,
            target = 48
        ))
    }
    
    // Visible key size warning (soft constraint)
    if (layout.geometry.visibleKeySizeDp < 32) {
        warnings.add(AccessibilityWarning.VisuallySmallKeys(
            actual = layout.geometry.visibleKeySizeDp,
            recommended = 32
        ))
    }
    
    // Contrast check
    if (layout.appearance.backgroundOpacityPercent < 70) {
        warnings.add(AccessibilityWarning.LowBackgroundOpacity(
            actual = layout.appearance.backgroundOpacityPercent
        ))
    }
    
    return warnings
}
```

### 14.3 Accessibility Constraints Table

| Setting | Minimum | Maximum | Accessibility Note |
|---------|---------|---------|-------------------|
| `touchTargetSizeDp` | **40dp** (absolute hard floor) | 72dp | Standard target is ≥ 48dp |
| `visibleKeySizeDp` | 20dp (warn below 32dp) | 64dp | Visual appearance only |
| `keyHeightDp` | 36dp (warn below 40dp) | 64dp | Warning shown in editor |
| `labelSizeSp` | 12sp | 24sp | Respects system font scaling on top |
| `backgroundOpacityPercent` | 50% (warn below 70%) | 100% | Warning for low contrast |
| `hapticStrengthPercent` | 0% | 100% | Accessibility notice if haptics disabled |

### 14.4 System Font Scaling

All label sizes (`labelSizeSp`, `symbolSizeSp`, `hintFontSizeSp`) use Android `sp` units and **must** scale with system font size settings. If system font scale is 200%, an 18sp label renders at 36sp equivalent without text clipping or overlapping adjacent key boundaries.

---

## 15. Performance Limits

### 15.1 Layout Size & Complexity Constraints

| Metric | Limit | Rationale |
|--------|-------|-----------|
| Layout JSON file size | ≤ 256 KB | Prevents memory spikes and parsing stalls |
| Keys per layer | ≤ 120 | Rendering budget per frame (≤ 4ms) |
| Layers per layout | ≤ 6 | default, shift, symbols_1, symbols_2, symbols_3, custom |
| Long-press entries per key | ≤ 12 | Popup rendering and touch budget |
| Alternate symbol layers | ≤ 3 | Cognitive and navigation complexity limit |
| Custom layouts per user | ≤ 50 | Storage and UI list performance |
| Bottom row keys | ≤ 10 | Row width constraint on standard phone screens |
| Total preset + custom layouts | ≤ 100 | Settings list and resolver cache performance |

### 15.2 Performance Budgets

| Operation | Budget | Execution Thread |
|-----------|--------|------------------|
| Layout JSON parse | ≤ 50ms | IO |
| Layout validation (all 4 stages) | ≤ 20ms | IO |
| Layout migration (per version step) | ≤ 30ms | IO |
| Layout switch (schema swap + re-render) | ≤ 150ms | UI (render) + IO (load) |
| Touch target recalculation | ≤ 5ms | Default (computation) |
| Layout file export (write to disk) | ≤ 100ms | IO |
| Layout file import (read + validate) | ≤ 200ms | IO |

### 15.3 Memory Limits

| Structure | Memory Budget |
|-----------|---------------|
| Parsed layout in memory | ≤ 200 KB |
| Touch target grid cache | ≤ 50 KB |
| Key render cache (bitmaps) | ≤ 2 MB |
| Layout metadata list (all layouts) | ≤ 500 KB (full schema loaded on demand) |

---

## 16. Import Security

### 16.1 Threat Model for Layout Import

Layout files (`.aeris-layout`) are **untrusted external data**. They may be crafted maliciously or corrupted in transit.

| Threat | Mitigation |
|--------|------------|
| Malicious JSON with executable code | Validation rule V-030: reject any executable/script patterns |
| Path traversal (`../../etc/passwd`) | Validation rule V-031: reject file path patterns (`/`, `\`, URI schemes) |
| Zip bomb / decompression bomb | Layout files are plain JSON, not compressed archives; 256 KB size limit |
| Denial of service (huge file) | 256 KB size limit enforced before parsing begins |
| Denial of service (deeply nested JSON) | JSON parser configured with max nesting depth = 10 |
| Unicode exploits (homoglyphs, RTL override) | Sanitize control characters (V-033); normalize Unicode (NFC) on import |
| Schema poisoning (unknown fields) | Strict parsing — unknown fields are ignored, not executed |
| ID collision (silent overwrite) | Duplicate `layoutId` detected → user prompted before overwrite |

### 16.2 Import Pipeline

```
User opens .aeris-layout file
         │
         ▼
Check file size (≤ 256 KB?)
         │ No → reject with "File too large"
         ▼ Yes
Parse JSON with strict parser (max depth 10)
         │ Fail → reject with "Invalid file format"
         ▼ Success
Run 4-stage validation (§11)
         │ Errors → show error list to user
         ▼ Valid
Check for layoutId collision
         │ Collision → "Replace existing layout?" prompt
         ▼ No collision or user approved
Sanitize all string fields
         │ Remove control characters
         │ Normalize Unicode (NFC)
         │ Truncate oversized strings
         ▼
Store as validated AerisLayout in scoped storage
         │
         ▼
Available for immediate selection
```

### 16.3 Security Rules

1. **Never deserialize layout JSON into executable code** — JSON is data, never commands
2. **Never use layout field values as file paths, URLs, or system identifiers** — labels are display-only
3. **Never trust `layoutId` from imported files** — validate format (`^[a-z0-9_]{1,64}$`)
4. **Always validate before rendering** — no layout reaches the KeyRenderer without passing all 4 stages
5. **Imported layouts run with the same capabilities as preset layouts** — no elevation of privilege

---

## 17. Acceptance Criteria for V1 Editor Controls

Every V1 layout editor control has a defined acceptance criterion.

### Section B — Key Geometry (V1)

| Control | Acceptance Criteria |
|---------|--------------------|
| Key height slider | Moving slider from 36dp → 64dp updates live preview in real-time. Active keyboard reflects new height on next frame. Setting persists across sessions. |
| Key spacing slider | Spacing adjusts 0dp → 8dp. Keys visually separate/compact. Touch targets recalculate. No dead zones at any spacing. |
| Corner radius slider | Radius adjusts 0dp → 24dp. Keys render square → rounded → pill. No rendering artifacts at extremes. |

### Section D — Bottom Row (V1)

| Control | Acceptance Criteria |
|---------|--------------------|
| Emoji key toggle | ON: emoji key visible in bottom row. Tap opens emoji picker. OFF: key removed, space redistributed. |
| Voice key toggle | ON: microphone icon in bottom row. Tap activates voice input. OFF: key removed. |
| Clipboard key toggle | ON: clipboard icon in bottom row. Tap opens clipboard manager. OFF: key removed. |

### Section E — Symbols (V1)

| Control | Acceptance Criteria |
|---------|--------------------|
| Number row toggle | ON: number row appears above Q row. Correct digits 0-9. OFF: no number row, long-press for numbers. |
| Long-press symbols toggle | ON: long-press on letter keys shows symbol popup. OFF: long-press shows only accented characters (or nothing). |
| Flick symbols toggle | ON: downward flick on Q types "1", W types "2", etc. OFF: flick gestures have no symbol effect. |

### Section G — Feedback (V1)

| Control | Acceptance Criteria |
|---------|--------------------|
| Haptic strength slider | 0%: no haptic on key press. 50%: perceptible haptic. 100%: strong haptic. Smooth gradient, no jumps. |
| Haptic style selector | Changing style immediately changes haptic character on next key press. Each of the 5 styles feels distinct. |
| Sound toggle | ON: audible click on key press. Volume matches slider. OFF: silent. |
| Key preview toggle | ON: popup preview above pressed key. OFF: no popup. Key still shows press animation. |

### Section J — Layout Actions (V1)

| Action | Acceptance Criteria |
|--------|--------------------|
| Save custom layout | Layout appears in layout list immediately. All settings persisted. Active keyboard reflects changes on next key event. |
| Duplicate layout | New layout created with name "[Original] Copy". All settings identical. Independent — changes to copy don't affect original. |
| Rename layout | Name updates in layout list. Language binding (if exists) unaffected (uses `layoutId`). |
| Delete layout | Layout removed from list. If bound to a language, binding resets to default with toast notification. Preset layouts cannot be deleted. |
| Export layout | Valid `.aeris-layout` JSON file created. File opens in share sheet. Exported file passes validation when re-imported. |
| Import layout | File validated through 4-stage pipeline. Valid layouts appear in layout list. Invalid files show clear error list. |

---

## 18. Migration Tests

### 18.1 Schema Migration Test Suite

| Test ID | Test Case | Expected Result |
|---------|-----------|-----------------|
| MIG-001 | Import layout with `schemaVersion: 1` into a V1.5 app | Layout migrated to schema 2; all original settings preserved; new V1.5 fields get defaults |
| MIG-002 | Import layout with `schemaVersion: 1` into a V2 app | Layout migrated 1→2→3; all original settings preserved |
| MIG-003 | Import layout with `schemaVersion: 3` into a V1 app | Rejected with "Please update Aeris to use this layout" |
| MIG-004 | Import layout with no `schemaVersion` | Rejected with `MISSING_SCHEMA_VERSION` error |
| MIG-005 | Import layout with `schemaVersion: 0` | Rejected as invalid |
| MIG-006 | Round-trip: export from V1 → import into V1.5 → export from V1.5 | Layout valid at each step; no data loss; schemaVersion updated |
| MIG-007 | Corrupt migration (field type changed between versions) | Migration gracefully handles type mismatch; uses default value; logs warning |

### 18.2 Backward Compatibility Tests

| Test ID | Test Case | Expected Result |
|---------|-----------|-----------------|
| BCK-001 | V1 app reads V1 layout | Normal operation |
| BCK-002 | V1.5 app reads V1 preset (bundled) | Preset migrated transparently; user sees no difference |
| BCK-003 | User backup from V1 restored in V1.5 | All custom layouts migrated; bindings preserved |
| BCK-004 | User backup from V1 restored in V2 | All layouts migrated through V1→V1.5→V2 chain |

---

## 19. Rendering Test Matrix

### 19.1 Device Configuration Matrix

Every layout preset must be tested across this matrix before release.

| Dimension | Values |
|-----------|--------|
| **Screen width** | 320dp (small phone), 360dp (standard), 411dp (large), 600dp (small tablet), 840dp (large tablet) |
| **Screen height** | 568dp (compact), 640dp (standard), 800dp (tall), 1024dp (tablet) |
| **Density** | mdpi (160), hdpi (240), xhdpi (320), xxhdpi (480), xxxhdpi (640) |
| **Orientation** | Portrait, Landscape |
| **Display type** | Standard phone, Foldable (inner), Foldable (outer/cover) |
| **Font scale** | 1.0 (default), 1.3 (large), 1.5 (extra large), 2.0 (maximum) |
| **Layout direction** | LTR (English, Hindi), RTL (Arabic, Hebrew — future) |
| **System mode** | Light, Dark |
| **Navigation** | Gesture navigation, 3-button navigation |

### 19.2 Critical Test Configurations

| Test ID | Configuration | Focus |
|---------|---------------|-------|
| RND-001 | 320dp × 568dp, xxhdpi, portrait, font 1.0 | Small phone — keys fit without overlap |
| RND-002 | 411dp × 800dp, xxxhdpi, portrait, font 1.0 | Standard large phone — typical user |
| RND-003 | 600dp × 1024dp, xhdpi, landscape, font 1.0 | Tablet landscape — split layout works |
| RND-004 | 360dp × 640dp, xxhdpi, portrait, font 2.0 | Max font scale — labels fit, no overflow |
| RND-005 | 280dp × 600dp, hdpi, portrait, font 1.0 | Foldable cover screen — ultra-compact |
| RND-006 | 840dp × 1024dp, xhdpi, landscape, font 1.0 | Large tablet — split layout proper spacing |
| RND-007 | 360dp × 640dp, xxhdpi, portrait, RTL | RTL language — layout mirroring correct |
| RND-008 | 360dp × 640dp, xxhdpi, landscape, font 1.0 | Phone landscape — keyboard height appropriate |
| RND-009 | 411dp × 800dp, xxxhdpi, portrait, gesture nav | Gesture navigation — no bottom bar overlap |
| RND-010 | 320dp × 568dp, xxhdpi, portrait, font 1.5 | Small phone + large font — stress test |

### 19.3 Foldable-Specific Tests

| Test ID | Scenario | Expected Behavior |
|---------|----------|-------------------|
| FOLD-001 | Fold transition (inner → outer screen) | Keyboard re-renders for new width within 200ms |
| FOLD-002 | Unfold transition (outer → inner screen) | Keyboard expands to fill new width; layout adapts |
| FOLD-003 | App continuity across fold | Typing session preserved; no text loss; cursor stable |
| FOLD-004 | Split layout on inner screen, standard on outer | Correct layout selected per screen width |

---

## Document Status

> **Status: FROZEN FOR V1 IMPLEMENTATION**
> **Architecture: LOCKED**
> **Schema Version: 1**
>
> Breaking changes require ADR + schema migration review. All architectural boundaries, validation stages, fallback behaviors, accessibility floors, performance constraints, and security models are formally specified.

---

## Document References

| Document | Relationship |
|----------|--------------|
| [RDA (02)](./02-reference-design-architecture.md) | Principle 8 governs layout schema uniformity; Principle 11 governs layout boundaries |
| [Architecture Spec (03)](./03-architecture-specification.md) | Layout Engine component details and pipeline |
| [Security & Privacy (04)](./04-security-privacy-specification.md) | Import security aligns with data security policy |
| [UI/UX Spec (05)](./05-ui-ux-specification.md) | Visual design of layouts and editor |
| [Feature Spec (06)](./06-feature-specification.md) | F-LAY-* features |
| [Data & Storage (07)](./07-data-storage-specification.md) | Layout file storage |
| [API & Interface (08)](./08-api-interface-specification.md) | LayoutSchema interface |
| [Test & QA (09)](./09-test-qa-specification.md) | Rendering test matrix, migration tests |

---

*The custom layout system is a core pillar of Aeris Keyboard. It must deliver Pixel-like smoothness, Xperia-like compact precision, and deep customization for every language and typing style — while rejecting malformed data, failing safely, and meeting accessibility standards unconditionally.*

