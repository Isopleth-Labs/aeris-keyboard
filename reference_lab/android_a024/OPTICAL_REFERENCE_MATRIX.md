# Aeris vs Gboard vs SwiftKey Optical Reference Matrix

**Laboratory:** Reference Lab Android A024  
**Device:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 15 / 17, 120Hz OLED)  
**Display:** 1260 x 2800 px, Density: 480 dpi (`density = 3.0`, `1dp = 3px`)  
**Orientation:** Portrait (`ROTATION_0`)  
**Host Context:** `com.aeris.keyboard/com.aeris.app.MainActivity` (Input Field Verification, Field "1. Normal Text")  
**Date:** October 2026  
**Execution Standard:** Zero-Fabrication Scientific Authority  

---

## 1. Provenance & Captured Configuration Authority

Competitor measurements apply **strictly to the captured device configuration**:

| Configuration Parameter | Aeris BASE_B | Google Gboard | Microsoft SwiftKey |
| :--- | :--- | :--- | :--- |
| **Package Name** | `com.aeris.keyboard` | `com.google.android.inputmethod.latin` | `com.touchtype.swiftkey` |
| **App Version** | `2.15.0-baseB` (Git `0891144`) | `18.4.1.985164140-beta` (arm64-v8a) | `9.13.16.5` (arm64-v8a) |
| **Screenshot Path** | [aeris_normal_text.png](file:///reference_lab/android_a024/aeris/fresh_2026_10/aeris_normal_text.png) | [gboard_normal_text.png](file:///reference_lab/android_a024/gboard/fresh_2026_10/gboard_normal_text.png) | [swiftkey_normal_text.png](file:///reference_lab/android_a024/swiftkey/fresh_2026_10/swiftkey_normal_text.png) |
| **Screenshot SHA256** | `CE763BF3470B1F2F3C142875C2C70B6A467208FAB4F18C63DC0329EE9097F7B0` | `9724C7FBCA87DFFBD04F62BC19F77341BBDA26873443DD91A58B5091532C903B` | `1568224F828C25F5873DB61B7713580762FFFDF35197F1A644375E5EC8F0F411` |
| **Keyboard Height Setting** | Standard (Default) | Normal (Default) | Medium (Default) |
| **Theme Class** | Muted Dark (`#181A18`) | System Dynamic Dark (`#141B1D`) | Default Dark (`#141414`) |
| **Key Border Setting** | Active 1dp outline stroke | **OFF (Seamless borderless)** | **OFF (Seamless borderless)** |
| **Number Row** | Enabled (Row 0 present) | Enabled (Row 0 present) | Enabled (Row 0 present) |
| **Suggestion Strip** | Enabled (Tools rail state) | Enabled (Tools rail state) | Enabled (Predictive text state) |
| **Toolbar Mode** | Expanded tools rail | Expanded tools rail | Expanded tools rail |
| **Window Docking Mode** | Full-width anchored | Full-width anchored | Full-width anchored |
| **One-Handed / Floating** | OFF (Standard bottom dock) | OFF (Standard bottom dock) | OFF (Standard bottom dock) |
| **Language / Script** | English (US) / Latin QWERTY | English (US) / Latin QWERTY | English (US) / Latin QWERTY |

---

## 2. Statistical Geometry Extractions with Uncertainty

*Raster edge segmentation uncertainty on Nothing Phone 3 480dpi display ($1\text{dp} = 3.0\text{px}$) is evaluated at $\pm 1.0\text{ px}$ ($\pm 0.33\text{ dp}$) per boundary due to subpixel anti-aliasing.*

### 2.1 Alpha Keycap Width & Horizontal Pitch Distribution (Row 1 QWERTY)

| Statistical Parameter | Aeris (Current BASE_B) | Google Gboard | Microsoft SwiftKey |
| :--- | :--- | :--- | :--- |
| **Sample Count ($N$)** | 10 keys | 10 keys | 10 keys |
| **Mean Key Width** | **107.00 px** (35.67 dp) | **106.80 px** (35.60 dp) | **110.00 px** (36.67 dp) |
| **Median Key Width** | **107.00 px** (35.67 dp) | **107.00 px** (35.67 dp) | **110.00 px** (36.67 dp) |
| **StdDev Key Width** | **0.00 px** (0.00 dp) | **0.42 px** (0.14 dp) | **0.00 px** (0.00 dp) |
| **Min / Max Key Width** | [107.0, 107.0] px | [106.0, 107.0] px | [110.0, 110.0] px |
| **Segmentation Uncertainty** | **$\pm 1.0\text{ px}$** ($\pm 0.33\text{ dp}$) | **$\pm 1.0\text{ px}$** ($\pm 0.33\text{ dp}$) | **$\pm 1.0\text{ px}$** ($\pm 0.33\text{ dp}$) |
| **Mean Horizontal Pitch ($P_x$)** | **125.00 px** (41.67 dp) | **124.78 px** (41.59 dp) | **126.00 px** (42.00 dp) |
| **Median Pitch ($P_x$)** | **125.00 px** (41.67 dp) | **125.00 px** (41.67 dp) | **126.00 px** (42.00 dp) |
| **StdDev Pitch ($P_x$)** | **0.00 px** (0.00 dp) | **0.44 px** (0.15 dp) | **0.00 px** (0.00 dp) |
| **Mean Horizontal Gap ($G_x$)** | **18.00 px** (6.00 dp) | **18.00 px** (6.00 dp) | **16.00 px** (5.33 dp) |
| **Statistical Equivalence** | — | **Identical within uncertainty** ($\Delta = 0.2\text{px} < 1.0\text{px}$) | SwiftKey is $+3.0\text{px}$ wider ($+1.0\text{dp}$) |

### 2.2 Structural Dimensions

| Structural Dimension | Aeris (Current BASE_B) | Google Gboard | Microsoft SwiftKey | Uncertainty |
| :--- | :--- | :--- | :--- | :--- |
| **Total IME Height** | **1,110 px** (370.0 dp) | **1,110 px** (370.0 dp) | **1,142 px** (380.7 dp) | $\pm 2.0\text{ px}$ |
| **Toolbar Height** | **155 px** (51.7 dp) | **155 px** (51.7 dp) | **128 px** (42.7 dp) | $\pm 2.0\text{ px}$ |
| **Keybed Height (5 Rows)** | **771 px** (257.0 dp) | **773 px** (257.7 dp) | **733 px** (244.3 dp) | $\pm 2.0\text{ px}$ |
| **Bottom Chin Height** | **182 px** (60.7 dp) | **181 px** (60.3 dp) | **277 px** (92.3 dp) | $\pm 2.0\text{ px}$ |
| **Alpha Key Height (Row 1)** | **132.0 px** (44.0 dp) | **134.0 px** (44.7 dp) | **137.0 px** (45.7 dp) | $\pm 1.0\text{ px}$ |
| **Vertical Pitch ($P_y$)** | **162.0 px** (54.0 dp) | **162.0 px** (54.0 dp) | **156.0 px** (52.0 dp) | $\pm 1.0\text{ px}$ |
| **Visible Vertical Gap ($G_y$)** | **30.0 px** (10.0 dp) | **28.0 px** (9.3 dp) | **19.0 px** (6.3 dp) | $\pm 1.0\text{ px}$ |
| **Corner Radius** | **35.0 px** (11.7 dp) | **30.0 px** (10.0 dp) | **29.0 px** (9.7 dp) | $\pm 1.5\text{ px}$ |
| **Aeris Touch Cell Size** | **$125 \times 162\text{ px}$** (`[CODE_PROVEN]`) | *Proprietary/Unknown* | *Proprietary/Unknown* | — |

---

## 3. Optical Luminance & Color Token Matrix

*Luminance formula: $Y = 0.2126 \cdot R + 0.7152 \cdot G + 0.0722 \cdot B$*

| Parameter | Aeris (Current BASE_B) | Google Gboard (Flagship Pixel Calm) | Microsoft SwiftKey (High Density Productivity) |
| :--- | :--- | :--- | :--- |
| **Keyboard Background** | RGB `[24, 26, 24]` (`#181A18`)<br>Luminance: **25.4** | RGB `[20, 27, 29]` (`#141B1D`)<br>Luminance: **25.7** | RGB `[20, 20, 20]` (`#141414`)<br>Luminance: **20.0** |
| **Alpha Key Surface (Resting)** | RGB `[50, 53, 50]` (`#323532`)<br>Luminance: **52.1** | RGB `[36, 46, 48]` (`#242E30`)<br>Luminance: **44.0** | RGB `[35, 35, 35]` (`#232323`)<br>Luminance: **35.0** |
| **Key-to-Background Delta** | **+26.7** *(High contrast jump)* | **+18.3** *(Subtle, calm separation)* | **+15.0** *(Very subtle separation)* |
| **Keycap Stroke Outline** | **YES** (`strokePaint` active, 1dp)<br>Creates optical inner frame | **NONE** (Zero outline, seamless flat surface) | **NONE** (Zero outline, seamless flat surface) |
| **Primary Label (Letters)** | RGB `[242, 244, 238]` (`#F2F4EE`)<br>Luminance: **243.1** | RGB `[221, 231, 234]` (`#DDE7EA`)<br>Luminance: **229.1** *(Softened warm white)* | RGB `[255, 255, 255]` (`#FFFFFF`)<br>Luminance: **255.0** |
| **Label-to-Keycap Contrast** | **4.67 : 1** | **5.21 : 1** | **7.29 : 1** |
| **Action Key Surface (Enter)** | RGB `[116, 140, 112]` (`#748C70`)<br>Sage Green Accent Fill | RGB `[171, 195, 203]` (`#ABC3CB`)<br>Muted Tonal Slate Fill | RGB `[49, 49, 49]` (`#313131`)<br>Dark Tonal Surface |
| **Action Key Icon / Text** | White text/icon on Green | Dark icon (`#141B1D`) on Light Slate | White icon on Dark Tonal |
| **Shift Key (Resting/Active)** | **Solid Green Surface Fill** when active | **Standard Dark Keycap** with filled arrow | **Standard Dark Keycap** with filled arrow |
| **Total Accent Surface Area** | **1.62%** of keyboard area (`22,702 px`) | **0.09%** of keyboard area (`1,282 px`) | **0.09%** of keyboard area (`1,276 px`) |

---

## 4. Optical Ratios Matrix

| Metric Ratio Formula | Aeris (Current) | Google Gboard | Microsoft SwiftKey | Impact on Feel & Target Acquisition |
| :--- | :--- | :--- | :--- | :--- |
| **`KEY_FACE_TO_PITCH_X_RATIO`** $(W_{\text{vis}} / P_x)$ | **0.8560** (85.6%) | **0.8558** (85.6%) | **0.8730** (87.3%) | Horizontal key occupancy within touch column |
| **`KEY_FACE_TO_PITCH_Y_RATIO`** $(H_{\text{vis}} / P_y)$ | **0.8148** (81.5%) | **0.8272** (82.7%) | **0.8782** (87.8%) | SwiftKey devotes 6.3% more row pitch to key face |
| **`KEY_FACE_AREA_RATIO`** $(W_{\text{vis}} \cdot H_{\text{vis}}) / (P_x \cdot P_y)$ | **0.6975** (69.8%) | **0.7079** (70.8%) | **0.7667** (76.7%) | SwiftKey key area is 9.9% larger relative to pitch |
| **`VISIBLE_GUTTER_RATIO_X`** $(G_x / P_x)$ | **0.1440** (14.4%) | **0.1442** (14.4%) | **0.1270** (12.7%) | Negative space horizontal breathing room |
| **`VISIBLE_GUTTER_RATIO_Y`** $(G_y / P_y)$ | **0.1852** (18.5%) | **0.1728** (17.3%) | **0.1218** (12.2%) | Aeris vertical gutter is 51% larger than SwiftKey |
| **`ROW_STAGGER_RATIO`** | **0.5000** | **0.5000** | **0.5000** | Standard 50% QWERTY horizontal offset |
| **`TOOLBAR_TO_KEYBED_RATIO`** | **0.2010** | **0.2005** | **0.1746** | Toolbar vertical proportion vs keybed |
| **`BOTTOM_CHIN_TO_KEYBED_RATIO`** | **0.2361** | **0.2342** | **0.3779** | Chin elevation above device bottom gesture bar |

---

## 5. Typography System Audit

| Glyph Parameter | Aeris (Current) | Google Gboard | Microsoft SwiftKey | Variance (Aeris vs Gboard) |
| :--- | :--- | :--- | :--- | :--- |
| **Glyph 'w' Bounding Box** | **$48 \times 36\text{ px}$** | **$57 \times 43\text{ px}$** | **$58 \times 44\text{ px}$** | **-18.8% width, -16.3% height** |
| **Glyph 'e' Bounding Box** | **$31 \times 38\text{ px}$** | **$39 \times 45\text{ px}$** | **$37 \times 46\text{ px}$** | **-20.5% width, -15.6% height** |
| **Glyph 'd' Bounding Box** | **$31 \times 52\text{ px}$** | **$40 \times 64\text{ px}$** | **$37 \times 63\text{ px}$** | **-22.5% width, -18.8% height** |
| **Cap Height / Key Height** | **0.397** | **0.481** | **0.463** | **Aeris glyphs are 17.5% smaller relative to key** |
| **Center Y Offset** | `+3.0 px` (Slight low drop) | `+1.5 px` (Optically centered) | `+5.5 px` (Dropped for sub-label) | Aeris lacks optical center calibration |
| **Typeface Family & Weight** | Roboto Regular / Thin | Google Sans Medium | Segoe UI Semi-Bold | Gboard uses expressive, confident medium weight |

---

## 6. Root-Cause Classification

- `HI_KEY_SIZE_FEEL_ROOT_CAUSE = STRONG_OPTICAL_HYPOTHESIS`
  Supported by: 16–22% smaller glyphs, 11.7dp vs 10.0dp corner radius, and 1dp stroke outline.
- `HI_MISPRESS_ROOT_CAUSE = UNRESOLVED_PHYSICAL`
  **Rule:** Do NOT claim glyph size, corner radius, or border caused wrong-key output. Mis-presses are physical landing, multi-touch rollover, and decoder interaction phenomena.

---

## 7. F2.16 Candidate Geometries (Frozen During Touch Bisection)

### Candidate G0: CURRENT (Control)
- Pitch: $125 \times 162\text{ px}$ ($41.7 \times 54.0\text{ dp}$).
- Visual Face: $107 \times 132\text{ px}$ ($35.7 \times 44.0\text{ dp}$).
- Horizontal Gap: $18\text{ px}$ ($6.0\text{ dp}$), Vertical Gap: $30\text{ px}$ ($10.0\text{ dp}$).
- Corner Radius: $11.7\text{ dp}$ ($35\text{ px}$).
- Key Face Area Ratio: $69.8\%$.

### Candidate G1: AERIS_BALANCED_DENSE
- **Design Intent:** Flagship calm balance with denser face occupancy.
- **Visual Key Face Width:** **$111.0\text{ px}$** ($37.0\text{ dp}$) — horizontal gap closed to **$14.0\text{ px}$** ($4.67\text{ dp}$).
- **Visual Key Face Height:** **$138.0\text{ px}$** ($46.0\text{ dp}$) — vertical gap closed to **$24.0\text{ px}$** ($8.0\text{ dp}$).
- **Key Face Area Ratio:** **$75.5\%$** (Denser than captured Gboard $70.8\%$, approaching SwiftKey $76.7\%$).
- **Corner Radius:** $10.0\text{ dp}$ ($30\text{ px}$).
- **Keycap Border:** Borderless seamless flat keycap.
- **Typography:** Glyphs scaled $+20\%$ (cap-height ratio $0.48$).
- **Accent Muting:** Shift key reverted to standard dark surface; Enter key softened to muted tonal surface.

### Candidate G2: AERIS_HIGH_DENSITY
- **Design Intent:** Maximum touch target fill calibrated to SwiftKey density.
- **Visual Key Face Width:** **$110.0\text{ px}$** ($36.7\text{ dp}$), Horizontal gap **$16.0\text{ px}$** ($5.33\text{ dp}$).
- **Visual Key Face Height:** **$142.0\text{ px}$** ($47.3\text{ dp}$), Vertical gap **$20.0\text{ px}$** ($6.67\text{ dp}$).
- **Key Face Area Ratio:** **$76.7\%$** (SwiftKey exact parity).
