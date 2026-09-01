# 03 — Architecture Specification

> **Aeris Keyboard — Architecture Specification**
> Version 0.1 · 2026-08-31
>
> *This document derives from the [Reference Design Architecture](./02-reference-design-architecture.md). All components and designs herein must conform to the RDA's ten governing principles.*

---

## 1. Purpose

This document defines **how Aeris Keyboard is built** — its component hierarchy, module boundaries, internal APIs, data flows, threading model, and integration points. Where the RDA establishes the rules, this specification establishes the implementation structure.

## 2. Technology Stack & Architectural Separation

```text
Aeris Android
│
├── Kotlin
│
├── Jetpack Compose (Material 3 Expressive)
│   ├── Settings App
│   ├── Layout Editor & Previews
│   ├── Language Manager
│   ├── Theme Screens & Color Pickers
│   ├── Privacy Dashboard
│   ├── Encrypted Clipboard Panel
│   ├── Searchable Emoji Browser
│   └── Onboarding Flow
│
└── InputMethodService (IME Core)
    └── ComposeView (IME Root Host)
        ├── SuggestionBar          (Compose)
        ├── Toolbar / QuickTools   (Compose)
        ├── AerisKeyboardSurface   (Single Custom Canvas / View rendering 30+ keys in 1 pass)
        ├── Emoji / Clipboard      (Compose Modal Panels)
        └── Voice / BottomSheets   (Compose Overlays)
```

### 2.1 Recommended Technology Stack

| Layer | Choice | Rationale |
|---|---|---|
| **Primary Language** | Kotlin | Modern, memory-safe, first-class coroutine & Flow support |
| **UI Framework** | Jetpack Compose (M3 Expressive) | Modern declarative UI for settings, editor, toolbar, panels, and IME root |
| **Keyboard / IME Core** | `InputMethodService` → `ComposeView` | Standard Android platform IME contract hosting Compose UI shell |
| **Core Key Matrix Surface** | Single Custom Canvas / View | Renders entire 30+ key matrix in 1 pass (zero 40-button Compose overhead) |
| **Settings Application** | 100% Jetpack Compose | Material 3 Expressive, Material You Dynamic Color, Edge-to-Edge, Predictive Back |
| **State Architecture** | Dual-Tiered State Separation | ViewModel + StateFlow for Settings; InputSessionController for real-time IME runtime |
| **Asynchronous Concurrency** | Kotlin Coroutines + Flow | Structured, non-blocking asynchronous execution |
| **Local Database** | Room + SQLCipher | Compile-time query verification + transparent AES-256 encryption |
| **Preferences & State** | Proto DataStore | Type-safe, transactional, asynchronous preference persistence |
| **Serialization** | Kotlinx Serialization | Fast, reflection-free JSON parsing for layout schemas |
| **Dependency Injection** | Hilt (Settings) / `ImeGraph` (IME) | Standard Hilt for app; lightweight reflection-free graph for IME boot |
| **Encryption & Keymaster** | Android Keystore (TEE/StrongBox) | Hardware-backed key management and cryptographic isolation |
| **Local ML Inference** | LiteRT (TFLite) / ONNX Runtime | On-device offline inference for prediction & handwriting models |
| **Performance Tooling** | Baseline Profiles + Macrobenchmark | Pre-compiled AOT profiles, JankStats tracking, and automated latency gates |

### 2.2 UI Technology Boundary & Surface Invariant

```text
UI Technology Boundary

Settings UI         ──► Jetpack Compose + Material 3
IME Container       ──► InputMethodService + ComposeView
Keyboard Rendering  ──► AerisKeyboardSurface using Canvas
Touch Geometry      ──► TouchTargetEngine
Gesture Recognition ──► GestureEngine
Text Commit         ──► InputConnectionAdapter
```

> [!IMPORTANT]
> **Mandatory Keyboard Matrix Invariant**:
> **No Material Button, TextButton, or individual heavyweight UI component shall represent normal character keys.**
> The keyboard matrix is rendered as a dedicated, hardware-accelerated surface (`AerisKeyboardSurface`) on a single Canvas.

---

## 3. Component Specifications

### 3.1 Keyboard IME Layer (`:ime`)

The IME layer is the entry point. `AerisInputMethodService` acts strictly as a **thin session lifecycle coordinator** without business logic:

```kotlin
class AerisInputMethodService : InputMethodService() {
    private val sessionController: InputSessionController by inject()

    override fun onCreateInputView(): View {
        return ComposeView(this).apply {
            setContent {
                AerisKeyboardRoot(sessionController)
            }
        }
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        sessionController.startSession(currentInputConnection, info)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        sessionController.finishSession()
    }
}
```

#### 3.1.0 IME UI Component Split

| Component | Technology | Rationale |
|---|---|---|
| **IME Host Root** | `ComposeView` | Allows modern, unified Compose hierarchy for the entire keyboard overlay |
| **Suggestion Bar** | Jetpack Compose | Smooth text animations, cross-fades, and horizontal scrolling |
| **Toolbar / Quick Tools** | Jetpack Compose | Dynamic icon grid, animated transitions, expandable panels |
| **Emoji / Sticker Picker** | Jetpack Compose | LazyVerticalGrid, searchable filters, category tabs |
| **Clipboard History Panel** | Jetpack Compose | Tonal cards, swipe-to-delete, pin animations |
| **Voice / Writing Overlay** | Jetpack Compose | Modal bottom sheets and waveform visuals |
| **Key Matrix Surface** | Single Custom Canvas / View | Renders all 30+ keys in one hardware-accelerated pass (sub-20ms latency) |
| **Glide Trace Trail** | Custom Canvas | Immediate, hardware-accelerated pointer path drawing |
| **Touch & Hit Testing** | Pure Kotlin (`TouchTargetEngine`) | Sub-1ms Voronoi & adaptive expansion math |
| **Session State & Routing** | Pure Kotlin (`InputSessionController`) | Tight lifecycle bound directly to `InputConnection` |

#### 3.1.1 IME Processing Pipeline

```
AerisInputMethodService
        ↓
InputSessionController
        ↓
LayoutSession
        ↓
TouchEngine
        ↓
GestureEngine
        ↓
CompositionEngine
        ↓
InputConnection (Target App Text Field)
```

#### 3.1.2 InputSession

```
Responsibility:
  Manages the lifecycle of a single keyboard interaction session.

Lifecycle:
  onCreateInputView() → onStartInput() → [typing] → onFinishInput()

State:
  - Current InputConnection reference
  - Active layout and language
  - Secure Typing Mode status
  - Session-scoped typing context
  - Active input method

Behavior:
  - Creates and tears down engine instances per session
  - Routes events between TouchEngine → CompositionEngine → InputConnection
  - Notifies PrivacyLayer of field type changes
  - Handles configuration changes (rotation, split-screen)
```

#### 3.1.3 Single-Surface Canvas Rendering (`AerisKeyboardSurface`)

Instead of inflating 30–50 individual Android `Button` or `View` composable nodes (which causes massive layout measurement passes, recomposition overhead, and GC churn), the entire keyboard typing surface is rendered on a **single, hardware-accelerated custom Canvas**:

```text
AerisKeyboardRoot (ComposeView Host)
├── SuggestionBar (Compose)
├── Toolbar / QuickTools (Compose)
└── AerisKeyboardSurface (Single Custom Canvas)
    └── Canvas { drawEntireKeyMatrix(renderState) }
```

```kotlin
data class KeyboardRenderState(
    val layout: CompiledLayout,
    val pressedKeyId: String?,
    val shiftState: ShiftState,
    val theme: KeyboardTheme
)

@Composable
fun AerisKeyboardSurface(
    state: KeyboardRenderState,
    onTouchEvent: (TouchEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(state.layout.layoutId) {
                // Low-latency touch event capture & routing to TouchTargetEngine
            }
    ) {
        // Single pass: Render entire 30+ key matrix, labels, pressed states, and hints
    }
}
```

**Key Rendering Rules**:
- **Hardware Acceleration**: Drawn via Android Hardware Canvas / `RenderNode`.
- **Zero Allocations in `onDraw()`**: `Paint`, `Path`, `RectF`, `Matrix`, and color shaders are pre-allocated at layout compilation time.
- **System Typography**: Uses system-native `Typeface` (Roboto on Android, Google Sans on Pixel, One UI fonts on Samsung) for seamless platform integration and maximum legibility.
- **Micro-Scale Animations**: Keydown triggers a calm, fast 100% → 96–98% scale with subtle tonal change. Zero jarring popups, bounces, or glows.
- **Frame-Rate Independence**: Animations interpolate over elapsed time ($t_{\text{delta}}$), naturally supporting 60Hz, 90Hz, and 120Hz displays.

#### 3.1.3 CompiledLayout In-Memory Model

Layouts are **never parsed from JSON during typing**. Layout JSON files are compiled once into an immutable in-memory `CompiledLayout` structure:

```kotlin
data class CompiledLayout(
    val layoutId: String,
    val locale: Locale,
    val bounds: RectF,
    val keys: List<CompiledKey>,
    val touchGrid: TouchTargetGrid,
    val bottomRow: CompiledBottomRow,
    val gestureRegions: List<GestureRegion>
)

data class CompiledKey(
    val code: Int,
    val primaryLabel: String,
    val secondaryLabel: String?,
    val visualBounds: RectF,
    val touchPolygon: PolygonF,
    val isModifier: Boolean,
    val flickAction: FlickAction?,
    val longPressVariants: List<String>
)
```

#### 3.1.4 The Ultra-Short Keypress Path

The live typing loop is strictly decoupled from storage, database I/O, AI inference, and network calls:

```
[Finger Down Event]
        │
        ▼
TouchTargetEngine (Resolve touch polygon / adaptive Voronoi hit test)
        │
        ├──► Render Press State (Immediate onDraw invalidation, 96-98% scale)
        ├──► Semantic Haptic (View.performHapticFeedback(KEYBOARD_TAP))
        ├──► Character Mapping (Lookup character code in CompiledLayout)
        │
        ▼
InputConnection.commitText(char, 1)
        │
        └────────────────────────────────────────┐ (Asynchronous Hand-off)
                                                 ▼
                                     Background Intelligence Engines
                                     ├── Spell check
                                     ├── Next-word prediction (Trie / N-Gram)
                                     └── Local learning buffer
```

> [!IMPORTANT]
> **Typing Path Isolation**: The direct keystroke execution path contains **NO Room database queries, NO Proto DataStore reads, NO JSON parsing, NO thread context-switching, and NO waits on neural network inference**.

#### 3.1.5 Semantic Platform Haptics

Aeris uses Android's official semantic haptic constants via `View.performHapticFeedback()`:
- **Key Tap**: `HapticFeedbackConstants.KEYBOARD_TAP` (or `VIRTUAL_KEY`)
- **Long-Press Activation**: `HapticFeedbackConstants.LONG_PRESS` / `CONFIRM`
- **Gesture Action Threshold**: `HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE`
- **Backspace Word Delete**: Subtle sequence of tick pulses

This respects system-wide haptic settings, reduces battery consumption, and eliminates artificial, noisy vibration waveforms.

#### 3.1.6 Adaptive Touch Target Engine

To maintain sleek Xperia visual key density without miss-typing:

```
Visual Key Bounds (Compact):       Effective Touch Area (Expanded):
  ┌────────┐                         ┌────────────────┐
  │   G    │                         │  ┌────────┐   │
  └────────┘                         │  │   G    │   │
                                     │  └────────┘   │
                                     └────────────────┘
```
- **Adaptive Ambiguity Resolution**: When a touch lands on the boundary between adjacent keys (e.g. `G` and `H`), the engine calculates a Bayesian probability score combining:
  $$\text{Score} = P(\text{Touch Distance}) \times P(\text{Bigram Context} \mid \text{Previous Word}) \times P(\text{User Touch Bias})$$
- The correct character is chosen without perceptible delay (≤ 1ms computation).

#### 3.1.7 Lightweight `ImeGraph` Dependency Injection

To avoid reflection overhead and large DI graphs during cold IME boot, the keyboard core uses an explicit, lightweight dependency container:

```kotlin
class ImeGraph(
    val layoutEngine: LayoutEngine,
    val touchEngine: TouchEngine,
    val inputEngine: InputEngine,
    val privacyEngine: PrivacyEngine,
    val languageEngine: LanguageEngine,
    val clipboardEngine: ClipboardEngine
)
```

---

### 3.2 Typing Intelligence Layer

All engines in this layer conform to the RDA's async contract:

```kotlin
interface TypingEngine<I, O> {
    /**
     * Process input and return output.
     * MUST be called from a background thread/coroutine.
     * MUST respect [timeoutMs] — return partial results or null on timeout.
     * MUST be cancellable via coroutine cancellation.
     */
    suspend fun process(input: I): O?
    
    /** Cancel any in-progress operation. */
    fun cancel()
    
    /** Maximum time this engine is allowed to process. */
    val timeoutMs: Long
    
    /** Whether the engine is initialized and ready. */
    val isReady: Boolean
    
    /** Initialize with a language pack. */
    suspend fun initialize(languagePack: LanguagePack)
    
    /** Release resources. */
    fun shutdown()
}
```

#### 3.2.1 SpellEngine

```
Purpose: Real-time spell checking against local dictionaries.

Input:  Current word being typed + surrounding context
Output: SpellResult (isCorrect, suggestions[], confidence)

Dictionary Sources:
  - System dictionary (bundled per language)
  - User dictionary (learned words)
  - App-specific dictionary (optional, e.g., technical terms)

Algorithm:
  - Levenshtein distance for candidate generation
  - Frequency-weighted ranking
  - Context-aware re-ranking using n-gram model
  - Phonetic matching for common misspellings

Timeout: 30ms
```

#### 3.2.2 AutocorrectEngine

```
Purpose: Automatically correct obvious typos without user intervention.

Input:  Word committed + SpellEngine results + context
Output: AutocorrectResult (correctedWord, confidence, undoAvailable)

Behavior:
  - Only corrects when confidence > threshold (configurable)
  - Shows correction inline with undo affordance
  - Pressing backspace after autocorrect reverts to original
  - Learns from undo actions (reduces confidence for that correction)
  - Disabled in Secure Typing Mode

Timeout: 20ms (must decide before word is committed)
```

#### 3.2.3 PredictionEngine

```
Purpose: Predict next word and complete current word.

Input:  Current composing text + preceding context (up to 64 tokens)
Output: PredictionResult (predictions[]: Prediction(text, confidence, source))

Model Architecture:
  - Primary: Lightweight transformer or LSTM (local, ≤ 5MB)
  - Fallback: N-gram model (local, ≤ 1MB)
  - Personal: User frequency model (adaptive)

Prediction Types:
  - Next-word prediction (3 candidates shown in suggestion bar)
  - Word completion (inline ghost text, optional)
  - Phrase prediction (common phrases, optional)

Timeout: 50ms
```

#### 3.2.4 GrammarEngine

```
Purpose: Detect and suggest corrections for grammatical errors.

Input:  Committed sentence/phrase
Output: GrammarResult (errors[]: GrammarError(range, type, suggestion))

Error Types:
  - Subject-verb agreement
  - Article usage (a/an)
  - Double words
  - Capitalization (sentence start, proper nouns)
  - Common confusion pairs (their/there/they're)

Architecture:
  - Rule-based engine for deterministic patterns
  - ML model for context-dependent grammar (optional)
  - Suggestions shown as subtle underline, not intrusive

Timeout: 100ms (runs on committed text, not real-time per keystroke)
```

#### 3.2.5 LanguageDetector

```
Purpose: Detect which language the user is typing in and switch packs.

Input:  Recent text window (last 20-50 characters)
Output: DetectionResult (detectedLocale, confidence, shouldSwitch)

Behavior:
  - Runs every N keystrokes (configurable, default 5)
  - Uses character set analysis + n-gram frequency
  - Only switches language pack when confidence > 80%
  - Smooth transition — no jarring layout changes mid-word
  - User can disable auto-detection

Timeout: 10ms
```

#### 3.2.6 TransliterationEngine

```
Purpose: Convert between scripts (e.g., Latin → Devanagari).

Input:  Latin character sequence
Output: Transliterated text in target script

Supported Modes:
  - Phonetic (default): Type "namaste" → "नमस्ते"
  - Inscript: Standard Inscript keyboard mapping
  - Custom: User-defined transliteration rules

Architecture:
  - Rule-based state machine per language pair
  - Composing text shows Latin input, committed text shows target script
  - Integrates with CompositionEngine for complex scripts

Timeout: 5ms (must be near-instant for typing flow)
```

#### 3.2.7 PersonalizationEngine

```
Purpose: Adapt predictions and corrections to user's writing style.

Input:  Committed text, correction actions, typing patterns
Output: Updated personal model (frequency weights, new entries)

Learning Signals:
  - Word frequency (used words ranked higher in predictions)
  - Autocorrect undo (reduce correction confidence)
  - Word pairs (bigram learning for next-word prediction)
  - Custom words (added to personal dictionary)
  - Typing speed patterns (per-key timing for error detection)

Privacy:
  - All learning is local-only
  - Learning disabled in Secure Typing Mode
  - User can view, edit, and clear all learned data
  - No learned data included in diagnostics/backups*

Timeout: 50ms (learning can be deferred, not blocking)

* Unless user explicitly enables encrypted backup of learned data.
```

---

### 3.3 Input Methods Layer

Each input method implements a common interface:

```kotlin
interface InputMethod {
    /** Unique identifier for this input method. */
    val id: String
    
    /** Human-readable name. */
    val displayName: String
    
    /** Whether this method can work with the current layout. */
    fun isCompatible(layout: LayoutSchema): Boolean
    
    /** Called when this input method becomes active. */
    fun onActivate(session: InputSession)
    
    /** Called when this input method is deactivated. */
    fun onDeactivate()
    
    /** Process a touch/key event. */
    fun onKeyEvent(event: KeyEvent): InputResult
    
    /** Process a gesture event. */
    fun onGestureEvent(event: GestureEvent): InputResult
    
    /** Get the custom view for this input method (if any). */
    fun getInputView(): View?
}
```

#### Input Method Specifications

| Method             | Type       | Requires Layout? | Custom View? | Network? | Notes                                  |
|--------------------|------------|-------------------|--------------|----------|----------------------------------------|
| QWERTY             | Key-based  | Yes               | No           | No       | Standard tap-type                       |
| Xperia Compact     | Key-based  | Yes               | No           | No       | Smaller keys, gesture-enhanced          |
| Typewriter         | Key-based  | Yes               | No           | No       | Typewriter key feel and spacing         |
| BlackBerry Dense   | Key-based  | Yes               | No           | No       | Dense multi-character keys              |
| Phonepad           | Key-based  | Yes               | No           | No       | T9/multi-tap                            |
| Glide              | Gesture    | Yes               | No           | No       | Trace path → word recognition           |
| Handwriting        | Canvas     | No                | Yes          | No*      | Stroke recognition → text               |
| Voice              | Audio      | No                | Yes          | Optional | Speech → text (local or cloud)          |

\* Handwriting recognition uses a local ML model. Cloud option available for higher accuracy.

---

### 3.4 Layout Engine

#### 3.4.1 Layout Schema (Complete)

```json
{
  "$schema": "aeris-layout-v1",
  "id": "xperia_compact_en",
  "name": "Xperia Compact",
  "version": 1,
  "type": "alphabetic",
  "locale": "en_US",
  "author": "aeris",
  
  "dimensions": {
    "keyWidth": 1.0,
    "keyHeight": 48,
    "keySpacing": 2,
    "rowSpacing": 2,
    "padding": { "left": 4, "right": 4, "top": 2, "bottom": 2 }
  },
  
  "rows": [
    {
      "id": "row_1",
      "keys": [
        {
          "id": "key_q",
          "primary": "q",
          "label": "q",
          "longPress": ["1", "à", "á", "â", "ä"],
          "width": 1.0,
          "style": "normal",
          "repeatable": false
        }
      ]
    }
  ],
  
  "layers": {
    "default": "rows defined above",
    "shift": "reference to shifted version",
    "symbols_1": "first symbol layer",
    "symbols_2": "second symbol layer"
  },
  
  "numberRow": {
    "enabled": true,
    "position": "top"
  },
  
  "specialKeys": {
    "shift": { "behavior": "toggle | capsLock | autoShift" },
    "backspace": { "behavior": "delete | deleteWord(swipeLeft)" },
    "space": { "behavior": "space | moveCursor(swipeHorizontal)" },
    "enter": { "behavior": "fromImeOptions" },
    "languageSwitch": { "behavior": "nextLanguage | showPicker" }
  },
  
  "metadata": {
    "description": "Compact layout inspired by Sony Xperia keyboards",
    "tags": ["compact", "precision", "xperia"],
    "minApiLevel": 26,
    "createdAt": "2026-08-31T00:00:00Z"
  }
}
```

#### 3.4.2 Layout Engine Pipeline

The layout engine executes a strict 8-stage processing pipeline:

```
LayoutDefinition (JSON / preset / custom)
      │
      ▼
LayoutValidator (4 stages: structural, semantic, constraint, security)
      │
      ▼
LayoutResolver (Session context resolution)
      │
      ▼
LanguageBindingResolver (Per-language layout lookup)
      │
      ▼
LayoutRenderer (UI thread: visual geometry & key draw)
      │
      ▼
TouchTargetEngine (Touch geometry & adaptive expansion)
      │
      ▼
GestureEngine (Gesture mapping)
      │
      ▼
InputConnection (Commit text to target application)
```

#### 3.4.3 Separation of Concerns

The layout engine strictly decouples five independent layers:

```
Visual geometry ≠ Touch geometry ≠ Character mapping ≠ Gesture mapping ≠ Smart typing policy
```

- **Visual Geometry**: `LayoutGeometry` + `AppearanceConfig` → consumed by `KeyRenderer`
- **Touch Geometry**: `touchTargetSizeDp` (target ≥ 48dp, floor 40dp) + `adaptiveTouchExpansion` → consumed by `TouchTargetEngine`
- **Character Mapping**: `KeyMap` + `KeyContent` → consumed by `InputSession` & `CompositionEngine`
- **Gesture Mapping**: `GestureConfig` → consumed by `GestureEngine`
- **Smart Typing Policy**: `SmartTypingConfig` → filtered by `EffectiveSettingsResolver`

#### 3.4.4 Per-Language Layout Binding & Conflict Resolution

Each language maintains a saved layout binding referencing an immutable `layoutId`.

```
Language Switch Event
       │
       ▼
  LanguageLayoutBinding lookup
       │
       ├── English  ──► Typewriter layout
       ├── Hindi    ──► KrutiDev Familiar layout
       ├── Gujarati ──► Compact Phonetic layout
       └── Punjabi  ──► Gurmukhi Compact layout
       │
       ▼
  Layout swap (animated, 150ms horizontal slide)
```

**Binding Invariant**: No orphaned bindings are allowed. If a custom layout is deleted, its binding is atomically reassigned to the default preset before deletion completes.

#### 3.4.5 EmergencyLayout Architecture

`EmergencyLayout` is an immutable, compiled-in QWERTY layout object that guarantees the keyboard can always boot and type text, even in the event of catastrophic persistent-state corruption.

```kotlin
object EmergencyLayout {
    // Compiled in-memory constants — zero JSON parsing, zero disk/db access
    val layout: AerisLayout = ...
}
```

#### 3.4.6 Touch Target vs Visible Key Separation

Visible key size and touch target size are independent parameters:

```
Visible keys (compact):    Touch targets (full coverage):
  ┌───┐   ┌───┐   ┌───┐     ████████████████████████
  │ Q │   │ W │   │ E │     █  Q  ██  W  ██  E  █
  └───┘   └───┘   └───┘     ████████████████████████
                             No dead zones between keys
```

- Target: **≥ 48dp × 48dp**
- Absolute hard floor: **40dp × 40dp**
- Dead zones: **0% (100% active surface coverage)**

> For the full specification, see [Custom Layout System Specification (Doc 13)](./13-custom-layout-system-specification.md).

---

### 3.5 Privacy Layer & Settings Resolution

#### 3.5.0 Effective Settings Resolver

Aeris resolves effective runtime behavior through a 7-layer hierarchy where the highest security constraint always wins:

```
1. Built-in safe defaults
2. Global user settings
3. Language profile
4. Layout profile (e.g. Work layout)
5. App / session overrides (e.g. Incognito)
6. Input-field constraints (e.g. Password field)
7. Secure Typing policy (SensitiveFieldDetector)
   └── FINAL EFFECTIVE CONFIGURATION (Security unconditionally overrides layout preferences)
```

The Privacy Layer is **always active** and **non-bypassable**. It is not a feature the user enables — it is a structural component that enforces privacy guarantees.

#### 3.5.1 SecureTypingMode

```
States:
  - NORMAL: Full typing intelligence active
  - SECURE: Intelligence disabled, no learning, no storage

Activation:
  - Automatic (from SensitiveFieldDetector)
  - Manual (user toggle)

Effects when SECURE:
  ┌─────────────────────────┬──────────┐
  │ Feature                 │ Status   │
  ├─────────────────────────┼──────────┤
  │ Key input               │ Active   │
  │ Key rendering           │ Active   │
  │ Haptic feedback         │ Active   │
  │ Predictions             │ Disabled │
  │ Autocorrect             │ Disabled │
  │ Spell check             │ Disabled │
  │ Learning                │ Disabled │
  │ Clipboard capture       │ Disabled │
  │ Suggestion bar          │ Hidden   │
  │ Glide typing            │ Disabled │
  │ Lock icon indicator     │ Visible  │
  └─────────────────────────┴──────────┘
```

#### 3.5.2 SensitiveFieldDetector

```kotlin
class SensitiveFieldDetector {
    fun analyze(editorInfo: EditorInfo): SensitivityResult {
        return when {
            // Input type checks
            editorInfo.inputType.hasFlag(TYPE_TEXT_VARIATION_PASSWORD) -> SENSITIVE
            editorInfo.inputType.hasFlag(TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) -> SENSITIVE
            editorInfo.inputType.hasFlag(TYPE_TEXT_VARIATION_WEB_PASSWORD) -> SENSITIVE
            editorInfo.inputType.hasFlag(TYPE_NUMBER_VARIATION_PASSWORD) -> SENSITIVE
            
            // Credit card / financial
            editorInfo.inputType.hasFlag(TYPE_NUMBER_VARIATION_NORMAL) 
                && editorInfo.hintText?.containsFinancialKeyword() == true -> SENSITIVE
            
            // IME options
            editorInfo.imeOptions.hasFlag(IME_FLAG_NO_PERSONALIZED_LEARNING) -> SENSITIVE
            
            // Package-based detection
            editorInfo.packageName in sensitivePackages -> SENSITIVE
            
            // Content description heuristics
            editorInfo.label?.containsSensitiveKeyword() == true -> SENSITIVE
            
            else -> NORMAL
        }
    }
}
```

#### 3.5.3 LocalDataVault

```
Encryption: AES-256-GCM
Key Storage: Android Keystore (hardware-backed when available)
Key Rotation: On user request or security event

Protected Data:
  ├── Learned words database    → SQLCipher (Room + SQLCipher)
  ├── Personal dictionary       → SQLCipher
  ├── Typing model files        → AES file encryption
  ├── Clipboard history         → AES encrypted cache
  └── Session logs (if enabled) → AES, auto-deleted after 24h

Key Hierarchy:
  Android Keystore Master Key
       │
       ├──► Database Encryption Key (SQLCipher)
       ├──► File Encryption Key (model files)
       └──► Cache Encryption Key (clipboard, session)
```

#### 3.5.4 TelemetrySanitizer

```
Input:  Raw diagnostic event
Output: Sanitized, anonymous report

Sanitization Steps:
  1. Remove ALL text content (fields, composing text, committed text)
  2. Remove clipboard data
  3. Remove dictionary entries and learned words
  4. Remove personal identifiers (device IDs → anonymous hash)
  5. Remove app package names (→ category: "messaging", "banking", etc.)
  6. Remove field content descriptions
  7. Truncate stack traces to remove app-specific context
  8. Replace timestamps with relative offsets

Output Contains ONLY:
  - Device model and manufacturer
  - Android version
  - Aeris version and build
  - Sanitized stack trace
  - Performance metrics (latency, memory)
  - Feature usage counts (aggregated, not timestamped)
  - Error category classification
```

#### 3.5.5 NetworkPolicy

```
IME Core Process:
  - INTERNET permission: NOT GRANTED
  - Enforced by Android manifest and process isolation
  - No HTTP client library linked into IME core

Settings/Network Process:
  - INTERNET permission: GRANTED (if user enables network features)
  - Certificate pinning on all endpoints
  - TLS 1.3 minimum
  - No HTTP fallback
  - Endpoints restricted to aeris-owned domains

IPC Between Processes:
  - ContentProvider with URI-based access control
  - AIDL with Binder permission checks
  - NO raw text content ever crosses the IPC boundary
  - Allowed IPC data: settings values, layout schemas, model files, 
    sanitized diagnostics, translation requests (source text only 
    when user explicitly triggers translation)
```

---

### 3.6 Local Storage Architecture

```
/data/data/com.aeris.keyboard/
├── databases/
│   ├── aeris_dictionary.db        ← SQLCipher encrypted
│   │   ├── system_dictionary      (read-only, per language)
│   │   ├── user_dictionary        (user-added words)
│   │   ├── learned_words          (from typing patterns)
│   │   ├── bigrams                (word pair frequencies)
│   │   └── autocorrect_overrides  (user corrections)
│   │
│   └── aeris_clipboard.db         ← SQLCipher encrypted
│       ├── clips                  (text clips with timestamps)
│       └── pins                   (user-pinned clips)
│
├── files/
│   ├── models/
│   │   ├── prediction_en.onnx     ← AES encrypted model
│   │   ├── prediction_hi.onnx
│   │   └── handwriting.tflite
│   │
│   ├── layouts/
│   │   ├── preset_qwerty.json
│   │   ├── preset_xperia.json
│   │   ├── preset_typewriter.json
│   │   └── custom_*.json
│   │
│   └── personalization/
│       ├── frequency_model.bin     ← AES encrypted
│       ├── typing_patterns.bin     ← AES encrypted
│       └── correction_history.bin  ← AES encrypted
│
├── shared_prefs/
│   └── aeris_settings.xml         (no sensitive data)
│
└── cache/
    ├── key_render_cache/          (pre-rendered key bitmaps)
    ├── emoji_cache/               (recently used emoji)
    └── gif_cache/                 (downloaded GIFs, auto-cleared)
```

---

### 3.7 Settings Application Architecture (`:app-settings`)

The Settings App runs as an independent Activity in the `:settings` process, built exclusively with **Jetpack Compose, Material 3 / M3 Expressive, and Material You Dynamic Color**.

```
SettingsActivity (Jetpack Compose + Material 3 Expressive)
├── Navigation Compose (Predictive Back Gesture Integrated)
│
├── LanguagesScreen
│   ├── Installed language list
│   ├── Add language pack (download over TLS 1.3)
│   ├── Per-language layout binding selector
│   └── Multi-language priority ordering
│
├── LayoutEditorScreen
│   ├── Real-time interactive Compose preview
│   ├── Key geometry sliders (height, spacing, radius)
│   ├── Bottom row profile selector
│   ├── Symbol and flick configuration
│   └── Export / Import (.aeris-layout JSON)
│
├── SmartTypingScreen
│   ├── Autocorrect toggle & confidence sliders
│   ├── Prediction toggle & candidate counts
│   ├── Local learning toggle & frequency reset
│   └── Double-space period & auto-capitalization
│
├── AppearanceScreen
│   ├── Material You Dynamic Color toggle
│   ├── Light / Dark system-following theme
│   ├── Surface style selector (Soft, Typewriter, Glass, Flat)
│   └── Haptic profile selector (System, Soft, Precise, Crisp, Strong)
│
├── PrivacyVaultScreen
│   ├── Secure Typing Mode policy inspector
│   ├── Private / Incognito Mode toggle
│   ├── Encrypted clipboard history retention rules
│   ├── Atomic "Clear All Personal Data" action
│   └── User-consented diagnostic report preview
│
└── AdvancedScreen
    ├── Baseline Profile & benchmark status
    ├── Developer debug logs
    └── Open-source licenses & version info
```

#### 3.7.1 Modern Android Standards (API 35+ & M3 Expressive)

- **Edge-to-Edge by Default**: Fully transparent system bars with `WindowInsets` handling (status bar, navigation bar, display cutouts, and IME insets).
- **Predictive Back Navigation**: Integrated with Navigation Compose and `PredictiveBackHandler` for smooth cross-screen swipe previews.
- **Material You Dynamic Color Integration**: Wallpaper-based palettes adapt dynamically. Keyboard typing surfaces remain neutral and calm (tonal container surfaces), while accent colors highlight primary action keys and active suggestions.
- **Baseline Profiles & Macrobenchmark**: Pre-compiled Ahead-of-Time (AOT) profiles optimize cold start, theme switches, and layout navigation to maintain 60/120fps.
- **Jank Tracking with `JankStats` & Perfetto**: Automated frame latency tracking classifies dropped frames and correlates them with IME/Settings state.

---


## 4. Threading Model

```
┌─────────────────────────────────────────────────────────┐
│                    MAIN / UI THREAD                      │
│                                                          │
│  Touch events → TouchEngine → KeyRenderer → draw()       │
│  InputConnection.commitText()                            │
│  Suggestion bar update (when data ready)                 │
│  Animation frames                                        │
│                                                          │
│  RULE: No disk I/O, no network, no ML inference          │
│        Max continuous work: 8ms per frame                │
└─────────────────────────────────────────────────────────┘
                         │
                         │  Dispatchers.Default
                         ▼
┌─────────────────────────────────────────────────────────┐
│                 COMPUTATION THREADS                       │
│                 (Coroutine pool)                          │
│                                                          │
│  PredictionEngine.predict()                              │
│  SpellEngine.check()                                     │
│  GrammarEngine.analyze()                                 │
│  AutocorrectEngine.evaluate()                            │
│  LanguageDetector.detect()                               │
│  TransliterationEngine.convert()                         │
│  GestureEngine.recognize() (for complex gestures)        │
│  LayoutEngine.calculate() (for layout changes)           │
│                                                          │
│  RULE: CPU-bound work only, no disk I/O                  │
└─────────────────────────────────────────────────────────┘
                         │
                         │  Dispatchers.IO
                         ▼
┌─────────────────────────────────────────────────────────┐
│                    IO THREADS                             │
│                    (Coroutine pool)                       │
│                                                          │
│  Dictionary database queries                             │
│  Model file loading                                      │
│  Layout file reading                                     │
│  PersonalizationEngine.persist()                         │
│  Settings read/write                                     │
│  Clipboard database operations                           │
│  Diagnostic log writing                                  │
│                                                          │
│  RULE: Disk and database operations only                 │
└─────────────────────────────────────────────────────────┘
                         │
                         │  Single-thread executor
                         ▼
┌─────────────────────────────────────────────────────────┐
│                ML INFERENCE THREAD                       │
│                (Dedicated single thread)                  │
│                                                          │
│  ONNX Runtime / TFLite inference                         │
│  Model loading and initialization                        │
│  Handwriting recognition inference                       │
│                                                          │
│  RULE: One inference at a time, cancellable              │
│        Previous inference cancelled on new request        │
└─────────────────────────────────────────────────────────┘
```

---

## 5. Dependency Graph

```
                    ┌──────────────┐
                    │  InputSession │
                    └──────┬───────┘
                           │
              ┌────────────┼────────────┐
              │            │            │
              ▼            ▼            ▼
        ┌──────────┐ ┌──────────┐ ┌──────────────┐
        │TouchEngine│ │KeyRenderer│ │InputConnection│
        └────┬─────┘ └────┬─────┘ │   Adapter     │
             │            │       └──────┬─────────┘
             ▼            │              │
        ┌──────────┐      │              │
        │Gesture   │      │              │
        │Engine    │      │              │
        └────┬─────┘      │              │
             │            │              │
             ▼            ▼              ▼
        ┌────────────────────────────────────┐
        │         CompositionEngine          │
        └──────────────┬─────────────────────┘
                       │
          ┌────────────┼────────────────┐
          │            │                │
          ▼            ▼                ▼
    ┌───────────┐ ┌──────────┐  ┌─────────────┐
    │SpellEngine│ │Prediction│  │Autocorrect  │
    └───────────┘ │Engine    │  │Engine       │
                  └──────────┘  └─────────────┘
                       │
                       ▼
              ┌──────────────────┐
              │Personalization   │
              │Engine            │
              └────────┬─────────┘
                       │
                       ▼
              ┌──────────────────┐
              │ LocalDataVault   │
              │ (Encrypted DB)   │
              └──────────────────┘
```

---

## 6. Module Boundary Rules

| From Module          | Can Access                                      | Cannot Access / Dependencies                       |
|----------------------|-------------------------------------------------|----------------------------------------------------|
| `:ime`               | `:layout-engine`, `:touch-engine`, `:gesture-engine`, `:input-engine`, `:prediction-engine`, `:language-engine`, `:personalization`, `:privacy-engine`, `:clipboard`, `:core-model`, `:common-ui` | Network, `:app-settings` UI components            |
| `:touch-engine`      | `:core-model`                                   | Storage, network, prediction, UI renderers         |
| `:gesture-engine`    | `:core-model`                                   | Storage, network, prediction, InputConnection      |
| `:layout-engine`     | `:core-model`                                   | Network, UI thread rendering, InputConnection     |
| `:input-engine`      | `:core-model`                                   | Network, storage, settings UI                      |
| `:prediction-engine` | `:storage`, `:core-model`                       | Network, UI thread, InputConnection, IME views     |
| `:language-engine`   | `:storage`, `:core-model`                       | Network, UI thread, InputConnection                |
| `:personalization`   | `:storage`, `:core-model`                       | Network, UI thread, InputConnection                |
| `:privacy-engine`    | `:core-model`                                   | Network (strictly offline by design)               |
| `:clipboard`         | `:storage`, `:privacy-engine`, `:core-model`     | Network, untrusted third-party apps                |
| `:storage`           | `:core-model`                                   | Network, UI views                                  |
| `:diagnostics`       | `:privacy-engine`, `:core-model`                | Raw typed text, clipboard buffers, un-sanitized PII|
| `:app-settings`      | `:storage`, `:layout-engine`, `:diagnostics`, `:core-model`, `:common-ui` | Live `InputConnection`, raw keystroke streams     |
| `:common-ui`         | `:core-model`                                   | Network, engines                                   |

---

## 7. Build Module Structure

```
aeris/
├── app-settings/           ← Settings Application & UI (Compose, :settings process)
├── ime/                    ← InputMethodService, SessionController, Custom Views (:ime process)
├── core-model/             ← Common immutable data models, interfaces, error types
├── layout-engine/          ← Layout schema, validation, parser, resolvers, EmergencyLayout
├── touch-engine/           ← Touch target calculations, hit-testing, adaptive expansion
├── gesture-engine/         ← Swipe, flick, long-press, cursor navigation
├── input-engine/           ← CompositionEngine, combining characters, input adapters
├── prediction-engine/      ← Async local ML prediction, n-gram fallback, ONNX runtime
├── language-engine/        ← LanguagePack contracts, dictionaries, spell, transliteration
├── personalization/        ← Local learning, user frequency models, adaptive weights
├── privacy-engine/         ← SensitiveFieldDetector, SecureTypingMode, EffectiveSettingsResolver
├── clipboard/              ← Encrypted local clipboard manager & history
├── storage/                ← LocalDataVault (Keystore + SQLCipher Room DB, Proto DataStore)
├── diagnostics/            ← TelemetrySanitizer, anonymous crash reports, user consent gate
└── common-ui/              ← Shared design tokens, colors, custom Canvas draw helpers
```

---

## 8. Key Interfaces Summary

| Interface               | Purpose                                    | Implementations                    |
|--------------------------|--------------------------------------------|------------------------------------|
| `TypingEngine<I, O>`    | Common async engine contract               | All intelligence engines           |
| `InputMethod`            | Input method abstraction                   | QWERTY, Glide, Voice, etc.         |
| `LayoutSchema`           | Parsed layout definition                   | All keyboard layouts               |
| `LanguagePack`           | Language-specific providers                | One per supported language          |
| `DictionaryProvider`     | Dictionary data access                     | SystemDict, UserDict               |
| `PredictionProvider`     | Prediction model abstraction               | Transformer, NGram, Hybrid         |
| `SpellProvider`          | Spell check abstraction                    | DictionarySpell, ModelSpell        |
| `ToolProvider`           | Toolbar tool abstraction                   | Clipboard, Emoji, GIF, etc.        |
| `ThemeProvider`          | Theme data access                          | StaticTheme, DynamicColor          |

---

## Document References

| Document                        | Relationship                                              |
|----------------------------------|-----------------------------------------------------------|
| Reference Design Architecture    | This spec derives from and must conform to the RDA         |
| Security & Privacy Specification | Details the Privacy Layer and threat model                  |
| API & Interface Specification    | Full API documentation for all interfaces listed here       |
| Data & Storage Specification     | Details the Local Storage architecture                      |
| Test & QA Specification          | Test plans for all components and performance contracts     |

---

*This document defines the implementation structure for Aeris Keyboard. All component implementations must conform to both this specification and the governing [Reference Design Architecture](./02-reference-design-architecture.md).*
