# Aeris Unified Icon System Specification

**Status**: ACTIVE DESIGN AUTHORITY (F2.17)  
**Base Grammar**: Material Symbols Rounded (~350–400 optical weight, rounded stroke caps/joins)  
**Implementation**: Pure Compose Canvas Vector Renderer (`com.aeris.ime.theme.AerisIcon.kt`)  
**Licensing & Distribution**: Zero external asset dependencies, zero runtime disk I/O, resolution-independent pure vector math.

---

## 1. Core Principles & Philosophy

Aeris follows an **Android-first, Pixel-calm visual grammar**. The iconography reflects the following rules:
1. **One Family Only**: No mixing of emoji glyphs, Unicode symbols, filled icons, random SVG packs, or system text glyphs on utility surfaces.
2. **Stroke & Weight Discipline**: Single unified stroke geometry calibrated at `1.65dp` standard thickness (`AerisIconTokens.STROKE_STANDARD_DP`), with rounded caps (`StrokeCap.Round`) and rounded joins (`StrokeJoin.Round`).
3. **No Unnecessary Fill**: Default state is calm outline. Selected/active state utilizes tonal containers or restrained fill, never loud glowing fills.
4. **Zero Heap Allocation**: High-frequency surfaces render directly via `DrawScope` canvas paths (`drawAerisIcon`), eliminating `ImageVector` instantiation or bitmap heap caching during typing sessions.

---

## 2. Optical Sizing & Touch Boundary Geometry

Per official Android Material 3 and accessibility baselines:
- **Nominal Visible Icon**: $24 \times 24\text{ dp}$
- **Compact Toolbar Icon**: $22 \times 22\text{ dp}$
- **Touch Target Boundary**: Minimum $48 \times 48\text{ dp}$ permanent invariant

> **Critical Rule**: Shrinking the visible icon for optical balance must **never** shrink the interactive touch target. Visible bounds and touch bounds remain decoupled.

| Element | Visible Size | Touch Target | Usage Surface |
| :--- | :--- | :--- | :--- |
| **Toolbar Action Affordance** | $22\text{ dp}$ | $44 \times 44\text{ dp}$ | Suggestion / Tools Rail |
| **Header Close / Back Icon** | $22\text{ dp}$ | $48 \times 48\text{ dp}$ | In-Keyboard Tools Header |
| **Settings Gear** | $23.5\text{ dp}$ | $48 \times 48\text{ dp}$ | In-Keyboard Tools Header (Fixed Right) |
| **Tool Grid / Card Tile Icon** | $24\text{ dp}$ | Full Card ($48\text{dp}+$)| Tools Panel Surface |
| **Settings Row Leading Icon** | $24\text{ dp}$ | Full Row ($56\text{–}64\text{dp}$)| Settings App Rows |

---

## 3. Optical Normalization Matrix

A uniform $24\text{dp}$ bounding box does not produce identical perceptual visual weight. Geometric shapes have differing visible ink density: circles appear heavier than open crosses, and dense gears appear heavier than thin arrows. Aeris applies an optical scale multiplier ($0.96\times$ to $1.02\times$) to equalize perceptual mass:

| Icon Type | Semantic Name | Ink Density Category | Optical Scale | Visual Rationale |
| :--- | :--- | :--- | :--- | :--- |
| `SETTINGS` | `settings` | High (8 teeth + dual rings) | **$0.96\times$** | Prevents visual dominance over text & adjacent controls |
| `CLOSE` | `close` | Light (Crossed strokes) | **$1.00\times$** | Standard stroke visibility |
| `BACK` | `back` | Medium (Stem + chevron) | **$1.00\times$** | Balanced navigation weight |
| `CLIPBOARD` | `clipboard` | Medium-Light (Board outline) | **$1.02\times$** | Slight boost to compensate for open interior |
| `TEXT_EDITING` | `text_editing` | Medium (I-beam + arrows) | **$1.00\times$** | Standard technical glyph |
| `THEME` | `theme` | Medium-High (Palette contour) | **$0.98\times$** | Curvature gives perceptual weight |
| `LANGUAGE` | `language` | Medium (Globe meridian) | **$0.98\times$** | Circular contour requires subtle restraint |
| `EMOJI` | `emoji` | High (Circle + eyes + smile) | **$0.96\times$** | Dense interior ink requires restraint |
| `RESIZE` | `resize` | Light (Vertical arrows) | **$1.02\times$** | Open structure needs full presence |
| `ONE_HANDED` | `one_handed` | Light (Phone outline) | **$1.02\times$** | Open wireframe compensation |
| `VOICE` | `voice` | Medium (Capsule + cradle) | **$1.00\times$** | Calm balanced microphone |
| `TOOLS_GRID` | `tools_grid` | Medium (4 symmetric dots) | **$0.96\times$** | $2.6\text{dp}$ dots with $6.4\text{dp}$ spacing |
| `CHEVRON_RIGHT`| `chevron_right` | Light (Single angle) | **$1.00\times$** | Navigation indicator |
| `CHECK` | `check` | Light (Checkmark) | **$1.00\times$** | Selected confirmation |

---

## 4. Color & State Token Mapping

All icons inherit colors through the Aeris theme tokens:

- **Rest / Idle State**: `colors.labelColor` ($100\%$ alpha on headers) or `colors.secondaryLabelColor` ($70\%$ alpha on rails/subtitles)
- **Active / Selected State**: `colors.sageAccent` (`#748C70`) or subtle tonal container (`keySurface` / `#2B2D2B`)
- **Pressed State**: Instant pointer-down acknowledgment with alpha layer (`colors.keyPressedSurface`), zero delayed click animation
- **Disabled State**: $38\%$ opacity (`labelColor.copy(alpha = 0.38f)`)
