# Contributing to Aeris Keyboard

Thank you for your interest in contributing to Aeris Keyboard.

Aeris is an air-gapped, local-first Android keyboard engineered for tactile responsiveness, multilingual typing, and complete privacy. To preserve these guarantees, all contributions must respect our architectural invariants and security boundaries.

---

## Non-Negotiable Invariants

Before writing code or opening a pull request, review the following permanent architectural contracts:

1. **Zero Network Connectivity**:
   - The application must never request or merge `android.permission.INTERNET` or `android.permission.ACCESS_NETWORK_STATE`.
   - All prediction, transliteration, autocorrection, and haptics must execute 100% on the local device.

2. **Unified Surface Rendering**:
   - The keyboard surface is rendered via the unified hardware Canvas renderer (`AerisKeyboardSurface`).
   - Do **not** replace the surface with individual Jetpack Compose Material Buttons.

3. **Touch Geometry Separation**:
   - Visible key boundaries are distinct from effective touch hitboxes (`visualBounds != touchBounds`).
   - Hit target arbitration must go through `touch-engine`.

4. **Sensitive Field Shielding**:
   - In password, PIN, numeric, or phone entry fields, the suggestion rail must remain collapsed at 0dp.
   - Predictive modeling, autocorrection, and personal vocabulary learning must disengage completely.

5. **Keypad Mode Precedence**:
   - Keypad modes adhere to the precedence hierarchy:  
     `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE`.
   - Never allow user layout preferences or prediction models to override phone or numeric keypad contracts.

6. **Language Data Provenance**:
   - Do not invent character mappings or copy unsourced web data.
   - All mapping additions must cite official standards (e.g., BIS IS 16350:2016, MeitY TDIL, Unicode CLDR) and tag provenance (`STANDARD`, `PLATFORM_ADAPTATION`, or `AERIS_EXTENSION`).

---

## Development Workflow

### 1. Prerequisites
- **JDK**: Java 17 or higher
- **Android SDK**: API Level 34 (Android 14) platform and build-tools
- **Gradle**: Gradle wrapper (`./gradlew`) included in the repository

### 2. Branching & Pull Requests
- Work on a feature branch branched from `main`.
- Open pull requests against `main`.
- Complete the checklist provided in the [Pull Request Template](.github/PULL_REQUEST_TEMPLATE.md).
- Keep pull requests focused on a single concern.

### 3. Running Tests Locally
Verify all core unit test suites before opening a pull request:
```bash
./gradlew :touch-engine:test \
          :gesture-engine:test \
          :layout-engine:test \
          :core-model:test \
          :ime:testBaseAppDebugUnitTest
```

Verify build compilation:
```bash
./gradlew :app:assembleBaseAppDebug
```

### 4. Code Style & Commit Guidelines
- Follow standard Kotlin coding conventions and Material 3 design token discipline.
- Write clear, imperative commit messages:
  - `feat(layout-engine): add missing Gujarati conjunct mapping`
  - `fix(touch-engine): correct touch likelihood calculation on keyboard edge`
- Do not commit generated build outputs, IDE local files, or test screencaps to Git.

---

## Code of Conduct

All contributors and maintainers are expected to abide by our [Code of Conduct](CODE_OF_CONDUCT.md).
