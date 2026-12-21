# Aeris input and rendering check on A024 · 13 December 2026

The owner found the second Standard G1 build better and requested further tuning. G2 has no physical verdict. No owner text was collected.

## 14 December 2026 · physical typing verdict failed

The owner still experiences slow thumb typing and misses. [Fast-thumb reproduction, fixes, verification and installed build](thumb/README.md) supersede the previous next step. The comparison below remains historical evidence about the earlier build.

## Follow-up · what arrived after lift on A024 · 13 December 2026

**Keep the current rail.** The IME finished all 22 affected press frames before controller UP. SurfaceFlinger presented them after that UP. In these synthetic trials, DOWN took substantially longer than UP to reach Android's IME delivery step. This shortened the time available to show a press. The additional editor experiment below did not produce a reliable presentation win. Neither experiment entered the main build.

### Baseline and evidence

Rehashed A, B, C and the editor against the APK table below. Checked the isolated A root and strip against the saved control and the B root, strip, controller and input adapter against the working sources based on c62654b, accounting for trace markers. The old isolated work directory still had C's extra layer. Restored the saved instrumented B strip there before building D. R uses the **original B APK**. The selected phone build is the separate BaseApp debug package com.aeris.keyboard. Its installed SHA-256 matched the local APK before and after testing, `39B99A53B53373EE2AD8935A8ADB46E24CC84DC01F181E75B45A2AAC44690F8D`. These checks establish file identity and the relevant source differences. They do not establish reproducible builds from a clean commit.

[Contact timelines](contact-timelines.csv) contains the 144 original A/B contacts followed by the separate 96 R/D contacts. Filter A/B for `after_up=1` to see all 8 control and 14 current cases. All 432 original press, clear and editor surface/display token pairs and app/SF endpoints matched [the original export](frame-attribution.csv). Rechecked [overlap attribution](overlap-attribution.csv) separately. A's first intermediate clear had unspecified presentation and was confirmed only on repeat. Overlaps are excluded from these distributions.

- Times are ms relative to each trace's AR:start. Event DOWN and UP use deliverInputEvent eventTimeNano mapped with MONOTONIC clock snapshots. A/B snapshot offsets varied by at most 103 ns within a run. Synthetic events use millisecond uptime. Send, Android delivery and controller entry have separate columns. The fixture targets 48 ms hold. Actual event durations span 47–50 ms across A/B and 47–49 ms for the 22. The older 42 ms fixture is unrelated.
- State on/off are markers immediately after slot writes, upper bounds on the writes. First bed and clear bed mark the corresponding Canvas draws. App ends represent rendering completion. SF ends represent linked display presentation. Frame starts, draw calls and editor mutations are intermediate steps. No physical touch, scan-out, vibration or pixel latency was measured.
- The original definition compares press SF with **controller UP**. All 22 also presented after the state cleared, by as little as 0.075 ms. The median past controller UP was 1.29 ms (0.112–11.934 ms). Four were within 0.5 ms. These links are strong, while the smallest differences are sensitive to marker placement. Using **event UP** instead changes the count to 17 A and 30 B. All 22 draws preceded event UP and 21 app completions preceded it. B1 #1 finished 2.33 ms after event UP.

### Where the press window went

Medians in ms. For each after-UP contact, match a success from the same run by closest event duration, then closest controller duration, then ordinal. Reuse allowed. See `matched_success`. Event durations match exactly for 21 pairs and within 1 ms for the other pair. These descriptive comparisons do not isolate a rail effect.

| Interval | After UP (22) | Matched (22) | All successes (122) |
|---|---:|---:|---:|
| Event DOWN to UP | 49.00 | 49.00 | 49.00 |
| DOWN send to Android delivery | 20.78 | 18.72 | 14.61 |
| IME main sleeping within that interval | 19.53 | 16.58 | 13.19 |
| UP send to Android delivery | 2.28 | 2.25 | 2.20 |
| Controller DOWN to UP | 29.89 | 31.14 | 36.13 |
| Controller DOWN to state on | 0.81 | 0.73 | 0.58 |
| Controller UP to state off | 0.033 | 0.033 | 0.033 |
| Controller DOWN to next observed VSYNC-app edge | 7.90 | 6.22 | 4.14 |
| Controller DOWN to expected press frame start | 7.63 | 5.88 | 3.88 |
| State on to first pressed draw | 8.54 | 6.89 | 5.37 |
| Press frame start to app end | 4.79 | 4.86 | 4.45 |
| Press app end to SF end | 17.87 | 18.05 | 18.79 |
| Controller DOWN to press SF | 31.64 | 29.88 | 27.96 |
| Main runnable wait from delivery to app end | 0.82 | 0.60 | 0.50 |
| RenderThread runnable wait during press frame | 0.19 | 0.12 | 0.09 |

The IME main thread spent over 75% of the pre-delivery interval sleeping on every affected DOWN. B1 #1 spent 27.81 ms before delivery, including 27.16 ms asleep, leaving 20.06 ms between controller events. The trace does not separate injection service work from input routing. A physical keyboard user may have a different window. Pre-delivery sleep/running columns cover A/B only.

Frame phase also matters. 16/22 affected contacts waited at least 6 ms to the expected press frame versus 9/22 matched successes. VSYNC-app is a sampled scheduling proxy. Runnable waits (R/R+) contributed in individual cases, including 4.23 ms on main for B1 #12 and 2.28 ms on RenderThread for B2 #18. Threads can overlap and scheduler records have skips. No affected press had app jank or a recorded IME main recompose, measure or layout between controller DOWN and press app end. Press state is already read in the Canvas draw scope through drawInvalidationTrigger and the contact slots. A candidate draw shared 11/22 affected and 12/22 matched press frames. Moving another visual read or delaying prediction lacks a demonstrated benefit.

### Editor and release work

InputSessionController sends the ordinary English letter via InputConnectionAdapter before updating composition and submitting prediction. The adapter normally issues beginBatchEdit, commitText and endBatchEdit. Across 144 A/B contacts the publication marker followed the action handler. No IME main recompose, measure or layout intervened between controller UP and handler end. These scopes overlapped the interval before the editor mutation on 12/72 A and 7/72 B contacts. They can cost time on the clear frame. The traces show no synchronous dependency making the separate editor wait for that UI work.

UP to editor mutation p95 was 3.85 / 2.95 / 4.16 ms in A1–3 and 8.46 / 6.44 / 3.68 ms in B1–3. It explains only part of the variation. The examples below split each individual UP to text presentation into UP to mutation, wait to editor frame start, editor frame work and app end to SF end, in ms.

| Contact | Mutation | Wait | Frame | To SF | Total | Evidence |
|---|---:|---:|---:|---:|---:|---|
| B1 #17 | 9.41 | 9.19 | 3.58 | 19.76 | 41.94 | Handler ran from +1.59 to +4.67 with 1.73 ms runnable waits. Publication +5.84. IME recompose began at +10.63, after the mutation. |
| B2 #3 | 7.81 | 5.69 | 3.79 | 19.31 | 36.59 | Editor StaticLayout work at +5.41 to +7.69 overlapped separate IME recompose at +5.37 to +6.57. No blocking edge established. |
| B2 #13 | 2.64 | 14.30 | 2.87 | 20.37 | 40.18 | Mutation preceded publication at +3.31. Most of the time was spent waiting for the editor frame and presentation. |
| B3 #19 | 2.66 | 11.27 | 3.54 | 19.63 | 37.10 | The p95 contact had a short mutation path. |

### Bounded test D · single-call English commits rejected

Tested whether avoiding the two surrounding batch calls would improve editor presentation. Only single ASCII letters in non-sensitive normal en-US text used one commitText call. Space, punctuation, corrections, other editors, models, feedback and ownership paths were unchanged. This targets the editor delay. It cannot speed up a press already rendered before UP.

D SHA-256 `C42D5B2D70F14056F2D74AD95C272424CDC347D1E151037C36B1F36A38338A35`. Same isolated profileable release configuration and package as B. Verified installed hashes on each swap. Same editor, settings, ART speed compilation, restart, two warm-ups and synthetic sequence as A/B. Two pairs in opposite order. Each started and finished at 120 Hz. VSP is the observed median period. Press, clear, text and candidate columns are p95 to presentation. App p95s are press / clear / text, in ms. Percentiles use nearest rank.

| Run | VSP ms | IME frames | Press | Clear | Text | Candidate (n) | App p95s | After UP / linked |
|---|---:|---:|---:|---:|---:|---:|---|---:|
| R1 (B) | 8.2881 | 49 | 32.63 | 32.21 | 38.54 | 30.83 (19) | 14.17 / 16.37 / 19.32 | 5/24 |
| D1 | 8.2914 | 51 | 32.67 | 35.41 | 37.55 | 32.79 (21) | 15.95 / 21.39 / 18.17 | 4/22 |
| D2 | 8.2919 | 52 | 31.97 | 32.42 | 37.60 | 29.72 (20) | 14.62 / 15.28 / 17.94 | 8/24 |
| R2 (B) | 8.2925 | 48 | 31.66 | 31.75 | 36.27 | 29.87 (20) | 13.50 / 14.90 / 15.71 | 2/24 |

- Text p95 improved 0.99 ms then worsened 1.33 ms. For the 20 targeted letter positions alone, R → D text p95 worsened in both pairs (35.51 → 37.55 and 36.27 → 37.27 ms). Clear p95 worsened by 3.20 and 0.67 ms. D submitted 103 IME frames versus 97. Small runs and scheduling variability limit generalization. No consistent gain justifies changing the editor contract.
- D1 #10 and #23 had Unspecified Present press tokens 119072048 and 119072605. Their presentation fields are blank. All clears and editor versions linked. D1 #1's clear with candidates missed the app deadline (119071701 → 119071722, 15.74 ms work with 12.77 ms available, 5.30 ms RenderThread runnable wait from UP to app completion). Three further D1 IME frames had buffer stuffing. All other runs had zero late frames. No editor layer was late.
- All 12 warm-up and timed sequences matched exactly. Both R2 and D2 passed all six two-pointer cases below, including both lift orders, repeat, Space and punctuation. Each had 12 edits, 11 taps, one expected double tap, no false gestures and all 24 masks presented before the next transition or case end. No missing, duplicated or reordered characters. In the isolated D copy, 21 touch, 9 gesture and 77 selected IME tests passed with zero skips, including a check that two English letters opened zero batches. No permanent test or product source changes.
- Removed only the temporary packages and restored the original active IME. No owner text collected. The remaining question is whether an actual quick tap shows its **first** highlight after lift, or an already visible highlight lingers. A physical verdict and F2.18B remain pending.

## Profileable release comparison · 13 December 2026

**Decision.** Retain the current rail provisionally. The second Standard G1 felt better to the owner. The current rail renders fewer frames but has no demonstrated visible-speed advantage. Keep physical approval and F2.18B pending. No G2 trial or measured owner miss counts.

### Matched A/B results

A uses the saved matched control root and animated suggestion strip. B uses the local revision. Reading A then B, the median of the three session p95s was **32.47 → 32.47 ms for press, 32.62 → 32.75 ms for clear, 35.88 → 37.10 ms for editor text**. Text p95 was higher on B in all three pairs. IME frame count fell from 532 to 152. Two A frames and one B frame were classified late. The 50 A buffer-stuffing classifications all occurred in A3. These are sparse events with different denominators.

Each line is one measured run in execution order. Times are nearest-rank p95 milliseconds to the associated SurfaceFlinger frame end. VSP is the median measured period. Late and Stuffed count IME layer classifications. After UP counts presses whose first acknowledged frame reached presentation after the controller received the corresponding UP. This occurred 8/72 times on A and 14/72 on B, including 9/24 in B2 and 0/24 in B3.

| Run | VSP ms | IME frames | Late | Stuffed | Press | Clear | Text | Candidate draw (n) | After UP |
|---|---|---|---|---|---|---|---|---|---|
| A1 | 8.2912 | 194 | 0 | 0 | 32.47 | 31.74 | 36.22 | 30.97 (15) | 3 |
| B1 | 8.2891 | 51 | 1 | 2 | 32.61 | 34.44 | 37.81 | 30.73 (20) | 5 |
| B2 | 8.289 | 53 | 0 | 0 | 32.47 | 32.29 | 36.59 | 30.92 (19) | 9 |
| A2 | 8.2907 | 161 | 0 | 0 | 32.41 | 32.62 | 35.88 | 31.29 (15) | 3 |
| A3 | 8.2912 | 177 | 2 | 50 | 36.67 | 37.41 | 35.11 | 36.37 (15) | 2 |
| B3 | 8.2904 | 48 | 0 | 0 | 31.3 | 32.75 | 37.1 | 30.45 (20) | 0 |

**Reading the timings.** Press starts at the controller DOWN marker, clear and text at controller UP. Each A/B run has 24 matched press, clear and editor presentations. Candidate draw starts at prediction publication and ends at the first presented frame drawing candidate text before the next DOWN. Parentheses give usable counts. Empty, unchanged and coalesced results may have no new draw. This identifies candidate-bearing frames, but neither the candidate's identity nor a specific new revision is encoded in a glyph marker. Do not infer that missing candidate draws were dropped. Animated control and current row have different redraw patterns.

### Rendering and input delivery

App columns end at the app's actual FrameTimeline slice end (GPU completion or posting, whichever is later). Send columns start immediately before synthetic injection and end at SurfaceFlinger presentation, including injection overhead. The final two columns split DOWN delivery at Android's deliverInputEvent slice. For the two delivery stages, all 24 DOWN markers per run had a matching ancestor delivery slice. Each percentile is calculated independently. Do not add percentiles.

| Run | Press app | Clear app | Text app | Candidate app | Send to press | Send to clear | Send to text | Send to Android | Android to controller |
|---|---|---|---|---|---|---|---|---|---|
| A1 | 14.67 | 16.45 | 15.99 | 12.98 | 52.13 | 34.81 | 38.37 | 19.34 | 1.37 |
| B1 | 16.46 | 20.04 | 18.43 | 16.02 | 53.87 | 38.34 | 42.23 | 22.35 | 2.21 |
| B2 | 15.29 | 16.5 | 17.28 | 20.43 | 54.83 | 34.75 | 40.94 | 23.17 | 1.3 |
| A2 | 14.27 | 16.65 | 16.58 | 17.06 | 53.87 | 35.48 | 38.7 | 21.67 | 1.35 |
| A3 | 14.22 | 18.13 | 15.11 | 16.36 | 52.6 | 39.94 | 40.15 | 19.82 | 0.89 |
| B3 | 11.61 | 16.69 | 17.11 | 13.61 | 46.62 | 36.44 | 39.87 | 17.32 | 0.75 |

The send-to-press tail includes a substantial pre-delivery interval. For example, B2 contact 6 spent 23.17 ms before Android entered the IME delivery slice and 0.95 ms more before controller entry. Injection and scheduling contribute here. This is not a physical touchscreen measurement. No Choreographer timestamp, haptic request or adapter return substitutes for presentation. Panel scan-out, pixel transition time, physical vibration and perception remain unmeasured.

### Frame attribution and late frames

[Per-contact attribution](frame-attribution.csv) and [overlap masks](overlap-attribution.csv) use milliseconds relative to each start marker. The IME marks slot transitions and Canvas draws. The separate editor marks mutations and the edit version in onDraw. Match a draw's enclosing doFrame token and process to the exact IME or editor layer surface token, then join the display token to a unique complete SurfaceFlinger actual slice. Accept only chronological early, on-time or late presentations. The editor is identified by its marker PID and layer even when its process name was sampled as zygote64. Blank links indicate unavailable attribution. See [Perfetto FrameTimeline semantics](https://perfetto.dev/docs/data-sources/frametimeline). Traces reported nonzero discarded-chunk and compact scheduler skip counters. All measured A/B contact endpoints matched. Scheduler intervals below are observed contributing delays, not exclusive causes.

| Run and contact | Surface → display token | Trace evidence |
|---|---|---|
| B1 #13 release + candidates | 118742475 → 118742510 | App deadline missed. 14.52 ms to finish with 11.51 ms remaining. Recomposition 3.66 ms, main thread postAndWait 4.54 ms. RenderThread was runnable for two 1.62 and 1.63 ms stretches before/during sync. |
| A3 #6 release | 118780590 → 118780618 | SurfaceFlinger Scheduling. App finished in 12.41 ms. This frame had no candidate glyph marker. |
| A3 #21 release + candidates | 118781755 → 118781784 | App deadline missed. 15.53 ms with 11.37 ms remaining. Measurement took 7.31 ms including runnable waits of 3.59 and 1.40 ms on the UI thread. |

All three late application frames contained a key clear. The corresponding display frames themselves completed on time for their assigned display tokens. Thread scheduling and queue delays can defer a buffer to a later display cycle. No editor layer was marked late in A/B. There is insufficient evidence to change gesture timing, prediction policy or the key renderer.

### Multi-pointer replay

Real Android touchscreen MotionEvents carried pointer IDs 0 and 1, including POINTER_DOWN and POINTER_UP. Relative deadlines were 0/50/100/150 ms, with 260 ms after each pair. The same editor compared its complete synthetic buffer against cumulative expected output after each case. The two letters A and B here mean physical keys. Lowercase text flags were used. Spaces below are literal, including punctuation auto-spacing.

| Case | First key, second key | Lift order | Expected addition | A / B exact |
|---|---|---|---|---|
| 1 | A, B | first then second | `ab` | yes / yes |
| 2 | A, B | second then first | `ab` | yes / yes |
| 3 | A, A | second then first | `aa` | yes / yes |
| 4 | A, Space | second then first | `a ` | yes / yes |
| 5 | A, comma | second then first | `a, ` | yes / yes |
| 6 | A, period | second then first | `a. ` | yes / yes |

Each build recorded 12 edits, 12 accepted haptic requests, 11 TapKey actions and one expected DoubleTapKey on the repeated letter. Zero missing, duplicated or reordered characters and zero false gestures observed. Slot masks followed 1 → 3 → 2 → 0 for case 1 and 1 → 3 → 1 → 0 otherwise. Both thumbs on the same key share one visual face. The surviving pointer retained ownership.

B showed all six intermediate and final clears. A case 1 drew mask 2 but token 118784917 was Unspecified Present. A separate repeat confirmed that clear at 129.0 ms before final UP at 151.8 ms. Both initial case 1 first-only highlights presented after the second DOWN. Logical transitions alone cannot guarantee a visible intermediate state.

### Bounded follow-up C · excluded from A/B

B redrew candidate text during 60/72 press intervals with no intervening publication. C added one graphicsLayer around the row in the isolated B copy. It removed all 60 such redraws. Same warm-up, sequence and tracing, three subsequent runs. C was not interleaved with A/B.

| Run | VSP ms | IME frames | Late | Stuffed | Press | Clear | Text | Candidate draw (n) | After UP |
|---|---|---|---|---|---|---|---|---|---|
| C1 | 8.2878 | 52 | 2 | 3 | 31.83 | 35.92 | 39.92 | 38.13 (15) | 5 |
| C2 | 8.2907 | 51 | 0 | 1 | 32.99 | 31.68 | 37.78 | 32.47 (15) | 6 |
| C3 | 8.29 | 50 | 1 | 1 | 32.88 | 33.17 | 39.83 | 36.98 (15) | 9 |

C1 excludes one unspecified press and one unspecified text presentation. C3 excludes one unspecified text presentation. C1 had a Display HAL/app deadline miss (118833466) and SurfaceFlinger scheduling delay (118833807). C3 missed an app deadline (118856441, 11.48 ms with 11.15 ms remaining). The six overlap outputs still matched and all logical masks cleared correctly. Case 6 lacked a confirmed intermediate presentation. Median session p95 was 32.88/33.17/39.83 ms for press/clear/text. No repeatable latency improvement. The extra layer remains excluded from the checkout.

### Reproduction and boundaries

- Local working tree based on c62654b. Two isolated source copies with BaseAppRelease, unminified project release settings, non-debuggable, shell-profileable, separate application IDs, same test signing configuration, ART speed compilation and alpha diagnostics disabled. Tracing changes stayed isolated. No network permission. The editor was a single profileable Android EditText in dev.aeris.frameprobe, in a separate process for every trial.
- A024, Android API 37, 1260 × 2800, 480 dpi. Start and end mode 120 Hz for each run. VSP-setPeriod 8.333333 ms and observed VSP-period medians about 8.29 ms. No 60/90 Hz switch observed. These describe display scheduling, not 120 unique IME frames per second.
- G1 Standard, 966 px checked at injection, English plain text, Hindi enabled, Number row, Emoji and popup off, language/comma/period on. Dynamic Peach, sound on, Light, CONTACT_ACK_V2, Compose, original spacing and DOWN ownership. Saved auto-space after punctuation on, double-space period and auto-capitalization defaults on, no requested caps. Normal English correction policy kept. No model changes.
- Restart the test IME process, run two identical warm-up sequences, then one traced sequence per trial. Each sequence uses a new blank editor and 24 intended contacts from the synthetic fixture `there other their hello `, including the final space, 105 ms pitch and 48 ms requested hold. Every A/B/C timed run and warm-up matched 24 edits. Separate genuine overlap replay followed A3 and B3. An initial ADB interruption before the measured series was excluded and warm-ups restarted.
- Perfetto captured FrameTimeline, view/gfx and scheduling with fixed non-text markers. Exported evidence contains timing and counts only. No owner text or field screenshots were collected. The original app stayed installed with the same SHA as the earlier revised debug APK. Removed only the test packages, restored Aeris selection and confirmed saved Hindi. Physical acceptance remains open.

| Isolated APK | SHA-256 |
|---|---|
| A · com.aeris.framea | `6A56005501EEC327B4D56AA183E86409F4BA7C33555D39E87D0F630E278956F4` |
| B · com.aeris.frameb | `12F2B612F29EB520FA1B8D4512EB94352A550675B82BB5492706F6D467293AED` |
| Editor · dev.aeris.frameprobe | `35E1CC18D383A48AA461EB92FF168658B0BEC8D0DB5D1C15741C661F3D02B4EA` |
| C · frameb layer experiment | `C710D5E2FEAF2A31917F50B080C66460E9F8CE40045BB4CB68928C9A664DCC7C` |

---

## Earlier BaseApp debug comparisons · historical only

The remaining sections describe the prior shared-process harness and its exploratory experiment. Their timing endpoints and frame counters are separate from the profileable study.


### Test design

- Nothing Phone 3 A024, BaseApp debug, English Normal Text, Compose pointer input, Standard G1, 966 px IME height, 34 keys, Light, CONTACT_ACK_V2, no digits, emoji key or popup. Finger geometry and haptics are unchanged across these tests.
- Each trial starts in a confirmed blank Aeris test field. ADB sent 24 stationary swipe contacts, each requested for 42 ms. Four groups of five top-row letters and Space, one contact at a time. The shell verified Aeris focus and visible IME bounds before each contact. Every measured trial reported 24 touches. Counts do not prove correct text or overlapping-thumb behavior.
- For each run, subtract Android gfxinfo framestats counters for the InputMethod window before injection from those 400 ms after injection. Exclude MainActivity counters. These are full-window totals. A separate detailed frame buffer retains only the most recent 120 frames and is unsuitable for comparing total counts here.
- The first three numeric columns sum across trials. All remaining columns show milliseconds, reported by Aeris as per-session p95. Their summaries are medians of three p95 values. No averaging of per-frame rates. DOWN is elapsed handler time within the instrumented section. Haptic time is from the DOWN event to the accepted request. Callback time runs from Compose callback entry to Choreographer. UP columns end when the IME adapter call returns. These intervals overlap. No measurement of actual vibration onset, editor presentation or photons.
- A separate method sample of the debug app showed 166 main-thread stacks under the harness content lambda, 61 under the suggestion strip and 14 under drawKeyboard. These are inclusive sample counts. The test app shares the main thread with the IME. No timing trial includes the sampling profiler.

### Matched comparison

Both builds isolate Normal Text state in its own composable. Two warm-up runs preceded the three measured runs for **each** fresh installation. Control uses the previous animated rail. Revised uses one row, stable Tools and independent observation of visible candidate slots. Changes to revision counters alone do not rebuild the keybed. The controller still receives complete candidates and owns acceptance. No prediction rules changed.

| Trial | Frames | Janky | Elapsed ms | Event to controller | DOWN | Haptic request | Frame callback | UP event to adapter | UP callback to adapter |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| control1 | 137 | 21 | 2801 | 4.40 | 1.63 | 5.11 | 7.08 | 7.71 | 3.06 |
| control2 | 141 | 15 | 2733 | 3.77 | 1.60 | 4.51 | 7.49 | 7.72 | 2.64 |
| control3 | 140 | 15 | 2808 | 3.26 | 1.50 | 3.92 | 6.97 | 6.57 | 2.44 |
| **control summary** | 418 | 51 | 8342 | 3.77 | 1.60 | 4.51 | 7.08 | 7.71 | 2.64 |
| revised1 | 50 | 14 | 2700 | 4.31 | 1.73 | 5.00 | 8.80 | 4.99 | 2.67 |
| revised2 | 50 | 12 | 2651 | 3.68 | 1.30 | 4.27 | 7.27 | 5.22 | 2.43 |
| revised3 | 48 | 10 | 2640 | 2.74 | 1.24 | 3.22 | 8.83 | 4.53 | 2.41 |
| **revised summary** | 148 | 36 | 7991 | 3.68 | 1.30 | 4.27 | 8.80 | 4.99 | 2.43 |

#### Interpretation

The matched control rendered 418 frames with 51 janky, versus 148 with 36 janky on the revision. Work per fixed sequence fell. Removing transition frames also changed the denominator. The share of rendered frames flagged janky rose from 12.2% to 24.3%. UP event to adapter return fell from 7.71 to 4.99 ms, while Choreographer callback wait rose from 7.08 to 8.80 ms. Neither result establishes an across-the-board improvement. The same input count took 8.34 s versus 7.99 s with shell overhead. Runs were sequential, debug-only and small. Phone scheduling, warm-up, thermal and frame phase differences may contribute. No third-party editor, simultaneous thumb injection or user comfort verdict was measured. A follow-up should isolate release frames in a separate editor process.

### Exploratory comparison on the original shared screen

Before isolating the field, the original APK was already warm. The trial APK received two warm-up runs. UI workload and process warm-up confound the result. The trial reduced frame count but raised Android's janky count. This triggered the matched experiment above. Keep this negative result separate.

| Trial | Frames | Janky | Elapsed ms | Event to controller | DOWN | Haptic request | Frame callback | UP event to adapter | UP callback to adapter |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| base1 | 143 | 15 | 2724 | 3.53 | 1.59 | 4.19 | 7.68 | 4.85 | 2.47 |
| base2 | 139 | 17 | 2740 | 3.63 | 1.53 | 4.33 | 8.39 | 7.32 | 2.49 |
| base3 | 138 | 14 | 2713 | 3.29 | 1.58 | 3.95 | 9.10 | 8.43 | 2.20 |
| **base summary** | 420 | 46 | 8177 | 3.53 | 1.58 | 4.19 | 8.39 | 7.32 | 2.47 |
| new1 | 51 | 25 | 2761 | 4.17 | 1.67 | 4.96 | 8.85 | 5.85 | 3.26 |
| new2 | 52 | 22 | 2762 | 4.11 | 1.77 | 4.94 | 8.70 | 5.14 | 2.93 |
| new3 | 52 | 17 | 2678 | 2.98 | 0.95 | 3.56 | 7.53 | 4.84 | 2.64 |
| **new summary** | 155 | 64 | 8201 | 4.11 | 1.67 | 4.94 | 8.70 | 5.14 | 2.93 |

### Build identities

- Original 9624191EA9C01B1CFB24B285608BF815FC6F68105FFF4E13F4A3C4E28512730B
- Initial rail change 69242FF2BEFCFCD177D7D554C26B7C40ED74D401737B8090F378FEE9465D0490
- Matched control E0D0BF0582AE2A967CDC964AFDA98112BCA28B7908208DB665838B4AF3721C8C
- Revised 39B99A53B53373EE2AD8935A8ADB46E24CC84DC01F181E75B45A2AAC44690F8D
