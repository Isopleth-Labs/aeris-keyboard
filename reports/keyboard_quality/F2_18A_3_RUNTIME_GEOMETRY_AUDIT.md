# FAST TRACK F2.18A.3 — RUNTIME GEOMETRY AUDIT & TOUCH-ZONE OWNERSHIP

**Project:** Aeris Android Keyboard  
**Hardware Authority:** Nothing Phone 3 (`A024`), Model: `A024`, Product: `MetroidIND`, Device: `Metroid`  
**Display Specification:** $1260 \times 2800$ physical px | $480$ dpi (density = $3.0$) | Screen Width: $420.0$ dp | Screen Height: $933.33$ dp  
**Evaluation Phase:** FAST TRACK F2.18A.3 — Runtime Geometry Truth & Physical Test Readiness  
**Status** — Reproduced from compiled layouts on the host. Physical acceptance remains open.

## Current fixture

Run `./gradlew :layout-engine:test --tests "*RuntimeGeometryTruthAuditTest" --rerun-tasks`. The test requires the requested English layer identity before export. Both CSVs contain 34 multilingual keys and 33 English-only keys. Parse as CSV with double-quoted labels. The comma is a literal comma.

Use the MULTILINGUAL_EN_HI variant for this comparison. English is active with Hindi enabled, Standard height, number row and emoji off, language switch, comma and period on. Coordinates below use the 1260 × 2800 fixture at 3 px/dp. The 2 dp top pad, 44 dp rail, 216 dp keybed and 60 dp chin total 322 dp. This puts the IME top at 1834 px, rail at 1840–1972, keybed at 1972–2620 and chin below it. Recheck the live export for different insets or settings.

| Profile | Comma x (px) | Space x (px) | Period x (px) |
| --- | --- | --- | --- |
| G1 | 279.85–398.65 | 398.65–955.14 | 955.14–1073.95 |
| G2 | 311.11–448.67 | 448.67–948.89 | 948.89–1080.20 |

At screen y=2540 (local y=568) both profiles place x=385 inside comma. Use x=420 for a discriminating probe. It falls inside Space on G1 and comma on G2. The left Space boundary moves 50.02 px and the right boundary also changes. These are predicted owners from compiled bounds. They cannot establish a comfort winner.

On the A–L row, local y=230, the touch envelope spans x=65.63–1194.38. Use x=80 and x=1180 for inside probes, x=25 and x=1235 for inactive margins. Above and below the keybed, no ordinary key should activate.

## Artifact integrity

Hashes cover Git file bytes (LF for CSV). The old diagram predates this fixture. Its checksum identifies the historical image only.

| Artifact | Bytes | SHA-256 | Scope |
| --- | ---: | --- | --- |
| [G1_RUNTIME_KEY_GEOMETRY.csv](G1_RUNTIME_KEY_GEOMETRY.csv) | 24826 | `d65624de6e93fc2b8be29206fd882a82de754bb24123d130a0fc1cc9c5a5af75` | Current G1 export |
| [G2_RUNTIME_KEY_GEOMETRY.csv](G2_RUNTIME_KEY_GEOMETRY.csv) | 24833 | `e1a4962ba741dee58945fc17d04ddb3b02162644d36422c7dca58429cb3e4120` | Current G2 export |
| [KEYBED_ZONE_OWNERSHIP_MAP.png](KEYBED_ZONE_OWNERSHIP_MAP.png) | 154523 | `3073df9130eb7bd216ef5a45f3330d1ff4912cee6fe64b03e24e08a18e184560` | Legacy image only. Do not use for targeting. |

## Historical record

The following original analysis is retained for traceability. Its coordinates, thresholds, readiness and checksums are superseded by the fixture and inventory above.

<details>
<summary>Earlier geometry analysis</summary>

**Status:** COMPLETE & AUDITED  
**Artifact References:**
- `reports/keyboard_quality/G1_RUNTIME_KEY_GEOMETRY.csv` (and workspace root)
- `reports/keyboard_quality/G2_RUNTIME_KEY_GEOMETRY.csv` (and workspace root)
- `reports/keyboard_quality/KEYBED_ZONE_OWNERSHIP_MAP.png` (and workspace root)
- `reports/keyboard_quality/HUMAN_AB_TEST_READINESS.md` (and workspace root)

---

## 1. Executive Summary & Verification Pipeline

Prior keyboard quality reports (notably `FAST_TRACK_F2_18A_PHYSICAL_KEYBED_RESET.md`) documented theoretical geometry constants derived from a theoretical $360.0$ dp baseline screen width. In real-world deployment on the physical Nothing Phone 3 (`A024`), the display operates at **$1260$ physical pixels across $420.0$ dp**, resulting in a $1.1667\times$ scaling factor applied through `LayoutResolver` and `LayoutCompiler`.

To ensure complete empirical truth before human evaluation, F2.18A.3 executes the **exact production runtime pipeline** without mock constants:
$$\text{LayoutPresetRepository} \longrightarrow \text{LayoutValidator} \longrightarrow \text{LayoutResolver} \longrightarrow \text{LanguageBindingResolver} \longrightarrow \text{LayoutCompiler} \longrightarrow \text{CompiledLayout} \longrightarrow \text{TouchTargetEngine} \longrightarrow \text{AerisKeyboardSurface}$$

### Core Findings
1. **Alphabet Invariance (Rows 0, 1, 2):** Rows 0 through 2 ($Q$ through $P$, $A$ through $L$, $Shift$ through $Backspace$) have **zero delta** between Candidate G1 and Candidate G2. All letter pitch widths, visual widths, heights, and midline gutters are 100% identical.
2. **Bottom Row Differentiation (Row 3):** Candidate G1 and Candidate G2 diverge strictly and deliberately on Row 3 controls:
   - **Comma key:** G1 pitch is $39.60$ dp ($118.8$ px); G2 pitch is $45.85$ dp ($137.55$ px) $\longrightarrow$ **$+6.25$ dp (+18.75 px / +15.8% wider in G2)**.
   - **Language key:** G1 pitch is $39.60$ dp; G2 pitch is $45.85$ dp $\longrightarrow$ **$+6.25$ dp (+18.75 px / +15.8% wider in G2)**.
   - **Spacebar:** G1 pitch is $185.50$ dp ($556.5$ px); G2 pitch is $166.74$ dp ($500.22$ px) $\longrightarrow$ **$-18.76$ dp (-56.28 px / -10.1% narrower in G2)**.
   - **Period key:** G1 pitch is $39.60$ dp; G2 pitch is $43.77$ dp ($131.31$ px) $\longrightarrow$ **$+4.17$ dp (+12.51 px / +10.5% wider in G2)**.
   - **Enter key:** G1 pitch is $60.44$ dp ($181.32$ px); G2 pitch is $58.36$ dp ($175.08$ px) $\longrightarrow$ **$-2.08$ dp (-6.24 px / -3.4% in G2)**.
3. **`RUNTIME_GEOMETRY_MISMATCH` Flagged & Reconciled:** The previously documented values ($31.00$ dp Comma/Period in Section 4 vs $33.94$ dp in Section 6 of F2.18A) were mathematical artifacts of mixing unscaled $360$ dp weight assignments with unnormalized row definitions. The live runtime measurements on Nothing Phone 3 are now fully codified in `G1_RUNTIME_KEY_GEOMETRY.csv` and `G2_RUNTIME_KEY_GEOMETRY.csv`.

---

## 2. Forensic Reconciliation: Historical Documentation vs Live Runtime Truth

### A. The 360dp vs 420dp Physical Scale Derivation
In the Aeris layout engine:
- `VIRTUAL_WIDTH = 1000.0f`
- `REFERENCE_WIDTH_DP = 360.0f`
- Physical Screen Width on Nothing Phone 3: $W_{\text{phys}} = 1260$ px ($420.0$ dp at density $3.0$)
- Outer horizontal keybed padding: $\text{padding}_{\text{outer}} = 1.35$ dp ($4.05$ px)
- Total interactive keybed width: $W_{\text{usable}} = 420.0 - (2 \times 1.35) = 417.30$ dp ($1251.90$ px)

In Row 3, key widths are proportional to assigned weights against a normalized sum of $\sum W = 10.0$:
$$\text{Key Pitch Width (dp)} = \frac{\text{Weight}}{10.0} \times 417.30\text{ dp} = \text{Weight} \times 41.73\text{ dp}$$

### B. Forensic Comparison Table (Multilingual `en-US` / `hi-IN` Layout)

| Control Key | Weight G1 | Weight G2 | Historical Doc (360dp Ref) | Observed Runtime G1 (420dp) | Observed Runtime G2 (420dp) | Runtime Delta (G2 vs G1) | Discrepancy Classification |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **?123 (Sym)** | `1.25` | `1.35` | Pitch 44.66dp / Vis 41.66dp | **Pitch 52.11dp / Vis 48.61dp** | **Pitch 56.27dp / Vis 52.77dp** | **+4.17dp (+8.0%)** | Scaled to 420dp; G2 expands 1-hand reach |
| **Language** | `0.95` | `1.10` | Pitch 33.94dp / Vis 30.94dp | **Pitch 39.60dp / Vis 36.10dp** | **Pitch 45.85dp / Vis 42.35dp** | **+6.25dp (+15.8%)** | Scaled to 420dp; G2 grants high touch confidence |
| **Comma** | `0.95` | `1.10` | Pitch 31.00dp (Sec 4) / 33.94dp (Sec 6) | **Pitch 39.60dp / Vis 36.10dp** | **Pitch 45.85dp / Vis 42.35dp** | **+6.25dp (+15.8%)** | `RUNTIME_GEOMETRY_MISMATCH` reconciled |
| **Spacebar** | `4.45` | `4.00` | Pitch 159.00dp / Vis 156.00dp | **Pitch 185.50dp / Vis 182.00dp** | **Pitch 166.74dp / Vis 163.24dp** | **-18.76dp (-10.1%)** | Scaled to 420dp; G2 compresses center space |
| **Period** | `0.95` | `1.05` | Pitch 31.00dp (Sec 4) / 33.94dp (Sec 6) | **Pitch 39.60dp / Vis 36.10dp** | **Pitch 43.77dp / Vis 40.27dp** | **+4.17dp (+10.5%)** | `RUNTIME_GEOMETRY_MISMATCH` reconciled |
| **Enter** | `1.45` | `1.40` | Pitch 47.31dp / Vis 44.31dp | **Pitch 60.44dp / Vis 56.94dp** | **Pitch 58.36dp / Vis 54.86dp** | **-2.08dp (-3.4%)** | Scaled to 420dp; both remain generous >58dp |

### C. Standard English Layout (`STANDARD_EN` — Without Language Key)

| Control Key | Weight G1 | Weight G2 | Observed Runtime G1 (420dp) | Observed Runtime G2 (420dp) | Runtime Delta (G2 vs G1) |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **?123 (Sym)** | `1.40` | `1.45` | **Pitch 58.36dp / Vis 54.86dp** | **Pitch 60.44dp / Vis 56.94dp** | **+2.08dp (+3.6%)** |
| **Comma** | `0.95` | `1.10` | **Pitch 39.60dp / Vis 36.10dp** | **Pitch 45.85dp / Vis 42.35dp** | **+6.25dp (+15.8%)** |
| **Spacebar** | `5.25` | `5.00` | **Pitch 218.85dp / Vis 215.35dp** | **Pitch 208.43dp / Vis 204.93dp** | **-10.42dp (-4.8%)** |
| **Period** | `0.95` | `1.05` | **Pitch 39.60dp / Vis 36.10dp** | **Pitch 43.77dp / Vis 40.27dp** | **+4.17dp (+10.5%)** |
| **Enter** | `1.45` | `1.40` | **Pitch 60.44dp / Vis 56.94dp** | **Pitch 58.36dp / Vis 54.86dp** | **-2.08dp (-3.4%)** |

---

## 3. Full Touch-Zone & Containment Audit

On Nothing Phone 3 (`A024`), the display height is $2800$ physical pixels. With the IME anchored to the bottom of the display, the exact physical pixel allocations are:

```
Y = 0 px      ┌────────────────────────────────────────────────────────┐
              │ Application Content Window                             │
Y = 1828 px   ├────────────────────────────────────────────────────────┤ ── Top of IME Window
              │ Top Padding (2.0dp = 6px)                              │
Y = 1834 px   ├────────────────────────────────────────────────────────┤
              │ Suggestion / Tools Rail (44.0dp = 132px)              │ ── STRICT NO_HIT (Consumed by strip)
Y = 1966 px   ╞════════════════════════════════════════════════════════╡ ── Top of Keybed Canvas (Y_local = 0)
              │ Row 0: Q W E R T Y U I O P (54.33dp = 163px)           │
Y = 2129 px   ├────────────────────────────────────────────────────────┤
              │ Row 1: A S D F G H J K L (60.44dp = 181.3px)           │ ── Contains Row 1 Left/Right Insets
Y = 2310.3 px ├────────────────────────────────────────────────────────┤
              │ Row 2: Shift Z X C V B N M Backspace (60.44dp = 181.3px)│
Y = 2491.6 px ├────────────────────────────────────────────────────────┤
              │ Row 3: Bottom Controls (54.79dp = 164.4px)             │ ── G1 vs G2 Partition Boundary
Y = 2656 px   ╞════════════════════════════════════════════════════════╡ ── Bottom of Keybed (Y_local = 690)
              │ System-Safe Area Chin (48.0dp = 144px)                 │ ── STRICT NO_HIT (Dead zone to keyboard)
Y = 2800 px   └────────────────────────────────────────────────────────┘ ── Bottom of Physical Screen
```

### A. Blank Rail Locations (Audit Result: PASS — STRICT `NO_HIT`)
- **Physical Region:** $Y \in [1834, 1966]$ px, $X \in [0, 1260]$ px.
- **Implementation:** `AerisSuggestionStrip` uses a zero-indication `.clickable` modifier covering the entire strip background.
- **Surface Containment:** In `TouchTargetEngine.kt`, keybed vertical envelope requires $\text{virtY} \ge \text{firstRow.bounds.top}$. Taps above Row 0 evaluate to $\text{virtY} < 0$, returning strictly `null` (`NO_HIT`).
- **Observation:** Zero character commits, zero haptic clicks, zero candidate mis-selections.

### B. Blank Tools Panel Locations (Audit Result: PASS — STRICT `NO_HIT`)
- **Physical Region:** $Y \in [1966, 2656]$ px when Tools panel is open.
- **Implementation:** `InKeyboardToolsPanel.kt` overlays the keybed canvas with an interactive Compose surface that consumes all tap events, preventing dispatch to `AerisKeyboardSurface`.
- **Observation:** Taps in empty grid gutters or blank header areas never reach the underlying keyboard canvas.

### C. Exterior Edge Forgiveness Regions ($Q$, $P$, $A$, $L$)
- **Row 0 ($Q$ and $P$):**
  - $Q$ visual cap: $X \in [8.55, 120.30]$ px ($[2.85, 40.10]$ dp). Touch cell: $X \in [4.72, 129.24]$ px ($[1.57, 43.08]$ dp).
  - Touches in $X < 4.72$ px: Outside row interactive span $\longrightarrow$ strictly `null` (`NO_HIT`).
  - Touches in $X \in [4.72, 8.55]$ px (outer left gutter): Partitioned locally to $Q$.
  - $P$ visual cap: $X \in [1139.70, 1251.45]$ px. Touch cell: $X \in [1130.76, 1255.28]$ px.
  - Touches in $X > 1255.28$ px: Outside row interactive span $\longrightarrow$ strictly `null` (`NO_HIT`).
  - Touches in $X \in [1251.45, 1255.28]$ px (outer right gutter): Partitioned locally to $P$.
- **Row 1 ($A$ and $L$):**
  - Row 1 has intentional $18.0$ dp ($54.0$ px) leading and trailing insets to center home-row keys.
  - Outer Left Inset: $X \in [0, 67.72]$ px ($[0, 22.58]$ dp) $\longrightarrow$ **STRICT `NO_HIT_BLANK_INSET`**.
  - Outer Right Inset: $X \in [1192.28, 1260.0]$ px ($[397.42, 420.0]$ dp) $\longrightarrow$ **STRICT `NO_HIT_BLANK_INSET`**.
  - Taps in these margins return `null` immediately. Zero false-activations of $A$ or $L$.

### D. Comma/Space and Space/Period Boundaries
- **Under Candidate G1:**
  - Comma touch span: $X \in [237.86, 356.66]$ px ($[79.29, 118.89]$ dp).
  - Space touch span: $X \in [356.66, 913.15]$ px ($[118.89, 304.38]$ dp).
  - Partition Boundary: **$X = 356.66$ px ($118.89$ dp)**.
  - Space/Period Boundary: **$X = 913.15$ px ($304.38$ dp)**.
- **Under Candidate G2:**
  - Comma touch span: $X \in [275.38, 412.92]$ px ($[91.79, 137.64]$ dp).
  - Space touch span: $X \in [412.92, 913.15]$ px ($[137.64, 304.38]$ dp).
  - Partition Boundary: **$X = 412.92$ px ($137.64$ dp)**.
  - Space/Period Boundary: **$X = 913.15$ px ($304.38$ dp)**.
- **Physical Difference:**
  The Comma/Space partition shifts eastward by **$+56.26$ physical px ($+18.75$ dp)** in G2. A tap at $X = 385$ px resolves as **Space in G1**, but resolves as **Comma in G2**. This directly addresses left-thumb comma clipping without impacting the spacebar right boundary ($913.15$ px).

### E. System-Safe Chin (Audit Result: PASS — STRICT `NO_HIT`)
- **Physical Region:** $Y \in [2656, 2800]$ px ($48.0$ dp height = $32.0$ dp mandatory system gesture inset + $16.0$ dp optical clearance).
- **Implementation:** In `TouchTargetEngine.kt`, line 46 checks $\text{virtY} > \text{lastRow.bounds.bottom}$. Since $Y \ge 2656$ px maps to $\text{virtY} > \text{lastRow.bounds.bottom}$, the engine returns `null` (`NO_HIT`).
- **Observation:** Zero Voronoi bleeding. Swiping the 3-button or gesture pill navigation bar never triggers inadvertent spacebar or period presses.

---

</details>
