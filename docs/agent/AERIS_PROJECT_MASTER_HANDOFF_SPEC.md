# Aeris Keyboard — Project Master Handoff Specification

**Specification Version:** 3.0 (Master Handoff & Continuity Authority)  
**Date:** 2026-10-07  
**Package Name:** `com.aeris.keyboard`  
**Primary Target Hardware:** Nothing Phone 3 (`A024`, Qualcomm Snapdragon 8s Gen 4, 120Hz OLED, Android 15/17)  
**Execution Authority:** Red-Team Zero-Fabrication Engineering Authority  

---

## 1. Product Mission & Design Identity

Aeris is an **Android-first, Pixel-calm keyboard and productivity experience**. It exists to deliver tactile responsiveness, fluid two-thumb typing, zero-network privacy, and national-standard Indic language intelligence without visual distraction or battery fatigue.

### Visual Hierarchy & Invariants
1. **Calm Aesthetic:** Warm light `#F7F5F0`, Charcoal dark `#202220` (surface `#161816`, keys `#323532`), Sage accent `#748C70`.
2. **Key Geometry:** Soft rect 9–10dp corner radius, 1dp subtle border, 4dp visual gutters.
3. **Restraint Invariant:** Zero bouncy spring animations, zero scale transforms, zero OLED white strobes (`#E1E0D9` strictly forbidden).
4. **Platform Identity:** Strictly native Android Material 3 / M3 Expressive. Never introduce iOS controls (Liquid Glass, Cupertino dialogs, blurred toolbars).

---

## 2. Privacy & Air-Gap Architecture

- **Zero-Network Boundary:** `android.permission.INTERNET` and `ACCESS_NETWORK_STATE` are stripped at manifest merge time.
- **On-Device Exclusivity:** All transliteration, prediction, layout compilation, and haptic dispatch operate strictly local.
- **Personal Vocabulary:** Implemented as an in-memory session-only LRU cache (`capacity = 5000`). Zero disk writes, zero SQLite databases, resets on IME process destruction.
- **Sensitive Editor Shield:** Suggestion rail collapses to 0dp; learning, autocorrect, and completions are disabled for `PHONE`, `NUMBER`, and `NUMERIC_PASSWORD`.
- **Telemetry Sanitization:** Continuous telemetry logs only anonymous deltas and pointer bounding boxes. Tracking raw user text, typed words, or clipboard data is strictly prohibited.

---

## 3. Surface & Touch Architecture

### 1. Unified Canvas Surface
- Rendered via a single unified custom `AerisKeyboardSurface` utilizing Android Canvas / RenderNode.
- Individual Compose Material Buttons or View hierarchies for keys are permanently forbidden.
- Zero object allocation per frame during continuous 120 FPS rendering.

### 2. Geometry & Target Contracts
$$\text{visualBounds} \neq \text{touchBounds}$$
- Visible keycaps have visual margins for aesthetic calmness; touch target bounds seamlessly tile with zero dead zones.
- `TouchTargetEngine` is the sole geometry authority.
- `ACTION_DOWN` locks primary key ownership. Release drift ($< 16\text{dp}$) never transfers ownership on `ACTION_UP`.
- Centroid calculation $\frac{\vec{x}_{\text{down}} + \vec{x}_{\text{up}}}{2}$ is permanently eliminated.

### 3. Contact Response vs. Semantic Commit Isolation
$$\text{contactResponse} \neq \text{semanticCommit}$$
- **Contact Response Pipeline (DOWN):** `hitTestKey()` $\to$ pointer slot write $\to$ instant haptic syscall $\to$ dirty key invalidate. Runs in $< 0.1\text{ms}$ handler CPU and $\sim 0.05\text{ms}$ draw CPU via `KeyboardBaseBitmapCache`.
- **Semantic Commit Pipeline (UP):** Tap vs long-press, swipe, and text insertion execute strictly on `ACTION_UP` via `InputConnection.commitText()`, decoupled from visual rendering.

### 4. Multi-Pointer Rollover & Order Inversion
- **Rollover Tracking:** Pointer slots (0–9) track concurrent thumb dwell times ($76\text{–}112\text{ms}$) to prevent dropped taps during rapid alternating typing.
- **Overlap Order Inversion Problem:** When the second thumb touches down before the first releases, but has a shorter dwell, standard `ACTION_UP` commit can invert character sequence (e.g. "TO" committed as "OT"). Overlap tap arbiter is designated for post-contact baseline research.

---

## 4. Language, Decoder & Model Lineage

### 1. AERX English Lexicon Authority
- **Canonical Headword Count:** Exactly `186,304` unique headwords, `13,696` deduplicated variant rows, and `711,390` Roman keys.
- **Format:** `AERX_SORTED_BINARY` packed memory-mapped asset.
- **Note:** Never claim "200k unique canonical headwords".

### 2. Hindi Neural Transliteration Engine
- **Model:** `hi-IN.onnx` quantized INT8 Key-Value Sequence-to-Sequence model (7.48M parameters, $\alpha = 0.5$).
- **Status:** **FROZEN**. Weights and architecture are permanently locked.
- **Runtime:** ONNX Runtime Mobile INT8 with sub-microsecond local trie cache lookup ($0.73\text{ µs}$ P50).

### 3. Layout Standards & Mappings
- **National Standard:** BIS IS 16350:2016 Enhanced InScript for Devanagari.
- **Provenance Discipline:** Every key mapping carries explicit provenance: `STANDARD`, `PLATFORM_ADAPTATION`, or `AERIS_EXTENSION`.

### 4. License Blockers
- **Samanantar Parallel Corpus:** Unresolved license authority. All Samanantar-derived assets remain strictly `PRIVATE / DISTRIBUTION_BLOCKED`.

---

## 5. Competitor Reference Lab & Physical Anchoring

- **Google Gboard:** Authoritative physical default geometry anchor (1110px total height, 60dp chin, 258dp canvas, 44dp toolbar, spacebar center Y=2550px).
- **Microsoft SwiftKey:** Secondary functional reference for tool depth and customization.
- **Apple iOS Keyboard:** Qualitative reference only for visual restraint and calm tap feel. Cannot serve as physical ground truth due to absence of reference iPhone hardware (`APPLE_PHYSICAL_AUTHORITY = BLOCKED`).

---

## 6. Major Experiments Ledger (F2.x Series)

| Experiment | Status | Physical Finding | Decision |
| :--- | :--- | :--- | :--- |
| **F2.1 Centroid Override** | REVERTED | Caused adjacent key mispresses on fast flick release. | Enforce DOWN-based ownership. |
| **F2.4 Averaged Geometry** | REVERTED | Midpoint between Gboard and SwiftKey felt unnatural. | Anchor default directly to Gboard. |
| **F2.9 Glass Bubble Press FX** | REVERTED | Visual animations caused visual fatigue and perceived lag. | Eliminate bubble; enforce static geometry. |
| **F2.11 12dp Drift Hysteresis**| REVERTED | Allowed release slide to retarget keys unintentionally. | Strict DOWN ownership locked. |
| **F2.12B Direct MotionEvent** | REVERTED | Degraded tactile haptic consistency and jitter. | Keep Compose `pointerInput` baseline. |
| **F2.15 One-Frame Ack Flash** | REVERTED | Strobe to `#E1E0D9` produced glaring OLED flash. | Permanent removal; dark tonal ack only. |
| **F2.15R5 Bitmap Cache Ack** | **DEPLOYED** | Crushed draw CPU from $2.14\text{ms}$ to $\sim 0.05\text{ms}$. Zero full-surface leaks. | **Active Candidate for Evaluation.** |

---

## 7. Current Active Phase & Immediate Next Action

- **Current Program:** **Program F2.15R5 — Contact-Overlay Draw Cost Optimization & Blind 3-Candidate Testing**.
- **Current Deployed Artifact:** `app-baseApp-debug.apk` installed and running on Nothing Phone 3 (`A024`).
- **Active Test:** Blind physical typing evaluation across:
  - **Candidate 0:** Visual OFF diagnostic baseline.
  - **Candidate 2:** Restrained dark tonal ack (~2% lift, `#323532` $\to$ `#383B38`).
  - **Candidate 3:** Slightly stronger restrained dark tonal ack (~4% lift, `#323532` $\to$ `#404340`).
- **Immediate Task:** Record physical human typist preference.

---

## 8. Strict Engineering Stop Rules

1. **DO NOT MODIFY KEYBOARD GEOMETRY** until contact baseline is physically approved.
2. **DO NOT RETRAIN OR MUTATE** Hindi neural model, Ranker V3, or AERX lexicon.
3. **DO NOT EXECUTE STEP 10** (Competitive Typing Benchmark) until contact feel is approved.
4. **DO NOT UNMASK** candidate technical descriptors in the UI.
5. **NEVER COMMIT OR PUSH** credentials, keystores, or raw user text.
