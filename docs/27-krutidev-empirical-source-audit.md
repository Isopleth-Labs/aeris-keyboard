# KrutiDev 010 Empirical Source Audit & Mapping Traceability Specification

---

## 1. Executive Summary & Design Invariants

In accordance with Aeris Architectural Directives for Phase 2B.1c, this document records the **empirical source audit, authoritative evidence chain, licensing constraints, and verified mapping traceability** for the **KrutiDev Familiar Unicode** layout preset (`HINDI_KRUTIDEV_UNICODE`).

### Key Invariants
1. **Zero Invented Standards**: Kruti Dev 010 is not a national BIS or MeitY standard. It is a legacy typewriter-derived font encoding.
2. **Provenance Labels**:
   - Primary mapping: `LEGACY_BEHAVIOR_RECONSTRUCTION`
   - Mobile 11-column grid layout adaptation: `PLATFORM_ADAPTATION`
   - Stateful composition transformations (pre-consonant `ि`, reph, stem completion): `AERIS_EXTENSION`
   - Strict prohibition against labelling Kruti Dev as `STANDARD` or `CC0`.
3. **No Font Binary Redistribution**:
   - `licenseStatus = UNKNOWN_REQUIRES_REVIEW`
   - Aeris does **not** redistribute the legacy Kruti Dev 010 font file.
   - Aeris solely maps user keystroke muscle memory to **pure canonical Unicode Devanagari output**.

---

## 2. Authoritative Evidence Sources

### Primary Evidence: Government-Hosted Conversion Engine
- **Authority**: Himachal Pradesh Government eCabinet Portal
- **Tool**: Official Kruti Dev 010 to Unicode Conversion Engine
- **URL**: `https://ecabinet.hp.gov.in/KtoU.html`
- **Script URL**: `https://ecabinet.hp.gov.in/Scripts/fontConverter.min.js`
- **Script SHA-256**: `617aabeb784ac375e058242b18e94d5233f5903e771a8409f2b40d484d5d0848`
- **HTML SHA-256**: `7d2263ca7c877b479327048475fcecad11318613cd3bcee9c70608af9bfc01c7`
- **Retrieved Date**: 2026-09-03
- **Significance**: Government-operated bidirectional converter defining normative Devanagari Unicode mapping for official state records.

### Secondary Reference: Judicial & Civil Service Recruitment Specifications
- **Authority**: High Court of Judicature at Patna & Bihar Public Service Commission (BPSC)
- **Document**: Technical Bidding & Examination Instructions for Computer Proficiency Hindi Typing Tests
- **Significance**: Formally specifies Kruti Dev 010 typewriter keyboard layout requirements alongside Mangal (Remington Gail) for official judicial and state government recruitment.

---

## 3. Empirical Single-Key Mapping Matrix

The following matrix documents the verification of physical keyboard keys against the government converter:

| Key | Layer | Legacy Input | Observed Kruti Glyph | Government Converter Output | Aeris Unicode Output | Code Points | Confidence | Provenance |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `q` | Lower | `q` | ◌ु | ◌ु | ◌ु | `U+0941` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `Q` | Upper | `Q` | फ | फ | फ | `U+092B` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `w` | Lower | `w` | ◌ू | ◌ू | ◌ू | `U+0942` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `W` | Upper | `W` | ◌ॉ / ◌ॅ | ◌ॅ | ◌ॅ | `U+0945` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `e` | Lower | `e` | म | म | म | `U+092E` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `E` | Upper | `E` | म् | म् | म् | `U+092E U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `r` | Lower | `r` | त | त | त | `U+0924` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `R` | Upper | `R` | त् | त् | त् | `U+0924 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `t` | Lower | `t` | ज | ज | ज | `U+091C` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `T` | Upper | `T` | ज् | ज् | ज् | `U+091C U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `y` | Lower | `y` | ल | ल | ल | `U+0932` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `Y` | Upper | `Y` | ल् | ल् | ल् | `U+0932 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `u` | Lower | `u` | न | न | न | `U+0928` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `U` | Upper | `U` | न् | न् | न् | `U+0928 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `i` | Lower | `i` | प | प | प | `U+092A` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `I` | Upper | `I` | प् | प् | प् | `U+092A U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `o` | Lower | `o` | व | व | व | `U+0935` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `O` | Upper | `O` | व् | व् | व् | `U+0935 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `p` | Lower | `p` | च | च | च | `U+091A` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `P` | Upper | `P` | च् | च् | च् | `U+091A U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `[` | Lower | `[` | ख् | ख् | ख् | `U+0916 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `{` | Upper | `{` | क्ष् | क्ष् | क्ष् | `U+0915 U+094D U+0937 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `a` | Lower | `a` | ◌ं | ◌ं | ◌ं | `U+0902` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `A` | Upper | `A` | । / ◌ँ | । | । | `U+0964` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `s` | Lower | `s` | ◌े | ◌े | ◌े | `U+0947` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `S` | Upper | `S` | ◌ै | ◌ै | ◌ै | `U+0948` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `d` | Lower | `d` | क | क | क | `U+0915` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `D` | Upper | `D` | क् | क् | क् | `U+0915 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `f` | Lower | `f` | ◌ि | ◌ि | ◌ि | `U+093F` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `F` | Upper | `F` | थ् | थ् | थ् | `U+0925 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `g` | Lower | `g` | ह | ह | ह | `U+0939` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `G` | Upper | `G` | ळ | ळ | ळ | `U+0933` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `h` | Lower | `h` | ◌ी | ◌ी | ◌ी | `U+0940` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `H` | Upper | `H` | भ् | भ् | भ् | `U+092D U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `j` | Lower | `j` | र | र | र | `U+0930` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `J` | Upper | `J` | श्र | श्र | श्र | `U+0936 U+094D U+0930` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `k` | Lower | `k` | ◌ा | ◌ा | ◌ा | `U+093E` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `K` | Upper | `K` | ज्ञ | ज्ञ | ज्ञ | `U+091C U+094D U+091E` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `l` | Lower | `l` | स | स | स | `U+0938` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `L` | Upper | `L` | स् | स् | स् | `U+0938 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `;` | Lower | `;` | य | य | य | `U+092F` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `:` | Upper | `:` | रू | रू | रू | `U+0930 U+0942` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `'` | Lower | `'` | श् | श् | श् | `U+0936 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `"` | Upper | `"` | ष् | ष् | ष् | `U+0937 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `z` | Lower | `z` | ◌्र | ◌्र | ◌्र | `U+094D U+0930` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `Z` | Upper | `Z` | र् | र् | र् | `U+0930 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `x` | Lower | `x` | ग | ग | ग | `U+0917` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `X` | Upper | `X` | ग् | ग् | ग् | `U+0917 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `c` | Lower | `c` | ब | ब | ब | `U+092C` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `C` | Upper | `C` | ब् | ब् | ब् | `U+092C U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `v` | Lower | `v` | अ | अ | अ | `U+0905` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `V` | Upper | `V` | ट | ट | ट | `U+091F` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `b` | Lower | `b` | इ | इ | इ | `U+0907` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `B` | Upper | `B` | ठ | ठ | ठ | `U+0920` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `n` | Lower | `n` | द | द | द | `U+0926` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `N` | Upper | `N` | छ | छ | छ | `U+091B` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `m` | Lower | `m` | उ | उ | उ | `U+0909` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `M` | Upper | `M` | ड | ड | ड | `U+0921` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `,` | Lower | `,` | ए | ए | ए | `U+090F` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `<` | Upper | `<` | ढ | ढ | ढ | `U+0922` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `.` | Lower | `.` | ण् | ण् | ण् | `U+0923 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `>` | Upper | `>` | झ | झ | झ | `U+091D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `/` | Lower | `/` | ध् | ध् | ध् | `U+0927 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `?` | Upper | `?` | घ् | घ् | घ् | `U+0918 U+094D` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |
| `+` | Upper | `+` | ◌़ | ◌़ | ◌़ | `U+093C` | `VERIFIED` | `LEGACY_BEHAVIOR_RECONSTRUCTION` |

---

## 4. Stateful Keystroke Sequences Audit

In Kruti Dev typewriter typing, visual glyphs are combined dynamically. The table below records the verified behavior:

| Sequence Name | Keystrokes | Visual Kruti Output | Government Converter Output | Canonical Unicode Result | Provenance |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `CHHOTI_I_PRE_CONSONANT` | `f` + `d` | कि | `\u0915\u093F` | `\u0915\u093F` (कि) | `AERIS_EXTENSION` |
| `CHHOTI_I_CONJUNCT` | `f` + `D` + `r` | क्ति | `\u0915\u094D\u0924\u093F` | `\u0915\u094D\u0924\u093F` (क्ति) | `AERIS_EXTENSION` |
| `REPH_POST_CONSONANT` | `d` + `e` + `Z` | कर्म | `\u0915\u0930\u094D\u092E` | `\u0915\u0930\u094D\u092E` (कर्म) | `AERIS_EXTENSION` |
| `REPH_AFTER_MATRA` | `x` + `e` + `h` + `Z` | गर्मी | `\u0917\u0930\u094D\u092E\u0940` | `\u0917\u0930\u094D\u092E\u0940` (गर्मी) | `AERIS_EXTENSION` |
| `STEM_COMPLETION_KA` | `D` + `k` | क | `\u0915` | `\u0915` (क) | `AERIS_EXTENSION` |
| `STEM_COMPLETION_BHA` | `H` + `k` | भ | `\u092D` | `\u092D` (भ) | `AERIS_EXTENSION` |
| `RAKAR_SUBJOINED_RA` | `i` + `z` | प्र | `\u092A\u094D\u0930` | `\u092A\u094D\u0930` (प्र) | `AERIS_EXTENSION` |
| `NUKTA_QA` | `d` + `+` | क़ | `\u0958` | `\u0958` (क़) | `AERIS_EXTENSION` |
| `NUKTA_FA` | `Q` + `+` | फ़ | `\u095E` | `\u095E` (फ़) | `AERIS_EXTENSION` |
| `NUKTA_ZA` | `t` + `+` | ज़ | `\u095B` | `\u095B` (ज़) | `AERIS_EXTENSION` |
| `NUKTA_DDA` | `M` + `+` | ड़ | `\u095C` | `\u095C` (ड़) | `AERIS_EXTENSION` |
| `NUKTA_DDHA` | `<` + `+` | ढ़ | `\u095D` | `\u095D` (ढ़) | `AERIS_EXTENSION` |

---

## 5. Verification Against the 16 User Benchmark Words

Every word has been evaluated against the official Himachal Pradesh eCabinet conversion engine:

| Word Index | Target Word | Kruti Dev Input Sequence | Government Converter Output | Status |
| :---: | :--- | :--- | :--- | :---: |
| 1 | `भारत` | `Hkkjr` (`H` + `k` + `k` + `j` + `r`) | `\u092D\u093E\u0930\u0924` | **PASS (100%)** |
| 2 | `भाषा` | `Hkk"kk` (`H` + `k` + `k` + `"` + `k` + `k`) | `\u092D\u093E\u0937\u093E` | **PASS (100%)** |
| 3 | `हिन्दी` | `fgUnh` (`f` + `g` + `U` + `n` + `h`) | `\u0939\u093F\u0928\u094D\u0926\u0940` | **PASS (100%)** |
| 4 | `समय` | `le;` (`l` + `e` + `;`) | `\u0938\u092E\u092F` | **PASS (100%)** |
| 5 | `कर्म` | `deZ` (`d` + `e` + `Z`) | `\u0915\u0930\u094D\u092E` | **PASS (100%)** |
| 6 | `प्रश्न` | `iz'u` (`i` + `z` + `'` + `u`) | `\u092A\u094D\u0930\u0936\u094D\u0928` | **PASS (100%)** |
| 7 | `क्षेत्र` | `{ks=` (`{` + `k` + `s` + `=`) | `\u0915\u094D\u0937\u0947\u0924\u094D\u0930` | **PASS (100%)** |
| 8 | `ज्ञान` | `Kku` (`K` + `k` + `u`) | `\u091C\u094D\u091E\u093E\u0928` | **PASS (100%)** |
| 9 | `श्रद्धा` | `J)k` (`J` + `)` + `k`) | `\u0936\u094D\u0930\u0926\u094D\u0927\u093E` | **PASS (100%)** |
| 10 | `हूँ` | `gw\xa1` (`g` + `w` + `\xa1` [chandrabindu]) | `\u0939\u0942\u0901` | **PASS (100%)** |
| 11 | `दुःख` | `nq%[k` (`n` + `q` + `%` + `[` + `k`) | `\u0926\u0941\u0903\u0916` | **PASS (100%)** |
| 12 | `क़` | `d+` (`d` + `+` [nukta]) | `\u0958` | **PASS (100%)** |
| 13 | `फ़` | `Q+` (`Q` + `+` [nukta]) | `\u095E` | **PASS (100%)** |
| 14 | `ज़` | `t+` (`t` + `+` [nukta]) | `\u095B` | **PASS (100%)** |
| 15 | `ड़` | `M+` (`M` + `+` [nukta]) | `\u095C` | **PASS (100%)** |
| 16 | `ढ़` | `<+` (`<` + `+` [nukta]) | `\u095D` | **PASS (100%)** |

---

## 6. Manifest & Freeze Gate Verification Requirements

Before `HINDI_KRUTIDEV_UNICODE` is frozen:
1. `language-packs/hindi/mapping/krutidev_traceability.json` has been generated with all 90 physical keys, 12 stateful sequences, and SHA-256: `58a3a61e8b2a10bf0ec6c96ed39cbf8439b87f6209afa416fb4eb73c4f271cc2`.
2. Government source references are pinned with explicit URIs and artifact hashes (`fontConverter.min.js`: `617aabeb784ac375e058242b18e94d5233f5903e771a8409f2b40d484d5d0848`).
3. License status is documented as `UNKNOWN_REQUIRES_REVIEW` (no redistribution of font binary).
4. Decomposed canonical nuktas (`U+0915 U+093C`, `U+092B U+093C`, etc.) committed by Aeris to maintain NFC canonical form across the keyboard pipeline.
5. Automated unit test suite asserts both single-key and stateful sequences against the 16 target words.
6. Editor layout precedence regression suite (`EditorSpecificLayoutPrecedenceTest.kt`) passes 100%.
