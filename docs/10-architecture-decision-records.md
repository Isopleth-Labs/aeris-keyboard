# 10 — Architecture Decision Records

> **Aeris Keyboard — Architecture Decision Records (ADRs)**
> Version 0.1 · 2026-08-31

---

## Purpose

Architecture Decision Records (ADRs) document significant architectural and engineering decisions made for Aeris Keyboard. Each record captures the problem context, options considered, decision rationale, and engineering consequences.

---

## ADR-001: Native Android Stack & Hybrid Compose/Canvas Architecture

**Status**: Accepted (LOCKED)  
**Date**: 2026-08-31  

### Context
Select the foundational engineering and UI stack for Aeris Keyboard. The project must deliver a fluid Material 3 Expressive Pixel experience (settings, layout editor, emoji, clipboard) while guaranteeing sub-20ms key latency, adaptive touch hit-testing, and zero-allocation rendering on the typing surface.

### Decision
**Native Android Stack in Kotlin using Jetpack Compose as the primary UI framework, with a ComposeView IME host and a single custom-rendered Canvas for the key matrix:**

```text
ADR-001 SPECIFICATION

Language: Kotlin

Settings / App UI:
Jetpack Compose + Material 3

IME Host:
InputMethodService

IME Root:
ComposeView

Keyboard Matrix:
Single custom Compose Canvas / optimized renderer

Touch Processing:
Pure Kotlin TouchTargetEngine

Gestures:
Pure Kotlin GestureEngine

Text Commit:
InputConnectionAdapter

State:
StateFlow for app/settings
In-memory session state for active IME

Persistence:
DataStore + Room

Serialization:
kotlinx.serialization

CORE ARCHITECTURAL RULES:
1. Compose manages UI
2. TouchEngine decides what was touched
3. InputEngine decides what gets committed
4. PredictionEngine never blocks typing
```

### Consequences
- ✅ 100% modern Jetpack Compose architecture across Settings, Layout Editor, Emoji, and Toolbar
- ✅ Eliminates Compose node/layout overhead on the typing loop: 30+ keys rendered in **one custom Canvas pass** rather than 40 separate Button/Row composables
- ✅ Predictable, sub-20ms key-to-screen latency with zero GC allocations during typing
- ✅ Seamless integration with Material You Dynamic Color, Predictive Back, and edge-to-edge system insets
- ❌ Requires bridging the Compose pointer input / custom Canvas drawing with the in-memory `KeyboardRenderState`

---

## ADR-002: IME Process Architecture & Network Isolation

**Status**: Accepted  
**Date**: 2026-08-31  

### Context
Decide the process boundary for the keyboard to enforce the zero-network privacy promise while allowing optional network-assisted features (translation, GIF search, updates).

### Options Considered
1. **Single Unified Process** — IME and Settings in one process; permission applies to entire app
2. **Two-Process Architecture (`:ime` and `:settings`)** — IME process runs offline with no network permission; settings process handles network features
3. **Multi-process Microservices** — Separate process per engine

### Decision
**Two-Process Architecture: `:ime` (offline only, zero `INTERNET` permission in manifest) and `:settings` (sandboxed network module).**

### Consequences
- ✅ OS-level kernel enforcement guarantees typed text cannot be transmitted by the IME core
- ✅ Zero-trust architecture verified by Play Store permission inspection
- ✅ Clean IPC boundary using signature-protected ContentProvider with sanitized payloads
- ❌ Requires IPC synchronization for settings changes and layout imports

---

## ADR-003: Layout Schema Ownership & Validation

**Status**: Accepted  
**Date**: 2026-08-31  

### Context
Determine how keyboard layouts are represented, versioned, validated, and evolved across app releases.

### Options Considered
1. **Schema-less JSON** — Flexible but brittle, prone to runtime crashes
2. **Versioned JSON Schema (`schemaVersion: 1`) with Strict Validation** — Unified schema for presets and custom layouts with 4-stage validation
3. **Binary Protobuf Formats** — Compact but loses human readability and open shareability

### Decision
**Versioned JSON Schema (`schemaVersion: 1`) owned exclusively by `:layout-engine`, verified through a 4-stage validation pipeline (Structural, Semantic, Constraint, Security).**

### Consequences
- ✅ Single code path renders built-in presets and user-created custom layouts
- ✅ Clear, forward-only migration path (`LayoutMigrator`) for future schema versions
- ✅ Strict validation rejects malformed, oversized, or malicious layout files before rendering
- ❌ Must maintain comprehensive migration tests for every schema version bump

---

## ADR-004: Local Persistence Technology

**Status**: Accepted  
**Date**: 2026-08-31  

### Context
Select the local storage mechanisms for dictionaries, learned typing patterns, clipboard history, layout definitions, and user settings.

### Options Considered
1. **Plain SQLite Database** — Standard SQLite without encryption
2. **Room + SQLCipher (AES-256) with Hardware Keystore** — Encrypted relational DB for user data, Scoped JSON files for layouts, Proto DataStore for settings
3. **Key-Value Store (SharedPreferences) for Everything** — Unencrypted and prone to corruption

### Decision
**Room with SQLCipher (AES-256) backed by Android Keystore (TEE/StrongBox) for relational user data; Scoped JSON files for layout definitions; Proto DataStore for typed settings.**

### Consequences
- ✅ All user typing history and clipboard snippets are encrypted at rest with hardware-backed keys
- ✅ Transactional, thread-safe access to learned words and settings
- ✅ Layout files can be shared, imported, and backed up as standalone files
- ❌ SQLCipher adds ~3MB to APK size and minor query overhead (~10%)

---

## ADR-005: EmergencyLayout Architecture

**Status**: Accepted  
**Date**: 2026-08-31  

### Context
Ensure the keyboard remains 100% functional under catastrophic storage failure, database corruption, missing language packs, or corrupted layout files.

### Options Considered
1. **Reload Last Known Good JSON** — Fails if disk or file system is corrupt
2. **Compiled In-Memory `EmergencyLayout` Object** — Hardcoded Kotlin object with zero file I/O or database dependencies
3. **Crash and Restart IME** — Risks locking users out of their device

### Decision
**Immutable `EmergencyLayout` compiled directly into binary constants, guaranteeing instant failover (≤ 1 frame) with zero I/O.**

### Consequences
- ✅ Guaranteed text input even during total persistent-state corruption
- ✅ Ultimate fail-safe at the bottom of the layout resolution fallback chain
- ✅ Tested under automated corruption test suites (`IME-T011`)
- ❌ Provides basic QWERTY text entry only while active

---

## ADR-006: Effective Settings Resolution Hierarchy

**Status**: Accepted  
**Date**: 2026-08-31  

### Context
Resolve conflicting configuration rules when per-layout preferences, language profiles, user settings, and sensitive fields collide.

### Options Considered
1. **Layout Preferences Always Win** — High customization, but creates security vulnerabilities
2. **7-Layer Deterministic Resolution Hierarchy** — Evaluates defaults → user settings → language → layout → session → field → secure policy
3. **Ad-Hoc Boolean Checks** — Scattered if-statements across engines

### Decision
**Centralized `EffectiveSettingsResolver` enforcing a 7-layer hierarchy where higher security constraints unconditionally override lower preferences.**

```
Built-in Defaults → Global Settings → Language Profile → Layout Profile
       → Session Override → Field Constraints → Secure Typing Policy
```

### Consequences
- ✅ Deterministic, testable configuration resolution
- ✅ Impossible for a custom layout to leak sensitive data (e.g. enabling predictions in password fields)
- ✅ Security constraints act as one-way restrictive filters
- ❌ Slight overhead in resolving settings per input session (cached per field focus)

---

## ADR-007: Secure Typing Policy & Override Engine

**Status**: Accepted  
**Date**: 2026-08-31  

### Context
Define the enforcement mechanism when the user focuses on password, financial, or sensitive input fields.

### Options Considered
1. **User-Configurable Security** — Allow users to enable predictions everywhere
2. **Unconditional System Override** — Automatically disable all intelligence, memory, clipboard capture, and suggestions on sensitive fields

### Decision
**Unconditional System Override via `SensitiveFieldDetector` and `SecureTypingController`.**

### Consequences
- ✅ Absolute protection against accidental keystroke logging or dictionary leakage
- ✅ Visual lock icon always displayed to communicate protected state
- ✅ Conforms to RDA Principle 9 and zero-trust privacy promise
- ❌ Advanced typing features (glide, next-word prediction) cannot be used in password fields

---

## ADR-008: Touch-Target Expansion & Hit-Testing Engine

**Status**: Accepted  
**Date**: 2026-08-31  

### Context
Deliver compact, Xperia-style aesthetic key density without compromising typing accuracy or accessibility standards.

### Options Considered
1. **Coupled Visual & Touch Geometry** — Touch target matches visual key rectangle (leads to misses on small keys)
2. **Decoupled Touch Geometry with Adaptive Expansion** — Separate visual bounds from touch regions, with Voronoi/midpoint expansion to eliminate dead zones
3. **Fixed Universal 48dp Grid** — Standard touch grid, but restricts visual key variety

### Decision
**Decoupled Architecture: Independent Visual Geometry vs Touch Geometry, targeting ≥ 48dp × 48dp with adaptive expansion and an absolute hard floor of 40dp × 40dp.**

### Consequences
- ✅ 100% active surface coverage — zero dead zones between keys
- ✅ Allows sleek, compact visual designs while maintaining high hit accuracy
- ✅ Accessible touch area guaranteed across all device screen sizes
- ❌ Requires two geometry calculation passes (visual render pass + touch target polygon map)

---

## ADR-009: Language Pack Architecture & Script Boundaries

**Status**: Accepted  
**Date**: 2026-08-31  

### Context
Structure language support so 80+ languages can be added, updated, and removed without modifying core IME engines.

### Options Considered
1. **Hardcoded Engine Branching** — If-statements in core engines for each script/language
2. **Modular `LanguagePack` Interface Contract** — Dependency-injected language providers (dictionary, spell checker, predictor, transliterator, layout overrides)
3. **Cloud-Based Language Services** — Remote language intelligence

### Decision
**Modular `LanguagePack` Interface with local assets and offline-only providers.**

### Consequences
- ✅ Core engines remain clean, testable, and language-agnostic
- ✅ Adding a language requires implementing standard provider interfaces only
- ✅ Language packs can be downloaded and installed on demand (≤ 5MB each)
- ❌ Complex composition logic for Indic scripts must be encapsulated in language-specific providers

---

## ADR-010: Import/Export File Security & Format

**Status**: Accepted  
**Date**: 2026-08-31  

### Context
Define the file format and security boundary for sharing and backing up custom keyboard layouts.

### Options Considered
1. **Executable Script / Plugin Format** — High power, massive security vulnerability
2. **Declarative `.aeris-layout` JSON with 4-Stage Validation** — Pure data format with strict structural, semantic, constraint, and security validation
3. **Encrypted Binary Blob** — Secure, but prevents open sharing and inspection

### Decision
**Declarative `.aeris-layout` JSON format with mandatory 4-stage validation (≤ 256 KB, max depth 10, zero executable/path patterns).**

### Consequences
- ✅ Transparent, inspectable, and easily shareable by users via Android share sheet
- ✅ Strict validation rules prevent injection attacks, path traversal, or schema corruption
- ✅ Schema versioning ensures forward compatibility
- ❌ Parsing and validation must be executed asynchronously on IO threads

---

## ADR-011: Hybrid Local Intelligence & LiteRT Runtime Pipeline

**Status**: Accepted  
**Date**: 2026-08-31  

### Context
Select the machine learning inference runtime and prediction pipeline for local next-word prediction, n-gram caching, spelling, and transliteration on Android without impacting the live typing loop.

### Options Considered
1. **Cloud-Based Large Language Models (LLM)** — High intelligence, severe privacy violation & network latency
2. **Monolithic Heavy Neural Model on Keypress** — High CPU/GPU load, causes frame drops and battery drain
3. **Hybrid Multi-Tier Intelligence Pipeline** — Fast path (Trie + N-Gram + Personal model + small neural ranker) in RAM, paired with LiteRT / ONNX Runtime for heavier background tasks

### Decision
**Hybrid Multi-Tier Intelligence Pipeline: An ultra-fast in-memory Trie + statistical N-gram cache for continuous tap predictions (sub-20ms async), coupled with LiteRT (TensorFlow Lite) / ONNX Runtime Mobile for heavier on-device writing tools (rewriting, proofreading, complex script transliteration).**

### Consequences
- ✅ All inference runs 100% on-device on dedicated background threads with zero network dependency
- ✅ Typing path never blocks on neural inference — if an ML model is slow or hung, basic suggestions/autocorrect fallback instantly
- ✅ Memory-resident active language data (Trie + N-Gram weights) enables zero-I/O prediction lookup
- ❌ Requires maintaining two distinct prediction pipelines (fast statistical trie vs heavier neural models)

---

## ADR-012: Diagnostics Architecture & Sanitization Gate

**Status**: Accepted  
**Date**: 2026-08-31  

### Context
Design the diagnostic and crash reporting system to debug issues in production without collecting user personal information or keystrokes.

### Options Considered
1. **Third-Party Crash Analytics (e.g. Firebase Crashlytics)** — Standard, but captures unscrubbed memory and metadata
2. **Zero Diagnostics** — Maximum privacy, impossible to troubleshoot field crashes
3. **Custom Sanitization Pipeline with User Preview & Consent Gate** — Local scrubbing followed by explicit user authorization

### Decision
**Custom `TelemetrySanitizer` stripping all text, clipboard, and personal data, paired with a mandatory user preview gate before any dispatch.**

### Consequences
- ✅ Users maintain 100% transparency and control over outgoing crash reports
- ✅ PII, keystrokes, and clipboard buffers are permanently filtered before presentation
- ✅ Eliminates third-party analytics tracker SDKs
- ❌ Crash report volume is lower due to the manual consent requirement

---

## ADR Summary Index

| ADR | Title | Status | Primary Component |
|---|---|---|---|
| **ADR-001** | Android UI Stack for Keyboard Rendering | Accepted | `:ime-core` |
| **ADR-002** | IME Process Architecture & Network Isolation | Accepted | Process Boundary |
| **ADR-003** | Layout Schema Ownership & Validation | Accepted | `:layout-engine` |
| **ADR-004** | Local Persistence Technology | Accepted | `:storage` |
| **ADR-005** | EmergencyLayout Architecture | Accepted | `:layout-engine` |
| **ADR-006** | Effective Settings Resolution Hierarchy | Accepted | `:privacy-engine` |
| **ADR-007** | Secure Typing Policy & Override Engine | Accepted | `:privacy-engine` |
| **ADR-008** | Touch-Target Expansion & Hit-Testing Engine | Accepted | `:touch-engine` |
| **ADR-009** | Language Pack Architecture & Script Boundaries | Accepted | `:language-engine` |
| **ADR-010** | Import/Export File Security & Format | Accepted | `:layout-engine` |
| **ADR-011** | Local AI Runtime & Inference Pipeline | Accepted | `:prediction-engine`|
| **ADR-012** | Diagnostics Architecture & Sanitization Gate | Accepted | `:diagnostics` |

---

*Architecture Decision Records are living documents. Any modification to an accepted ADR requires formal architectural review and updated test coverage.*
