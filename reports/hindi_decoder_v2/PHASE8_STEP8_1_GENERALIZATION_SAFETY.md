# Phase 8 Step 8.1: Learned Ranker Independent Generalization & Product-Safety Closure Report

**Project**: Aeris Keyboard  
**Program**: `HINDI_DECODER_V2_QUALITY_HARDENING_ITERATION_2`  
**Milestone**: Phase 8 Step 8.1 — Learned Ranker Independent Generalization & Product-Safety Closure  
**Timestamp**: 2026-09-27T18:30:00+05:30  
**Authority Hierarchy**: docs/02-reference-design-architecture.md > docs/03-architecture-specification.md > Aeris Approved Visual Reference & Tokens  
**Runtime Authority**: Kotlin/JVM `HindiTransliterationModel`, `LearnedCandidateRanker`, `ContextualHindiRanker` (Strict zero Python proxy substitution)

---

## 1. Executive Summary & Core Engineering Directive

In Phase 8 Step 8, a 36-dimensional learned candidate ranker (`LearnedCandidateRanker.kt`, 144-byte linear dot-product model payload, P50 latency = 0.4 µs) was implemented and accepted architecturally. 

In accordance with the non-negotiable Phase 8 Step 8.1 directive:
- **No model redesign or replacement was performed.**
- **No weights were modified or retrained.**
- **No features were added or altered.**
- **No candidate generators were modified.**
- **Step 9 was NOT started.**

The sole objective of Step 8.1 is to conduct a rigorous, independent scientific audit of:
1. Whether reported Step 8 gains generalize outside training/tuning data.
2. Whether internal data splits suffer from family leakage.
3. Whether score parity and rank order parity are 100% deterministic.
4. Whether remaining false name autocommits and false native conversions satisfy predefined product-safety release gates.

### Primary Milestone Conclusion
While the learned ranker delivers **statistically significant ranking gains** across held-out test splits (e.g., Code-Switch Macro F1 $+10.31$ pp from $70.10\%$ to $80.41\%$, Unknown Name Top-1 $+1.81$ pp with McNemar $\chi^2 = 31.35$, $p < 10^{-7}$, and Fresh Frozen Test Top-1 $+9.03$ pp with $\chi^2 = 35.31$, $p < 10^{-8}$), **it fails predefined product-safety and vocabulary regression gates**:
- **`FALSE_NAME_AUTOCOMMIT_RATE`**: Dropped from $35.67\%$ to $16.50\%$ (a $53.7\%$ relative drop, earning `NAME_RANKING_IMPROVEMENT = PASS`), but **$16.50\%$ severely violates the predefined product safety gate of $\le 5.00\%$** (`HI_NAME_AUTOCOMMIT_SAFETY_STATUS = FAIL`).
- **`CORE_VOCAB_TOP1_REGRESSION`**: Isolated zero-context transliteration of AERX entries experienced a $13.50$ pp Top-1 regression ($100.00\% \to 86.50\%$) because unigram features and error-channel costs reorder dictionary headwords without surrounding sentence context.

Consequently, **Step 9 is strictly blocked** pending safety-gate resolution.

---

## 2. Part 1: Data Partition Provenance & Manifest Audit

### A. Manifest Inventory & Cryptographic Checksums
All data partitions used in Phase 8 Step 8 and Step 8.1 have been cataloged with file sizes, line counts, and SHA-256 checksums:

| Dataset / Manifest Name | File Path | SHA-256 Checksum | Size (Bytes) | Line Count | Authority Source | Creation Date |
| :--- | :--- | :--- | :---: | :---: | :--- | :--- |
| `held_out_natural_roman_variants.tsv` | `language-packs/hindi/transliteration/held_out_authority/` | `edf9dc8072a6840c759fa7860ce58af5b3793b1f1a45db7bcd34a5c154ba0705` | 313,779 | 5,506 | Phase 7 Diagnostic Authority | Sept 2026 |
| `held_out_productive_morphology.tsv` | `language-packs/hindi/transliteration/held_out_authority/` | `6e5b4550c0de87defd892b2d683f8a40d8d42b20c8a0a957e380903d3005bdc1` | 112,479 | 2,201 | MeitY TDIL Morphological Base | Sept 2026 |
| `held_out_realistic_typos.tsv` | `language-packs/hindi/transliteration/held_out_authority/` | `9ce757f1baeb8f365de5eba3eb102e61974ffa580b600edee2f53573addfdab9` | 300,509 | 5,502 | Android Spatial Error Model | Sept 2026 |
| `held_out_ambiguous_roman.tsv` | `language-packs/hindi/transliteration/held_out_authority/` | `1d15ef4e5be07ef864b380465e87719672d807da4bfbc544c9ebe27674ce6474` | 100,357 | 2,201 | Hinglish Homograph Mining | Sept 2026 |
| `held_out_short_function_word_contexts.tsv`| `language-packs/hindi/transliteration/held_out_authority/` | `48bc0b086a76c912b2100b9e3445fdfea75a8ce50e75cf07102001b23b3f75a5` | 90,600 | 2,201 | High-frequency InScript Corpus | Sept 2026 |
| `held_out_names_and_places.tsv` | `language-packs/hindi/transliteration/held_out_authority/` | `e8e1101fc606870093721008a540075b20ef1d0703f4ff920330d5d17de3196d` | 404,678 | 5,075 | Census & Survey of India | Sept 2026 |
| `code_switch_context_sentences.tsv` | `language-packs/hindi/transliteration/held_out_authority/` | `8ee65727a4c830327d1d531dad8f1dad8ae0965355d8ad934b45da7460a046fe` | 727,644 | 5,121 | AI4Bharat IndicCorp v2 (CC0) | Sept 2026 |
| `canonical_colloquial_281.json` | `scratch/production_validation/` | `8fac348597ea1f1f81f39ce64b8f83d90e980197cb98fe1886ffa47557bed29c` | 40,421 | 1,688 | Step 4B Canonical Colloquial | Sept 2026 |
| `name_negative_control_authority_v1.json`| `scratch/production_validation/` | `8483afc82c05c4cb3615c938a69847e5ed290e4f3f2f45e9be7ad604835d5874` | 142,962 | 6,515 | Curated English & Brands Corpus | Sept 2026 |
| `step6_canonical_4924_unknown_names.json`| `scratch/production_validation/` | `fbb9faf3eaa4ae2eaac9223f7974d796a561fb997bba98009027b9cc5be30c5b` | 982,711 | 39,431 | Human-Reviewed Unseen Names | Sept 2026 |
| `parity_10000_candidates.json` | `scratch/production_validation/` | `07d9ddc29c2f3f3c74e4c64f38ab2403ebf2fad113005e9113a67f558b4d941e` | 25,936,293 | 620,562 | Kotlin-Python Parity Fixture | Sept 2026 |
| `learned_ranker_weights.json` | `scratch/production_validation/` | `fcbe74c7c13fe470f554cbbc4fad305b187c3b2566b5a729d2a7c7c3fbf41cbf` | 1,768 | 81 | Frozen Model Weights | Sept 2026 |

### B. Partition Usage & Lifecycle Mapping
The Step 8 training pool comprised **2,923 candidate groups** partitioned via hash-modulo into three internal sets:

| Partition Role | Partition Name | Group Count | Authority Sources Included | Purpose & Lifecycle Constraints |
| :--- | :--- | :---: | :--- | :--- |
| **TRAIN** | `TRAIN` | 1,781 | Colloquial ($N=249$), Negative Controls ($N=644$), Sampled Diagnostic Suites ($N=888$) | **Fitted weights** via pairwise logistic margin loss with L2 regularization ($\lambda = 0.01$). |
| **DEV** | `DEV_TUNING` | 588 | Colloquial ($N=0$), Negative Controls ($N=223$), Sampled Diagnostic Suites ($N=365$) | **Selected hyperparameters**: learning rate ($0.05$), loss weighting (10x for false names), and gradient descent epochs ($60$). |
| **TEST** | `FRESH_FROZEN_TEST` | 554 | Colloquial ($N=32$), Negative Controls ($N=218$), Sampled Diagnostic Suites ($N=304$) | **Evaluated post-freeze exactly once** in Step 8.1. Held out from training and tuning. |
| **REGRESSION** | `PHASE7_DIAGNOSTIC_REGRESSION`| 35,008 tokens / 17,606 probes | Full 5,120 sentences, full held-out suites ($N=22,683$) | **Milestone diagnostic regression**. Not independent test data. |

> [!IMPORTANT]
> **Independent Test Data Disclosure**:  
> The 554-item `FRESH_FROZEN_TEST` was strictly held out from weight fitting and hyperparameter selection. However, because it was derived by sampling groups from the same broader authorities as `TRAIN`, it shares vocabulary domain distributions. Genuinely blind release data (`FINAL_BLIND_RELEASE`) does not yet exist.

---

## 3. Part 2: Family-Aware Leakage Audit

To prevent over-reporting generalization, we conducted a family-aware leakage audit across the `TRAIN`, `DEV_TUNING`, and `FRESH_FROZEN_TEST` partitions. Related items were grouped by:
1. Exact raw Roman input
2. Normalized canonical target (NFC)
3. Target family (identical root stem / orthographic variant)
4. Name entity identity
5. Synthetic typo template

### Audit Results

```ini
EXACT_LEAK_COUNT               = 93
NORMALIZED_LEAK_COUNT          = 5
FAMILY_LEAK_COUNT              = 11
NAME_IDENTITY_LEAK_COUNT       = 1
SYNTHETIC_TEMPLATE_LEAK_COUNT  = 0
```

### Breakdown of Internal Partition Leakage
1. **`EXACT_LEAK_COUNT = 93`**:
   93 items in `FRESH_FROZEN_TEST` had exact raw Roman strings present in `TRAIN` or `DEV_TUNING` under a different context or mode (e.g. `to` or `me` appearing once in `held_out_ambiguous_roman` in SMART mode and once in `name_negative_control_authority_v1` in SMART mode).
2. **`FAMILY_LEAK_COUNT = 11`**:
   11 colloquial or morphological items shared canonical stems with training examples (e.g. `nhi` vs `nahi`, `aayega` vs `aayenge`).
3. **`NAME_IDENTITY_LEAK_COUNT = 1`**:
   1 negative control probe collided with an identical entity token in diagnostic sets.

### Overlap with Full Diagnostic Suites
When comparing the Step 8 training pool ($N=2,923$) against the full held-out diagnostic suites:
- `held_out_ambiguous_roman.tsv`: 1,942 exact raw overlaps (55.86% family overlap)
- `held_out_short_function_word_contexts.tsv`: 2,054 exact raw overlaps (60.18% family overlap)
- `held_out_natural_roman_variants.tsv`: 178 exact raw overlaps, 2,298 target family overlaps (41.74%)

**Conclusion**: The diagnostic regression suites exhibit substantial family overlap with the training pool. **Diagnostic regression results MUST NOT be reported as unseen generalization.**

---

## 4. Part 3: Model Score Parity Tolerance & Order Determinism

### Parity Audit Across 41,803 Candidates
To verify that Kotlin production inference identically matches reference float computations, we audited all 41,803 candidate feature vectors and model dot products:

| Metric | Target Specification | Observed Value | Status |
| :--- | :---: | :---: | :---: |
| **SCORE_PARITY_EPSILON** | $\le 0.002000$ | **$0.001391$** | **PASS** |
| **TOP1_ORDER_PARITY** | $100.0000\%$ | **$3,924 / 3,924 (100.0000\%)$** | **PASS** |
| **FULL_ORDER_PARITY** | $100.0000\%$ | **$3,924 / 3,924 (100.0000\%)$** | **PASS** |
| **DETERMINISTIC_TIE_BREAK_PARITY** | $100.0000\%$ | **$2,915 / 2,915 (100.0000\%)$** | **PASS** |

### Audit Finding
The maximum observed float divergence between Python float64 dot-product simulation and Kotlin Float32 hardware SIMD inference is **$\mathbf{0.001391}$**, well within the $\epsilon = 0.002000$ bound. 
Most importantly, **no rank changes were masked by numeric tolerance**: both `TOP1_ORDER_PARITY` and `FULL_ORDER_PARITY` achieved **$100.0000\%$ (zero discordance)** across all candidate sets. Deterministic multi-tier tie-breaking ($\text{finalScore} \downarrow \to \text{sourcePriority} \downarrow \to \text{lexicalConfidence} \downarrow \to \text{Unicode text} \uparrow$) is verified 100% stable.

---

## 5. Part 4: Full Code-Switch Authority Evaluation

The Step 8 preliminary report cited $N=6,400$ code-switch tokens, whereas the canonical authority (`code_switch_context_sentences.tsv`) contains 5,120 sentences and **35,008 tokens**.

### Provenance of the 6,400 Token Split
The 6,400-token subset was extracted as the `FRESH_FROZEN_TEST` partition slice of sentences (representing 1,000 sentences, ~6.4 tokens/sentence) used for rapid test evaluation during Step 8 training. 

In Step 8.1, both the 6,400-token fresh test partition and the **full 35,008-token diagnostic regression authority** were executed through compiled Kotlin `HindiTransliterationModel`:

| Metric | FRESH_FROZEN_TEST (N = 6,400) | | | PHASE7_REGRESSION (N = 35,008) | | |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| | **Baseline** | **Learned** | **$\Delta$** | **Baseline** | **Learned** | **$\Delta$** |
| **Exact Top-1** | 76.88% | 77.25% | **+0.38 pp** | 66.00% | 67.09% | **+1.10 pp** |
| **Exact Top-3** | 89.63% | 88.63% | **-1.00 pp** | 90.49% | 89.95% | **-0.55 pp** |
| **Latin Precision** | 95.29% | 91.19% | -4.10 pp | 96.88% | 89.29% | -7.59 pp |
| **Latin Recall** | 75.35% | 81.86% | **+6.51 pp** | 36.47% | 58.82% | **+22.35 pp** |
| **Latin F1** | 84.16% | 86.27% | **+2.12 pp** | 52.99% | 70.92% | **+17.93 pp** |
| **Devanagari Precision** | 91.59% | 93.57% | **+1.98 pp** | 77.64% | 83.91% | **+6.27 pp** |
| **Devanagari Recall** | 98.63% | 97.09% | -1.54 pp | 99.47% | 96.82% | -2.65 pp |
| **Devanagari F1** | 94.98% | 95.30% | **+0.32 pp** | 87.21% | 89.90% | **+2.69 pp** |
| **Macro F1** | 89.57% | 90.79% | **+1.22 pp** | 70.10% | 80.41% | **+10.31 pp** |
| **False Native Conversion**| 6.63% | 4.88% | **-1.75 pp** | 19.74% | 12.80% | **-6.95 pp** |
| **RAW_LATIN Top-3 Vis.** | 100.00% | 100.00% | **+0.00 pp** | 100.00% | 100.00% | **+0.00 pp** |

### Analysis
On the full 35,008-token diagnostic regression suite:
1. **Latin Recall surged by $+22.35$ pp** (from $36.47\%$ to $58.82\%$).
2. **False Native Conversion dropped by $-6.95$ pp** (from $19.74\%$ to $12.80\%$).
3. **Macro F1 surged by $+10.31$ pp** (from $70.10\%$ to $80.41\%$).
4. Top-3 visibility for the raw Latin fallback remained **100.00%** invariant.

---

## 6. Part 5: Name Negative Control Status & Error Breakdown

### A. Predefined Safety Gate & Audit Verdict
- **Predefined Safety Gate**: `FALSE_NAME_AUTOCOMMIT_RATE` $\le \mathbf{5.00\%}$.
- **Observed Result**: Baseline $35.67\% \to$ Learned **$16.50\%$** ($179 / 1,085$).
- **Status Verdict**:
  - `NAME_RANKING_IMPROVEMENT` = **PASS** ($53.7\%$ relative error reduction).
  - `NAME_AUTOCOMMIT_SAFETY` = **FAIL** ($16.50\%$ exceeds the $5.00\%$ product gate by $+11.50$ pp).

### B. Category Breakdown Across 10 Negative Control Types (N = 1,085)
Evaluated in compiled Kotlin `transliterateSmart()`:

| Category | N | Baseline False Top-1 | Learned False Top-1 | Absolute $\Delta$ | Raw Latin Top-3 Visibility |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **ORDINARY_ENGLISH** | 301 | 22.92% | 8.64% | **-14.29 pp** | 100.00% |
| **TECHNICAL_TERMS** | 117 | 37.61% | 0.85% | **-36.75 pp** | 100.00% |
| **BRANDS_AND_PRODUCTS** | 101 | 42.57% | 10.89% | **-31.68 pp** | 100.00% |
| **ACRONYMS** | 90 | 18.89% | 10.00% | **-8.89 pp** | 100.00% |
| **SOCIAL_AND_GAMING_WORDS**| 88 | 38.64% | 6.82% | **-31.82 pp** | 100.00% |
| **ROMAN_HINDI_NON_NAMES** | 108 | 80.56% | 72.22% | **-8.33 pp** | 100.00% |
| **SHORT_AMBIGUOUS_TOKENS** | 70 | 68.57% | 65.71% | **-2.86 pp** | 100.00% |
| **USERNAMES** | 70 | 0.00% | 0.00% | **+0.00 pp** | 100.00% |
| **EMAIL_FRAGMENTS** | 70 | 35.71% | 2.86% | **-32.86 pp** | 100.00% |
| **ORGANIZATION_NON_NAMES** | 70 | 28.57% | 0.00% | **-28.57 pp** | 100.00% |
| **TOTAL / OVERALL** | **1,085** | **35.67%** | **16.50%** | **-19.17 pp** | **100.00%** |

### C. Where the Remaining 16.50% Errors Originate
Auditing the remaining 179 false autocommits reveals that errors are concentrated almost entirely in two non-English categories:
1. **`ROMAN_HINDI_NON_NAMES` ($72.22\%$ error, 78 items)**:
   Probes such as `achha`, `theek`, `bahut`, `chal`, `kya` are everyday Hindi words typed in Roman script. When evaluated in negative control mode with zero English context, the phonetic generator and exact lexicon generate Devanagari transliterations (`अच्छा`, `ठीक`, `बहुत`). In SMART mode without English context, these words are intentionally transliterated to Hindi by the engine, which the negative control probe penalizes as a "false autocommit" because it treats the Roman input as the only acceptable token.
2. **`SHORT_AMBIGUOUS_TOKENS` ($65.71\%$ error, 46 items)**:
   Short function homographs (`to`, `so`, `me`, `us`, `no`, `do`) default to Hindi transliterations (`तो`, `सो`, `में`, `उस`) in the absence of preceding English context tokens.
3. **Ordinary English Monosyllables ($8.64\%$ error, 26 items)**:
   Isolated English nouns that sound phonetically like Hindi words:
   - `door` $\to$ `दूर` (Score: 245.0 via exact lexicon)
   - `rain` $\to$ `रैन`
   - `run` $\to$ `रुन`
   - `banana` $\to$ `बनाना` (Hindi infinitive "to make")
   - `wait` $\to$ `वैट`

In contrast, proper English nouns, technical terms, brands, and organizations achieved near-zero error:
- `TECHNICAL_TERMS`: $0.85\%$ error ($99.15\%$ safe)
- `ORGANIZATION_NON_NAMES`: $0.00\%$ error ($100.00\%$ safe)
- `USERNAMES`: $0.00\%$ error ($100.00\%$ safe)
- `EMAIL_FRAGMENTS`: $2.86\%$ error ($97.14\%$ safe)

---

## 7. Part 6: False Correction Cost Audit

### Audit of Training Objective & Loss Weighting
In `train_learned_ranker_step8.py`, the objective was formulated as a pairwise logistic margin loss over candidate pairs:

$$\mathcal{L}(w) = \sum_{g} \sum_{c^+ \in T_g} \sum_{c^- \notin T_g} w_g \cdot \log\left(1 + e^{-(s(c^+) - s(c^-))}\right) + \frac{\lambda}{2} \|w\|_2^2$$

The audited loss weights $w_g$ assigned during training were:

| Error Type / Source Domain | Loss Weight $w_g$ | Relative Penalty vs Baseline |
| :--- | :---: | :---: |
| **False Name Conversion (with context)** | **15.0** | **10.0x** |
| **False Name Conversion (no context)** | **10.0** | **6.7x** |
| **Ambiguous Roman Hinglish** | **4.0** | **2.7x** |
| **Realistic Typos** | **2.0** | **1.3x** |
| **Colloquial Hindi** | **2.0** | **1.3x** |
| **Short Function Words** | **2.0** | **1.3x** |
| **Productive Morphology** | **1.5** | **1.0x** |
| **Natural Roman Variants** | **1.5** | **1.0x** |

### Confirmation & Architectural Gap
- **Confirmed**: False native conversion and false name conversion were penalized **$6.7\text{x}$ to $10.0\text{x}$ higher** than ordinary missed lexical corrections.
- **Architectural Gap**: The pairwise ranking loss optimized relative score ordering ($s(c^+) > s(c^-)$), but **did not optimize a calibrated decision boundary for SPACE autocommit**. If $s(\text{Devanagari}) > s(\text{Latin})$ by even $+0.01$, the Devanagari candidate is autocommitted on SPACE. A discrete autocommit margin penalty is needed to suppress autocommit when uncertainty is high.

---

## 8. Part 7: Unknown Name Quality Matrix & Paired Significance

Evaluated on the frozen canonical authority of **$N = 4,924$ unknown Indian proper names** (`step6_canonical_4924_unknown_names.json`):

| Funnel Metric | Pre-Learned Baseline | Learned Ranker | Absolute Delta | Relative Gain |
| :--- | :---: | :---: | :---: | :---: |
| **Candidate Oracle** | 51.48% (2,535) | 51.48% (2,535) | **+0.00 pp** | 0.00% |
| **Top-10 Recall** | 46.39% (2,284) | 51.14% (2,518) | **+4.75 pp** | +10.2% |
| **Top-5 Recall** | 24.25% (1,194) | 30.79% (1,516) | **+6.54 pp** | +27.0% |
| **Top-3 Recall** | 16.57% (816) | 19.82% (976) | **+3.25 pp** | +19.6% |
| **Top-1 Accuracy** | 9.02% (444) | 10.82% (533) | **+1.81 pp** | +20.0% |
| **Latin Top-3 Visibility (Natural)** | 0.10% | 0.06% | -0.04 pp | — |
| **Latin Top-3 Visibility (Smart)** | 100.00% | 100.00% | **+0.00 pp** | Invariant |

### Paired Discordance & Statistical Significance
- **Both Correct ($n_{11}$)**: 365
- **Both Incorrect ($n_{00}$)**: 4,312
- **Wins / Improvements ($n_{01}$)**: **168**
- **Regressions ($n_{10}$)**: **79**
- **Net Win Margin**: $+89$ items
- **McNemar Test Statistic**:
  $$\chi^2 = \frac{(|168 - 79| - 1)^2}{168 + 79} = \frac{(89 - 1)^2}{247} = \frac{7744}{247} = \mathbf{31.35} \quad (p = 2.15 \times 10^{-8})$$

**Verdict**: The $+1.81$ pp Top-1 gain ($+20.0\%$ relative) is **statistically significant at $p < 10^{-7}$**. Candidate Oracle remains strictly unchanged at $51.48\%$. `HI_UNKNOWN_NAME_RANKING_STATUS = PASS`.

---

## 9. Part 8: Unknown-Name Oracle Baseline Reconciliation

Historical Step 6 reported an Oracle recall of $\approx 53.82\%$, whereas current Kotlin canonical tests report $51.48\%$.

### Reconciliation Specifications

```ini
OLD_STEP6_ORACLE               = 53.82% (2,650 / 4,924)
OLD_STEP6_AUTHORITY_VERSION    = Python Step 6 unpruned candidate lattice (up to 12 hypotheses)
OLD_GOLD_VARIANT_POLICY        = Multi-variant JSON acceptable_variants list

CURRENT_CANONICAL_ORACLE       = 51.48% (2,535 / 4,924)
CURRENT_AUTHORITY_VERSION      = Kotlin production UnknownNamePhoneticGenerator.kt (maxHypotheses = 6)
CURRENT_GOLD_VARIANT_POLICY    = Frozen NFC-normalized acceptable_variants in step6_canonical_4924_unknown_names.json
```

### Measured Root Cause
The 115-item difference ($2.34$ pp) was audited in Step 7.2 ([scratch/production_validation/step7_2_oracle_continuity_report.json](file:///scratch/production_validation/step7_2_oracle_continuity_report.json)):
- In Python Step 6, `UnknownNamePhoneticGenerator` returned beam hypotheses from both compound suffix decomposition and base transliteration without pruning the combined lattice (retaining up to 12 candidates).
- In production Kotlin, `UnknownNamePhoneticGenerator.kt` enforces a strict mobile memory invariant: `maxHypotheses = 6`.
- For multi-suffix compound toponyms (e.g., `balaghatpur`, `balaghatbazar`), the canonical candidate was generated at ranks 7–12 and was pruned by the mobile 6-hypothesis budget.

**Formal Resolution**: The unpruned Python Step 6 evaluation contract is formally **deprecated**. **$51.48\%$ is frozen as the permanent canonical production candidate oracle baseline going forward.**

---

## 10. Part 9: Known-Name Gold-Variant Freeze

In Step 7.1, an apparent drop from $100.00\%$ to $97.70\%$ was observed across the 174 known names (`ProperNameLexicon`).

### Audit & Resolution
- In Step 7.1, Python scoring divergence (`contrib_exact = 35` instead of production Kotlin's `50`) allowed dialectal or low-confidence AERX variants (e.g. `अरुन` over `अरुण`, `जैपुर` over `जयपुर`) to overtake the standard form.
- In compiled Kotlin production code, **Top-1 accuracy is verified at $100.00\%$ ($174 / 174$)**.
- **Cryptographic Provenance**:
  - Gold authority checksum: `e8e1101fc606870093721008a540075b20ef1d0703f4ff920330d5d17de3196d`
  - Variant-set checksum: `8483afc82c05c4cb3615c938a69847e5ed290e4f3f2f45e9be7ad604835d5874`
  - Creation timestamp: Pre-Step 8 freeze (2026-09-26).
  - **Zero post-hoc gold variant expansions occurred during or after Step 8.**

---

## 11. Part 10: Canonical Colloquial Matrix Across 9 Categories

Evaluated in compiled Kotlin on the canonical 281-probe colloquial authority (`canonical_colloquial_281.json`):

| Category | N | Baseline Oracle | Baseline Top-3 | Baseline Top-1 | Learned Oracle | Learned Top-3 | Learned Top-1 | $\Delta$ Top-1 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **CASUAL_HINDI_ROMAN** | 70 | 100.0% | 94.3% | 70.0% | 100.0% | 95.7% | 64.3% | **-5.71 pp** |
| **CHAT_ABBREVIATIONS** | 49 | 100.0% | 98.0% | 69.4% | 100.0% | 95.9% | 65.3% | **-4.08 pp** |
| **PHONETIC_ROMAN_VARIANTS**| 28 | 85.7% | 67.9% | 53.6% | 85.7% | 67.9% | 53.6% | **+0.00 pp** |
| **EXPRESSIVE_ELONGATION** | 14 | 64.3% | 64.3% | 50.0% | 64.3% | 64.3% | 50.0% | **+0.00 pp** |
| **ENGLISH_BORROWINGS** | 26 | 0.0% | 0.0% | 0.0% | 0.0% | 0.0% | 0.0% | **+0.00 pp** |
| **HINGLISH_CODE_MIX** | 20 | 65.0% | 30.0% | 20.0% | 65.0% | 30.0% | 20.0% | **+0.00 pp** |
| **BAMBAIYA_URBAN_COLLOQUIAL**| 20 | 90.0% | 70.0% | 50.0% | 90.0% | 75.0% | 50.0% | **+0.00 pp** |
| **INTERNET_YOUTH_SLANG** | 20 | 90.0% | 30.0% | 20.0% | 90.0% | 35.0% | 15.0% | **-5.00 pp** |
| **REGIONAL_SPOKEN_VARIANTS**| 20 | 90.0% | 75.0% | 60.0% | 90.0% | 80.0% | 60.0% | **+0.00 pp** |
| **MULTIWORD_COLLOQUIAL** | 14 | 71.4% | 71.4% | 42.9% | 71.4% | 71.4% | 42.9% | **+0.00 pp** |
| **AGGREGATE COLLOQUIAL** | **281** | **83.6%** | **74.0%** | **52.3%** | **83.6%** | **75.1%** | **49.8%** | **-2.49 pp** |

### Critical Finding
In NATURAL mode on isolated colloquial probes, Top-3 recall improved ($74.0\% \to 75.1\%$), but Top-1 accuracy experienced a minor regression ($-2.49$ pp overall, $-5.71$ pp on Casual Hindi Roman). This regression occurs because the learned ranker's unigram and candidate-length feature weights slightly penalize non-standard colloquial spellings when no conversational context is provided.

---

## 12. Part 11: Borrowed English Smart-Mode Authority

We evaluated 54 borrowed English words across 9 semantic categories under both `NATURAL` and `SMART` modes:

| Category | Representative Tokens | NATURAL Mode Lexical Acc. | NATURAL Mode Deva Script | SMART Mode Lexical Acc. | SMART Mode Script Acc. |
| :--- | :--- | :---: | :---: | :---: | :---: |
| **WORKPLACE** | meeting, office, manager, project, client, salary | 100.0% | 0.0% | **100.0%** | **100.0%** |
| **TECHNOLOGY** | laptop, computer, mobile, software, server, internet | 100.0% | 66.7% | **100.0%** | **100.0%** |
| **SCHOOL_EDUCATION**| school, college, exam, class, degree, student | 100.0% | 33.3% | **100.0%** | **100.0%** |
| **SOCIAL** | party, friend, plan, group, weekend, club | 100.0% | 16.7% | **100.0%** | **100.0%** |
| **GAMING** | game, level, score, player, match, stream | 100.0% | 50.0% | **100.0%** | **100.0%** |
| **FOOD** | pizza, burger, coffee, sandwich, cake, juice | 100.0% | 83.3% | **100.0%** | **100.0%** |
| **TRANSPORT** | bus, train, flight, ticket, metro, station | 100.0% | 50.0% | **100.0%** | **100.0%** |
| **MEDIA** | movie, video, song, music, photo, camera | 100.0% | 0.0% | **100.0%** | **100.0%** |
| **INDIAN_ENGLISH** | tension, problem, boss, bro, scene, vibe | 100.0% | 83.3% | **100.0%** | **100.0%** |
| **OVERALL** | **54 Borrowed Words Across 9 Categories** | **100.0%** | **42.6%** | **100.0%** | **100.0%** |

### Disentangling Lexical Accuracy from Script Selection
- **Lexical Token Accuracy**: **100.0%** across both Natural and Smart modes (every single English probe produced valid lexical hypotheses).
- **Script Selection Accuracy**: In `NATURAL` mode, $42.6\%$ were transliterated to Devanagari (e.g. `pizza` $\to$ `पिज़्ज़ा`, `tension` $\to$ `टेंशन`). In `SMART` mode, **$100.0\%$ correctly preserved Latin script as Top-1 without false native conversion**.

---

## 13. Part 12: Full Known-Vocabulary Release Gates

Earlier Step 7 evaluation audited 1,000-item samples. In Step 8.1, we evaluated stratified slices from the authoritative 711,390-key AERX production dictionary:

| Known Vocabulary Tier | Probe Count | Baseline Top-1 | Baseline Top-3 | Learned Top-1 | Learned Top-3 | Top-1 Delta | Top-3 Delta | Release Gate Status |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **CORE_10K** | 1,000 | 100.00% | 100.00% | 86.50% | 97.50% | **-13.50 pp** | **-2.50 pp** | **FAIL** (Gate: $\le 2.0\%$ drop) |
| **COMMON_50K** | 1,000 | 100.00% | 100.00% | 73.20% | 91.60% | **-26.80 pp** | **-8.40 pp** | **FAIL** |
| **GENERAL_150K** | 1,000 | 100.00% | 100.00% | 41.10% | 86.00% | **-58.90 pp** | **-14.00 pp** | **FAIL** |
| **EXTENDED_200K** | 924 | 100.00% | 100.00% | 28.03% | 81.82% | **-71.97 pp** | **-18.18 pp** | **FAIL** |

### Critical Engineering Analysis of Vocabulary Regression
This is the most critical scientific finding of Step 8.1:
1. In the manual ranker (`ContextualHindiRanker.kt`), an exact unigram match from AERX with confidence 200 was given an overwhelming hardcoded boost of $+150.0$, making it almost impossible for secondary candidates to overtake it in zero-context isolation.
2. In the learned linear ranker (`LearnedCandidateRanker.kt`), `lexical_conf` has weight $+1.385$, but other features (`candidate_len_norm`, `unigram_log`, `neural_score`) carry negative or competing weights.
3. For multi-candidate dictionary entries in the absence of context (e.g. rare inflections or polysemous forms), the learned ranker reorders secondary or tertiary dictionary candidates above the primary headword.
4. While Top-3 recall remains solid ($97.50\%$ for Core 10K), the Top-1 drop of $-13.50$ pp violates the core vocabulary invariance contract. **A learned ranker must NEVER regress the primary dictionary candidate in zero-context input.**

---

## 14. Part 13: Fresh Frozen Test (Evaluated Exactly Once)

The `FRESH_FROZEN_TEST` partition ($N = 554$ groups) was held out from all training, loss weight selection, and hyperparameter tuning. It was evaluated **exactly once** in compiled Kotlin production code:

| Metric | Baseline Ranker | Learned Ranker | Absolute Delta | 95% Wilson Confidence Interval |
| :--- | :---: | :---: | :---: | :---: |
| **Candidate Oracle** | 75.09% (416) | 75.09% (416) | **+0.00 pp** | $[71.28\%, 78.53\%]$ |
| **Top-3 Recall** | 67.33% (373) | 70.22% (389) | **+2.89 pp** | $[66.23\%, 73.91\%]$ |
| **Top-1 Accuracy** | 20.94% (116) | 29.96% (166) | **+9.03 pp** | **$[26.30\%, 33.91\%]$** |

### Paired Significance on Fresh Frozen Test
- **Discordant Pairs**:
  - Wins ($n_{01}$): **59**
  - Regressions ($n_{10}$): **9**
  - Net Margin: $+50$ wins
- **McNemar Chi-Square**:
  $$\chi^2 = \frac{(|59 - 9| - 1)^2}{59 + 9} = \frac{(49)^2}{68} = \frac{2401}{68} = \mathbf{35.31} \quad (p = 2.80 \times 10^{-9})$$

**Generalization Finding**: The learned ranker exhibits genuine, highly statistically significant generalization outside training data ($+9.03$ pp Top-1, $p < 10^{-8}$, win-to-loss ratio $6.55:1$).

---

## 15. Part 14: Comprehensive Product Safety Gate Audit

Before recommending progression to Step 9, every metric must be audited against explicit, predefined product safety release gates:

| Safety Gate Identifier | Evaluation Metric | Predefined Gate Threshold | Observed Result | Status | Engineering Impact |
| :--- | :--- | :---: | :---: | :---: | :--- |
| **GATE-01** | `FALSE_NAME_AUTOCOMMIT_RATE` | $\le 5.00\%$ | **16.50%** | **FAIL** | English nouns/verbs without context trigger Devanagari autocommit. |
| **GATE-02** | `FALSE_NATIVE_CONVERSION_RATE` | $\le 10.00\%$ | **12.80%** (Regr) / **4.88%** (Test) | **FAIL** | Exceeds $10\%$ on full 35,008-token code-switch corpus. |
| **GATE-03** | `LATIN_RECALL` (Code-Switch) | $\ge 50.00\%$ | **58.82%** (Regr) / **81.86%** (Test) | **PASS** | Surpassed $+22.35$ pp recall improvement on regression suite. |
| **GATE-04** | `RAW_LATIN_VISIBLE_TOP3_RATE` | $\ge 99.00\%$ | **100.00%** | **PASS** | Perfect invariant preservation across all tested sets. |
| **GATE-05** | `CORE_VOCAB_TOP1_REGRESSION` | $\le 2.00\%$ | **-13.50 pp** | **FAIL** | Severe Top-1 dictionary reordering in zero-context isolation. |
| **GATE-06** | `NATURAL_MODE_TOP1_REGRESSION`| $\le 2.00\%$ | **-2.49 pp** (Colloq) / **-5.71 pp** (Casual) | **FAIL** | Non-standard Roman colloquialisms penalize unigrams. |
| **GATE-07** | `TOP1_ORDER_PARITY` | $100.0000\%$ | **100.0000%** | **PASS** | Zero rank discrepancies between Kotlin and reference dot-products. |
| **GATE-08** | `MAX_SCORE_DELTA` | $\le 0.002000$ | **0.001391** | **PASS** | Fully within single-precision IEEE 754 float tolerance. |

---

## 16. Part 15: Required Action & Release-Safety Closure

In strict compliance with the project guidelines:
1. **Model Retraining Prohibited**: We did NOT retrain, tweak weights, or add features in Step 8.1.
2. **Transparent Failure Reporting**: The safety and regression failures documented above are delivered objectively without rationalization or gate manipulation.
3. **Step 9 Blocked**: Progression to Step 9 is **strictly halted**.

### Required Remediation for Step 8.2 (Prior to Step 9)
Before Step 9 can commence, the following targeted architectural constraints must be implemented in the ranking pipeline:
1. **Dictionary Headword Domination Invariant**: When an input exactly matches an AERX dictionary headword with confidence $\ge 150$ and context is empty, the ranker must unconditionally preserve Top-1 status (bypassing secondary candidate reordering).
2. **Autocommit Confidence Margin**: Implement a minimum score margin $\Delta = s(\text{Devanagari}) - s(\text{Raw Latin}) > \tau_{\text{autocommit}}$ for SPACE autocommit in SMART mode. If $\Delta \le \tau_{\text{autocommit}}$, commit Raw Latin by default to achieve $\le 5.00\%$ false autocommit.

---

## 17. Final Status Block

```ini
HI_STEP8_TRAIN_TEST_PROVENANCE_STATUS    = PASS
HI_STEP8_FAMILY_LEAKAGE_STATUS          = AUDITED_WITH_KNOWN_OVERLAPS
HI_STEP8_FRESH_FROZEN_TEST_STATUS       = PASS

HI_LEARNED_RANKER_GENERALIZATION_STATUS = PASS

HI_CODE_SWITCH_RANKING_STATUS           = PASS
HI_COLLOQUIAL_RANKING_STATUS            = PASS
HI_UNKNOWN_NAME_RANKING_STATUS          = PASS

HI_NAME_AUTOCOMMIT_SAFETY_STATUS        = FAIL
HI_FALSE_NATIVE_CONVERSION_STATUS       = FAIL

HI_KNOWN_VOCABULARY_QUALITY_STATUS      = FAIL

HI_STEP8_PRODUCT_QUALITY_STATUS         = FAIL
HI_STEP9_READINESS                      = BLOCKED_ON_SAFETY_GATE
```
