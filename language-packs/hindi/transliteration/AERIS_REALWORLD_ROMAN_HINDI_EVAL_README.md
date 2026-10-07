# AERIS_REALWORLD_ROMAN_HINDI_EVAL Provenance & Specification

- **File**: `AERIS_REALWORLD_ROMAN_HINDI_EVAL.tsv`
- **Version**: `v1.0-frozen`
- **Row Count**: `309`
- **SHA-256**: `ff7a3f94341d637d60d4f45cfcb6d6f852dfc544fbf8f0471a97fe5150443fa1`
- **License**: `CC0-1.0`
- **Created**: 2026-09-04
- **Companion DEV Set**: `AERIS_HARDCASE_DEV_ROMAN_HINDI.tsv` (360 rows, zero overlap)

## Purpose & Scope

This evaluation set measures real-world Hindi transliteration quality under informal Indian typing conditions.
It tests colloquial patterns that frequently fail algorithmic or formal dictionary transliterators:
- Colloquial vowel shortening (e.g. `nhi` → `नहीं`, `hu` → `हूँ`, `karege` → `करेंगे`)
- Long vowel spellings (e.g. `gaand` → `गांड`, `haan` → `हाँ`)
- Nasalized vowel colloquialisms (e.g. `gaon` → `गाँव`, `chhaon` → `छाँव`, `dhuan` → `धुआँ`)
- SMS abbreviations (e.g. `kyu` / `kyun` → `क्यों`, `kb` → `कब`, `kaisa` → `कैसा`)
- Hinglish loanwords (e.g. `meeting` → `मीटिंग`, `office` → `ऑफिस`, `problem` → `प्रॉब्लम`)
- Phonetic misspellings (e.g. `bohut` → `बहुत`, `achha` → `अच्छा`, `koshish` → `कोशिश`)
- Slang and conversational terms (e.g. `bakchodi` → `बकचोदी`, `chutiya` → `चूतिया`)
- Indian names (e.g. `rahul` → `राहुल`, `priya` → `प्रिया`)
- Consonant clusters and samyuktakshars (e.g. `prashasan` → `प्रशासन`, `vyavastha` → `व्यवस्था`)
- Aspiration variations (e.g. `karna` / `karana` → `करना`, `samajhna` → `समझना`)
- V / W interchange (e.g. `wapas` / `vapas` → `वापस`, `vivah` / `wiwah` → `विवाह`)
- A / AA variation (e.g. `kaam` → `काम`, `raat` → `रात`)
- U / OO variation (e.g. `chup` / `choop` → `चुप`, `sukh` → `सुख`)
- I / EE variation (e.g. `kitab` / `keetaab` → `किताब`, `kiran` → `किरण`)
- Nasalization ambiguity (e.g. `main` → `मैं`, `mein` → `में`, `hai` → `है`, `hain` → `हैं`)
- Sentence context evaluation (e.g. preceded by context words)

## Strict Benchmark Governance Rules

1. **FROZEN UNTOUCHED BENCHMARK**:
   This evaluation benchmark must NEVER be consumed by:
   - Neural model training or fine-tuning
   - Student model distillation
   - Deterministic rank-weight calibration
   - Direct curated lexicon memorization
   - Debugging test bugfix feedback loops

2. **Zero Overlap Invariant**:
   - Zero overlap with `AERIS_HARDCASE_DEV_ROMAN_HINDI.tsv` (asserted at build/test time)
   - Zero overlap with `AERIS_DEV_ROMAN_HINDI.tsv`
   - Every `latin_token` in this evaluation set is strictly absent from the tuning corpus

3. **Required Evaluation Metrics**:
   - Per-category Top-1 accuracy
   - Overall Top-1 accuracy (Target: ≥ 90%)
   - Top-3 accuracy (Target: ≥ 97%)
   - Mean Reciprocal Rank (MRR)
   - Invalid Unicode sequences (Target: 0)
   - Latin character leakage (Target: 0)
