# Aeris Keyboard

Fast multilingual typing. No cloud required.

![Aeris Keyboard](screenshots/store/reference/aeris_real_ime.png)

[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Language](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Build](https://img.shields.io/badge/Build-Passing-brightgreen.svg)]()
[![Privacy](https://img.shields.io/badge/Network-Air--Gapped%20(No%20Internet)-success.svg)](PRIVACY.md)

---

## Why Aeris

Most modern mobile keyboards send typing patterns, autocorrect models, or telemetry to remote servers. Aeris takes a different approach:

- **Keystrokes stay on your phone**: The app does not request or include `android.permission.INTERNET`. There is no remote network connection, no telemetry collector, and no account signup.
- **Fast two-thumb typing**: Key touch boundaries use dynamic spatial hit-testing so you can type rapidly with both thumbs without keys colliding or missing.
- **Indian scripts and Hinglish**: Type directly in native Indian scripts using standard InScript or phonetic Roman input, with word suggestions tailored for mixed Hindi-English conversations.

---

## Features

- **On-Device Word Prediction**: Next-word suggestions and spelling correction run locally on your phone without sending keystrokes to a cloud service.
- **Phonetic & InScript Layouts**: Switch between official BIS IS 16350:2016 InScript layouts and phonetic Roman transliteration.
- **Calm Interface**: Built using warm neutrals (`#F7F5F0` / `#202220`) and rounded key profiles (10dp radius) designed for visual clarity and reduced eye strain.
- **Sensitive Field Shielding**: When entering passwords, credit card numbers, or PINs, suggestion rails collapse to 0dp and predictive learning turns off completely.
- **Single-Canvas Rendering**: The entire keyboard surface renders through a single hardware Canvas (`AerisKeyboardSurface`) for predictable frame delivery.

---

## Privacy

Aeris is built as an air-gapped Android application:

1. **No Network Access**: The manifest omits `android.permission.INTERNET`. The app cannot connect to the internet.
2. **No Data Storage**: Keystrokes, clipboard history, and conversation text are never written to disk or recorded.
3. **RAM-Only Vocabulary**: New words learned during typing live in an in-memory cache and clear completely when the keyboard process stops.

Read our complete [Privacy Policy](PRIVACY.md) and developer-facing [Data Handling Specification](docs/security/DATA_HANDLING.md).

---

## Supported Languages

| Language | Script | Layout Options | Status |
| :--- | :--- | :--- | :--- |
| **English** | Latin | QWERTY | Available |
| **Hindi** (हिन्दी) | Devanagari | InScript, Phonetic, Remington, KrutiDev | Available |
| **Marathi** (मराठी) | Devanagari | InScript, Phonetic | Available |
| **Gujarati** (ગુજરાતી) | Gujarati | InScript, Phonetic | Available |
| **Punjabi** (ਪੰਜਾਬੀ) | Gurmukhi | InScript, Phonetic | Available |

---

## Screenshots

| English QWERTY | Hindi InScript | Settings & Presets |
| :---: | :---: | :---: |
| ![English QWERTY](screenshots/store/reference/aeris_real_ime.png) | ![Hindi InScript](screenshots/store/reference/aeris_hindi_inscript.png) | ![Settings](screenshots/store/reference/aeris_settings.png) |

---

## How Typing Works

Aeris separates touch detection from layout geometry to keep input predictable:

- **`touch-engine`**: Analyzes finger landing points using spatial likelihood scoring. Visual key bounds remain fixed while effective touch hitboxes adapt dynamically.
- **`layout-engine`**: Generates keypad layouts according to editor input types (`TYPE_CLASS_PHONE`, `TYPE_CLASS_NUMBER`, text fields) and official script standards.
- **`prediction-engine`**: Evaluates candidate words using an on-device lexicon and language model.
- **`ime`**: Manages Android input connection transactions, single-pass hardware surface rendering, and synchronized haptic pulses.

---

## Installation & Release Channels

### Release Downloads
Pre-compiled releases are published on the [Releases](https://github.com/amitkumar-bit/aeris-keyboard/releases) page.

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
