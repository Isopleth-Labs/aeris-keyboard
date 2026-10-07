# Hinglish (Hindi in Latin Script) Source & Provenance Record

## 1. Metadata
- **Language Profile**: Hindi (Romanized / Colloquial)
- **BCP-47 Tag**: `hi-Latn-IN`
- **Script**: Latin (`Latn` / ISO 15924)
- **Status**: `PLANNED`

## 2. Authoritative Sources & Provenance Principles

### A. Keyboard Standard
- **Authority**: No national standard exists for Romanized Hinglish keyboard layout.
- **Base Layout**: Standard English QWERTY / Aeris Latin with customized Hinglish predictive engine.
- **Provenance Tag**: `AERIS_EXTENSION` / `PLATFORM_ADAPTATION`

### B. Unicode & CLDR
- **Unicode Version**: `17.0`
- **CLDR Version**: `48.2`
- **Transforms**: CLDR Latin-Devanagari transliteration transforms where applicable.

### C. Prediction Corpus & Romanized Lexicon
- **Dataset**: Curated Romanized Hindi Corpus & IndicCorp transliterated subsets.
- **Licensing Requirement**: Permissive commercial license (`CC0-1.0` or `MIT`). Reject `CC-BY-NC`.

### D. Transliteration & Phonetic Engine
- **Engine**: AI4Bharat IndicXlit / CLDR Latin-Devanagari phonetic mapping.
- **SPDX License**: `MIT`
