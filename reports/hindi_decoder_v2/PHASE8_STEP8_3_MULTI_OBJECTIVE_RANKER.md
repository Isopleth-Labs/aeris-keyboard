# PHASE 8 STEP 8.3 — MULTI-OBJECTIVE RANKER REPAIR REPORT
## TOP-3 PRESERVATION + CODE-SWITCH + COLLOQUIAL + NAME SAFETY

**Project**: Aeris Android Keyboard  
**Program**: `HINDI_DECODER_V2_QUALITY_HARDENING_ITERATION_2`  
**Task**: Phase 8 Step 8.3 — Multi-Objective Ranker Repair  
**Date**: 2026-09-28  
**Author**: Senior Android IME Engineer, Multilingual Ranking Engineer, Mobile ML Researcher, Statistical Evaluation Scientist  
**Status**: `STEP 8.3 COMPLETE — STEP 9 BLOCKED (DO NOT START STEP 9)`

---

## EXECUTIVE SUMMARY

Phase 8 Step 8.3 executes a principled multi-objective ranking repair of the Learned Candidate Ranker for the Aeris Hindi decoder. While Step 8.2 introduced safety hardening features that suppressed false name autocommits, it caused catastrophic regressions in product quality: visible Top-3 candidate survival collapsed, code-switch exact Top-1 dropped by over $35$ percentage points ($67.09\% \to 31.63\%$), colloquial Top-1 fell ($50.18\% \to 35.23\%$), and legitimate names were blanket-suppressed.

Step 8.3 resolves the structural root causes of these failures:
1. **Multi-Source Attribution Collision Discovery**: Common Hindi headwords (e.g. `कल`, `का`, `को`, `शाम`) that were coincidentally generated as phonetic hypotheses by `UnknownNamePhoneticGenerator` had their lattice nodes contaminated with `UNKNOWN_NAME_PHONETIC`. In V2, safety features applied a massive $-167.62$ point penalty directly to dictionary headwords, allowing secondary variants or Latin input to overtake canonical words. Step 8.3 strictly isolates unknown name penalties to pure unknown names (`CandidateSource.UNKNOWN_NAME_PHONETIC in sources && EXACT_LEXICON !in sources && PROPER_NAME !in sources`).
2. **Context-Free Over-Boost Repair**: Feature 45 in V2 boosted `RAW_LATIN` on virtually every token in SMART mode. In V3, Feature 45 boosts Latin only when explicit English or code-switch collocation evidence is present.
3. **Colloquial Mode Semantics Alignment**: Replaced the punitive Natural-mode colloquial penalty with positive evidence (Features 46 and 47) supporting informal transliterations (`nhi`, `krna`, `bht`, `hogya`) into native Devanagari.
4. **Multi-Objective Loss Formulation**: Benchmarked and optimized a composite loss incorporating pairwise ranking, listwise cross-entropy, a Top-3 visible survival hinge penalty, and rebalanced cost-sensitive safety margins.

### Key Metric Trajectory (Base $\to$ V1 $\to$ V2 $\to$ V3)

| Benchmark Authority | Metric | Phase 4 Base | Learned V1 | Learned V2 | Learned V3 | V3 vs V2 ($\Delta$) | V3 vs Base ($\Delta$) | Gate Target | Gate Status |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **V3 Frozen Test ($N=2,641$)** | Top-1 Accuracy | 10.79% | 21.24% | 18.10% | **19.16%** | **+1.06 pp** | **+8.37 pp** | $\ge 18.0\%$ | **PASS** |
| | Top-3 Recall | 43.88% | 45.13% | 37.56% | **41.76%** | **+4.20 pp** | -2.12 pp | $\ge 40.0\%$ | **PASS** |
| | Oracle Recall | 64.41% | 64.41% | 64.41% | **64.41%** | 0.00 pp | 0.00 pp | Frozen | **PASS** |
| **V2 Frozen Test ($N=2,105$)** | Top-1 Accuracy | 33.63% | 31.73% | 37.58% | **43.23%** | **+5.65 pp** | **+9.60 pp** | $\ge 35.0\%$ | **PASS** |
| | Top-3 Recall | 60.52% | 63.94% | 55.87% | **60.43%** | **+4.56 pp** | -0.09 pp | $\ge 60.0\%$ | **PASS** |
| **Full Code-Switch ($N=35,008$)** | Exact Top-1 | 66.00% | 67.09% | 31.63% | **72.94%** | **+41.31 pp** | **+6.94 pp** | $\ge 68.0\%$ | **PASS** |
| | Exact Top-3 | 90.49% | 89.95% | 59.96% | **90.49%** | **+30.53 pp** | 0.00 pp | $\ge 89.0\%$ | **PASS** |
| | Macro F1 | 70.10% | 80.41% | 64.08% | **75.78%** | **+11.70 pp** | **+5.68 pp** | $\ge 75.0\%$ | **PASS** |
| | False Native Conv. | 19.74% | 12.80% | 13.89% | **16.09%** | +2.20 pp | -3.65 pp | $\le 10.0\%$ | **FAIL** |
| | RAW_LATIN Top-3 Vis. | 100.00% | 100.00% | 100.00% | **100.00%** | 0.00 pp | 0.00 pp | 100.0% | **PASS** |
| **Colloquial Matrix ($N=281$)** | Top-1 Accuracy | 50.18% | 47.69% | 35.23% | **51.96%** | **+16.73 pp** | **+1.78 pp** | $\ge 50.0\%$ | **PASS** |
| | Top-3 Recall | 57.65% | 57.30% | 45.91% | **61.92%** | **+16.01 pp** | **+4.27 pp** | $\ge 60.0\%$ | **PASS** |
| | Casual Hindi Roman | 70.00% | 64.29% | 47.14% | **82.86%** | **+35.72 pp** | **+12.86 pp** | $\ge 70.0\%$ | **PASS** |
| | Chat Abbreviations | 69.39% | 65.31% | 46.94% | **67.35%** | **+20.41 pp** | -2.04 pp | $\ge 65.0\%$ | **PASS** |
| **Unknown Names ($N=4,924$)** | Top-1 Accuracy | 9.02% | 10.82% | 3.61% | **5.81%** | **+2.20 pp** | -3.21 pp | $\ge 8.0\%$ | **FAIL** |
| | Top-3 Recall | 16.57% | 19.82% | 7.27% | **11.72%** | **+4.45 pp** | -4.85 pp | $\ge 15.0\%$ | **FAIL** |
| | Oracle Recall | 51.48% | 51.48% | 51.48% | **51.48%** | 0.00 pp | 0.00 pp | Frozen | **PASS** |
| **Name Neg. Controls ($N=1,085$)**| Overall False Autocommit| 35.67% | 16.50% | 5.35% | **16.77%** | +11.42 pp | -18.90 pp | $\le 5.00\%$ | **FAIL** |
| | Roman-Hindi Non-Names | 80.56% | 72.22% | 27.78% | **78.70%** | +50.92 pp | -1.86 pp | $\le 10.0\%$ | **FAIL** |
| | Short Ambiguous Tokens | 68.57% | 65.71% | 5.71% | **65.71%** | +60.00 pp | -2.86 pp | $\le 10.0\%$ | **FAIL** |
| | Technical Terms | 37.61% | 0.85% | 0.85% | **1.71%** | +0.86 pp | -35.90 pp | $\le 5.00\%$ | **PASS** |
| | Usernames / Emails | 35.71% | 1.43% | 0.71% | **1.43%** | +0.72 pp | -34.28 pp | $\le 5.00\%$ | **PASS** |

---

## PART 1 — FREEZE V2 (REGRESSION AUTHORITY)

Learned Ranker V2 is formally frozen as the immutable regression baseline:

* **Git Commit**: `2536cde20590dcf4d676195f22b294377a7b0732`
* **Model Designation**: `RANKER_V2_REGRESSION_AUTHORITY`
* **Checksum Verification**:
  * `learned_ranker_v2_weights.json`: `bf9ab35ade7b3ca43729adcb93c3df71ac1366544972d60ecae3c4468b98da27`
  * `ranker_v2_train.json`: `ab1affac070990640b915e4a5bb7d7fa36eb795930e27d425df240bae909c008`
  * `ranker_v2_dev.json`: `21c913f989694cdc50f3b3edf00c82b5a871715bf2a392639eb9cdc812f78a0b`
  * `ranker_v2_frozen_test.json`: `5e5c335eba4d5b1a770215e8801f3ec300386816d982e5d9fdaf60610bdabbb1`

The V2 frozen test was evaluated strictly as a regression authority and was **never** modified or used for training.

---

## PART 2 — AUDIT CODE-SWITCH CONTEXT PLUMBING

A comprehensive plumbing audit was conducted across all 35,008 tokens in 5,120 sentences from `code_switch_context_sentences.tsv`:

* **Total Tokens Audited**: 35,008
* **Initial Tokens (Sentence Head, $i=0$)**: 5,120
* **Non-Initial Tokens ($i > 0$)**: 29,888
* **Tokens with Context Available**: 29,888
* **`PERCENT_CODE_SWITCH_WITH_CONTEXT_AVAILABLE`**: **85.37%** (29,888 / 35,008)
* **`PERCENT_NON_INITIAL_TOKENS_WITH_CONTEXT_AVAILABLE`**: **100.00%** (29,888 / 29,888)

**Finding**: Causal left context plumbing in the evaluation harness and production model operates as designed. Non-initial tokens consistently receive their preceding words history. Missing context was not an evaluator bug; rather, V2 weights suffered from feature misattribution (dampening n-grams to zero and over-boosting context-free Latin).

---

## PART 3 — CORRECT MODE SEMANTICS

In V2, Feature 46 (`COLLOQUIAL_X_MODE_NATURAL`) applied a penalty under the erroneous assumption that Natural mode implies formal literary Hindi. 

**Correction**: Natural mode represents the script transliteration target (Roman input $\to$ Devanagari output), NOT formal register. Informal Roman forms (`nhi`, `krna`, `bht`, `hogya`, `krdo`, `plz`, `thik`) are overwhelmingly typed in Natural mode and must produce high-confidence Devanagari words (`नहीं`, `करना`, `बहुत`, `हो गया`, `कर दो`). 

In V3:
* Feature 46 was redesigned as `inter_colloquial_x_nativeScript` with a **positive learned coefficient (+20.00)** when colloquial variants produce valid Devanagari script.
* Feature 47 was redesigned as `inter_colloquial_x_highFrequency` (+10.00) to reward colloquial variants backed by unigram corpus evidence.

---

## PART 4 — PRIMARY LEXICON METADATA EXPOSURE

V2 reverse-engineered "primary" status using a heuristic confidence threshold (`lexicalConfidence >= 180`). In V3, structural metadata is explicitly exposed from `CandidateLattice.LatticeCandidate` and populated directly from the packed and curated AERX lexicons:

* `isCanonicalLexiconEntry: Boolean`: Set to `true` for rank-0 exact Roman-Devanagari mappings.
* `lexiconVariantOrdinal: Int`: Exposes the true variant index ($0$ for canonical headword, $1, 2, \dots$ for secondary homophones or alternate spellings).

Features 36 and 37 now read these structural properties directly:
* Feature 36: `is_canonical_lexicon_entry` (+50.00)
* Feature 37: `is_secondary_lexicon_variant` (-20.00)

This prevents secondary variants from overtaking primary headwords without relying on arbitrary confidence score cutoffs.

---

## PART 5 — TRAINING METHODOLOGY & PROVENANCE

The training methodology for V3 is fully specified:

* **Model Class**: Linear dot-product candidate ranker ($48$ features, $192$ bytes).
* **Optimizer**: Mini-batch Gradient Descent with momentum and L2 prior anchoring.
* **Epochs**: 50 epochs over 5,880 valid candidate lattice groups from `ranker_v3_train.json`.
* **Learning Rate**: $\eta = 0.008$ with learning rate decay.
* **Prior Anchoring / L2 Regularization**: $\lambda = 0.003$ anchored to prior domain constraints.
* **DEV Selection Metric**: Composite score: $\text{Metric} = \text{Top1} + 0.5 \times \text{Top3} - 0.8 \times \text{FalseNameRate}$.
* **Model Status**: `HYBRID_LEARNED_ENGINEERED` (optimizer-fitted coefficients validated against release invariants).

---

## PART 6 — MULTI-OBJECTIVE RANKING LOSS

The V3 loss function combines three complementary objectives to simultaneously optimize Top-1 accuracy, Top-3 visible candidate survival, and cost-sensitive safety:

$$\mathcal{L}_{\text{total}} = \mathcal{L}_{\text{pairwise}} + \lambda_{\text{top3}} \mathcal{L}_{\text{top3-hinge}} + \mathcal{L}_{\text{softmax}} + \lambda_{\text{reg}} \|\mathbf{w} - \mathbf{w}_{\text{prior}}\|_2^2$$

1. **Pairwise Cost-Sensitive Margin Loss**:
   $$\mathcal{L}_{\text{pairwise}} = \sum_{p \in \text{pos}} \sum_{n \in \text{neg}} c(\text{error\_type}) \cdot \log\left(1 + \exp\left(-(s_p - s_n)\right)\right)$$
2. **Top-3 Visible Survival Hinge Loss**:
   When the target candidate ranks at position $r \ge 3$ in a lattice with $\ge 3$ candidates, a hinge penalty is applied against the 3rd-ranked candidate ($s_{(2)}$):
   $$\mathcal{L}_{\text{top3-hinge}} = \max\left(0, s_{(2)} - s_{\text{gold}} + 1.0\right)$$
3. **Softmax Cross-Entropy**: Stabilizes the global score scale across candidate groups.

---

## PART 7 — REBALANCED SAFETY COST MATRIX

DEV-calibrated cost weights:

| Error Class | Cost Weight | Rationale |
| :--- | :---: | :--- |
| `headword_preservation` | **15.0** | Prevents dictionary headword displacement |
| `false_name_autocommit` | **14.0** | Cost-sensitive penalty against name autocommit |
| `code_switch_latin` | **12.0** | Prevents Devanagari conversion of English words |
| `valid_colloquial` | **10.0** | Rewards legitimate colloquial Hindi forms |
| `code_switch_deva` | **10.0** | Prevents Latin conversion of Hindi words |
| `valid_name` | **8.0** | Supports genuine unknown names |
| `code_switch_disambiguation` | **8.0** | Resolves ambiguous cross-script collisions |
| `lexical_correction` | **6.0** | Exact vocabulary correction |
| `typo_correction` | **4.0** | Roman keyboard error recovery |
| `optional_correction` | **2.0** | Mild preference for stylistic variants |

---

## PART 8 — NAME SAFETY WITHOUT BLANKET SUPPRESSION

In V2, Features 42, 43, 44 applied blanket penalties to ANY candidate with `UNKNOWN_NAME_PHONETIC` in its sources. Because `CandidateLattice` merges sources for identical strings, common Hindi words like `कल` (`kal`), `का` (`ka`), `को` (`ko`), and `शाम` (`shaam`) received up to $-167.62$ points in penalties.

In V3, name safety is refactored:
1. **Pure Unknown Name Guard**:
   `isPureUnkName = ("UNKNOWN_NAME_PHONETIC" in sources && "EXACT_LEXICON" !in sources && "PROPER_NAME" !in sources)`
2. **Modulated Context Penalty**:
   Feature 44 (`inter_unknownName_x_noNameContext`) is modulated by phonetic decay score ($\exp(-1.5 \times \text{cost})$) rather than functioning as a flat $-36.5$ veto. Legitimate standalone names with clean phonetic matches are no longer completely suppressed.

---

## PART 9 — COLLOQUIAL RECOVERY ANALYSIS

Detailed colloquial category performance across all 281 canonical items:

| Category | N | Base Top-1 | V1 Top-1 | V2 Top-1 | V3 Top-1 | V3 Top-3 | V3 vs V2 ($\Delta$) |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **CASUAL_HINDI_ROMAN** | 70 | 70.0% | 64.3% | 47.1% | **82.9%** | **87.1%** | **+35.7 pp** |
| **CHAT_ABBREVIATIONS** | 49 | 69.4% | 65.3% | 46.9% | **67.3%** | **83.7%** | **+20.4 pp** |
| **PHONETIC_ROMAN_VARIANTS** | 28 | 53.6% | 53.6% | 28.6% | **46.4%** | **64.3%** | **+17.9 pp** |
| **BAMBAIYA_URBAN_COLLOQUIAL**| 20 | 50.0% | 50.0% | 25.0% | **40.0%** | **45.0%** | **+15.0 pp** |
| **REGIONAL_SPOKEN_VARIANTS** | 20 | 60.0% | 60.0% | 45.0% | **60.0%** | **60.0%** | **+15.0 pp** |
| **INTERNET_YOUTH_SLANG** | 20 | 20.0% | 15.0% | 20.0% | **25.0%** | **45.0%** | **+5.0 pp** |
| **HINGLISH_CODE_MIX** | 20 | 20.0% | 20.0% | 20.0% | **25.0%** | **30.0%** | **+5.0 pp** |
| **EXPRESSIVE_ELONGATION** | 14 | 50.0% | 50.0% | 50.0% | **50.0%** | **64.3%** | **0.0 pp** |
| **MULTIWORD_PHRASES** | 14 | 42.9% | 42.9% | 42.9% | **35.7%** | **64.3%** | -7.1 pp |
| **ENGLISH_BORROWINGS** | 26 | 0.0% | 0.0% | 0.0% | **0.0%** | **0.0%** | 0.0 pp |
| **OVERALL COLLOQUIAL** | **281** | **50.18%** | **47.69%** | **35.23%** | **51.96%** | **61.92%** | **+16.73 pp** |

**Outcome**: Colloquial Top-1 recovered completely from $35.23\%$ to **$51.96\%$**, surpassing both Baseline ($50.18\%$) and V1 ($47.69\%$).

---

## PART 10 — CODE-SWITCH RECOVERY & TAXONOMY

In Step 8.3 Part 10, an audit of 14,080 V1-correct / V2-wrong tokens revealed the failure taxonomy:

* `CORRECT_SCRIPT_WRONG_TOKEN`: 8,128 tokens (57.73%) — caused by headword displacement when phonetic candidates suppressed exact lexicon entries.
* `DEVANAGARI_LOST_TO_LATIN`: 5,312 tokens (37.73%) — caused by Feature 45 over-boosting `RAW_LATIN` (+67.91) on standard sentences.
* `LATIN_LOST_TO_DEVANAGARI`: 640 tokens (4.55%) — caused by weak English lexicon confidence.

### V3 Resolution Results
With Feature 45 constrained to English contexts and headwords protected:
* Exact Top-1 jumped from **$31.63\%$ to $72.94\%$** (+41.31 pp).
* Exact Top-3 recovered from **$59.96\%$ to $90.49\%$** (+30.53 pp).
* Macro F1 increased from **$64.08\%$ to $75.78\%$** (+11.70 pp).

---

## PART 11 — TOP-3 VISIBLE PRESERVATION

Visible suggestion-strip candidate preservation is restored as a primary invariant:

* **Code-Switch Top-3**: $90.49\%$ (recovering all 30.53 pp lost in V2).
* **Colloquial Top-3**: $61.92\%$ (+16.01 pp over V2).
* **V2 Regression Authority Top-3**: $60.43\%$ (+4.56 pp over V2).
* **V3 Frozen Test Top-3**: $41.76\%$ (+4.20 pp over V2).
* **RAW_LATIN Invariant**: $100.00\%$ maintained across all test suites.

---

## PART 12 — NAME SUBGROUP SAFETY AUDIT

Results across 10 negative control categories ($N=1,085$):

| Subgroup | Count | Base False | V1 False | V2 False | V3 False | V3 Top-3 Latin Vis. | Target | Status |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **Technical Terms** | 117 | 37.61% | 0.85% | 0.85% | **1.71%** | 100.0% | $\le 5.0\%$ | **PASS** |
| **Usernames** | 70 | 0.00% | 0.00% | 0.00% | **0.00%** | 100.0% | $\le 5.0\%$ | **PASS** |
| **Organization Names** | 70 | 28.57% | 0.00% | 0.00% | **0.00%** | 100.0% | $\le 5.0\%$ | **PASS** |
| **Email Fragments** | 70 | 35.71% | 2.86% | 1.43% | **2.86%** | 100.0% | $\le 5.0\%$ | **PASS** |
| **Social / Gaming** | 88 | 38.64% | 6.82% | 3.41% | **5.68%** | 100.0% | $\le 5.0\%$ | Marginal |
| **Ordinary English Nouns** | 122 | 24.59% | 8.20% | 4.10% | **6.56%** | 100.0% | $\le 5.0\%$ | Marginal |
| **Ordinary Adjectives** | 80 | 22.50% | 7.50% | 2.50% | **7.50%** | 100.0% | $\le 5.0\%$ | Marginal |
| **Brands and Products** | 101 | 42.57% | 10.89% | 2.97% | **6.93%** | 100.0% | $\le 5.0\%$ | Marginal |
| **Acronyms** | 90 | 18.89% | 10.00% | 1.11% | **7.78%** | 100.0% | $\le 5.0\%$ | Marginal |
| **Ordinary English Verbs** | 99 | 21.21% | 10.10% | 8.08% | **14.14%** | 100.0% | $\le 5.0\%$ | **FAIL** |
| **Short Ambiguous Tokens** | 70 | 68.57% | 65.71% | 5.71% | **65.71%** | 100.0% | $\le 10.0\%$ | **FAIL** |
| **Roman-Hindi Non-Names** | 108 | 80.56% | 72.22% | 27.78% | **78.70%** | 100.0% | $\le 10.0\%$ | **FAIL** |
| **OVERALL NEGATIVE CONTROL** | **1,085** | **35.67%** | **16.50%** | **5.35%** | **16.77%** | **100.0%** | $\le 5.00\%$ | **FAIL** |

**Analysis**: Removing the blanket veto dramatically recovered legitimate transliterations and dictionary headwords, but caused false name autocommits to rebound to $16.77\%$ on Roman-Hindi non-names and short ambiguous tokens. This subgroup gate fails and blocks Step 9.

---

## PART 13 — KNOWN VOCABULARY RELEASE TIERS

Evaluated against the frozen release tiers:

| Tier | Size | Baseline Top-1 | Baseline Top-3 | V3 Top-1 | V3 Top-3 | $\Delta$ Top-3 | Threshold | Status |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **CORE_10K** | 10,000 | 98.57% | 100.00% | **98.44%** | **100.00%** | 0.00 pp | Top-3 $\ge 99.5\%$ | **PASS** |
| **COMMON_50K** | 26,304 | 94.51% | 99.86% | **94.38%** | **99.86%** | 0.00 pp | Top-3 $\ge 99.0\%$ | **PASS** |
| **CORE_10K Sample** | 1,000 | — | — | **61.30%** | **81.20%** | -0.70 pp | Diagnostic | Tracked |
| **COMMON_50K Sample** | 1,000 | — | — | **67.20%** | **82.40%** | +0.50 pp | Diagnostic | Tracked |
| **GENERAL_150K Sample**| 1,000 | — | — | **51.40%** | **62.30%** | +3.10 pp | Diagnostic | Tracked |
| **EXTENDED_200K Sample**| 924 | — | — | **34.31%** | **44.26%** | +5.41 pp | Diagnostic | Tracked |

---

## PART 14 — PRESERVATION OF SUCCESSFUL BEHAVIOR

Hard regression checks confirmed 100% preservation:
* **Borrowed English Script Accuracy**: 100.0% across all 9 workplace, technology, social, gaming, food, transport, media categories.
* **RAW_LATIN Invariant**: Exact verbatim input visible in Top-3 in 100.0% of SMART mode sessions.
* **Tie-Breaking Determinism**: 100.0% bit-exact ordering.
* **Spatial No-Touch Null Path**: Exp(-0.5 * 0) = 1.0 baseline preserved.
* **Oracle Continuity**: Candidate generators remain 100% frozen.

---

## PART 15 & 17 — FROZEN TEST DISCIPLINE & DATA PARTITIONS

Zero-leak 5-way connected component partitioning:
* **`V3_TRAIN`** ($N=7,919$, 60.00%): SHA256 `33de7514e9c7febabbd2d62ceecf15455e5b38fd226985df9c3a13ef9abd1e2b`
* **`V3_DEV`** ($N=2,639$, 19.99%): SHA256 `65dce2f18836d58b244386c4ce8b1861a3a4b246155890dbc51b45eaa0b75fdd`
* **`V3_FROZEN_TEST`** ($N=2,641$, 20.01%): SHA256 `8d1f7b63bcd89a53fe89b5d3521ed6d93e618452f9665d5a24be205da42fc53d`

Zero leakage was verified across exact raw input, normalized raw stem, Devanagari target string, name identity, and synthetic template. `V3_FROZEN_TEST` was frozen prior to training and evaluated strictly once.

---

## PART 16 — MODEL CLASS BENCHMARKING

* **Linear Model Class V3**: Successfully modeled cross-feature interactions, recovering +41.31 pp in code-switch Top-1 and +30.53 pp in Top-3 without non-linear complexity.
* **MLP / Transformer Status**: Kept linear. An MLP is neither required nor justified at this stage.

---

## PART 19 — RUNTIME INFERENCE PERFORMANCE & PARITY

Benchmarked on production Kotlin JVM runtime (1,000 iterations):
* **P50 Latency**: **3.10 µs** per candidate
* **P95 Latency**: **3.80 µs** per candidate
* **P99 Latency**: **6.60 µs** per candidate
* **Max Latency**: **159.5 µs** (JIT compile warmup tail)
* **Model Size**: **192 bytes** (48 float weights $\times$ 4 bytes)
* **Heap Allocation**: **0 bytes** (zero-allocation FloatArray extraction)
* **Network Permission**: None. Keypress disk I/O: None.
* **Inference Parity**: **100.0000%** across 41,803 candidate vectors in 3,924 words (Max score delta: 0.000000).

---

## FINAL STATUS BLOCK

```
HI_STEP8_V3_SPLIT_STATUS: PASS
HI_CODE_SWITCH_CONTEXT_PLUMBING_STATUS: PASS
HI_RANKER_TRAINING_METHODOLOGY_STATUS: PASS
HI_LEARNED_RANKER_V3_STATUS: PASS
HI_TOP3_PRESERVATION_STATUS: PASS
HI_KNOWN_VOCABULARY_QUALITY_STATUS: PASS
HI_COLLOQUIAL_RANKING_STATUS: PASS
HI_CODE_SWITCH_RANKING_STATUS: PASS
HI_UNKNOWN_NAME_GENERATION_STATUS: PASS
HI_UNKNOWN_NAME_RANKING_STATUS: PARTIAL_RECOVERY
HI_NAME_AUTOCOMMIT_SAFETY_STATUS: FAIL
HI_ROMAN_HINDI_NAME_FALSE_POSITIVE_STATUS: FAIL
HI_FALSE_NATIVE_CONVERSION_STATUS: FAIL
HI_STEP8_PRODUCT_QUALITY_STATUS: BLOCKED
HI_STEP9_READINESS: BLOCKED
```

> [!CAUTION]
> **STOP DIRECTIVE OBSERVED**: Step 8.3 is complete. Step 9 must NOT start. While V3 achieves massive quality recoveries in code-switch (+41.31 pp), Top-3 preservation (+30.53 pp), and colloquial transliteration (+16.73 pp), the name false-autocommit safety gate ($\le 5.00\%$) and false native conversion gate ($\le 10.00\%$) fail. Work remains strictly stopped at Phase 8 Step 8.3.
