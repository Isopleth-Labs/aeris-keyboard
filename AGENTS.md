# Aeris Agent Operating Guidelines & Design Authority

## 1. Design Hierarchy & Authority

Aeris is an **Android-first, Pixel-calm keyboard and productivity experience**. 
No external guideline, general-purpose UI kit, or secondary design skill may override locked Aeris architectural invariants.

### Priority Order
1. **[02-reference-design-architecture.md](file:///docs/02-reference-design-architecture.md)** (Source of truth for visual identity & character)
2. **[03-architecture-specification.md](file:///docs/03-architecture-specification.md)** (Source of truth for system boundaries & engine contracts)
3. **Aeris Approved Visual Reference & Design Tokens** (Warm `#F7F5F0`, Charcoal `#202220`, Sage `#748C70`, Soft Rect 10dp)
4. **Android Material 3 & M3 Expressive Guidance** (Settings app foundation)
5. **Taste Skill** (Visual quality audit, typography hierarchy, anti-generic review)
6. **Apple HIG Design Skill** (Accessibility, touch target verification, contrast review only)

---

## 2. Role of External Skills & Reviewers

### Taste Skill Scope
- **ALLOWED FOR**:
  - Spacing scale and hierarchy audit
  - Anti-generic UI review for settings, onboarding, and layout editor screens
  - Micro-interaction and typography weight discipline
- **STRICTLY PROHIBITED FOR**:
  - Keyboard architecture or ComposeView/Canvas decisions
  - IME performance decisions
  - Web/GSAP-oriented animation patterns
  - Overriding Material 3 tokens or Aeris palette
  - Mutating approved Aeris key geometry

### Apple Design Skill Scope
- **ALLOWED FOR**:
  - Accessibility & WCAG contrast audit
  - Minimum touch target area verification (48x48dp effective)
  - Dark mode legibility & typography readability review
  - Motion restraint & gesture discoverability
- **STRICTLY PROHIBITED FOR**:
  - Introducing iOS visual language (Liquid Glass, blurred iOS toolbars, Cupertino controls)
  - Overriding Android navigation or Material 3 components
  - Changing Android keyboard behavior or system integration

---

## 3. Strict Prohibitions (Never Violate)

- **NEVER** convert Aeris to an iOS or generic web visual style.
- **NEVER** replace the single unified `AerisKeyboardSurface` Canvas renderer with individual Compose Material Buttons for keys.
- **NEVER** use visible bounds directly as touch targets (`visualBounds != touchBounds` is a permanent invariant).
- **NEVER** introduce fake/deceptive live suggestions before the real prediction engine is implemented.
- **NEVER** bypass `EmergencyLayout` as the pipeline-independent zero-disk-I/O safety fallback.
- **NEVER** allow Prediction, Autocorrect, Grammar, or Personal Learning in `PHONE`, `NUMBER`, or `NUMERIC PASSWORD` sessions (Suggestion rail MUST remain collapsed at 0dp).
- **NEVER** allow language switching, user text layout preferences, or prediction models to override `PHONE` or `NUMBER` editor keypad contracts. `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE` is a permanent invariant.
- **MANDATORY**: `PHONE` / `NUMBER` / `NUMERIC_PASSWORD` behavior is frozen. The transition regression suite (`EditorSpecificLayoutPrecedenceTest.kt`) must pass 100% after every multilingual change.

---

## 4. Aeris Language Source Policy & Provenance Framework (Non-Negotiable)

For every language, script, keyboard layout, lexicon, transliteration rule, normalization rule, and language model:
- **DO NOT invent data.**
- **DO NOT copy random websites, Reddit, or blog posts.**
- **DO NOT copy screenshots as authoritative mappings.**
- **DO NOT silently merge different keyboard standards.**

### Domain-Specific Authority Hierarchy
1. **Keyboard Layout / Mapping**:
   - **Indian Languages**: BIS IS 16350:2016 Enhanced InScript ➔ MeitY TDIL ➔ C-DAC GIST ➔ CLDR keyboard data where applicable ➔ Aeris adaptation.
2. **Unicode Character Repertoire / Normalization / Segmentation**:
   - **Unicode Standard / UCD / UAX** is authoritative (Baseline: Unicode 17.0+).
3. **Locale Identifiers / BCP-47 / Language Tags**:
   - **Unicode CLDR + BCP-47 standards** (Baseline: CLDR 48.2+).
4. **Lexicon / Frequency / Language Model Data**:
   - **Licensed research corpora**: AI4Bharat IndicCorp v2 (CC0) where coverage fits. Old IndicCorp v1 (CC-BY-NC 4.0) is strictly prohibited for commercial distribution.
5. **Transliteration**:
   - **Unicode CLDR transforms** where available ➔ **AI4Bharat IndicXlit** (MIT) or explicitly licensed sources.
6. **Physical Gboard / C-DAC Inspection**:
   - **UX and behavioral reference only**. Never use as provenance for normative mapping data.

### Provenance Classification
Every individual keyboard mapping entry must carry explicit provenance:
- `STANDARD`: Exactly sourced from official standard (e.g. BIS IS 16350:2016 / TDIL).
- `PLATFORM_ADAPTATION`: Same semantic mapping adapted for mobile geometry (e.g. 11-column grid).
- `AERIS_EXTENSION`: Long-press, shortcut, convenience feature, or custom behavior added by Aeris. Never label an Aeris extension as official InScript.

### Pre-Implementation Language Pack Checklist
A language pack may not reach `RELEASE_READY` unless:
1. Researched authoritative sources & pinned source revisions.
2. Verified licenses (SPDX allowed: CC0-1.0, MIT, Apache-2.0, BSD; fail closed on UNKNOWN or NC).
3. Pinned exact `unicodeVersion` and `cldrVersion` (no "latest").
4. Built mapping traceability with `STANDARD`, `PLATFORM_ADAPTATION`, `AERIS_EXTENSION` provenance tags.
5. Implemented layout layers, runtime `LanguagePackManifest`, and build-time `LanguageSourceManifest`.
6. Verified physical mobile behavior against Gboard/C-DAC references.
7. Passed 100% Unicode correctness tests & incremental backspace decomposition.
8. Passed 100% `EditorSpecificLayoutPrecedenceTest.kt` regression suite.

