# Hindi (हिन्दी) Source & Provenance Record

## 1. Metadata
- **Language**: Hindi
- **BCP-47 Tag**: `hi-IN` / `hi-Deva-IN`
- **Script**: Devanagari (`Deva` / ISO 15924)
- **Pack Status**: `SOURCES_IDENTIFIED`
- **InScript Audit Status**: `HINDI_INSCRIPT_FROZEN` (Verified against BIS IS 16350:2016)
- **Prediction Engine Status**: `ENGINE_READY` (Architecture, UAX #29-based tokenizer, Indic normalizer, stale-result protection, safety, latency)
- **Hindi Lexical Quality**: `BOOTSTRAP` (AERIS_CURATED_BOOTSTRAP_TRAINING; open data-quality expansion task)

---

## 2. Authoritative Provenance Classifications

In strict accordance with the Aeris Provenance Framework, assets are classified into three distinct categories:
- `AERIS_CURATED_BOOTSTRAP_TRAINING`: Initial curated baseline vocabulary and training bigrams used for engine development and validation.
- `AERIS_CURATED_EVALUATION_FIXTURE`: Independent, strictly held-out evaluation datasets (e.g. public-domain literature) with verified zero contamination.
- `EXTERNAL_VERIFIED_CORPUS`: Authoritative external research corpora with verified licenses, download URLs, and pinned SHA-256 digests.

### A. Keyboard Layout & Mapping
- **Primary National Standard**: BIS IS 16350:2016 (*Enhanced InScript Keyboard Layout for Indian Scripts*)
  - **Authority**: Bureau of Indian Standards (BIS)
  - **URI**: `https://www.bis.gov.in/other/Keyboards_14062016.pdf`
  - **Provenance Tag**: `STANDARD`
- **Government Technology Specification**: MeitY TDIL / C-DAC GIST Enhanced InScript
  - **Authority**: Technology Development for Indian Languages (TDIL), Ministry of Electronics & IT
  - **URI**: `http://tdil-dc.in`
  - **Provenance Tag**: `STANDARD`
- **Mobile Ergonomic Adaptation**: Aeris 11-column mobile grid layout
  - **Provenance Tag**: `PLATFORM_ADAPTATION` (e.g. `ल` and `श` placed on unshifted Row 3)
- **Convenience / Dotted Circle Visual Rendering**:
  - **Provenance Tag**: `AERIS_EXTENSION` (Visual dotted circle `◌` display-only; pure marks committed; ZWJ/ZWNJ on Halant long-press)

### B. Character Repertoire & Normalization
- **Unicode Standard**: Unicode 17.0 (Devanagari Block `U+0900..U+097F`, Extended `U+A8E0..U+A8FF`)
  - **Authority**: Unicode Consortium
  - **URI**: `https://www.unicode.org/charts/PDF/U0900.pdf`
- **Unicode CLDR**: CLDR 48.2 (Locale data, collation, segmentation, transforms)
  - **Authority**: Unicode Consortium
  - **URI**: `https://cldr.unicode.org`

### C. Training Lexicon & Bigram Assets
- **Provenance Type**: `AERIS_CURATED_BOOTSTRAP_TRAINING`
- **Vocabulary**: 1,443 unique normalized Hindi words (`lexicon/hi_words.tsv`, SHA-256 `8d1336f26f09985dc00f1e0dfeef746fe81fe4a7acade61eaf3e3d0b8251279c`)
- **Corpus**: 173 sentences (`bigram/hi_corpus.txt`, SHA-256 `c11f052e5be254a60a04997a380ba14a48668480d660a78df3284b64e1fe42bc`)
- **Compiled Assets**:
  - `generated/hi.lex`: AERL v2 packed radix trie (SHA-256 `c2253134199666aacf16b7496d3b9add0e871c131f773529d756c9fddb093012`)
  - `generated/hi_bigram.bin`: AERB v1 sparse bigram (SHA-256 `1cac728e0d6e455d5c342074e8edd5e4199245f074d2052c34a25c390eed6bf7`)
- **Status**: `BOOTSTRAP` (Honest engine validation baseline; not production contemporary Hindi coverage)

### D. Independent Held-Out Evaluation Dataset
- **Provenance Type**: `AERIS_CURATED_EVALUATION_FIXTURE`
- **Author**: Munshi Premchand (1880–1936)
- **Work**: *Idgah* (ईदगाह, 1933)
- **Source**: Hindi Wikisource public domain transcription (`hi.wikisource.org/wiki/ईदगाह`)
- **Public Domain Rationale**: Public domain in India under the documented Indian copyright term; source/edition provenance recorded separately. (Indian Copyright Act 1957 Section 22: author deceased 1936, copyright expired December 31, 1996).
- **Corpus Statistics**: 111 sentences, 1,050 tokens, 472 unique tokens.
- **Contamination**: 0 sentences overlap with `hi_corpus.txt` (verified 100% independent).
- **Evaluation Status**: Out-of-domain literary benchmark (OOV 45.5%, Prefix Recall@3 66.4%, Next-Word Top-3 80.0%).

---

## 3. Reproducible Production Corpus Pipeline Specification

For future ingestion of contemporary external corpora (e.g. AI4Bharat IndicCorp v2):
1. **Source Dataset & Revision**: Identify authoritative metadata partition (`hi` / Hindi-labelled only; Devanagari script != Hindi).
2. **License Verification**: Verify SPDX CC0-1.0 / MIT / Apache-2.0.
3. **Artifact Recording**: Record upstream source archive URL and download SHA-256 digest.
4. **Content Filtering**: Filter for verified Hindi text, preserving valid digits, orthographic marks, and punctuation.
5. **Indic Normalization**: Apply canonical NFC, decompose precomposed nuktas for lookup, and preserve valid ZWJ/ZWNJ.
6. **Train/Eval Split**: Deterministic partition with exact and near-duplicate deduplication and formal contamination report.
7. **Lexicon Extraction**: Compile AERL v2 packed radix trie with frequency thresholding.
8. **Bigram Extraction**: Compile AERB v1 sparse bigram model with frequency thresholding.
9. **Verification**: Pinned SHA-256 verification and regression suite pass.
