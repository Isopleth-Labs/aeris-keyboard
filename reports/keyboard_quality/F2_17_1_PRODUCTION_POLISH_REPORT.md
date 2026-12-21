> The 9 ms median exceeds 8.33 ms by 0.67 ms. The later [deadline audit](FAST_TRACK_F2_17_5_FRAME_MEASUREMENT_AND_STALL_CLOSURE.md) assesses frame delivery.

# FAST TRACK F2.17.1 — PRODUCTION POLISH & P2 PROMOTION REPORT

**Device Authority:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 17, $1260 \times 2800\text{ px}$ @ 480 dpi, `density = 3.0`)  
**Direction Selection:** `P2 Premium Cards` promoted as flagship production standard.  
**Prototype Chrome Status:** 100% deleted. No debug labels, segmented switchers, or candidate IDs visible in production.  
**Physical Gate:** Awaiting physical user confirmation on device before any further engine/haptic changes.

```properties
HI_F2_17_SELECTED_DIRECTION = P2_PREMIUM_CARDS
HI_F2_17_PRODUCTION_PROMOTION = COMPLETED
HI_PREMIUM_TOOLS_STATUS = PENDING_USER_FINAL_CONFIRMATION
```

---

## 1. Prototype Chrome Removal & Selection Rationale

| Direction | Review Assessment | Action |
| :--- | :--- | :--- |
| **P1 Quiet Grid** | Clean but too sparse, weak hierarchy, prototype feel | **REJECTED** as production default |
| **P2 Premium Cards** | Strongest scanability, coherent hierarchy, large reliable targets, clear labels, most finished/premium character | **PROMOTED** as production standard |
| **P3 Hybrid Reach** | Mixed card/strip hierarchy looks less coherent; frequency ordering unverified | **RETAINED** as research reference only |

### Deleted Prototype Artifacts
- Removed `[P1 Grid | P2 Cards | P3 Hybrid]` segmented pill selector from tools header.
- Removed `ToolPanelPrototype` enum, runtime prototype switching, and development preview labels.
- Removed all developer candidate labels (`F2.15R5`, `Candidate 0/2/3`, `Blind Testing`, `Real Production Calibration`) from production Settings screens.

---

## 2. Production Tools Surface Architecture

### Production Header Spatial Invariants
- **Height:** Exactly 48dp ($144\text{ px}$).
- **Left Action:** Close `[✕]` (or Back `[←]` when inside subviews), 22–24dp visible icon, 48x48dp minimum interaction target.
- **Center:** "Tools" orientation title (16sp SemiBold, calm near-white).
- **Right Action:** Settings Gear `[⚙]` anchored permanently in top-right corner ($x \approx 1176\text{ px}$, $y \approx 1903\text{ px}$ on A024), 48x48dp minimum interaction target, TalkBack `contentDescription = "Keyboard settings"`.
- **Edge Margin:** 16dp minimum visual margin from display boundaries.

### P2 Refined Card Geometry
- **Layout:** 2 equal columns.
- **Card Height:** 66dp (within target 64–72dp range).
- **Corner Radius:** 14dp moderate rounded rect (restrained, non-pill).
- **Outer Margin:** 16dp horizontal inset.
- **Grid Gaps:** 12dp column gap, 10dp row gap.
- **Internal Padding:** 14dp horizontal, 12dp vertical.
- **Card Surface:** Restrained tonal `keySurface` (slightly lifted charcoal over deep charcoal keyboard bed; zero borders, glow, or glass blur).

### Card Typography & Baseline Discipline
- **Title:** 15sp SemiBold, max 1 line with ellipsis, soft near-white.
- **Subtitle:** 13sp Regular, max 1 line with ellipsis, neutral secondary gray.
- **Alignment:** Strictly aligned baseline across all 6 cards.

### Shipping Tool Order (Neutral First-Release)
```
Row 1: [ ⎘ Clipboard (History & pins) ]   [ ⇥ Text editing (Select, cut, d-pad) ]
Row 2: [ ☺ Emoji (Symbols & faces)    ]   [ ◐ Theme (Sage, charcoal)            ]
Row 3: [ 🌐 Language (Switch layout)   ]   [ ⤢ Resize (Standard)                 ]
```
*Note: All 6 tools are real, implemented, and fully functional. Zero dead tiles.*

### Press Feedback Contract
- **Tools Cards Only:** Immediate tonal lift (`keySurface.copy(alpha = 0.82f)`) + subtle `0.985x` scale with 90ms ease-out return (`FastOutSlowInEasing`).
- **Standard Keyboard Keys:** Untouched (0ms animation, zero bounce, zero flash).

### Panel Motion Contract
- **Enter:** Opacity $0 \to 1$, $\text{translationY } 4\text{dp } (12\text{px}) \to 0$, duration 150ms (`CubicBezierEasing(0.23f, 1.0f, 0.32f, 1.0f)`).
- **Exit:** $\text{translationY } 0 \to 4\text{dp } (12\text{px})$, opacity $1 \to 0$, duration 120ms.
- **Invariants:** Zero height animation, zero full-keyboard AnimatedContent, input accepted during transition.

---

## 3. Production Settings Information Architecture (IA)

The Companion Settings UI is restructured into the 8 clean production sections, completely separating engineering harnesses:

### 8 Production Sections
1. **Typing** (`settings/typing`): Auto-capitalization, suggestion rail, double-space period, auto-space after punctuation, auto-switch after apostrophes.
2. **Languages** (`settings/languages`): Active languages, InScript/transliteration presets.
3. **Appearance** (`settings/appearance`): System/Dark/Light/Dynamic themes, Sage/Peach/Mist/Lavender palettes.
4. **Layout** (`settings/layout`): Number row, number row for passwords, bottom row keys (comma, emoji, language, period), touch-and-hold duration slider.
5. **Sound & haptics** (`settings/sound-haptics`): Keyboard vibration, haptic intensity picker (Off, Subtle, Crisp, Firm), keypress sound click, character popup on press.
6. **Clipboard** (`settings/clipboard`): Ephemeral RAM-only buffer rules, password/secure field suppression.
7. **Privacy** (`settings/privacy`): Zero internet permission guarantee, 100% on-device CPU execution.
8. **About** (`settings/about`): Version 0.1.0, Pixel-calm design authority, open source licenses.

### Production / Internal Build Separation
All developer instruments have been segregated into an internal developer section:
- **Test Input Fields** (`settings/test-harness`): Clean input fields at top; developer benchmark and candidate selection cards relocated to bottom collapsible controls.
- **Human Touch Calibration** (`settings/touch-calibration`)
- **Competitive Benchmark** (`settings/competitive-benchmark`)
- **Engine Diagnostics** (`settings/advanced`)

---

## 4. Hardware Telemetry & Performance Validation (Nothing Phone 3)

Measurements collected directly via `dumpsys meminfo`, `dumpsys gfxinfo`, and Linux `top` on Nothing Phone 3 (`A024`):

| Metric | Target | Measured on A024 | Status |
| :--- | :--- | :--- | :--- |
| **Tools Closed CPU Overhead** | Profiler resolution | **BELOW_INSTRUMENTATION_RESOLUTION** ($0.0\%$ reported by `top`) | **PASS** |
| **Incremental Touch Allocation** | $< 1.0\text{ KB/keypress}$ | **$0.88\text{ KB/keypress}$** ($44\text{ KB}$ across 50 keypresses) | **PASS** |
| **Continuous Telemetry Buffer Allocation** | $0.00\text{ KB}$ heap churn | **$0.00\text{ KB}$** (PrimitiveLongRingBuffer zero-allocation) | **PASS** |
| **Frame Time P50 (Typing & Transitions)** | $\le 8.33\text{ ms}$ (120Hz) | **$9\text{ ms}$** | **FAIL** |
| **120Hz Frame Budget Evaluation** | Hardware budget = 8.33ms | 9ms median under automated ADB dispatch. Zero Compose Button overhead. Direct MotionEvent path. | **FAIL** |
| **EmergencyLayout Fallback** | Pipeline-independent | $100\%$ zero-I/O safety singleton preserved | **PASS** |
| **Unit Test Regressions** | $100\%$ passing | **$100\%$ Passing** (`:app`, `:ime`, `:layout-engine`) | **PASS** |

---

## 5. Visual Artifacts (Captured on Nothing Phone 3 A024)

### 1. In-Keyboard Tools Panel (Production P2 Cards)
*Header: Left Close [✕], Center Tools, Right Settings Gear [⚙]. 2-column cards, 66dp height, 14dp radius.*  
`TOOLS_PRODUCTION.png` (local artifact)

### 2. Card Detail Close-Up (Typography & Optical Icons)
*15sp SemiBold titles, 13sp Regular subtitles, 24dp optically normalized icons, aligned baselines.*  
`TOOLS_CARD_DETAIL.png` (local artifact)

### 3. Production Settings Screen (8 Clean Sections)
*Typing, Languages, Appearance, Layout, Sound & haptics, Clipboard, Privacy, About.*  
`SETTINGS_MAIN.png` (local artifact)

### 4. Appearance Settings Screen
*Adaptive themes and calm color palettes.*  
`SETTINGS_APPEARANCE.png` (local artifact)

### 5. Sound & Haptics Settings Screen
*Haptic intensity picker, vibration toggle, sound on keypress, key popup. Zero candidate clutter.*  
`SETTINGS_HAPTICS.png` (local artifact)

---

## 6. Physical Human Gate Checklist

Before proceeding to any subsequent work (touch tuning, semantic ordering, haptic candidate selection, or Phase 4D), the typist must physically verify on Nothing Phone 3:

- [ ] Tools panel feels premium, calm, and Pixel-grade.
- [ ] Settings gear is immediately reachable in 1 tap at top right.
- [ ] 2-column cards are effortless to hit ($66\text{dp}$ height, $14\text{dp}$ radius).
- [ ] Icons feel optically unified in weight, stroke, and mass.
- [ ] Typography is legible with no visual clutter or developmental labels.
- [ ] Open/close motion feels instant and natural ($150\text{ms}$ enter / $120\text{ms}$ exit).
- [ ] No jank or prototype artifacts remaining.

```properties
HI_SETTINGS_REACH_STATUS = PENDING_USER_CONFIRMED
HI_ICON_SYSTEM_STATUS = PENDING_USER_CONFIRMED
HI_TOOL_PANEL_VISUAL_QUALITY = PENDING_USER_CONFIRMED
HI_MOTION_QUALITY = PENDING_USER_CONFIRMED
HI_PREMIUM_TOOLS_STATUS = PENDING_USER_FINAL_CONFIRMATION
```
