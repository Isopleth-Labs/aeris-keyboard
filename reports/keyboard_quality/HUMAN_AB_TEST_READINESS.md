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
                                  Raw Touch: (420.0, 2540.0) px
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
2. **Participant labels.** The overlay uses neutral study prompts. Candidate mapping is visible in source. The operator and source readers are unblinded.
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
- Use [compiled ranges](F2_18A_3_RUNTIME_GEOMETRY_AUDIT.md). On A–L at local y=230 px, expect A at x=80 and L at x=1180. Expect NO_HIT at x=25 and x=1235. Do not count the whole margin as an edge target.

---

## 3. Controlled Trial Sheet Schema (Data Dictionary)

The manager exports private JSON. The optional 18-column CSV below is an analysis worksheet. Derive the block from the operator log, use the canvas-local target and DOWN coordinates from the same run and leave unavailable values blank. The manager records contact duration only. Prompt presentation and reaction time are unmeasured.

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
| **9** | `down_x_px` | Float | `385.12` | Observed touch DOWN coordinate X on the keybed canvas |
| **10** | `down_y_px` | Float | `2578.40` | Observed touch DOWN coordinate Y on the keybed canvas |
| **11** | `contact_major_px` | Float | `38.40` | Major axis of contact ellipse from touchscreen digitizer |
| **12** | `contact_minor_px` | Float | `31.20` | Minor axis of contact ellipse from touchscreen digitizer |
| **13** | `pressure` | Float | `0.48` | Normalized touch pressure ($0.0 \dots 1.0$) |
| **14** | `resolved_key_id` | String | `key_comma` | Physically resolved key from `TouchTargetEngine` (or `NO_HIT`) |
| **15** | `is_correct` | Boolean | `true` | `resolved_key_id == target_key_id` |
| **16** | `is_neighbor_error` | Boolean | `false` | Tap hit an adjacent key instead of prompted target |
| **17** | `is_no_hit` | Boolean | `false` | Tap fell in dead zone, chin, empty rail, or margin inset |
| **18** | `duration_ms` | Long | `320` | Contact duration from DOWN to UP, from JSON `durationMs` |

---

## 4. Blank Controlled Trial Sheet (Template)

Historical placeholders illustrate the worksheet. Use positions and IDs from the compiled layout for the actual run.

```csv
candidate_id,trial_id,block_id,target_key_id,target_label,target_row,target_center_x_px,target_center_y_px,down_x_px,down_y_px,contact_major_px,contact_minor_px,pressure,resolved_key_id,is_correct,is_neighbor_error,is_no_hit,duration_ms
PROFILE_X,1,1,key_comma,",",3,297.26,2580.00,[AWAITING_TRIAL],,,,,,,,,
PROFILE_X,2,1,key_space,"English (US)",3,634.90,2580.00,[AWAITING_TRIAL],,,,,,,,,
PROFILE_X,3,1,key_period,".",3,972.55,2580.00,[AWAITING_TRIAL],,,,,,,,,
PROFILE_X,4,1,key_globe,"🌐",3,178.46,2580.00,[AWAITING_TRIAL],,,,,,,,,
PROFILE_X,5,1,key_enter,"⏎",3,1169.34,2580.00,[AWAITING_TRIAL],,,,,,,,,
...
PROFILE_Y,101,2,key_comma,",",3,344.15,2580.00,[AWAITING_TRIAL],,,,,,,,,
PROFILE_Y,102,2,key_space,"English (US)",3,663.04,2580.00,[AWAITING_TRIAL],,,,,,,,,
PROFILE_Y,103,2,key_period,".",3,978.80,2580.00,[AWAITING_TRIAL],,,,,,,,,
PROFILE_Y,104,2,key_globe,"🌐",3,183.58,2580.00,[AWAITING_TRIAL],,,,,,,,,
PROFILE_Y,105,2,key_enter,"⏎",3,1170.80,2580.00,[AWAITING_TRIAL],,,,,,,,,
```

*(Note: In accordance with Section C of F2.18A.3, no physical trial entries are fabricated. Live trial data is populated exclusively when a human participant interacts with the physical Nothing Phone 3 handset.)*

---

## 5. Execution Procedures via ADB Broadcast

Use a debug build, an authorized adb shell and a blank synthetic editor. Match the multilingual fixture above. Benchmark taps are consumed while the study is active. Stop before changing layout or starting another run.

### 1. Set Geometry Profile
```bash
# Switch to Candidate G1 (Balanced Dense)
adb shell am broadcast -a com.aeris.keyboard.action.SET_GEOMETRY_PROFILE --es profile G1

# Switch to Candidate G2 (Ergo Dense)
adb shell am broadcast -a com.aeris.keyboard.action.SET_GEOMETRY_PROFILE --es profile G2
```

### 2. Launch Blind Benchmark Mode
```bash
# Start Bottom Row Benchmark (200 prompts per run)
adb shell am broadcast -a com.aeris.keyboard.action.START_HUMAN_BENCHMARK --es mode blind_bottom_row

# Start Exterior Edge Benchmark (120 peripheral prompts: Q, A, P, L)
adb shell am broadcast -a com.aeris.keyboard.action.START_HUMAN_BENCHMARK --es mode exterior_edge

# Query Real-Time Progress
adb shell am broadcast -a com.aeris.keyboard.action.STATUS_HUMAN_BENCHMARK

# Stop Benchmark and Export private JSON
adb shell am broadcast -a com.aeris.keyboard.action.STOP_HUMAN_BENCHMARK
```

### 3. Retrieve Trial Results from Device
```bash
adb shell run-as com.aeris.keyboard ls files
# Keep records local. Use the exact filename listed above.
adb exec-out run-as com.aeris.keyboard cat files/aeris_blind_bottom_row_PROFILE_X.json > local-trial.json
```

---

### Accepting a finished run

1. Archive any earlier file locally before starting. Use one contact per prompt. Confirm the expected profile, study mode and run time before analysis.
2. On completion, parse the new JSON and require `complete == true`, the intended `candidateId` and `benchmarkMode`, and exactly 200 bottom-row or 120 edge records. Check that `totalTaps` matches the array length and `tapIndex` runs from 1 through the expected count. Reject partial files, earlier checkpoints and blocks with overlapping contacts. A stopped study alone does not prove an export succeeded.
3. If storage fails, restore space and send STOP again before restarting the IME. The manager blocks a new run while it retains an unsaved export in memory. After successful automatic export a further STOP may return no path. If the file cannot be verified, repeat the block.

## 6. Pre-flight

Verify the active layout and insets from the debug export. Maintain a separate record per profile. The historical block proposal above requires operator scheduling. The runtime generates 200 bottom-row or 120 edge prompts per invocation. Record only local synthetic trials and aggregate counts. Physical quality remains unapproved.
