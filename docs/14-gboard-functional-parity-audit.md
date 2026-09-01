# Gboard Functional Parity & Device Inspection Baseline

## 1. Device & Inspection Metadata

- **Inspection Target**: Official Google Gboard Prebuilt
- **Package Name**: `com.google.android.inputmethod.latin`
- **Application Version**: `17.5.6.917159154-preload-x86_64` (Target SDK: Android 17 / API 37)
- **Inspection Method**: Live Physical Device Interaction via ADB UI Automation, Node XML Tree Traversal, Activity & Window Dumps, and Touch Screen Captures.
- **Architectural Boundary**: Aeris maintains its own **Pixel-calm + Xperia-precision** aesthetic, single Canvas renderer, and strict zero-network privacy architecture. Gboard is used solely as a functional completeness baseline.

---

## 2. Complete Gboard Settings Information Architecture

The live inspection revealed **16 top-level settings sections** and deep nested hierarchies:

```text
Gboard Settings (com.google.android.apps.inputmethod.latin.preference.SettingsActivity)
├── 1. Languages
│   ├── Active Keyboards list (e.g. English (US) - QWERTY)
│   │   ├── Layout Selection (QWERTY, QWERTZ, AZERTY, Dvorak, Colemak, PC, Morse code)
│   │   ├── Multilingual typing toggle
│   │   └── Language-specific dictionaries
│   └── Add keyboard (Global search + 500+ language repository)
│
├── 2. Preferences
│   ├── [Keys]
│   │   ├── Number row (Toggle, default: OFF)
│   │   ├── Number row for passwords (Toggle, default: ON)
│   │   ├── Emoji key (Toggle, default: ON — switches between dedicated emoji key and language globe key)
│   │   ├── Comma key (Toggle, default: ON)
│   │   └── Period key (Toggle, default: ON)
│   ├── [Appearance]
│   │   ├── Font (Selector: "Gboard default", "Product Sans", "System")
│   │   └── Font size (Selector: "Same as device", "Small", "Default", "Large")
│   ├── [Layout]
│   │   ├── Suggestion strip (Toggle, default: ON)
│   │   └── One-handed keyboard (Selector: Off, Left-handed, Right-handed)
│   ├── [Shortcuts]
│   │   ├── Double-space period (Toggle, default: ON)
│   │   ├── Auto-space after punctuation (Toggle, default: OFF)
│   │   ├── Auto-switch after apostrophes (Toggle, default: ON)
│   │   ├── Touch & hold keys for symbols (Toggle, default: OFF)
│   │   ├── Flick keys to enter symbols (Toggle, default: OFF)
│   │   └── Flick input sensitivity (Selector: Low, Normal, High)
│   └── [Key tap]
│       ├── Sound (Toggle, default: OFF)
│       ├── Volume (Selector / Slider: System default / 0..100)
│       ├── Haptic feedback on keypress (Toggle, default: ON)
│       ├── Vibration strength on keypress (Selector: System default / Milliseconds)
│       ├── Key popup on press (Toggle, default: ON)
│       └── Key long press delay (Slider: 100ms..700ms, default: 300ms)
│
├── 3. Theme
│   ├── System (Auto light/dark)
│   ├── Dynamic Color (Material You wallpaper-extracted)
│   ├── Default Light / Default Dark
│   ├── Solid Colors (16 preset hues)
│   ├── Landscapes / Gradients
│   └── Key borders toggle (ON/OFF per theme)
│
├── 4. Corrections & suggestions
│   ├── [Automatic corrections]
│   │   ├── Auto-correction (Toggle, default: ON)
│   │   └── Auto-capitalization (Toggle, default: ON)
│   ├── [Spelling & grammar]
│   │   ├── Spell check (Toggle, default: ON — underline red)
│   │   └── Grammar check (Toggle, default: ON — underline blue)
│   └── [Suggestions]
│       ├── Don't suggest offensive words (Toggle, default: ON)
│       ├── Suggestion strip (Toggle, default: ON)
│       ├── Word suggestions (Toggle, default: ON)
│       ├── Next-word suggestions (Toggle, default: ON)
│       └── Suggest contacts (Toggle, default: OFF — requires READ_CONTACTS)
│
├── 5. Glide typing
│   ├── Enable glide typing (Toggle, default: ON)
│   ├── Show gesture trail (Toggle, default: ON)
│   ├── Enable gesture delete (Toggle, default: ON — swipe left from backspace)
│   └── Enable gesture cursor control (Toggle, default: ON — slide across spacebar)
│
├── 6. Voice typing
│   ├── Use voice typing (Toggle, default: ON)
│   ├── Faster voice typing (On-device speech recognition model download)
│   └── Offline speech recognition packs
│
├── 7. Physical keyboard
│   ├── Languages & Layouts mapping
│   ├── System physical keyboard settings
│   ├── Show on-screen keyboard when physical keyboard active (Toggle, default: OFF)
│   ├── Show toolbar (Toggle, default: ON)
│   ├── Word suggestions near cursor (Toggle, default: ON)
│   ├── Auto-correction (Toggle, default: ON)
│   ├── Auto-capitalization (Toggle, default: ON)
│   └── Touch & hold for diacritical marks (Toggle, default: ON)
│
├── 8. Write in text fields (Stylus / Direct Handwriting)
│   ├── Handwriting speed (Selector: Very slow .. Very fast, default: Mid-fast)
│   ├── Handwriting stroke width (Selector: Thin .. Thick, default: Normal)
│   ├── Show on-screen keyboard with stylus (Toggle, default: OFF)
│   ├── Emojis on toolbar (Toggle, default: ON)
│   └── Commit handwritten text immediately (Toggle, default: ON)
│
├── 9. Emojis, stickers & GIFs
│   ├── [Layout]
│   │   ├── Emoji fast-access row (Toggle, default: OFF)
│   │   └── Emoji in symbols keyboard (Toggle, default: OFF)
│   ├── [Suggestions]
│   │   ├── Text-to-emoji options (Toggle, default: ON)
│   │   ├── GIF category suggestions (Toggle, default: ON)
│   │   └── Show emoji in suggestion strip (Toggle, default: ON)
│   └── [Emoji Kitchen]
│       └── Show stickers and explore options on emoji key tap (Toggle, default: ON)
│
├── 10. Clipboard
│   ├── Show recently copied text and images in suggestions bar (Toggle, default: ON)
│   ├── Show addresses, phone numbers, and other items pulled from text (Toggle, default: ON)
│   ├── Save recent screenshots in clipboard (Toggle, default: OFF)
│   └── Clipboard drawer (Pinning, unpinning, 1-hour auto-clear)
│
├── 11. Dictionary
│   ├── Personal dictionary (Per-language custom words & shortcuts)
│   └── Learned words (Locally stored statistical frequencies)
│
├── 12. Privacy
│   ├── Share usage statistics (Toggle, default: ON)
│   ├── Personalize for you (Toggle, default: ON — local transcript logging)
│   ├── Improve for everyone (Federated Learning without uploading raw keystrokes)
│   ├── Delete learned words and data (Action dialog)
│   └── Audio donations (Toggle, default: OFF)
│
├── 13. Share Gboard (System Share Sheet)
├── 14. Rate Gboard (Google Play Intent)
├── 15. About
│   ├── Terms of Service
│   ├── Privacy Policy
│   ├── Open source licenses
│   └── Current version string
└── 16. Help & feedback
```

---

## 3. Live Keyboard Features & Tool Drawer Inspection

When active on-screen, Gboard exposes a 3-tier functional stack:

1. **Tier 1: Collapsible Suggestion & Tool Strip (Header)**:
   - **Left**: 4-square / chevron drawer trigger button.
   - **Center**: 3 candidate suggestion chips (or smart paste pill when clipboard has active item).
   - **Right**: Voice dictation microphone icon.
2. **Tier 2: Expanded Tool Drawer (Feature Matrix)**:
   - `Settings` (Direct launcher to settings activity)
   - `Theme` (Direct theme picker modal)
   - `Clipboard` (History list with pin/unpin/delete)
   - `Translate` (Live Google Translate text replacement)
   - `One-Handed` (Dock left/dock right/scale floating)
   - `Floating` (Detach keyboard with freeform drag handle)
   - `Text Editing` (Dedicated D-pad cursor controller: Left, Right, Up, Down, Select, Select All, Cut, Copy, Paste)
   - `Resize` (Vertical height adjustment handles)
   - `Share Gboard`
3. **Tier 3: Keyboard Matrix & Layers**:
   - `ALPHA_LOWER` (Standard QWERTY letters)
   - `ALPHA_UPPER` (Shifted capital letters)
   - `CAPS_LOCKED` (Double-tapped persistent shift with underline bar)
   - `SYMBOLS_1` (`1234567890`, `@ # $ _ & - + ( ) / * " ' : ; ! ?`)
   - `SYMBOLS_2` (`~ \` | • √ π ÷ × ¶ ∆ £ ¢ € ¥ ^ ° = { } \ % © ® ™ [ ] < >`)
   - `EMOJI_DRAWER` (Horizontal tabbed categories: Recent, Smileys, People, Animals, Food, Travel, Activities, Objects, Symbols, Flags, Search bar, Emoji Kitchen mashup generator).

---

## 4. Physical Gesture Behaviors

| Gesture | Observed Live Behavior in Gboard | Aeris Invariant / Target Implementation |
|---|---|---|
| **Glide Typing** | Smooth spline line trail following touch path; suggests words in strip on finger lift | Core gesture recognition engine in Milestone 2 |
| **Spacebar Cursor Glide** | Dragging left/right along spacebar moves insertion cursor character-by-character with continuous haptic tick | Pure gesture stream calculation, 0 latency cursor step |
| **Swipe Delete** | Swiping left from Backspace highlights words in editor and deletes them on release | Gestural word boundary detection via InputConnection |
| **Long Press Diacritics** | Holding letter key (e.g. `a` -> `á, à, â, ä, æ, ã, å, ā`) opens elevated popup pill with swipe-selection | Touch target sub-hit testing with elevated Canvas popup |
| **Key Flick Symbols** | Quick downward flick on letter inputs the hinted top-corner symbol without waiting for long-press timer | Velocity vector angle detection on pointer release |
| **Shift Double Tap** | Transitions from `SHIFTED` to `CAPS_LOCKED` with underline indicator on shift arrow | Managed cleanly in `InputSessionController` state machine |
| **Floating Detach** | Keyboard floats over app with bottom drag bar and resize handles | WindowManager layout type adjustment |

---

## 5. Input Field Type Adaptation Matrix

| Input Field Type (`EditorInfo`) | Gboard Physical Response | Aeris Behavioral Spec |
|---|---|---|
| `TYPE_CLASS_TEXT` (Normal) | QWERTY matrix, full suggestion strip, Return/Enter key | Normal layout with suggestion rail |
| `TYPE_TEXT_VARIATION_PASSWORD` | Number row automatically enabled, suggestion strip disabled, learning disabled, key popup suppressed for security | Safe zero-learning mode, forced number row, key popup disabled |
| `TYPE_TEXT_VARIATION_EMAIL_ADDRESS` | Dedicated `@` and `.com` / `.` keys adjacent to spacebar, suggestion strip active | Dedicated `@` key, spacebar adjusted |
| `TYPE_TEXT_VARIATION_URI` | Dedicated `/` and `.com` keys, Enter replaced with "Go" (`IME_ACTION_GO`) | Dedicated `/` key, "Go" accent enter |
| `TYPE_CLASS_PHONE` | 3x4 telephone keypad matrix (`1 2 3`, `4 5 6`, `7 8 9`, `* 0 #`, `+ , ; P W`) | Dedicated Phone layer with oversized touch targets |
| `TYPE_CLASS_NUMBER` | 10-key numeric pin pad with `.` `,` `-` | Dedicated Number keypad layer |
| `IME_ACTION_SEARCH` | Magnifying glass icon on Action key; commits search on tap | Magnifying glass icon on sage Action key |
| `IME_ACTION_SEND` | Paper airplane icon on Action key; dispatches message | Paper airplane icon on sage Action key |
| `IME_ACTION_NEXT` / `DONE` | Right arrow / Checkmark icon | Right arrow / Checkmark on Action key |

---

## 6. Aeris vs Gboard Functional Parity Matrix

| ID | Feature Description | Gboard Location | Observed Gboard Behavior | Aeris Status | Aeris Decision | Target Milestone |
|:---|:---|:---|:---|:---|:---|:---|
| **01** | QWERTY / Alpha Layer | Main Matrix | Standard 4-row layout with dynamic shift | **IMPLEMENTED** | MATCH FUNCTIONALLY | Milestone 1 (Done) |
| **02** | Symbols Layer 1 & 2 | Switch Key | Two 4-row pages with symbol toggles | **IMPLEMENTED** | MATCH FUNCTIONALLY | Milestone 1 (Done) |
| **03** | Number Row Toggle | Preferences -> Keys | Adds 5th row with numbers 1..0 | **IMPLEMENTED** | MATCH FUNCTIONALLY | Milestone 1 (Done) |
| **04** | Bottom Row Reflow | Preferences -> Keys | Toggles Language, Comma, Period | **IMPLEMENTED** | MATCH FUNCTIONALLY | Milestone 1 (Done) |
| **05** | Semantic Haptics | Preferences -> Tap | Haptic intensity / system feedback | **IMPLEMENTED** | IMPLEMENT BETTER (Pure Semantic Profiles) | Milestone 1 (Done) |
| **06** | Key Popup on Touch | Preferences -> Tap | Magnified bubble preview above key | **IMPLEMENTED** | MATCH FUNCTIONALLY | Milestone 1 (Done) |
| **07** | Touch & Hold Duration | Preferences -> Tap | Delay before long-press fires (100-700ms) | **IMPLEMENTED** | MATCH FUNCTIONALLY | Milestone 1 (Done) |
| **08** | Dynamic Themes | Theme | Dynamic Material You / Tonal palettes | **IMPLEMENTED** | IMPLEMENT BETTER (Calm Editorial Tones) | Milestone 1 (Done) |
| **09** | Double-space Period | Preferences -> Shortcuts | Double tapping space inserts `. ` | **PARTIAL** | MATCH FUNCTIONALLY | Milestone 1.5 |
| **10** | Password Number Row | Preferences -> Keys | Auto-shows number row on password fields | **PARTIAL** | MATCH FUNCTIONALLY | Milestone 1.5 |
| **11** | Suggestion Strip Shell | Header | Collapsible strip above matrix | **IMPLEMENTED** | MATCH FUNCTIONALLY | Milestone 1 (Done) |
| **12** | Glide Typing | Glide typing | Continuous swipe trail typing | **MISSING** | MATCH FUNCTIONALLY | Milestone 2 |
| **13** | Spacebar Cursor Control | Glide typing | Slide on spacebar to move cursor | **MISSING** | MATCH FUNCTIONALLY | Milestone 2 |
| **14** | Swipe Delete | Glide typing | Slide left from Backspace to delete words | **MISSING** | MATCH FUNCTIONALLY | Milestone 2 |
| **15** | Character Diacritics | Long Press | Popup grid of accented characters | **MISSING** | MATCH FUNCTIONALLY | Milestone 2 |
| **16** | Personal Dictionary | Dictionary | Custom words with shortcut expansion | **MISSING** | PRIVACY-SAFE ALTERNATIVE (100% On-Device DB) | Milestone 2 |
| **17** | Clipboard Manager | Clipboard | In-memory history with pin & search | **MISSING** | PRIVACY-SAFE ALTERNATIVE (RAM-only / Encrypted Local) | Milestone 3 |
| **18** | Emoji & Sticker Drawer | Emoji Key | Full Unicode emoji browser + search | **MISSING** | MATCH FUNCTIONALLY | Milestone 3 |
| **19** | One-Handed Mode | Layout / Drawer | Compact docked keyboard for single hand | **DEFERRED** | MATCH FUNCTIONALLY | Milestone 3 |
| **20** | Text Editing Controller | Drawer | Directional D-pad with selection controls | **MISSING** | IMPLEMENT BETTER (Clean Minimalist D-pad) | Milestone 3 |
| **21** | Cloud Telemetry & Sync | Privacy | Uploads typing stats & snippets to Google | **MISSING** | **DO NOT IMPLEMENT** (Privacy Invariant) | NEVER |
| **22** | Audio Donations | Privacy | Uploads voice recordings to Google servers | **MISSING** | **DO NOT IMPLEMENT** (Privacy Invariant) | NEVER |
| **23** | Emoji Kitchen Mashups | Emoji | Cloud-queried sticker combinations | **MISSING** | **DO NOT IMPLEMENT** (Privacy / Complexity Invariant) | NEVER |

---

## 7. Newly Discovered Features from Device Inspection

1. **Number row for passwords** (`Preferences -> Number row for passwords`):
   - When main number row is OFF, Gboard automatically enables a temporary number row exclusively when a password field is active to streamline numeric symbol entry without exposing letter suggestions.
2. **Auto-switch after apostrophes** (`Preferences -> Auto-switch after apostrophes`):
   - In symbol mode, tapping `'` automatically reverts back to the alpha layout, accelerating contractions (e.g. `don't`, `it's`).
3. **Double-space period shortcut** (`Preferences -> Double-space period`):
   - Fast double-tap on Spacebar commits `. ` (period followed by a space) and primes Auto-Capitalization.
4. **Flick input sensitivity** (`Preferences -> Flick keys to enter symbols`):
   - Allows users to drag downward on keycaps to emit secondary symbols without waiting for long-press delay.
5. **Touch & hold for diacritical marks on physical keyboard** (`Physical keyboard`):
   - Enables long-press on hardware Bluetooth/USB keyboards to trigger on-screen diacritic pickers.

---

## 8. Features Aeris Should NOT Implement (Privacy & Taste Violations)

1. **Cloud Audio Donations / Snippet Uploading**:
   - Gboard transmits audio recordings to remote Google servers. **Aeris is zero-network and 100% on-device.**
2. **Personalization Cloud Sync & Analytics Telemetry**:
   - Gboard tracks usage patterns and syncs statistics. **Aeris has no network permissions (`android.permission.INTERNET` is permanently excluded).**
3. **Emoji Kitchen Cloud Generation**:
   - Online WebP sticker fetcher that requires network connectivity and bloats memory.
4. **Deceptive Pre-baked Fake Prediction Mocking**:
   - Never show simulated prediction chips that are not produced by a real on-device statistical language model.

---

## 9. Privacy-Safe Aeris Alternatives

- **Personal Dictionary & Learned Words**:
  - Implemented using a local SQLite / Room database stored strictly in app-private sandbox storage (`context.noBackupFilesDir`). Zero telemetry, zero cloud backup leaks.
- **Local Clipboard History**:
  - Ephemeral in-memory circular buffer with optional biometric or timed 15-minute auto-purge. Passwords and sensitive fields (`InputVariation.PASSWORD`) are strictly filtered from clipboard history ingestion.
- **Offline Voice Typing**:
  - Leverages Android platform `SpeechRecognizer.createOnDeviceSpeechRecognizer(context)` when on-device recognition is supported by the device, or on-device Vosk/Whisper.tflite, ensuring zero remote audio dispatch.

---

## 10. Target Settings Information Architecture for Aeris

```text
Aeris Settings
├── 1. Keyboard Preview (Hero interactive Canvas preview)
├── 2. Appearance (System, Light, Dark, Dynamic Sage, Peach, Mist, Lavender)
├── 3. Keyboard & Feel (Number row, Password number row, Comma, Period, Language key, Haptics, Popups, Delay)
├── 4. Corrections & Suggestions (Auto-correction, Auto-capitalization, Double-space period, Offensive words) [M1.5/M2]
├── 5. Glide & Gestures (Glide typing, Trail, Spacebar cursor, Swipe delete) [M2]
├── 6. Dictionary (Personal dictionary, Learned words, Clear data) [M2]
├── 7. Clipboard (Recent items, Filter sensitive data, Auto-clear timeout) [M3]
├── 8. Emoji & Expression (Emoji browser, Search, Recent emojis) [M3]
├── 9. Privacy & Security (Zero-network statement, Clear local learned models)
├── 10. Setup (Enable Aeris, Switch active IME)
└── 11. About (Version, Licenses, Architecture documentation)
```
