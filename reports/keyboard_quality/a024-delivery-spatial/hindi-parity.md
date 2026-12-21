# Hindi learned ranker parity remains open

This is a separate read-only diagnosis of the existing failure in `CanonicalProductionEvaluationHarnessTest.test07_learnedRankerFeatureParityAndTieBreaking`. The Android typing changes have no dependency in this test. The failing assertion, fixtures, vocabulary, policies, model parameters and verifier remain unchanged.

## Why the score comparison fails

The canonical harness constructs a default `LearnedCandidateRanker` and exports its features and scores in `scratch/production_validation/parity_10000_candidates.json`. The file name refers to the input sample. It contains 41,945 candidate rows. The ranker selects V3 by default. Its 48 coefficients differ from the embedded V2 vector at 35 positions. The Python verifier explicitly opens `learned_ranker_v2_weights.json` and computes the older features. The largest difference between that file and embedded V2 is about 0.0004671.

I replayed the exported rows locally and varied the feature and weight inputs independently. Feature matches require max absolute discrepancy below 0.001 per row. Scores require absolute discrepancy below 0.01.

| Features | Weights | Matching scores / 41,945 |
| --- | --- | ---: |
| Verifier | V2 file | 0 |
| Exported Kotlin | Embedded V2 | 0 |
| Verifier | Embedded V3 | 20,646 |
| Exported Kotlin | Embedded V3 | 41,945 |

The last row checks arithmetic consistency using the same Kotlin feature values, with maximum absolute error 0.00001526. Independent V3 feature parity remains unverified. Switching just the weight file would still leave 21,299 feature vectors outside tolerance.

The mismatches at zero-based indices were 36 (161), 37 (332), 40 (61), 41 (161), 42 (328), 43 (103), 44 (19,482), 45 (972), 46 (270) and 47 (672). No other features differed beyond tolerance. For example, V2 feature 44 flags unknown-name phonetic sources without name context. V3 excludes exact-lexicon and proper-name sources from that case and scales the result by phonetic evidence in feature 14. A row can differ at more than one index.

## Remaining work

Keep the gate red. A future independent V3 check needs explicit version, weights and feature schema identifiers plus sufficient raw inputs to reconstruct canonical membership, lexicon variant ordinal and packed lookup decisions. The current export in the harness around lines 540–554 omits those inputs. Validate against the frozen V3 authority at the original thresholds and retain a separately identified V2 regression check. Do not use exported Kotlin features to stand in for the independent reference.

| Input | SHA-256 |
| --- | --- |
| LearnedCandidateRanker.kt | efb2133084e99745e6f2cd2934718e696e1cf10612cd38c79b8bb3071cf74713 |
| verify_parity_python.py | e4c8e9553d27d3ec27e1332e348badf532b6d72d32c42662d5ed63628bd988e7 |
| parity_10000_candidates.json | 6e64ad5931228c0f0263b30a8b0ea2c0c74c1ae72bc83d4423dae64dfb3afd63 |
| learned_ranker_v2_weights.json | bf9ab35ade7b3ca43729adcb93c3df71ac1366544972d60ecae3c4468b98da27 |
