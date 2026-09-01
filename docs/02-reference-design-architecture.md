# 02 — Reference Design Architecture

> **Aeris Keyboard — Reference Design Architecture (RDA)**
> Version 0.1 · 2026-08-31

---

## 1. Purpose

This document establishes the governing architectural principles, design rules, and system boundaries for Aeris Keyboard. Every technical decision, component design, and implementation choice **MUST** conform to this RDA.

The RDA is intentionally higher-level than the Architecture Specification. It defines **what rules the system must obey**, not how individual components are built. The Architecture Specification derives from this document.

> [!IMPORTANT]
> No component, feature, or optimization may violate an RDA principle without a formal Architecture Decision Record (ADR) documenting the exception, its rationale, and its mitigation.

---

## 2. Product Identity

**Aeris Keyboard** is a privacy-first Android keyboard that blends industrial precision with calm fluidity to deliver a focused, expressive, and completely private typing experience.

### Core Promise
```
Calm. Precise. Private.
```

### Design Pillars

| Pillar        | Meaning                                                               |
|---------------|-----------------------------------------------------------------------|
| **Calm**      | Subtle transitions, adaptive feedback, flow-state typing              |
| **Precise**   | Every key responds with accuracy and intention                        |
| **Private**   | Powerful typing that respects your space and your data                |

---

## 3. Governing Principles

These ten principles are **non-negotiable**. They define what Aeris is at the architectural level.

---

### Principle 1 — Every Key Must Work Instantly (Typing Path Isolation)

```
[Finger Down] ──► TouchTargetEngine ──► Pressed Visual (96-98%) ──► Semantic Haptic ──► Character Code ──► InputConnection.commitText()
                                                                                                                │
                                                                                        (Asynchronous Fork)     │
                                                                                        ┌───────────────────────┘
                                                                                        ▼
                                                                                Background Intelligence Engines
                                                                                ├── Async prediction (Trie / N-Gram)
                                                                                ├── Async spell & autocorrect
                                                                                └── Local learning buffer
```

- **Core Invariant**: Every key must work instantly even if prediction, storage, AI, diagnostics, and network are completely unavailable or hung.
- **Ultra-Short Execution Path**: Keystroke execution path strictly contains **NO Room queries, NO DataStore reads, NO network calls, NO JSON parsing, NO language-model inference, and NO thread context-switching**.
- **Single-Surface Canvas Architecture**: The keyboard surface is rendered via a **single custom `View`** (Hardware Canvas / `RenderNode`), eliminating the allocation and layout overhead of 30–50 individual Android Button views.
- **Zero Allocations on Keystroke Loop**: Paint objects, Path objects, polygons, and matrix transformations are pre-allocated at layout compilation time.
- **Memory-Resident Active Language**: Active layout, dictionary trie, and n-gram weights reside entirely in RAM.
- **Semantic Platform Haptics**: Uses standard `View.performHapticFeedback()` with semantic constants (`KEYBOARD_TAP`, `LONG_PRESS`).
- **Maximum key-to-screen latency**: **≤ 20ms** on target devices.

**Test**: Disable all prediction, ML models, storage, and network modules. The keyboard must boot and type with full speed and zero latency degradation.

---

### Principle 2 — Core Keyboard Operation Must Work Offline

```
AERIS CORE (no network required)
├── Key input and rendering
├── Character composition
├── Autocorrect (local dictionary)
├── Prediction (local model)
├── Clipboard (local storage)
├── All keyboard layouts
├── Emoji and symbol input
├── Haptic and audio feedback
└── Settings and customization
```

- Aeris **does not request the `INTERNET` permission** by default.
- The core keyboard binary must be fully operational with zero network connectivity.
- Language packs, model updates, and optional features that require network access are handled by a separate, isolated module that is **not loaded** unless explicitly enabled by the user.

**Test**: Install Aeris on an airplane-mode device. Every core feature must work.

---

### Principle 3 — Typed Content Remains On-Device

```
KEY PRESS
   │
   ▼
Touch Engine
   │
   ├──────────────► Android InputConnection
   │                    │
   │                    ▼
   │                 Target App
   │
   ▼
Local Prediction Engine
   │
   ▼
Local Personalization
   │
   ▼
Encrypted Local Storage


                    INTERNET
                       ✕
                       ✕
                       ✕
                 Typed content
                 never crosses
                  this boundary
```

- **No keystroke, word, sentence, or clipboard content** is ever transmitted off-device.
- Learned words, personal dictionary entries, typing patterns, and personalization data are stored in encrypted local storage.
- This principle applies unconditionally — there is no "opt-in to cloud sync" for typed content.

**Test**: Capture all network traffic during a typing session. Zero packets containing typed content must be observed.

---

### Principle 4 — Network-Enabled Features Stay Isolated from the IME Core

```
┌─────────────────────────────────────┐
│         AERIS IME CORE              │
│   (no INTERNET permission)          │
│                                     │
│   Input → Compose → Render → Commit │
│   Predict → Correct → Learn         │
│                                     │
│         NO NETWORK ACCESS           │
└─────────────────────────────────────┘
              │
              │  Local IPC only
              │  (content-sanitized)
              ▼
┌─────────────────────────────────────┐
│     OPTIONAL NETWORK MODULE         │
│   (separate process, sandboxed)     │
│                                     │
│   • Translation service             │
│   • GIF search                      │
│   • Voice recognition (if cloud)    │
│   • Model/pack updates              │
│   • Anonymous diagnostics           │
│                                     │
│   NEVER receives raw typed text     │
└─────────────────────────────────────┘
```

- Network-capable features run in a **separate Android process** with its own permission scope.
- The IME core process **never** holds the `INTERNET` permission.
- Communication between core and network module uses sanitized, content-free IPC.
- If the network module is disabled or uninstalled, the core keyboard is unaffected.

**Test**: Remove the network module entirely. The keyboard must continue operating without errors.

---

### Principle 5 — UI Thread Handles Immediate Key Response Only

```
UI THREAD                          BACKGROUND THREADS
──────────                         ──────────────────
Touch event received               
Key visual feedback (< 1ms)        
Character committed to             
  InputConnection                  
Suggestion bar updated             
  (if predictions ready)           
                                   Prediction engine processes input
                                   Grammar engine analyzes sentence
                                   Spell check validates word
                                   Personalization updates model
                                   Dictionary lookup completes
                                   Layout metrics recalculated
```

- The UI thread performs: touch decoding, key rendering, haptic/audio feedback, and InputConnection commits.
- **Everything else** runs on background threads or coroutines.
- No database read, ML inference, dictionary lookup, or file I/O occurs on the UI thread.
- Suggestion bar updates are opportunistic — display predictions only when they're already computed.

**Test**: Enable Android strict mode. Zero disk or network violations on the UI thread.

---

### Principle 6 — Prediction, Grammar, and Learning Run Asynchronously

```
Keystroke ──► Immediate commit
                  │
                  ├──► PredictionEngine.predict()     ──► Suggestions ready
                  ├──► GrammarEngine.check()           ──► Corrections ready  
                  ├──► SpellEngine.validate()          ──► Validation ready
                  └──► PersonalizationEngine.learn()   ──► Model updated

All async. All cancellable. All timeout-bounded.
```

- Every intelligence engine exposes a **suspending/async** interface.
- Every async operation has a **timeout** — if it doesn't complete in time, the keyboard continues without it.
- All operations are **cancellable** — a new keystroke cancels the previous prediction request.
- The user never sees a loading spinner, progress bar, or "thinking" indicator for typing intelligence.

**Engine Contract**:
```
interface TypingEngine<Input, Output> {
    suspend fun process(input: Input): Output
    fun cancel()
    val timeoutMs: Long
    val isReady: Boolean
}
```

---

### Principle 7 — Every Language Uses the Same Engine Interfaces

```
LanguagePack
├── locale: Locale
├── dictionary: DictionaryProvider
├── spellChecker: SpellProvider  
├── predictor: PredictionProvider
├── autocorrect: AutocorrectRules
├── transliterator: TransliterationProvider?
├── layoutOverrides: LayoutOverrides?
└── metadata: LanguageMetadata
```

- Adding a new language means implementing the `LanguagePack` interface — nothing else.
- The core engines (prediction, spell check, autocorrect, grammar) accept any `LanguagePack` via dependency injection.
- Language-specific behavior (e.g., Hindi transliteration, Japanese IME composition) is handled by optional providers in the pack, not by hardcoded branching in core engines.
- Mixed-language typing uses a `LanguageDetector` that switches active packs automatically.

**Test**: Add a test language pack with mock providers. The entire keyboard must work without modifying any core engine.

---

### Principle 8 — Every Keyboard Layout Uses One Common Layout Schema

```json
{
  "$schema": "aeris-layout",
  "schemaVersion": 1,
  "layoutId": "xperia_compact_en",
  "layoutName": "Xperia Compact",
  "language": "en_US",
  "layoutCategory": "compact",
  "geometry": {
    "keyWidth": 1.0,
    "keyHeightDp": 44,
    "horizontalSpacingDp": 2,
    "verticalSpacingDp": 3,
    "cornerRadiusDp": 8,
    "touchTargetSizeDp": 52,
    "visibleKeySizeDp": 40,
    "adaptiveTouchExpansion": true
  },
  "keyMap": { "...": "..." },
  "bottomRow": { "...": "..." },
  "gestures": { "...": "..." },
  "feedback": { "...": "..." },
  "appearance": { "...": "..." },
  "smartTyping": { "...": "..." }
}
```

- **Every** layout — QWERTY, Xperia Compact, Typewriter, BlackBerry Dense, Phonepad, and user-created layouts — is defined by the same versioned schema.
- **Strict Pipeline**: Layout processing follows an immutable 8-stage architectural pipeline:
  ```
  LayoutDefinition → LayoutValidator → LayoutResolver → LanguageBindingResolver
         → LayoutRenderer → TouchTargetEngine → GestureEngine → InputConnection
  ```
- **Strict Separation of Concerns**: Five independent data channels must never be conflated:
  ```
  Visual geometry ≠ Touch geometry ≠ Character mapping ≠ Gesture mapping ≠ Smart typing policy
  ```
- **Five Mandatory Layout Invariants**:
  ```text
  LAYOUT-INV-01: Rendering failure must never prevent text input.
  LAYOUT-INV-02: A custom layout must never execute code.
  LAYOUT-INV-03: Layout switching must not recreate the entire IME session unless platform state requires it.
  LAYOUT-INV-04: Prediction state must survive compatible layout changes within the same language/session.
  LAYOUT-INV-05: Secure Typing Mode overrides every per-layout smart-typing preference.
  ```
- **Accessibility Floor**: Visible key may be < 48dp, but effective touch target must target **≥ 48dp × 48dp** (absolute hard floor: **40dp × 40dp**, dead zones not permitted).
- **Safe Fallback Guarantee**: If a custom layout fails to load or parse, Aeris must fall back instantly (≤ 1 frame) to the language's default preset, down to compiled-in `EmergencyLayout` (zero file I/O, compiled constants), with non-blocking user notification.
- **Untrusted Import Security**: All imported layouts are treated as untrusted data (max 256 KB, max depth 10, strict 4-stage validation, zero executable code or path traversal allowed).
- Layout switching is a schema swap, not a code path change.
- Custom user layouts use the same schema and the same rendering pipeline.

**Tests**: 
1. **Import Test**: Create a layout JSON by hand. Import it. The keyboard must render and function correctly without any code changes.
2. **Recovery Test**: Inject malformed JSON or out-of-bounds parameters into an active layout. The keyboard must immediately recover using the fallback preset without crashing or stalling keystroke rendering.
3. **Total Persistent-State Corruption Test**:
   ```text
   Given:
   - custom layout store corrupted
   - language binding store corrupted
   - user settings unavailable
   - language pack unavailable
   
   When:
   IME starts
   
   Then:
   EmergencyLayout becomes usable immediately without blocking input or crashing.
   ```

---

### Principle 9 — Sensitive Fields Automatically Enter Secure Typing Mode

```
App presents input field
         │
         ▼
SensitiveFieldDetector
         │
         ├── inputType == PASSWORD           → Secure Mode ON
         ├── inputType == CREDIT_CARD        → Secure Mode ON
         ├── imeOptions contain PRIVATE      → Secure Mode ON
         ├── packageName in sensitive list   → Secure Mode ON
         ├── contentDescription matches      → Secure Mode ON
         │
         ▼
    SECURE TYPING MODE
    ├── Predictions disabled
    ├── Autocorrect disabled  
    ├── Learning disabled
    ├── Clipboard capture disabled
    ├── Suggestion bar hidden
    ├── Visual indicator shown (lock icon)
    └── No text stored anywhere
```

- Secure Typing Mode is **automatic** — the user does not need to enable it manually.
- Detection is based on Android `InputType` flags, `ImeOptions`, package name heuristics, and field content descriptors.
- In Secure Typing Mode, the keyboard becomes a pure input device — no intelligence, no memory.
- Users can also manually toggle Secure Typing Mode at any time.
- The visual indicator (lock icon) must be **always visible** when Secure Typing Mode is active.

**Test**: Open a banking app's password field. Verify: no predictions, no learning, lock icon visible.

---

### Principle 10 — No Component Gets More Android Permissions Than It Needs

```
AERIS IME CORE
├── INPUT_METHOD_SERVICE          (required for IME)
├── VIBRATE                       (haptic feedback)
├── FOREGROUND_SERVICE            (if needed for voice)
└── Nothing else

OPTIONAL NETWORK MODULE (separate process)
├── INTERNET                      (translation, GIF, updates)
├── RECORD_AUDIO                  (voice typing, if enabled)
└── Nothing else

NEVER REQUESTED
├── READ_CONTACTS                 ✕
├── READ_CALL_LOG                 ✕
├── ACCESS_FINE_LOCATION          ✕
├── CAMERA                        ✕
├── READ_EXTERNAL_STORAGE         ✕  (use scoped storage)
├── WRITE_EXTERNAL_STORAGE        ✕  (use scoped storage)
└── Any permission not explicitly listed  ✕
```

- The IME core requests the **absolute minimum** permissions.
- Each module declares only the permissions it genuinely requires.
- Permission declarations are reviewed in every release as part of the security checklist.
- The app's Play Store listing must show a minimal permission footprint.

**Test**: Decompile the release APK. Verify the manifest contains only the declared permissions.

---

## 4. System Boundaries

### 4.1 Process Architecture

```
┌──────────────────────────────────────────────┐
│              ANDROID OS                       │
│                                               │
│  ┌───────────────────────────────────────┐    │
│  │     AERIS IME PROCESS                 │    │
│  │     (no INTERNET permission)          │    │
│  │                                       │    │
│  │  InputMethodService                   │    │
│  │  ├── KeyRenderer                      │    │
│  │  ├── TouchEngine                      │    │
│  │  ├── GestureEngine                    │    │
│  │  ├── CompositionEngine                │    │
│  │  ├── InputConnectionAdapter           │    │
│  │  ├── PredictionEngine                 │    │
│  │  ├── SpellEngine                      │    │
│  │  ├── AutocorrectEngine                │    │
│  │  ├── GrammarEngine                    │    │
│  │  ├── PersonalizationEngine            │    │
│  │  ├── ClipboardManager                 │    │
│  │  └── LayoutEngine                     │    │
│  └───────────────────────────────────────┘    │
│                    │                          │
│                    │ ContentProvider / AIDL    │
│                    │ (sanitized, no raw text)  │
│                    ▼                          │
│  ┌───────────────────────────────────────┐    │
│  │     AERIS SETTINGS PROCESS            │    │
│  │     (optional INTERNET permission)    │    │
│  │                                       │    │
│  │  Settings UI                          │    │
│  │  ├── Language Manager                 │    │
│  │  ├── Layout Editor                    │    │
│  │  ├── Theme Manager                    │    │
│  │  ├── Translation Service              │    │
│  │  ├── GIF Service                      │    │
│  │  ├── Update Manager                   │    │
│  │  └── Diagnostics Reporter             │    │
│  └───────────────────────────────────────┘    │
│                                               │
└──────────────────────────────────────────────┘
```

### 4.2 Data Boundaries

| Data Type                 | Stored?  | Where?                    | Encrypted? | Leaves Device? |
|---------------------------|----------|---------------------------|------------|-----------------|
| Keystrokes                | No       | Transient memory only     | N/A        | Never           |
| Learned words             | Yes      | Local DB                  | Yes (AES)  | Never           |
| Personal dictionary       | Yes      | Local DB                  | Yes (AES)  | Never           |
| Typing patterns           | Yes      | Local model file          | Yes        | Never           |
| Clipboard history         | Yes      | Encrypted local cache     | Yes (AES)  | Never           |
| User settings             | Yes      | SharedPreferences / Proto | No*        | Backup only**   |
| Custom layouts             | Yes      | Local JSON files          | No         | Export only***  |
| Crash diagnostics         | Optional | Sanitized report          | TLS        | User consent    |

### 4.3 Layout System Boundaries

```
┌─────────────────────────────────────────────────────────────┐
│                    LAYOUT SUBSYSTEM                          │
│                                                             │
│  [Untrusted Layout JSON / Export File / Preset]             │
│                         │                                   │
│                         ▼                                   │
│              ┌──────────────────────┐                       │
│              │   LayoutValidator    │                       │
│              │ (4 stages, max 256KB)│                       │
│              └──────────┬───────────┘                       │
│                         │ Valid                            │
│                         ▼                                   │
│              ┌──────────────────────┐                       │
│              │    LayoutResolver    │                       │
│              │ (Per-session context)│                       │
│              └──────────┬───────────┘                       │
│                         │                                   │
│                         ▼                                   │
│              ┌──────────────────────┐                       │
│              │ LanguageBinding      │ ◄─── Language switch   │
│              │ Resolver             │      auto-binding     │
│              └──────────┬───────────┘                       │
│                         │                                   │
│       ┌─────────────────┴─────────────────┐                 │
│       │ (Separate data channels)          │                 │
│       ▼                                   ▼                 │
│ ┌───────────────┐                  ┌───────────────┐        │
│ │LayoutRenderer │ (UI Thread)      │TouchTarget    │(Math)  │
│ │(Visual geometry                  │Engine         │        │
│ │ & key draw)   │                  │(Touch target  │        │
│ └───────┬───────┘                  │ & expansion)  │        │
│         │                          └───────┬───────┘        │
│         │                                  │                │
│         ▼                                  ▼                │
│    Screen Draw                      Touch Hit Result        │
│                                            │                │
│                                            ▼                │
│                                     GestureEngine           │
│                                            │                │
│                                            ▼                │
│                                    InputConnection          │
└─────────────────────────────────────────────────────────────┘
```

**Layout Boundary Invariants**:
1. **Zero Execution**: Layout JSON is purely declarative data; no executable scripts, intents, or arbitrary file system paths are permitted.
2. **Independent Channels**: Visual geometry, touch geometry, character mapping, gesture mapping, and smart typing policy operate over distinct schema objects. Changing one never implicitly alters another.
3. **Fail-Safe Operation**: A corrupt, invalid, or oversized layout file must never crash the IME or delay a keystroke; the resolver must instantly fall back to the language's built-in preset or emergency compiled QWERTY.
4. **Accessibility Target Floor**: The touch target engine must enforce an effective hit-testing boundary of at least **40dp × 40dp** (and continuous coverage without gaps), regardless of compact visual scaling.

### 4.4 Effective Settings Resolution Hierarchy

When determining the active runtime behavior (e.g., whether predictions, learning, clipboard, or autocorrect are enabled), Aeris enforces a deterministic 7-layer resolution hierarchy.

```
EFFECTIVE SETTINGS RESOLVER

Level 1: Built-in safe defaults
           │
           ▼
Level 2: Global user settings
           │
           ▼
Level 3: Language profile
           │
           ▼
Level 4: Layout profile (e.g., Work Layout, Coding Layout)
           │
           ▼
Level 5: App / session overrides (e.g., Incognito Mode)
           │
           ▼
Level 6: Input-field constraints (e.g., TYPE_TEXT_VARIATION_PASSWORD)
           │
           ▼
Level 7: Secure Typing policy (SensitiveFieldDetector)
           │
           ▼
FINAL EFFECTIVE CONFIGURATION
(Highest security constraint unconditionally wins)
```

**Security Invariant**:
- A lower layer (e.g., Layout Profile setting `predictions = true`) **can never override** a higher-security constraint from an upper layer (e.g., Level 6/7 password field enforcing `predictions = false`).
- Security rules are unidirectional filters: they may **restrict** capabilities, never expand them beyond what the field or privacy policy permits.

---

## 5. Diagnostic Data Flow

For optional crash and diagnostic reporting, Aeris enforces a strict sanitization pipeline:

```
Crash / Diagnostic Event
         │
         ▼
Diagnostic Collector
         │
         ▼
Sanitizer
   ├── Remove all text content
   ├── Remove clipboard data
   ├── Remove dictionary entries
   ├── Remove personal identifiers
   ├── Remove typing patterns
   └── Remove field content
         │
         ▼
Previewable Anonymous Report
   (user can inspect every field)
         │
         ▼
User Consent Gate
   ├── DENY  → Report deleted, nothing sent
   └── ALLOW → Report transmitted
         │
         ▼
Telemetry Endpoint (TLS)
   └── Contains ONLY:
       ├── Device model
       ├── Android version
       ├── Aeris version
       ├── Stack trace (no text)
       ├── Performance metrics
       └── Feature usage counts
```

> [!CAUTION]
> The sanitizer is a **security-critical** component. It must be formally reviewed and tested for every release. Any bypass or weakening of the sanitizer requires an ADR with security team sign-off.

---

## 6. Performance Contracts

| Metric                            | Target          | Measurement Method                 |
|-----------------------------------|-----------------|------------------------------------|
| Key-to-screen latency             | ≤ 20ms          | Systrace, frame timing             |
| Prediction availability           | ≤ 50ms          | From keystroke to suggestion ready  |
| Keyboard open (cold)              | ≤ 200ms         | From IME bind to first frame        |
| Keyboard open (warm)              | ≤ 80ms          | From view attach to first frame     |
| Memory footprint (idle)           | ≤ 40MB          | Android Profiler                    |
| Memory footprint (active)         | ≤ 80MB          | Android Profiler                    |
| APK size (core)                   | ≤ 15MB          | Release APK                         |
| Language pack size (each)         | ≤ 5MB           | Downloaded pack file                |
| Battery impact (active typing)    | ≤ 3% per hour   | Battery historian                   |
| Startup to first key (cold)       | ≤ 300ms         | End-to-end user perception          |

---

## 7. Architectural Constraints

### 7.1 Technology Constraints

| Constraint                     | Rule                                                      |
|--------------------------------|-----------------------------------------------------------|
| Language                       | Kotlin (primary)                                          |
| UI Framework (IME)             | Optimized custom Android Views / ViewGroup (Hardware Canvas)|
| UI Framework (Settings)        | Jetpack Compose                                           |
| Concurrency                    | Kotlin Coroutines + Flow                                  |
| Minimum API                    | Android 8.0 (API 26)                                      |
| Target API                     | Latest stable Android release                             |
| Build System                   | Gradle with Kotlin DSL (KTS)                              |
| ML Runtime                     | LiteRT (TensorFlow Lite) / ONNX Runtime Mobile (local only)|
| Database                       | Room with SQLCipher encryption (AES-256)                  |
| Preferences                    | Proto DataStore                                           |
| Serialization                  | Kotlinx Serialization                                     |
| IPC                            | Signature-protected ContentProvider / AIDL (no raw text)  |
| Dependency Injection           | Hilt                                                      |
| Testing                        | JUnit 5 + Robolectric + Espresso instrumentation          |

### 7.2 Design Constraints

| Constraint                     | Rule                                                      |
|--------------------------------|-----------------------------------------------------------|
| No Flutter/React Native        | IME requires native Android view lifecycle                |
| No cloud-dependent features    | Core must work without any network call                   |
| No WebView in IME              | Performance and security risk                             |
| No third-party analytics SDKs  | Privacy violation                                         |
| No ads, ever                   | Product principle                                         |
| No social/login integration    | No user accounts required                                 |

---

## 8. Extension Points

The architecture allows controlled extension through these defined points:

| Extension Point     | Mechanism                    | Example                                    |
|---------------------|------------------------------|---------------------------------------------|
| Language Packs      | `LanguagePack` interface     | Adding Marathi, Tamil, Japanese             |
| Keyboard Layouts    | Layout JSON schema           | Xperia Compact, user custom layouts         |
| Themes              | Theme JSON schema            | Dynamic Color, custom themes                |
| Input Methods       | `InputMethod` interface      | Glide typing, handwriting recognition       |
| Tools               | `ToolProvider` interface     | Clipboard, emoji, GIF, translation          |
| Prediction Models   | `PredictionProvider`         | Swapping transformer for n-gram             |

---

## 9. Compliance Checklist

Before any release, the following RDA compliance checks must pass:

- [ ] All 10 principles verified with their defined tests
- [ ] Permission manifest reviewed — no unauthorized permissions
- [ ] Network traffic capture — zero typed content transmitted
- [ ] Secure Typing Mode — activates correctly for all sensitive field types
- [ ] Sanitizer — no personal data in diagnostic reports
- [ ] Performance contracts — all metrics within targets
- [ ] Offline test — complete functionality without network
- [ ] Strict mode — zero violations on UI thread
- [ ] Language pack isolation — new pack requires zero core changes
- [ ] Layout schema compliance — all layouts use common schema with `schemaVersion`
- [ ] Layout validation & security — 4-stage validation rejects malformed/executable files
- [ ] Safe fallback verification — corrupt layouts failover to default preset/emergency QWERTY without blocking
- [ ] Accessibility floor — touch targets ≥ 40dp × 40dp verified across all custom geometries

---

## Document References

| Document                             | Relationship                                                    |
|--------------------------------------|-----------------------------------------------------------------|
| [Architecture Specification (03)](./03-architecture-specification.md) | Derives from this RDA; details component implementations         |
| [Security & Privacy Spec (04)](./04-security-privacy-specification.md) | Expands Principles 3, 4, 9, 10 into threat models               |
| [Custom Layout System Spec (13)](./13-custom-layout-system-specification.md) | Formalizes Principle 8 into full layout taxonomy, editor & engine |
| [Data & Storage Spec (07)](./07-data-storage-specification.md) | Details storage schemas, encryption, and persistence             |
| [ADRs (10)](./10-architecture-decision-records.md) | Documents any exceptions or deviations from RDA principles       |
| [Test & QA Specification (09)](./09-test-qa-specification.md) | Implements the test criteria defined in each principle            |

---

*This document is the architectural source of truth for Aeris Keyboard. All other technical documents must be consistent with these principles.*
