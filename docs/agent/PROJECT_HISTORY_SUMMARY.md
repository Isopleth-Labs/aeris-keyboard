# Aeris Project Continuity — Comprehensive Project History Summary

**Authoritative Source:** Repository Ground Truth (reconstructed from git lineage, reports, benchmark JSON, and source code)  
**Last Updated:** 2026-10-02  
**Purpose:** Reusable, durable project history for all future agent sessions.

---

## Chronological Project History

```text
Phase 1: Gesture Engine & Gboard Baseline (7f653ec)
   │
Phase 2A: English Prediction Core (2536cde)
   │
Phase 2B / 2B.1b: Hindi Enhanced InScript Core & BIS IS 16350 Traceability
   │
Phase 3 (3A–3F-B): Neural Transliteration Engine & Local Lexicon Layer
   │
Phase 3G–3K: Multilingual Expansion (Marathi, Gujarati, Punjabi)
   │
Phase 4A / 4B: Release Safety Baseline & Zero-Network Boundary Certification
   │
Phase 4C (4C-1–4C-5): Core UX, Personal Vocabulary V1, Optional Keypress Sound
   │
Release Blocker R1 & Hindi 200k Lexicon (AERX Binary Format)
   │
Phase 8: Hindi Decoder V2 Quality Hardening (Steps 1–8.6)
   │
Fast Track F1 (F1–F1.3): Transliteration Accuracy, Intent Modes & Alpha Observation
   │
Fast Track F2 (F2–F2.4): Physical Feel, DOWN-Based Ownership & Visual Parity
   │
Fast Track F2.5: Real IME Surface Parity, Gboard Physical Baseline & In-IME Tools (ACTIVE)
```

---

### Phase 1: Gesture Engine & Physical Baseline
- **Objective:** Implement smooth spacebar cursor navigation (space glide) and backspace hold/drag deletion with parity against Google Gboard.
- **Important Implementation:** Implemented touch velocity tracking, gesture deadband filters, and cursor position interpolation in `gesture-engine`.
- **Result:** Space glide achieved fluid 1:1 character tracking; swipe delete allowed smooth multi-word selection with boundary-snapped deletion.
- **Failed Approach:** Attempted continuous variable-speed cursor acceleration without deadbands; resulted in erratic cursor jumps during normal spacebar tapping.
- **Accepted Decision:** Added a 12dp horizontal deadband before initiating cursor glide; calibrated gesture friction to match Gboard physical baseline on Android.
- **Authority Type:** **Canonical** (Commit `7f653ec`).

---

### Phase 2A: English Prediction Core
- **Objective:** Build an ultra-fast, on-device next-word and completion engine for English with strict privacy isolation.
- **Important Implementation:** Packed binary trie lexicon, compressed sparse bigram language model, and zero-allocation lookup pipelines in `prediction-engine`.
- **Result:** Cold startup $< 25$ ms, P95 completion latency $< 1.2$ ms, 0 disk I/O on active keypress path.
- **Failed Approach:** Dynamic runtime SQLite queries for unigram/bigram frequency scoring; caused frequent GC pauses and skipped frames during rapid typing.
- **Accepted Decision:** Pre-compiled static binary assets memory-mapped into heap (`EnglishLexiconPipeline.kt`).
- **Authority Type:** **Canonical** (Commit `2536cde`).

---

### Phase 2B & 2B.1b: Hindi Enhanced InScript Core & Provenance
- **Objective:** Provide authoritative Devanagari InScript keyboard layout complying with national standards.
- **Important Implementation:** Integrated BIS IS 16350:2016 Enhanced InScript standard with 11-column mobile geometry adaptation; established the Aeris Language Source Policy & Provenance Framework; implemented Unicode normalization and conjunct/halant decomposition tests.
- **Result:** 100% pass on 45 Unicode correctness and backspace decomposition test suites. Zero glyph clipping on display.
- **Failed Approach:** Sourcing mappings from open web community tables and screenshot scraping; found dozens of conflicting, non-standard glyph placements.
- **Accepted Decision:** Established strict provenance hierarchy: BIS IS 16350:2016 $\to$ MeitY TDIL $\to$ C-DAC GIST $\to$ CLDR. Every key mapping tagged `STANDARD`, `PLATFORM_ADAPTATION`, or `AERIS_EXTENSION`.
- **Authority Type:** **Canonical** (`docs/23` through `docs/26`).

---

### Phase 3 (3A through 3F-B): Neural Transliteration & Local Lexicon Layer
- **Objective:** Deploy high-accuracy Roman $\to$ Devanagari neural transliteration on mobile hardware within a strict 15MB APK budget.
- **Important Implementation:** Sequence-to-sequence model quantized to INT8 with KV-cache optimization (`hi-IN.onnx`, 7.48M parameters); length normalization ($\alpha = 0.5$); layered an in-memory binary candidate lexicon (`HINDI_LOCAL_LEXICON_V1`) over the neural runtime.
- **Result:** Lookup latency: $0.73$ µs P50, $1.35$ µs P95 on Nothing Phone 3 hardware. Exact $0.00$ pp raw neural miss parity. 100% Top-1 on high-confidence curated entries.
- **Failed Approach:** Attempted FP32 unquantized model execution; exceeded APK size ceiling ($>60$ MB) and caused unacceptable P95 latency ($>180$ ms) on mobile CPU.
- **Accepted Decision:** Frozen quantized INT8 KV-cache runtime (`INT8_KV_CPU_GREEDY_TOP1` / `INT8_KV_CPU_BEAM3_TOP3`) with local lexicon priority layer.
- **Authority Type:** **Canonical** (`reports/phase3b_length_normalization/`, `reports/phase3c_beam_coverage/`, `walkthrough.md#L1-L86`).

---

### Phase 3G through 3K: Multilingual Expansion (MR, GU, PA)
- **Objective:** Extend Roman $\to$ native script transliteration to Marathi (`mr-IN`), Gujarati (`gu-IN`), and Punjabi (`pa-IN`).
- **Important Implementation:** Production candidate lexicons, language-specific prompt alignment, and script isolation tests (`candidate_script_isolation_final_report.json`).
- **Result:** Successfully validated all three languages with isolated candidate pipelines and zero cross-script contamination.
- **Failed Approach:** Attempted a single unified multilingual shared-prompt token decoder; caused cross-script leakage (e.g. Gujarati tokens emitted in Hindi context).
- **Accepted Decision:** Strict script isolation per active language tag; independent candidate lattices and lexicon manifests.
- **Authority Type:** **Canonical** (`reports/phase3g` through `reports/phase3k`).

---

### Phase 4A & 4B: Release Safety Baseline & Zero-Network Boundary
- **Objective:** Certify complete privacy and sandbox safety for production release.
- **Important Implementation:** Stripped `android.permission.INTERNET` and `ACCESS_NETWORK_STATE` via manifest merger removal rules; audited memory sandboxing.
- **Result:** Verified zero outgoing network sockets, zero background telemetry threads, and zero network permission in final APK manifest.
- **Failed Approach:** Retaining optional crash reporting via network telemetry.
- **Accepted Decision:** 100% on-device execution. Zero telemetry files written to disk.
- **Authority Type:** **Canonical** (`reports/phase4b_release_safety_baseline/`).

---

### Phase 4C (4C-1 through 4C-5): Core UX & Personal Vocabulary
- **Objective:** Implement essential day-to-day keyboard features: language switching, onboarding, backspace acceleration, sentence capitalization, personal vocabulary, and keypress sound.
- **Important Implementation:**
  - **4C-1:** 4-language user switching (`en-US`, `hi-IN`, `mr-IN`, `gu-IN`, `pa-IN`) with spacebar slide and globe key.
  - **4C-2:** 3-step first-run onboarding screen.
  - **4C-3:** Two-stage backspace repeat acceleration (character-by-character $\to$ word-by-word).
  - **4C-4:** Sentence auto-capitalization synchronized with Android `EditorInfo` flags.
  - **4C-Personal Vocabulary:** In-memory LRU cache (`InMemoryPersonalVocabularyStore`, capacity 5,000 words, zero disk persistence, zero cloud sync).
  - **4C-5:** Optional native keypress sound (`KeySoundPlayer.kt` using `AudioManager.playSoundEffect(FX_KEYPRESS_STANDARD)`, default OFF, silent in secure editors).
- **Result:** All features passed deterministic JVM test suites and on-device instrumented tests (15/15 PASS on Nothing Phone 3).
- **Failed Approach:** SQLite database for personal learned words; violated the zero-disk-I/O and privacy invariants.
- **Accepted Decision:** Personal vocabulary is strictly session-only and in-memory; resets on process restart. Keypress sound is decoupled from haptics and default OFF.
- **Authority Type:** **Canonical** (`walkthrough.md#L822-L1442`, older `walkthrough.md#L47-L198`).

---

### Release Blocker R1 & Hindi 200k Lexicon
- **Objective:** Compile a massive 200,000-word canonical Devanagari dictionary to eliminate out-of-vocabulary transliteration misses.
- **Important Implementation:** Curated CC0/MIT corpora (`IndicCorp v2`, `Samanantar`, `stopwords-hi`, `CLDR 48.2`); compiled 808,788 mappings into `AERX_SORTED_BINARY` format (34.04 MB memory-mapped file).
- **Result:** Sub-microsecond memory-mapped lookup ($8.30$ µs P50, $11.90$ µs P95); zero filesystem calls during typing; CORE_10K Top-1 = 98.15%, Top-3 = 99.79%.
- **Failed Approach:** Unindexed text TSV parsing at runtime; caused 1.8-second UI freeze on keyboard launch.
- **Accepted Decision:** Pre-indexed sorted binary format (`AERX_SORTED_BINARY`) memory-mapped on demand.
- **Authority Type:** **Canonical** (`reports/hindi_200k_coverage/`, older `walkthrough.md#L199-L304`).

---

### Phase 8: Hindi Decoder V2 Quality Hardening (Steps 1–8.6)
- **Objective:** Resolve colloquial elongation, typo tolerance, and proper name generalization bottlenecks.
- **Important Implementation:** Multi-signal candidate lattice, non-destructive bounded normalization (`NormalizedRomanHypothesis`), spatial touch split, learned ranker V3.
- **Result:**
  - Elongation recovery (`kyaaa` $\to$ `क्या`) reached 83.33% Top-3.
  - Fixed legitimate geminate corruption (`patta` $\to$ `पत्ता`), dropping corruption from 93.75% to 0.00%.
  - Candidate lattice unified multi-channel evidence without dropping sources.
- **Failed Approach:**
  - Destructive single-string normalizer collapsed legitimate double letters (`patta` $\to$ `pata`).
  - Earlier 33,313-token Hinglish benchmark used oracle data leakage (`CODE_SWITCH_ORACLE_LEAK_COUNT = 33313`).
- **Accepted Decision:** Replaced destructive rewrite with bounded multi-hypothesis generator; formally deprecated contaminated Hinglish benchmark; froze clean test authority (22,680 items + 5,120 sentences); completed metric consistency reconciliation (Step 8.6).
- **Authority Type:** **Canonical** (`reports/hindi_decoder_v2/PHASE8_*`, older `walkthrough.md#L1-L46`).

---

### Fast Track F1 (F1 through F1.3): Transliteration Safety & Alpha Observation
- **Objective:** Establish safe transliteration autocommit policies and observe real physical typing on Nothing Phone 3 (`A024`).
- **Important Implementation:** Beta safe commit policy (`MS183_KM20`); defined three isolated transliteration modes: Smart Mode, Natural Mode, and ITRANS Mode; deployed `AlphaObservationRecorder` on device.
- **Result:** Automated on-device test suites passed 100% (20/20 on Nothing Phone 3).
- **Failed Approach:** Conflating automated on-device test execution (345 automated tokens in F1.2B) with genuine human typing.
- **Accepted Decision:** Terminology corrected: 345 tokens designated `PHYSICAL_ON_DEVICE_INSTRUMENTATION`. Human alpha observation designated pending genuine typing.
- **Authority Type:** **Canonical** (`reports/hindi_decoder_v2/FAST_TRACK_F1_*`).

---

### Fast Track F2 (F2 through F2.4): Physical Keyboard Feel, Parity & Audit
- **Objective:** Benchmark and calibrate Aeris against Google Gboard and Microsoft SwiftKey on Nothing Phone 3.
- **Important Implementation:**
  - **F2.1:** Investigated adjacent-key error complaints during rapid typing. Discovered contact centroid $\frac{\vec{x}_{\text{down}} + \vec{x}_{\text{up}}}{2}$ converted correct DOWN taps into neighbor keys due to natural thumb release drift ($4\text{–}15$ dp). Completely eliminated centroid override in `InputSessionController.kt` in favor of DOWN-based key ownership.
  - **F2.1:** Eliminated $0.97\times$ keycap press shrinkage; locked keycap bounds to stable $1.00\times$ geometry with instant `#353835` tonal response.
  - **F2.4:** 25-feature parity audit against Gboard and SwiftKey; distributed 7-tool rail, 6-key bottom row with vector emoji, dynamic secondary digit suppression under Number Row.
- **Failed Approach:**
  - Stable Centroid hypothesis: Claimed centroid eliminates adjacent key errors; empirically proven false under human release drift.
  - Geometry averaging: F2.3/F2.4 averaged Gboard and SwiftKey dimensions into an arbitrary midpoint; rejected physically by user.
  - Treating numerical tolerance as physical parity and tool shells as feature parity.
- **Accepted Decision:** Adopted DOWN-based key ownership (matching industry standard). User rejected F2.4 "100% Parity" as premature and opened Fast Track F2.5.
- **Authority Type:** **Canonical for Touch & Visual Improvements; Deprecated for Parity Closure Claims** (`reports/keyboard_quality/FAST_TRACK_F2_*`).

---

### Fast Track F2.5: Real IME Surface Parity (CURRENT ACTIVE TASK)
- **Objective:** Re-anchor Aeris default physical geometry directly to same-device Google Gboard; implement functional in-keyboard tools and in-keyboard quick settings inside the IME surface while retaining Aeris's calm Pixel/Xperia identity.
- **Important Implementation:** In progress in `layout-engine` and `ime` modules.
- **Result:** Pending implementation and device verification.
- **Failed Approach:** Declaring victory based on standalone companion app screens rather than in-keyboard features.
- **Accepted Decision:**
  - Primary physical default geometry baseline: **Google Gboard on the same Nothing Phone 3**.
  - Secondary reference for tool accessibility and depth: **Microsoft SwiftKey**.
  - Qualitative reference for visual restraint and calm motion: **Apple Keyboard**.
  - All gates remain **FAIL_OPEN** until physical verification on device.
- **Authority Type:** **Active / In-Progress Authority**.
