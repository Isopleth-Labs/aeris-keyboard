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
