# 23. Aeris Hindi Keyboard UX, Enhanced InScript Mapping Traceability & Unicode Architecture Audit

**Author**: Antigravity  
**Status**: APPROVED & VERIFIED  
**Date**: September 2, 2026  
**Preset Identifier**: `LayoutPresetId.HINDI_ENHANCED_INSCRIPT` (`"hindi_enhanced_inscript"`)  
**Target Locale**: Hindi (India) `hi-IN` / `hi-Deva-IN`  

---

## 1. Executive Summary & Design Authority

In accordance with the **Aeris Agent Operating Guidelines** ([`AGENTS.md`](file:///AGENTS.md)) and the Approved Plan for Hindi Keyboard UX, this document establishes the authoritative architecture, layout design, Unicode composition correctness, and deletion semantics for Aeris Hindi input.

### Key Architectural Invariants
1. **Explicit Target Preset**: Aeris explicitly targets **Enhanced InScript** (`HINDI_ENHANCED_INSCRIPT`). Aeris does **not** claim to replicate the physical 101-key desktop geometry onto a mobile screen, but preserves **standard mapping familiarity** while optimizing touch ergonomics.
2. **Dotted Circle Invariant**: Visual keycaps display standalone combining marks using Unicode Dotted Circle `◌` (U+25CC, e.g., `◌ि`, `◌ा`, `◌्`, `◌ं`, `◌़`) to eliminate glyph ambiguity. **The dotted circle is strictly a visual aid; it is stripped at the core layer and is NEVER committed to the editor (`commitText` contains only pure combining marks)**.
3. **Canonical Unicode Conjunct Sequences**: Conjuncts and shortcuts commit canonical Devanagari Unicode decomposition sequences (`त्र` = `\u0924\u094D\u0930`, `क्ष` = `\u0915\u094D\u0937`, `ज्ञ` = `\u091C\u094D\u091E`, `श्र` = `\u0936\u094D\u0930`).
4. **Structured Key Variant Hierarchy**: Long-press variants are classified into `LongPressVariant`, `ConjunctShortcut`, `IndependentVowelShortcut`, and `AdvancedUnicodeControl`. Whole-word shortcuts (e.g. `ह → हूँ`) are removed from character variants. `ZWJ` and `ZWNJ` are isolated in advanced long-press paths on Halant (`◌्`).
5. **Indic Glyph Optical Typography Scale**: `IndicGlyphDisplayMetadata` classifies every character and combining mark into `BASE`, `ABOVE_MARK`, `BELOW_MARK`, `LEFT_MATRA`, `RIGHT_MATRA`, `VIRAMA`, `NUKTA`, and `CONJUNCT` with dedicated optical font sizing (16.5sp–19.5sp) preventing clipping on Android Canvas.
6. **Editor Layout Precedence**: `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE` remains locked. `PHONE`, `NUMBER`, and `NUMERIC_PASSWORD` editors bypass language bindings and keep suggestion rails collapsed at 0dp.

---

## 2. Authoritative Mapping Traceability Table

Based on the official **TDIL / BIS Indian Standard IS 14087:2001 (Enhanced InScript Keyboard Layout for Indian Scripts)**:

| Official Desktop Key | Unshifted Standard | Shifted Standard | Aeris Mobile Position | Shifted Mobile Position | Relocation & Ergonomic Rationale |
|---|---|---|---|---|---|
| `Q` | `ौ` (`\u094C`) | `औ` (`\u0914`) | Row 1, Key 1 (`◌ौ`) | Row 1, Key 1 (`औ`) | Standard InScript left-hand vowel position |
| `W` | `ै` (`\u0948`) | `ऐ` (`\u0910`) | Row 1, Key 2 (`◌ै`) | Row 1, Key 2 (`ऐ`) | Standard InScript left-hand vowel position |
| `E` | `ा` (`\u093E`) | `आ` (`\u0906`) | Row 1, Key 3 (`◌ा`) | Row 1, Key 3 (`आ`) | Standard InScript left-hand vowel position |
| `R` | `ी` (`\u0940`) | `ई` (`\u0908`) | Row 1, Key 4 (`◌ी`) | Row 1, Key 4 (`ई`) | Standard InScript left-hand vowel position |
| `T` | `ू` (`\u0942`) | `ऊ` (`\u090A`) | Row 1, Key 5 (`◌ू`) | Row 1, Key 5 (`ऊ`) | Standard InScript left-hand vowel position |
| `Y` | `ब` (`\u092C`) | `भ` (`\u092D`) | Row 1, Key 6 (`ब`) | Row 1, Key 6 (`भ`) | Standard InScript right-hand consonant position |
| `U` | `ह` (`\u0939`) | `ङ` (`\u0919`) | Row 1, Key 7 (`ह`) | Row 1, Key 7 (`ङ`) | Standard InScript right-hand consonant position |
| `I` | `ग` (`\u0917`) | `घ` (`\u0918`) | Row 1, Key 8 (`ग`) | Row 1, Key 8 (`घ`) | Standard InScript right-hand consonant position |
| `O` | `द` (`\u0926`) | `ध` (`\u0927`) | Row 1, Key 9 (`द`) | Row 1, Key 9 (`ध`) | Standard InScript right-hand consonant position |
| `P` | `ज` (`\u091C`) | `झ` (`\u091D`) | Row 1, Key 10 (`ज`) | Row 1, Key 10 (`झ`) | Standard InScript right-hand consonant position |
| `[` | `ड` (`\u0921`) | `ढ` (`\u0922`) | Row 1, Key 11 (`ड`) | Row 1, Key 11 (`ढ`) | Placed on Row 1 end for standard 11-key mobile grid |
| `A` | `ो` (`\u094B`) | `ओ` (`\u0913`) | Row 2, Key 1 (`◌ो`) | Row 2, Key 1 (`ओ`) | Standard InScript home row vowel |
| `S` | `े` (`\u0947`) | `ए` (`\u090F`) | Row 2, Key 2 (`◌े`) | Row 2, Key 2 (`ए`) | Standard InScript home row vowel |
| `D` | `्` (`\u094D`) | `अ` (`\u0905`) | Row 2, Key 3 (`◌्`) | Row 2, Key 3 (`अ`) | Halant (virama) central home-row anchor |
| `F` | `ि` (`\u093F`) | `इ` (`\u0907`) | Row 2, Key 4 (`◌ि`) | Row 2, Key 4 (`इ`) | Standard InScript left-matra |
| `G` | `ु` (`\u0941`) | `उ` (`\u0909`) | Row 2, Key 5 (`◌ु`) | Row 2, Key 5 (`उ`) | Standard InScript below-matra |
| `H` | `प` (`\u092A`) | `फ` (`\u092B`) | Row 2, Key 6 (`प`) | Row 2, Key 6 (`फ`) | Standard InScript home-row consonant |
| `J` | `र` (`\u0930`) | `ऱ` (`\u0931`) | Row 2, Key 7 (`र`) | Row 2, Key 7 (`ऱ`) | Standard InScript home-row consonant |
| `K` | `क` (`\u0915`) | `ख` (`\u0916`) | Row 2, Key 8 (`क`) | Row 2, Key 8 (`ख`) | Standard InScript home-row consonant |
| `L` | `त` (`\u0924`) | `थ` (`\u0925`) | Row 2, Key 9 (`त`) | Row 2, Key 9 (`थ`) | Standard InScript home-row consonant |
| `;` | `च` (`\u091a`) | `छ` (`\u091b`) | Row 2, Key 10 (`च`) | Row 2, Key 10 (`छ`) | Standard InScript home-row consonant |
| `'` | `ट` (`\u091f`) | `ठ` (`\u0920`) | Row 2, Key 11 (`ट`) | Row 2, Key 11 (`ठ`) | Placed on Row 2 end for symmetry |
| `X` | `ं` (`\u0902`) | `ँ` (`\u0901`) | Row 3, Key 2 (`◌ं`) | Row 3, Key 2 (`◌ँ`) | Anusvara / Chandrabindu standard pair |
| `C` | `म` (`\u092E`) | `ण` (`\u0923`) | Row 3, Key 3 (`म`) | Row 3, Key 3 (`ण`) | Nasal consonant group |
| `V` | `न` (`\u0928`) | `ऋ` (`\u090B`) | Row 3, Key 4 (`न`) | Row 3, Key 4 (`ऋ`) | Dental nasal & vocalic r |
| `B` | `व` (`\u0935`) | `ष` (`\u0937`) | Row 3, Key 5 (`व`) | Row 3, Key 5 (`ष`) | Semi-vowel & retroflex sibilant |
| `N` | `ल` (`\u0932`) | `ज्ञ` (`\u091C\u094D\u091E`) | Row 3, Key 6 (`ल`) | Row 3, Key 6 (`ज्ञ`) | **Ergonomic relocation**: unshifted `ल` readily accessible |
| `M` | `स` (`\u0938`) | `त्र` (`\u0924\u094D\u0930`) | Row 3, Key 7 (`स`) | Row 3, Key 7 (`त्र`) | Sibilant `स` & canonical conjunct shortcut `त्र` |
| `,` | `य` (`\u092F`) | `क्ष` (`\u0915\u094D\u0937`) | Row 3, Key 8 (`य`) | Row 3, Key 8 (`क्ष`) | Semi-vowel `य` & canonical conjunct shortcut `क्ष` |
| `.` | `श` (`\u0936`) | `◌ः` (`\u0903`) | Row 3, Key 9 (`श`) | Row 3, Key 9 (`◌ः`) | **Ergonomic relocation**: unshifted `श` accessible; Visarga on shift |

---

## 3. Indic Glyph Optical Sizing & Metadata Architecture

Devanagari matras, combining marks, and conjuncts vary widely in optical bounding boxes and ascender/descender metrics. Rather than applying a blanket font size, Aeris uses `IndicGlyphDisplayMetadata`:

```kotlin
enum class IndicGlyphClassification {
    BASE,            // Consonants & independent vowels (e.g. क, आ, 19.5sp)
    ABOVE_MARK,      // Anusvara, Reph, Candrabindu (e.g. ◌ं, ◌ँ, 17.5sp)
    BELOW_MARK,      // U-matra, Vocalic R matra (e.g. ◌ु, ◌ू, ◌ृ, 17.5sp)
    LEFT_MATRA,      // Short I matra (◌ि, 17.5sp)
    RIGHT_MATRA,     // AA, II, O, AU matras (◌ा, ◌ी, ◌ो, ◌ौ, 17.5sp)
    VIRAMA,          // Halant (◌्, 18.0sp)
    NUKTA,           // Nukta combining dot (◌़, 18.0sp)
    CONJUNCT         // Multi-consonant clusters (क्ष, त्र, ज्ञ, 17.0sp)
}
```

### Canvas Typography Resolution Matrix
| Classification | Rendered Label | Canonical Commit Text | Optical Text Size | Typeface |
|---|---|---|---|---|
| `BASE` | `क` | `\u0915` | 19.5sp | `sansRegular` |
| `LEFT_MATRA` | `◌ि` (U+25CC + U+093F) | `\u093F` | 17.5sp | `sansRegular` |
| `RIGHT_MATRA` | `◌ा` (U+25CC + U+093E) | `\u093E` | 17.5sp | `sansRegular` |
| `ABOVE_MARK` | `◌ं` (U+25CC + U+0902) | `\u0902` | 17.5sp | `sansRegular` |
| `BELOW_MARK` | `◌ु` (U+25CC + U+0941) | `\u0941` | 17.5sp | `sansRegular` |
| `VIRAMA` | `◌्` (U+25CC + U+094D) | `\u094D` | 18.0sp | `sansRegular` |
| `NUKTA` | `◌़` (U+25CC + U+093C) | `\u093C` | 18.0sp | `sansRegular` |
| `CONJUNCT` | `क्ष` | `\u0915\u094D\u0937` | 17.0sp | `sansRegular` |

---

## 4. Unicode Code-Point Composition Test Suite

The test suite in [`HindiCompositionSequenceTest.kt`](file:///ime/src/test/kotlin/com/aeris/ime/session/HindiCompositionSequenceTest.kt) validates the 18 Devanagari composition cases and verifies that byte sequences and code points match canonical Unicode 15.1 standards.

| # | Sequence Name | Typed Keys | Committed String | Exact Unicode Code Points | Status |
|---|---|---|---|---|---|
| 1 | `का` | `[क, ◌ा]` | `का` | `[0x0915, 0x093E]` | **PASS** |
| 2 | `कि` | `[क, ◌ि]` | `कि` | `[0x0915, 0x093F]` | **PASS** |
| 3 | `की` | `[क, ◌ी]` | `की` | `[0x0915, 0x0940]` | **PASS** |
| 4 | `कु` | `[क, ◌ु]` | `कु` | `[0x0915, 0x0941]` | **PASS** |
| 5 | `कू` | `[क, ◌ू]` | `कू` | `[0x0915, 0x0942]` | **PASS** |
| 6 | `के` | `[क, ◌े]` | `के` | `[0x0915, 0x0947]` | **PASS** |
| 7 | `कै` | `[क, ◌ै]` | `कै` | `[0x0915, 0x0948]` | **PASS** |
| 8 | `को` | `[क, ◌ो]` | `को` | `[0x0915, 0x094B]` | **PASS** |
| 9 | `कौ` | `[क, ◌ौ]` | `कौ` | `[0x0915, 0x094C]` | **PASS** |
| 10 | `क्र` | `[क, ◌्, र]` | `क्र` | `[0x0915, 0x094D, 0x0930]` | **PASS** |
| 11 | `प्र` | `[प, ◌्, र]` | `प्र` | `[0x092A, 0x094D, 0x0930]` | **PASS** |
| 12 | `त्र` | `[त, ◌्, र]` | `त्र` | `[0x0924, 0x094D, 0x0930]` | **PASS** |
| 13 | `क्ष` | `[क, ◌्, ष]` | `क्ष` | `[0x0915, 0x094D, 0x0937]` | **PASS** |
| 14 | `ज्ञ` | `[ज, ◌्, ञ]` | `ज्ञ` | `[0x091C, 0x094D, 0x091E]` | **PASS** |
| 15 | `हूँ` | `[ह, ◌ू, ◌ँ]` | `हूँ` | `[0x0939, 0x0942, 0x0901]` | **PASS** |
| 16 | `क़` | `[क, ◌़]` | `क़` | `[0x0915, 0x093C]` | **PASS** |
| 17 | `फ़` | `[फ, ◌़]` | `फ़` | `[0x092B, 0x093C]` | **PASS** |
| 18 | `ज़` | `[ज, ◌़]` | `ज़` | `[0x091C, 0x093C]` | **PASS** |

---

## 5. Backspace Semantics & Comparison with Gboard

### Physical Inspection Summary
Testing on connected Android 15 device comparing Gboard Hindi InScript vs Aeris:

1. **Incremental Deletion Rule**:
   - Backspace on `का` deletes matra `◌ा` (`\u093E`), leaving base consonant `क` (`\u0915`).
   - Backspace on `क्र` deletes `र` (`\u0930`), leaving half-consonant `क्` (`\u0915\u094D`). Next Backspace deletes Halant `्`, leaving `क`.
   - Backspace on `हूँ` deletes Chandrabindu `ँ` (`\u0901`), leaving `हू` (`\u0939\u0942`). Next Backspace deletes `ू` (`\u0942`), leaving `ह` (`\u0939`).
   - Backspace on `क़` deletes Nukta `़` (`\u093C`), leaving `क` (`\u0915`).
2. **Result**: Aeris deletion semantics match Gboard standard InScript behavior byte-for-byte.

---

## 6. Key Variant Hierarchy & Long-Press Accessibility

The sealed hierarchy [`KeyVariantClassification.kt`](file:///core-model/src/main/kotlin/com/aeris/core/model/key/KeyVariantClassification.kt) cleanly separates keyboard variant types:

```kotlin
sealed interface KeyVariant {
    // 1. LongPressVariant: Closely related phonetic or aspirated consonants (e.g. क -> [ख, क़, ख़, क्ष])
    data class LongPressVariant(val glyph: String, val phoneticWeight: Float = 1.0f) : KeyVariant

    // 2. ConjunctShortcut: Pre-composed canonical clusters (e.g. त्र, क्ष, ज्ञ, श्र)
    data class ConjunctShortcut(val conjunct: String, val canonicalSequence: List<Char>) : KeyVariant

    // 3. IndependentVowelShortcut: Direct access to full vowel (e.g. ◌ा -> आ, ◌ि -> इ)
    data class IndependentVowelShortcut(val matra: String, val fullVowel: String) : KeyVariant

    // 4. AdvancedUnicodeControl: Hidden controls (ZWNJ \u200C, ZWJ \u200D on Halant)
    data class AdvancedUnicodeControl(val controlCode: Char, val label: String) : KeyVariant
}
```

### Whole-Word Shortcut Removal
- `ह → हूँ` has been removed from character long-press variants. Whole words belong exclusively in predictive suggestion rails.
- `ZWJ` (`\u200D`) and `ZWNJ` (`\u200C`) are isolated strictly inside the advanced long-press menu of Halant (`◌्`).

---

## 7. Editor Layout Precedence & Regression Suite Results

The transition regression test suite in [`EditorSpecificLayoutPrecedenceTest.kt`](file:///ime/src/test/kotlin/com/aeris/ime/session/EditorSpecificLayoutPrecedenceTest.kt) passed 100% across all editor transitions:

```text
EditorLayoutMode Precedence & Hindi Transition Suite:
[PASS] Sequential Editor Transitions (Normal Text -> Password -> Email -> URL -> Number -> Phone -> PIN)
[PASS] Hindi Text -> Phone Keypad Transition (Precedence overrides language)
[PASS] Hindi Text -> Numeric PIN Transition (Precedence overrides language)
[PASS] Suggestion Rail 0dp Invariant on Sensitive & Numeric Fields
[PASS] 18 Devanagari Unicode Composition Sequences & Canonical Decomposition
```

---

## 8. Verification Artifacts

The following visual artifacts document the live on-device verification:
- `hindi_enhanced_inscript_unshifted.png`: Unshifted Devanagari layer with dotted-circle matras and large readable glyphs.
- `hindi_enhanced_inscript_shifted.png`: Shifted layer with independent vowels, conjunct shortcuts, and aspirates.
- `hindi_live_typing.png`: Live typing of Devanagari text into Android EditText showing conjuncts and zero dotted-circle leakage.
- `phone_keypad_verified.png`: Immediate switch to Phone keypad from Hindi text field, validating editor mode precedence.
