# Aeris Build & Development Setup Guide

This guide describes how to configure a development workstation and reproduce builds of the Aeris Keyboard project.

---

## 1. Prerequisites

- **Java Development Kit (JDK)**: JDK 17 or JDK 21 (recommended: Eclipse Temurin or OpenJDK 17+).
- **Android SDK**:
  - `compileSdk`: 35
  - `minSdk`: 26
  - `targetSdk`: 35
  - Build Tools: 35.0.0+
  - NDK / ABI: `arm64-v8a`
- **Gradle**: 8.14.5 (provided via the included `gradlew` wrapper).

---

## 2. Environment Configuration

### Android SDK Path
Set the `ANDROID_HOME` or `ANDROID_SDK_ROOT` environment variable to your local Android SDK location.

Alternatively, create a `local.properties` file in the root directory (this file is excluded by `.gitignore` and must never be committed):

```properties
sdk.dir=/path/to/your/android-sdk
```

*(On Windows, use escaped backslashes or forward slashes, e.g. `C\:\\Users\\<user>\\AppData\\Local\\Android\\Sdk`)*

---

## 3. Product Flavors & Build Variants

Aeris defines three distribution flavors under the `distribution` dimension:

| Flavor | Purpose |
|---|---|
| `int8Production` | Primary production build with optimized INT8 ONNX transliteration models. |
| `baseApp` | Lightweight core keyboard without heavy neural models bundled. |
| `benchmark` | Instrumentation and performance measurement variant. |

---

## 4. Common Build & Test Commands

### Running Unit Tests
```bash
# Core touch, gesture, layout, IME, and model tests:
./gradlew :touch-engine:test :gesture-engine:test :layout-engine:test :ime:testBaseAppDebugUnitTest :core-model:test
```

### Assembling APKs
```bash
# Debug APK for int8Production:
./gradlew :app:assembleInt8ProductionDebug

# Base app debug APK:
./gradlew :app:assembleBaseAppDebug
```

### Clean Build
```bash
./gradlew clean
```

---

## 5. Security & Reproducibility Invariants

- **Never commit `local.properties`**: Keep machine-specific absolute SDK paths out of version control.
- **Never commit signing keystores**: Release signing credentials must be injected via CI/CD secrets or local environment variables.
- **No Internet Permission**: The build manifests must not add `android.permission.INTERNET`.
