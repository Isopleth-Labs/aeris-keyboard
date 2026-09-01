# 06 — Feature Specification

> **Aeris Keyboard — Feature Specification**
> Version 0.1 · 2026-08-31

---

## 1. Purpose

This document catalogs every feature of Aeris Keyboard with its behavior, states, edge cases, and acceptance criteria. Features are grouped by the component they belong to (as defined in the [Architecture Specification](./03-architecture-specification.md)).

---

## 2. Feature Numbering Convention

```
F-[Category]-[Number]

Categories:
  KBD  = Keyboard / IME core
  TYP  = Typing intelligence
  INP  = Input methods
  LAY  = Layout engine
  TL   = Tools
  PRV  = Privacy
  STG  = Storage
  SET  = Settings
  APP  = Appearance
  ACC  = Accessibility
```

---

## 3. Keyboard / IME Core Features

### F-KBD-001: Key Input

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Description**   | User taps a key and the corresponding character is committed to the target app |
| **Trigger**       | Touch event on a key area                                  |
| **Behavior**      | Touch → hit test → key identified → visual feedback → character committed via InputConnection |
| **Latency**       | ≤ 20ms from touch to character visible in target app       |
| **Edge Cases**    | Multi-touch (both keys register); edge key (expanded hit area); rapid tapping (all keys register in order) |
| **Secure Mode**   | Identical behavior (key input always works)                |
| **Acceptance**    | Character appears in target app within 20ms; correct character for key pressed; visual press feedback visible |

### F-KBD-002: Backspace

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Description**   | Delete character(s) before cursor                          |
| **Tap**           | Delete one character                                        |
| **Hold**          | Start deleting characters, accelerate over time             |
| **Swipe left**    | Delete entire word                                          |
| **Hold timing**   | Initial delay: 400ms; then 1 char/100ms; after 1s: 1 char/50ms; after 2s: 1 word/100ms |
| **Acceptance**    | Correct deletion behavior at each stage; no missed deletions; haptic on each delete |

### F-KBD-003: Shift / Caps Lock

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **States**        | Lowercase → Shift (one letter) → Caps Lock → Lowercase    |
| **Single tap**    | Toggle shift for next letter only                           |
| **Double tap**    | Enable caps lock                                            |
| **Auto-shift**    | After period + space; start of new input field; start of sentence |
| **Visual**        | Shift icon changes appearance for each state                |
| **Acceptance**    | Correct case for each state; auto-shift triggers correctly; visual indicator matches state |

### F-KBD-004: Space Bar

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Tap**           | Insert space character                                      |
| **Double tap**    | Insert period + space (configurable)                        |
| **Swipe left/right** | Move cursor left/right by character                      |
| **Long press**    | Show language picker (if 2+ languages)                     |
| **Label**         | Displays current language name                              |
| **Acceptance**    | Space inserts correctly; double-tap period works; cursor movement smooth |

### F-KBD-005: Enter Key

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Behavior**      | Adapts based on Android ImeOptions                          |
| **IME_ACTION_GO** | Label: "Go", color: accent                                 |
| **IME_ACTION_SEARCH** | Label: "Search", icon: magnifier                       |
| **IME_ACTION_SEND** | Label: "Send", color: accent                              |
| **IME_ACTION_NEXT** | Label: "Next", moves to next field                        |
| **IME_ACTION_DONE** | Label: "Done", dismisses keyboard                         |
| **Default**       | Label: return arrow, inserts newline                        |
| **Acceptance**    | Correct label/icon for each IME action; correct behavior on press |

### F-KBD-006: Long Press Character Popup

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | Long press (300ms) on any key with secondary characters    |
| **Display**       | Popup row above key showing all secondary characters        |
| **Selection**     | Slide finger to desired character and release               |
| **Cancel**        | Slide back to original key or lift finger on original key   |
| **Content**       | Defined in layout schema per key (accented chars, numbers)  |
| **Acceptance**    | Popup appears at 300ms; all characters selectable; correct character committed |

### F-KBD-007: Number Row

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Toggle**        | Configurable: always visible, long-press only, or hidden   |
| **Position**      | Top of keyboard, above Q row                                |
| **Content**       | 0-9 with configurable secondary symbols                     |
| **Acceptance**    | Number row visibility matches setting; correct numbers committed |

### F-KBD-008: Symbol Layers

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Layer 1**       | Common symbols: ! @ # $ % ^ & * ( ) - _ + = etc.          |
| **Layer 2**       | Extended: ~ ` | \ { } [ ] < > « » ¿ ¡ § etc.              |
| **Switch**        | "?123" key toggles to symbols; "ABC" returns to letters     |
| **Acceptance**    | All symbols accessible; correct characters committed; smooth transition |

### F-KBD-009: Suggestion Bar

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Display**       | 3-4 prediction candidates above keyboard                    |
| **Tap**           | Commits selected prediction; clears composing text          |
| **Scroll**        | Horizontally scrollable for more predictions                |
| **Autocorrect**   | Primary (bold) suggestion is autocorrect candidate          |
| **Dismiss**       | Swipe up on bar to dismiss current suggestions              |
| **Secure Mode**   | Hidden entirely                                             |
| **Acceptance**    | Predictions appear within 50ms; correct word committed on tap; bar hidden in secure mode |

### F-KBD-010: Keyboard Resize

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Gesture**       | Two-finger pinch on keyboard area                           |
| **Range**         | 70% — 130% of default height                                |
| **Persistence**   | Size remembered across sessions                             |
| **Acceptance**    | Smooth resize animation; keys remain proportional; setting persisted |

---

## 4. Typing Intelligence Features

### F-TYP-001: Autocorrect

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | Space or punctuation after a word                           |
| **Behavior**      | If high confidence: replace word automatically              |
| **Undo**          | Backspace immediately after autocorrect reverts to original |
| **Visual**        | Corrected word briefly highlighted in suggestion bar        |
| **Learning**      | Undo teaches the engine to reduce confidence for that correction |
| **Settings**      | Off / Conservative / Moderate / Aggressive                  |
| **Secure Mode**   | Disabled                                                    |
| **Acceptance**    | Correct words not changed; obvious typos corrected; undo works within 3 seconds |

### F-TYP-002: Next-Word Prediction

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Candidates**    | 3 predictions shown in suggestion bar                       |
| **Source**        | Language model (primary) + user frequency (boost)           |
| **Latency**       | Predictions available within 50ms of keystroke              |
| **Personalization** | Frequently used words and phrases ranked higher           |
| **Secure Mode**   | Disabled                                                    |
| **Acceptance**    | Relevant predictions appear; personal vocabulary reflected; latency met |

### F-TYP-003: Word Completion

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | After 2+ characters typed                                   |
| **Display**       | Completion shown in suggestion bar                          |
| **Commit**        | Tap suggestion or configurable gesture                      |
| **Inline ghost**  | Optional: show completion as grayed text (configurable)     |
| **Acceptance**    | Completions match partially typed word; correct word committed |

### F-TYP-004: Spell Check

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Visual**        | Red underline beneath misspelled words                      |
| **Tap underline** | Show spelling suggestions in suggestion bar                 |
| **Dictionary**    | System + user dictionary combined                           |
| **Learning**      | User-accepted words added to personal dictionary            |
| **Secure Mode**   | Disabled                                                    |
| **Acceptance**    | Misspelled words underlined; correct words not underlined; suggestions relevant |

### F-TYP-005: Grammar Check

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Visual**        | Blue underline beneath grammar issues                       |
| **Tap underline** | Show grammar suggestion with explanation                    |
| **Types**         | Subject-verb agreement, article usage, double words, capitalization |
| **Invasiveness**  | Non-intrusive; suggestions only, never auto-corrects grammar |
| **Secure Mode**   | Disabled                                                    |
| **Acceptance**    | Common grammar errors detected; no false positives on casual text |

### F-TYP-006: Auto-Capitalization

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Triggers**      | Start of text field; after period + space; after newline    |
| **Behavior**      | Automatically shifts keyboard to uppercase for first character |
| **Settings**      | On / Off                                                    |
| **Acceptance**    | First letter capitalized at sentence starts; no unwanted capitalization |

### F-TYP-007: Double-Space Period

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | Two rapid space key taps (within 300ms)                     |
| **Behavior**      | Replace second space with period + space; auto-capitalize next |
| **Settings**      | On / Off                                                    |
| **Acceptance**    | Period inserted correctly; capitalization follows; timing threshold correct |

### F-TYP-008: Language Detection

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | Every 5 keystrokes (configurable)                           |
| **Behavior**      | Detect language from recent text; switch active language pack |
| **Threshold**     | Only switch when confidence > 80%                           |
| **Transition**    | Switch layout smoothly (no mid-word switch)                 |
| **Settings**      | On / Off; list of languages to detect                       |
| **Acceptance**    | Correct language detected; smooth transition; no jarring switches |

### F-TYP-009: Transliteration

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Languages**     | Hindi, Gujarati, Punjabi, Marathi (initial set)             |
| **Modes**         | Phonetic (type Latin → see Devanagari/Gurmukhi)             |
| **Display**       | Composing text shows Latin; committed text shows target script |
| **Candidate bar** | Shows top 3 transliteration options                         |
| **Acceptance**    | "namaste" → "नमस्ते"; correct script output; candidates accurate |

### F-TYP-010: Personal Dictionary

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Add word**      | Long-press suggestion → "Add to dictionary"; Settings       |
| **Remove word**   | Settings → Smart Typing → Personal Dictionary → swipe to delete |
| **Import/Export** | CSV import/export in Settings                               |
| **Sync**          | Never synced to cloud                                       |
| **Acceptance**    | Added words appear in suggestions; removed words don't; import/export works |

---

## 5. Input Method Features

### F-INP-001: Glide / Swipe Typing

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | Continuous finger drag across keys without lifting          |
| **Visual**        | Trace line shown on keyboard surface                        |
| **Candidates**    | Top 3 word candidates in suggestion bar                     |
| **Selection**     | First candidate auto-committed on lift; alternatives in bar |
| **Speed**         | Recognition within 100ms of finger lift                     |
| **Acceptance**    | Common words recognized correctly; trace visible; candidates relevant |

### F-INP-002: Voice Input

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | Voice key on toolbar; long-press microphone icon            |
| **Processing**    | Local (default) or cloud (optional, network module)         |
| **Visual**        | Waveform animation during recording                         |
| **Languages**     | Matches active keyboard language                            |
| **Privacy**       | Local processing by default; cloud requires explicit opt-in |
| **Acceptance**    | Accurate transcription; low latency; clear recording UI     |

### F-INP-003: Handwriting Input

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | Select handwriting mode from input method picker            |
| **Canvas**        | Full keyboard area becomes writing surface                  |
| **Recognition**   | Local ML model; stroke → character recognition              |
| **Languages**     | Latin script (initial); expandable via language packs       |
| **Acceptance**    | Legible handwriting recognized; low latency; undo available |

---

## 6. Layout Engine Features

### F-LAY-001: Layout Switching

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | Language switch key (🌐); spacebar long-press               |
| **Animation**     | Horizontal slide transition (150ms)                         |
| **Persistence**   | Last used layout per language remembered                    |
| **Acceptance**    | Smooth animation; correct layout for language; setting persisted |

### F-LAY-002: Custom Layout Creator

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Location**      | Settings → Layout Editor                                    |
| **Capabilities**  | Add/remove/rearrange keys; define long-press chars; set key sizes |
| **Preview**       | Live keyboard preview as user edits                         |
| **Save**          | Save as JSON to local storage                               |
| **Acceptance**    | Custom layout usable immediately; renders correctly; exports as valid JSON |

### F-LAY-003: Layout Import/Export

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Export**         | Share layout as JSON file via Android share sheet            |
| **Import**        | Open JSON file → validate → add to available layouts        |
| **Validation**    | Schema validation; reject invalid or malicious JSON         |
| **Acceptance**    | Exported layout importable on another device; invalid JSON rejected with error |

### F-LAY-004: One-Handed Mode

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | Quick Tools → One-handed; or gesture (configurable)         |
| **Sides**         | Left-aligned or right-aligned (switchable)                  |
| **Size**          | ~75% of screen width                                        |
| **Switch arrow**  | Arrow button to flip sides                                  |
| **Acceptance**    | All keys reachable with one thumb; easy side switching       |

### F-LAY-005: Floating Keyboard

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | Quick Tools → Floating                                      |
| **Behavior**      | Keyboard becomes draggable overlay                          |
| **Resize**        | Drag handle to resize (50% — 90% width)                    |
| **Opacity**       | Adjustable (50% — 100%)                                    |
| **Dock**          | Tap dock button to return to normal mode                    |
| **Acceptance**    | Draggable to any position; resizable; all keys functional   |

---

## 7. Tool Features

### F-TL-001: Clipboard Manager

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Storage**       | Local only, encrypted                                       |
| **History**       | Last 50 clips (configurable)                                |
| **Pin**           | Pin clips to persist beyond history limit                   |
| **Paste**         | Tap clip to paste into current field                        |
| **Delete**        | Swipe to delete individual clips; clear all option          |
| **Retention**     | Auto-delete after configurable period (1-30 days)           |
| **Secure Mode**   | No new clips captured; existing clips still accessible      |
| **Acceptance**    | Clips captured on copy; paste works; encryption verified    |

### F-TL-002: Emoji Picker

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Categories**    | Smileys, People, Animals, Food, Travel, Activities, Objects, Symbols, Flags |
| **Search**        | Text search for emoji by name/keyword                       |
| **Recents**       | Recently used emoji (local only)                            |
| **Skin tones**    | Long-press people emoji for skin tone selection             |
| **Acceptance**    | All standard emoji available; search works; recents accurate |

### F-TL-003: Text Editing Tools

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Select All**    | Select all text in current field                            |
| **Cut/Copy/Paste**| Standard text operations                                    |
| **Undo/Redo**     | Undo last text operation; redo undone operation             |
| **Cursor control** | Arrow keys for precise cursor movement                     |
| **Acceptance**    | All operations work correctly across apps; undo reliable    |

### F-TL-004: GIF Search (Network Module)

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Requires**      | Network module enabled                                      |
| **Search**        | Text search for GIFs via API                                |
| **Preview**       | Grid of GIF thumbnails                                      |
| **Insert**        | Tap GIF to insert into target app                           |
| **Privacy**       | Search query sent to GIF API; no typed content sent         |
| **Acceptance**    | Search returns relevant GIFs; GIF inserts correctly; works only with network module |

### F-TL-005: Translation (Network Module)

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Requires**      | Network module enabled                                      |
| **Trigger**       | Select text → Translation tool                              |
| **Direction**     | From current language to selected target language            |
| **Display**       | Translation shown in suggestion area; tap to replace        |
| **Privacy**       | Source text sent to translation API only when user initiates |
| **Acceptance**    | Accurate translations; only sends text when user triggers; graceful offline handling |

---

## 8. Privacy Features

### F-PRV-001: Secure Typing Mode (Auto)

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | Automatic when SensitiveFieldDetector identifies sensitive input |
| **Indicator**     | Lock icon visible in suggestion bar area                    |
| **Effect**        | All intelligence disabled; no learning; no clipboard capture |
| **Exit**          | Automatic when moving to non-sensitive field                |
| **Acceptance**    | Activates on password/PIN/credit card fields; indicator visible; no data stored |

### F-PRV-002: Secure Typing Mode (Manual)

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | User toggle in toolbar or quick settings                    |
| **Behavior**      | Same as auto, but stays active until user toggles off       |
| **Acceptance**    | Toggle works; stays active across field changes; indicator visible |

### F-PRV-003: Incognito Mode

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Description**   | Session-wide mode that disables ALL learning and storage    |
| **Trigger**       | Toggle in Privacy settings or Quick Tools                   |
| **Effect**        | No learning, no clipboard capture, no history, no diagnostics |
| **Visual**        | Incognito indicator visible on keyboard                     |
| **Acceptance**    | Zero data persisted during incognito session; indicator clear |

### F-PRV-004: Clear All Data

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Location**      | Settings → Privacy → Clear All Data                         |
| **Confirmation**  | Two-step confirmation ("Are you sure?" + "This is permanent") |
| **Scope**         | Learned words, personal dictionary, typing model, clipboard, session logs |
| **Exclusions**    | Settings, installed layouts, installed language packs        |
| **Acceptance**    | All specified data deleted; keyboard still functional; settings preserved |

### F-PRV-005: Diagnostic Report Preview

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Trigger**       | After crash or diagnostic event (if diagnostics enabled)    |
| **Display**       | Full sanitized report shown to user                         |
| **Actions**       | Deny (delete report) / Allow (send report)                  |
| **Content**       | User can inspect every field that will be sent              |
| **Acceptance**    | Report contains no PII; user can deny; denied reports deleted |

---

## 9. Appearance Features

### F-APP-001: Dynamic Color

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Behavior**      | Keyboard colors adapt to wallpaper (Material You)           |
| **Desaturation**  | Dynamic colors desaturated by 30% for calm aesthetic        |
| **Fallback**      | Static Aeris palette on non-Dynamic Color devices           |
| **Acceptance**    | Colors change with wallpaper; calm, not loud; fallback works |

### F-APP-002: Theme Selection

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Options**       | Light / Dark / System (follow system setting)               |
| **Switch**        | Immediate, no restart required                              |
| **Acceptance**    | Theme changes instantly; respects system dark mode          |

### F-APP-003: Key Shape Selection

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Options**       | Square (4dp) / Rounded (8dp) / Squircle (12dp) / Pill (50%) |
| **Preview**       | Live preview in settings                                    |
| **Acceptance**    | Shape applies to all keys; consistent appearance            |

### F-APP-004: Key Geometry Sliders

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Controls**      | Key height, key spacing, keyboard height, bottom padding    |
| **Feedback**      | Live preview + haptic detents                               |
| **Persistence**   | Settings saved immediately                                  |
| **Acceptance**    | Slider changes reflected in real-time; settings persist     |

---

## 10. Settings Features

### F-SET-001: Language Management

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Add language**  | Search and download language packs                          |
| **Remove**        | Swipe to remove installed languages                         |
| **Reorder**       | Drag to set language priority order                         |
| **Per-language**  | Input method and layout selection per language              |
| **Acceptance**    | Languages add/remove correctly; priority order respected    |

### F-SET-002: Typing Statistics (Local)

| Property          | Value                                                      |
|-------------------|------------------------------------------------------------|
| **Metrics**       | Words per minute, total words typed, accuracy rate, most used words |
| **Storage**       | Local only, never transmitted                               |
| **Reset**         | User can reset statistics                                   |
| **Acceptance**    | Accurate statistics; local-only storage; resettable         |

---

## 11. Feature Count Summary

| Category                  | Count | Status        |
|---------------------------|-------|---------------|
| Keyboard / IME Core       | 10    | Specified     |
| Typing Intelligence       | 10    | Specified     |
| Input Methods             | 3     | Specified     |
| Layout Engine             | 5     | Specified     |
| Tools                     | 5     | Specified     |
| Privacy                   | 5     | Specified     |
| Appearance                | 4     | Specified     |
| Settings                  | 2     | Specified     |
| **Total Specified**       | **44**| —             |
| Remaining (full 127+)     | 83+   | To be detailed|

> [!NOTE]
> This initial specification covers the 44 most critical features. The remaining features (accessibility features, advanced gestures, developer tools, edge case behaviors, etc.) will be added in subsequent versions.

---

## Document References

| Document                    | Relationship                                              |
|-----------------------------|------------------------------------------------------------|
| PRD                         | Features derived from PRD capabilities                      |
| Architecture Specification  | Each feature maps to a component                            |
| UI/UX Specification         | Visual behavior of each feature                             |
| Test & QA Specification     | Test cases derived from acceptance criteria                  |

---

*This specification defines the behavior of every Aeris Keyboard feature. Each feature's acceptance criteria serve as the basis for test case development.*
