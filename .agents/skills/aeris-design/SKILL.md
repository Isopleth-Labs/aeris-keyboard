---
name: aeris-design
description: Design principles, review guidelines, token scales, and implementation constraints for the Aeris Android Keyboard and Settings UI.
---

# Aeris Design & Review System

This skill defines the unified design standards, token scales, and quality review checklists for the **Aeris Keyboard** and its **Material 3 Settings App**.

---

## 1. Design DNA & Philosophy

Aeris blends **industrial precision** with **calm fluidity**:
- **Warm Pixel-Like Calm Surface**: Soft, tonal surfaces rather than harsh stark white (`#FFFFFF`) or pure OLED black (`#000000`).
- **Xperia-Inspired Compact Geometry**: Narrower, separated keys with airy gaps and expanded touch capture areas.
- **Restrained Sage Accent (90-8-2 Rule)**: 90% neutral tone, 8% subtle tonal variation, and strictly 2% sage accent (Enter/Action key, subtle active indicators).
- **Anti-Generic Quality**: Clean typography, subtle micro-animations (scale 1.00 ➔ 0.97 on press), no decorative clutter, no heavy drop shadows, no glossy effects.

---

## 2. Hybrid Implementation Stack

```text
Settings & App UI
└── Jetpack Compose + Material 3 Foundation + Aeris Design Tokens
    ├── AerisColors (Warm Light #F7F5F0, Charcoal Dark #202220, Sage #748C70)
    ├── AerisTypography (Pixel-calm clean hierarchy, non-bold key labels)
    ├── AerisShapes (ExtraSmall 8dp, Small 12dp, Medium 16dp, Large 24dp, Full 999dp)
    └── AerisSpacing (2, 4, 8, 12, 16, 20 [screen margin], 24, 32, 40dp)

Keyboard IME Surface
└── Custom Canvas / RenderNode Surface (AerisKeyboardSurface.kt)
    ├── KeyShape: SOFT_RECT with 10dp radius
    ├── Zero Dead Zones (TouchTargetEngine derives effective touch bounds)
    └── Zero Memory Allocation during render passes
```

---

## 3. Design Review Checklists

### A. Taste & Visual Quality Review (from Taste Discipline)
- [ ] **Hierarchy**: Is visual weight concentrated where user focus is needed?
- [ ] **Typography**: Are letter keys thin/regular (~21sp Regular) rather than bold?
- [ ] **Spacing**: Are margins strictly following the Aeris spacing scale (`20dp` screen margin)?
- [ ] **Restraint**: Does sage green appear only on the primary action / indicator?
- [ ] **Motion**: Are animations swift and calm (70-90ms press, 90-120ms release, no spring bounce)?

### B. Accessibility & UX Review (from Apple HIG Discipline)
- [ ] **Contrast**: Does text meet WCAG AA contrast against key surfaces?
- [ ] **Touch Targets**: Does every key provide at least 48x48dp effective touch area?
- [ ] **Zero Dead Zones**: Are gaps between keys fully owned by adjacent touch targets?
- [ ] **Dark Mode**: Is dark mode comfortable and tonal without harsh pure-black contrast?
- [ ] **State Clarity**: Are Normal, Pressed, Shifted, and Caps Locked states immediately distinguishable?

---

## 4. Invariants (Never Break)
1. Do not use iOS visual styling (no Liquid Glass, Cupertino toolbars, or iOS segmented controls).
2. Do not convert the keyboard Canvas renderer into individual Compose Material Buttons.
3. `visualBounds != touchBounds` must always be preserved.
4. `EmergencyLayout` remains the immediate fallback for any layout validation or compile error.
5. `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE` is permanent: Multilingual expansion must never modify or bypass PHONE, NUMBER, or NUMERIC_PASSWORD editor keypad contracts.
6. The transition regression test suite (`EditorSpecificLayoutPrecedenceTest.kt`) must pass 100% after every multilingual change.
7. `AERIS LANGUAGE SOURCE POLICY`: For every language pack, authoritative source must follow `Official Standard > Unicode/CLDR > Licensed Corpus > Physical Inspection`. Key mappings must carry explicit provenance (`STANDARD`, `PLATFORM_ADAPTATION`, `AERIS_EXTENSION`), pinned versions (no "latest"), and validated SPDX licenses (fail closed on UNKNOWN or NC).

