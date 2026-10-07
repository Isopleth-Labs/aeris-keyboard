# Aeris Keyboard — Data Handling & Telemetry Architecture

**Status:** Authoritative Specification  
**Classification:** STRICT PRIVACY BOUNDARY  

---

## 1. Zero-Disk Invariant for User Text

Under no circumstance does the Aeris Android IME serialize user-authored text to non-volatile storage:

1. **Composition Session:** The text actively being composed lives only in volatile memory inside `CompositionSession.kt` and is transferred to the host application via Android's `InputConnection` interface.
2. **Predictive Trie Lookups:** All predictive completion and transliteration searches query pre-compiled read-only static binary assets mapped directly from the application APK (`AERX_SORTED_BINARY`).
3. **Personal Vocabulary:** Any newly observed words during a typing session are held in an in-memory bounded LRU cache (`InMemoryPersonalVocabularyStore`). They are never written to SQLite, SharedPreferences, or disk files.

---

## 2. Telemetry Isolation & Sanitization Contract

Aeris maintains continuous diagnostic telemetry for touch latency, draw cost, and multi-pointer rollover tracking:

### What Is Logged:
- Anonymous event timing deltas (e.g., `down_to_editor_ms`, `contact_draw_cpu_ms`, `haptic_request_delay_ms`).
- Anonymized pointer slot identifiers (0–9) and physical bounding box coordinates ($dx$, $dy$).
- Anonymous aggregate counts (e.g., total keystroke count, two-thumb rollover overlap count).

### What Is Strictly Banned:
- Raw typed characters or strings.
- Word completions, corrections, or candidate selections.
- Clipboard snippets or pasteboard content.
- User application package names or field content hints.
- IP addresses, Wi-Fi MAC addresses, or device serial numbers.

---

## 3. Storage & Export Rules

- **Local Diagnostic File:** Anonymized telemetry may only be written to private internal storage (`/data/data/com.aeris.keyboard/files/aeris_continuous_telemetry.json`) when explicitly enabled during engineering diagnostics.
- **Git Tracking Prohibited:** Telemetry JSON files and benchmark outputs are strictly excluded from Git tracking via `.gitignore`.
- **Pre-Push Inspection:** All staged files are scanned before commit to ensure no telemetry files are bundled.
