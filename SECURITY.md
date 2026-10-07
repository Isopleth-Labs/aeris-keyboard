# Aeris Security & Privacy Policy

## 1. Architectural Security Principles

Aeris is engineered with a strict **air-gapped privacy architecture**:

- **Zero Network Connectivity:** Aeris does not request or possess `android.permission.INTERNET` or `android.permission.ACCESS_NETWORK_STATE`. All builds enforce this via manifest merger removal rules (`tools:node="remove"`).
- **100% Local Execution:** All predictive decoding, neural transliteration, autocorrection, layout rendering, and haptic feedback execute entirely on the local device processor.
- **No Third-Party Telemetry Sinks:** No analytics SDKs, Firebase performance trackers, crashlytics reporting, or background sockets are bundled.

---

## 2. Sensitive Data & Keystroke Handling

- **No Keystroke Logging:** Aeris never stores, logs, or exports raw keystrokes, typed text strings, or clipboard content.
- **Ephemeral Personal Vocabulary:** The user vocabulary store operates strictly as an in-memory LRU cache (`InMemoryPersonalVocabularyStore`). It has zero disk persistence and is cleared when the IME process terminates.
- **Sensitive Editor Shielding:** During `TYPE_TEXT_VARIATION_PASSWORD`, `TYPE_TEXT_VARIATION_VISIBLE_PASSWORD`, `TYPE_CLASS_PHONE`, and numeric PIN entry:
  - Predictive suggestions are completely suppressed (candidate rail collapsed to 0dp).
  - Personal learning is disabled.
  - Autocorrect and completion engines are completely disengaged.

---

## 3. Secret Management & Signing Material

- **No Tracked Secrets:** API keys, cloud tokens, passwords, and private certificates are strictly prohibited from Git tracking.
- **Signing Keys:** Production release keystores and keys (`*.jks`, `*.keystore`, `*.p12`) are maintained outside the repository and injected solely during local release signing.
- **Local Properties Exclusion:** Local developer machine configuration (`local.properties`) is excluded via `.gitignore` to prevent leaking local filesystem paths or machine identities.

---

## 4. Responsible Disclosure

If you discover a potential security or privacy vulnerability in the Aeris Keyboard project, please disclose it responsibly:

- **Contact:** Open a private security advisory on GitHub or email the maintainer directly.
- **Timeline:** We commit to acknowledging receipt within 48 hours and validating findings within 5 business days.
- **Policy:** Please do not open public GitHub issues for unresolved vulnerabilities.
