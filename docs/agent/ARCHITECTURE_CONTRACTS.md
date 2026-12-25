# Aeris Project Continuity — Architecture Contracts & Invariants

**Authoritative References:** [02-reference-design-architecture.md](file:///docs/02-reference-design-architecture.md), [03-architecture-specification.md](file:///docs/03-architecture-specification.md), [AGENTS.md](file:///AGENTS.md)  
**Status:** Permanent Invariants (Strictly enforceable across all sessions; cannot be overridden by external guidelines or conversation context)

---

## 1. Design & Authority Hierarchy

1. **[02-reference-design-architecture.md](file:///docs/02-reference-design-architecture.md)** — Source of truth for visual identity, calmness, and character.
2. **[03-architecture-specification.md](file:///docs/03-architecture-specification.md)** — Source of truth for system boundaries, IME lifecycle, engine contracts.
3. **Aeris Approved Tokens & Geometry** — Warm Light `#F7F5F0`, Charcoal Dark `#202220`, Sage `#748C70`, Soft Rect 9–10dp radius.
4. **Android Material 3 & M3 Expressive Guidance** — Foundation for Settings companion app and host UI.
5. **Taste Review Discipline** — Spacing scale, typography restraint, anti-generic review (strictly prohibited from mutating Canvas/IME architecture).
6. **Apple HIG Review Discipline** — Accessibility, WCAG contrast, minimum touch areas only (strictly prohibited from introducing iOS visual language).

---

## 2. Platform & System Boundaries

### Invariant 1: Zero-Network Privacy Boundary
- `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are strictly forbidden and removed via manifest merger rules (`tools:node="remove"`).
- 100% of prediction, transliteration, learning, and layout processing executes locally on-device.
- Zero network telemetry, zero cloud sync, zero socket creation.

### Invariant 2: Runtime Authority Division
- **Kotlin / JVM Android production runtime** is the **sole authority** for layout geometry, touch target hit-testing, candidate ranking, predictive decoding, and IME lifecycle events.
- **Python scripts** (`scratch/`, `scripts/`, `training/`) are strictly for offline research, corpus hygiene, and offline telemetry analysis. Python code must never be introduced into the runtime keypress path or treated as production ranking authority.

### Invariant 3: Single Unified Canvas Renderer
- The entire keyboard surface is rendered via a single custom `AerisKeyboardSurface` using Android Canvas / RenderNode.
- **NEVER** replace `AerisKeyboardSurface` with individual Compose Material Buttons or View hierarchies for keys.
- Drawing passes must maintain **zero memory allocation** per frame to guarantee 120 FPS frame stability without garbage collection jitter.

### Invariant 4: Touch vs. Visual Target Separation
$$\text{visualBounds} \neq \text{touchBounds}$$
- Visible keycaps are separated by visual gutters ($4.0$ dp / $10.5$ px) for clarity and calm aesthetics.
- Touch boundaries seamlessly tile across the keyboard surface with **zero dead touch zones**.
- Never use visual key bounds directly as hit-testing touch targets.

### Invariant 5: DOWN-Based Touch Ownership
- Key ownership is established and locked on `ACTION_DOWN`.
- Normal tap release drift ($< 16$ dp) is **never permitted** to transfer key ownership to adjacent keys on `ACTION_UP`.
- Contact Centroid override $\vec{x}_{\text{centroid}} = \frac{\vec{x}_{\text{down}} + \vec{x}_{\text{up}}}{2}$ is **permanently eliminated** from `InputSessionController`.

---

## 3. Editor & Interaction Contracts

### Invariant 6: Editor Precedence Contract
$$\text{EDITOR\_LAYOUT\_MODE} > \text{LANGUAGE\_BINDING} > \text{USER\_LAYOUT\_PREFERENCE}$$
- `PHONE`, `NUMBER`, and `NUMERIC_PASSWORD` editor sessions strictly enforce their dedicated keypad contracts.
- Language switching, user layout overrides, and predictive models are **strictly forbidden** from superseding phone/numeric keypad modes.
- Suggestion rail **must remain collapsed at 0dp** during phone/number sessions.
- In-memory personal learning, autocorrect, and grammar tracking are **strictly disabled** in sensitive fields.
- Regression suite `EditorSpecificLayoutPrecedenceTest.kt` must maintain 100% pass rate after every multilingual or layout edit.

### Invariant 7: Emergency Pipeline Fallback
- `EmergencyLayout` is the zero-disk-I/O, pipeline-independent, in-memory safety fallback.
- Must remain accessible and bootable under severe resource exhaustion, corrupted pack state, or asset loading failures.

### Invariant 8: Personal Vocabulary V1 Policy
```ini
PERSONAL_VOCABULARY_V1_POLICY = SESSION_ONLY
PERSISTENT_AUTOMATIC_LEARNING = DEFER_POST_LAUNCH
PERSONAL_VOCABULARY_CLOUD_SYNC = FORBIDDEN
AUTOMATIC_LEARNED_WORD_DISK_PERSISTENCE = ZERO
```
- Learned words are stored strictly in memory (`InMemoryPersonalVocabularyStore` LRU cache, capacity 5,000).
- Words live exclusively in process heap memory and reset on process restart. Zero disk I/O, zero SQLite storage.
- Active strictly for English normal text sessions; Indic languages and sensitive editors enforce `learningAllowed = false`.

### Invariant 9: Transliteration Mode Isolation
- **Natural Mode**, **Smart Mode**, and **ITRANS Mode** must remain strictly partitioned.
- Natural Mode prioritizes conversational phonetic transliteration; Smart Mode dynamically balances Latin preservation and Devanagari transliteration; ITRANS Mode enforces deterministic rule-based classical transliteration.
- Candidate lattices and rankers must never leak state across mode boundaries.

### Invariant 10: Primary Physical Default Geometry Baseline
- **Google Gboard on the same Nothing Phone 3 (`A024`)** is the primary authority for default physical keyboard geometry (total height, row heights, and reach).
- Averaging Gboard and SwiftKey into an arbitrary middle geometry is **strictly prohibited**.
- Microsoft SwiftKey is the secondary reference for tool depth, accessibility, and customization patterns.
- Apple Keyboard is qualitative reference only for visual restraint, calm typography, and clean press response.

### Invariant 11: In-Keyboard Feature Surface Contract
- In-keyboard tools (Emoji picker, Clipboard sandbox, Cursor D-pad, Themes, Voice) and Quick Settings must execute **INSIDE THE IME SURFACE**.
- Having settings or tools exist only in the companion application does not satisfy keyboard feature parity.

### Invariant 12: Contact Response vs. Semantic Commit Isolation
$$\text{contactResponse} \neq \text{semanticCommit}$$
- Touch visual/haptic acknowledgement operates on an isolated `ACTION_DOWN` fast path ($\le 0.05\text{ms}$ draw CPU via base bitmap cache; $< 0.1\text{ms}$ handler CPU).
- Semantic character commit resolves strictly on `ACTION_UP` (or gesture completion), decoupled from visual rendering.
- Each pointer clears its own feedback on release. Quick letters, Space and ordinary text Backspace taps keep DOWN order when releases overlap. A Space gesture or repeating delete must stop blocking queued taps. Cancellation must release the ordering dependency without committing the cancelled key.
- An intervening character ends the previous double-space window. Only consecutive spaces may trigger the period shortcut.
- Measure visible response using the presented IME or editor frame. A callback or accepted haptic request alone cannot establish visible or tactile timing.

### Invariant 13: Top-K Evidence is Decoder-Only Spatial Evidence
- `Top-K` touch spatial distributions (`topKSpatial`) serve exclusively as candidate evidence for the language model decoder.
- `Top-K` spatial evidence is strictly prohibited from mutating or re-routing the physical key owned on `ACTION_DOWN`.
- Centroid overrides ($\vec{x}_{\text{centroid}}$) are permanently eliminated.
- Exclude the primary key by identity. A different key can have zero relative spatial cost when likelihoods tie or the cost is clamped.
- The English decoder may offer a dictionary-backed repeated letter for an unknown short token with aligned touch evidence and corrections enabled. This offer requires explicit selection. The separator policy remains independent.
- A newer prediction revision may displace an older pending revision. This overflow policy applies only to prediction work. Every accepted physical tap still follows the input session's ordering and cancellation rules.

### Invariant 14: Press FX Non-Interference Contract
- Visual press feedback (contact overlays, popups, bubbles) may not mutate input semantics, alter event order, or delay `InputConnection` calls.
- Press geometry remains rock-solid: zero scaling, zero bouncing, zero white flashing (`#E1E0D9` strictly forbidden).

### Invariant 15: Zero-Blocking Hot-Path Contract
- Zero disk I/O, zero database queries, zero network calls, and zero heavy neural inference on the UI touch event handler thread.
- Provisional touch evidence must be consumed asynchronously (`Dispatchers.Default`) without delaying `ContactFeedbackEngine`.

### Invariant 16: Privacy Telemetry Contract
- Telemetry logs strictly anonymous timestamps, timing deltas, and multi-pointer rollover counts.
- Raw typed characters, word strings, user text, and clipboard dumps are **PERMANENTLY FORBIDDEN** from telemetry storage and Git tracking.

### Invariant 17: Human Physical Authority for Feel Gates
- Perceived typing flow, touch smoothness, and haptic crispness must be validated on physical target hardware by genuine human thumb typing.
- Automated cadence or stress simulations represent structural integrity tests only; they cannot override human physical rejection.

---

## 4. Scope Limits & Explicit Stop Rules

| Scope Item | Status | Rule |
| :--- | :--- | :--- |
| **Phase 4D** | **STRICTLY PROHIBITED** | `PHASE_4D_ACCESSIBILITY_AND_UI_HARDENING` must not be started without explicit user authorization. |
| **Step 10 (Competitive Typing Benchmark)** | **STOPPED / HALTED** | Must not be started until Fast Track F2.5 is approved by human user. |
| **Step 11 (Confidence Abstention)** | **FROZEN** | Not implemented or started until reopened. |
| **Neural Model Retraining** | **LOCKED** | `hi-IN.onnx` sequence-to-sequence model and weights are permanently locked. No retraining. |
| **iOS / Web Styling** | **STRICTLY PROHIBITED** | No Liquid Glass, blurred iOS toolbars, Cupertino controls, or CSS/web animations. |

