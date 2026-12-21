# Aeris Keyboard — Third-Party Notices & Open Source Licenses

This document acknowledges third-party software components, datasets, and specifications utilized within the Aeris Keyboard project.

---

## 1. Runtime Libraries & Frameworks

### AndroidX Libraries & Jetpack Compose
- **Copyright:** The Android Open Source Project
- **License:** Apache License 2.0 (http://www.apache.org/licenses/LICENSE-2.0)
- **Components:** `androidx.core`, `androidx.compose.*`, `androidx.lifecycle.*`, `androidx.savedstate`

### Kotlin & Kotlin Coroutines
- **Copyright:** JetBrains s.r.o. and Kotlin project contributors
- **License:** Apache License 2.0 (http://www.apache.org/licenses/LICENSE-2.0)
- **Components:** `org.jetbrains.kotlin.*`, `kotlinx.coroutines`

### ONNX Runtime Mobile
- **Copyright:** Microsoft Corporation
- **License:** MIT License (https://opensource.org/licenses/MIT)
- **Components:** `com.microsoft.onnxruntime:onnxruntime-android`

---

## 2. Standards & Linguistic References

### Unicode Consortium
- **Standard:** Unicode 17.0+ / CLDR 48.2+
- **License:** Unicode License Agreement (https://www.unicode.org/copyright.html)
- **Usage:** Character repertoire, BCP-47 locale metadata, script normalization, and segmentation boundaries.

### Bureau of Indian Standards (BIS)
- **Standard:** BIS IS 16350:2016 (Indian Standard for Enhanced InScript Keyboard Layout)
- **Authority:** MeitY TDIL / C-DAC GIST
- **Usage:** Canonical layout mapping definitions for Devanagari and Indic scripts.

### AI4Bharat IndicCorp & IndicXlit
- **IndicCorp v2:** CC0-1.0 Public Domain Dedication.
- **IndicXlit:** MIT License.
- **Usage:** Transliteration training references and token frequency data. Note: Old IndicCorp v1 (CC-BY-NC 4.0) is strictly prohibited.

---

## 3. Restricted & Private Assets

### Transliteration datasets and derived lexicons

The raw training archives remain outside Git. The repository contains derived lexicons, model exports, calibration data and evaluation examples. Retain the applicable upstream notices independently of the code license. See the [asset audit](docs/security/PUBLICATION_REVIEW.md) for evidence and unresolved scope.

- [AI4Bharat Aksharantar](https://huggingface.co/datasets/ai4bharat/Aksharantar/blob/e418c1fc928d9f5393af33268472cf20c1891be8/README.md), Madhani et al. (2022). Aeris filters, normalizes and groups transliteration pairs. The dataset card specifies [CC BY](https://creativecommons.org/licenses/by/4.0/) for manually collected data and [CC0](https://creativecommons.org/publicdomain/zero/1.0/) for mined packaging. This includes pairs mined from IndicCorp and Samanantar. The latter also occur in the tracked Marathi lexicon. No standalone Samanantar corpus is authorized for publication.
- [Google Research Dakshina](https://github.com/google-research-datasets/dakshina), Roark et al. (2020), [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). Hindi and Marathi lexicon entries include filtered, normalized, regrouped and scored data. Preserve attribution, source and license links, the modification notice and applicable ShareAlike terms when distributing adaptations.
- [Wikidata](https://www.wikidata.org/wiki/Wikidata:Licensing), CC0 for structured data.
- Stopwords ISO lists with Aeris variants. Retain the [Hindi](docs/licenses/stopwords-hi.txt) and [Marathi](docs/licenses/stopwords-mr.txt) MIT notices.
