# Security Policy

Aeris Keyboard is an air-gapped, local-first Android keyboard. This document describes the security model, supported versions, and procedures for reporting security vulnerabilities.

---

## Supported Versions

Security updates are provided for the active release branch and recent tagged versions:

| Version | Supported | Notes |
| :--- | :--- | :--- |
| `0.1.x` | :white_check_mark: Yes | Current production release stream |
| `< 0.1.0` | :x: No | Pre-release and development snapshots |

---

## Architectural Security Invariants

Aeris enforces strict architectural boundaries to guarantee that user data cannot leak from the host device:

1. **Zero Network Connectivity**:
   - The application does not declare or request `android.permission.INTERNET` or `android.permission.ACCESS_NETWORK_STATE`.
   - Build manifests enforce explicit removal (`tools:node="remove"`) of network permissions during Gradle manifest merger.
   - Any commit or pull request that introduces network permissions fails automated CI gates immediately.

2. **Local-First Execution**:
   - Touch arbitration, neural transliteration, lexicon lookup, spatial decoding, and layout rendering execute strictly on the local device.
   - No analytics SDKs, advertising trackers, crash-reporting daemons, or remote socket interfaces are bundled.

3. **Sensitive Field Shielding**:
   - When the active input connection specifies password, PIN, or numeric credit card fields (`TYPE_TEXT_VARIATION_PASSWORD`, `TYPE_TEXT_VARIATION_VISIBLE_PASSWORD`, `TYPE_CLASS_PHONE`, or `TYPE_CLASS_NUMBER` with password flags):
     - The suggestion and candidate rail collapses to 0dp.
     - Autocorrect, next-word prediction, and personal learning engines are completely disengaged.
     - Keystroke coordinates bypass spatial language modeling.

4. **Transient Vocabulary Storage**:
   - Personal learning operates strictly in an ephemeral, in-memory LRU cache (`InMemoryPersonalVocabularyStore`).
   - The cache is not serialized to disk and is purged when the IME process terminates.

---

## Reporting a Vulnerability

We take the security and privacy of Aeris Keyboard seriously. If you identify a security vulnerability, please report it privately:

- **Primary Reporting Method**: Open a [Private Security Advisory](https://github.com/Isopleth-Labs/aeris-keyboard/security/advisories/new) on GitHub.
- **Alternative Contact**: Email the maintainer at `amitkumar.bit@gmail.com` with the subject line `[SECURITY] Aeris Vulnerability Report`.

### Vulnerability Report Details
Please include:
- A description of the vulnerability and its potential impact.
- Steps to reproduce, sample proof of concept, or affected code references.
- Device model, Android OS version, and Aeris build version tested.

### Policy & Coordinated Disclosure
- **Response Timeline**: We acknowledge receipt of vulnerability reports within 48 hours and provide an initial assessment within 5 business days.
- **No Public Disclosure**: Do **not** open public GitHub issues or disclose details publicly before a security patch has been released and coordinated.
- **Attribution**: Reporters will be credited in release notes and security advisories unless they prefer to remain anonymous.

---

## Dependency & Security Update Process

- **Dependency Monitoring**: Automated Dependabot checks scan dependencies weekly across Gradle build plugins, Kotlin runtimes, and GitHub Actions workflows.
- **Triage & Patching**: Identified high or critical CVEs in dependencies are patched in a dedicated hotfix branch and released promptly.
- **Static Analysis**: Release builds pass strict automated linting and secret scanning before publication.
