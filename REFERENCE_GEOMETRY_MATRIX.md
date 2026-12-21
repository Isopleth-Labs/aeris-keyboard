# REFERENCE GEOMETRY MATRIX (Phase 4)

**Laboratory:** Reference Lab Android A024  
**Target Hardware:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, 120Hz OLED)  
**Display Specification:** 1260 x 2800 px, 480 dpi (`density = 3.0`, $1\text{dp} = 3.0\text{px}$)  
**Screen Orientation:** Portrait (`ROTATION_0`)  
**Language / Script:** English (US) / Latin QWERTY  
**Number Row State:** Enabled (Row 0 present on all 3 IMEs)  
**Theme Class:** Dark Mode (Aeris Muted Dark vs Gboard System Dynamic Dark vs SwiftKey Default Dark)  
**Host Application:** `com.aeris.keyboard/com.aeris.app.MainActivity` (Input Field Verification, Field "1. Normal Text")  
**Edge Segmentation Uncertainty:** $\pm 1.0\text{ px}$ ($\pm 0.33\text{ dp}$) per edge due to display anti-aliasing  

---

## 1. Multi-Key Statistical Geometry Extraction (Row 1 QWERTY: q..p)

*Sample size $N = 10$ keys across Row 1 ('q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p').*

| Statistical Metric | Aeris (Current G0) | Google Gboard | Microsoft SwiftKey | Uncertainty | Provenance |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Visible Key Width — Mean** | **107.00 px** (35.67 dp) | **106.80 px** (35.60 dp) | **110.00 px** (36.67 dp) | $\pm 1.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Visible Key Width — Median** | **107.00 px** (35.67 dp) | **107.00 px** (35.67 dp) | **110.00 px** (36.67 dp) | $\pm 1.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Visible Key Width — StdDev** | **0.00 px** (0.00 dp) | **0.42 px** (0.14 dp) | **0.00 px** (0.00 dp) | — | `INFERRED` |
| **Visible Key Width — Min / Max**| [107.0, 107.0] px | [106.0, 107.0] px | [110.0, 110.0] px | $\pm 1.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Horizontal Pitch ($P_x$) — Mean**| **125.00 px** (41.67 dp) | **124.78 px** (41.59 dp) | **126.00 px** (42.00 dp) | $\pm 1.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Horizontal Pitch ($P_x$) — Median**| **125.00 px** (41.67 dp) | **125.00 px** (41.67 dp) | **126.00 px** (42.00 dp) | $\pm 1.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Horizontal Pitch ($P_x$) — StdDev**| **0.00 px** (0.00 dp) | **0.44 px** (0.15 dp) | **0.00 px** (0.00 dp) | — | `INFERRED` |
| **Visible Horizontal Gap ($G_x$)**| **18.00 px** (6.00 dp) | **18.00 px** (6.00 dp) | **16.00 px** (5.33 dp) | $\pm 1.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Visible Key Height ($H_{\text{vis}}$)**| **132.0 px** (44.00 dp) | **134.0 px** (44.67 dp) | **137.0 px** (45.67 dp) | $\pm 1.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Vertical Pitch ($P_y$)** | **162.0 px** (54.00 dp) | **162.0 px** (54.00 dp) | **156.0 px** (52.00 dp) | $\pm 1.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Visible Vertical Gap ($G_y$)** | **30.0 px** (10.00 dp) | **28.0 px** (9.33 dp) | **19.0 px** (6.33 dp) | $\pm 1.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Corner Radius** | **35.0 px** (11.67 dp) | **30.0 px** (10.00 dp) | **29.0 px** (9.67 dp) | $\pm 1.5\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Key Surface Stroke Border** | **Active 0.5dp/1.5px** | **NONE (Seamless)** | **NONE (Seamless)** | — | `CODE_PROVEN` / `SCREENSHOT_DERIVED` |

---

## 2. Macro Architecture & Row Hierarchy Matrix

| Structural Zone | Aeris (Current G0) | Google Gboard | Microsoft SwiftKey | Uncertainty | Provenance |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Total IME Height** | **1,109 px** (369.7 dp) | **1,109 px** (369.7 dp) | **1,142 px** (380.7 dp) | $\pm 2.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Toolbar / Rail Height** | **155 px** (51.7 dp) | **155 px** (51.7 dp) | **128 px** (42.7 dp) | $\pm 2.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Keybed Height (5 Rows)** | **771 px** (257.0 dp) | **773 px** (257.7 dp) | **733 px** (244.3 dp) | $\pm 2.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Bottom Chin Height** | **182 px** (60.7 dp) | **181 px** (60.3 dp) | **277 px** (92.3 dp) | $\pm 2.0\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Row Stagger (Rows 2 & 3)** | **0.50** (50.0%) | **0.50** (50.0%) | **0.50** (50.0%) | — | `CODE_PROVEN` |
| **Spacebar Width (Row 4)** | **481 px** (160.3 dp) | **482 px** (160.7 dp) | **551 px** (183.7 dp) | $\pm 1.5\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Enter Key Width (Row 4)** | **167 px** (55.7 dp) | **170 px** (56.7 dp) | **173 px** (57.7 dp) | $\pm 1.5\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Shift Key Width (Row 3)** | **169 px** (56.3 dp) | **169 px** (56.3 dp) | **147 px** (49.0 dp) | $\pm 1.5\text{ px}$ | `SCREENSHOT_DERIVED` |
| **Backspace Key Width (Row 3)** | **169 px** (56.3 dp) | **170 px** (56.7 dp) | **147 px** (49.0 dp) | $\pm 1.5\text{ px}$ | `SCREENSHOT_DERIVED` |

---

## 3. Ratios & Proportional Balance Matrix

| Metric Ratio | Formula | Aeris G0 | Gboard | SwiftKey | Visual Meaning & Sensation |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`KEY_FACE_TO_PITCH_X`** | $W_{\text{vis}} / P_x$ | **85.60%** | **85.58%** | **87.30%** | Horizontal key occupancy within touch column |
| **`KEY_FACE_TO_PITCH_Y`** | $H_{\text{vis}} / P_y$ | **81.48%** | **82.72%** | **87.82%** | Vertical key occupancy within row pitch |
| **`KEY_FACE_AREA_RATIO`** | $(W_{\text{vis}} \cdot H_{\text{vis}}) / (P_x \cdot P_y)$ | **69.75%** | **70.79%** | **76.67%** | SwiftKey devotes 9.9% more area to keycaps |
| **`VISIBLE_GUTTER_X_RATIO`**| $G_x / P_x$ | **14.40%** | **14.42%** | **12.70%** | Horizontal breathing room |
| **`VISIBLE_GUTTER_Y_RATIO`**| $G_y / P_y$ | **18.52%** | **17.28%** | **12.18%** | Aeris vertical gutter is 51% larger than SwiftKey |
| **`TOOLBAR_TO_KEYBED_RATIO`**| $H_{\text{tb}} / H_{\text{kb}}$ | **20.10%** | **20.05%** | **17.46%** | SwiftKey devotes less height to toolbar |
| **`SPACEBAR_TO_KEYBED_WIDTH`**| $W_{\text{space}} / W_{\text{bed}}$ | **38.48%** | **38.56%** | **44.08%** | SwiftKey provides +14.5% wider space target |

---

## 4. Typography & Optical Mass Matrix

| Metric Parameter | Aeris (Current G0) | Google Gboard | Microsoft SwiftKey | Delta (Aeris vs Gboard) |
| :--- | :--- | :--- | :--- | :--- |
| **Glyph 'w' Bounding Box** | **$48 \times 36\text{ px}$** | **$57 \times 43\text{ px}$** | **$58 \times 44\text{ px}$** | **-18.8% W, -16.3% H** |
| **Glyph 'e' Bounding Box** | **$31 \times 38\text{ px}$** | **$39 \times 45\text{ px}$** | **$37 \times 46\text{ px}$** | **-20.5% W, -15.6% H** |
| **Glyph 'd' Bounding Box** | **$31 \times 52\text{ px}$** | **$40 \times 64\text{ px}$** | **$37 \times 63\text{ px}$** | **-22.5% W, -18.8% H** |
| **Cap-Height / Key-Height** | **0.397** | **0.481** | **0.463** | **Aeris glyphs are 17.5% smaller** |
| **Vertical Optical Center** | `+3.0 px` low drop | `+1.5 px` centered | `+5.5 px` low (for sub-glyph) | Aeris glyph sits slightly low |
| **Typeface Family & Weight** | Roboto Regular (450) | Google Sans Medium (~500) | Segoe UI Semi-Bold (~600) | Gboard is bold, confident, calm |
| **Contrast Ratio (Label:Key)** | **4.67 : 1** | **5.21 : 1** | **7.29 : 1** | Aeris meets AA, Gboard meets AAA |

---

## 5. Toolbar & Candidate Rail Matrix

| Dimension | Aeris (Current G0) | Google Gboard | Microsoft SwiftKey |
| :--- | :--- | :--- | :--- |
| **Default Active State** | 6 utility icons across full strip | 3-slot candidate strip + compact tools | Candidate strip with 3 prediction words |
| **Tools Accessibility** | Permanent 6 icons spread out | Collapsed behind chevron/tools toggle | Collapsed behind tools menu button |
| **Candidate Slot Layout** | 3 slots (only active when typing) | 3 equal candidate slots across width | 3 dynamic width candidate zones |
| **Separator Style** | Thin hairline divider | Soft tonal dot or subtle hairline | Clean whitespace separator |
| **Visual Competitiveness** | Competes heavily with keybed | Subservient to keybed | Subservient to keybed |

---

## 6. Color & Accent Matrix

| Color Token | Aeris (Current G0) | Google Gboard | Microsoft SwiftKey |
| :--- | :--- | :--- | :--- |
| **Keyboard Background** | `#181A18` ($Y = 25.4$) | `#141B1D` ($Y = 25.7$) | `#141414` ($Y = 20.0$) |
| **Alpha Key Surface** | `#323532` ($Y = 52.1$) | `#242E30` ($Y = 44.0$) | `#232323` ($Y = 35.0$) |
| **Keycap Border Outline**| 0.5dp `0x0DFFFFFF` (visible) | **NONE (Seamless flat)** | **NONE (Seamless flat)** |
| **Enter Action Surface** | `#748C70` (Sage Green fill) | `#ABC3CB` (Muted Slate fill) | `#313131` (Dark Tonal fill) |
| **Shift Key (Active)** | `#748C70` (Solid Green fill) | Standard Dark + Filled Arrow | Standard Dark + Filled Arrow |
| **Total Accent Area** | **1.62%** ($22,702\text{ px}$) | **0.09%** ($1,282\text{ px}$) | **0.09%** ($1,276\text{ px}$) |

---

## 7. Conclusions for Aeris Flagship Design Target

1. **Target Density Position:** Aeris should sit in the sweet spot between **Gboard calmness ($70.8\%$ face ratio)** and **SwiftKey high-density confidence ($76.7\%$ face ratio)**.
2. **Visual Gutters:**
   - Closing horizontal gutter from $18\text{px}$ ($6.0\text{dp}$) to $14\text{px}$ ($4.67\text{dp}$) in G1 and $12\text{px}$ ($4.0\text{dp}$) in G2.
   - Closing vertical gutter from $30\text{px}$ ($10.0\text{dp}$) to $24\text{px}$ ($8.0\text{dp}$) in G1 and $20\text{px}$ ($6.67\text{dp}$) in G2.
3. **Corner Radius:**
   - Reducing corner radius from $11.7\text{dp}$ ($35\text{px}$) to $8.5\text{dp}$ ($25.5\text{px}$) in G1 and $7.5\text{dp}$ ($22.5\text{px}$) in G2.
4. **Keycap Border:**
   - Eliminate outline stroke in G1 and G2 for seamless, flat, calm keycap surfaces.
5. **Typography:**
   - Elevate glyphs to Medium weight (480–500), cap-height ratio $\approx 0.47$, optically centered.
6. **Toolbar & Rail:**
   - Default to quiet 3-slot candidate rail with secondary tools collapsed behind single compact `[::]` toggle.
7. **Accent Discipline:**
   - Enter key is the sole primary accent; Shift key uses dark tonal surface with arrow icon.
