# Aeris Project Continuity — Next Executable Task

**Task:** FAST TRACK F2.5 — REAL IME SURFACE PARITY: PHYSICAL GEOMETRY + IN-KEYBOARD TOOLS + QUICK SETTINGS  
**Target Device:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 17 / API 37, 420.0 dp viewport width)  
**Execution Authority:** Fast Track F2.5  

---

## Concrete Action Items

1. **Lock Default Physical Geometry to Google Gboard Baseline:**
   - Measure and enforce exact Gboard row heights, spacing, and total height on Nothing Phone 3 (`A024`):
     - Mode A (Number Row OFF): Target total height ~242–248 dp.
     - Mode B (Number Row ON): Target total height ~284 dp.
   - Retain Aeris Pixel/Xperia visual styling (Warm Charcoal `#202220`, Soft Rect 9dp radius, Sage accent `#748C70`, anti-glare surfaces).

2. **Implement Functional In-Keyboard Tools inside IME Surface:**
   - **Emoji Tool:** Functional emoji picker drawer rendered within the keyboard viewport (not opening an external app).
   - **Clipboard Tool:** Functional recent clipboard clippings sandbox within the keyboard viewport.
   - **Text Editing Tool:** Cursor navigation and text selection D-pad drawer.
   - **Theme Selector:** In-keyboard theme switcher.
   - **Voice Dictation:** Dedicated on-device voice trigger button.

3. **Implement In-Keyboard Quick Settings Drawer:**
   - Quick toggles rendered directly inside the IME surface for:
     - Number row toggle
     - Haptic feedback toggle & strength
     - Keypress sound toggle
     - Language switcher
     - Link to full settings companion app

4. **Verify on Nothing Phone 3 Hardware:**
   - Capture side-by-side screenshots against Gboard for both Mode A (Number Row OFF) and Mode B (Number Row ON).
   - Verify all in-keyboard tool transitions and dismiss actions.
   - Execute regression test suite:
     ```powershell
     .\gradlew.bat :ime:testBaseAppDebugUnitTest --tests "com.aeris.ime.session.EditorSpecificLayoutPrecedenceTest"
     ```

5. **Compile Final Report:**
   - Path: `reports/keyboard_quality/FAST_TRACK_F2_5_REAL_IME_SURFACE_PARITY.md`.

---

## Mandatory Operational Constraints

- `HI_VISUAL_FEEL_STATUS`, `HI_PHYSICAL_SIZE_STATUS`, `HI_IN_IME_FEATURE_PARITY_STATUS`, `HI_TOUCH_ACCURACY_STATUS` must remain `FAIL_OPEN` until physical device verification is complete.
- **DO NOT START STEP 10 (Competitive Typing Benchmark).**
- **DO NOT START FINAL BENCHMARK.**
- **DO NOT START PHASE 4D.**
- **STOP AND AWAIT USER FEEDBACK AFTER GENERATING THE F2.5 REPORT.**
