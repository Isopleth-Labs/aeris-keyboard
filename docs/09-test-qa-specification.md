# 09 — Test & QA Specification

> **Aeris Keyboard — Test & QA Specification**
> Version 0.1 · 2026-08-31

---

## 1. Purpose

This document defines the complete test strategy for Aeris Keyboard: functional testing, performance testing, security testing, IME-specific edge cases, and quality gates for every release.

---

## 2. Test Strategy Overview

```
TEST PYRAMID
│
├── Unit Tests (70%)
│   ├── Engine logic (spell, predict, autocorrect, grammar)
│   ├── Layout parser and validator
│   ├── Touch hit testing
│   ├── Composition state machine
│   ├── Sensitive field detection
│   ├── Telemetry sanitizer
│   └── Data encryption/decryption
│
├── Integration Tests (20%)
│   ├── Engine ↔ Dictionary database
│   ├── Layout schema ↔ KeyRenderer
│   ├── InputSession ↔ InputConnection
│   ├── Privacy Layer ↔ All engines
│   ├── Settings IPC ↔ IME core
│   ├── Language pack loading
│   └── Database migrations
│
└── End-to-End Tests (10%)
    ├── Full typing session in test app
    ├── Secure Typing Mode activation
    ├── Language switching
    ├── Layout switching
    ├── Clipboard operations
    ├── Settings changes reflected in keyboard
    └── Diagnostics pipeline
```

---

## 3. Functional Test Suites

### 3.1 Key Input Tests

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| KBD-T001    | Tap each key on QWERTY layout                       | Correct character committed for each  |
| KBD-T002    | Tap keys rapidly (>5 keys/second)                   | All characters committed in order     |
| KBD-T003    | Tap edge keys (Q, P, A, L)                          | Hit area expansion works correctly    |
| KBD-T004    | Multi-touch (two keys simultaneously)               | Both characters committed             |
| KBD-T005    | Tap while scrolling suggestion bar                  | Correct target receives event         |
| KBD-T006    | Tap during layout animation                         | Key events queued, not lost           |
| KBD-T007    | Tap with accessibility finger size                  | Fat finger correction selects best    |

### 3.2 Backspace Tests

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| KBD-T010    | Single tap backspace                                | One character deleted                 |
| KBD-T011    | Hold backspace for 2 seconds                        | Characters deleted with acceleration  |
| KBD-T012    | Swipe left on backspace                             | Entire word deleted                   |
| KBD-T013    | Backspace on empty field                            | No crash, no error                    |
| KBD-T014    | Backspace immediately after autocorrect             | Original word restored (undo)         |
| KBD-T015    | Hold backspace across word boundaries               | Deletes through spaces correctly      |

### 3.3 Shift/Caps Lock Tests

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| KBD-T020    | Single tap shift, type one letter                   | First letter uppercase, then lowercase |
| KBD-T021    | Double tap shift (caps lock)                        | All subsequent letters uppercase      |
| KBD-T022    | Tap shift during caps lock                          | Caps lock disabled                    |
| KBD-T023    | Auto-shift after period + space                     | First letter of next sentence uppercase |
| KBD-T024    | Auto-shift at start of new input field              | First letter uppercase                |

### 3.4 Autocorrect Tests

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| TYP-T001    | Type "teh" + space                                  | Corrected to "the"                    |
| TYP-T002    | Type correctly spelled word + space                 | Not corrected                         |
| TYP-T003    | Autocorrect → immediate backspace                   | Original word restored                |
| TYP-T004    | Autocorrect → undo → same typo again                | Reduced correction confidence         |
| TYP-T005    | Type in Secure Typing Mode                          | No autocorrect applied                |
| TYP-T006    | Type proper noun not in dictionary                  | Not corrected (after learning)        |
| TYP-T007    | Autocorrect with punctuation following              | Correction + punctuation preserved    |

### 3.5 Prediction Tests

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| TYP-T010    | Type "I am go" and check suggestions                | "going" in suggestion bar             |
| TYP-T011    | Tap prediction to commit                            | Prediction committed, space added     |
| TYP-T012    | Type in Secure Typing Mode                          | No predictions shown                  |
| TYP-T013    | Type frequently used personal word                  | Personal word ranked higher           |
| TYP-T014    | Type after period (new sentence)                    | Predictions for sentence starters     |
| TYP-T015    | Predictions available within 50ms                   | Latency ≤ 50ms measured               |

### 3.6 Secure Typing Mode Tests

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| PRV-T001    | Focus on TYPE_TEXT_VARIATION_PASSWORD field          | Secure Mode auto-activates            |
| PRV-T002    | Focus on banking app input field                    | Secure Mode auto-activates            |
| PRV-T003    | Verify lock icon visible in Secure Mode             | Lock icon displayed                   |
| PRV-T004    | Verify no predictions in Secure Mode                | Suggestion bar hidden                 |
| PRV-T005    | Verify no learning in Secure Mode                   | No new words in learned_words table   |
| PRV-T006    | Verify no clipboard capture in Secure Mode          | No new entries in clipboard DB        |
| PRV-T007    | Move from password to normal field                  | Secure Mode deactivates               |
| PRV-T008    | Manual Secure Mode toggle                           | Toggles correctly, persists across fields |
| PRV-T009    | Secure Mode with IME_FLAG_NO_PERSONALIZED_LEARNING  | Secure Mode activates                 |

### 3.7 Language & Transliteration Tests

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| LNG-T001    | Switch from English to Hindi                        | Layout changes, predictions in Hindi  |
| LNG-T002    | Phonetic transliteration: "namaste"                 | "नमस्ते" committed                    |
| LNG-T003    | Phonetic transliteration: "kem cho"                 | "કેમ છો" committed (Gujarati)         |
| LNG-T004    | Auto-detect language switch                         | Correct language detected, smooth transition |
| LNG-T005    | Mixed English + Hindi in same field                 | Both languages handled correctly      |
| LNG-T006    | Install new language pack                           | Pack available immediately            |
| LNG-T007    | Remove language pack                                | Pack removed, fallback works          |

### 3.8 Layout Tests

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| LAY-T001    | Switch to Xperia Compact layout                     | Correct layout rendered               |
| LAY-T002    | Import custom layout JSON                           | Layout appears in layout list         |
| LAY-T003    | Import invalid JSON                                 | Rejected with error message           |
| LAY-T004    | Export layout and re-import                          | Identical layout on re-import         |
| LAY-T005    | One-handed mode (left)                              | Keyboard shifted to left side         |
| LAY-T006    | One-handed mode (right)                             | Keyboard shifted to right side        |
| LAY-T007    | Floating keyboard mode                              | Keyboard floats and is draggable      |
| LAY-T008    | Split keyboard (tablet)                             | Keyboard splits correctly             |

---

## 4. Performance & Smoothness Test Suite

### 4.1 Latency & Frame Timing Tests

| Test ID     | Metric                            | Target    | Tool / Verification Method   |
|-------------|-----------------------------------|-----------|-----------------------------|
| PERF-T001   | Key-to-screen visual latency      | < 1 frame (≤ 16ms @ 60Hz, ≤ 8ms @ 120Hz) | Macrobenchmark + FrameMetrics |
| PERF-T002   | Character commit to InputConnection | Immediate (≤ 2ms) | Custom instrumentation |
| PERF-T003   | Prediction availability           | ≤ 50ms (async, non-blocking) | Coroutine probe |
| PERF-T004   | Keyboard cold open                | ≤ 200ms   | Macrobenchmark StartupTimingMetric |
| PERF-T005   | Keyboard warm open                | ≤ 80ms    | View attach to first draw |
| PERF-T006   | Layout switch latency             | ≤ 150ms (no visual jank) | JankStats frame monitoring |
| PERF-T007   | Language atomic swap              | ≤ 50ms (no keyboard flash) | Memory cache transition |
| PERF-T008   | Dropped frames during continuous typing | ~0% (< 1 per 1,000 taps) | JankStats + Perfetto trace |

### 4.2 Baseline Profiles & Macrobenchmark

| Test ID     | Scope | Target | Tool |
|-------------|---|---|---|
| PERF-T009   | Baseline Profile Generation | Pre-compile critical paths (IME open, settings, layout switch) | `androidx.benchmark.macro` |
| PERF-T010   | Compose Settings Startup | ≤ 150ms cold start | Macrobenchmark with Baseline Profile |
| PERF-T011   | Predictive Back Transition | 60/120fps steady frame rate | JankStats |

### 4.3 Memory & Allocation Tests

| Test ID     | Metric                            | Target    | Tool / Verification Method   |
|-------------|-----------------------------------|-----------|-----------------------------|
| PERF-T012   | Keystroke GC allocations          | 0 bytes per tap | Android Studio Memory Profiler |
| PERF-T013   | Memory at idle                    | ≤ 40MB    | Android Profiler |
| PERF-T014   | Memory during active typing       | ≤ 60MB    | Android Profiler |
| PERF-T015   | Memory after 10,000 keystrokes    | ≤ 65MB (zero memory leaks) | LeakCanary + Automated typing bot |
| PERF-T016   | Memory after language switch      | ≤ 65MB (unloads inactive pack) | Heap dump analysis |

### 4.4 Battery & Power Tests

| Test ID     | Metric                            | Target        | Tool                    |
|-------------|-----------------------------------|---------------|-------------------------|
| PERF-T020   | Battery during active typing      | ≤ 3%/hr       | Battery Historian       |
| PERF-T021   | Battery at idle (keyboard open)   | ≤ 0.5%/hr     | Battery Historian       |
| PERF-T022   | Wakelock audit                    | Zero wakelocks| `dumpsys power`         |

### 4.5 Package & Binary Size Tests

| Test ID     | Metric                            | Target    | Tool                        |
|-------------|-----------------------------------|-----------|-----------------------------|
| PERF-T030   | APK size (core release build)     | ≤ 15MB    | Android APK Analyzer        |
| PERF-T031   | Language pack size (each)         | ≤ 5MB     | File system inspection      |
| PERF-T032   | Total installed size (2 langs)    | ≤ 45MB    | App storage settings        |

---

## 5. Security Test Suite

### 5.1 Network Tests

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| SEC-T001    | Capture all traffic during 30 min typing session    | Zero packets with typed content       |
| SEC-T002    | IME process network requests                        | Zero — no INTERNET permission         |
| SEC-T003    | Diagnostic report content                           | No PII after sanitization             |
| SEC-T004    | Translation request content                         | Only source text (user-initiated)     |
| SEC-T005    | Disable network module, type for 30 min             | Keyboard fully functional             |

### 5.2 Encryption Tests

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| SEC-T010    | Read dictionary.db without SQLCipher key            | Data unreadable                       |
| SEC-T011    | Read personalization files without key              | Files unreadable                      |
| SEC-T012    | Verify Android Keystore key properties              | Non-exportable, HW-backed             |
| SEC-T013    | Key rotation after security event                   | Data re-encrypted with new key        |

### 5.3 Permission Tests

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| SEC-T020    | Decompile release APK, check manifest               | Only declared permissions present     |
| SEC-T021    | External app queries ContentProvider                | Rejected (permission denied)          |
| SEC-T022    | External app binds to IME service                   | Only system can bind                  |

### 5.4 Sanitizer Tests

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| SEC-T030    | Inject PII into crash report                        | All PII removed by sanitizer          |
| SEC-T031    | Inject clipboard content into diagnostic            | Clipboard content removed             |
| SEC-T032    | Inject package names into diagnostic                | Package names → categories            |
| SEC-T033    | Inject timestamps into diagnostic                   | Timestamps → relative offsets         |
| SEC-T034    | User preview matches sent report                    | Identical content                     |

---

## 6. IME Edge Case Tests

### 6.1 Android IME Lifecycle

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| IME-T001    | App kills IME process                               | Keyboard restarts cleanly             |
| IME-T002    | InputConnection becomes null mid-typing             | No crash, graceful degradation        |
| IME-T003    | Screen rotation during typing                       | State preserved, layout adapts        |
| IME-T004    | Split-screen mode entry                             | Keyboard resizes correctly            |
| IME-T005    | Picture-in-Picture mode with keyboard               | No layout issues                      |
| IME-T006    | Back button while keyboard visible                  | Keyboard dismisses correctly          |
| IME-T007    | Switch between apps with keyboard open              | Keyboard state preserved              |
| IME-T008    | System language change while keyboard active        | Keyboard adapts correctly             |
| IME-T009    | Low memory condition                                | Non-essential resources released       |
| IME-T010    | Multiple input fields in same app                   | Correct EditorInfo per field          |
| IME-T011    | Total persistent-state corruption (corrupt layout store, binding store, settings, & language pack) | `EmergencyLayout` instantiated from compiled constants; keyboard usable in ≤ 1 frame without blocking or crashing |

### 6.2 InputConnection Edge Cases

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| IME-T020    | App returns null from getTextBeforeCursor            | No crash, handle gracefully           |
| IME-T021    | App has very slow InputConnection                   | Timeout handling, no ANR              |
| IME-T022    | App modifies text while IME is composing            | Composition reset cleanly             |
| IME-T023    | WebView InputConnection (limited API)               | Graceful fallback for missing methods |
| IME-T024    | ContentEditable in WebView                          | Basic typing works                    |

### 6.3 Cross-App Compatibility

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| IME-T030    | WhatsApp message field                              | Full functionality                    |
| IME-T031    | Chrome address bar                                  | URL suggestions, no autocorrect       |
| IME-T032    | Chrome search field                                 | Search action on enter key            |
| IME-T033    | Gmail compose                                       | Send action on enter, full typing     |
| IME-T034    | Phone dialer                                        | Number pad, no letters                |
| IME-T035    | Banking app password field                          | Secure Mode activates                 |
| IME-T036    | Notes app (long text editing)                       | No performance degradation            |
| IME-T037    | Terminal emulator app                               | Raw key input, minimal processing     |
| IME-T038    | Game with custom text field                         | Basic input works                     |

---

## 7. Accessibility Test Suite

| Test ID     | Test Case                                           | Expected Result                       |
|-------------|-----------------------------------------------------|---------------------------------------|
| ACC-T001    | TalkBack enabled, navigate all keys                 | All keys announced correctly          |
| ACC-T002    | TalkBack enabled, type a sentence                   | Characters and words announced        |
| ACC-T003    | High contrast mode                                  | All text meets 4.5:1 contrast         |
| ACC-T004    | System font size 200%                               | Labels scale correctly, no overlap    |
| ACC-T005    | Switch Access navigation                            | All keys reachable via switch         |
| ACC-T006    | Reduced motion setting                              | All animations disabled               |
| ACC-T007    | Large touch target verification                     | All targets ≥ 44dp × 44dp            |

---

## 8. Regression Test Suite

Every pull request must pass:

| Gate              | Tests                                                      | Threshold   |
|-------------------|-------------------------------------------------------------|-------------|
| Unit tests        | All unit tests pass                                         | 100%        |
| Integration tests | All integration tests pass                                  | 100%        |
| Code coverage     | Statement coverage on changed files                         | ≥ 80%       |
| Static analysis   | detekt + Android lint                                        | Zero errors |
| Permission audit  | Manifest permission check                                   | Pass        |
| APK size          | Core APK size                                                | ≤ 15MB      |
| Build time        | Full clean build                                             | ≤ 5 min     |

---

## 9. Release Quality Gates

| Gate              | Criteria                                                    | Required?  |
|-------------------|--------------------------------------------------------------|------------|
| All tests pass    | Unit + Integration + E2E                                     | ✅         |
| Performance met   | All PERF tests within targets                                | ✅         |
| Security audit    | All SEC tests pass                                           | ✅         |
| Accessibility     | All ACC tests pass                                           | ✅         |
| IME edge cases    | All IME tests pass                                           | ✅         |
| Manual smoke test | 30-minute typing session across 5 apps                       | ✅         |
| Crash-free rate   | ≥ 99.5% on internal dogfood                                  | ✅         |
| Battery impact    | ≤ 3% per hour                                                | ✅         |
| Permission check  | Only declared permissions in manifest                        | ✅         |
| Network capture   | Zero typed content in traffic                                | ✅         |

---

## 10. Test Infrastructure

### 10.1 Frameworks

| Layer           | Framework                          | Notes                              |
|-----------------|------------------------------------|------------------------------------|
| Unit tests      | JUnit 5 + MockK + Turbine          | Coroutine testing with Turbine     |
| Integration     | AndroidX Test + Robolectric         | For Room, ContentProvider          |
| UI / E2E        | Espresso + UI Automator             | Cross-app testing with UI Automator|
| Performance     | Macrobenchmark + Systrace           | Automated latency measurement      |
| Security        | mitmproxy + apktool                 | Network capture, APK inspection    |
| Accessibility   | Accessibility Scanner               | Automated accessibility checks     |

### 10.2 CI Pipeline

```
PR Opened
    │
    ├── Unit Tests (parallel)
    ├── Lint + detekt (parallel)
    ├── Permission Audit (parallel)
    │
    ▼ All pass?
    │
    ├── Integration Tests
    ├── APK Size Check
    │
    ▼ All pass?
    │
    ├── E2E Tests (emulator)
    ├── Performance Tests (physical device)
    │
    ▼ All pass?
    │
    └── PR Approved for Merge
```

---

## Document References

| Document                    | Relationship                                         |
|-----------------------------|----------------------------------------------------|
| Feature Specification       | Acceptance criteria → test cases                      |
| RDA                         | Principle tests (each principle has a defined test)   |
| Security & Privacy Spec     | Security test requirements                            |
| Architecture Specification  | Component boundaries → integration test scope         |

---

*This document defines the complete quality assurance strategy for Aeris Keyboard. No release may ship without passing all quality gates defined here.*
