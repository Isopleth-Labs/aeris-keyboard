# Aeris Project Continuity — Material Decisions Ledger

**Guidelines:** Append dated material decisions only. Every entry must state the explicit decision and the concrete rationale/evidence. Do not log ephemeral command history or intermediate debugging output.

---

### 2026-10-01
**Decision:**  
Google Gboard on the same Nothing Phone 3 (`A024`) is the primary physical default geometry baseline.

**Reason:**  
Averaging Gboard and SwiftKey in F2.3/F2.4 produced an arbitrary middle geometry that the user still rejected physically. Locking default dimensions directly to the same-device Gboard baseline provides an authoritative physical target for row heights, gap spacing, and overall thumb reach.

---

### 2026-10-01
**Decision:**  
In-keyboard tools and Quick Settings must execute directly inside the IME surface, not merely in the companion application.

**Reason:**  
The user specifically rejected declaring parity based on settings or features residing only in the external companion app. A typist expects quick settings, emoji selection, clipboard access, and cursor editing to be accessible without leaving their active text field.

---

### 2026-10-01
**Decision:**  
Invalidate and reopen the F2.4 "100% Parity" status declarations (`HI_VISUAL_FEEL_STATUS = FAIL_OPEN`, `HI_PHYSICAL_SIZE_STATUS = FAIL_OPEN`, `HI_IN_IME_FEATURE_PARITY_STATUS = FAIL_OPEN`).

**Reason:**  
The F2.4 report prematurely treated "within competitor dimensional range" as physical parity, and treated tool icon shells as feature parity. Parity gates must remain fail-open until real in-IME tool usage and physical sizing are verified on the target device.

---

### 2026-10-01
**Decision:**  
Elimination of contact centroid override in favor of pure DOWN-based key ownership in `InputSessionController.kt`.

**Reason:**  
Empirical investigation of fast thumb typing on Nothing Phone 3 revealed that thumb release drift ($4\text{–}15$ dp) during `ACTION_UP` shifted the contact centroid $\frac{\vec{x}_{\text{down}} + \vec{x}_{\text{up}}}{2}$ into adjacent key bounds. Centroid override was actively converting correct DOWN taps into neighbor errors. Locking key ownership to `ACTION_DOWN` (with normal tap drift $<16$ dp) achieved 100% target accuracy across 250 test touches.

---

### 2026-10-01
**Decision:**  
Elimination of $0.97\times$ keycap press shrinkage; lock keycap geometry and typography permanently to $1.00\times$ scale.

**Reason:**  
Scaling keycaps down on DOWN and expanding on UP created visual jitter and abrupt typography movement during rapid typing sequences. Press feedback is now provided exclusively via instantaneous `#353835` tonal surface illumination, matching Gboard's calm, bounce-free press response.

---

### 2026-10-01
**Decision:**  
Adopt 6-key bottom row architecture with dedicated vector emoji key.

**Reason:**  
The older 5-key bottom row lacked a dedicated emoji toggle and featured an excessively wide spacebar prone to corner mis-taps. The 6-key layout (`?123` [1.30f], `,` [0.95f], `😊` [0.95f], Space [4.40f / 173dp], `.` [0.95f], `↵` [1.45f]) balances spacebar reach and provides standard emoji access. Canvas vector rendering replaces the crude text smiley symbol.

---

### 2026-10-01
**Decision:**  
Distributed 7-tool top rail with active typing prediction swap.

**Reason:**  
The idle toolbar had a 60% empty void on 420dp displays by clustering four icons on the left. The distributed 7-tool rail (`[::]`, `[😊]`, `[📋]`, `[✏️]`, `[🎨]`, `[⚙️]`, `[🎙️]`) utilizes the full width, and immediately swaps to a 3-candidate prediction strip upon the first alpha keypress.

---

### 2026-10-01
**Decision:**  
Dynamic suppression of secondary digit superscripts under active Number Row.

**Reason:**  
When the dedicated 42dp digit row was enabled, Row 1 alpha keys (`q..p`) redundantly showed superscript digits `1..0`, creating visual clutter and cognitive overhead. Superscripts now render only when the Number Row is disabled.

---

### 2026-09-30
**Decision:**  
Designate F1.2B 345 tokens as `PHYSICAL_ON_DEVICE_INSTRUMENTATION` and decouple from human typing observation.

**Reason:**  
The 345 tokens were generated via automated instrumented test script (`NothingPhone3PhysicalRawFirstSmokeTest.kt`). While valid for device driver and IME lifecycle verification, automated input must never be conflated with genuine human finger typing.

---

### 2026-09-30
**Decision:**  
Session-only in-memory personal vocabulary architecture (`InMemoryPersonalVocabularyStore`).

**Reason:**  
Product required adaptive suggestions without violating the strict zero-disk-I/O and privacy invariants. Learned words reside strictly in a 5,000-word heap LRU cache that resets on process death. Strictly excluded from sensitive inputs (`PASSWORD`, `PHONE`, `NUMBER`, incognito).

---

### 2026-09-29
**Decision:**  
Optional native keypress sound using `AudioManager.playSoundEffect(FX_KEYPRESS_STANDARD)`, default OFF for V1.

**Reason:**  
Provides system-integrated audio feedback for users who prefer it, while preserving complete silence in secure/password editors. Repeat backspace ticks suppress audio to prevent 50ms audio click spam. Decoupled completely from haptics.

---

### 2026-09-28
**Decision:**  
Formally deprecate the 33,313-token Hinglish benchmark and replace with disjoint `PHASE7_DIAGNOSTIC_REGRESSION_AUTHORITY_V1`.

**Reason:**  
Phase 7 audit revealed the 33k Hinglish benchmark was contaminated by oracle information (`CODE_SWITCH_ORACLE_LEAK_COUNT = 33313`). It was formally barred from release evidence.

---

### 2026-09-28
**Decision:**  
Adopt non-destructive multi-hypothesis normalization (`NormalizedRomanHypothesis`) in `RomanInputNormalizer.kt`.

**Reason:**  
Destructive single-string normalizer collapsed legitimate Hindi geminate double consonants (`patta` $\to$ `pata`) at an unacceptable 50%–93.75% error rate. Multi-hypothesis generation preserves raw Roman at index 0 and limits variations to $\le 3$, achieving 0.00% geminate corruption.

---

### 2026-09-25
**Decision:**  
Layer in-memory local candidate lexicon (`HINDI_LOCAL_LEXICON_V1`) over frozen quantized neural runtime.

**Reason:**  
Direct neural beam decoding incurred unnecessary latency on common words. Local lexicon priority achieves $0.73$ µs P50 lookup, 100% Top-1 on high-confidence words, and exact $0.00$ pp raw neural miss parity.

---

### 2026-09-20
**Decision:**  
Establish immutable editor layout precedence hierarchy: `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE`.

**Reason:**  
Multilingual switching and user layout customization risked corrupting specialized dialer or numeric password keypads. Verified via mandatory regression test `EditorSpecificLayoutPrecedenceTest.kt`.
