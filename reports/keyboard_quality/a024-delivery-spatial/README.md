# A024 touch delivery and English typo recovery

**Physical verdict remains failed.** The second Standard G1 felt better. The owner still reports slow two-thumb typing and missed input. No owner miss count or typing samples were collected. The following are fixed synthetic trials.

## Changes retained

TouchLikelihoodProvider keeps the physical DOWN owner first and clamps relative costs at zero. The English generator discarded every alternative costing 0 through 0.01, including a tied or more likely neighbour. It now excludes the owner by key ID. A W/E boundary regression preserves W as the physical key and `timw` as output and recovers `time` as a suggestion.

A substitution cannot recover a missing second strike. For an unknown English token of 3–6 ASCII letters, the existing generator checks up to six repeated-letter positions against the local packed lexicon. It requires corrections enabled and aligned touch evidence for every letter, skips already doubled positions and offers only exact matches. The result goes through the existing ranking path off the touch thread. Choosing the suggestion is explicit. Space policy, DOWN ownership and highlight stay unchanged.

Both new failure cases were red on the original generator. The revised IME session test found all 8 intended words in the top three for helo, bok, ned, fel, slep, wek, realy and swet. All 8 literals survived Space. The tests also cover disabled corrections, suppressed predictions, reversed and missing observations, known words and exact acceptance with one trailing space. These examples measure recovery on selected words, not general typing accuracy.

## Nothing Phone 3 before the spatial revision · 14 December

One pass per mode in order Compose, Direct, Gboard. A blank height probe and short warm-up preceded each measured short and rollover set. The same isolated profileable BaseApp release F was used for both Aeris modes with ART speed, G1 Standard, CONTACT_ACK_V2, Light, no popup or number row. The runtime setting selects Compose pointerInput or Direct pointerInteropFilter. Geometry, haptics and renderer were fixed. The separate EditText process received UiAutomation finger MotionEvents. Display reported 120 Hz at both ends of each run. Median VSP periods ranged from 8.286 to 8.291 ms.

Gboard 18.8.3.1022711984-beta-arm64-v8a on A024 was 1110 px high versus 966 px for Aeris. Row anchors were about 2063, 2223, 2384 and 2549 px versus 2042, 2211, 2381 and 2550 px. Identical screen points have different relative offsets. The editor requested no personalized learning on Gboard. Applying this flag to Aeris changed the session and height to 1110 px. The guard stopped those attempts before the sequence. Gboard provides an external editor reference with these limitations. Its internal press, gesture, correction and haptic states are unavailable.

### Short taps

35 contacts spaced at 82 ms, variable offsets and nominal holds 16–48 ms. All three produced exact 26/26 single-letter insertions, 9/9 final words and correct separators. Times are median / nearest-rank p95 in ms for matched frames.

| Run | Press matched | Presented after controller UP | Controller DOWN to pressed mark | Inject DOWN to presented press | Inject UP to unpressed frame | Inject UP to editor presentation |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Compose | 27/35 | 21/27 | 0.67 / 1.58 | 43.87 / 52.41 | 30.02 / 34.66 | 35.22 / 40.62 |
| Direct | 31/35 | 26/31 | 0.60 / 0.79 | 42.80 / 50.98 | 29.85 / 34.73 | 34.05 / 38.14 |
| Gboard | unknown | unknown | unknown | unknown | unknown | 35.98 / 40.55 |

For an undrawn press the unpressed frame verifies only the final state. First press appeared after injected UP on 23/27 Compose and 27/31 Direct. The eight Compose draw misses had actual MotionEvent holds of 17–28 ms and just 1.59–8.32 ms between state markers. The four Direct misses had 16–20 ms holds and 1.01–3.92 ms between markers. Drawn contacts had at least 9.65 ms and 5.88 ms respectively. The slot was cleared before any pressed draw for those 12 contacts. All 12 committed. This explains a visual miss in the fixture. The owner's natural misses remain unclassified.

| Short run interval | Compose ms | Direct ms |
| --- | ---: | ---: |
| Inject DOWN to deliverInputEvent | 15.20 / 23.56 | 14.63 / 20.49 |
| deliverInputEvent to controller | 0.67 / 1.19 | 0.62 / 1.03 |
| Controller to haptic return | 0.96 / 2.26 | 0.85 / 1.11 |
| Event time to haptic return | 17.95 / 26.52 | 16.37 / 22.45 |
| Controller to presented press | 28.35 / 32.60 | 27.86 / 31.67 |

Most pre-controller time preceded Android's app delivery callback and includes synthetic injection overhead. Direct's editor p95 was lower and unpressed p95 slightly higher. A single pair with different actual hold distributions, small handler differences and missed draws in both cannot establish a latency winner. Keep Compose.

Light uses the existing system tick on DOWN. All 218 Aeris requests returned true. The median gap from haptic return to matched pressed presentation was 27.34 ms on Compose and 27.27 ms on Direct. Motor onset, strength, tactile synchrony, physical display latency and perceived softness remain unmeasured. Keep Light.

### Overlap

37 pairs with MOVE and alternating release order, nominal 137 ms per pair. Each run produced 54/54 raw letters and 20/20 words with exact final output. Aeris dispatch IDs matched all 74 accepted DOWNs in order per run, with no cancellation, false rejection, duplicate or non-tap action. Two DoubleTapKey actions per run committed normally. Slot masks confirmed independent clearing. This tests about 14.5 contacts/s over five seconds. Maximum throughput and long endurance remain open.

| Run | First injection to final editor presentation | Individually linked editor versions |
| --- | ---: | ---: |
| Compose | 5086.8 ms | 55/74 |
| Direct | 5084.1 ms | 56/74 |
| Gboard | 5093.2 ms | 74/74 |

Intermediate editor versions can coalesce when ordered commits happen together after a thumb lifts. The nth release cannot be assigned to the nth edit in reversed pairs. Gboard reached 2/4 intended words on the spelling challenge. Earlier Aeris F reached 2/4 in the [previous study](../2026-12-13-a024-comfort/thumb/README.md). These were separate trials with different settings and relative offsets.

### Attribution

[Contact data](contacts.csv) uses ms. The dispatch column ends at controller entry. On, tick and press start there. Hold is the controller interval and event_hold uses event timestamps. Clear starts at controller UP. Send intervals start at injection. After_up uses controller UP. Blanks are unavailable or inapplicable.

[Extraction](replay/extract.py) joins a draw marker to process and doFrame token, then the app layer to a unique SurfaceFlinger display token. [Aggregation](replay/summarize.py) requires valid presentation types and app completion at or before display completion. Timings end at that SurfaceFlinger estimate. Callback, app finish, editor mutation and adapter return are separate milestones. Traces reported discarded chunks and skipped scheduler events. Action and edit counts were cross-checked. Precise CPU wait attribution remains uncertain. Raw traces remain local.

## Emulator follow-up · 21 December

A024 became unavailable on ADB. The following checks used a read-only API 37 emulator at 1260×2800, 480 dpi, 60 Hz, the same external editor and 966 px IME height guard. These results do not measure phone responsiveness. The spatial release trial restores F visual code and changes only the generator.

| Spatial release scenario | Result |
| --- | --- |
| Short, roll, burst | Exact 26, 54 and 26 raw letters and 9, 20 and 9 final words |
| Release order, repeated letter, punctuation and Space | Exact 14 literal letters and expected final output |
| Delete and reversed pairs | Exact 5 literal insertions, correct final 3 letters |
| Q/P/A/L edge sequence | 16/16 raw and final |
| Four deliberate blank points | 0 edits |
| Double-space shortcut | Exact period and space |

These eight cases passed with 143/143 raw letters including intentionally deleted letters. A failed initial window guard was retried with a blank probe before typing.

**Candidate acceptance.** The additional fixture types four off-centre strokes with MOVE, allows 650 ms for the rail, checks the literal, then taps the centre via MotionEvent. It verifies exact replacement plus one Space. A fixed slot can contain a different suggestion. The first exploratory centre trial failed on both builds despite intact literal input. In a separate three-slot probe on the revision only the centre produced the target. The initial revised automatic spelling result was 1/4 with correct raw letters. These exploratory mismatches remain unexplained.

Three repeated trials per build followed one short warm-up each, revision first, then F. No data clear between runs. Each alternated explicit centre selection and the four-word spelling challenge.

| Build | Raw helo before selection | Exact hello plus Space | Raw spelling sequence | Intended words after separators |
| --- | --- | --- | --- | --- |
| F | 3/3 | 0/3 | 17/17 each | 1/4, 1/4, 1/4 |
| Spatial | 3/3 | 3/3 | 17/17 each | 2/4, 2/4, 2/4 |

The revised separator output matched existing policy in all three runs. Two deliberate errors remained. The initial variability, fixed order and unchanged automatic correction code preclude attributing the separator difference to the generator. The repeatable gain is an explicitly accepted offer in this fixture. This does not establish automatic typo recovery at normal typing speed.

**Excluded visual trial.** The [isolated patch](undrawn-trial.patch) allowed an undrawn letter or Space to draw once within 24 ms of logical release and requested another redraw. Both builds had exact short and roll output. Only 7/35 short contacts per build had a pressed draw before the next DOWN. Four baseline and seven trial presentations linked, with median injection-to-controller times of 40.57 and 113.41 ms respectively. Host load differed substantially during these recordings. Neither a reliable latency win nor improved draw coverage was demonstrated. No release extension or drawing-layer change entered the main build.

## Identities and reproduction

| Artifact | SHA-256 |
| --- | --- |
| Verified original BaseApp debug, com.aeris.keyboard | 2E3DE2FB5491793D37902532B7C7F92C0C42FE5D58185B9723984EFD3619ACEE |
| A024 F and emulator baseline, com.aeris.frameb | F1F8E3BD9F67B174CF3B530F4149C3D56CC08672D8A024A5C26695773C1B1593 |
| A024 editor, dev.aeris.frameprobe | EF2600B00CC4005D53CE218CC4AFCEBCDDF4C6D0BBDACB48316952C7F81E5315 |
| Emulator visual trial | 94E79A0A606E2F1FCA0AB8DD4BCC5A2A82CA729479D1DB65FC96EBE4AE308407 |
| Emulator spatial release | C21D45853DE3A2BB9A961799F25B1A7CCEC4A5875835C46F6113B45AA4529A9B |
| Emulator three-slot editor | B8B814C4F4563C7B2DB4F7CFD681A4C68A6B738A0F5703855FC2B1E25EF9D820 |
| Signed BaseApp debug preview | 239A9C8CF4A6061C534A164FEC1AB5B0E5F1403A6DDDEFD54E60F16E014CB9F8 |

Source c62654b plus the local worktree including the three earlier fixes. The original phone package was hash-verified before testing and never targeted for installation or data changes. Recheck A024 selection and clean up only the two test packages by exact hash on reconnect. Current phone state is unconfirmed. The preview in `app/build/outputs/apk/spatial-preview/Aeris-spatial-preview.apk` was built separately without instrumentation and matches the original debug signing certificate. It has not been installed on A024. The original debug APK still matches the verified hash.

To reproduce in an isolated copy apply [probe.patch](replay/probe.patch) for test identity, profileability, fixture settings and non-text markers. Use the generator at c62654b for F and the revised generator for spatial. Assemble BaseAppRelease. Apply the visual trial patch only on top of instrumented F in a separate copy. Compile the [editor](replay/Editor.java) and [trial](replay/Trial.java) with the [test manifest](replay/AndroidManifest.xml). The [recovery patch](replay/recovery.patch) adds the emulator centre, left and right cases. Use only the synthetic foreground editor. Verify size, height, mode and package hashes. Set delivery through the existing SET_TOUCH_DELIVERY_MODE broadcast scoped to the test package.

For A024 analysis put the six local traces (cmpC, dirC, gbC plus short and roll with extension .pftrace) in a scratch copy of replay. Run `python extract.py <stem>` for each and `python summarize.py` with the Perfetto Python package. Regeneration matched the CSV hash. The [A024 config](replay/frame.pbtxt) uses 8.6 seconds. On the emulator the first short recording lacked the end marker, so only longer 18 second captures were considered.

**Checks.** Six Gradle test tasks forced to execute offline. Touch 21, gesture 9, layout 30, core 27, prediction 67 and IME 236. Total 390 passed with zero failures, errors or skips. Includes 5 editor precedence and 21 two-thumb tests. Separate debug preview and instrumented releases built successfully. [Hindi ranker parity](hindi-parity.md) remains failed and outside this total. The separate input-engine suite was not rerun over the frozen export.
