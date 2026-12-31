# Aeris Project Continuity — Next Executable Task

## 2026-12-27 | Complete protected security review

Check required CI, all four CodeQL languages, CodeRabbit and independent approval for the host dependency branch, PR #34 and test JSON PR #13. Preserve PR #31. Refresh the resolved graphs and Dependabot after integration. Track the Kotlin compiler upgrade separately with D8, R8 and Compose compatibility. Do not deploy a release for this review.

## 2026-12-21 | PR 29 follow-up

Check [PR 29](https://github.com/Isopleth-Labs/aeris-keyboard/pull/29) against its exact head. Keep main protected. Check new inline reviews, unresolved discussions, up-to-date branch, required approval and Build & Verify Core Engines. Keep this PR open until those gates and the requested review are complete. See [evidence](PR29_REVIEW.md). Preserve frozen Indic weights and the original Hindi parity test.

Run the commands below only in an isolated build copy at the exact PR head. Preserve the verified APK in the original checkout before testing.

```powershell
.\gradlew.bat :touch-engine:test :gesture-engine:test :layout-engine:test :core-model:test :prediction-engine:test :ime:testBaseAppDebugUnitTest :app:assembleBaseAppDebug :app:testBaseAppDebugUnitTest --max-workers=1 --console=plain --no-daemon
```

## 2026-12-21 | Reconnect A024 and validate English recovery, physical gate FAILED

1. Check adb devices -l for the unique authorized A024 and use its current transport ID. Check the original com.aeris.keyboard APK hash against [the identity table](../../reports/keyboard_quality/a024-delivery-spatial/README.md). Verify or restore Aeris selection. Check for com.aeris.frameb and dev.aeris.frameprobe and remove only these temporary packages if their hashes match the A024 lab identities. Check the temporary a024-13-frame.pbtxt config. Preserve the original app, data, verified debug APK and uncommitted work.
2. In isolated profileable copies, repeat off-centre recovery with the external synthetic editor and matched warm-up. Check the literal before selection, the visible suggestion slot, explicit acceptance and automatic separator output separately. Investigate inconsistent first-run recovery and 1/4 versus 2/4 spelling results with text-free markers for composition revision, selection reset, correction and publication. No speed claim from emulator runs.
3. Repeat A024 delivery in reverse order with actual contact durations, equivalent offsets and FrameTimeline. Keep G1 Standard, CONTACT_ACK_V2, Light, geometry and renderer fixed. Compare a longer burst with Gboard using its own row anchors. Keep both unproven visual experiments and the delivery switch out of production. Do not overwrite the verified debug output with an in-place assemble.
4. The second Standard G1 felt better, yet the owner still experiences slow typing and misses. Physical approval remains required. Record only categories and counts, never owner text. G2 is untested and F2.18B remains gated. Keep [Hindi V3 parity](../../reports/keyboard_quality/a024-delivery-spatial/hindi-parity.md) separate. Do not relax the test or modify weights.

## Previous checkpoint - historical

## 2026-12-14 | F2.18A fast thumb typing · physical gate FAILED

Owner verdict on the speed-tuned baseline — “Still, thumb se typing karne par speed slow ho jaati hai aur typing miss bhi hoti hai.” The second Standard G1 felt better than the first. Natural fast two-thumb typing is still unsatisfactory. No measured owner miss rate. The goal is reliable eyes-up typing, Gboard-level confidence, fluid feedback and a calm Pixel-like surface. Automated results never override this verdict.

**Installed for evaluation** — A024 update-installed BaseApp debug 2E3DE2FB… with data intact. Confirmed active in the blank external editor at 966 px, G1 Standard, Compose, CONTACT_ACK_V2 and Light. [Evidence and run table](../../reports/keyboard_quality/2026-12-13-a024-comfort/thumb/README.md). Bursts improved from 15/27 to 27/27 final words by preventing false double-space periods. Four reversed Space/delete pairs now preserve order. All 16 edge contacts passed before and after. The 4 intentionally inactive points stayed inactive. No geometry change. Spatial suggestions remain separate from automatic correction.

**Next physical check** — Try short English words at natural two-thumb speed in an ordinary field on the installed build. When a miss happens, distinguish a last letter replaced by a period, a misplaced Space or Backspace, an adjacent letter, or correct text with a missing highlight. Record only a category and optional count. Never collect owner text, field captures or raw touch logs. One very short synthetic tap committed with no pressed draw. Measured press p95 rose slightly, so visible speed is unresolved. Keep the current settings and both experiments excluded. G2 remains untested. No F2.18B or geometry approval until explicit owner acceptance.

**Verification** — Run `./gradlew.bat :touch-engine:test :gesture-engine:test :layout-engine:test :core-model:test :prediction-engine:test :ime:testBaseAppDebugUnitTest :app:assembleBaseAppDebug --console=plain`. If Kotlin metadata fails to resolve existing top-level declarations, retry with `"-Pkotlin.incremental=false" --no-build-cache`. Check the separate `:input-engine:testDebugUnitTest` parity issue in the report without changing frozen models.

## Previous checkpoint · historical

## 2026-12-13 | F2.18A on Nothing Phone 3 (A024)

**Owner feedback, 2026-12-13 (subjective)** — G1 layout and typing feel were not satisfactory. Keys felt crowded together. The owner wants clearer spacing, comfortable proportions and a softer, more responsive press. G2 remains untested. Edge miss and blank-area hit counts were not measured. No winner or comfort approval.

**Second Standard G1 feedback, 2026-12-13** — Owner reports improvement and asks for more tuning. Prioritize measuring speed and fixing confirmed sources of extra work. This update does not approve the layout or mark G2 tested.

**Measured checkpoint** — Three profileable pairs with a separate editor are complete. [Run table, timing definitions and trace evidence](../../reports/keyboard_quality/2026-12-13-a024-comfort/response.md). Control → current rail median session p95 to SurfaceFlinger presentation was 32.47 → 32.47 ms for press, 32.62 → 32.75 ms for clear and 35.88 → 37.10 ms for editor text. The current rail submitted 152 vs 532 frames. Its press acknowledgement presented after controller UP on 14/72 taps vs 8/72. All six overlapping cases passed on both builds. The isolated extra layer reduced redraws but did not improve presentation and was excluded.

**Follow-up, 2026-12-13** — [Per-contact timings](../../reports/keyboard_quality/2026-12-13-a024-comfort/contact-timelines.csv) confirm all 22 press frames finished on the app side before controller UP. Actual synthetic event holds were 47–49 ms for this group. Median controller hold was 29.89 ms and first press presentation took 31.64 ms. Slow DOWN delivery and frame phase reduced the available window. No press-path recompose or measure was observed. Release composition and publication followed the action handler. A causal link to slower editor presentation remains unproven.

**Decision** — Keep the current rail. In two alternating pairs the isolated single-call editor path improved full-sequence text p95 by 0.99 ms then regressed 1.33 ms. Letter-only text and release clear regressed in both pairs. All 107 targeted tests and both sets of six real pointer cases passed. Neither the extra drawing layer nor the editor experiment belongs in the main build. Original active debug APK 39B99A53… rechecked after removing the two test apps.

**Next task** — On the existing second Standard G1 setup with current rail, distinguish a highlight that first appears after lift from one that appears during contact and lingers after lift. Use quick two-thumb taps in an ordinary English editor. Record only impressions or counts. If reproducible, compare real touch delivery and frame phase with the synthetic timings, or inspect release scheduling for lingering highlights. Keep Standard, Light, CONTACT_ACK_V2, same spacing, no popup, Number row off. No comfort approval, geometry lock or F2.18B until the owner's verdict.

**Live checkpoint** — Restored original Aeris as active IME, verified installed 39B99A53… and removed temporary comparison packages. Saved language was Hindi before and after the test. English was used only in the isolated trials. Saved punctuation auto-space and sound were on. G2 remains untested.

**Optional later comparison** — Wait for the owner to request G2. Re-identify A024, keep settings identical and verify G2 with GET plus fresh compiled widths. The new export takes the profile from the rendered options. Expect Space about 166.74dp and comma about 45.85dp. If unchanged, record switching as unconfirmed and investigate before comparing. No typed text or screenshots of the text field.

### Setup reference

1. Install `app/build/outputs/apk/baseApp/debug/app-baseApp-debug.apk` and enable and select Aeris. In Tools → Resize, select Standard. In **Layout**, switch Emoji key and Number row off, then enable Language switch key, Comma key and Full stop key. Keep English and Hindi enabled. Use a normal English text field with the same settings for both runs.
2. Run `adb devices -l` and set `$id` to the current `transport_id` for the authorized A024. With the IME open, run the first command from the PC. Complete the checks before running the second. The Tools gear opens app settings. The X/Y picker in `InKeyboardQuickSettingsPanel` has no caller in the active UI.

```powershell
adb -t $id shell am broadcast -p com.aeris.keyboard -a com.aeris.keyboard.action.SET_GEOMETRY_PROFILE --es profile G1
adb -t $id shell am broadcast -p com.aeris.keyboard -a com.aeris.keyboard.action.SET_GEOMETRY_PROFILE --es profile G2
```

3. G2 should have a shorter Space and wider punctuation and language keys. If the row stays identical, mark switching unconfirmed. Compare blank areas beside A/L, empty rail and bottom inset (no characters or keyboard feedback), Q/P/A/L edges (misses), punctuation, Space, ?123, language switching and quick two-thumb typing. Report counts or impressions only. Keep typed text private.

**Record after testing** — revised G1 spacing ___ / press visibility ___ / haptics ___ / two-thumb comfort ___ / blank hits ___ / dropped edge taps ___ / bottom-row misses ___ . For a later bottom-row comparison record switching evidence and owner choice (G1, G2, neither or inconclusive). Resolve outstanding containment and bottom-row issues before final approval.

---

## Previous handoff (historical)

**Program:** FAST TRACK F2.18A — PHYSICAL KEYBED RESET (TOUCH CONTAINMENT + TARGET CONFIDENCE)  
**Target Hardware:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 17 / API 37, 120Hz OLED display)  
**Execution Standard:** Zero-Fabrication Red-Team Engineering Authority  
**Status Authority:**
- `HI_TOUCH_CONTAINMENT = PASS_MEASURED`
- `HI_OUTSIDE_AREA_REGISTRATION = PASS_MEASURED`
- `HI_KEY_FACE_SIZE = PASS_MEASURED`
- `HI_TARGET_CONFIDENCE = PASS_MEASURED`
- `HI_F2_18A_STATUS = PENDING_USER_PHYSICAL`

---

## 1. Operational Status Indicators (Research-Grade Authority)

```ini
HI_F2_18A_AUTOMATED_CONTAINMENT    = PASS
HI_F2_18A_PHYSICAL_CONTAINMENT     = PENDING_USER
HI_EXTERIOR_EDGE_MODEL             = TEMPORARY_MECHANICAL_BASELINE
HI_BOTTOM_ROW_ERGONOMICS           = NOT_CLOSED
HI_SPATIAL_DECODER_ARCHITECTURE    = CORRECT_DIRECTION
HI_PIXEL_CALM                      = FAIL_USER_OBSERVED
HI_APPLE_FLUID_FEEL                = FAIL_USER_OBSERVED
HI_VISUAL_PREMIUM                  = FAIL_USER_OBSERVED
HI_FLAGSHIP_TYPING                 = NOT_CLOSED
FROZEN_BOUNDARIES                  = 100% PRESERVED
```

---

## 2. Immediate Objective: Physical Evaluation on Nothing Phone 3 (`A024`)

The APK (`app-baseApp-debug.apk`) is **installed and active** on Nothing Phone 3 (`A024`).

Both **Candidate A** and **Candidate B** are deployed with an instant 1-tap live switcher in the in-keyboard Quick Settings panel (`[::]` $\to$ Settings gear $\to$ Geometry Profile):
- **Candidate A (`G1 Balanced`):** Spacebar = 159dp, Language = 33.9dp, Comma = 31.0dp, Period = 31.0dp.
- **Candidate B (`G2 Rebalanced`):** Spacebar = 137dp, Language = 41.5dp, Comma = 35.5dp, Period = 35.5dp, ?123 = 47.5dp, Enter = 49.9dp.

Both candidates share the identical P0 TouchTargetEngine V3 touch containment, identical 83.3% key face area, identical 3.0dp horizontal gap, and identical 5.5dp vertical gap.

---

## 3. Human Physical Evaluation Protocol for User

The APK (`app-baseApp-debug.apk`) is installed and active on Nothing Phone 3 (`A024`).

### Specific Test Protocol:
1. **False-Reject vs False-Accept Edge Check:**
   - Tap intentionally on the outer visual edge of `Q`, `P`, `A`, and `L`.
   - **Check:** Do these edge taps reliably produce characters, or are intended taps accidentally dropped as `NO_HIT`?
2. **Containment Verification:**
   - Tap in the blank margin to the left of `A` and right of `L`.
   - Tap in the empty suggestion rail.
   - Tap in the bottom system chin.
   - **Check:** Zero characters, zero haptics, zero key highlights.
3. **Bottom-Row Ergonomics Check:**
   - Type conversational sentences containing commas, periods, and symbols (`?123`).
   - Switch language via the globe/language switch button.
   - **Check:** Do Language (33.9dp), Comma (31dp), and Period (31dp) feel too narrow or miss-prone next to Spacebar (159dp)?
   - *If fragile:* We will execute the bottom-row rebalance candidate (reallocating 20–25dp from Spacebar to strengthen special controls to 34–44dp) prior to F2.18B.
4. **Overall Physical Hand-Feel:**
   - Type rapid two-thumb prose.
   - **Check:** Evaluate key target confidence and whether the larger face area (83.3% vs 69.8%) reduces adjacent key fat-finger errors.

---

## 4. Sequential Execution Order (Post-Evaluation)

1. **Gate 1:** Physical verdict on F2.18A containment & false reject rate.
2. **Gate 2 (If needed):** Bottom-row budget rebalancing (reclaim width from Spacebar $\to$ Language / Comma / Period / Enter).
3. **Gate 3 (F2.18B):** Keybed visual reset built on approved F2.18A geometry (neutral charcoal bed, lifted low-contrast keycaps, Enter as sole accent, no borders/shadows, quiet rail).
4. **Gate 4:** Minimal instant tonal contact acknowledgment (luminance delta on DOWN, 0ms, no animation, no scale/bounce/spring, no white flash).
5. **Gate 5:** Haptic synchrony alignment & two-thumb ordering.
