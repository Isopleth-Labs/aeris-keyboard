# Aeris Release Security & Governance Checklist

This document defines the mandatory pre-release security, privacy, and architectural gates that must be satisfied before any Aeris Keyboard binary (`.apk`, `.aab`) is tagged or distributed.

---

## 1. Network & Offline Security Gate

- [ ] **Zero Internet Permissions**: `AndroidManifest.xml` MUST NOT declare `android.permission.INTERNET` or `android.permission.ACCESS_NETWORK_STATE`.
- [ ] **Zero Socket / HTTP Calls**: All runtime code, dependencies, and ONNX inference runtimes must operate completely offline.
- [ ] **No Dynamic Code Loading**: No dex dynamic loading, reflection-based remote execution, or downloaded native libraries.

---

## 2. Secrets & Credentials Gate

- [ ] **Zero Tracked Credentials**: Run `python scripts/security_audit.py` to confirm 0 secrets across working tree and commit history.
- [ ] **No Tracked Signing Keystores**: `*.jks`, `*.keystore`, `*.p12`, `*.pem` MUST NOT exist in Git.
- [ ] **Local Properties Excluded**: `local.properties` MUST remain untracked and in `.gitignore`.
- [ ] **No Personal Endpoints**: Verify no developer workstation paths, Wi-Fi ADB endpoints (`<IP>:<PORT>`), or auth tokens in code or commit messages.

---

## 3. Privacy & User Data Gate

- [ ] **Zero Keystroke Logging**: The IME must NEVER record, persist, or export raw typed characters, words, or sentences.
- [ ] **Observation & Benchmark Consent**: Anonymous debug metrics (e.g. rollover timings, contact latencies) must be explicitly opt-in via developer toggle and strip all text metadata.
- [ ] **Clipboard Safety**: Clipboard access must only be triggered by explicit user paste actions in the clipboard panel, never passively scraped.
- [ ] **Incognito / Private Mode Respect**: In incognito editor fields (`IME_FLAG_NO_PERSONALIZED_LEARNING`), disable dictionary learning, temporary suggestion caches, and observation tracers.

---

## 4. Editor Layout Precedence & Safety Contracts

- [ ] **Editor Specific Precedence Test**: `EditorSpecificLayoutPrecedenceTest.kt` MUST pass 100%.
- [ ] **Numeric / Phone Security**: In `PHONE`, `NUMBER`, `NUMERIC PASSWORD` sessions:
  - Suggestion rail MUST collapse to `0dp`.
  - Prediction, Autocorrect, Grammar, and Personal Learning are permanently disabled.
  - Language switching is blocked; system keypad contract is invariant.
- [ ] **Emergency Fallback Contract**: `EmergencyLayout` is available as zero-disk-I/O safety fallback.

---

## 5. Model Provenance & Licensing Gate

- [ ] **AERX Provenance Authority**: AERX lexicon must adhere to the canonical baseline (186,304 headwords, 13,696 variant rows, 711,390 Roman keys).
- [ ] **Blocked Data Verification**: Ensure NO Samanantar-derived raw training datasets or unverified corpora are included in production distribution assets.
- [ ] **Third-Party Attribution**: All runtime dependencies and model architectures have verified licenses documented in `THIRD_PARTY_NOTICES.md` (Apache-2.0, MIT, CC0-1.0).

---

## 6. Build Reproducibility & Artifact Verification

- [ ] **JDK 17+ Baseline**: Verified compilation on clean JDK 17 / Android Gradle Plugin 8.7+.
- [ ] **Release ProGuard / R8**: Ensure R8 minification and obfuscation are enabled for release builds.
- [ ] **Clean Git Tree**: Release commit tagged on a clean git working tree matching remote private repository SHA.
