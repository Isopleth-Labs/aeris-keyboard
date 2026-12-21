# Repository visibility review · 21 December 2026

The original review covered a private repository. The owner later authorized public visibility. On 21 December 2026 GitHub reported public access and active protection on main. The audit below documents remaining risks. It does not grant public distribution rights. No Play release or model replacement is involved.

## Repository and CI

The initial inventory covered the 18 remote branches and one tag advertised by GitHub. Separate local audit refs protected a divergent local tag. Across 44 commits up to the diagnostic change on PR #28, there were 1,249 distinct file blobs plus a gitlink. The gitlink records a commit ID only. No private key, signing store, local.properties, APK, raw archive, Arrow or Parquet dataset was identified in that inventory. Small training, evaluation and calibration fixtures and derived model assets are tracked.

The two Gitleaks results in the initial history were the same tokenizer version in the Kotlin compiler and provenance metadata. The version is public metadata. The checked Actions logs also had no Gitleaks findings. The initial Actions inventory returned no stored artifacts. These are bounded checks. Neither a text scan nor a repository setting guarantees that screenshots and binary files contain no private material.

Historical commit metadata and contact files contain addresses that are now publicly visible. Changing a tip commit cannot redact older objects. Keep private contact information, raw data, original screenshots, device captures and scan output out of review reports. Before any future visibility change, recheck all refs, PR discussions, media, caches, artifacts and retained logs. [GitHub visibility guidance](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/managing-repository-settings/setting-repository-visibility) explains how Actions history becomes visible.

## Data and model evidence

[Aksharantar revision e418c1f](https://huggingface.co/datasets/ai4bharat/Aksharantar/tree/e418c1fc928d9f5393af33268472cf20c1891be8) listed the following SHA-256 values. The three non-Hindi archives matched local bytes, and the extracted train JSON files matched their archive members. For Hindi the packaged digest matched the [training manifest](../../language-packs/hindi/transliteration/TRAINING_DATA_MANIFEST.json).

| Archive | SHA-256 |
| --- | --- |
| guj.zip | 2b83105a76c8d9b93007fc6fb6b5593b9ef45e0ae7d753036fe7a2c82a4b6208 |
| hin.zip | 208c2d1b128234e6dc777b750779b4f5e6214ab43244039349b530bf9868bdaf |
| mar.zip | 47aab4119094f44e907d017a26aff5a33590bb42e115f19e79b957c5eb0056ef |
| pan.zip | d4d13450866a02974fd887f124ec73bcd5afe71d3c2c859bb0e9faab2d95b48d |

All 1,065 Marathi pairs matched the local construction table whose digest matched the [production manifest](../../reports/phase3i_marathi_production_adoption/MARATHI_PRODUCTION_LEXICON_V1_MANIFEST.json). All 49 Samanantar-tagged pairs matched mined pairs in the pinned Marathi training file. The [upstream card](https://huggingface.co/datasets/ai4bharat/Aksharantar#licensing-information) distinguishes mined packaging from rights to underlying text. Treat the 80 AK-Freq records conservatively as requiring attribution despite the local table's MIT label. An isolated occurrence of a source name inside a packed word index cannot establish provenance.

The Marathi and Hindi lexicons respectively carry 731 and 77 Dakshina provenance tags. Preserve the [third-party terms and notices](../../THIRD_PARTY_NOTICES.md) for adaptations. The [Dakshina dataset](https://github.com/google-research-datasets/dakshina#license) carries CC BY-SA 4.0 terms. Before any further distribution resolve the applicable ShareAlike scope for mixed lexicons, pin the remaining source revisions and link each exported checkpoint to its actual training mixture and teacher. IndicXlit software licensing alone cannot clear every checkpoint, evaluation record or table. No frozen model, weight or decoder parameter was edited.

## Reproducing the Gujarati CI discrepancy

The [diagnostic run](https://github.com/Isopleth-Labs/aeris-keyboard/actions/runs/50811908964) lost the expected Gujarati form in the third beam slot for the synthetic input `abhaar`. In a disposable checkout before the fix, the ordinary x64 CPU sessions passed with the target in third place. Setting `session.x64quantprecision` to `1` in both encoder and decoder reproduced the exact failing top three locally. This demonstrates sensitivity to integer matrix multiplication precision. The hosted CPU kernel was not independently identified. See [ONNX Runtime session settings](https://github.com/microsoft/onnxruntime/blob/main/include/onnxruntime/core/session/onnxruntime_session_options_config_keys.h).

PR #28 normalizes the exact Gujarati spelling to the long-vowel form at inference entry. It leaves the editable Roman buffer and frozen decoder settings intact. The original sanity assertion is unchanged. Both tested CPU paths produced the expected first candidate after normalization. The [successful CI run](https://github.com/Isopleth-Labs/aeris-keyboard/actions/runs/50812513167) preceded the merge. A regression also covers greedy decoding, beam decoding, casing, whitespace and Backspace. The temporary precision option is absent from production.
