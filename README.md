# Aeris Keyboard

Fast multilingual typing. No cloud required.

[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Language](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Build](https://img.shields.io/badge/Build-Passing-brightgreen.svg)]()
[![Privacy](https://img.shields.io/badge/Network-Air--Gapped%20(No%20Internet)-success.svg)](PRIVACY.md)

![Aeris Keyboard — Calm. Precise. Private.](docs/assets/aeris-hero.webp)

## About Aeris

Aeris is a private Android keyboard built for multilingual typing without sending your keystrokes to a server. It supports English, Hindi, Marathi, Gujarati and Punjabi, with on-device language processing and a UI designed to stay quiet while you type.

---

## Why Aeris

Most modern keyboards send typing patterns, autocorrect models, or telemetry to remote servers. Aeris takes a different approach:

- **Keystrokes stay on your phone**: The app does not request or include `android.permission.INTERNET`. There is no remote network connection, no telemetry collector, and no account signup.
- **Fast two-thumb typing**: Key touch boundaries use dynamic spatial hit-testing so you can type rapidly with both thumbs without keys colliding or missing.
- **Indian scripts and Hinglish**: Type directly in native Indian scripts using standard InScript or phonetic Roman input, with word suggestions tailored for mixed Hindi-English conversations.

---

## Languages

| Language | Script | Layout Options | Status |
| :--- | :--- | :--- | :--- |
| **English** | Latin | QWERTY | Available |
| **Hindi** (हिन्दी) | Devanagari | InScript, Phonetic, Remington, KrutiDev | Available |
| **Marathi** (मराठी) | Devanagari | InScript, Phonetic | Available |
| **Gujarati** (ગુજરાતી) | Gujarati | InScript, Phonetic | Available |
| **Punjabi** (ਪੰਜਾਬੀ) | Gurmukhi | InScript, Phonetic | Available |

---

## Privacy

Aeris is built as an air-gapped Android application:

1. **No Network Access**: The manifest omits `android.permission.INTERNET`. The app cannot connect to the internet.
2. **No Data Storage**: Keystrokes, clipboard history, and conversation text are never written to disk or recorded.
3. **RAM-Only Vocabulary**: New words learned during typing live in an in-memory cache and clear completely when the keyboard process stops.

Read our complete [Privacy Policy](PRIVACY.md) and developer-facing [Data Handling Specification](docs/security/DATA_HANDLING.md).

---

## Screenshots

| English (Light) | Dark Theme | Languages & Settings |
| :---: | :---: | :---: |
| <img src="docs/assets/aeris-keyboard-light.webp" width="300" alt="Aeris English Keyboard" /> | <img src="docs/assets/aeris-keyboard-dark.webp" width="300" alt="Aeris Dark Theme" /> | <img src="docs/assets/aeris-languages.webp" width="300" alt="Languages & Layouts" /> |

All product screenshots feature fictional demo text only and contain zero personal chats, contacts, or notification data.

---

## Installation & Release Channels

### Release Downloads
Pre-compiled releases are published on the [Releases](https://github.com/Isopleth-Labs/aeris-keyboard/releases) page.

> **Security Notice**: Install only releases published by the official Aeris repository. Verify release artifact SHA256 checksums before installation.

### Release Tracks
- **Development**: Local debug builds assembled from source.
- **Internal / Closed Testing**: Tested on physical Android test devices.
- **Production**: Distributed via Google Play and signed GitHub Release artifacts.

---

## Building From Source

### Prerequisites
- JDK 17+
- Android SDK Platform 34 (Android 14)
- Gradle wrapper (included)

### Build Commands
```bash
# Run unit tests across all engine modules
./gradlew :touch-engine:test \
          :gesture-engine:test \
          :layout-engine:test \
          :core-model:test \
          :ime:testBaseAppDebugUnitTest

# Assemble debug APK
./gradlew :app:assembleBaseAppDebug
```

---

## Development Status

Aeris is under active development. Current release: **v0.1.0**.

Active milestones:
- **M1**: Touch Core & Contact Coherence
- **M2**: UI, Haptic & Prediction Polish
- **M3**: Google Play Store Launch

---

## Contributing

We welcome contributions. Before submitting code, review our [Contributing Guide](CONTRIBUTING.md) and [Code of Conduct](CODE_OF_CONDUCT.md). All changes must preserve our zero-network and air-gapped architectural invariants.

---

## Security

To report a vulnerability, review our [Security Policy](SECURITY.md) and open a private security advisory on GitHub or email `amitkumar.bit@gmail.com`.

---

## License

Aeris Keyboard is licensed under the [Apache License 2.0](LICENSE).
