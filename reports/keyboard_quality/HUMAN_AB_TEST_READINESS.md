# FAST TRACK F2.18A.3 — HUMAN A/B TEST READINESS SPECIFICATION

**Project:** Aeris Android Keyboard  
**Hardware Authority:** Nothing Phone 3 (`A024`), $1260 \times 2800$ physical px ($420$ dp width, density = $3.0$)  
**Protocol:** Blind, Counterbalanced, Double-Separated Controlled Keybed Tap Benchmark  
**Experiment Identifier:** `FAST_TRACK_F2_18A_BLIND_BOTTOM_ROW`  
**Status:** READY FOR LIVE PARTICIPANT EVALUATION (ZERO FABRICATED DATA)  
**Artifact References:**
- `reports/keyboard_quality/F2_18A_3_RUNTIME_GEOMETRY_AUDIT.md`
- `reports/keyboard_quality/G1_RUNTIME_KEY_GEOMETRY.csv`
- `reports/keyboard_quality/G2_RUNTIME_KEY_GEOMETRY.csv`
- `reports/keyboard_quality/KEYBED_ZONE_OWNERSHIP_MAP.png`

---

## 1. Double-Separation Guarantee & Architecture

To eliminate experimental bias and guarantee empirical validity, the Aeris benchmarking infrastructure (`HumanTargetTapBenchmarkManager.kt` & `HumanBenchmarkOverlayStrip.kt`) implements a strict **double-separation architectural contract**:

```
                       ┌────────────────────────────────────────────────────────┐
                       │ Prompt Engine (Participant Task Generator)             │
                       │ Prompt: "Tap [,] (Comma)"                              │
                       │ Target Key ID: key_comma                               │
                       │ Target Center: (325.27, 2580.0) px                     │
                       └───────────────────┬────────────────────────────────────┘
                                           │
                                           ▼ (Participant physical action)
                                  [ PHYSICAL TOUCH DOWN ]
                                  Raw Touch: (385.0, 2580.0) px
                                  Contact: major=38.4px, minor=32.1px, p=0.48
                                           │
                                           ├─────────────────────────────────────┐
                                           │                                     │
                                           ▼                                     ▼
┌───────────────────────────────────────────────────────┐   ┌──────────────────────────────────────────────┐
│ Prompted Intended Control Record                      │   │ Physical TouchTargetEngine Resolution        │
│ • Candidate ID: PROFILE_X (or PROFILE_Y)              │   │ • Resolved Key ID: key_comma (or key_space)  │
│ • Prompted Key ID: key_comma                          │   │ • Correctness: boolean                       │
│ • Intended Slot Bounds: [vis_bounds, touch_bounds]    │   │ • Error Mode: HIT, NEIGHBOR_MISS, NO_HIT     │
│ • Strict Privacy: ZERO typed text stored              │   │ • Haptic Executed: Candidate A (Calm Tonal)  │
└───────────────────────────────────────────────────────┘   └──────────────────────────────────────────────┘
```

### Architectural Safeguards
1. **Intended Target vs Observed Resolution:** The prompted target key is recorded **before** touch delivery. The physically resolved key is recorded from `TouchTargetEngine.hitTestKey()` on `ACTION_DOWN`. There is **zero circular feedback** from the engine back to the prompt generator.
2. **Blind Concealment:** The runtime IME engine and benchmark overlay identify profiles only as `PROFILE_X` and `PROFILE_Y`. Neither the participant nor the on-screen UI is aware of whether Candidate X corresponds to G1 or G2. The secret mapping is stored securely in `scratch/f2_18a_2_blind_secret.json` and will only be unblinded after trial completion.
3. **Strict Privacy Safeguard (Non-Negotiable):**
   - **Zero Keystroke Content:** No typed text, no input connection buffer data, and no user words are recorded.
   - **Zero User Data:** Only synthetic benchmark target IDs (`key_comma`, `key_space`, etc.) and physical touch coordinates ($X, Y, \text{major}, \text{pressure}$) are logged.

---

## 2. Controlled Trial Protocols & Sequence Design

### A. Experimental Sequence: Counterbalanced ABBA Design
To eliminate fatigue, motor learning, and order effects, trials are partitioned into four counterbalanced blocks:
- **Block 1 (100 trials):** `PROFILE_X` (20 taps per bottom row control: Language, Comma, Space, Period, Enter).
- **Block 2 (100 trials):** `PROFILE_Y` (20 taps per bottom row control).
- **Block 3 (100 trials):** `PROFILE_Y` (20 taps per bottom row control).
- **Block 4 (100 trials):** `PROFILE_X` (20 taps per bottom row control).
- **Total Bottom Row Trials:** 400 taps (200 taps per candidate).

### B. Peripheral Edge Forgiveness Protocol (Exterior Edge Test)
A dedicated 120-tap block evaluates outer boundary forgiveness:
- 30 taps each targeting: $Q$, $A$, $P$, $L$.
- Tests whether taps landing in the outer gutters ($X < 22.58$ dp on Row 1, $X < 2.85$ dp on Row 0) correctly resolve to the intended edge keys without false neighboring hits or system gesture collisions.

---

## 3. Controlled Trial Sheet Schema (Data Dictionary)

The live logging engine exports trial data directly to CSV format (`human_target_tap_benchmark_*.csv`). The exact 18-column schema is specified below:

| # | Column Name | Type | Example Value | Description |
| :---: | :--- | :--- | :--- | :--- |
| **1** | `candidate_id` | String | `PROFILE_X` | Blind candidate identifier (`PROFILE_X`, `PROFILE_Y`, `PROFILE_BASE`) |
| **2** | `trial_id` | Integer | `42` | Monotonically increasing trial index ($1 \dots 400$) |
| **3** | `block_id` | Integer | `1` | Counterbalanced block ($1 \dots 4$) |
| **4** | `target_key_id` | String | `key_comma` | Prompted intended key identifier |
| **5** | `target_label` | String | `,` | Display label of the prompted control |
| **6** | `target_row` | Integer | `3` | Row index of prompted key ($0 \dots 3$) |
| **7** | `target_center_x_px` | Float | `297.26` | Theoretical center X of target key in physical pixels |
| **8** | `target_center_y_px` | Float | `2580.00` | Theoretical center Y of target key in physical pixels |
| **9** | `down_x_px` | Float | `385.12` | Observed touch DOWN coordinate X on physical display |
| **10** | `down_y_px` | Float | `2578.40` | Observed touch DOWN coordinate Y on physical display |
| **11** | `contact_major_px` | Float | `38.40` | Major axis of contact ellipse from touchscreen digitizer |
| **12** | `contact_minor_px` | Float | `31.20` | Minor axis of contact ellipse from touchscreen digitizer |
| **13** | `pressure` | Float | `0.48` | Normalized touch pressure ($0.0 \dots 1.0$) |
| **14** | `resolved_key_id` | String | `key_comma` | Physically resolved key from `TouchTargetEngine` (or `NO_HIT`) |
| **15** | `is_correct` | Boolean | `true` | `resolved_key_id == target_key_id` |
| **16** | `is_neighbor_error` | Boolean | `false` | Tap hit an adjacent key instead of prompted target |
| **17** | `is_no_hit` | Boolean | `false` | Tap fell in dead zone, chin, empty rail, or margin inset |
| **18** | `latency_ms` | Long | `320` | Duration from prompt presentation to participant touch DOWN |

---

## 4. Blank Controlled Trial Sheet (Template)

Below is an authentic sample of the controlled trial sheet ready for live participant entry:

```csv
candidate_id,trial_id,block_id,target_key_id,target_label,target_row,target_center_x_px,target_center_y_px,down_x_px,down_y_px,contact_major_px,contact_minor_px,pressure,resolved_key_id,is_correct,is_neighbor_error,is_no_hit,latency_ms
PROFILE_X,1,1,key_comma,",",3,297.26,2580.00,[AWAITING_TRIAL],,,,[AWAITING_TRIAL],,,
PROFILE_X,2,1,key_space,"English (US)",3,634.90,2580.00,[AWAITING_TRIAL],,,,[AWAITING_TRIAL],,,
PROFILE_X,3,1,key_period,".",3,972.55,2580.00,[AWAITING_TRIAL],,,,[AWAITING_TRIAL],,,
PROFILE_X,4,1,key_globe,"🌐",3,178.46,2580.00,[AWAITING_TRIAL],,,,[AWAITING_TRIAL],,,
PROFILE_X,5,1,key_enter,"⏎",3,1169.34,2580.00,[AWAITING_TRIAL],,,,[AWAITING_TRIAL],,,
...
PROFILE_Y,101,2,key_comma,",",3,344.15,2580.00,[AWAITING_TRIAL],,,,[AWAITING_TRIAL],,,
PROFILE_Y,102,2,key_space,"English (US)",3,663.04,2580.00,[AWAITING_TRIAL],,,,[AWAITING_TRIAL],,,
PROFILE_Y,103,2,key_period,".",3,978.80,2580.00,[AWAITING_TRIAL],,,,[AWAITING_TRIAL],,,
PROFILE_Y,104,2,key_globe,"🌐",3,183.58,2580.00,[AWAITING_TRIAL],,,,[AWAITING_TRIAL],,,
PROFILE_Y,105,2,key_enter,"⏎",3,1170.80,2580.00,[AWAITING_TRIAL],,,,[AWAITING_TRIAL],,,
```

*(Note: In accordance with Section C of F2.18A.3, no physical trial entries are fabricated. Live trial data is populated exclusively when a human participant interacts with the physical Nothing Phone 3 handset.)*

---

## 5. Execution Procedures via ADB Broadcast

The entire evaluation session can be initiated and managed via external broadcast commands without interrupting normal keyboard operation:

### 1. Set Geometry Profile
```bash
# Switch to Candidate G1 (Balanced Dense)
adb shell am broadcast -a com.aeris.keyboard.action.SET_GEOMETRY_PROFILE --es profile G1

# Switch to Candidate G2 (Ergo Dense)
adb shell am broadcast -a com.aeris.keyboard.action.SET_GEOMETRY_PROFILE --es profile G2
```

### 2. Launch Blind Benchmark Mode
```bash
# Start Bottom Row Benchmark (40 randomized prompts per run)
adb shell am broadcast -a com.aeris.keyboard.action.START_HUMAN_BENCHMARK --es mode blind_bottom_row

# Start Exterior Edge Benchmark (40 peripheral prompts: Q, A, P, L)
adb shell am broadcast -a com.aeris.keyboard.action.START_HUMAN_BENCHMARK --es mode exterior_edge

# Query Real-Time Progress
adb shell am broadcast -a com.aeris.keyboard.action.STATUS_HUMAN_BENCHMARK

# Stop Benchmark and Export CSV to Device Storage
adb shell am broadcast -a com.aeris.keyboard.action.STOP_HUMAN_BENCHMARK
```

### 3. Retrieve Trial Results from Device
```bash
adb pull /sdcard/Download/human_target_tap_benchmark_*.csv ./reports/keyboard_quality/
```

---

## 6. Pre-Flight Verification & Stop Rule Compliance

- [x] **Runtime Geometry Audited:** Complete sub-pixel truth established on Nothing Phone 3 `A024` ($1260 \times 2800$).
- [x] **Touch Containment Verified:** Suggestion rail ($Y < 1966$), Chin ($Y > 2656$), and Row 1 margins verified as strict `NO_HIT`.
- [x] **Double Separation Implemented:** Target prompt generation isolated completely from physical decoder resolution.
- [x] **Blind Mapping Concealed:** Mapping stored in `scratch/f2_18a_2_blind_secret.json`.
- [x] **Zero Mock Data:** No trial data invented; test harness verified in clean standby.
- [x] **Stop Rule Satisfied:** No winner declared. `HI_HAND_FEEL` remains pending human trial execution.
