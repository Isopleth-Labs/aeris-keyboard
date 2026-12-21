# Fast two-thumb input on A024 · 13–14 December 2026

**Physical gate FAILED.** The owner found the second Standard G1 better but still experiences slow thumb typing and misses. The aim is confident eyes-up typing with clear, responsive feedback. No owner text or physical error counts were requested or collected. The failures below reproduce ways a miss can occur. Which one happened during the owner's typing remains unknown.

## Reproduction and fixes

The external Android EditText received all **132/132 raw letters per build** in the order specified by the key sequence. This counts single-letter insertions before any subsequent replacement, including letters deliberately mistyped or later deleted. The 171 intentional key contacts on each build produced 171 accepted DOWNs and 171 tap dispatches. The other four were deliberately inactive margin probes. There were zero duplicate or lost dispatches, false gestures, cancellations or false rejections in these fixtures. A DoubleTapKey on letters is still a tap. Prior centre-only and exploratory experiments are separate.

| Scenario | Original E | Fixed F |
|---|---|---|
| Three 35-contact bursts, 9 words each | 15/27 final words, 12 unintended periods | 27/27 final words, 0 unintended periods |
| Nine overlap pairs with movement, mixed lifts | Two Space/letter pairs swapped and one unwanted period, 1/4 words | All 18 actions in order, 4/4 words including punctuation spacing |
| Quick delete before and after a letter | Two swapped pairs, wrong final buffer | Exact final buffer with both deletes in order |
| Q/P/A/L at inner and outer edges, short and 244 ms hold | 16/16 | 16/16 |
| Inactive left and right row margins | 4/4 NO_HIT | 4/4 NO_HIT |
| Intentional double Space | Period plus Space | Period plus Space |
| Controlled spelling errors and valid control | 2/4 intended words, policy output exact | 2/4 intended words, policy output exact |

[Per-trial counts](trials.csv) include 175 contacts per build. Out-of-position counts compare dispatch sequence with accepted DOWN sequence. Four reversed pairs on E account for eight misplaced actions. A true shortcut has one expected period. The error fixture uses intended spelling as its final target. Its two unresolved errors are deliberate. Word hits compare positions in the final space-separated buffer, separate from raw key matches.

1. **Letters overwritten by a shortcut.** In `go to my home in a quiet place now ` the raw letters were correct. On every original run, actions 6, 14, 19 and 31 triggered the double-space branch. The 50–450 ms timer survived intervening letters. Its delete-before-cursor removed the last character of *to*, *home*, *a* and *place*. InputSessionController now disarms the shortcut on a character. The true two-space shortcut still works.
2. **Out-of-order edits.** A later tap waited only for earlier letters. Space could arrive after the next word began, or a quick Backspace could delete the wrong character. Completed text and quick delete taps now respect preceding unresolved Space and Backspace taps in text layouts. The controller releases contact visuals immediately. It drains pending edits on lift, individual cancellation, cursor glide, swipe activation or the first repeat. Gesture actions retain their own semantics. Global cancellation drops pending taps. Keypad precedence and DOWN ownership are unchanged.
3. **Lost prediction revision.** With a one-element SharedFlow, same-turn releases could invalidate the buffered revision then fail to enqueue the newer one. A deterministic coordinator test reproduced the missing result. Overflow now discards the superseded request and preserves the newest without suspending touch dispatch. This fixes a missing suggestion path, separate from missing characters. The provisional collector is a placeholder. The active path is the per-pointer TouchObservation retained through dispatch, CompositionSession.touchSequence, PredictionCoordinator, DefaultPredictionEngine on Dispatchers.Default, EnglishPredictionModel and SpatialLatinCandidateGenerator. Word-boundary correction remains synchronous and conservative.

## Geometry and spelling

Compared the saved A024 English G1 compiled export (1260 × 2800, 3 px/dp, 966 px IME) with [the same-device Gboard reference](../../gboard_numberrow_off.json). These are existing measurements. Canvas uses compiled visual rectangles. G1 Q measures 107.6 × 139.8 px with a 125.1 × 153.3 px touch cell, versus Gboard's reported 107 × 141 face and 125 × 177 cell. G1 row centres are about 2042 / 2211 / 2381 / 2550 px versus 2018 / 2194 / 2371 / 2549. Space centres are 677 and 690 px. The reference establishes physical proportions only.

TouchTargetEngine checks the row envelope and resolves visual gaps at midpoints. Q/P accept x=8/1252 and reject 2/1258. A/L accept 69/1191 and reject 38/1222 at their row centres. The staggered row spans about 65.6–1194.4 px. No evidence in this sample justified expanding the inactive margins or changing geometry. GestureEngine retains the DOWN key through small moves. AerisKeyboardSurface routes independent Compose slots and draws ContactVisualHotState. All accepted slot masks changed independently and returned to zero.

A deliberate strike 58 px left of P's centre still belongs to P, near O. TouchLikelihoodProvider retains that primary and offers nearby alternatives. The spelling probe used `teh`, `hellp`, `helo`, `hello`. Each build emitted seven spatial-bearing publications in this trial. The known transposition corrected to *the*. The near-neighbour substitution and omission stayed literal. The valid word stayed intact. Spatial alternatives feed suggestions. They do not change the highlighted key or silently replace the word on Space. The spatial generator considers substitutions, while the separator uses the known-correction table. No broader automatic replacement was enabled.

## Timing and limits

Same A024, English Standard G1, Light, CONTACT_ACK_V2, normal correction, punctuation auto-space and double-space period enabled. Separate profileable BaseAppRelease builds, ART speed compilation, fixed synthetic events injected through UiAutomation into the same separate editor. Each install had one identical warm-up. Order E full set, F full set, F repeat, E repeat. [Trial source](Trial.java), [secure test editor](Editor.java), [test-only manifest](AndroidManifest.xml) and [per-contact timings](bursts.csv) are local evidence. The fixtures use MotionEvent DOWN, MOVE, POINTER_DOWN, POINTER_UP and UP. No direct text insertion. The burst uses 61–91 ms target intervals, 27–66 ms actual contacts, off-centre starts and small lateral/vertical moves. Display start/end about 120 Hz and VSP medians 8.29 ms.

| Run | Press | Clear | Editor text | Contacts/s |
|---|---:|---:|---:|---:|
| E1 | 45.47 | 35.78 | 38.52 | 13.23 |
| E8 | 52.11 | 34.26 | 40.01 | 13.18 |
| F1 | 52.86 | 35.38 | 40.88 | 13.18 |
| F8 | 53.51 | 35.05 | 41.39 | 13.17 |
| F reverse | 53.14 | 34.82 | 39.57 | 13.20 |
| E reverse | 52.53 | 39.21 | 41.65 | 13.18 |

Times are nearest-rank p95 ms from synthetic MotionEvent eventTimeNano to the linked SurfaceFlinger frame end, including injection. Press uses DOWN, clear and editor use UP. Match a slot mask or the final editor mutation version for that tap to the enclosing doFrame and process/layer token, then a unique display token as in [the prior study](../response.md). Controller-based times are separate CSV columns. Contacts/s covers first event DOWN through last editor presentation. Fixed offered load measures delivery under this cadence, not maximum speed. No physical display or finger latency was measured.

Pooled p95 press increased 52.03 → 52.86 ms, clear decreased 35.94 → 35.04 and editor text was nearly flat at 40.43 → 40.37. UP to editor mutation fell 5.92 → 4.10 ms. Ordinary controller UP to dispatch p95 was 1.09 → 1.38 ms. No general speed win established. Reverse lifts intentionally wait for the earlier edit, up to 50.5 ms after the slot cleared on F. No new timer. Per-endpoint counts were 105/105 on E and 104/105 on F. F8 #10 cleared in about 10 ms before any pressed draw, despite a correct commit. F8 #2 text and #33 clear were Unspecified Present. Blank fields are excluded. Scheduler skips and discarded-chunk counters limit diagnosis.

- E SHA-256 `E1F7EC8F77863EFA204FA83E55915D4993A2FEE2BB2FB94728B112C7F93ACBC0`
- F SHA-256 `F1F8E3BD9F67B174CF3B530F4149C3D56CC08672D8A024A5C26695773C1B1593`
- Test editor SHA-256 `DC45373CB8C566F79F225E66C243E98F96D68E4427E360B0FD7278ED2AE8BAE3`

## Build and regression checks · 14 December 2026

Four red tests reproduced the shortcut, Space order, quick delete and coordinator failures before the patch. The 17 rollover tests now include gesture takeover, cancellation, held delete, an adjacent P/O strike and a real spatial result for *hello* with the physical P preserved. No prediction threshold, autocorrection table, renderer, G1 geometry, haptic setting or Indic model/policy changed. No extra drawing layer or single-call experiment is present.

- Passed 21 touch, 9 gesture, 30 layout, 27 core model, 67 prediction and 232 IME tests (386 total, no skips). All five editor-layout precedence tests passed. An incremental build failed to resolve two existing Kotlin declarations. Recompiling with Kotlin incremental compilation and the build cache disabled passed IME tests and assembled BaseApp debug.
- The additional input-engine task is `:input-engine:testDebugUnitTest`. The BaseApp-flavoured task does not exist in that module. Its full run reported 188 passed, 5 failed and one skipped (RealWorldQualityAcceptanceTest.testProductionQualityGateThresholds). Four Step9 classes exhausted the test worker heap. All four passed on a targeted rerun with a 2 GiB heap and a fresh worker per class.
- CanonicalProductionEvaluationHarnessTest.test07_learnedRankerFeatureParityAndTieBreaking still failed. Running the Python verifier separately reproduced 20,646/41,945 feature matches and zero score matches. The input-engine module has no dependency on either changed product module. No frozen ranker or data changes were made to clear this failure.
- Installed `app/build/outputs/apk/baseApp/debug/app-baseApp-debug.apk` via adb update on authorized A024 transport 3. Verified the previous SHA starting 39B99A53 first, APK signing, then exact installed SHA-256 `2E3DE2FB5491793D37902532B7C7F92C0C42FE5D58185B9723984EFD3619ACEE`. Confirmed the selected IME and blank editor opening at 966 px, G1 Balanced Dense, Standard, Compose, CONTACT_ACK_V2, Light enabled, no popup, number row or emoji. The installed debug APK received a smoke check. Performance numbers refer to the isolated release builds. Only temporary test packages were uninstalled.

The physical gate remains failed until a new verdict. In ordinary English two-thumb typing, distinguish a short word losing its last letter, a misplaced Space/delete, a neighbouring key and a correct edit with no press highlight. Counts or impressions only.
