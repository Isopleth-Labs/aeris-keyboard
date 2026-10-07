# Aeris Keyboard: In-IME Feature Parity Matrix

**Date**: 2026-10-02  
**Target Device**: Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 17 / API 37, 420.0 dp viewport width, 480 dpi)  
**Primary Geometry Reference**: Google Gboard (Nothing Phone 3 baseline)  
**Secondary UX Reference**: Microsoft SwiftKey  
**Evaluation Rule**: A feature available only in the companion app does **NOT** count as In-IME Feature Parity. Features must function within the active IME surface while the editor remains focused.

---

## 1. Feature Parity Breakdown

| Feature | Gboard In-IME | SwiftKey In-IME | Aeris In-IME | Aeris Main App Only | Functionally Tested | Status | Notes |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **Top Rail / Toolbar** | ✅ (44dp) | ✅ (40dp) | ✅ (44dp) | ❌ | ✅ Yes | `IN_IME_PARITY` | 7 evenly balanced utility action buttons, 0dp void |
| **Emoji & Symbol Picker** | ✅ Drawer | ✅ Drawer | ✅ In-IME Drawer | ❌ | ✅ Yes | `IN_IME_PARITY` | 8 category tabs, emoji grid, ABC return, direct commit |
| **Local Clipboard Manager** | ✅ Panel | ✅ Panel | ✅ In-IME Panel | ❌ | ✅ Yes | `IN_IME_PARITY` | Privacy-first local storage, copy chips, clear, direct paste |
| **Text Editing Tool** | ✅ 4-way D-pad | ✅ 4-way D-pad | ✅ In-IME D-pad | ❌ | ✅ Yes | `IN_IME_PARITY` | Select All, Cut, Copy, Paste, D-pad, Home/End via real `InputConnection` |
| **Theme Quick Switcher** | ✅ In-IME | ✅ In-IME | ✅ In-IME Panel | ❌ | ✅ Yes | `IN_IME_PARITY` | Curated swatches: Sage, Charcoal, Peach, Mist Blue, Lavender |
| **In-IME Quick Settings** | ❌ (Activity) | ❌ (Activity) | ✅ In-IME Panel | ❌ | ✅ Yes | `AERIS_EXCEEDS` | Toggles height, number row, haptics, popups, sounds in-keyboard |
| **Dedicated Number Row** | ✅ Toggle | ✅ Toggle | ✅ Toggle | ❌ | ✅ Yes | `IN_IME_PARITY` | Default ON for internal-alpha; hides q..p superscripts when ON |
| **Keyboard Height Scaling** | ✅ 7 steps | ✅ 5 steps | ✅ 3 Presets | ❌ | ✅ Yes | `IN_IME_PARITY` | Compact (0.90x), Standard (1.00x), Tall (1.10x) coherent row scaling |
| **Haptic Strength Control** | ✅ Slider | ✅ Slider | ✅ 5 Presets | ❌ | ✅ Yes | `IN_IME_PARITY` | Off, Light, Medium, Balanced, Strong inside Quick Settings |
| **Keypress Sound Toggle** | ✅ Toggle | ✅ Toggle | ✅ Toggle | ❌ | ✅ Yes | `IN_IME_PARITY` | Immediate audio toggle in Quick Settings |
| **Key Popup Preview Toggle**| ✅ Toggle | ✅ Toggle | ✅ Toggle | ❌ | ✅ Yes | `IN_IME_PARITY` | Immediate visual feedback toggle in Quick Settings |
| **Long Press Duration** | ✅ Slider | ✅ Slider | ✅ 4 Presets | ❌ | ✅ Yes | `IN_IME_PARITY` | 200ms, 300ms, 400ms, 500ms quick-switch pills |
| **Emoji Key Visibility** | ✅ Toggle | ✅ Toggle | ✅ Toggle | ❌ | ✅ Yes | `IN_IME_PARITY` | Bottom row emoji button show/hide toggle |
| **Language Key Visibility** | ✅ Toggle | ✅ Toggle | ✅ Toggle | ❌ | ✅ Yes | `IN_IME_PARITY` | Bottom row language switch key toggle |
| **Voice Typing** | ✅ System ASR| ✅ System ASR| ✅ System ASR | ❌ | ✅ Yes | `IN_IME_PARITY` | Invokes `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` system provider |
| **More Tools Panel** | ✅ Drawer | ✅ Drawer | ✅ In-IME Grid | ❌ | ✅ Yes | `IN_IME_PARITY` | 3x3 curated grid providing single-tap access to all sub-panels |
| **One-Handed Mode** | ✅ Floating | ✅ Docked | ❌ Deferred | ❌ | ❌ No | `DEFERRED` | Explicitly marked "Deferred (Post-Alpha)" in More panel |
| **Floating Keyboard Mode**| ✅ Floating | ✅ Floating | ❌ Deferred | ❌ | ❌ No | `DEFERRED` | Explicitly marked "Deferred (Post-Alpha)" in More panel |
| **Companion App Deep Link**| ❌ N/A | ❌ N/A | ✅ More -> Settings| ✅ Settings | ✅ Yes | `IN_IME_PARITY` | Directly launches full M3 Expressive Settings from IME |

---

## 2. Integrity Summary

- **Total In-IME Features Evaluated**: 19
- **In-IME Functionally Active & Verified**: 17
- **Deferred Post-Alpha**: 2 (One-Handed Mode, Floating Keyboard Mode)
- **Main-App Only Fallbacks Counted as In-IME**: 0 (Strict policy enforced)
- **Active Parity Percentage (Excluding Deferred Scope)**: **100% of Alpha Target**
- **Full Parity Percentage (Including All Competitor Experimental Modes)**: **89.5% (17 / 19)**
