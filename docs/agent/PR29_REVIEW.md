# PR 29 review evidence

The original 36 inline threads are listed in GitHub order. Four bodies were empty in both the connector and REST response. Those entries describe what could be checked independently at the anchor. Their descriptions are not quotations. No physical acceptance or new training is inferred.

The six CI tasks passed 428 tests locally. BaseApp debug passed another 15 app tests and assembled. The wider input-engine suite still reports the [separate Hindi parity discrepancy](../../reports/keyboard_quality/a024-delivery-spatial/hindi-parity.md). The security and rail probes used a disposable emulator, a separate synthetic editor and character counts only.

| Thread | Finding and verification |
| --- | --- |
| [1](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607238) | G0 fixed-height layouts now use 205.68 dp for four rows. G1 and G2 remain 224.5 dp. The keypad test compares the actual compiled phone rows, and checks number and emergency height. |
| [2](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607261) | RuntimeGeometryExporterTest locates A–L and Space by key identity with numbers on and off. |
| [3](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607278) | Four ownership boundaries are checked at density 2.5 against actual compiled edges. The service supplies display density. |
| [4](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607291) | Empty body at the old endpoint fallback. Boundary search now starts at verified key centers and omits transitions with an inactive endpoint or intervening gap. The four expected shared boundaries are tested. |
| [5](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607304) | Both standalone study actions were missing from the filter. Both reached the debug receiver in the emulator. BenchmarkSessionTest checks eligibility separately. |
| [6](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607316) | G0 and G1 exports coexisted on the emulator. All three names are checked by RuntimeGeometryExporterTest. |
| [7](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607329) | RuntimePersistenceTest verifies restoration, changes without an IME and ignored stale reinitialization. The emulator retained G0 across a keyboard process restart. |
| [8](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607344) | Previously an exported receiver accepted unprivileged broadcasts. Registration is now debug-only with android.permission.DUMP on both Android paths. A separate ordinary app requested G2 and the profile stayed unchanged. Shell could set G0. |
| [9](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607360) | RESET_DORMANCY now reaches reset(). BenchmarkSessionTest increments and clears all three counters. |
| [10](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607372) | BenchmarkSessionTest changes the layout after a miss. The run ends with one PROFILE_X record and matching file and dataset identity. |
| [11](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607386) | Removing the language key, comma or period independently prevents the bottom-row study from starting. The manager validates every prompted ID. |
| [12](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607396) | Empty body at the NO_HIT early return. In a prompted study a released miss now counts once without owning a key. BenchmarkSessionTest checks cancellation, duplicate UP and another pointer. Ordinary misses stay inactive. |
| [13](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607411) | Two queued releases at 1000 and 1100 ms failed before the change. The saved UP timestamps now yield a period and space after the earlier letter. A 451 ms interval keeps both spaces. Both release orders, repeats and cancellations are covered. |
| [14](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607430) | Empty inline body. The review summary identified reflection while drawing. DebugHitMapConfig now refreshes at input-view start. Rendering reads one cached Boolean. |
| [15](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607444) | PhysicalContainmentContractTest starts at x=493 on Q and moves to 498 in the 495–505 gutter. UP commits Q. |
| [16](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607461) | The new multiline fixture accepts newline and checks the buffer before the shift assertion. Its coroutine scope is cancelled at teardown. |
| [17](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607474) | BottomRowAlignmentAndSafeAreaTest now transforms real bottom key faces and touch bounds to screen coordinates and checks the chin boundary. |
| [18](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002607492) | Both fixture variants require the compiled English layer ID before exporting. Emergency fallback remains available to production. |
| [19](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623602) | Both setup and advanced test entries are debug-only like the route. The debug settings path is retained. |
| [20](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623616) | Empty body at the size verdict. 125 pixels at density 3 is 41.7 dp wide, below 48 dp. The claim was corrected. Source links are relative and the original capture stays private. |
| [21](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623626) | The old manifest labels 200000 rows canonical and Samanantar cleared. DATA_PROVENANCE now distinguishes 186304 unique headwords, 13696 variants and unresolved rights. |
| [22](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623636) | Inspection of the live panel confirmed a fixed P2 grid. Prototype pills are removed from current testing instructions. |
| [23](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623649) | Restored the upstream 2016 copyright line from [stopwords-mr](https://github.com/stopwords-iso/stopwords-mr/blob/master/LICENSE). |
| [24](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623661) | The same-mode restart test failed with a retained panel. Tools now use session-owned state cleared when the next editor starts. |
| [25](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623673) | ItransBenchmarkTypingTest verifies a composing word survives both emoji and clipboard insertion. Tool text is not submitted to prediction. |
| [26](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623684) | The emoji panel uses executeCanonicalBackspace through a required callback. TwoThumbRolloverSessionTest covers canonical deletion after a tool insert. |
| [27](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623692) | The CSV fixture explicitly checks the quoted comma. Both exports were parsed with a CSV reader and each contains 67 records. |
| [28](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623703) | The handoff now describes DOWN-order waiting, gesture exceptions and independent feedback. Reversed releases are tested. |
| [29](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623708) | The handoff commands now include prediction-engine as in .github/workflows/ci.yml. |
| [30](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623712) | Replaced the obsolete settings route with package-scoped debug shell commands. GET and SET were exercised on an emulator. |
| [31](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623729) | 9 ms exceeds 8.33 ms. Both F2.17.1 rows now fail the target. |
| [32](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623736) | F2.17.3 median-only rows are superseded. F2.17.5 recorded 16 deadline misses per 120 frames for both cadences. |
| [33](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623739) | The regenerated multilingual CSVs put x=385 inside comma on both profiles. At screen y=2540 use x=420 to discriminate. G1 runtime targets were not changed. |
| [34](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623745) | The new inventory gives sizes and full Git-byte SHA-256 checksums. The historical PNG is explicitly excluded from probe selection. |
| [35](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623752) | Collapsed cursor movement and default Hindi transliteration do not exercise selection replacement or InScript. Both unsupported verdicts were withdrawn. |
| [36](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5002623771) | The old A024 point was above the IME. In a separate 1260 × 2800 emulator run a tap at (600,1762) inside the exported rail kept the count at zero. A valid key then raised it to one. A024 remains unverified. |

## Additional ordering finding in the review summary

With A held and B released, a subsequent symbol switch discarded both letters. Cancelling the held A also lost the accepted B. Both regressions failed on a74f040. Queue the symbol switch behind earlier eligible actions and retain the accepted key on deferred taps. The rerun commits AB or B respectively, and a third regression verifies a letter released while the switch waits. Session end and global cancellation still discard deferred edits.

## Follow-up review of c805faf

The two focused test classes reproduced five failures on c805faf. All seven added regressions pass after the changes. The build guidance was checked against the actual isolated build paths.

| Discussion | Evidence |
| --- | --- |
| [37](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5003533549) | A restored 700 ms hold setting still used 300 ms on startup. Initialize the gesture engine from the initial snapshot. The regression verifies the value before any setting changes. |
| [38](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5003533561) | The assembly task writes to the checkout's debug output. NEXT_TASK now calls for an isolated copy before assembly. The original APK hash was preserved. |
| [39](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5003533576) | Simulated storage failure lost the pending export on the next start. Suspend capture, block replacement and retry on STOP in the same manager. Recovery exports exactly one recorded tap. |
| [40](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5003533585) | Tool insertion after composition counted the displayed span twice. The test now matches the actual UTF-16 cursor at the end of the committed word and emoji. |
| [41](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5003533599) | A queued symbol switch dropped a later held C, producing only a. Waiting for overlapping edit contacts preserves ac. Alternate symbols and pointer cancellation have dedicated regressions. |
| [42](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5003533620) | Releasing B before A with one-shot Shift produced AB. Dispatch retains the owned key ID and permits a case-only transition. Both release orders now produce Ab. |

## Additional review summary checks on 7efcee2

Five focused cases covered delayed edits and cursor callbacks. Four reproduced defects and the expected editor echo was a passing control.

- A selection change let a deferred Backspace remove the z in xyz. A cursor jump inserted ab after xy. A changed selection now cancels waiting edits and their blocking contacts. A normal editor echo still yields xab.
- Moving the caret between two spaces 100 ms apart replaced x with a period. The shortcut now disarms on an external selection change.
- A letter accepted before a queued symbol switch was interpreted literally after the switch. The accepted layer now travels with the tap. The Hindi regression retains ka in composition while the visible layer switches to symbols. Physical ownership and model weights are unchanged.
- The study JSON measures contact duration. The worksheet now uses that interval and omits unsupported reaction time. The audit distinguishes pitch from touch coverage, and the chin example uses the 12 dp optical clearance in AerisKeyboardRoot.
- The handoff marks geometry propagation and emoji Backspace as implemented. The visibility documents distinguish the public repository and protected main from blocked product release and open redistribution concerns.

The input-engine debug and release runs on 7efcee2 each passed 192 of 194 tests with one skip and the existing Hindi parity failure. Runtime model checks separately failed on initial readiness, the Hindi fixture and ONNX beam top-1 parity. The security and rail emulator probes predate the queue follow-ups. No physical approval was inferred.

## Follow-up review of b7eef84

| Discussion | Evidence |
| --- | --- |
| [43](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5004381408) | After xy, the delayed 0 to 1 callback discarded the held A and released B. The regression now produces xyab. Keep a bounded history of recent cursor offsets only, consume acknowledged transitions and clear on session changes. A real move back to 1 after a combined acknowledgment still cancels the queued edit. |
| [44](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5004381427) | Checked both geometry calls and the canonical emoji deletion callback. Removed the duplicate open defect entries from the handoff. |
| [45](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29#discussion_r5004381437) | Moved the isolated build requirement ahead of all handoff commands. The original verified APK was hashed separately from the PR build. |

The review summary also prompted an overlapping study check. A second contact that began under prompt 1 was assigned to prompt 2. A held Q could also leak into the editor if capture stopped before release. The pointer now carries the original prompt and run identity. Both contacts remain available for diagnosis. Overlap, early exit and partial checkpoints cannot qualify as a complete block. The single-contact edge run exports 120 records and a completion flag. See the [verification steps](../../reports/keyboard_quality/HUMAN_AB_TEST_READINESS.md).

Genuine external selection changes still discard queued edits and the blocking contact to prevent deletion or insertion at a new selection. There is no separate cancellation notification. Selection callbacks carry offsets and no edit identifier, so an identical user transition and delayed editor callback cannot always be distinguished.

Two same-head CI attempts failed different prediction p99 assertions. Use one Gradle worker to isolate these tests from concurrent IME compilation. Test inputs, counts and limits are unchanged. Two host fixtures now serialize settings collection with language toggles and cancel their own scopes at teardown. The training suite passed 88 tests with local fixtures. No generated model reports or private training assets were staged.
