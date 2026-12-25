# Marketing Claims & Capabilities Audit

This document audits all public-facing product claims against actual, current production codebase implementations in Aeris Keyboard (`Isopleth-Labs/aeris-keyboard`, formerly `amitkumar-bit/aeris-keyboard`).

Classification Legend:
- `VERIFIED_SHIPPING`: Implemented, tested, and active in current production build.
- `VERIFIED_IN_DEVELOPMENT`: Prototype or subsystem exists in code but is not fully enabled in production UI.
- `NOT_IMPLEMENTED`: Concept or roadmap proposal not present in the codebase.
- `UNKNOWN`: Unverified or unconfirmed behavior.

---

## Claims Audit Matrix

| Claim | Source / Evidence | Status | Safe Public Wording |
| :--- | :--- | :--- | :--- |
| **No cloud required** | Manifest merger omits `android.permission.INTERNET`. Zero network sockets exist. | `VERIFIED_SHIPPING` | "100% on-device typing. No server connection required." |
| **No internet permission** | `app/src/main/AndroidManifest.xml` and all module manifests. | `VERIFIED_SHIPPING` | "Operates without the `android.permission.INTERNET` permission." |
| **No tracking / No analytics** | `build.gradle.kts` contains zero analytics/telemetry SDKs. Transient memory only. | `VERIFIED_SHIPPING` | "No telemetry, advertising IDs, or keystroke tracking." |
| **On-device processing** | Decoding, transliteration, and touch arbitration execute on CPU/NPU locally. | `VERIFIED_SHIPPING` | "All language processing and key arbitration run locally on your phone." |
| **English, Hindi, Marathi, Gujarati, Punjabi** | Layout definitions in `layout-engine` and `language-packs` for InScript and Phonetic. | `VERIFIED_SHIPPING` | "Supports English, Hindi, Marathi, Gujarati, and Punjabi." |
| **Dark & Light theme** | `AerisKeyboardSurface` supports warm light (`#F7F5F0`) and charcoal dark (`#202220`). | `VERIFIED_SHIPPING` | "Calm light and dark themes with sage accent." |
| **Secure typing mode** | `InputSessionController.kt` collapses suggestion rail to 0dp in password and PIN fields. | `VERIFIED_SHIPPING` | "Suggestion rail automatically collapses in password, PIN, and phone fields." |
| **On-device prediction** | `prediction-engine` evaluates candidate unigrams/bigrams from local lexicon. | `VERIFIED_SHIPPING` | "Local next-word suggestions and autocorrect without cloud queries." |
| **Local learning (Persistent)** | `InMemoryPersonalVocabularyStore` operates strictly in volatile RAM (resets on IME exit). | `VERIFIED_SHIPPING` (RAM only) | "Learns vocabulary during your session in temporary device memory (cleared on restart)." |
| **Local clipboard** | Basic clipboard paste via standard Android `ClipboardManager`. Extended clipboard history shelf is experimental. | `VERIFIED_IN_DEVELOPMENT` | *Do not highlight as dedicated feature; state standard clipboard paste.* |
| **Dynamic Color (Material You)** | Aeris uses fixed calm tokens (`#F7F5F0`, `#202220`, `#748C70`). Dynamic wallpaper extraction is not wired to surface canvas. | `VERIFIED_IN_DEVELOPMENT` | *Do not claim live wallpaper-adaptive theming. State calm light/dark themes.* |
| **12-Key Phonepad / Compact Xperia** | Layout engine supports QWERTY, InScript, and standard phone dialer, but not multi-tap 12-key T9. | `NOT_IMPLEMENTED` | *Do not display or advertise 12-Key Phonepad.* |
| **Split Keyboard / One-Handed Mode** | Geometry engine is full-width single-surface; floating/split surface not implemented. | `NOT_IMPLEMENTED` | *Do not display or advertise Split or One-handed mode.* |
| **GIF / Translate / Cloud Extensions** | Prohibited by air-gapped zero-network invariant. | `NOT_IMPLEMENTED` | *Do not display or advertise GIF search or cloud translation.* |
| **80+ Languages** | Currently supports 5 languages (English, Hindi, Marathi, Gujarati, Punjabi). | `NOT_IMPLEMENTED` | *State exact 5 supported languages only.* |

---

## Action Items for README and Visuals
1. **Hero Visual Sanitization**: Remove or omit panels advertising "Dynamic Color", "12-Key Phonepad", "Split", "One-handed", or "Local clipboard history".
2. **Text Hierarchy**: Emphasize privacy, local processing, calm aesthetics, and the 5 verified languages.
3. **Hero Composition**: Use verified light and dark keyboards with genuine Aeris styling. Label conceptual mockups accurately as `PRODUCT_MARKETING_COMPOSITE`.
