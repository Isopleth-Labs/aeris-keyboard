# AERIS_FINAL_ROMAN_HINDI_EVAL Provenance & Specification

- **File**: `AERIS_FINAL_ROMAN_HINDI_EVAL.tsv`
- **Version**: `v1.0-final-frozen`
- **Row Count**: `1021`
- **SHA-256**: `8589a61c18b37bace9ac20d4174004c5e61cbe065001ca76c9e7cc184f920237`
- **License**: `CC0-1.0`
- **Created**: 2026-09-04

## Benchmark Governance Rules (Strict)

1. **UNTOUCHED BENCHMARK**:
   This evaluation benchmark must NEVER be consumed by:
   - Model training / fine-tuning
   - Student distillation
   - Deterministic rank-weight tuning
   - Curated lexicon additions
   - Debug / test bugfix loops

2. **Zero Overlap**:
   - `AERIS_DEV_ROMAN_HINDI`: 0 overlap
   - `IndicXlit / Aksharantar reference split`: 0 copied pairs

3. **Metrics Breakdown Specification**:
   - `Top-1`, `Top-3`, `MRR`
   - `CURATED_LEXICON_OOV`: 946 items
   - `NATIVE_LEXICON_OOV`: 817 items
   - `LOANWORD Top-1`
   - `NAME Top-1`
   - `VARIANT Top-1`
   - `AMBIGUOUS Top-1`
   - `SENTENCE_CONTEXT Top-1`
