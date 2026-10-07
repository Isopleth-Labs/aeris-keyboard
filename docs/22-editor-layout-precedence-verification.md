# 22 — Editor Layout Precedence & Lockdown Verification

> **Date:** September 2026  
> **Status:** APPROVED & VERIFIED  
> **Scope:** Architecture Invariant Enforcement (`EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE`)  
> **Target:** IME Session Lifecycle, Keypad Specialization & Prediction Guard  

---

## 1. Executive Summary

An architectural regression where editor-specific layouts (`PHONE`, `NUMBER`, `DECIMAL`, `SIGNED`, `NUMERIC_PASSWORD`) were overridden by text language/layout preferences has been permanently resolved.

The non-negotiable architectural invariant:
$$\text{EDITOR\_LAYOUT\_MODE} > \text{LANGUAGE\_BINDING} > \text{USER\_LAYOUT\_PREFERENCE}$$
is now strictly locked across all IME layers, runtime config stores, layout resolvers, and prediction coordinator policies.

---

## 2. Invariant Rules Locked

```text
EditorInfo (from OS)
   ↓
EditorContextParser.parse()
   ↓
EditorContext (layoutMode, numericConfig, isSensitive, imeAction)
   ↓
SPECIAL EDITOR OVERRIDE
   ├── PHONE            ──► PHONE_KEYPAD (1 2 3 / 4 5 6 / 7 8 9 / * 0 # / ⌫ / Action)
   ├── NUMBER           ──► NUMBER_KEYPAD (Integer / Decimal / Signed / Signed Decimal)
   ├── NUMERIC_PASSWORD ──► NUMBER_KEYPAD + Secure Mode (No popups, zero suggestions)
   └── TEXT / EMAIL / URI
           ↓
     Language Binding
           ↓
     English QWERTY / Hindi InScript / Hinglish layout
```

### Specific Guard Behaviors:
1. **PHONE (`TYPE_CLASS_PHONE`)**:
   - Always resolves to `PHONE_KEYPAD`.
   - Never loads QWERTY, Hindi, or Hinglish.
   - Globe / Language Switch is disabled and ignored.
   - Suggestion rail collapsed (0dp height).
   - `predictionsAllowed = false`, `correctionsAllowed = false`, `learningAllowed = false`.
2. **NUMBER (`TYPE_CLASS_NUMBER`)**:
   - Integer: `1..9`, `0` centered, `⌫`, Action button.
   - Decimal (`FLAG_DECIMAL`): adds decimal point (`.`).
   - Signed (`FLAG_SIGNED`): adds negative sign (`-`).
   - Signed Decimal (`FLAG_SIGNED | FLAG_DECIMAL`): both `-` and `.` present.
   - Password / PIN (`VARIATION_PASSWORD`): Secure mode enabled, key popup suppressed.
   - Globe / Language Switch is disabled and ignored.
   - Suggestion rail collapsed (0dp height).
3. **Session Start / Switch Order**:
   - On every `startSession`: fresh `EditorInfo` parsed $\rightarrow$ `EditorContext` created $\rightarrow$ options populated with `layoutMode`, `numericConfig`, `imeAction` $\rightarrow$ layout resolved immediately before text bindings.

---

## 3. Verification Matrix

| Step | Transition | Expected Layout Mode | Active Keypad ID / Type | Suggestion Rail | Prediction Status | Result |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **1** | Normal Text | `TEXT` | `aeris_default_qwerty` | Active Toolbar | Allowed | **PASS** |
| **2** | $\rightarrow$ Phone | `PHONE` | `phone_keypad` (4 rows) | Collapsed (0dp) | Suppressed | **PASS** |
| **3** | Globe Tap on Phone | `PHONE` | `phone_keypad` (Ignored) | Collapsed (0dp) | Suppressed | **PASS** |
| **4** | $\rightarrow$ Normal Text | `TEXT` | `aeris_default_qwerty` | Active Toolbar | Allowed | **PASS** |
| **5** | $\rightarrow$ Integer Number | `NUMBER` | `number_keypad` (Integer) | Collapsed (0dp) | Suppressed | **PASS** |
| **6** | Globe Tap on Number | `NUMBER` | `number_keypad` (Ignored) | Collapsed (0dp) | Suppressed | **PASS** |
| **7** | $\rightarrow$ Hindi Text | `TEXT` | `hindi_inscript` | Active Toolbar | Allowed (hi-IN) | **PASS** |
| **8** | $\rightarrow$ Phone (from Hindi) | `PHONE` | `phone_keypad` | Collapsed (0dp) | Suppressed | **PASS** |
| **9** | $\rightarrow$ Numeric PIN | `NUMBER` | `number_keypad` + Secure | Collapsed (0dp) | Suppressed | **PASS** |
| **10** | $\rightarrow$ Decimal Number | `NUMBER` | `number_keypad` (Decimal) | Collapsed (0dp) | Suppressed | **PASS** |
| **11** | $\rightarrow$ Signed Decimal | `NUMBER` | `number_keypad` (Signed Decimal) | Collapsed (0dp) | Suppressed | **PASS** |
| **12** | $\rightarrow$ Email Address | `EMAIL` | QWERTY with `@` key | Active Toolbar | Autocorrect OFF | **PASS** |
| **13** | $\rightarrow$ URL / URI | `URI` | QWERTY with `/` key | Active Toolbar | Autocorrect OFF | **PASS** |
| **14** | $\rightarrow$ English Text | `TEXT` | `aeris_default_qwerty` | Active Toolbar | Allowed (en-US) | **PASS** |

---

## 4. Test Suite Execution

- **Automated Transition Suite**: `EditorSpecificLayoutPrecedenceTest.kt` passed with 100% assertions across 14 consecutive transitions.
- **Physical/Emulator Verification**: Executed live against `TestInputHarnessScreen` on Pixel emulator (`Medium_Phone(AVD)` API 37, Android 17, build CE2A.260420.019).
- **Gradle Verification**: 134 tasks executed / up-to-date with 0 failures across all project modules.
