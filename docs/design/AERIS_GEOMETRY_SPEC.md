# AERIS GEOMETRY SPECIFICATION (Phase 7 & Phase 8 & Phase 12)

**Phase:** F2.16 — Flagship UI / Geometry / Hand-Feel Closure  
**Scope:** Three Controlled Geometry Candidates (G0, G1, G2)  
**Target Hardware:** Nothing Phone 3 (`A024`, 1260 x 2800 px, 480 dpi, `scale = 3.0 px/dp`)  
**Permanent Rule:** Candidate geometries are mutually exclusive; zero multi-variant explosion.

---

## 1. Candidate Geometries Overview

```text
===================================================================================
CANDIDATE         INTENT & VISUAL CHARACTER                      FACE RATIO (X/Y)
===================================================================================
G0 (Control)      Existing Aeris Baseline                        85.6% / 81.5%
                  Airy Xperia spacing, 10dp radius, thin labels  (Area: 69.8%)
-----------------------------------------------------------------------------------
G1 (Balanced)     Pixel-Calm Balanced Density                    88.8% / 85.2%
                  Restrained gutters, 8.5dp radius, Medium glyphs (Area: 75.7%)
-----------------------------------------------------------------------------------
G2 (Ergo Dense)   High-Density Target Confidence                 90.4% / 87.7%
                  SwiftKey-matching density, 5.3x spacebar       (Area: 79.3%)
===================================================================================
```

---

## 2. Detailed Technical Geometry Specifications

### 2.1 Candidate G0: CURRENT (Control Baseline)
- **Design Intent:** Preserves existing codebase dimensions for regression and comparative verification.
- **Visual Keycap Width (Row 1):** **$107.0\text{ px}$** ($35.67\text{ dp}$).
- **Horizontal Pitch ($P_x$):** **$125.0\text{ px}$** ($41.67\text{ dp}$).
- **Visible Horizontal Gutter ($G_x$):** **$18.0\text{ px}$** ($6.00\text{ dp}$).
- **Visual Keycap Height ($H_{\text{vis}}$):** **$132.0\text{ px}$** ($44.00\text{ dp}$) [Row 1].
- **Vertical Pitch ($P_y$):** **$162.0\text{ px}$** ($54.00\text{ dp}$).
- **Visible Vertical Gutter ($G_y$):** **$30.0\text{ px}$** ($10.00\text{ dp}$) [with number row] / $36.0\text{ px}$ ($12.00\text{ dp}$) [without].
- **Key Corner Radius:** **$10.0\text{ dp}$** ($30\text{ px}$) in tokens / $11.7\text{ dp}$ ($35\text{ px}$) measured.
- **Keycap Stroke Border:** Active $0.5\text{ dp}$ ($1.5\text{ px}$) outline stroke.
- **Face-to-Pitch X Ratio:** **$0.8560$ (85.6%)**.
- **Face-to-Pitch Y Ratio:** **$0.8148$ (81.5%)**.
- **Key Face Area Ratio:** **$0.6975$ (69.8%)**.
- **Typography:** Regular thin 450 weight, $21.0\text{ sp}$, cap-height ratio $0.397$.
- **Bottom Row Weights:** `?123` = 1.35, `,` = 1.0, `Space` = 4.0, `.` = 1.0, `Enter` = 1.35.

---

### 2.2 Candidate G1: AERIS_BALANCED_DENSE (Flagship Recommended)
- **Design Intent:** Pixel-calm visual poise with Xperia compact precision. Closes excessive gutters to create solid, confident visual keycaps without crowding the keybed.
- **Visual Keycap Width (Row 1):** **$111.0\text{ px}$** ($37.00\text{ dp}$).
- **Horizontal Pitch ($P_x$):** **$125.0\text{ px}$** ($41.67\text{ dp}$).
- **Visible Horizontal Gutter ($G_x$):** **$14.0\text{ px}$** ($4.67\text{ dp}$).
- **Visual Keycap Height ($H_{\text{vis}}$):** **$138.0\text{ px}$** ($46.00\text{ dp}$) [Row 1 with number row] / $147.0\text{ px}$ ($49.00\text{ dp}$) [without].
- **Vertical Pitch ($P_y$):** **$162.0\text{ px}$** ($54.00\text{ dp}$).
- **Visible Vertical Gutter ($G_y$):** **$24.0\text{ px}$** ($8.00\text{ dp}$) [with number row] / $27.0\text{ px}$ ($9.00\text{ dp}$) [without].
- **Key Corner Radius:** **$8.5\text{ dp}$** ($25.5\text{ px}$). Moderate, crisp softening that avoids "bubble-button" appearance.
- **Keycap Stroke Border:** **NONE (Seamless borderless flat keycap)**.
- **Face-to-Pitch X Ratio:** **$0.8880$ (88.8%)** ($+3.2\%$ over G0).
- **Face-to-Pitch Y Ratio:** **$0.8519$ (85.2%)** ($+3.7\%$ over G0).
- **Key Face Area Ratio:** **$0.7565$ (75.7%)** ($+5.9\%$ more face area than G0, sitting directly between Gboard 70.8% and SwiftKey 76.7%).
- **Typography:** `sans-serif-medium` 500 weight, $22.5\text{ sp}$, cap-height ratio $0.472$, optically centered.
- **Bottom Row Weights:** `?123` = 1.35, `,` = 0.95, `Space` = 4.35, `.` = 0.95, `Enter` = 1.40. Provides $+8.8\%$ wider spacebar.

---

### 2.3 Candidate G2: AERIS_ERGO_DENSE (High-Density Target Precision)
- **Design Intent:** Maximum touch target fill calibrated to Microsoft SwiftKey physical density. Tailored for heavy two-thumb typists demanding the largest possible visible targets.
- **Visual Keycap Width (Row 1):** **$113.0\text{ px}$** ($37.67\text{ dp}$).
- **Horizontal Pitch ($P_x$):** **$125.0\text{ px}$** ($41.67\text{ dp}$).
- **Visible Horizontal Gutter ($G_x$):** **$12.0\text{ px}$** ($4.00\text{ dp}$).
- **Visual Keycap Height ($H_{\text{vis}}$):** **$142.0\text{ px}$** ($47.33\text{ dp}$) [Row 1 with number row] / $152.0\text{ px}$ ($50.67\text{ dp}$) [without].
- **Vertical Pitch ($P_y$):** **$162.0\text{ px}$** ($54.00\text{ dp}$).
- **Visible Vertical Gutter ($G_y$):** **$20.0\text{ px}$** ($6.67\text{ dp}$) [with number row] / $22.0\text{ px}$ ($7.33\text{ dp}$) [without].
- **Key Corner Radius:** **$7.0\text{ dp}$** ($21.0\text{ px}$). Compact, precise corner radius.
- **Keycap Stroke Border:** **NONE (Seamless borderless flat keycap)**.
- **Face-to-Pitch X Ratio:** **$0.9040$ (90.4%)** ($+4.8\%$ over G0).
- **Face-to-Pitch Y Ratio:** **$0.8765$ (87.7%)** ($+6.2\%$ over G0).
- **Key Face Area Ratio:** **$0.7924$ (79.2%)** ($+9.5\%$ more face area than G0; exceeds SwiftKey density).
- **Typography:** `sans-serif-medium` 500 weight, $23.0\text{ sp}$, cap-height ratio $0.485$, optically centered.
- **Bottom Row Weights:** `?123` = 1.25, `,` = 0.90, `Space` = 4.70, `.` = 0.90, `Enter` = 1.25. Spacebar is widened to $188\text{ px}$ ($62.7\text{ dp}$), creating rock-solid thumb acquisition.

---

## 3. Comparison & Progression Matrix

| Specification Dimension | G0 (Control Baseline) | G1 (Aeris Balanced Dense) | G2 (Aeris Ergo Dense) |
| :--- | :--- | :--- | :--- |
| **Horizontal Gutter ($G_x$)** | $6.0\text{ dp}$ ($18\text{ px}$) | **$4.67\text{ dp}$ ($14\text{ px}$)** | **$4.00\text{ dp}$ ($12\text{ px}$)** |
| **Vertical Gutter ($G_y$, NR On)** | $10.0\text{ dp}$ ($30\text{ px}$) | **$8.00\text{ dp}$ ($24\text{ px}$)** | **$6.67\text{ dp}$ ($20\text{ px}$)** |
| **Key Corner Radius** | $10.0\text{ dp}$ ($30\text{ px}$) | **$8.5\text{ dp}$ ($25.5\text{ px}$)** | **$7.0\text{ dp}$ ($21.0\text{ px}$)** |
| **Keycap Border Outline** | Active 0.5dp Stroke | **NONE (Seamless)** | **NONE (Seamless)** |
| **Key Face Area Ratio** | $69.8\%$ | **$75.7\%$** | **$79.2\%$** |
| **Alpha Font Size** | $21.0\text{ sp}$ | **$22.5\text{ sp}$** | **$23.0\text{ sp}$** |
| **Font Weight** | 450 (Regular Thin) | **500 (Medium)** | **500 (Medium)** |
| **Optical Center Y Offset** | $+3.0\text{ px}$ (low) | **$0.0\text{ px}$ (centered)** | **$0.0\text{ px}$ (centered)** |
| **Spacebar Width (Row 4)** | $481\text{ px}$ ($160.3\text{ dp}$) | **$522\text{ px}$ ($174.0\text{ dp}$)** | **$564\text{ px}$ ($188.0\text{ dp}$)** |
| **Total Keyboard Height** | $362\text{ dp}$ (Frozen) | **$362\text{ dp}$ (Frozen)** | **$362\text{ dp}$ (Frozen)** |

---

## 4. Invariant Protection: Visual Bounds vs Touch Bounds

```text
Permanent Invariant: visualBounds != touchBounds
```
- In all three geometries (G0, G1, G2), the physical touch target allocation covers **100% of the keybed area** without any dead zones between keys.
- When $G_x$ is reduced from $18\text{px}$ to $14\text{px}$ (G1), the visual keycap expands to fill space that was previously an empty visual channel. The physical touch cell remains centered on the key's centroid, eliminating optical mis-targeting where a user taps near the edge of a keycap thinking it's dead space.
- The decoder, spatial likelihood engine, and multi-touch hit testing baseline remain 100% frozen during F2.16 evaluation.
