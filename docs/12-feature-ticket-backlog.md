# 12 — Feature Ticket Backlog

> **Aeris Keyboard — Feature Ticket Backlog**
> Version 0.1 · 2026-08-31

---

## 1. Ticket Convention

```
TICKET FORMAT:
  [Module]-[Number]: Title
  Priority: P0 (must-have) | P1 (should-have) | P2 (nice-to-have)
  Phase: Development phase from Roadmap
  Size: S (1-2 days) | M (3-5 days) | L (1-2 weeks) | XL (2+ weeks)
  Depends On: Prerequisite tickets
  Acceptance: From Feature Specification
```

---

## 2. Phase 0 — Foundation

### Infrastructure

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| INFRA-001 | Android project setup (Gradle KTS, multi-module) | P0 | M | — |
| INFRA-002 | CI pipeline (build + lint + unit test) | P0 | M | INFRA-001 |
| INFRA-003 | Code style configuration (detekt + ktlint) | P0 | S | INFRA-001 |
| INFRA-004 | Test infrastructure (JUnit 5, MockK, Turbine) | P0 | S | INFRA-001 |
| INFRA-005 | Module dependency graph enforcement | P1 | S | INFRA-001 |

### Core Interfaces

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| CORE-001 | Define TypingEngine<I, O> base interface | P0 | S | INFRA-001 |
| CORE-002 | Define InputMethod interface | P0 | S | INFRA-001 |
| CORE-003 | Define LayoutSchema data classes | P0 | S | INFRA-001 |
| CORE-004 | Define LanguagePack interface | P0 | S | INFRA-001 |
| CORE-005 | Define ThemeProvider interface | P0 | S | INFRA-001 |
| CORE-006 | Define ToolProvider interface | P1 | S | INFRA-001 |

### Privacy Layer

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| PRV-001 | LocalDataVault — Android Keystore integration | P0 | L | INFRA-001 |
| PRV-002 | SQLCipher Room database setup | P0 | M | PRV-001 |
| PRV-003 | SecureTypingMode state management | P0 | M | CORE-001 |
| PRV-004 | SensitiveFieldDetector (EditorInfo analysis) | P0 | M | PRV-003 |
| PRV-005 | NetworkPolicy — manifest INTERNET permission isolation | P0 | S | INFRA-001 |
| PRV-006 | TelemetrySanitizer implementation | P1 | L | PRV-001 |

### Storage

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| STG-001 | Proto DataStore settings schema | P0 | M | INFRA-001 |
| STG-002 | Dictionary database schema (Room entities + DAOs) | P0 | L | PRV-002 |
| STG-003 | Clipboard database schema | P0 | M | PRV-002 |
| STG-004 | File encryption for model files | P1 | M | PRV-001 |

### Process Architecture

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| PROC-001 | Two-process manifest configuration (:ime, :settings) | P0 | M | INFRA-001 |
| PROC-002 | ContentProvider for Settings ↔ IME IPC | P0 | L | PROC-001 |
| PROC-003 | IPC data validation (no raw text) | P0 | M | PROC-002 |

---

## 3. Phase 1 — Core Keyboard

### Key Rendering

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| RND-001 | KeyRenderer — Canvas-based key drawing | P0 | XL | CORE-003 |
| RND-002 | Key press animation (scale + color) | P0 | M | RND-001 |
| RND-003 | Long-press character popup | P0 | L | RND-001 |
| RND-004 | Suggestion bar UI (shell, no predictions) | P0 | L | RND-001 |
| RND-005 | Keyboard open/close animation | P1 | M | RND-001 |
| RND-006 | Key render cache (pre-allocated paints) | P1 | M | RND-001 |

### Touch Engine

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| TCH-001 | TouchEngine — basic hit testing | P0 | L | CORE-003, RND-001 |
| TCH-002 | Hit area expansion for edge keys | P0 | M | TCH-001 |
| TCH-003 | Fat finger correction (probabilistic) | P1 | L | TCH-001 |
| TCH-004 | Multi-touch disambiguation | P1 | M | TCH-001 |
| TCH-005 | Touch debounce and slop handling | P0 | S | TCH-001 |

### Gesture Engine

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| GST-001 | GestureEngine — long press recognition | P0 | M | TCH-001 |
| GST-002 | Swipe left on backspace (delete word) | P0 | M | GST-001 |
| GST-003 | Swipe on spacebar (cursor movement) | P1 | M | GST-001 |
| GST-004 | Swipe down to dismiss keyboard | P1 | S | GST-001 |
| GST-005 | Two-finger pinch to resize | P2 | L | GST-001 |

### Input Session

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| SES-001 | InputMethodService lifecycle implementation | P0 | L | INFRA-001 |
| SES-002 | InputConnectionAdapter (safe wrapper) | P0 | L | SES-001 |
| SES-003 | Character commit pipeline | P0 | M | SES-002, TCH-001 |
| SES-004 | Shift state machine | P0 | M | SES-001 |
| SES-005 | Backspace behavior (tap, hold, accelerate) | P0 | M | SES-002 |
| SES-006 | Enter key (ImeOptions-aware) | P0 | M | SES-002 |
| SES-007 | Space bar (space, double-tap-period) | P0 | M | SES-002 |
| SES-008 | Auto-shift (after period, new field) | P0 | S | SES-004 |

### Layout Engine

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| LAY-001 | LayoutParser — JSON to LayoutSchema | P0 | L | CORE-003 |
| LAY-002 | QWERTY Precision preset JSON | P0 | M | LAY-001 |
| LAY-003 | Symbol layer 1 (common symbols) | P0 | M | LAY-001 |
| LAY-004 | Symbol layer 2 (extended symbols) | P1 | M | LAY-001 |
| LAY-005 | Number row (optional, configurable) | P1 | S | LAY-001 |
| LAY-006 | Layout schema validation | P0 | M | LAY-001 |

### Feedback

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| FBK-001 | Haptic feedback engine | P0 | M | SES-001 |
| FBK-002 | Haptic intensity control | P1 | S | FBK-001 |
| FBK-003 | Sound feedback (optional) | P2 | S | SES-001 |

---

## 4. Phase 2 — Typing Intelligence

### Spell Check

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| SPL-001 | SpellEngine — dictionary-based checking | P0 | L | STG-002 |
| SPL-002 | English system dictionary population | P0 | L | STG-002 |
| SPL-003 | Spell check UI (red underline) | P0 | M | SPL-001, RND-001 |
| SPL-004 | Spelling suggestion ranking | P1 | M | SPL-001 |
| SPL-005 | Phonetic matching for misspellings | P1 | M | SPL-001 |

### Autocorrect

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| ATC-001 | AutocorrectEngine — typo correction | P0 | L | SPL-001 |
| ATC-002 | Autocorrect undo (backspace reverts) | P0 | M | ATC-001 |
| ATC-003 | Autocorrect confidence learning from undo | P1 | M | ATC-002 |
| ATC-004 | Autocorrect aggressiveness settings | P1 | S | ATC-001 |
| ATC-005 | Autocorrect ↔ Secure Mode integration | P0 | S | ATC-001, PRV-003 |

### Prediction

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| PRD-001 | N-gram fallback prediction model | P0 | L | STG-002 |
| PRD-002 | Suggestion bar ↔ PredictionEngine connection | P0 | M | PRD-001, RND-004 |
| PRD-003 | ONNX Runtime integration | P0 | L | INFRA-001 |
| PRD-004 | Transformer prediction model loading | P0 | L | PRD-003 |
| PRD-005 | Word completion (current word) | P1 | M | PRD-001 |
| PRD-006 | Prediction ↔ Secure Mode integration | P0 | S | PRD-001, PRV-003 |

### Personalization

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| PER-001 | PersonalizationEngine — word frequency learning | P0 | L | STG-002 |
| PER-002 | Bigram learning (word pair frequency) | P0 | M | PER-001 |
| PER-003 | Personal boost in prediction ranking | P0 | M | PER-001, PRD-001 |
| PER-004 | Batch write strategy (60s buffer) | P1 | M | PER-001 |
| PER-005 | Learning ↔ Secure Mode integration | P0 | S | PER-001, PRV-003 |
| PER-006 | Clear learned data | P0 | S | PER-001 |

### Grammar

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| GRM-001 | GrammarEngine — rule-based checking | P1 | L | — |
| GRM-002 | Grammar error UI (blue underline) | P1 | M | GRM-001, RND-001 |
| GRM-003 | Double word detection | P1 | S | GRM-001 |
| GRM-004 | Subject-verb agreement rules | P2 | M | GRM-001 |
| GRM-005 | Confusion pair detection (their/there) | P2 | M | GRM-001 |

---

## 5. Phase 3 — Layouts & Input Methods

### Layouts

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| LYT-001 | Xperia Compact layout preset | P0 | M | LAY-001 |
| LYT-002 | Typewriter layout preset | P1 | M | LAY-001 |
| LYT-003 | Layout switch animation (horizontal slide) | P0 | M | LAY-001, RND-001 |
| LYT-004 | One-handed mode (left/right) | P1 | L | LAY-001 |
| LYT-005 | Custom layout import from JSON | P1 | M | LAY-001, LAY-006 |
| LYT-006 | Custom layout export to JSON | P1 | S | LAY-001 |
| LYT-007 | BlackBerry Dense layout preset | P2 | M | LAY-001 |
| LYT-008 | Phonepad (12-key) layout preset | P2 | L | LAY-001 |

### Languages

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| LNG-001 | Hindi language pack (dictionary + transliteration) | P0 | XL | CORE-004, STG-002 |
| LNG-002 | Gujarati language pack | P0 | XL | CORE-004, STG-002 |
| LNG-003 | Punjabi language pack | P0 | XL | CORE-004, STG-002 |
| LNG-004 | TransliterationEngine — phonetic Hindi | P0 | L | LNG-001 |
| LNG-005 | CompositionEngine — Devanagari conjuncts | P0 | L | LNG-001 |
| LNG-006 | Language switch UI (globe key) | P0 | M | SES-001 |
| LNG-007 | Spacebar long-press language picker | P0 | M | LNG-006 |
| LNG-008 | LanguageDetector — auto detection | P1 | L | LNG-001, LNG-002 |
| LNG-009 | Marathi language pack | P1 | XL | CORE-004 |

### Input Methods

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| INP-001 | Glide typing — gesture recognition | P1 | XL | TCH-001, GST-001 |
| INP-002 | Glide typing — trace line rendering | P1 | M | INP-001 |
| INP-003 | Glide typing — ONNX model integration | P1 | L | INP-001, PRD-003 |
| INP-004 | Voice input — local speech recognition | P2 | XL | — |
| INP-005 | Handwriting input — canvas + recognition | P2 | XL | — |

---

## 6. Phase 4 — Tools & Features

### Tools

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| TL-001 | Clipboard manager — copy capture | P0 | L | STG-003 |
| TL-002 | Clipboard manager — history UI | P0 | M | TL-001 |
| TL-003 | Clipboard manager — pin/unpin | P0 | S | TL-002 |
| TL-004 | Clipboard manager — auto-expiry cleanup | P1 | S | TL-001 |
| TL-005 | Clipboard ↔ Secure Mode (no capture) | P0 | S | TL-001, PRV-003 |
| TL-006 | Emoji picker — category grid | P0 | L | — |
| TL-007 | Emoji picker — search | P1 | M | TL-006 |
| TL-008 | Emoji picker — recents | P0 | S | TL-006 |
| TL-009 | Emoji picker — skin tone selection | P1 | M | TL-006 |
| TL-010 | Text editing tools — select all, cut, copy, paste | P0 | M | SES-002 |
| TL-011 | Text editing tools — undo/redo | P1 | L | SES-002 |
| TL-012 | Toolbar UI — tool buttons | P0 | M | RND-001 |
| TL-013 | Quick Tools panel — expandable grid | P1 | M | TL-012 |
| TL-014 | GIF search (network module) | P2 | L | PROC-001 |
| TL-015 | Translation tool (network module) | P2 | L | PROC-001 |

### Appearance

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| THM-001 | Light theme | P0 | M | RND-001 |
| THM-002 | Dark theme | P0 | M | RND-001 |
| THM-003 | Dynamic Color (Material You) | P0 | L | THM-001, THM-002 |
| THM-004 | Dynamic Color desaturation (30%) | P0 | S | THM-003 |
| THM-005 | Key shape selector (4 options) | P1 | M | RND-001 |
| THM-006 | Key geometry sliders (height, spacing) | P1 | M | RND-001 |
| THM-007 | Accent color dot selector | P1 | S | THM-001 |
| THM-008 | Custom theme editor | P2 | XL | THM-001 |

### Settings

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| SET-001 | Settings Activity — shell | P0 | M | PROC-001 |
| SET-002 | Languages fragment | P0 | L | SET-001, LNG-006 |
| SET-003 | Smart Typing fragment | P0 | M | SET-001 |
| SET-004 | Appearance fragment | P0 | M | SET-001 |
| SET-005 | Privacy fragment | P0 | M | SET-001 |
| SET-006 | Layout Editor fragment | P1 | XL | SET-001, LAY-001 |
| SET-007 | Diagnostics fragment | P1 | M | SET-001, PRV-006 |
| SET-008 | Personal dictionary management UI | P1 | M | SET-001 |
| SET-009 | Typing statistics (local) | P2 | M | SET-001 |
| SET-010 | Clear all data flow | P0 | M | SET-005, PRV-001 |

---

## 7. Phase 5 — Polish & Launch

### Performance

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| OPT-001 | Macrobenchmark test suite | P0 | L | — |
| OPT-002 | Key-to-screen latency optimization | P0 | L | RND-001 |
| OPT-003 | Memory profiling and leak detection | P0 | M | — |
| OPT-004 | Battery impact profiling | P0 | M | — |
| OPT-005 | APK size optimization | P1 | M | — |
| OPT-006 | Startup time optimization | P1 | M | SES-001 |

### Accessibility

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| A11Y-001 | TalkBack content descriptions for all keys | P0 | L | RND-001 |
| A11Y-002 | High contrast theme | P1 | M | THM-001 |
| A11Y-003 | System font size scaling | P0 | M | RND-001 |
| A11Y-004 | Reduced motion support | P0 | S | RND-001 |
| A11Y-005 | Switch Access compatibility | P1 | L | RND-001 |
| A11Y-006 | Minimum 44dp touch targets | P0 | S | TCH-001 |

### Edge Cases & Hardening

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| EDG-001 | Null InputConnection handling | P0 | M | SES-002 |
| EDG-002 | Screen rotation state preservation | P0 | M | SES-001 |
| EDG-003 | Split-screen mode support | P1 | M | RND-001 |
| EDG-004 | Low memory graceful degradation | P1 | M | SES-001 |
| EDG-005 | Cross-app compatibility (20+ app test) | P0 | L | — |
| EDG-006 | WebView InputConnection fallback | P1 | M | SES-002 |

### Launch

| Ticket | Title | Priority | Size | Depends On |
|--------|-------|----------|------|------------|
| LCH-001 | Play Store listing (description, screenshots) | P0 | M | — |
| LCH-002 | Privacy policy document | P0 | M | — |
| LCH-003 | Internal dogfood (1 week minimum) | P0 | L | All P0 |
| LCH-004 | Alpha release to internal track | P0 | S | LCH-003 |
| LCH-005 | Beta release to open track | P0 | S | LCH-004 |

---

## 8. Backlog Summary

| Phase   | P0 Tickets | P1 Tickets | P2 Tickets | Total |
|---------|------------|------------|------------|-------|
| Phase 0 | 18         | 5          | 0          | 23    |
| Phase 1 | 22         | 10         | 2          | 34    |
| Phase 2 | 14         | 10         | 2          | 26    |
| Phase 3 | 11         | 10         | 4          | 25    |
| Phase 4 | 14         | 14         | 5          | 33    |
| Phase 5 | 13         | 7          | 0          | 20    |
| **Total** | **92**   | **56**     | **13**     | **161** |

---

## 9. Prioritization Rules

1. **P0 before P1** — No P1 ticket may be started if a P0 in the same phase is incomplete
2. **Phase gates** — Each phase's exit criteria must be met before the next phase begins
3. **Privacy first** — Privacy-related tickets (PRV-*) are never deprioritized
4. **Performance continuously** — Performance tickets run in parallel, not just in Phase 5
5. **Security non-negotiable** — Security tests must pass for every PR

---

## Document References

| Document                    | Relationship                                         |
|-----------------------------|----------------------------------------------------|
| Development Roadmap         | Phases and timelines for these tickets               |
| Feature Specification       | Feature behavior that tickets implement               |
| Architecture Specification  | Module structure that tickets map to                  |

---

*This backlog is a living document. Tickets are added, reprioritized, and refined as development progresses. Each sprint pulls from this backlog based on phase and priority.*
