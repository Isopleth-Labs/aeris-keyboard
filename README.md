# Aeris Keyboard

Aeris is a high-performance, privacy-first, Pixel-calm Android keyboard (`com.aeris.keyboard`) engineered for tactile responsiveness, multilingual typing, and on-device machine intelligence.

---

## Architecture & Modular Design

Aeris is built as a multi-module Android / Kotlin system designed for deterministic low-latency input processing:

- **`touch-engine`**: Touch hit-testing, dynamic spatial likelihood, and dual-layer touch boundaries (`visualBounds != touchBounds`).
- **`gesture-engine`**: Continuous swipe decoding and gesture trajectory segmentation.
- **`layout-engine`**: Keypad geometry calculation, BIS IS 16350:2016 InScript, Phonetic ITRANS, KrutiDev, Remington Gail, and editor-mode adaptations.
- **`prediction-engine`**: Next-word prediction, autocorrect transaction rollback, and spatial decoder integrating the AERX canonical lexicon.
- **`transliteration-runtime-android`**: Quantized INT8 ONNX neural transliteration runtime for Indic scripts.
- **`ime`**: Core Android `InputMethodService`, unified canvas rendering (`AerisKeyboardSurface`), tactile haptics, and session state management.
- **`app`**: Material 3 companion settings and personalization experience.

---

## Privacy & Security Baseline

Aeris is designed from the ground up for strict privacy:
- **100% Offline**: Aeris does not request `android.permission.INTERNET`. No network traffic or telemetry is ever transmitted off the device.
- **No Keystroke Logging**: User typing is never recorded, persisted, or exported.
- **Secure Fallbacks**: Strict invariant handling for PIN, password, and numeric input where suggestion rails and predictive models are completely disabled.

For full security architecture and disclosure guidelines, see [SECURITY.md](file:///SECURITY.md) and [docs/security/DATA_HANDLING.md](file:///docs/security/DATA_HANDLING.md).

---

## Authoritative Documentation & Engineering Records

- **Master Continuity Spec**: [AERIS_PROJECT_MASTER_HANDOFF_SPEC.md](file:///docs/agent/AERIS_PROJECT_MASTER_HANDOFF_SPEC.md)
- **Current Engineering State**: [CURRENT_STATE.md](file:///docs/agent/CURRENT_STATE.md)
- **Project Timeline & Experiment History**: [PROJECT_TIMELINE.md](file:///docs/agent/PROJECT_TIMELINE.md)
- **Architecture Contracts & Invariants**: [ARCHITECTURE_CONTRACTS.md](file:///docs/agent/ARCHITECTURE_CONTRACTS.md)
- **Latency & Metric Authorities**: [METRIC_AUTHORITIES.md](file:///docs/agent/METRIC_AUTHORITIES.md)
- **Next Exact Task**: [NEXT_TASK.md](file:///docs/agent/NEXT_TASK.md)
- **Data Provenance & Lexicon Authority**: [DATA_PROVENANCE.md](file:///DATA_PROVENANCE.md)
- **Third-Party Notices & Licenses**: [THIRD_PARTY_NOTICES.md](file:///THIRD_PARTY_NOTICES.md)
- **Release Security Checklist**: [docs/security/RELEASE_CHECKLIST.md](file:///docs/security/RELEASE_CHECKLIST.md)

---

## Build & Test Instructions

See [docs/BUILD.md](file:///docs/BUILD.md) for detailed environment prerequisites and build instructions.

### Quick Start
```bash
# Verify unit tests across core modules
./gradlew :touch-engine:test :gesture-engine:test :layout-engine:test :ime:testBaseAppDebugUnitTest :core-model:test

# Assemble debug APK
./gradlew :app:assembleDebug
```
