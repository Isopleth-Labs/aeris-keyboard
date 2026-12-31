# Aeris Project Continuity — Current State

## 2026-12-27 | PR 31 delayed acknowledgement and suggestion invalidation

Six new tests failed on 5b71174. An external cursor move or a detached write left predictions active, a delayed Space callback could discard queued letters or Backspace, and an AUTO restart could replace a retained token. An additional test caught a queued deletion waiting for another tap even when a complete snapshot had become available.

Abandoning the caret now resets predictions and rejects stale clicks. An acknowledged dispatch with no initial position can release queued edits only with independent evidence at the correct endpoint and no pre-existing separator. An ambiguous write holds the queue and blocks submission. Unsafe detachment signals the need to check the edit without copying editor text. Same-field AUTO restarts finish the original preview on the owning connection only.

The 616 previous scoped cases and 13 new cases passed, including all five editor precedence cases. BaseApp debug and the separate 31-case dispatch harness built. At 86a6c6e the physical A024 passed all 31 synthetic dispatch cases with a separate editor process, including the three new cases for deferred letters, deferred Backspace and an AUTO restart. A local rehearsal on the four security heads also passed the identical 629 scoped tests and 31 dispatch cases with Kotlin 2.4.21. These harness runs exercise controller and editor behavior. They do not measure physical typing comfort or display of the recovery notice. A second run extended both suites to 34/34, including stale candidate rejection, detached editor and ambiguous submission checks. On A024 both the security-only and combined APK passed three synthetic editor probes each. The original APK, settings digest and previous IME were restored. The [reviewer verified the stale prediction fix](https://github.com/Isopleth-Labs/aeris-keyboard/pull/31#discussion_r5067552808).

[Java/Kotlin scan at cd8a171](https://github.com/Isopleth-Labs/aeris-keyboard/actions/runs/52144685177/job/161241426388) exhausted the Java heap during benchmark D8 and asset compression. Reuse the isolated Gradle memory and worker limits from 0fa9c22 without changing scan coverage. Independent approval and integration with the security-updated main remain pending.

## 2026-12-24 | PR 31 editor span and late callback follow-up

[Full review 6484691079](https://github.com/Isopleth-Labs/aeris-keyboard/pull/31#pullrequestreview-6484691079) covered e6bd7ad. Six additional regressions failed there. A024 passed 23 of 27 dispatch cases. An additional test reproduced a delayed callback on the first iteration. The corrected fixture moves at rejection independently of any later position query.

At 0f8f389 a Roman selection can reattach a verified preview after the editor ends its span, a complete snapshot can confirm a short direct read, and a verified same-caret restart can keep queued input. If a separator already existed and readback fails, avoid releasing pending edits on the strength of the same suffix. Ambiguous edits may need re-entry. The pre-write check can add one bounded editor read. No latency claim.

616 scoped tests passed with zero skips including 80 commit-policy, 43 rollover and five editor-precedence cases. A024 passed 28/28 separate-process dispatch checks and all 24 synthetic foreground checks on BaseApp debug. Original APK, configuration digest and selected keyboard restored. No network permissions. Protected review still required. No work on issue #3.

## 2026-12-23 | PR 31 cursor confirmation and restart

[Full review 6483811143](https://github.com/Isopleth-Labs/aeris-keyboard/pull/31#pullrequestreview-6483811143) covered 1e7ed33. Nine new cases failed on that implementation. The extended two-process A024 baseline passed 16/21. Failures involved a long field, a capped repeated word, a move onto a matching suffix, a retained span on restart and an editor with only snapshot readback.

Use explicit selection offsets for ambiguous commits, including legacy extract snapshots in non-sensitive fields. Check position evidence from before a cursor move. Only finish a retained preview on restart of its own connection. Prompt for explicit retry of a blocked clipboard or emoji choice. Do not retain tool content. Done can remain blocked when neither text nor position can be verified.

Local results through cd033b9 recorded 607 scoped passes, no failures or skips. Includes 71 commit-policy, 43 rollover and five editor-precedence cases. The rollover fixture now reports its buffer cursor independently. A024 (API 37) passed the 21 repeated dispatch checks plus two additional cases. Legacy fallback was exercised by withholding the modern API in the fixture, without running Android 26–30. The installed BaseApp debug build passed 24 foreground synthetic checks, including all eight words, Space, two Backspaces, refused writes, lost reads and editor actions. No network permissions. The original app, settings digest and selected IME were restored. See GitHub for CI and independent approval. Physical typing comfort remains unapproved.

## 2026-12-23 | PR 31 lost Hindi boundary confirmation

On 8729436, losing the read immediately after a successful Hindi Space and then pressing Done inserted the same word twice. Fourteen of the first sixteen new cases failed before the change. [Review and verification](https://github.com/Isopleth-Labs/aeris-keyboard/pull/31#discussion_r5024241252).

Reconcile the original word and separator before the next edit. A delayed preview cannot replace them. If the editor already ended in the same word, check cursor progress before accepting another occurrence. A real selection move or a new editor cancels pending work. The A024 dispatch-only comparison passed 1/10 scenarios on 8729436 and 10/10 twice on b03f95b.

[Follow-up review](https://github.com/Isopleth-Labs/aeris-keyboard/pull/31#pullrequestreview-6482615215) reproduced seven additional cases. Use the start of the current composition to distinguish an equal-length replacement from an earlier identical word. Preserve blocked canonical Backspace and the triggering literal in edit order. Revisit blocked settings after confirmation. A predicted caret destination allows verification only. Local verification passed 593 scoped tests including 57 commit-policy and five editor-precedence tests. The follow-up APK passed seven lost-readback, four refusal and eight Hindi Space and Backspace scenarios through the A024 touchscreen injection harness. The separate Binder fixture passed 15/15. Restored the pre-test package, settings and selected IME. See the PR for the latest CI and human review status.

## 2026-12-22 | PR 31 Hindi commit and deletion

[PR #31](https://github.com/Isopleth-Labs/aeris-keyboard/pull/31) reconciles the dedicated Hindi preview with Backspace. The original head passed CI but failed six IME checks and one prediction check with the additional regression cases. The A024 external test editor accepted a prefix but declined the final preview. Android reported successful dispatch to the IME. Space kept the prefix and Done could submit it.

At a locked Hindi boundary in an eligible text field, check the pending word against the editor and verify any replacement before advancing history or sending an action. Preserve a retry across a stationary selection callback. Clear the pending word on an external cursor move or editor change. If a readback was lost, recheck the same boundary before writing it again.

The same failures reproduced on 8a2c2e5 when the editor set `TYPE_TEXT_FLAG_NO_SUGGESTIONS`. These fields still allow explicit Hindi. Verify the pending boundary there too and skip history, prediction and learning. Keep passwords and keypads excluded.

The scoped run passed 563 tests including 295 IME tests (all five editor precedence checks), 96 selected input tests, 15 app tests and 157 core, gesture, layout, prediction and touch tests. On A024, the rejecting editor in both ordinary and no-suggestions modes recovered the complete word on Space and withheld Done until a successful retry. All eight ordinary Hindi words kept their preview through Space and the first Backspace, then edited in Hindi. The lost readback case was reproduced and verified in the JVM fixture. Check the PR for current CI and review evidence.

No haptic, renderer, model, geometry or single-decode change is part of the fix. Hindi ranker parity and the separate runtime fixtures remain open. Natural thumb typing remains unapproved.

## 2026-12-27 | Host security changes under review

The security branch is based on main 0842810. PR #31 is independent. No Android runtime graph or frozen weight change. Across the selected modules 548 tests passed, including two new offline classpath checks. On A024 the debug APK passed three synthetic editor probes. The previous APK and configuration were restored. This does not approve real typing quality. The detailed alert inventory stays local.

## 2026-12-21 | PR 29 review and regression work

The repository is public. GitHub ruleset 30127582 protects main. PR #29 includes main through 726c291. The [review evidence](PR29_REVIEW.md) records the settings, diagnostic receiver, release timing, tool sessions and geometry audit fixes. Local CI tasks passed 428 tests and BaseApp debug passed 15 additional app tests. Debug APK assembly passed. The follow-up review of c805faf reproduced five defects and identified an APK preservation gap in the instructions. Review summary regressions also cover selection changes during rollover, double-space after cursor movement and the layer used to interpret queued Hindi letters. The separate Hindi ranker parity gate remains open. Wider runtime fixture and ONNX checks also failed. The full device and model sweeps were interrupted by a Windows restart. The [asset audit](../security/PUBLICATION_REVIEW.md) is historical and redistribution questions remain open.

## 2026-12-21 | English recovery preview, physical typing gate FAILED

The second Standard G1 felt better. The owner still reports slower two-thumb typing and missed input. No physical approval. Preserve the three fixes for intervening letters in double-space handling, ordered quick Space/delete taps and same-turn prediction revisions. G1 Standard, Compose, Light, CONTACT_ACK_V2, unified Canvas, DOWN ownership, privacy, editor precedence and frozen Indic models remain unchanged.

- [A024 timing and emulator evidence](../../reports/keyboard_quality/a024-delivery-spatial/README.md). In a single A024 pair, 8/35 Compose and 4/35 Direct short taps committed without a pressed draw. Both modes and Gboard produced exact short and 74-contact rollover output. Keep the current delivery mode. No measured tactile or speed win. The visual trial stays isolated.
- English now retains near-tied neighbours and offers exact dictionary recovery for one missing repeated letter. No automatic rewrite. Eight targeted omissions recovered in session tests. Warm emulator selection of hello from helo improved from 0/3 to 3/3. Early trials were inconsistent. All 390 tests passed in six forced tasks. [Separate Hindi parity failure](../../reports/keyboard_quality/a024-delivery-spatial/hindi-parity.md) remains open.
- The original debug APK 2E3DE2FB remains intact. Signed spatial preview 239A9C8C built separately and not installed on A024. ADB lost the phone after testing. Active keyboard and test package cleanup remain unverified.

## Previous checkpoint - historical

## 2026-12-14 | Fast two-thumb typing · FAILED physical gate, revision pending owner test

- The second Standard G1 improved comfort, but the owner still reports slower thumb typing and missed input. No flagship approval. [A024 evidence](../../reports/keyboard_quality/2026-12-13-a024-comfort/thumb/README.md) covers 175 contacts per build. Three bursts went from 15/27 to 27/27 final words. The original shortcut replaced letters despite correct taps. Fixed intervening-character handling, quick Space/delete order and dropped same-turn prediction revisions.
- No geometry, touch ownership, haptic, Canvas, offline or frozen model changes. First press presentation p95 increased from 52.03 to 52.86 ms with synthetic injection. Editor p95 was essentially flat. One pressed draw was absent despite correct output. Two intentional spelling errors remained uncorrected.
- 386 tests passed across the six core typing suites. Separate input-engine validation remains open due to a Hindi ranker parity mismatch. Installed and verified debug build 2E3DE2FB… on A024 with G1 Standard, Light and CONTACT_ACK_V2. [Next check](NEXT_TASK.md).

## 2026-12-13 | F2.18A press and editor follow-up

- [Contact analysis and bounded comparison](../../reports/keyboard_quality/2026-12-13-a024-comfort/response.md) found 22 press frames completed before controller UP and presented afterwards. Synthetic DOWN delivery and frame phase shortened the response window. Physical response remains unverified.
- Kept the current rail. Single-call English commits worsened letter-only text and clear p95 in both pairs. 107 targeted tests passed and both six-case overlap replays matched. Original APK and selection verified. See [remaining physical distinction](NEXT_TASK.md).

## 2026-12-13 | F2.18A profileable FrameTimeline check

- Second Standard G1 felt better to the owner. [Three paired trials and overlap checks](../../reports/keyboard_quality/2026-12-13-a024-comfort/response.md) on A024 used a separate test editor at 120 Hz. Current rail submitted fewer frames and had a higher editor presentation p95 in each pair. Six two-pointer cases matched exactly on each build. Physical response is still open.
- Retain current code. An isolated drawing layer reduced redraws without a visible timing win. Test copies removed from the phone. Original APK 39B99A53… and saved Hindi selection verified. See [next check](NEXT_TASK.md).

## 2026-12-13 | F2.18A response measurements on A024

- **Owner** — The second Standard G1 revision feels better and needs further tuning. The request is speed and smoothness. G2, physical acceptance and F2.18B remain pending.
- **Audit scope** — Local HEAD is c62654b with newer working-tree changes. The audit's earlier height finding is resolved. Tools now routes to clipboard, editing and emoji. CorrectionsAndSuggestionsScreen still contains placeholder callbacks while TypingScreen has working setters. Settings cleanup and model integration are independent follow-ups.
- **Measured revision** — Isolated Normal Text's edit state in the harness. Limited prediction updates to the three visible candidate slots and removed recurring entry/exit motion. [A024 response report](../../reports/keyboard_quality/2026-12-13-a024-comfort/response.md) includes both comparisons. First test had more janky frames. In the matched test with 72 contacts per build, 51/418 vs 36/148 frames were janky. Median session p95 UP event to adapter return was 7.71 vs 4.99 ms, while the callback wait rose from 7.08 to 8.80 ms. No physical latency or comfort pass.
- **Verified** — 379/379 tests passed (21 touch, 9 gesture, 30 layout, 27 core, 66 prediction, 226 IME). BaseApp debug assembled and APK v2 signature verified with no network permissions. Installed via update on A024 with SHA-256 `39B99A53B53373EE2AD8935A8ADB46E24CC84DC01F181E75B45A2AAC44690F8D`. Restored blank Normal Text in G1, Standard, 966 px, Light, CONTACT_ACK_V2. Idle keyboard capture matched the prior trial exactly.

## 2026-12-13 | F2.18A second provisional comfort revision

- **Scope** — The owner reported G1 crowded and unsatisfactory. G2 remains physically untested. Edge and blank-area counts are unknown. The owner requested this revision before the physical verdict. Geometry, perceived softness, smoothness and F2.18B remain open.
- **Before** — The installed A024 build matched `E9695151…`. It already used `CONTACT_ACK_V2`, Light and the normal A path, with no extra repeated-letter UP tick. Other stored lab candidates could still override the picker. Android's visible IME height was 1004 px with digits off and 1176 px with digits on. On this same A024, Gboard with digits on occupied 1110 px with approximately 161 px alphabet pitch. Gboard was used as a size reference only.
- **Source findings** — Root height used 224.5/282 dp while resolution used 230/264 dp and the diagnostic export assumed 230 dp. The height preference was unused, the cache omitted Emoji, the keypad kept the 44 dp rail and the Compose path lacked the variant timer. Two-thumb dispatch accepted reverse-order letters and reused a shared observation and timestamps. Frame timing used an UP-handler timestamp in one path.
- **Revision** — Compiled layout height drives the Canvas, touch scaling and export. Complete layout options identify cache entries. Narrower row pitch, clearer face contrast, stable label sizing and aligned controls retain separate tiled touch cells. The ordinary DOWN path uses the selected system feedback and records only accepted requests. Per-pointer evidence is computed once. Completed text taps wait for earlier unresolved letter contacts. Cancellations, case transitions and slot reuse are covered. Config changes run on the IME main thread alongside editor events. Software timings and Choreographer callbacks cannot establish display presentation or motor onset.
- **Separate follow-up** — Confirm the IME's default Hindi model construction against the evaluated rankers, compare neural preview state against boundary alternatives, check Hindi-only production lexicon loading for Marathi, the AUTO language stub and the empty provisional evidence consumer. No ranker, model, language mapping, learned weight or commit policy changed. The lightweight APK does not validate bundled neural inference.
- **Verification** — Initial combined run had three IME failures. Configuration was still on G2 immediately after selecting G1, the Hindi session test committed a partial token during an editor change, and the Punjabi long-word host P50 was 182.76 ms. Serialized production config handling with editor callbacks and isolated the two affected tests' collectors with cancellable test scopes. Kept assertions and latency limits intact. Two serial suite runs passed 309/309, zero skipped (21 touch, 9 gesture, 30 layout, 27 core, 222 IME). Includes precedence 5/5, two-thumb 11/11, containment 4/4 and keybed 6/6. Punjabi host long-word P50 was 58.88 and 74.14 ms on those runs. This host benchmark is load-sensitive and does not measure phone typing. The seven existing geometry outputs were restored and verified by hash.
- **A024 trial** — With Number row off, Standard measured 966 px (6 top, 132 rail, 648 keys, 180 bottom). Compact measured 914 px and Tall 1018 px. The previously saved preset was Tall. Left Standard selected for the trial. With Number row on, Standard measured 1110 px. The keyboard hid once during the first Tall to Compact change and reopened normally. No crash confirmed. Phone, integer and numeric password each showed 16 keys and 0 px rail. See [keyboard-only captures](../../reports/keyboard_quality/2026-12-13-a024-comfort/).
- **Contact checks** — A held Shift changed only its own key face. Two synthetic Shift presses each produced one system TEXTURE_TICK record (35 and 38 ms reported by the service). These records do not establish shorter or softer physical vibration. An empty subsequent editor inherited the prior session's frame callback percentile. Reset the frame, haptic phase and draw samples on editor change and guard delayed samples by session. Do not use the mixed reading as a latency result.
- **Final checks** — After adding the empty-session regression, forced a fresh serial run. 310/310 passed with zero skipped (21 touch, 9 gesture, 30 layout, 27 core, 223 IME). The standard BaseApp debug build passed. APK v2 signature verified, no network permissions or bundled ONNX assets/runtime. SHA-256 `9624191EA9C01B1CFB24B285608BF815FC6F68105FFF4E13F4A3C4E28512730B`.
- **Final installation** — Updated A024 with `install -r` and matched installed SHA-256 to the final build. Aeris enabled, selected and shown in Normal Text. GET and export confirmed en-US, G1, 34 keys, 966 px, Standard, Number row and Emoji off, popup off, CONTACT_ACK_V2 and user Light. The final blank-field keyboard capture matched the Standard after image byte for byte. Two injected Shift contacts reported p95 handler 1.74 ms, event to controller 3.99 ms, event to haptic request 5.01 ms and callback entry to Choreographer callback 4.91 ms. Subsequent empty Phone field had zero samples and zero callback p95. These are different intervals from a diagnostic smoke test, not a benchmark of typing, frame presentation or physical response. Returned to Normal Text. [Physical trial pending](NEXT_TASK.md).

## 2026-12-13 | Earlier F2.18A provisional G1 comfort revision

- **Owner feedback** — Original G1 felt crowded and unsatisfactory. G2 physically untested. No measured edge misses or blank hits. No geometry or comfort approval. See [next steps](NEXT_TASK.md).
- **Observed before revision** — A024 used Compose pointer input, `VISUAL_OFF`, haptic A after hit test and Medium intensity. The A path bypassed the intensity picker. One 39-contact session showed p95 event-to-controller 7.42 ms, DOWN handler CPU 1.27 ms, haptic request 8.05 ms and UP-to-editor 8.74 ms. Dwell p95 was 96 ms. Mixed frame history and these aggregate samples cannot isolate typing-specific presentation delay or establish the cause of perceived discomfort.
- **Trial** — Increased face separation with unchanged touch slots. A024 raster samples between adjacent letters and rows went from roughly 11/16 px to 18/26 px. Kept the unified Canvas, highlighted only the contacted key, remapped Compose pointer IDs to active slots and handled each thumb through its own release. Kept editor precedence, NO_HIT, DOWN ownership and frozen models. No typed text collected.

- **PASS** — Gradle 8.14.8 ran all five suites fresh, 298/298 with zero skips (touch 21, gesture 9, layout 30, core 27, IME 211). Includes keybed revision 3/3, editor precedence 5/5, containment 4/4 and two-thumb rollover 3/3. Both profile exports matched the original 34/34 touch bounds. Restored and hash-checked seven pre-existing test output files.
- **PASS** — `:app:assembleBaseAppDebug`, APK v2 signature, no network permissions or bundled ONNX files. Update-installed on A024 with data retained. Local and installed SHA-256 `E96951515D04EFD0182D24C82AD8BD46C70BA753A1D5C2C96FAABA143CCBD3C5`. Aeris enabled, selected and shown in English TEXT. G1 matched 6/6 bottom widths. Press status confirmed `CONTACT_ACK_V2` and Light after hit test. A held Shift changed its fill from #202320 to #2D302D with no sampled changes on other keys.
- **PENDING_USER_CONFIRMATION** — A024 played one TEXTURE_TICK per Shift contact. The two service records lasted 44 and 34 ms against earlier CLICK records of 34–37 ms. No demonstrated reduction in duration, measured motor onset or new typing frame benchmark. Comfort and perceived delay need physical feedback. Keep G2 for an owner-requested bottom-row comparison.

## 2026-12-13 | Earlier F2.18A baseline on main at `c62654b` plus existing local work

- **PASS** — Gradle 8.14.5 selected JBR 21.0.11 via the daemon criteria. SDK 35 and Build Tools 35.0.0 available. Removed the stray wrapper line only. The file now matches HEAD byte for byte.
- **PASS** — 295/295 fresh tests, zero skipped. Touch 21, gesture 9, layout 30, core 27 and baseApp debug IME 208. Includes editor precedence 5/5, physical containment contracts 4/4 and touch targets 12/12.
- The initial command reused touch results. A forced rebuild then failed one five-language cycle assertion (Gujarati observed after Punjabi selection). Isolated the test's config collector with a per-test dispatcher and cancellation, and checked intermediate switches. All five test tasks ran again. The 10 language tests also passed 20 consecutive JUnit runs. Production scheduling is unchanged. A possible timing issue during rapid language changes remains open.
- **PASS** — `:app:assembleBaseAppDebug`, APK v2 signature and packaged manifest. Neither network permission nor bundled ONNX models found. SHA-256 `3D85A90178AC23AFF254B5653EDAE02F8C60CBC47850B184AE5376169BE72B56`.
- **Original G1 setup** — Updated A024 (API 37, 1260×2800, 480 dpi) with `adb install -r`. Verified the baseline hash, English TEXT editor, keyboard visibility and G1 runtime geometry (6/6 bottom-row widths matched). Owner feedback is recorded above.
- **Open source findings** — The Tools gear opens full settings and the X/Y panel has no active caller. Layout compilation uses the selected profile, but some render geometry lookups default to G1. The normal strip path reserves 44dp without a keypad guard. The precedence tests do not check the required 0dp rendered height. The diagnostic receiver is registered exported without a visible debug guard. No runtime changes in this pass.

---

## Earlier handoff snapshot (historical measurements and device state)

**Authoritative Source:** Repository Ground Truth  
**Last Updated:** 2026-10-10  
**Evaluation Standard:** Real Human Thumb Typing & Real IME Production Surface on Physical Hardware  
**Program:** F2.17.5 — FRAME MEASUREMENT INTEGRITY & LONG-TAIL STALL CLOSURE  
**Baseline Git SHA:** `b8c05b9d1e5d2fdafd2af8390d021d86cdaea19e`  

---

## 1. Authoritative Phase State

- **Current Active Phase:** **Fast Track F2.18A — Physical Keybed Reset: Touch Containment & Target Confidence on Nothing Phone 3 (`A024`)**
- **Phase Status Scorecard (Research-Grade Authority):**
  - `HI_F2_18A_AUTOMATED_CONTAINMENT = PASS`
  - `HI_F2_18A_PHYSICAL_CONTAINMENT = PENDING_USER`
  - `HI_EXTERIOR_EDGE_MODEL = TEMPORARY_MECHANICAL_BASELINE`
  - `HI_BOTTOM_ROW_ERGONOMICS = NOT_CLOSED`
  - `HI_SPATIAL_DECODER_ARCHITECTURE = CORRECT_DIRECTION`
  - `HI_PIXEL_CALM = FAIL_USER_OBSERVED`
  - `HI_APPLE_FLUID_FEEL = FAIL_USER_OBSERVED`
  - `HI_VISUAL_PREMIUM = FAIL_USER_OBSERVED`
  - `HI_FLAGSHIP_TYPING = NOT_CLOSED`
- **Repository Ownership & Lifecycle Posture:** **OWNERSHIP TRANSFERRED TO `Isopleth-Labs/aeris-keyboard` — REPOSITORY PUBLIC — PRODUCT RELEASE STATUS: `HOLD_UNTIL_LAUNCH_READY`** (Refer to authoritative gates in [LAUNCH_READINESS_GATES.md](../release/LAUNCH_READINESS_GATES.md)).
- **Critical Architectural & Empirical Invariants:**
  - `PHYSICAL_OWNERSHIP_VS_DECODER_EVIDENCE`: Physical key ownership (`TouchTargetEngine`) is deterministic and local (stable DOWN, row midline, NO_HIT outside keybed). Decoder spatial evidence (`TouchLikelihoodProvider`) is continuous across all plausible nearby 2D candidates (not restricted by row bounds).
  - `FOUR_SEMANTIC_ZONES_FRAMEWORK`:
    - **Z0 (Hard Non-Key):** Chin, blank rail, outside panel $\to$ Always `NO_HIT`. False Accept = 0.
    - **Z1 (Exterior Forgiveness Band):** Tunable trade-off curve between False Reject and False Accept near `Q`, `A`, `P`, `L`.
    - **Z2 (Internal Key Gutters):** Local neighbor resolution.
    - **Z3 (Visual Key Face):** Strong valid ownership.
  - `SEPARATE_CLOCK_LATENCY_METRICS`: Never collapse end-to-end latency into one number. $\le 0.1\text{ms}$ is strictly internal CPU budget (`HIT_TEST_CPU_P95 < 0.1ms`). Perceived response follows distinct clocks: MotionEvent $\to$ Handler Entry $\to$ Haptic Request $\to$ Draw Request $\to$ Display Refresh Boundary $\to$ Actuator Onset $\to$ Commit.
  - `BOTTOM_ROW_A_B_CANDIDATE_PAIR`: Deployed live in-keyboard toggle:
    - **Candidate A (`G1 Balanced`):** Spacebar = 159dp, Language = 33.9dp, Comma = 31.0dp, Period = 31.0dp.
    - **Candidate B (`G2 Rebalanced`):** Spacebar = 137dp, Language = 41.5dp, Comma = 35.5dp, Period = 35.5dp, ?123 = 47.5dp, Enter = 49.9dp.
  - `CONTACT_ACKNOWLEDGMENT_POLICY`: `VISUAL_OFF` causes an unresponsive, numb feel. F2.18B will introduce an immediate, zero-animation subtle tonal state change (instant persistent darkening on contact, 0ms tween, no scale, no bounce, no spring, no label movement) restoring on UP/CANCEL.
  - `PIXEL_CALM_DISCIPLINE`: Constrained to 2 neutral surfaces (bed plane, key plane), 1 text hierarchy, 1 accent (Enter), 1 radius family (8dp), 1 icon family.
  - `TWO_DISTINCT_EXPERIMENTS`: Raw physical target experiment (isolated characters/punctuation, no autocorrect) vs. Real typing experiment (WPM, CER, whole system).
  - `FROZEN_BOUNDARIES = 100% PRESERVED` (Visual redesign deferred to F2.18B, zero haptic changes, zero Step10/Phase4D changes, zero decoder changes). Halted at human physical evaluation gate.
- **Completed / Advanced Phases:**
  - Fast Track F2.18A: Physical Keybed Reset. Audited root causes of non-key area registrations (unbounded Voronoi fallback, Row 1 blank margin bleeding, Tools panel fallthrough). Implemented TouchTargetEngine V3 with strict global envelope clipping, row vertical midline isolation, horizontal gutter boundaries, and spacebar containment. Added clickable consumers to Tools panel and Suggestion strip. Applied candidate larger-face geometry: totalHeightDp = 230dp, horizontalGapDp = 3.0dp, verticalGapDp = 5.5dp, cornerRadiusDp = 8.0dp (+13.5% larger key face area). Implemented internal Debug Hit Map Overlay. 10/10 automated containment tests pass. Deployed APK to Nothing Phone 3 (`A024`) and confirmed 0 characters registered in all NO_HIT regions. Generated live compiled ground truth artifacts: `G1_LIVE_COMPILED_LAYOUT.json`, `G2_LIVE_COMPILED_LAYOUT.json`, `KEY_GEOMETRY_TRUTH_TABLE.csv`, `VERTICAL_ZONE_METRICS.csv`, `G1_VS_G2_COMPARISON.csv`, `G1_RUNTIME_KEY_GEOMETRY.csv`, and `G2_RUNTIME_KEY_GEOMETRY.csv`. Published comprehensive authority report `reports/keyboard_quality/FAST_TRACK_F2_18A_PHYSICAL_KEYBED_RESET.md`.
  - Fast Track F2.17.5: Frame Measurement Integrity & Long-Tail Stall Closure. Proved zero-frame mechanics, published `WINDOW_SURFACE_AUTHORITY.md`, captured synchronized Perfetto traces, benchmarked Aeris Normal (P50 6.34ms, P95 25.34ms, 16/120 misses 13.33%), Aeris Fast (P50 6.06ms, P95 24.44ms, 16/120 misses 13.33%), Gboard Baseline (P50 4.23ms, P95 11.49ms, 6/120 misses 5.00%), SwiftKey Baseline (P50 5.35ms, P95 11.44ms, 13/120 misses 10.83%), and P2 Tools Transitions (P50 5.21ms, P95 17.37ms, 15/120 misses 12.50%). Trace-proven MainThread contention and first-open JIT stall. Report published in `FAST_TRACK_F2_17_5_FRAME_MEASUREMENT_AND_STALL_CLOSURE.md`.
  - Fast Track F2.17.4: Deadline Truth & Semantic Regression Closure. Multi-condition 120Hz empirical benchmarks on Nothing Phone 3 (`A024`). Proven `HOST_WINDOW_CONTAMINATION = CONFIRMED` (`MainActivity` Compose TextField median $12.07 - 15.15\text{ms}$ vs `InputMethod` IME canvas median $6.24 - 8.11\text{ms}$ $\le 8.33\text{ms}$). SurfaceFlinger 3-frame queue latency proven identical across Gboard ($94.17\%$), SwiftKey ($94.17\%$), and Aeris ($95.00\%$). Zero regressions across all 22 shift states (`ShiftStateFastPathSemanticTest.kt`). Editor precedence preserved under runtime config mutations (`EditorSpecificLayoutPrecedenceTest.kt`). Release manifest verified zero-internet (`android.permission.INTERNET = ABSENT`). 295/295 tests pass. Halted at physical human gate.
  - Fast Track F2.17.3: Frame Delivery & Icon Optical Closure. Decoupled host Compose `MainActivity` window from `InputMethod` IME window. Large human-like benchmarks on Nothing Phone 3: Normal Typing (535 IME frames, $P_{50} = 7.49\text{ms}$), Fast Typing (527 IME frames, $P_{50} = 6.97\text{ms}$), Tools (480 IME frames, $P_{50} = 5.81\text{ms}$), Settings (600 host frames, $P_{50} = 7.84\text{ms}$), Idle baseline (0 invalidations). Shift recompute fast path implemented. Dual-method icon audit executed (Method A code geometry + Method B raster ink bounds on isolated test screen). Release manifest verified zero-internet (`android.permission.INTERNET = ABSENT`). Internal test harnesses strictly guarded by `BuildConfig.DEBUG`. Published report `F2_17_3_FRAME_DELIVERY_AND_ICON_CLOSURE.md`. APK deployed to Nothing Phone 3 (`A024`).
  - Fast Track F2.17.2: Production Tools Validation & 120Hz Performance Truth Pass. Identified 120Hz deadline challenges under aggregate measurement. Corrected allocation claims to $\le 0.88\text{ KB/key}$. Verified Tools-closed dormancy (0 recompositions). Factual privacy copy alignment.
  - Fast Track F2.17: Flagship Tools, Settings, Icon & Motion System. Unified Material Symbols Rounded icon system in `AerisIcon.kt`. Fixed 48dp tools header with settings gear reach. Kowalski motion tokens applied. Deployed P1/P2/P3 prototypes to Nothing Phone 3; P2 Premium Cards selected.
  - Program F2.16.2: Pixel-Calm Visual Hierarchy Correction. Stripped idle rail to single `[::]` tool button. Negative space restored. Bottom chin calibrated to 48dp total with zero system overlay collision.
  - Program F2.15R5: Contact-Overlay Draw Cost Optimization & Blind 3-Candidate Testing. Pre-rendered resting state to ARGB_8888 bitmap in `KeyboardBaseBitmapCache`, reducing contact draw CPU to ~0.05ms. Guarded full-surface invalidations. Passed 100% tests.
  - Program F2.15R4: Contact-First Touch Response + Physical Feedback Closure. Decoupled Contact Response Pipeline (DOWN hot path: hitTestKey -> pointer slot write -> haptic request -> dirty key invalidate -> return; zero StateFlow, zero Compose recomposition, zero locks, <0.1ms CPU) from Semantic Input Pipeline (tap/long-press/swipe/glide/commit on UP). Implemented `ContactVisualHotState` 10-slot primitive tracker and draw-phase invalidation via `drawInvalidationTrigger`. Verified 100% tests (`ContactVisualHotStateTest`, `VisualOffPixelInvariantTest`, `EditorSpecificLayoutPrecedenceTest`, `:ime:testBaseAppDebugUnitTest`). Deployed and verified on Nothing Phone 3 (`A024`). Extracted authoritative empirical telemetry (`contact_duration_p50 = 76ms`, `p95 = 112ms`; `down_to_editor_p50 = 83ms`, `p95 = 116.2ms`; `contact_to_haptic_request_p50 = 3.64ms`, `p95 = 5.18ms`; `contact_ack_draw_cpu_p95 = 2.14ms`). Ready for physical human typing evaluation.
  - Program F2.15R2: Flagship Touch Core Recovery. Phase 0 Baseline Reproducibility Audit completed with manifests (`baseline_manifest_A.json`, `B`, `C`) and code diffs (`A_VS_B_CODE_DIFF.txt`, `B_VS_C_CODE_DIFF.txt`). Phase 1 White Flash permanent elimination (`VISUAL_OFF` verified via `VisualOffPixelInvariantTest` with 0 pixel difference). Phase 2 Probe Effect eliminated: rewritten `TwoThumbRolloverTracer.kt` with a lock-free preallocated primitive ring buffer (0 bytes allocation, 0 locks; `TwoThumbRolloverSessionTest` 100% pass). Phase 3 Pointer State Ownership Audit published in `POINTER_STATE_OWNERSHIP_TABLE.md` identifying P0 global variable bugs (`latestTouchObservation`, `hysteresisActiveKey`, `activePressedKey`). Phase 4/5 Overlap Order Inversion proven. Phase 8 Competitor Reference Lab initialized (`reference_lab/android_a024/`). Candidate `BASE_A` deployed to Nothing Phone 3. All feature work frozen until user physically tests A, B, and C.
  - Task F2.15R: Forensic White Flash Elimination (`[CODE_PROVEN]`: Root cause `CoreVisualMode.ONE_FRAME_ACK` strobe from dark to near-white `#E1E0D9` for 8.3ms eliminated via `VISUAL_OFF`). Built `VisualOffPixelInvariantTest` verifying `PIXEL_DIFF = 0`. Prepared 3 bisect baselines (`BASE_A` commit `5cd091a` / `70c9064`, `BASE_B` commit `0891144` / `24d07a3`, `BASE_C` commit `f7bf532` / `f00bc66`), all forcing `VISUAL_OFF`. Candidate `BASE_A` deployed to Nothing Phone 3. All feature work frozen until user physically tests A, B, and C.
  - Program F2.15: Zero-Fabrication Flagship Experience Closure. Retracted unproven reviewer personas and arbitrary percentage scores. Defined binary `OPERATIONAL_100` standard. Formally declared `APPLE_PHYSICAL_AUTHORITY = BLOCKED` pending physical iPhone reference. Completed Phase 1 Multi-Pointer Forensic Audit: isolated 31 mutable scalar fields in `InputSessionController.kt`, `GestureEngine.kt`, and `AerisKeyboardSurface.kt` operating as `GLOBAL` instances, proving that overlapping two-thumb typing mathematically causes cross-pointer coordinate contamination (drifts up to $300\text{dp}$) and swallowed taps.
  - Fast Track F2.13: Premium Calm Press Core. Overrode F2.12B quality gates based on user authority (`FAIL_USER_OBSERVED`). Discovered and resolved the root cause of the "catching / sticking / heavy" defect: lack of multi-touch rollover tracking in both Compose and Direct input loops. Implemented `activeKeyPointers` concurrent tracking and automatic rollover key conclusion. Reopened pointer delivery decision: set `COMPOSE_POINTER_INPUT` as baseline physical candidate; kept `DIRECT_MOTION_EVENT` as internal A/B only. Implemented two core visual modes: `ONE_FRAME_ACK` (subtle 2-4% tonal lift for 1 presented frame, no scale/animation) and `VISUAL_OFF`. Implemented Blind Haptic Lab V3 in `InKeyboardQuickSettingsPanel` with 5 blind candidates (`A`, `B`, `C`, `D`, `E`) and 3 timing alignment points (`HitTest`, `Mutation`, `Invalidation`). Deployed to Nothing Phone 3 (`A024`).
  - Fast Track F2.12B: End-to-End Touch Delivery + Perceived Smoothness Closure. Rejected by user physical authority (`FAIL_USER_OBSERVED`). Automated 350-character cadence test redesignated as `HI_AUTOMATED_FAST_TYPING_STRESS = PASS`.
  - Phase 1: Gesture Engine & Gboard Baseline (`7f653ec`)
  - Phase 2A: English Prediction Core (`2536cde`)
  - Phase 2B / 2B.1b: Hindi Enhanced InScript Core & BIS IS 16350 Traceability
  - Phase 3 (3A–3K): Quantized INT8 KV Neural Engine & Local Lexicon Layer
  - Phase 4A / 4B: Release Safety Baseline & Zero-Network Certification
  - Phase 4C (4C-1–4C-5): Language Switching, Onboarding, Backspace Acceleration, Sentence Auto-Cap, Personal Vocabulary V1 (Session-Only), Optional Keypress Sound
  - Release Blocker R1 & 200k Lexicon (`AERX_SORTED_BINARY`)
  - Phase 8 (Steps 1–8.6): Candidate Funnel, Non-Destructive Normalization, V3 Ranker
  - Fast Track F1 (F1–F1.3): Safe Beta Commit (`MS183_KM20`), Script Intent Modes, On-Device Instrumentation
  - Fast Track F2 (F2–F2.4): Touch Physics, DOWN-Based Ownership, Visual Polish Parity Audit
  - Fast Track F2.5: In-IME Tool System (Emoji, Clipboard, Text Editing, Themes, More), In-IME Quick Settings Panel
  - Fast Track F2.6: Gboard-Anchored Physical Calibration on Nothing Phone 3 (1110px / 370dp IME height, 60dp bottom chin, 258dp canvas, 44dp toolbar, Spacebar center Y=2550px / Delta 0.5px). Baseline geometry FROZEN
  - Fast Track F2.7: Initial Touch Intent & Haptics investigation (`IMPROVED_NOT_CLOSED`)
  - Fast Track F2.8: Aeris Tactile Engine V4: Contact-Ellipse Intent Model, Sigma Math Formalization, Sequence-Level Latin Typo Recovery (12/12 Diagnostic Smoke Pass), Instant DOWN / 45ms Critically-Damped Release Press Language, Latency & Skew Optimization ($P_{95} \le 8.1\text{ms}$), A024 Haptic Capability Audit V2, and 4 Clean Product Haptic Profiles
  - Fast Track F2.9: Glass-Touch Response Closure: Eliminated 45ms sticky release delay (0ms Instant Snap), subtle optical feedback (Very Subtle ~2% tint vs 10.4% button plunge), pre-ML immediate haptic dispatch ($0.4\text{ms}$), Bounded Drift Hysteresis ($R_{\text{lock}}=12\text{dp}$), full monotonic touch-to-text timeline instrumentation, zero-allocation hot path, deployed to Nothing Phone 3 (`A024`).
  - Fast Track F2.10: Glass Bubble Press Engine + Tactile Synchronization: Marked `REJECTED_USER_OBSERVED` based on user physical testing (touch slower, haptic dull, fast typing impaired). Bubble visual engine preserved behind internal flag only.
  - Fast Track F2.11: Raw Touch Responsiveness + Mis-Press Closure: Visual experimentation frozen (`PRESS_VISUAL=OFF`, `RELEASE_ANIMATION=0ms`). Restored system semantic haptic default. Disabled 12dp hysteresis retarget (`PRIMARY_VISUAL_KEY_OWNERSHIP = ACTION_DOWN_ONLY`). Decoupled physical key ownership from parallel Top-4 spatial recovery. Synchronous hot path audited ($P_{95}\le 0.28\text{ms}$ DOWN, $P_{95}\le 0.15\text{ms}$ UP). 250 physical thumb taps benchmarked.
  - Fast Track F2.12: Touch Coordinate Contract + Physical Target Accuracy Closure: Removed unconditional `FLAG_IGNORE_VIEW_SETTING`. Unified coordinate transform pipeline audited across all 7 spaces. Mathematical verification of `touchBounds` vs `visualBounds` proved zero horizontal delta (`deltaX = 0.0000`). Root-cause of F2.11 inaccuracies identified: missing 8dp spacer in benchmark HUD (24px vertical shift), rapid tap null-action fallback bug, and backspace cascade pollution. Screen-to-Canvas probe and Center Calibration modes implemented.

---

## 2. Active Quality Gates (F2.15 Operational 100 Standards)

```ini
# Authoritative Release & Publication Posture
PRODUCT_STATUS              = ACTIVE_DEVELOPMENT
REPOSITORY_VISIBILITY        = PUBLIC
PRODUCT_RELEASE_STATUS      = HOLD_UNTIL_LAUNCH_READY

PLAY_INTERNAL               = NOT_READY
PLAY_CLOSED_TEST            = NOT_READY
PLAY_PRODUCTION             = BLOCKED

GITHUB_PUBLIC_RELEASE       = BLOCKED
MAIN_BRANCH_PROTECTION      = ACTIVE_RULESET_30127582

MIGRATION_STATUS            = COMPLETE
PRODUCT_LAUNCH_STATUS       = NOT_READY

# Operational 100 Criteria (No Subjective Percentage Scores)
OPERATIONAL_100_STATUS                  = IN_PROGRESS
ZERO_KNOWN_CRITICAL_ARCHITECTURE_DEFECTS= FAIL_IN_PROGRESS (31 Global scalar state fields audited)
COMPETITIVE_MEASURED_ACCURACY           = UNKNOWN_PENDING_TRACE
COMPETITIVE_TOUCH_RESPONSE              = UNKNOWN_PENDING_ISOLATION
COMPETITIVE_CORRECTION_BURDEN           = UNKNOWN_PENDING_LAB
COMPETITIVE_TWO_THUMB_BEHAVIOR          = FAIL_PROVEN_STATE_COLLISION
NO_MATERIAL_JANK_REGRESSION             = PENDING_RENDER_PROFILING
USER_APPROVED_GEOMETRY                  = PENDING_PHYSICAL_VERIFICATION
USER_APPROVED_HAPTIC                    = PENDING_BLIND_SELECTION
USER_APPROVED_FAST_TYPING_FLOW          = FAIL_USER_OBSERVED
USER_APPROVED_CALM_PREMIUM_FEEL         = FAIL_USER_OBSERVED

# Competitor Physical Authority
GBOARD_PHYSICAL_AUTHORITY               = ACTIVE_ON_DEVICE (A024 Black Box)
SWIFTKEY_PHYSICAL_AUTHORITY             = ACTIVE_ON_DEVICE (A024 Black Box)
APPLE_PHYSICAL_AUTHORITY                = BLOCKED (No physical iPhone reference)

# F2.13 Latency & Skew Statuses
HI_HAPTIC_RENDER_SKEW_P95               = 8.112ms
HI_HAPTIC_BUZZINESS_STATUS              = AUDITED_V3_PREPARED
HI_USER_OVERALL_TACTILE_PREFERENCE      = PENDING_HUMAN_EVALUATION
```

---

## 3. Frozen Components (Immutable Invariants)

- **Physical Keyboard Geometry:** F2.6 calibrated geometry (top Y, alphabet row heights, row gap 9dp, col gap 6dp, side padding 5dp, spacebar center Y=2550px, bottom chin 60dp). Geometry changes strictly prohibited during touch/haptic tuning.
- **Neural Architecture:** `hi-IN.onnx` sequence-to-sequence model and INT8 KV runtime (7.48M parameters, $\alpha = 0.5$). Retraining is locked.
- **Ranker & Commit Policy:** Ranker V3 weights (`LearnedCandidateRanker.kt`) and `BetaSafeCommitPolicy.kt` (`MS183_KM20`).
- **Privacy Boundary:** Zero network permissions (`INTERNET` strictly absent).
- **Editor Precedence Contract:** `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE` (Phone/Number keypads locked).
- **Surface Renderer:** Single unified `AerisKeyboardSurface` Canvas (Compose buttons forbidden).
- **Touch Resolution:** DOWN-based key ownership (Centroid override permanently eliminated).
- **Touch Visual Separation:** `ACTION_DOWN` instantly highlights physical primary key; decoder linguistic inference never jumps pressed key.
- **Vocabulary Policy:** Personal vocabulary is session-only in-memory LRU (zero disk persistence).
- **Host GPU Policy:** AMD Radeon RX 6700 XT DirectML is available and qualified for explicitly configured ONNX Runtime evaluations via `.\.venv-directml\Scripts\python.exe` with `DmlExecutionProvider`. Gradle/JVM tests and statistical scripts remain CPU-based.

---

## 4. Target Hardware Specification

- **Device:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 17 / API 37)
- **Display Resolution:** $1260 \times 2800$ pixels ($420.0 \times 933.3$ dp)
- **Display Density:** 480 dpi (`scale = 3.0 px/dp`, 120Hz VSYNC refresh)
- **Active IME Service:** `com.aeris.keyboard/com.aeris.ime.service.AerisInputMethodService`

---

## 5. Next Gate & Mandatory Stop Rule

- **Next Gate:** Physical Human A/B Tournament on Nothing Phone 3 (`SYSTEM` vs `AERIS SOFT` vs `AERIS CRISP`, then Aeris Winner vs `GBOARD`).
- **MANDATORY STOP RULE (STRICT):**
  - **DO NOT START STEP 10 (Competitive Typing Benchmark) [BLOCKED].**
  - **DO NOT START FINAL BENCHMARK [BLOCKED].**
  - **DO NOT START PHASE 4D [BLOCKED].**
  - **DO NOT MODIFY KEYBOARD GEOMETRY.**
