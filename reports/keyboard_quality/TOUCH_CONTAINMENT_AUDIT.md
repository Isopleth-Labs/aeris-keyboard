# TOUCH CONTAINMENT AUDIT: KEYBED HIT OWNERSHIP & BOUNDARY CONTRACT

**Date:** October 11, 2026  
**Project:** Aeris Keyboard (`com.aeris.keyboard`)  
**Hardware Authority:** Nothing Phone 3 (`A024`), Snapdragon 8s Gen 4, Android 17 / API 37, 120Hz OLED (1260x2800, 480 dpi, density=3.0)  
**Program:** FAST TRACK F2.18A — PHYSICAL KEYBED RESET  
**Execution Standard:** Zero-Fabrication Red-Team Quality Audit  

---

## 1. Executive Summary & Defect Ledger

User physical testing on Nothing Phone 3 (`A024`) reported critical containment failure:
> *"Touches in areas that do not visually feel like a key are still registering as keyboard input."*
> *"Keys/buttons feel visually and physically too small."*
> *"Miss-clicks still occur."*

### Historical Root Cause Identified
In historical iterations (F2.11 through F2.17), the architecture pursued a "zero dead zone" policy implemented via unbounded Pass 2 Voronoi / Normalized Elliptical distance resolution in `TouchTargetEngine.kt`:
```kotlin
// Pass 2: Midpoint Voronoi & Normalized Elliptical Distance Resolution
for (r in 0 until rowCount) {
    for (c in 0 until keyCount) {
        val dxNorm = (virtX - vb.centerX) / halfW
        val dyNorm = (virtY - vb.centerY) / halfH
        val normDistSq = dxNorm * dxNorm + dyNorm * dyNorm
        if (normDistSq < minNormDistSq) {
            minNormDistSq = normDistSq
            bestKey = key
        }
    }
}
return bestKey // UNCONDITIONAL RETURN! Never returns null/NO_HIT
```

### Consequences of Historical Implementation
1. **Unbounded Catch-All**: `TouchTargetEngine.hitTestKey()` **never returned null**. Every coordinate on the entire display surface mapped to a key.
2. **Spacebar Vacuum**: Because the Spacebar has a large width ($halfW \approx 200\text{ virt px}$), its normalized horizontal distance $\frac{\Delta X}{halfW}$ is compressed, creating a massive gravitational basin that absorbed touches across vertical margins and adjacent controls.
3. **Leading / Trailing Row Gutter Leakage**: Row 1 (A–L) has an $18\text{dp}$ ($50\text{ virt px}$) leading inset. Tapping in the empty blank margin to the left of `A` or to the right of `L` resolved to `A` or `L`.
4. **Tools Panel Fallthrough**: `InKeyboardToolsPanel` lacked a non-clickable touch-consuming background. Tapping any non-card padding on the Tools panel fell through to `AerisKeyboardSurface` underneath, committing letters into the user document while Tools was open.
5. **No Keybed Boundary**: No explicit `KEYBED_INTERACTIVE_RECT` existed to clip and reject non-key interactions.

---

## 2. Comprehensive Region Ownership Audit Matrix

| Region Identifier | Visual Owner | Historical Touch Owner | Required F2.18A Touch Owner | Expected Result | Invariant Classification |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Suggestion / Candidate Rail (Empty Area)** | `AerisSuggestionStrip` background | Non-consuming in Compose; falls through or idle | `SUGGESTION_RECT` | **`NO_HIT`** | Mandatory NO_HIT zone |
| **Suggestion Candidates / Tools Button** | Candidate text pill / `[::]` icon | SuggestionStrip click listeners | SuggestionStrip click listeners | Handled by Strip | Explicit control |
| **Tools Panel (Non-Card Background)** | `InKeyboardToolsPanel` background | Falls through to `AerisKeyboardSurface` $\to$ **commits letter** | `TOOLS_RECT` background consumer | **`NO_HIT`** | Critical Defect Fix |
| **Space Above Top Row (Y < Row 0 Top)** | Top bezel / margin | Voronoi nearest key $\to$ **commits Q, W, E...** | Outside `KEYBED_INTERACTIVE_RECT` | **`NO_HIT`** (beyond bounded slop) | Bounded keybed top |
| **Row 0 Alphabet Keys (Q–P)** | Keycaps Q through P | Direct visual hit | Direct visual hit + bounded gutter | Resolves to Q–P | Keybed Interactive |
| **Internal Horizontal Gutter (e.g. F and G)** | Keybed background trench | Midpoint Voronoi | Midpoint horizontal midline partition | **F or G ONLY** (never other rows) | Local Gutter Contract |
| **Internal Vertical Gutter (e.g. Row 1 and Row 2)** | Keybed background trench | Midpoint Voronoi | Midpoint vertical midline partition | **Local Row Neighbor ONLY** | Local Gutter Contract |
| **Left Inset of Row 1 (X < 'A' Left Edge)** | Blank $18\text{dp}$ inset | Voronoi $\to$ **commits 'A' up to X=0** | Outside keybed column bounds | **`NO_HIT`** (beyond bounded slop) | Bounded edge slop |
| **Right Inset of Row 1 (X > 'L' Right Edge)** | Blank $18\text{dp}$ inset | Voronoi $\to$ **commits 'L' up to X=Width** | Outside keybed column bounds | **`NO_HIT`** (beyond bounded slop) | Bounded edge slop |
| **Outer Horizontal Bezel (X < 1.35dp, X > 358.65dp)** | Keyboard side margins | Voronoi $\to$ Q / P / Shift / Enter | Bounded touch boundary | **`NO_HIT`** beyond envelope | Bounded edge slop |
| **Spacebar Interaction Cell** | Spacebar visual keycap | Absorbs entire bottom canvas | Bounded cell: midlines with Comma/Period | **Spacebar ONLY** within local cell | Spacebar Containment |
| **Gutter between Spacebar & Bottom Chin** | Bottom keybed margin | Voronoi $\to$ **commits Spacebar** | Below bottom row pitch boundary | **`NO_HIT`** | Bounded keybed bottom |
| **System-Safe Chin (Bottom 48–60dp)** | Inset optical clearance | Non-key area | `SYSTEM_SAFE_RECT` | **`NO_HIT`** | System Invariant |

---

## 3. The New Hit Ownership Contract

```
+-------------------------------------------------------------------+
| IME_WINDOW_RECT (Full surface)                                    |
|                                                                   |
| +---------------------------------------------------------------+ |
| | SUGGESTION_RECT (Height: 44dp)                                | |
| | [::] Tools   [Candidate 1]  [Candidate 2]                     | |
| | Blank areas: NO_HIT (No keypress, no haptic, no gesture)     | |
| +---------------------------------------------------------------+ |
|                                                                   |
| +---------------------------------------------------------------+ |
| | KEYBED_INTERACTIVE_RECT                                       | |
| | Top slop bound: max 4dp above Row 0                           | |
| |                                                               | |
| |   [Q] [W] [E] [R] [T] [Y] [U] [I] [O] [P]                     | |
| |   Gutter between Q & W -> Q or W only                         | |
| |                                                               | |
| |   (NO_HIT) [A] [S] [D] [F] [G] [H] [J] [K] [L] (NO_HIT)       | |
| |   Left/Right insets beyond 6dp slop -> NO_HIT                 | |
| |                                                               | |
| |   [Shift] [Z] [X] [C] [V] [B] [N] [M] [Backspace]             | |
| |                                                               | |
| |   [?123] [Lang] [,] [    SPACEBAR    ] [.] [ENTER]            | |
| |   Spacebar bounded by comma/period midlines                   | |
| |                                                               | |
| | Bottom slop bound: max 4dp below Row 3                        | |
| +---------------------------------------------------------------+ |
|                                                                   |
| +---------------------------------------------------------------+ |
| | SYSTEM_SAFE_RECT (Bottom Chin: 48-60dp)                       | |
| | Entire region: NO_HIT (No input, no haptics, no gesture)      | |
| +---------------------------------------------------------------+ |
+-------------------------------------------------------------------+
```

---

## 4. Key Sizing Defect Findings (P1)

Current measurements on Nothing Phone 3 (`A024`):
- **Horizontal Face/Pitch Ratio:** $85.60\%$ ($W_{\text{vis}} = 31.06\text{ dp}$ vs $P_x = 35.73\text{ dp}$, gap $= 4.67\text{ dp}$).
- **Vertical Face/Pitch Ratio:** $81.48\%$ ($H_{\text{vis}} = 50.00\text{ dp}$ vs $P_y = 59.00\text{ dp}$, gap $= 9.00\text{ dp}$).
- **Key Face Area Ratio:** $69.75\%$ ($30.25\%$ of key cell is empty gap/trench!).
- **SwiftKey Comparison:** SwiftKey dedicates $76.67\%$ of cell area to visual face, with vertical gap of only $6.3\text{ dp}$ (vs Aeris $9.0\text{ dp}$), providing immediately noticeable visual confidence.

### Corrective Target for Candidate:
- Horizontal Face/Pitch: **$91.6\%$** (reduce $hGap$ from $4.67\text{ dp}$ to $3.00\text{ dp}$).
- Vertical Face/Pitch: **$89.8\%$** (reduce $vGap$ from $9.00\text{ dp}$ to $6.00\text{ dp}$).
- Corner Radius: **$8.0\text{ dp}$** (moderate rectangular radius).
