# AERIS ICON GRAMMAR & ACCENT DISCIPLINE (Phase 13 & Phase 14)

**Phase:** F2.16 — Flagship UI / Geometry / Hand-Feel Closure  
**Standard:** Unified Visual Weight, Optical Box Alignment, and Restrained Accent Architecture  
**Strict Prohibition:** Never mix raw Unicode symbols, filled Material icons, and wireframe outlines without strict hierarchical justification.

---

## 1. Unified Icon Grammar Principles

Every icon rendered on the Aeris keyboard canvas or Compose candidate strip conforms to four unified geometric rules:

1. **Uniform Optical Bounding Box**:
   - Primary Functional Keys (Shift, Backspace, Enter, Globe): **$24 \times 24\text{ dp}$** optical target box ($72 \times 72\text{ px}$ on 480dpi).
   - Candidate Strip Utility Controls: **$20 \times 20\text{ dp}$** optical target box ($60 \times 60\text{ px}$).
2. **Standardized Stroke Weight**:
   - Primary Functional Icons: `AerisIconTokens.STROKE_STANDARD_DP` = **$1.65\text{ dp}$** ($4.95\text{ px}$ on 480dpi).
   - Cap Style: `Paint.Cap.ROUND`.
   - Join Style: `Paint.Join.ROUND`.
3. **Corner Curvature**:
   - Internal rounded vertices use a uniform $2.0\text{ dp}$ radius (e.g., Backspace shoulder corners, Enter arrow bend).
4. **Visual Density & Center Alignment**:
   - All glyphs are centered exactly at $(c_x, c_y)$ of the visual keycap, with no arbitrary vertical bias.

---

## 2. Icon Specifications

### 2.1 Action / Return Key (Enter, Send, Search, Go, Done)
- **Enter / Return**:
  - Left-facing corner arrow path: $c_x + 4.2\text{dp}$ vertical stem dropping to bend at $c_y + 1.8\text{dp}$, then running left to arrow tip at $c_x - 5.8\text{dp}$.
  - Arrow head: symmetric $3.2\text{dp}$ wings.
  - Stroke: $1.65\text{dp}$ round join.
  - Color: `textAccent` (`#F0F2EB` Dark / `#FFFFFF` Light) rendered atop the Sage pill.
- **Search**:
  - Minimal circular lens (radius $5.0\text{dp}$) offset by $-1.2\text{dp}$, with $45^\circ$ handle line ($L = 6.2\text{dp}$).
- **Send**:
  - Pure triangular paper-plane dart, $11.0\text{dp}$ width, symmetric wings indented at base by $-2.0\text{dp}$.
- **Done**:
  - Two-stroke checkmark: short arm $4.0\text{dp}$ from left-down, long arm $8.0\text{dp}$ up-right.

### 2.2 Backspace Key
- **Contour**:
  - Pentagon tag shape with nose pointing left: nose at $c_x - 8.0\text{dp}$, shoulders at $c_x - 2.8\text{dp}$, back edge at $c_x + 8.0\text{dp}$.
  - Rounded back corners ($R = 2.0\text{dp}$).
- **Internal Glyph**:
  - Centered cross ('X') with arm length $2.5\text{dp}$ ($5.0\text{dp}$ total span) placed precisely at centroid of the back rectangular chamber.
- **Color**: `secondaryLabelColor` (`#A8ACA7` Dark / `#666863` Light).

### 2.3 Shift Key & State Progression
- **Contour**:
  - Pure upward-pointing arrow with horizontal base wings ($W_{\text{wing}} = 6.0\text{dp}$) and stem ($W_{\text{stem}} = 2.8\text{dp}$).
- **States**:
  1. **Resting / Shift OFF**:
     - Outline path only (`Paint.Style.STROKE`, stroke width $1.65\text{dp}$).
     - Color: `secondaryLabelColor`.
     - Key Surface: `specialKeySurface` (`#242624` Dark / `#EAE7DF` Light).
  2. **Shifted (Single Character)**:
     - Filled arrow path (`Paint.Style.FILL`).
     - **Accent Discipline Rule:** Keycap surface remains standard dark `keyPressedSurface` tonal lift; the **arrow icon itself fills with sage or tonal accent**. (Never flood the entire keycap with green!).
  3. **Caps Locked**:
     - Filled arrow path (`Paint.Style.FILL`) with an underlying horizontal bar ($2.0\text{dp}$ height, $R = 1.0\text{dp}$) positioned $1.7\text{dp}$ below the stem.

### 2.4 Language Switch / Globe Key
- **Contour**:
  - Wireframe globe circle (radius $6.5\text{dp}$) with horizontal equator line and vertical meridian oval.
- **Sub-Label**:
  - Compact 2-letter language tag ("EN", "HI", "MR", "GU", "PA") rendered in `sans-serif-medium` at $8.5\text{sp}$ directly below the globe.
- **Color**: `secondaryLabelColor`.

### 2.5 Emoji Key
- **Contour**:
  - Minimal smiling face: circular perimeter (radius $6.8\text{dp}$), two circular eyes (radius $0.9\text{dp}$), and a calm $130^\circ$ smile arc.
- **Color**: `secondaryLabelColor`.

---

## 3. Toolbar Affordance & Candidate Rail Presentation

### 3.1 Primary Typing-First Mode (Default)
```text
+-----------------------------------------------------------------------------+
| [::] |       candidate 1       |       candidate 2       |   candidate 3    |
+-----------------------------------------------------------------------------+
```
- **[::] Compact Tools Toggle**:
  - A subtle $28 \times 28\text{dp}$ rounded touch button hosting 4 minimal dots ($R = 1.3\text{dp}$, pitch $6.4\text{dp}$).
  - Tapping opens the secondary tools panel.
- **3-Slot Candidate Zones**:
  - Occupies 100% of remaining strip width.
  - Quiet, low-contrast separators (`#272A27` Dark / `#DFDCD3` Light).
  - Center slot (active best candidate) receives subtle tonal pill or bold typography; side slots remain calm.

### 3.2 Secondary Tools Panel (On-Demand)
- When user taps `[::]`, the strip displays secondary productivity tools:
  - Clipboard (`[clipboard]`)
  - Emoji (`[smile]`)
  - Cursor / Text Edit (`[I]`)
  - Theme (`[palette]`)
  - Voice (`[mic]`)
  - Settings (`[gear]`)
- Secondary tools never permanently clutter the default typing experience.

---

## 4. Accent Discipline (Phases 14 Audit & Freeze)

### 4.1 Evaluation of Accent Strategies
- **A0 (Enter Accent Only)**:
  - Enter key is the ONLY colored surface on the keyboard.
  - Shift key remains dark neutral across all states.
  - **Verdict:** Highly disciplined, calm, zero visual distraction.
- **A1 (Enter Tonal Accent + Shift Icon Accent Only)**:
  - Enter key has restrained Sage accent (`#52684E` Dark / `#748C70` Light).
  - Shift key maintains neutral surface, but the filled arrow glyph uses Sage when active.
  - **Verdict (SELECTED FLAGSHIP):** Meets human need for instant Shift state recognition without painting a giant green surface island.
- **A2 (Legacy Two-Island Green — REJECTED)**:
  - Both Enter key and active Shift key filled with solid green surfaces.
  - **Failure:** 1.62% accent area created visual asymmetry and broke Pixel-calm restraint.

### 4.2 Strict Accent Rules
1. Sage green surface fill is permitted **exclusively on the Enter / Action key**.
2. No other keycap may have a colored surface fill in standard typing modes.
3. Total colored surface area must remain **under 0.5%** of the entire keyboard canvas.
