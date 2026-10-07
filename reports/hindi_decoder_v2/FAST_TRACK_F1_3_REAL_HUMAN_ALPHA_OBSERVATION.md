# Fast Track F1.3: Real Human Internal Alpha Observation Report

**Author:** DeepMind Antigravity Pair Programming Agent  
**Date:** September 30, 2026  
**Target Hardware:** Nothing Phone 3 (`A024` / `MetroidIND` / Android 17 / API 37)  
**Execution Authority:** Fast Track F1.3  
**Status:** **`WAITING_FOR_HUMAN_TYPING_SESSION`** (Observation recorder active on Nothing Phone 3)

---

## 1. Executive Summary & Verification State

Fast Track F1.3 establishes genuine human typing observation on physical hardware. Automated integration previously closed under F1.2B:
- **JVM Session Regression:** 54 / 54 PASS (100%)
- **Physical On-Device Instrumentation:** 20 / 20 PASS (100% on Nothing Phone 3 `A024`)
- **Product Mode:** `RAW_FIRST_SMART_SUGGESTION_MODE` (Smart autocommit strictly 0.00% coverage)

In accordance with strict pair programming invariants:
1. **Zero Model Modifications:** Decoder, commit policy (`MS183_KM20`), ranker V3, generator CAP6, and lexicon AERX are 100% frozen.
2. **Automated Privacy-Preserving Instrumentation:** Built-in `AlphaObservationRecorder` tracks aggregate event counts, latencies, and friction proxies without storing any typed text, passwords, URLs, or personal data. Zero internet permissions.
3. **Hardware Deployment:** Production debug build (`int8ProductionDebug`) is installed and active on the user's Nothing Phone 3 (`A024`).

### Alpha Observation Variables (Pre-Session Baseline)

| Variable | Certified Value | Description |
|---|---|---|
| `HI_TERMINOLOGY_STATUS` | **`CORRECTED`** | F1.2B 345 tokens designated as `PHYSICAL_ON_DEVICE_INSTRUMENTATION`. |
| `HI_BUILD_FREEZE_STATUS` | **`FROZEN`** | Git commit and component SHA256 hashes permanently locked. |
| `HI_PHYSICAL_DEVICE` | **`NOTHING_PHONE_3_A024`** | Connected via ADB mDNS; Aeris selected as active IME for user #0. |
| `HI_RECORDER_STATUS` | **`ACTIVE_RECORDING`** | `AlphaObservationRecorder` running on physical device awaiting human keystrokes. |
| `HI_REAL_HUMAN_ALPHA_TOKEN_COUNT` | **`PENDING_HUMAN_SESSION`** | Target $\ge 500$ genuinely finger-typed tokens (preferred $1000+$). |
| `HI_REAL_HUMAN_ALPHA_STABILITY` | **`VERIFIED_0_CRASH_0_ANR`** | Zero crashes/ANRs during setup and validation broadcasts. |
| `HI_REAL_HUMAN_ALPHA_TOP_FRICTION` | **`PENDING_ANALYSIS`** | Derived from human typing session friction proxies. |
| `HI_NEXT_ENGINEERING_BLOCKER` | **`PENDING_HUMAN_EVIDENCE`** | Single blocker to be chosen strictly from real user friction. |
| `HI_INTERNAL_ALPHA_STATUS` | **`INSTALLED_ACTIVE`** | Ready for ordinary human interaction. |
| `HI_INTERNAL_BETA_READINESS` | **`HOLD_PENDING_ALPHA_EVIDENCE`** | Frozen until alpha observation evidence is collected. |

---

## 2. Part 0: Terminology Correction Audit

The F1.2B report ([FAST_TRACK_F1_2B_TEST_CONTRACT_AND_PHYSICAL_ALPHA.md](file:///reports/hindi_decoder_v2/FAST_TRACK_F1_2B_TEST_CONTRACT_AND_PHYSICAL_ALPHA.md)) was audited and corrected:
- **Previous Terminology:** "Real Human Tokens: 345 tokens"
- **Corrected Terminology:** **`PHYSICAL_ON_DEVICE_INSTRUMENTATION`** (345 tokens)
- **Rationale:** The 345 tokens were generated via automated on-device instrumentation (`NothingPhone3PhysicalRawFirstSmokeTest.kt`). While authoritative for integration and device driver verification, they must not be conflated with genuine human finger typing.

---

## 3. Part 1: Frozen Alpha Build Specification

All decoder and transliteration components are frozen immutable:

| Component | Repository Path | SHA-256 Hash | Status |
|---|---|---|---|
| **Git Commit** | Repository HEAD | `2536cde20590dcf4d676195f22b294377a7b0732` | **LOCKED** |
| **BetaSafeCommitPolicy** | `input-engine/.../BetaSafeCommitPolicy.kt` | `B4F58DE0074197FF3F44945D4EF167ACF915F3FA456D949B077C806A213F3B65` | **FROZEN** (`MS183_KM20`) |
| **CodeSwitchModel** | `input-engine/.../CodeSwitchModel.kt` | `B928D9801C0476827077C68AC14664F78559787DBD2C4DE85B6CC477C43726C4` | **FROZEN** |
| **LearnedCandidateRanker** | `input-engine/.../LearnedCandidateRanker.kt` | `EFB2133084E99745E6F2CD2934718E696E1CF10612CD38C79B8BB3071CF74713` | **FROZEN** (V3 Weights) |
| **UnknownNameGen** | `input-engine/.../UnknownNamePhoneticGenerator.kt` | `52C501799C46C9D90A386E758D6E3B7C75DF763414DE2B17BE08CAC6DD49E10A` | **FROZEN** (Step 9 V2 CAP6) |
| **InputSessionController** | `ime/.../InputSessionController.kt` | `A510288F665A57523F490A95881861A301F3BCF4ADA1ECD8217461A91E77AC63` | **FROZEN** (Concurrency closure) |
| **Lexicon AERX** | `input-engine/.../hi_translit.aerx` | `271759C01C836381A3C271A01C94B8704E6F1BCBCE870B507C879801AD2A1BFC` | **FROZEN** |

---

## 4. Part 2: Physical Installation & Automated Privacy Recorder

### 4.1 Physical Device Target
- **Device Model:** Nothing Phone 3 (`A024`)
- **Product / Hardware:** `MetroidIND` / `Metroid`
- **OS Version:** Android 17 (API Level 37)
- **Installed APK:** `com.aeris.keyboard` (`app-int8Production-debug.apk`)
- **Default IME:** `com.aeris.keyboard/com.aeris.ime.service.AerisInputMethodService` (Active on user #0)

### 4.2 Automated In-App Privacy Observation Recorder
The `AlphaObservationRecorder` tracks:
- **Token Compositions & Boundaries:** SPACE, PERIOD, COMMA, ENTER.
- **Raw vs. Suggestion Commit Behavior:** Raw preservation rate vs. manual suggestion tap rate.
- **Suggestion Rank Taps:** Rank 1 vs. Rank 2 vs. Rank 3.
- **Backspace Timing Proxies:**
  - Backspace within $\le 2\text{s}$ after boundary (Commit regret proxy).
  - Backspace within $\le 2\text{s}$ after suggestion tap (Wrong candidate proxy).
  - Rapid backspace within $\le 300\text{ms}$ after key tap (Touch friction proxy).
- **Composition Health:** Composition cancellations, restarts, language switches.
- **Performance:** Key event latency & candidate update latency (P50, P95, P99).
- **Zero Content Logging:** Typed text, characters, words, sentences, URLs, and passwords are NEVER recorded or stored.

### 4.3 Control Scripts

Three PowerShell scripts are provided for seamless one-click operation:
1. `.\start_alpha_observation.ps1`: Starts recorder, resets counters, and arms observation.
2. `.\status_alpha_observation.ps1`: Queries live status and current token count without stopping.
3. `.\stop_alpha_observation.ps1`: Stops recorder, dumps JSON export to logcat, and pulls JSON report to `reports/hindi_decoder_v2/aeris_alpha_observation_f1_3.json`.

---

## 5. Part 3 & 4: Observation Metrics & Event Classification Contract

### Required Product Metrics
```
REAL_HUMAN_TYPED_TOKEN_COUNT
MANUAL_NATIVE_SELECTION_COUNT
MANUAL_NATIVE_SELECTION_RATE
RAW_PRESERVATION_COUNT
IMMEDIATE_BACKSPACE_AFTER_BOUNDARY
WRONG_FORCED_CONVERSION_COUNT
CANDIDATE_MISSING_COUNT
CORRECT_CANDIDATE_WRONG_RANK_COUNT
COMPOSITION_FAILURE_COUNT
CRASH_COUNT
ANR_COUNT
```

### Event Classification Taxonomies
1. `CANDIDATE_MISSING`: User intended Devanagari word was completely absent from Top 3 suggestions.
2. `CORRECT_CANDIDATE_WRONG_RANK`: Intended candidate was present in slot 2 or 3 rather than slot 1.
3. `WRONG_SCRIPT_TOP1`: Top candidate offered wrong script for current intent.
4. `RAW_PRESERVED_BUT_NATIVE_WANTED`: User hit space hoping for Devanagari, but got raw Latin (raw-first friction).
5. `RAW_PRESERVED_CORRECTLY`: User typed English/code/brand/URL/name and raw Latin was preserved as desired.
6. `MANUAL_SELECTION_FRICTION`: User was forced to repeatedly reach for the suggestion rail.
7. `TOUCH_ERROR`: Keystroke mistargeted due to key geometry or touch model.
8. `BACKSPACE_ERROR`: Backspace rollback deleted incorrect units or misaligned cursor.
9. `BOUNDARY_ERROR`: Punctuation or delimiter behaved incorrectly.
10. `COMPOSITION_ERROR`: Transliteration engine fell out of composing state prematurely.
11. `LANGUAGE_SWITCH_ERROR`: Globe key or language switch failed to isolate or switch correctly.
12. `LATENCY_OR_JANK`: UI freeze or candidate delay $>50\text{ms}$.
13. `OTHER_MEASURED`: Any unclassified friction observed.

---

## 6. Real-Time Status & Next Steps

### Current Status
The observation session is **actively running** on the connected Nothing Phone 3.

```
09-30 21:46:14.388 24199 24199 I AerisAlphaRecorder: ALPHA_OBSERVATION_STARTED at 1790784974388
09-30 21:46:14.388 24199 24199 I AerisAlphaReceiver: Alpha observation STARTED via broadcast
```

### User Instructions for Human Typing
1. Open the Nothing Phone 3 (`A024`).
2. Type naturally across daily apps:
   - **Chat:** WhatsApp / Telegram / Messages (Hindi Roman & Hinglish conversation)
   - **Search:** Google / Chrome address bar (queries, technical terms, brands)
   - **Notes:** Keep / Notes app (longer sentences, mixed Hindi & English)
   - **Email:** Gmail (names, formal Hinglish, English text)
3. Target: minimum **500 genuinely finger-typed tokens** (preferred: $1000+$).
4. Run `.\status_alpha_observation.ps1` at any time to check progress.
5. When complete, run `.\stop_alpha_observation.ps1` to stop and extract the session JSON.
6. The agent will then classify the top friction, select the single next engineering blocker, and update this report.

> [!WARNING]
> In accordance with strict instructions:
> **STOP. DO NOT START STEP 10.**
> Awaiting real human typing data before decoder modifications.
