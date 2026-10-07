# Phase 2B.1b — Hindi Script Prediction Core Hardening & Quality Gate Report

---

## 1. Executive Summary & Mandatory Status Distinction

Phase 2B.1b hardens and freezes the Hindi Script Prediction Core for Aeris, establishing license-traceable provenance, zero-contamination evaluation, stale-result race protection, and strict editor precedence invariants.

### Mandatory Status Classification
In accordance with Aeris Architectural Directives, the system status is explicitly partitioned between architecture and lexical coverage:
- **Hindi Prediction Engine Architecture**: `FROZEN`
- **BCP-47 Routing Isolation**: `FROZEN`
- **Unicode & Normalization Architecture**: `FROZEN`
- **Stale-Result Race Protection**: `FROZEN`
- **Editor Precedence Contract**: `FROZEN`
- **Performance & Latency Gate**: `PASS` (Prefix p99 = 0.561 ms, Next-Word p99 = 0.287 ms)
- **Privacy & Security Guards**: `PASS`
- **Hindi Lexical Coverage**: `BOOTSTRAP / EXPANSION PENDING`
- **Hindi Next-Word Quality**: `BOOTSTRAP / EXPANSION PENDING`

---

## 2. Architecture & System Boundaries

### Gradle Project Hierarchy (Verified 9 Subprojects)
The codebase comprises exactly **9 subprojects** (verified via `.\gradlew.bat projects`):
1. `:app` — Android Application & Settings UI (Material 3 Expressive)
2. `:core-model` — Core Domain Models, Events, Geometry, Invariant Types
3. `:gesture-engine` — Gesture & Swipe Trajectory Recognizer
4. `:ime` — InputMethodService, Lifecycle, Window & Composition Management
5. `:input-engine` — Key Mapping, State Machine, Dead-Key / Combiner Pipeline
6. `:language-pack-tools` — Reusable Lexicon & Bigram Compilers (AERL v2, AERB v1)
7. `:layout-engine` — Layout Definition, Parser, Geometry Computation
8. `:prediction-engine` — Trie / Bigram Prediction, Tokenization, Normalization
9. `:touch-engine` — Touch Dispatcher, Visual vs. Touch Bounds Mapping

### Locked Invariants
1. **Hierarchy of Authority**: `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE`.
2. **Editor-Specific Toolbar & Prediction Matrix**:
   - `PHONE` / `NUMBER` / `NUMERIC_PASSWORD`: Toolbar rail collapsed to **0dp**, prediction strictly **OFF**, correction strictly **OFF**, personal learning strictly **OFF**.
   - `EMAIL` / `URI`: Toolbar rail **visible** (for clipboard/utility actions), generic lexical prediction strictly **OFF**, autocorrect strictly **OFF**, personal learning strictly **OFF**.
   - `NORMAL TEXT`: Toolbar rail **visible**, prediction **ON**, autocorrect **OFF** (Phase 2B.1b), learning **OFF**.
3. **BCP-47 Routing Isolation**:
   - `hi`, `hi-IN`, `hi-Deva`, `hi-Deva-IN` route strictly to `PredictionLanguage.HINDI`.
   - `hi-Latn`, `hi-Latn-IN` route away from Devanagari models (reserved for Phase 2B.2 Hinglish).
4. **Preservation-First Commit Path**:
   - Committed text (`CanonicalCommitText`) never strips legitimate matras, viramas, nuktas, chandrabindu, ZWJ (`\u200D`), or ZWNJ (`\u200C`).
   - Dotted circle (`U+25CC`) is strictly a display-only glyph on keycaps (`displayLabel`), never emitted in `commitText`.
   - Normalization for trie matching (`NormalizedLookupToken`) is strictly separated from committed text (`CanonicalCommitText`).
5. **Stale-Result Drop Contract**:
   - In-flight prediction requests carry triple freshness tokens: `(sessionGeneration, compositionRevision, requestSequence)`.
   - Results returning after a language switch, backspace, or new keystroke are dropped unconditionally without touching the UI.

---

## 3. Data Provenance & Reproducible Ingestion Pipeline

### Provenance Classification Taxonomy
In accordance with the Aeris Language Source Policy, all textual data is strictly classified:
1. `AERIS_CURATED_BOOTSTRAP_TRAINING`:
   - Bootstrap wordlists and sentence corpora used to initialize the radix trie and bigram model.
   - Replaced only by full production pipeline.
2. `AERIS_CURATED_EVALUATION_FIXTURE`:
   - Independent held-out evaluation datasets.
   - Must never contaminate training data and must never be tuned against.
3. `EXTERNAL_VERIFIED_CORPUS`:
   - Authoritative contemporary corpora (e.g. AI4Bharat IndicCorp v2 CC0) ingested via the reproducible pipeline.

### Reproducible 9-Step Ingestion Pipeline
Any production language pack artifact must be built through the following reproducible pipeline:
```
1. Source Dataset & Pinned Revision (Authoritative source URL / git commit / release tag)
   │
2. License Verification (SPDX CC0-1.0 / MIT / Apache-2.0; fail closed on NC or UNKNOWN)
   │
3. Source Artifact Checksum (SHA-256 verification of downloaded raw artifact)
   │
4. Language Metadata Filtering (Source partition / BCP-47 metadata; NOT script range alone)
   │
5. Normalization (UAX #15 NFC canonicalization, orthographic control preservation)
   │
6. Tokenization & Content Validation (UAX #29-based segmentation, valid punctuation/digits/ZWJ/ZWNJ)
   │
7. Contamination Check & Split (Exact deduplication, near-duplicate check, deterministic split)
   │
8. Lexicon & Bigram Compilation (AERL v2 Radix Trie & AERB v1 Sparse Bigram encoding)
   │
9. Generated Artifact Checksum (SHA-256 recording in source-provenance.json)
```

### Tracked Artifacts (`language-packs/hindi/metadata/source-provenance.json`)
- `lexicon/hi_words.tsv` (CC0-1.0 bootstrap wordlist): `8d1336f26f09985dc00f1e0dfeef746fe81fe4a7acade61eaf3e3d0b8251279c`
- `bigram/hi_corpus.txt` (CC0-1.0 bootstrap corpus): `d559868840656cbdf9c6e3b0bf8031d2793796ec72d4b6ecbb3c914bf6f3a3bf`
- `evaluation/hindi_independent_held_out_corpus.txt` (Public Domain literary benchmark): `8f36c53eeb4c718b532fb3bf735bb9c9612711718bf7228a4c8c7fdf9ff36c64`
- `generated/hi.lex` (AERL v2 Packed Radix Trie): `c2253134199666aacf16b7496d3b9add0e871c131f773529d756c9fddb093012`
- `generated/hi_bigram.bin` (AERB v1 Sparse Bigram): `684b8cd6e1266ee645a72f74ed79d2476ee1cdc111e4fe418bcb492cd7955c71`

---

## 4. Unicode & Normalization Safety

### Exact Unicode Sequences for Orthographic Controls
- **Zero-Width Joiner (ZWJ)**: Half-forms (e.g. `क्क`, `प्त`):
  `क + ् + \u200D + क` (Code points: `U+0915, U+094D, U+200D, U+0915`)
- **Zero-Width Non-Joiner (ZWNJ)**: Explicit halants (e.g. `क्‌क`):
  `क + ् + \u200C + क` (Code points: `U+0915, U+094D, U+200C, U+0915`)
- **Nukta**: Precomposed or combining nukta (`क़`, `ज़`, `ड़`, `ढ़`, `फ़`):
  Canonicalized via NFC without dropping the combining nukta (`U+093C`).
- **Chandrabindu / Anusvara / Visarga**:
  `U+0901`, `U+0902`, `U+0903` preserved intact.

### UAX #29-Based Tokenizer Specification
Aeris implements a **UAX #29-based** word boundary tokenizer (`IndicWordTokenizer` / `IndicTokenClassifier`).
- **Disclaimer**: Marked as *UAX #29-based* rather than *UAX #29 compliant*, acknowledging that standard JVM `java.text.BreakIterator` behavior can vary depending on the platform's ICU/UCD table version.
- **13-Category Classification Matrix**:
  1. `DEVANAGARI_WORD`: Pure Devanagari consonant/vowel/matra sequence.
  2. `DEVANAGARI_PREFIX`: Incomplete-valid typing state (e.g., ending with virama or dependent matra).
  3. `DEVANAGARI_WITH_ZWJ`: Half-consonant cluster with explicit joiner.
  4. `DEVANAGARI_WITH_ZWNJ`: Explicit halant cluster with non-joiner.
  5. `LATIN_WORD`: ASCII / Latin alphabetic text.
  6. `INDIC_DIGITS`: Devanagari numerals (`०`..`९`).
  7. `ASCII_DIGITS`: Standard numerals (`0`..`9`).
  8. `PUNCTUATION_DANDA`: Single and double danda (`।`, `॥`).
  9. `PUNCTUATION_GENERAL`: Common ASCII punctuation (`,`, `.`, `?`, `!`, `-`).
  10. `WHITESPACE`: Space, tab, newline.
  11. `URL_OR_EMAIL`: Web addresses and email tokens.
  12. `EMOJI`: Standard Unicode pictographs.
  13. `UNKNOWN`: Other miscellaneous symbols.

---

## 5. Quality Gate Benchmark Results

### Independent Literary Benchmark
Evaluated on out-of-domain public domain literature:
- **Work**: Munshi Premchand, *Idgah* (1933)
- **Copyright Status**: Public domain in India under the documented Indian copyright term; source/edition provenance recorded separately. (Indian Copyright Act 1957 Section 22: Author deceased 1936, copyright expired December 31, 1996).
- **Classification**: `AERIS_CURATED_EVALUATION_FIXTURE` (OOD literary evaluation, not contemporary mobile chat data).

| Metric | Target / Ceiling | Measured Value | Status |
|---|---|---|---|
| **Sentence Count** | target >= 100 | **111** | `PASS` |
| **Total Lexical Tokens** | target >= 1,000 | **1,050** | `PASS` |
| **Unique Lexical Tokens** | target >= 300 | **472** | `PASS` |
| **Contamination Count** | **0** | **0** (0.0% overlap with training data) | `PASS` |
| **Known Token Coverage** | Informational | 572 / 1,050 (54.5%) | `BOOTSTRAP` |
| **Out-Of-Vocabulary (OOV) Rate** | Informational | 45.5% | `BOOTSTRAP OOD` |
| **Invalid Unicode Leaks** | **0** | **0** | `PASS` |
| **Duplicate Candidate Violations** | **0** | **0** | `PASS` |
| **Prefix Queries Evaluated** | — | 152 | `PASS` |
| **Prefix Recall@1** | Informational | 46.7% (71 / 152) | `PASS` |
| **Prefix Recall@3** | target >= 60.0% | **66.4%** (101 / 152) | `PASS` |
| **Next-Word Top-1** | Informational | 50.0% (5 / 10) | `PASS` |
| **Next-Word Top-3** | target >= 70.0% | **80.0%** (8 / 10) | `PASS` |

### Latency Benchmark (500 iterations, Warm JVM)
| Operation | p50 | p95 | p99 | Target / Budget | Status |
|---|---|---|---|---|---|
| **Prefix Completion** | 0.099 ms | 0.249 ms | **0.561 ms** | < 5.0 ms | `PASS` |
| **Next-Word Prediction** | 0.078 ms | 0.177 ms | **0.287 ms** | < 2.0 ms | `PASS` |

---

## 6. Stale-Result Race Protection & Deterministic Tests

Tested via delay-injected automated unit tests in `PredictionCoordinatorTest.kt`:
1. `testLanguageSwitchDropsOldEnglishResultWhenSwitchingToHindi`:
   - English prediction request issued (generation 1, revision 1).
   - Prediction model injected with 40 ms synthetic delay.
   - User switches language to Hindi before delay expires (generation increments to 2).
   - English prediction finishes late -> `PredictionCoordinator` discards result unconditionally.
   - Zero English suggestions rendered in Hindi suggestion rail.
2. `testLanguageSwitchDropsOldHindiResultWhenSwitchingToEnglish`:
   - Hindi prediction request issued (generation 2, revision 1).
   - Hindi model delayed by 40 ms.
   - User switches to English (generation increments to 3).
   - Hindi prediction finishes late -> dropped unconditionally.
3. `testRapidHindiTypingRevisionFreshness`:
   - Keystrokes `"भ"` (rev 1) -> `"भा"` (rev 2) -> `"भार"` (rev 3) dispatched with variable delays.
   - Late completions for rev 1 and 2 dropped; only rev 3 candidates displayed.

---

## 7. Physical Android Device Verification (API 37 Emulator)

### Verified Interactive Sequence:
Hindi -> Email -> URL -> Phone -> Integer -> PIN -> Hindi

1. **Normal Text (Hindi Active)**:
   - Tapped `भ` -> candidates displayed: **`भारत`**, **`भाषा`**, **`भी`** (`screen_proof_step1_bha.png`).
   - Tapped `ा` -> text became `भा`, candidates: **`भारत`**, **`भाषा`**, **`भाई`** (`screen_proof_step2_bhaa.png`).
   - Completed `भारत` and tapped space -> next-word predictions: **`की`**, **`है`**, **`का`** (`screen_proof_step5_next_word.png`).
2. **Email Address Field**:
   - Focused -> toolbar icons displayed, generic predictions strictly **OFF**, suggestion rail suppressed (`screen_proof_step10_email.png`).
3. **URL Field**:
   - Focused -> toolbar visible, generic predictions strictly **OFF**, `/` key surfaced in bottom row (`screen_proof_step13_phone_tapped.png`).
4. **Phone Number Field**:
   - Focused -> 12-key phone dialer surfaced (`1`, `2`, `3` ... `*`, `0`, `#`), suggestion rail collapsed to **0dp** (`screen_proof_step17_phone_layout.png`).
5. **Integer Number Field**:
   - Focused -> 10-key integer keypad surfaced (`1`..`9`, `0`), suggestion rail collapsed to **0dp** (`screen_proof_step19_integer_layout.png`).
6. **Numeric Password (PIN) Field**:
   - Focused -> PIN keypad surfaced, suggestion rail collapsed to **0dp**, zero learning (`screen_proof_step20_pin_layout.png`).
7. **Return to Normal Text (Hindi Active)**:
   - Cleanly restored `हिन्दी` layout, typing `त` immediately triggered real Hindi predictions: **`तो`**, **`तीन`**, **`तुम`** (`screen_proof_step22_hindi_predicting.png`).

---

## 8. Test Suite Summary

Across all 9 Gradle subprojects:
- `com.aeris.engine.prediction.quality.HindiQualityGateTest`: 6/6 tests PASS
- `com.aeris.engine.prediction.HindiPredictionCoreTest`: 8/8 tests PASS
- `com.aeris.engine.prediction.HindiUnicodeNormalizationTest`: 11/11 tests PASS
- `com.aeris.engine.prediction.PredictionCoordinatorTest`: 5/5 tests PASS
- `com.aeris.engine.input.EditorSpecificLayoutPrecedenceTest`: 6/6 tests PASS
- `com.aeris.ime.InputSessionControllerHindiPredictionTest`: 3/3 tests PASS
- **Gradle Build**: Gradle build completed successfully: 141 actionable tasks, 0 failures.
- **Test Report Count**: 136 unit tests passed, 0 failures, 0 errors, 0 skipped across all test suites.
