# 11 — Development Roadmap

> **Aeris Keyboard — Development Roadmap**
> Version 0.1 · 2026-08-31

---

## 1. Phasing & Milestone Strategy

Development follows the RDA principle: **fix the core IME, privacy, local-AI, layout, and data boundaries before coding individual features.**

```
ROADMAP MILESTONES
│
├── Milestone 1: Foundation & Project Skeleton (Weeks 1-4)
│   └── Android IME lifecycle, compiled EmergencyLayout, key commit, zero AI
│
├── Milestone 2: Layout Pipeline Implementation (Weeks 5-8)
│   └── 8-stage pipeline, validation, touch target expansion, custom layout import
│
├── Milestone 3: Performance Baseline & Verification (Weeks 9-10)
│   └── Latency measurement, frame timing, memory profiling, touch responsiveness
│
├── Milestone 4: V1 Typing Intelligence & Languages (Weeks 11-18)
│   └── Autocorrect, local predictions, Hindi/Gujarati/Punjabi transliteration
│
├── Milestone 5: Settings, Privacy Vault & Tools (Weeks 19-24)
│   └── Encrypted clipboard, layout editor UI, privacy controls, sanitization
│
└── Milestone 6: Polish, Dogfood & Alpha Release (Weeks 25-28)
    └── Accessibility validation, multi-device matrix, security audit, internal launch
```

---

## 2. Milestone 1 — Foundation & Project Skeleton (Weeks 1-4)

**Goal**: Establish the 13-module Gradle project, process isolation, and a barebones IME that boots, displays compiled `EmergencyLayout`, and types text without crashes.

```
MILESTONE 1 VERIFICATION PATH
Android app launches
        ↓
Aeris can be enabled as system IME
        ↓
Keyboard window appears
        ↓
Emergency QWERTY renders (compiled constants, zero I/O)
        ↓
Key press commits text via InputConnection
        ↓
Backspace, Enter, Shift work reliably
        ↓
Session lifecycle & rotation handle cleanly
```

### Deliverables by Module

| Week | Deliverable | Module |
|---|---|---|
| 1 | Multi-module Gradle KTS setup with 13 standardized modules | `:shared-models`, Root |
| 1 | CI/CD pipeline (detekt, ktlint, unit test runners) | Infrastructure |
| 2 | Two-process manifest configuration (`:ime` and `:settings`) | `:ime-core`, `:app-settings` |
| 2 | Scoped storage and Android Keystore master key integration | `:storage` |
| 3 | Compiled `EmergencyLayout` singleton object | `:layout-engine` |
| 3 | Custom hardware-accelerated Canvas `KeyRenderer` | `:ime-core` |
| 4 | Safe `InputConnectionAdapter` and character commit pipeline | `:ime-core` |
| 4 | Basic touch hit-testing and tap dispatch | `:touch-engine` |

### Exit Criteria
- [ ] Build compiles cleanly across all 13 modules
- [ ] `:ime` process verified to have zero network permissions in merged manifest
- [ ] Keyboard can be selected in Android system settings and opened in any text app
- [ ] Typing a full sentence, backspacing, and pressing enter works with `EmergencyLayout`
- [ ] Zero ANRs or StrictMode violations on the UI thread

---

## 3. Milestone 2 — Layout Pipeline Implementation (Weeks 5-8)

**Goal**: Implement the full 8-stage layout pipeline, 4-stage validation, decoupled touch target expansion, and language layout bindings.

```
LayoutDefinition (JSON / preset)
      ↓
LayoutValidator (4 stages, max 256KB)
      ↓
LayoutResolver
      ↓
LanguageBindingResolver
      ↓
LayoutRenderer (Visual geometry)
      ↓
TouchTargetEngine (Touch geometry & adaptive expansion)
      ↓
GestureEngine
      ↓
InputConnection
```

### Deliverables by Module

| Week | Deliverable | Module |
|---|---|---|
| 5 | JSON `LayoutParser` and 4-stage `LayoutValidator` | `:layout-engine` |
| 5 | Presets bundled: Standard QWERTY, Xperia Compact, Typewriter, One-Handed, 12-Key | `:layout-engine` |
| 6 | `TouchTargetEngine` with adaptive expansion (≥ 48dp target, 40dp floor) | `:touch-engine` |
| 6 | `GestureEngine` (long-press, symbol flick, spacebar swipe, backspace swipe) | `:gesture-engine` |
| 7 | `LanguageBindingResolver` with atomic deletion & conflict resolution | `:layout-engine` |
| 7 | Proto DataStore active layout & binding persistence | `:storage` |
| 8 | Layout import/export pipeline with untrusted data sanitization | `:layout-engine` |

### Exit Criteria
- [ ] All V1 presets render accurately in portrait and landscape
- [ ] Decoupled touch targets eliminate dead zones on compact layouts
- [ ] Custom layout import rejects invalid, oversized, or script-injected JSON
- [ ] Deleting a bound layout resets language binding to default without crashing
- [ ] `EmergencyLayout` failover verified via automated corruption tests

---

## 4. Milestone 3 — Performance Baseline & Hardening (Weeks 9-10)

**Goal**: Benchmark the bare keyboard before adding typing intelligence, guaranteeing latency and memory budgets are met.

### Metrics & Measurement

| Metric | Target Budget | Measurement Method |
|---|---|---|
| **Key-to-screen visual latency** | ≤ 20ms | Systrace / frame timing |
| **Key-down to text commit** | ≤ 20ms | InputConnection event timestamps |
| **Keyboard cold open** | ≤ 200ms | ActivityManager / IME bind logs |
| **Keyboard warm open** | ≤ 80ms | View attach to first draw |
| **Idle memory footprint** | ≤ 40MB | Android Profiler |
| **Active memory footprint** | ≤ 60MB | Android Profiler during continuous typing |
| **Frame render time** | ≤ 4ms per frame | Choreographer frame callback monitoring |
| **Layout switch latency** | ≤ 150ms | Schema swap animation timer |

### Exit Criteria
- [ ] All latency and frame time targets verified on low-spec reference device (API 26)
- [ ] Zero memory leaks detected after 1,000 layout switches and 10,000 keystrokes
- [ ] Screen rotation and split-screen transitions complete in ≤ 150ms without text loss

---

## 5. Milestone 4 — V1 Typing Intelligence & Languages (Weeks 11-18)

**Goal**: Implement async local prediction, autocorrect with undo, word learning, and Indian language transliteration.

### Deliverables by Module

| Week | Deliverable | Module |
|---|---|---|
| 11 | SQLCipher encrypted Room database setup for dictionary & learned data | `:storage` |
| 12 | `SpellEngine` & dictionary lookup provider (English system dictionary) | `:language-engine` |
| 13 | `AutocorrectEngine` with confidence threshold and backspace-undo | `:language-engine` |
| 14 | `PredictionEngine` with local N-Gram statistical model | `:prediction-engine` |
| 15 | `PersonalizationEngine` with frequency learning and batch write buffer | `:prediction-engine` |
| 16 | Hindi language pack (InScript, Remington, KrutiDev, Phonetic) | `:language-engine` |
| 17 | Gujarati & Punjabi language packs with phonetic transliteration | `:language-engine` |
| 18 | `CompositionEngine` for Devanagari & Gurmukhi combining characters | `:composition-engine` |

### Exit Criteria
- [ ] Suggestions appear in suggestion bar within ≤ 50ms of keystroke
- [ ] Autocorrect fixes typos; immediate backspace restores original typed string
- [ ] Learned words appear in predictions after 3 usages
- [ ] Hindi, Gujarati, and Punjabi phonetic typing converts Latin input accurately
- [ ] Intelligence engines run 100% on background coroutines with zero UI thread stalls

---

## 6. Milestone 5 — Settings, Privacy Vault & Tools (Weeks 19-24)

**Goal**: Build the Settings app, encrypted local clipboard manager, layout editor, and diagnostics sanitization pipeline.

### Deliverables by Module

| Week | Deliverable | Module |
|---|---|---|
| 19 | `SensitiveFieldDetector` & `SecureTypingMode` state management | `:privacy-engine` |
| 20 | `EffectiveSettingsResolver` (7-layer hierarchy, security overrides layout) | `:privacy-engine` |
| 21 | Encrypted `ClipboardEngine` (local DB, auto-expiry, password exclusion) | `:clipboard-engine` |
| 22 | `TelemetrySanitizer` pipeline and user preview consent gate | `:diagnostics` |
| 23 | Jetpack Compose Settings UI (Languages, Feel, Appearance, Privacy) | `:app-settings` |
| 24 | Visual Layout Editor in Settings (geometry sliders, bottom row profiles) | `:app-settings` |

### Exit Criteria
- [ ] Focusing on password fields automatically disables intelligence and displays lock icon
- [ ] Clipboard records non-sensitive copies, expires after configured timeout, and ignores passwords
- [ ] Settings changes apply to keyboard via ContentProvider IPC in ≤ 50ms
- [ ] "Clear All Personal Data" permanently wipes databases, keystore keys, and models
- [ ] Diagnostic report preview accurately shows redacted fields with zero PII

---

## 7. Milestone 6 — Polish, Dogfood & Alpha Release (Weeks 25-28)

**Goal**: Accessibility hardening, multi-device testing, security audit, and dogfooding.

### Deliverables by Module

| Week | Deliverable | Module |
|---|---|---|
| 25 | TalkBack content descriptions, 4.5:1 contrast, system font scale up to 200% | `:ime-core`, `:app-settings` |
| 26 | Multi-device matrix testing (320dp small phone to 840dp foldable/tablet) | QA / Test Fixtures |
| 27 | Full security audit (network traffic capture, Keystore inspection, manifest audit) | Security |
| 28 | 1-week team dogfooding, final bug fixes, and internal Alpha APK build | Release |

### Exit Criteria
- [ ] Zero untrusted network packets detected during 30-min continuous typing
- [ ] 99.5% crash-free session rate during internal dogfooding
- [ ] Passed all 10 RDA principle validation tests and quality gates
- [ ] APK size ≤ 15MB

---

## 8. Summary of Standardized Modules

| Module | Process | Purpose |
|---|---|---|
| `:app-settings` | `:settings` | Settings Application & UI (Compose) |
| `:ime` | `:ime` | InputMethodService, SessionController, Custom Views |
| `:core-model` | Common | Common immutable data models, interfaces, error types |
| `:layout-engine` | `:ime` / `:settings` | Layout schema, parser, validation, EmergencyLayout |
| `:touch-engine` | `:ime` | Touch hit-testing, adaptive expansion |
| `:gesture-engine` | `:ime` | Swipe, flick, long-press, cursor navigation |
| `:input-engine` | `:ime` | CompositionEngine, combining characters, input adapters |
| `:prediction-engine` | `:ime` | Local ML & N-Gram next-word prediction |
| `:language-engine` | `:ime` | Dictionaries, spell check, transliteration |
| `:personalization` | `:ime` | Local learning, user frequency models |
| `:privacy-engine` | `:ime` | Sensitive field detection, Secure Mode, EffectiveSettingsResolver |
| `:clipboard` | `:ime` | Local encrypted clipboard manager & history |
| `:storage` | `:ime` / `:settings` | LocalDataVault (Keystore + SQLCipher Room DB, Proto DataStore) |
| `:diagnostics` | `:settings` | TelemetrySanitizer, crash preview consent gate |
| `:common-ui` | Common | Shared design tokens, colors, custom Canvas draw helpers |

---

## Document References

| Document | Relationship |
|---|---|
| [PRD (01)](./01-product-requirements-document.md) | V1 frozen scope is detailed here |
| [RDA (02)](./02-reference-design-architecture.md) | Governing architectural rules and performance contracts |
| [Architecture Spec (03)](./03-architecture-specification.md) | Component specifications and 13-module design |
| [Security Spec (04)](./04-security-privacy-specification.md) | Security quality gates and privacy contracts |
| [Feature Backlog (12)](./12-feature-ticket-backlog.md) | Sprint tickets derived from these roadmap milestones |
| [Custom Layout Spec (13)](./13-custom-layout-system-specification.md) | Layout pipeline implementation requirements |

---

*This roadmap enforces the RDA requirement: the project skeleton, layout pipeline, and performance baselines must be completed and verified before any feature code is written.*
