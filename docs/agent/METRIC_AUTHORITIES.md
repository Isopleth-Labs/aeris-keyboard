# Aeris Project Continuity — Canonical Metric Authorities Ledger

**Authoritative Rule:** Never silently merge incompatible metrics. For every metric that has evolved, had multiple definitions, or possessed conflicting historical values across reports, this ledger establishes the **sole canonical truth**, its exact measurement condition, and the explicit deprecation rationale for earlier numbers.

---

### 1. `NAME_HALLUCINATION_RATE` / `UNKNOWN_NAME_PHONETIC_TOP1`

| Attribute | Specification |
| :--- | :--- |
| **METRIC_NAME** | `NAME_HALLUCINATION_RATE` |
| **CANONICAL_VALUE** | **`0.28%`** (3 / 1,085 items) for pure akshara hallucinations lacking dictionary backing in production runtime |
| **AUTHORITY_DATASET** | `NEGATIVE_CONTROL_ENGLISH_V1` (1,085 held-out English tokens) |
| **MODE** | Production transliteration decoding with full AERX lexicon active |
| **RUNTIME** | Kotlin / JVM Android production runtime (`com.aeris.engine.input`) |
| **VERSION** | Phase 8 Step 8.6 Frozen V3 |
| **DEPRECATED_VALUES** | - **`15.58%`** (169 / 1,085 items in Step 8.5)<br>- **`0.0%`** (Phase 6 preliminary held-out claim)<br>- **`81.59%`** (Step 1 raw unknown name miss rate) |
| **WHY_DEPRECATED** | - `15.58%` was measured in an isolated evaluation where any candidate without `{EXACT_LEXICON, PROPER_NAME, ROMAN_VAR}` was classified as phonetic, ignoring broad dictionary co-tags present in Kotlin runtime.<br>- `0.0%` was measured on a tiny 50-word curated test set with dictionary leakage.<br>- Reconciled in [PHASE8_STEP8_6_FINAL_METRIC_RECONCILIATION.md](file:///reports/hindi_decoder_v2/PHASE8_STEP8_6_FINAL_METRIC_RECONCILIATION.md). |

---

### 2. `CODE_SWITCH_LATIN_PRESERVATION_RECALL`

| Attribute | Specification |
| :--- | :--- |
| **METRIC_NAME** | `CODE_SWITCH_LATIN_PRESERVATION_RECALL` |
| **CANONICAL_VALUE** | **`6.38%`** (Catastrophic Devanagari bias on unconstrained code-switch sentences) |
| **AUTHORITY_DATASET** | `PHASE7_DIAGNOSTIC_REGRESSION_AUTHORITY_V1` (5,120 held-out sentences, 6,400 code-switch tokens, zero-oracle) |
| **MODE** | Zero-oracle probabilistic code-switching without ground-truth script hints |
| **RUNTIME** | Kotlin / JVM Android production runtime |
| **VERSION** | Phase 7 / Phase 8 Step 1 |
| **DEPRECATED_VALUES** | - **`100.00%`** (15,260 / 15,260 tokens in Phase 6 Hinglish benchmark)<br>- **`96.00%`** (24 / 25 tokens in Phase 6 20-sentence toy diagnostic) |
| **WHY_DEPRECATED** | The Phase 6 33,313-token benchmark had massive oracle data leakage (`CODE_SWITCH_ORACLE_LEAK_COUNT = 33,313`), where the ground-truth script was leaked to the classifier. It was formally deprecated and barred from release claims in Phase 7. |

---

### 3. `GEMINATE_CONSONANT_CORRUPTION_RATE`

| Attribute | Specification |
| :--- | :--- |
| **METRIC_NAME** | `GEMINATE_CONSONANT_CORRUPTION_RATE` |
| **CANONICAL_VALUE** | **`0.00%`** (0 / 48 legitimate Hindi geminate tokens corrupted) |
| **AUTHORITY_DATASET** | `HINDI_GEMINATE_PRESERVATION_SET_V1` (`patta`, `chammach`, `kutta`, `dhakka`, etc.) |
| **MODE** | Non-destructive multi-hypothesis normalization (`NormalizedRomanHypothesis`) |
| **RUNTIME** | Kotlin / JVM `RomanInputNormalizer.kt` |
| **VERSION** | Phase 8 Step 2 |
| **DEPRECATED_VALUES** | - **`50.00%`** (Phase 7 audit)<br>- **`93.75%`** (Phase 8 Step 1 baseline) |
| **WHY_DEPRECATED** | Older normalizer naively collapsed repeated characters via destructive regex (`s/(.)\1+/$1/g`), corrupting valid Hindi double consonants into single consonants (`patta` $\to$ `pata`). Replaced by bounded multi-hypothesis generator preserving raw Roman at index 0. |

---

### 4. `PORTRAIT_KEYBOARD_DEFAULT_HEIGHT`

| Attribute | Specification |
| :--- | :--- |
| **METRIC_NAME** | `PORTRAIT_KEYBOARD_DEFAULT_HEIGHT` |
| **CANONICAL_VALUE** | **`242.0 dp`** (Number Row OFF) / **`284.0 dp`** (Number Row ON) matching Google Gboard physical baseline on Nothing Phone 3 |
| **AUTHORITY_DATASET** | Nothing Phone 3 (`A024`, 420.0 dp viewport width, 480 dpi, Android 17 / API 37) |
| **MODE** | Portrait, docked, standard full-width |
| **RUNTIME** | `com.aeris.keyboard/com.aeris.ime.service.AerisInputMethodService` |
| **VERSION** | Fast Track F2.5 (Current Active Authority) |
| **DEPRECATED_VALUES** | - **`260.0 dp`** (Release Blocker R1 preliminary calibration)<br>- **`273.7 dp`** (F2.3/F2.4 averaged Gboard-SwiftKey midpoint) |
| **WHY_DEPRECATED** | - Averaging Gboard (248.3dp/284dp) and SwiftKey (299dp) produced an unnatural middle geometry that typists rejected as feeling mismatched to standard Android reach.<br>- User specifically ordered default geometry locked to Gboard on Nothing Phone 3. |

---

### 5. `TOUCH_TARGET_ACCURACY_STRATEGY`

| Attribute | Specification |
| :--- | :--- |
| **METRIC_NAME** | `TOUCH_TARGET_ACCURACY_STRATEGY` |
| **CANONICAL_VALUE** | **`DOWN_BASED_OWNERSHIP`** (100.0% target accuracy on 250 human touches on Nothing Phone 3) |
| **AUTHORITY_DATASET** | `HUMAN_TARGET_TAP_BENCHMARK_250` captured on Nothing Phone 3 (`A024`) |
| **MODE** | Real dark IME production service in `Normal Text` field |
| **RUNTIME** | `InputSessionController.kt` + `AerisKeyboardSurface.kt` |
| **VERSION** | Fast Track F2.1 |
| **DEPRECATED_VALUES** | - **`STABLE_CENTROID_OVERRIDE`** ($\frac{\vec{x}_{\text{down}} + \vec{x}_{\text{up}}}{2}$)<br>- **`UP_ONLY_RESOLUTION`** (99.75% overall, 3.82% error on fast release) |
| **WHY_DEPRECATED** | The "Stable Centroid" hypothesis claimed averaging DOWN and UP contact coordinates eliminated adjacent-key errors. In reality, human thumb release drift ($4\text{–}15$ dp) during fast typing shifted the centroid into neighboring key bounding boxes, actively turning correct DOWN taps into neighbor errors. Centroid was permanently eliminated. |

---

### 6. `REAL_HUMAN_ALPHA_OBSERVATION_TOKENS`

| Attribute | Specification |
| :--- | :--- |
| **METRIC_NAME** | `REAL_HUMAN_ALPHA_OBSERVATION_TOKENS` |
| **CANONICAL_VALUE** | **`PENDING_HUMAN_SESSION`** (Target $\ge 500$ genuinely finger-typed words by human operator) |
| **AUTHORITY_DATASET** | `AlphaObservationRecorder` on physical Nothing Phone 3 (`A024`) |
| **MODE** | Live unconstrained natural typing in real dark production IME |
| **RUNTIME** | On-device Android runtime |
| **VERSION** | Fast Track F1.3 |
| **DEPRECATED_VALUES** | - **`345 Real Human Tokens`** (Claimed in preliminary F1.2B report) |
| **WHY_DEPRECATED** | Terminology audit revealed the 345 tokens were generated via automated instrumented test script (`NothingPhone3PhysicalRawFirstSmokeTest.kt`). While valid for driver integration, automated ADB injection does not constitute human typing. Metric renamed to `PHYSICAL_ON_DEVICE_INSTRUMENTATION`. |

---

### 7. `FEATURE_PARITY_PERCENTAGE`

| Attribute | Specification |
| :--- | :--- |
| **METRIC_NAME** | `FEATURE_PARITY_PERCENTAGE` |
| **CANONICAL_VALUE** | **`DIAGNOSTIC_QUALITATIVE_MATRIX`** (No aggregated single numeric parity percentage is permitted) |
| **AUTHORITY_DATASET** | Competitive Feature Parity Matrix across Gboard, SwiftKey, and Aeris on Nothing Phone 3 |
| **MODE** | Matched Modes (Number Row OFF vs ON) |
| **RUNTIME** | IME Surface + Settings |
| **VERSION** | Fast Track F2.5 |
| **DEPRECATED_VALUES** | - **`100% PARITY`** across 25 features (Claimed in F2.4 report) |
| **WHY_DEPRECATED** | User explicitly rejected F2.4 closure: the report conflated "within competitor dimensional range" with physical parity, and treated empty tool shells/icons as feature parity. F2.5 reopens parity gates as `FAIL_OPEN` until in-keyboard functional tool usage and physical sizing are verified. |

---

### 8. `TRANSLITERATION_LEXICON_LOOKUP_LATENCY`

| Attribute | Specification |
| :--- | :--- |
| **METRIC_NAME** | `TRANSLITERATION_LEXICON_LOOKUP_LATENCY` |
| **CANONICAL_VALUE** | **`0.73 µs P50 / 1.35 µs P95`** (Local Lexicon Layer `HINDI_LOCAL_LEXICON_V1`) |
| **AUTHORITY_DATASET** | `NothingPhoneLexiconBenchmarkTest` on Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, 100,000 iterations) |
| **MODE** | Memory-mapped binary trie lookup |
| **RUNTIME** | Kotlin Android runtime (`input-engine`) |
| **VERSION** | Phase 3F-B |
| **DEPRECATED_VALUES** | - **`55.0 µs P50 / 125.1 µs P95`** (Phase 6 multi-stage V2 pipeline)<br>- **`8.30 µs P50 / 11.90 µs P95`** (Release Blocker R1 `AERX_SORTED_BINARY` 200k) |
| **WHY_DEPRECATED** | - Phase 6 included unoptimized multi-source candidate generation and Python bridge overhead.<br>- R1 was measured across the entire 35MB 200,000-word vocabulary; Phase 3F-B local lexicon represents the ultra-lean on-device shipping layer. |

---

### 9. `SENTENCE_TYPING_ACCURACY_METRIC`

| Attribute | Specification |
| :--- | :--- |
| **METRIC_NAME** | `SENTENCE_TYPING_ACCURACY_METRIC` |
| **CANONICAL_VALUE** | **`WORD_TOP1_ERROR_RATE = 40.24%`** (`WORD_TOP1_ACCURACY = 59.76%`, `WORD_TOP3_ACCURACY = 74.88%`) |
| **AUTHORITY_DATASET** | `SentenceLevelBenchmarkTest.kt` (200 conversational Hindi/Hinglish sentences, 1,399 words) |
| **MODE** | Multi-signal decoding with beam width 3, $\alpha = 0.5$ |
| **RUNTIME** | Kotlin / JVM input-engine |
| **VERSION** | Phase 7 / Phase 8 |
| **DEPRECATED_VALUES** | - **`SENTENCE_WER = 40.24%`** |
| **WHY_DEPRECATED** | Methodological error: computing $(1 - \text{Top1 Word Accuracy})$ yields Word Top-1 Error Rate, not Word Error Rate (WER). Standard WER requires token sequence Levenshtein edit distance accounting for insertions, deletions, and substitutions. Metric formally renamed in Phase 7. |

---

### 10. `TOUCH_AND_LATENCY_METRIC_FRAMEWORK` (Clock Origin Disambiguation)

**RULE:** Never compare metrics with different clock origins as if equivalent.

| Metric Stage | Clock Origin | Measuring Instrument | Canonical Nothing Phone 3 P95 | Interpretation / Boundary |
| :--- | :--- | :--- | :--- | :--- |
| **1. Handler CPU Duration** | Callback entry (`System.nanoTime()`) | JVM `System.nanoTime()` delta | **$< 0.10\text{ ms}$** (DOWN)<br>**$< 0.15\text{ ms}$** (UP) | Measures internal CPU work in `InputSessionController`. Does NOT represent perceived glass latency. |
| **2. Event-Time $\to$ Handler** | Hardware `MotionEvent.getEventTimeNanos()` | Delta to callback entry | **$4.6\text{–}5.1\text{ ms}$** | Android OS input dispatch & Choreographer queuing queue delay. |
| **3. Event-Time $\to$ Haptic Request** | Hardware `MotionEvent.getEventTimeNanos()` | Delta to `Vibrator.vibrate()` call | **$5.4\text{–}6.0\text{ ms}$** | Hardware event arrival until vibrator IPC syscall is initiated. |
| **4. Physical Actuator Onset** | Physical thumb glass contact | Piezo accelerometer / external sensor | **UNKNOWN** | Actuator physical rise-time delay (requires physical lab rig). |
| **5. Contact-Overlay Draw CPU** | Surface `onDraw()` start | Android Canvas recording time | **$\sim 0.05\text{ ms}$** ($P_{95}$) | Canvas draw cost. Crushed from $2.14\text{ms}$ via `KeyboardBaseBitmapCache`. |
| **6. Render Callback $\to$ Frame Present** | Frame draw request | Display subsystem / SurfaceFlinger | **$8.3\text{ ms}$** (120Hz VSYNC frame horizon) | Android presentation pipeline to OLED panel emission. |
| **7. Physical Visible-Pixel Onset** | Physical thumb glass contact | High-speed 960 FPS camera capture | **BLOCKED_NO_HIGH_SPEED_CAMERA** | True photon emission time on glass display. |
| **8. $\text{UP} \to \text{InputConnection}$** | `MotionEvent.ACTION_UP` timestamp | Delta to `commitText()` call | **$\le 1.1\text{ ms}$** | Editor commit dispatch latency, isolated from contact ack. |
| **9. $\text{DOWN} \to \text{Editor Mutation}$** | `MotionEvent.ACTION_DOWN` timestamp | Delta to text change | **$112\text{–}116\text{ ms}$** ($P_{95}$) | Total human dwell ($76\text{–}112\text{ms}$) + UP processing ($1\text{ms}$). |
| **10. Perceived Human Feel** | Human typing session on device | Physical human typist evaluation | **PHYSICAL_USER_AUTHORITY** | Qualitative verdict: flow, calmness, fatigue, sticking, catching. |

