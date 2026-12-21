# Aeris Settings Design Specification

**Status**: ACTIVE DESIGN SPECIFICATION (F2.17)  
**Foundation**: Android Material 3 & M3 Expressive, Aeris Warm Sage / Charcoal Tokens  
**Authority**: [02-reference-design-architecture.md](file:///docs/02-reference-design-architecture.md) & [AGENTS.md](file:///AGENTS.md)

---

## 1. Information Architecture & Section Hierarchy

Aeris Settings is structured as an authentic flagship product experience, strictly segregated from internal engineering toggles.

### Top-Level Production Sections
1. **Languages & Layouts**: Active languages, Hindi transliteration modes, script bindings.
2. **Keyboard & Feel**: Haptic feedback profiles, key sound, key press visual feedback.
3. **Appearance**: Dynamic themes, Warm Sage (`#748C70`), Charcoal (`#202220`), Soft Light (`#F7F5F0`).
4. **Corrections & Suggestions**: Autocorrect thresholds, candidate ranking preferences, learning dictionary.
5. **Glide & Gestures**: Swipe typing velocity, cursor sliding control on spacebar.
6. **Voice Typing**: On-device speech recognition options.
7. **Physical Keyboard**: Hardware keyboard shortcuts and modifiers.
8. **Clipboard & Privacy**: Local clipboard retention, zero-cloud privacy guarantee.
9. **About & Version**: Build provenance, commit SHA, license verification.

### Internal Debug Control Segregation
Internal engineering toggles (e.g. `F2.16`, `G0/G1/G2` geometry selectors, `HapticCandidateV3`, candidate model latency monitors) are strictly banished from end-user settings and retained inside dedicated internal test harnesses (`settings/test-harness`).

---

## 2. Row Geometry & Visual Tokens

Every settings row conforms to standardized Android Material 3 spacing and touch geometry:

| Parameter | Specification | Purpose |
| :--- | :--- | :--- |
| **Row Height** | $56\text{–}64\text{ dp}$ | Standard Material 3 interactive container |
| **Leading Icon** | $24\text{ dp}$ visible | Unified `AerisIcon` glyph with optical scaling |
| **Title Typography** | $16\text{ sp}$, Medium | Primary readable label |
| **Supporting Text** | $12\text{–}14\text{ sp}$, Regular | One-line secondary state description |
| **Trailing Element** | Switch / Value / Chevron | Interactive status affordance |
| **Touch Target** | $\ge 48 \times 48\text{ dp}$ | Mandatory accessibility compliance |
| **Horizontal Margin** | $16\text{ dp}$ | Clean screen edge breathing room |

---

## 3. Color Tokens & Contrast Restraint

Aeris enforces strict visual calm with zero gaming RGB or neon gradients:
- **Screen Background**: Material Theme `background` (`#121312` in dark mode, `#F7F5F0` in light mode).
- **Surface Elevation**: `surfaceVariant` (`#1E201E`) with subtle $0.5\text{dp}$ `outlineSubtle` dividers.
- **Primary Accent**: Aeris Sage (`#748C70` / `#9DB39A`), used purposefully for active toggles, selected radio pills, and brand markers.
- **Typography**: Near-white primary text (`#E2E3DE`, 100% alpha) and soft neutral gray secondary text (`#A8ACA6`, 70% alpha).
- **Grouping Over Borders**: Visual structure is communicated primarily through vertical spacing ($8\text{dp}$, $12\text{dp}$, $16\text{dp}$) and tonal grouping rather than heavy black stroke outlines.
