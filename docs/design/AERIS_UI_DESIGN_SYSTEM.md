# AERIS UI DESIGN SYSTEM (Phase 5)

**Authority:** Aeris Design Authority & Operating Guidelines  
**Visual Philosophy:** Pixel-Calm Industrial Restraint + Xperia Precision + Aeris Identity  
**Rule of Proportions:** **90-8-2 Rule** (90% Neutral Calm Surface, 8% Tonal Keycap Lift, 2% Sage Accent)  
**Permanent Invariants:**
1. Single unified Canvas matrix (`AerisKeyboardSurface.kt`), zero Compose button allocations.
2. `visualBounds != touchBounds` (Zero dead zone effective touch expansion).
3. No iOS Liquid Glass, no blurred Cupertino controls, no 3D bevels, no white flash on tap.

---

## 1. Color Token System

### 1.1 Aeris Dark (Flagship Pixel-Calm Charcoal)

| Token Name | Hex Value | Luminance ($Y$) | Role & Application | Contrast Ratio |
| :--- | :--- | :--- | :--- | :--- |
| `keyboardBackground` | `#181A18` | 25.4 | Root IME canvas & bottom gesture chin | — |
| `keyBedSurface` | `#1E201E` | 31.5 | Underlying keybed elevation base | — |
| `keySurface` | `#2D302D` | 46.8 | Resting alpha character keycaps | $+21.4$ over bg |
| `specialKeySurface` | `#242624` | 37.2 | Modifier / secondary keycaps (?123, Shift, Backspace) | $+11.8$ over bg |
| `keyPressedSurface` | `#3D423D` | 64.5 | Subtle dark tonal lift on touch contact (never white) | $+17.7$ over rest |
| `actionKeySurface` | `#52684E` | 89.2 | Primary Enter/Search action pill (Restrained Sage) | $+42.4$ over rest |
| `actionKeyPressed` | `#42553E` | 71.0 | Pressed feedback for primary action | — |
| `labelColor` | `#F0F2EB` | 240.2 | Primary letter and digit glyphs | **5.13 : 1** (WCAG AA) |
| `secondaryLabelColor` | `#A8ACA7` | 170.5 | Shift, Backspace, globe, and tool glyphs | **3.64 : 1** |
| `textAccent` | `#F0F2EB` | 240.2 | Label on action key / active highlights | — |
| `keyBorderColor` | `0x00000000` | — | **Borderless seamless flat keycap** (Zero stroke outline) | — |
| `suggestionSurface` | `#181A18` | 25.4 | Candidate strip background | — |
| `suggestionPill` | `#242624` | 37.2 | Active candidate selection container | — |
| `dividerColor` | `#272A27` | 41.0 | Muted vertical hairline separators | — |

### 1.2 Aeris Light (Warm Matte Porcelain)

| Token Name | Hex Value | Luminance ($Y$) | Role & Application | Contrast Ratio |
| :--- | :--- | :--- | :--- | :--- |
| `keyboardBackground` | `#F5F3EE` | 243.6 | Warm off-white root canvas | — |
| `keyBedSurface` | `#EFECE5` | 236.4 | Keybed structural base | — |
| `keySurface` | `#FCFBF8` | 251.2 | Resting alpha keycaps (pure soft porcelain) | $+7.6$ over bg |
| `specialKeySurface` | `#EAE7DF` | 230.8 | Modifiers (?123, Shift, Backspace) | $-12.8$ under bg |
| `keyPressedSurface` | `#DFDCD3` | 220.0 | Soft tonal compression on touch | — |
| `actionKeySurface` | `#748C70` | 134.5 | Primary Enter action keycap (Aeris Sage) | — |
| `actionKeyPressed` | `#63785F` | 115.8 | Pressed feedback for primary action | — |
| `labelColor` | `#222421` | 35.6 | Primary letter glyphs | **7.06 : 1** (WCAG AAA) |
| `secondaryLabelColor` | `#666863` | 102.4 | Modifiers and secondary icons | **2.45 : 1** |
| `textAccent` | `#FFFFFF` | 255.0 | White text on Sage action key | — |
| `keyBorderColor` | `0x00000000` | — | **Borderless seamless flat keycap** | — |
| `suggestionSurface` | `#F5F3EE` | 243.6 | Candidate strip background | — |
| `suggestionPill` | `#EAE7DF` | 230.8 | Active candidate container | — |
| `dividerColor` | `#DFDCD3` | 220.0 | Soft warm divider | — |

---

## 2. Spatial & Surface Principles

### 2.1 The 90-8-2 Rule
1. **90% Neutral Field**: The keyboard background, keybed, and candidate rail belong to a single calm, non-vibrant tonal family (`#181A18` Dark / `#F5F3EE` Light).
2. **8% Tonal Variation**: Subtle value stepping separates alpha keys (`#2D302D`) from special keys (`#242624`) and pressed states. The contrast jump is soft ($\Delta Y \approx 15-21$), preventing the visual sensation of harsh, floating plastic buttons.
3. **2% Restrained Sage Accent**: Sage green is strictly quarantined to the primary action key (Enter/Send/Go) and subtle indicator dots. **The Shift key is NOT a green accent island.**

### 2.2 Keycap Surface Treatment
- **Flat Borderless Keycaps**: Zero stroke outline. The key boundary is defined purely by planar tonal contrast against the keybed, identical to flagship Android Material 3 and Sony Xperia compact design.
- **Elevation & Shadow**: Zero elevation, zero artificial drop shadows. Pure 2D precision on 120Hz OLED displays.
- **Contact State**: A subtle $+17.7$ luminance lift on down contact, fading with 0ms instant glass or a 70ms release decay. Never a bright white flash.

---

## 3. Typography System Tokens

| Usage Context | Typeface Family | Weight Value | Font Size | Optical Centering Rule |
| :--- | :--- | :--- | :--- | :--- |
| **Alpha Letters (QWERTY)** | `sans-serif-medium` | **500 (Medium)** | **22.5 sp** | Exact geometric center ($y_{\text{center}} - \frac{\text{descent}+\text{ascent}}{2}$) |
| **Number Row Digits (0..9)** | `sans-serif-medium` | **500 (Medium)** | **19.5 sp** | Centered within Row 0 |
| **Phone/PIN Keypad Digits** | `sans-serif-medium` | **500 (Medium)** | **22.0 sp** | Lifted -3.5dp to accommodate letters |
| **Spacebar Language Label** | `sans-serif` | **400 (Regular)** | **12.5 sp** | Centered; dimmed to secondary label color |
| **Symbol Labels (?123, =\<)**| `sans-serif-medium` | **500 (Medium)** | **14.5 sp** | Centered within special keycap |
| **Action Key Text (Search/Go)**| `sans-serif-medium` | **500 (Medium)** | **15.0 sp** | Centered on Sage pill |
| **Candidate Predictions** | `sans-serif` | **450 / 500** | **15.0 sp** | Center slot is Medium, side slots Regular |

---

## 4. Geometric Dimensions (Baseline Standards)

- **Total IME Height**: $362.0\text{ dp}$ ($1,086\text{ px}$ on 480dpi) with number row; $328.0\text{ dp}$ without number row.
- **Keybed Height**: $258.0\text{ dp}$ (5 rows with number row) / $224.0\text{ dp}$ (4 rows).
- **Candidate Rail Height**: $44.0\text{ dp}$ ($132\text{ px}$).
- **Bottom Gesture Chin**: $60.0\text{ dp}$ ($180\text{ px}$), ensuring thumbs rest above Android system navigation bars.
- **Minimum Effective Touch Target**: $\ge 48 \times 48\text{ dp}$ across all active keys via `TouchTargetEngine` Voronoi boundary expansion.
