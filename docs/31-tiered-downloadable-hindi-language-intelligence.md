# Tiered Downloadable Hindi Language Intelligence Architecture

## 1. Architectural Philosophy & Non-Finite Vocabulary Invariant

A fundamental tenet of Indian language engineering is that **Hindi does not possess a finite, closed vocabulary**. 

In daily communication, contemporary Hindi continuously evolves through:
- Productive Sanskrit prefixation/suffixation and *sandhi/samasa* (compounds).
- Productive Perso-Arabic affixation and loan translations.
- Ongoing English and international technical borrowings.
- Extensive dialectal, regional, and colloquial inflections.
- Dynamic named entities (e.g. personalities, geopolitical entities, institutions).

Therefore, **a static wordlist—no matter how large—can never eliminate out-of-vocabulary (OOV) tokens**. 

In the Aeris architecture:
1. **The Subword Neural Transformer** remains permanently responsible for generating, inflecting, and transliterating novel, unseen, or long-tail vocabulary.
2. **The Tiered Native Dictionaries** exist to provide high-precision lexical validation, frequency ranking, multi-token completion, morphological decompounding, and domain-specific vocabulary enhancement.

---

## 2. Six-Tier Hindi Language Intelligence Hierarchy

```
┌─────────────────────────────────────────────────────────────┐
│ LEVEL 5: COMPREHENSIVE HINDI (>= 1M validated wordforms)    │
│ Maximum writing coverage, rare idioms, spelling variants    │
├─────────────────────────────────────────────────────────────┤
│ LEVEL 4: LITERARY & CLASSICAL (Specialist resources)        │
│ Poetry, classical prose, Sanskrit-heavy & Urdu-heavy forms  │
├─────────────────────────────────────────────────────────────┤
│ LEVEL 3: PROFESSIONAL HINDI (500K - 700K+ wordforms)        │
│ 10 Domains: Law, Medicine, Science, Finance, Tech, etc.     │
├─────────────────────────────────────────────────────────────┤
│ LEVEL 2: ADVANCED HINDI (300K - 400K+ wordforms)            │
│ Formal Hindi, extended morphology, deeper frequency data   │
├─────────────────────────────────────────────────────────────┤
│ LEVEL 1: ENHANCED HINDI (>= 150K validated wordforms)       │
│ General vocabulary, common inflections, loanwords           │
├─────────────────────────────────────────────────────────────┤
│ CORE HINDI (INCLUDED IN BASE APK — ZERO DOWNLOAD REQUIRED)  │
│ ~50K Roman mappings + essential core native vocabulary      │
└─────────────────────────────────────────────────────────────┘
```

### B1. Core Hindi (Bundled / Base Installation)
- **Included In Base APK**: Yes (Zero download required).
- **Scale**: ~50K Roman$\rightarrow$Hindi validated mappings + small essential native Hindi core vocabulary (~2,000–5,000 top words).
- **Engine Capabilities**: Subword neural student model, Akshara zero-disk fallback, essential unigram frequencies, and core bigram transitions.
- **Offline Guarantee**: Works 100% offline immediately upon first keystroke.

### B2. Level 1 — Enhanced Hindi (Downloadable)
- **Target Scale**: $\ge$ 150K validated native Hindi wordforms.
- **Target Coverage**: General conversational Hindi, common inflectional variants, standard formal vocabulary, everyday English loanwords, and calibrated frequency data.
- **Target Audience**: Standard daily users seeking enhanced autocorrect and prediction across casual chat, email, and social media.

### B3. Level 2 — Advanced Hindi (Downloadable)
- **Target Scale**: 300K–400K+ native wordforms.
- **Target Coverage**: Formal written Hindi, Sanskrit-derived (*tatsama*) vocabulary, Perso-Arabic loan vocabulary (*tadbhav / videshi*), extended morphology metadata, and broader contextual transition bigrams.
- **Target Audience**: Writers, journalists, civil services aspirants, and active Hindi communicators.

### B4. Level 3 — Professional Hindi (Downloadable)
- **Target Scale**: 500K–700K+ validated wordforms.
- **Target Coverage**: Specialist professional domains across 10 defined categories:
  1. Government & Public Administration (*Prashasan*)
  2. Judiciary & Law (*Vidhi*)
  3. Banking, Finance & Commerce (*Vitta & Vanijya*)
  4. Business & Management
  5. Science & Engineering (*Vigyan*)
  6. Medicine & Public Health (*Chikitsa*)
  7. Technology & Computing (*Praudyogiki*)
  8. Education & Academic Research
  9. Journalism, Media & Broadcasting
  10. Agronomy & Rural Development
- **Provenance Requirement**: Domain-specific terms must retain traceable provenance to official glossaries (e.g. CSTT / Commission for Scientific and Technical Terminology, Ministry of Education, Government of India).

### B5. Level 4 — Literary & Classical (Downloadable)
- **Target Scale**: Specialist literary dictionary.
- **Target Coverage**: Classical and modern Hindi literature, poetry (*Kavita*, *Ghazal*, *Chhand*), essays, rare and archaic vocabulary, idioms and proverbs (*Muhavare & Lokoktiyan*), complex compound words (*Samas*), and literary Urdu-origin terms.
- **Target Audience**: Poets, authors, academics, and Hindi literature enthusiasts.

### B6. Level 5 — Comprehensive Hindi (Maximum Tier)
- **Target Scale**: $\ge$ 1M validated native wordforms.
- **Quality Mandate**: High scale must be supported **exclusively by license-cleared, high-quality authoritative sources**. No artificial synthetic permutations or unverified dictionary scraping.
- **Target Coverage**: Comprehensive amalgam of Levels 1–4 plus dialectal variants, historical terms, orthographic spelling variants, and extended morphological paradigms.
- **UI Presentation**: "Comprehensive Hindi — Maximum vocabulary & writing coverage", showing the exact verified count.

---

## 3. Modular Internal Architecture

Higher tiers must **never duplicate** the vocabulary of lower tiers. Internally, the language pack compiler breaks the corpus into reusable, orthogonal modules:

| Internal Module ID | Semantic Scope | Reused By Tiers |
| :--- | :--- | :--- |
| `hi-general` | Core inflectional stems and frequent modern words | Levels 1, 2, 3, 4, 5 |
| `hi-formal` | Official government, media, and formal vocabulary | Levels 2, 3, 5 |
| `hi-morphology` | Inflection tables, lemma pointers, and irregular forms | Levels 2, 3, 4, 5 |
| `hi-technical` | CSTT terminology, scientific, legal, and tech terms | Levels 3, 5 |
| `hi-names` | Pan-Indian personal, geographical, and institutional names | Levels 2, 3, 5 |
| `hi-literary` | Classical vocabulary, poetry idioms, and archaic forms | Levels 4, 5 |
| `hi-context-extended` | Large n-gram transition matrix for fluent prediction | Levels 3, 4, 5 |

When a user downloads **Level 3 (Professional)**, the pack installer fetches `hi-general` + `hi-formal` + `hi-morphology` + `hi-technical` + `hi-names`. If they subsequently download **Level 4 (Literary)**, only `hi-literary` is transferred.

---

## 4. Compact Indexed Runtime Representations

Raw TSV, CSV, or JSON dictionaries must **never ship inside downloadable runtime artifacts**. 

To deliver microsecond lookup latencies and minimal RAM overhead, Aeris evaluates four compact indexed binary formats:

```
1. AERL v2 Packed Radix Trie:
   [Header: 32B] [Radix Node Table: Offset Encoded] [String Pool]
   - Lookup: O(K) where K = word length (typically 5-15 operations).
   - Zero-copy memory-mapped directly from Android flash (zero Java heap overhead).

2. Finite State Transducer (FST):
   - Maps Roman prefix to Devanagari output with weighted edge transitions.
   - Extremely high compression (~2-4 bytes per entry).

3. Front-Coded Lexicon:
   - Consecutive alphabetically sorted terms share common prefix byte-count.
   - Ideal for flat membership testing.

4. Lemma + Morphological Bitmask:
   - Stores root lemma once + 16-bit inflection flags for standard declensions:
     लड़का (root) + [MASC, PLURAL, OBLIQUE, VOCATIVE] = लड़के, लड़कों, लड़को
   - Achieves up to 70% reduction in dictionary entries.
```

**Production Invariant**: Binary format selection must be justified by physical ARM64 measurements of RAM footprint, lookup latency, and cold-load memory mapping.

---

## 5. Download UX Specification (Aeris Settings)

```
Settings > Languages > Hindi (हिन्दी)
┌─────────────────────────────────────────────────────────────┐
│ Language Intelligence                                       │
│                                                             │
│ Core Hindi                                                  │
│ ~50K Roman mappings + core vocabulary      [ Bundled / On ] │
│ Included in app • Works offline                             │
│                                                             │
│ Level 1 — Enhanced Hindi                                    │
│ 150K+ validated wordforms & inflections                     │
│ Download size: 4.2 MB • Installed: 11.5 MB      [ Download ]│
│                                                             │
│ Level 2 — Advanced Hindi                                    │
│ 300K+ wordforms, formal & literary forms                    │
│ Download size: 8.7 MB • Installed: 22.1 MB      [ Download ]│
│                                                             │
│ Level 3 — Professional Hindi                                │
│ 500K+ wordforms: Law, Admin, Science, Tech                  │
│ Download size: 14.5 MB • Installed: 36.8 MB     [ Download ]│
│                                                             │
│ Level 4 — Literary & Classical                              │
│ Specialist poetry, prose, and archaic idioms                │
│ Download size: 6.1 MB • Installed: 15.4 MB      [ Download ]│
│                                                             │
│ Level 5 — Comprehensive Hindi                               │
│ Maximum vocabulary & writing coverage                       │
│ Download size: 24.8 MB • Installed: 62.0 MB     [ Download ]│
└─────────────────────────────────────────────────────────────┘
```

### UX Lifecycle States
1. **Pre-Download**: Shows tier description, exact wordform count, and pre-download compressed transfer size.
2. **Downloading**: Progress bar with cancel option.
3. **Downloaded**: Shows green badge: "Downloaded • Works offline" and a `[Remove]` button to immediately reclaim storage.
4. **Offline Resiliency**: In the event of pack corruption, Aeris automatically falls back to Core Hindi with zero crash or typing interruption.

---

## 6. Empirical Tier Benchmarking Matrix

Before any tier is tagged `RELEASE_READY`, it must demonstrate statistically significant value over preceding tiers across a multi-domain test corpus:

| Writing Domain | Core Only | Core + L1 | Core + L2 | Core + L3 | Core + L4 | Core + L5 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| Casual SMS / Chat | Baseline | High Boost | Small Boost | Diminishing | None | Marginal |
| Newspaper Editorial | Baseline | Moderate | High Boost | Moderate | Small Boost | Marginal |
| Legal Brief / Court Order | Baseline | Small Boost | Moderate | High Boost | Small Boost | Marginal |
| Classical Poetry (*Chhand*) | Baseline | Minimal | Moderate | Small Boost | High Boost | Small Boost |
| Technical / Medical Article | Baseline | Minimal | Moderate | High Boost | Small Boost | Marginal |

**Rule**: A downloadable tier must deliver a minimum **15% relative reduction in keystrokes or OOV occurrences** in its target domain to justify its storage footprint.
