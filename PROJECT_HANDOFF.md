# Aeris Keyboard — Project Handoff (`PROJECT_HANDOFF.md`)

**Repository:** `Isopleth-Labs/aeris-keyboard` (Private; `HEAD` at `c62654b`, plus extensive uncommitted F2.16–F2.18A working-tree changes)  
**Target Handoff Audience:** Codex / Engineering continuation agent  
**Verification Notice:** All architectural, module, feature, and bug statements below are grounded in **direct inspection of actual source files, build scripts, manifests, and continuity/audit documents on disk**. **No Gradle builds, unit tests, instrumented tests, or ADB device runs were executed during this handoff step**; test pass counts and device metrics cited from repo reports are explicitly marked as **reported in repo docs, not re-verified in this session**.

---

## 1. Goal, Target Platform & Tech Stack

### Product Goal
Build **Aeris Keyboard** (`com.aeris.keyboard`), a privacy-first, air-gapped Android multilingual keyboard focused on:
- Fast, accurate two-thumb typing (`touch-engine`, `gesture-engine`) with calm, low-clutter **Pixel-calm** UI (`Warm Light #F7F5F0/#F5F3EE`, `Charcoal Dark #202220/#181A18`, `Sage #748C70/#52684E`).
- Zero network access (`android.permission.INTERNET` and `ACCESS_NETWORK_STATE` stripped via `tools:node="remove"` in `app/src/main/AndroidManifest.xml`).
- Multilingual typing & on-device Indic transliteration/layouts for **5 languages** defined in `core-model/.../LanguageDefinitions.kt`:
  - English (`en-US`), Hindi (`hi-IN`), Marathi (`mr-IN`), Gujarati (`gu-IN`), Punjabi (`pa-IN`).

### Target Platform & Hardware
- **Android API:** `minSdk = 26` (Android 8.0), `compileSdk = 35`, `targetSdk = 35`, ABI `arm64-v8a` (`app/build.gradle.kts`).
- **Primary Physical Reference Device:** Nothing Phone 3 (`A024`, Snapdragon 8s Gen 4, Android 17 / API 37, `1260 x 2800` px, `480 dpi` / `3.0 px/dp`, `420 x 933.33 dp`, 120Hz OLED).

### Tech Stack
- **Languages & Tooling:** Kotlin `2.1.10`, Java Toolchain `21`, Android Gradle Plugin `8.8.0`, Gradle `8.14.5` (`gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties`).
- **UI & Rendering:**
  - Keyboard Surface: Single unified Android `Canvas` inside Jetpack Compose (`ime/.../ui/AerisKeyboardSurface.kt`, `KeyboardBaseBitmapCache`, `ContactVisualHotState`).
  - IME Host, Tools & Companion Settings App: Jetpack Compose (BOM `2025.02.00`), Material 3 (`1.3.1`), Navigation Compose (`2.8.7`).
- **Concurrency & Serialization:** `kotlinx-coroutines` `1.10.1`, `kotlinx-serialization-json` `1.8.0`.
- **On-Device ML & Data Tooling:**
  - Production Android inference: Microsoft ONNX Runtime (`com.microsoft.onnxruntime:onnxruntime-android:1.30.0`, INT8 encoder/decoder-step KV-cache models in `transliteration-runtime-android/src/int8Production/assets/models/transliteration/`).
  - Desktop/Benchmark Training & Data Prep: DJL `0.36.0` / PyTorch `2.7.1`, Apache Arrow `18.1.0`, Parquet `1.14.4`, Hadoop `3.4.1`, plus Python offline scripts (`scratch/`, `.venv-directml`).
- **Product Flavors (`distribution` dimension in `app`, `ime`, `transliteration-runtime-android`):**
  - `int8Production`: Ships INT8 ONNX transliteration models + `onnxruntime-android`.
  - `baseApp`: Lightweight core build without bundled neural assets (`onnxruntime-android` is `compileOnly`).
  - `benchmark`: Adds DJL PyTorch native Android stack + full model assets for comparative benchmarking.

---

## 2. Important Files & Folders

### Gradle Modules (`settings.gradle.kts`)
1. **`:app`** — Companion Android application (`com.aeris.app`):
   - `app/src/main/kotlin/com/aeris/app/MainActivity.kt`: NavHost for onboarding, 8 production settings screens, and `BuildConfig.DEBUG`-guarded internal developer harnesses (`settings/test-harness`, `settings/touch-calibration`, `settings/competitive-benchmark`, `settings/icon-audit`).
   - `app/src/main/kotlin/com/aeris/app/ui/screens/HomeScreen.kt`: Main dashboard, live setup status, `AerisKeyboardPreview`, and 8 Settings entries (`Typing`, `Languages`, `Appearance`, `Layout`, `Sound & haptics`, `Clipboard`, `Privacy`, `About`) + debug harness section.
   - `app/src/main/kotlin/com/aeris/app/setup/`: IME enable/select tracking (`ImeSetupTracker.kt`, `ImeSystemManager.kt`, `OnboardingPreferences.kt`).
   - `app/src/int8ProductionAndroidTest/`: Device E2E & smoke tests (`ImeProductionE2ETest.kt`, `NothingPhone3PhysicalRawFirstSmokeTest.kt`).
2. **`:ime`** — Core Android `InputMethodService` (`com.aeris.ime`):
   - `ime/.../service/AerisInputMethodService.kt`: IME lifecycle, `SharedPreferences("aeris_runtime_config")` load/save, ADB debug `BroadcastReceiver` hooks (benchmarks, telemetry export, visual/haptic/geometry mode switching), wires `ProductionTransliterationEngineFactory`.
   - `ime/.../session/InputSessionController.kt` (~2,915 lines): Central orchestrator for editor sessions, touch down/move/up, `PointerSessionTrack` (10 slots), gesture handling, backspace repeat, shift state fast-path, prediction & transliteration coordination, and benchmark hooks.
   - `ime/.../ui/AerisKeyboardRoot.kt`: Window insets/chin computation (`systemRequiredInsetDp + aerisExtraOpticalClearanceDp`), renders `AerisSuggestionStrip` (or `HumanBenchmarkOverlayStrip`) + `AerisKeyboardSurface` + animated `InKeyboardToolsPanel`.
   - `ime/.../ui/AerisKeyboardSurface.kt` (~1,741 lines): Unified Canvas renderer (`KeyboardBaseBitmapCache`, `KeyboardPaintCache`), `DIRECT_MOTION_EVENT` (`pointerInteropFilter`) vs `COMPOSE_POINTER_INPUT` (`pointerInput`), `Choreographer` telemetry, `DebugHitMapRenderer`.
   - `ime/.../ui/ContactVisualHotState.kt`: Zero-Compose primitive `IntArray(10)` + preallocated `Rect` array for dirty-rect contact acknowledgement.
   - `ime/.../ui/DebugHitMapOverlay.kt`: Visual/touch/NO_HIT/keybed debug overlay toggled via `debug.aeris.hitmap=1`.
   - `ime/.../ui/AerisSuggestionStrip.kt`: 44dp top rail (`[::]` tools trigger + 3 candidate zones + click consumer to block dead-zone taps).
   - `ime/.../ui/tools/`: In-IME panels (`InKeyboardToolsPanel.kt`, `InKeyboardClipboardPanel.kt`, `InKeyboardEmojiPanel.kt`, `InKeyboardTextEditingPanel.kt`, `InKeyboardThemePanel.kt`, `InKeyboardQuickSettingsPanel.kt`, `InKeyboardMorePanel.kt`).
   - `ime/.../theme/`: `AerisThemeTokens.kt`, `AerisIcon.kt`, `AerisIconTokens.kt`.
   - `ime/.../haptics/AerisHaptics.kt`, `ime/.../sound/`: LRA capability probing, haptic profiles (`SYSTEM`, `AERIS SOFT`, `AERIS CRISP`, `OFF` + V3 blind candidates A–E), keypress sound policy.
   - `ime/.../observation/`: Lock-free `PrimitiveLongRingBuffer` telemetry (`ContinuousTelemetryManager.kt`, `TwoThumbRolloverTracer.kt`, `AlphaObservationRecorder.kt`).
   - `ime/.../debug/RuntimeGeometryExporter.kt`: Exports compiled `G1`/`G2` geometry JSON for auditing.
3. **`:core-model`** — Pure Kotlin models, policies, and config store:
   - `RuntimeKeyboardConfigStore.kt`: Observable `StateFlow<RuntimeKeyboardConfig>` (geometry profile, `coreVisualMode`, `touchDeliveryMode`, haptic candidates, languages, layout toggles).
   - `LayoutOptions.kt`, `KeyGeometry.kt`, `CompiledLayout.kt`, `LanguageDefinitions.kt`, `KeyboardRenderState.kt`, `CapitalizationPolicyResolver.kt`, `TransliterationSessionPolicy.kt`.
4. **`:layout-engine`** — Layout pipeline (`LayoutDefinition -> LayoutValidator -> LayoutResolver -> LanguageBindingResolver -> LayoutCompiler -> CompiledLayout`):
   - `LayoutPresetRepository.kt`: Defines `AERIS_DEFAULT`, `G0_CURRENT` / `G1_BALANCED_DENSE` / `G2_ERGO_DENSE`, Hindi presets (`Enhanced InScript`, `KrutiDev`, `Remington`, `ITRANS`, `Transliteration`), plus dedicated `PHONE` and `NUMBER` keypads.
   - `LayoutRuntime.kt`: Caching pipeline + `EmergencyLayout.kt` zero-disk-I/O fallback.
5. **`:touch-engine`** — Hit-testing & spatial likelihood:
   - `TouchTargetEngine.kt`: V3.1 zero-allocation hit-tester with strict keybed envelope (`NO_HIT` outside keybed/row bounds), vertical row-midline isolation, and local horizontal midline gutters.
   - `TouchLikelihoodProvider.kt`: Top-K Gaussian spatial candidate probability provider (`TouchObservation`) for the decoder.
6. **`:gesture-engine`** — Per-pointer isolated gesture FSM (`GestureEngine.kt`, `MAX_POINTERS = 10`):
   - Handles tap, double-tap, long-press variants + drag selection, flick symbol, Spacebar cursor glide, Backspace swipe-left multi-word delete.
7. **`:input-engine`** — Composition buffer, grapheme/word navigation, Indic resolvers (`HindiItransResolver`, `KrutiDevUnicodeResolver`, `RemingtonUnicodeResolver`), and Roman-to-Indic transliteration lattice/ranker/commit stack (`MultilingualTransliterationEngine`, `RomanInputNormalizer`, `LearnedCandidateRanker`, `BetaSafeCommitPolicy`, `hi_curated.aerc`, `hi_translit.aerx`).
8. **`:prediction-engine`** — English & Hindi word prediction (`DefaultPredictionEngine`, `PredictionCoordinator`, `PackedBinaryLexicon`, `SparseBigramModel`, `AutocorrectEngine`, `SpatialLatinCandidateGenerator`, `InMemoryPersonalVocabularyStore`).
9. **`:transliteration-runtime-android`** — On-device ONNX Runtime Mobile KV-cache inference (`OnnxKVCacheInferenceBackend`, `MultilingualTransliterationEngine`, `LocalLexiconLookup`, `ProductionTransliterationEngineFactory`) + bundled `.onnx` / lexicon assets (`hi-IN`, `mr-IN`, `gu-IN`, `pa-IN`).
10. **`:transliteration-model-core`** — Shared Transformer block & config (`DjlAerisTransformerBlock`, `TransformerConfig`).
11. **`:language-pack-tools`** — Desktop JVM compilers for lexicons, bigrams, `.aerx`/`.aerc` artifacts, Arrow/Parquet caches, and leakage/governance audits.
12. **`:training-tools`** — Desktop JVM/DJL training, AMD GPU preflight, distillation, and diagnostic evaluation runners (not shipped in Android APK).

### Non-Gradle Folders
- `docs/`: Architecture & design specs (`docs/01-*`..`docs/32-*`, `docs/design/`), release/security checklists (`docs/release/LAUNCH_READINESS_GATES.md`), and **agent continuity authority** (`docs/agent/CURRENT_STATE.md`, `ARCHITECTURE_CONTRACTS.md`, `DECISIONS.md`, `NEXT_TASK.md`).
- `reports/keyboard_quality/`: Empirical device benchmark & audit reports (`FAST_TRACK_F2_18A_PHYSICAL_KEYBED_RESET.md`, `F2_18A_3_RUNTIME_GEOMETRY_AUDIT.md`, `FAST_TRACK_F2_17_5_FRAME_MEASUREMENT_AND_STALL_CLOSURE.md`, etc.) + generated `.csv`/`.json`/`.png` geometry truth tables.
- `language-packs/` & `prediction-data/`: Language pack manifests, provenance metadata, source wordlists (`hindi`, `marathi`, `gujarati`, `punjabi`, `hinglish`, plus template/stub manifests for `bengali`, `kannada`, `malayalam`, `tamil`, `telugu`).
- `scratch/` & root `scratch_*.py`: Offline Python device automation, screenshot/geometry inspection, Perfetto analysis scripts (must never enter runtime).
- `reference_lab/android_a024/`: On-device comparison screenshots/captures for Aeris vs Gboard vs SwiftKey.
- `distribution/` & `fastlane/`: Play Store metadata, store packaging script, Fastlane config.
- `dist/bisect/`: Archived F2.15R bisect APKs (`app-baseA.apk`, `app-baseB.apk`, `app-baseC.apk`).
- `training/`: Training configs, checkpoints, AMD GPU audit reports.

---

## 3. Feature Status: Complete vs Pending

### Implemented in Code
- **IME Core & Privacy Boundary:** `AerisInputMethodService`, `EditorContextParser`, `InputConnectionAdapter`, zero `INTERNET` / `ACCESS_NETWORK_STATE` permissions (`app/src/main/AndroidManifest.xml`), RAM-only `InMemoryPersonalVocabularyStore` (capacity `1000` in code; docs cite `5000`), `EmergencyLayout` fallback.
- **Editor Precedence Contract:** `PHONE`, `NUMBER`, `NUMERIC_PASSWORD` dedicated keypads overriding user/language layouts, suggestion rail collapsed to 0dp, learning/autocorrect disabled in sensitive fields.
- **Unified Canvas Keybed & Touch Containment (F2.18A):** `AerisKeyboardSurface` Canvas renderer + `KeyboardBaseBitmapCache` + `TouchTargetEngine` V3.1 strict containment (`NO_HIT` on suggestion rail, bottom chin, Row 1 blank insets, and outer margins; local midline gutters), `DebugHitMapOverlay`, and live `G0`/`G1`/`G2` geometry profile switching.
- **Multilingual Layouts & Indic Input:** English QWERTY; Hindi (`Enhanced InScript`, `KrutiDev`, `Remington`, `ITRANS`, `Transliteration`); Marathi, Gujarati, Punjabi (`InScript` / `Transliteration`); 2 symbol layers (`SYMBOLS_1`, `SYMBOLS_2`); contextual comma/period in email/URI; shift/caps-lock with fast-path recomputation.
- **On-Device Prediction & Neural Transliteration:** English binary lexicon + spatial typo candidate generator (`SpatialLatinCandidateGenerator`) + bigram next-word; Hindi/Indic local lexicons + INT8 KV-cache ONNX transliteration (`transliteration-runtime-android`, active in `int8Production` flavor) + `BetaSafeCommitPolicy`.
- **In-IME Tools Surface (`P2 Premium Cards`):** `AerisSuggestionStrip` collapsing tools behind `[::]`, `InKeyboardToolsPanel` (6 tiles: `Clipboard`, `Text editing`, `Emoji`, `Theme`, `Language`, `Resize`), `InKeyboardTextEditingPanel` (Select All/Cut/Copy/Paste + D-pad), `InKeyboardThemePanel`, `InKeyboardQuickSettingsPanel` (developer/A-B toggles live here), `InKeyboardClipboardPanel`, `InKeyboardEmojiPanel`.
- **Gestures & Feedback:** Spacebar horizontal cursor glide, Backspace swipe-left multi-word delete + accelerating hold repeat, long-press variant popups, optional keypress audio, `AerisHaptics` V2/V3 profiles.
- **Companion App UI:** Onboarding wizard (`OnboardingScreen`), `HomeScreen`, and working settings screens (`TypingScreen`, `LanguagesAndLayoutsScreen`, `HindiPresetsScreen`, `EnglishSettingsScreen`, `AppearanceScreen`, `LayoutScreen`, `SoundAndHapticsScreen`, `PrivacyAndSecurityScreen`, `AboutScreen`, `AdvancedScreen`), plus debug harnesses.

### Pending / Stubbed / Incomplete in Code
- **Continuous Glide / Swipe Typing:** UI rows in `GlideAndGesturesScreen.kt` are disabled (`"Planned in Milestone 2"`). `GestureEngine.kt` handles cursor glide, delete swipe, flick, and long-press, **not** multi-key continuous swipe-word decoding.
- **Companion Settings Stub Screens (`enabled = false`, `"Planned in Milestone 3"` / `"Milestone 2"`):**
  - `ClipboardScreen.kt` (multi-item ephemeral history + 15-min auto-purge is not built; `InKeyboardClipboardPanel` only reads the current `ClipboardManager.primaryClip` item 0).
  - `VoiceTypingScreen.kt` (no active on-device speech recognizer button wired in production tools grid).
  - `HandwritingScreen.kt` (no stylus/handwriting engine).
  - `PhysicalKeyboardScreen.kt` (modifier remapping disabled).
  - `GlideAndGesturesScreen.kt` (still marks Spacebar cursor control, Swipe delete, and Character diacritics as `"Planned in Milestone 2"` / disabled even though `GestureEngine.kt` already implements them).
  - `DictionaryScreen.kt` (not checked in depth here — verify before modifying).
- **Additional Indic Language Packs:** `language-packs/` contains template/skeleton manifests for `bengali`, `kannada`, `malayalam`, `tamil`, `telugu`, but `LanguageDefinitions.kt` and `transliteration-runtime-android` only ship `en-US`, `hi-IN`, `mr-IN`, `gu-IN`, `pa-IN`.
- **F2.18B Keybed Visual Reset & Minimal Contact Acknowledgement:** Currently frozen/pending F2.18A human approval (default `coreVisualMode = CoreVisualMode.VISUAL_OFF` leaves key presses visually unacknowledged).
- **Google Play / Public Release Gates:** 10 launch gates in `docs/release/LAUNCH_READINESS_GATES.md` are unchecked; release keystore/signing is still using debug signing in `app/build.gradle.kts` (`signingConfig = signingConfigs.getByName("debug")`).

---

## 4. Current Bugs, Code Risks & Where Work Stopped

### Where We Stopped
Per `docs/agent/CURRENT_STATE.md` and `docs/agent/NEXT_TASK.md`, development is **halted at the Human Physical Evaluation Gate for Fast Track F2.18A (Physical Keybed Reset)** on Nothing Phone 3 (`A024`):
- **Goal of current pause:** User physical testing of `app-baseApp-debug.apk` on `A024` comparing **Candidate A (`G1_BALANCED_DENSE` / "Profile X")** vs **Candidate B (`G2_ERGO_DENSE` / "Profile Y")** for:
  1. `NO_HIT` containment (blank Row 1 margins, suggestion rail, bottom chin).
  2. Edge tap false-reject rate on `Q`, `P`, `A`, `L`.
  3. Bottom-row ergonomics (whether Comma/Period/Language need width reallocated from Spacebar).
  4. Target confidence with larger key faces (+13.5% face area).

### Active Bugs & Architectural Defects Verified in Code / Repo Reports
1. **Uncommitted `gradle/wrapper/gradle-wrapper.properties` corruption (Observed in code):**
   - Line 8 currently contains stray text `w3333333333333333333333333333333333333333333333333333333333333333333`, which may break Gradle wrapper invocations until cleaned up.
2. **Overlap Order Inversion (`DOWN_ORDER != UP_ORDER`) & Residual Global Pointer Scalars (`InputSessionController.kt`):**
   - `InputSessionController.kt` commits characters on `ACTION_UP`, so rapid alternating two-thumb taps where Thumb 2 releases before Thumb 1 can invert letter order (e.g., `"TO"` -> `"OT"`).
   - Although `PointerSessionTrack` (`pointerTracks = Array(10)`) and `activeKeyPointers` were added, `InputSessionController.kt` still keeps and reads scalar fields (`activePressedKey`, `lastDownHardwareNs`, `lastUpHardwareNs`, `actionDownNs`, `hapticRequestNs`, `hysteresisActiveKey`, etc.)—for example in `TouchTimelineEvent` construction in `onTouchUp()`—which contaminates multi-pointer telemetry/state.
3. **120Hz Long-Tail MainThread Frame Contention (`FAIL_NOT_CLOSED` in `F2.17.5` report):**
   - `ime/src/main/AndroidManifest.xml` does not isolate `AerisInputMethodService` in `android:process=":ime"`. Perfetto trace analysis (`FAST_TRACK_F2_17_5_FRAME_MEASUREMENT_AND_STALL_CLOSURE.md`) showed `MainActivity` Compose `OutlinedTextField` recompositions contend on the same MainThread (`PID 25046`), causing `InputMethod` `P95 = 24.44–25.34 ms` (13.33% >8.33ms miss rate), plus a first-open Tools `LazyVerticalGrid` measure/JIT stall (`69.91 ms`). *(Note: report metrics not re-measured in this session.)*
4. **Numb Visual Feedback under `VISUAL_OFF`:**
   - `RuntimeKeyboardConfig.coreVisualMode` defaults to `CoreVisualMode.VISUAL_OFF` (to prevent the `#E1E0D9` white flash bug). While `ContactVisualHotState` + `CONTACT_ACK_V2/V3` exist behind toggles, default typing gives zero visual key-press feedback (`HI_PIXEL_CALM`, `HI_APPLE_FLUID_FEEL`, `HI_VISUAL_PREMIUM = FAIL_USER_OBSERVED`).
5. **Minor Code Discrepancies / Bugs Observed Directly in Source:**
   - `InKeyboardToolsPanel.kt:261`: Passes empty `onBackspace = {}` to `InKeyboardEmojiPanel`, so the emoji panel's backspace button does nothing.
   - `InputSessionController.kt:757 & 899`: `startSession()` and `updateLayoutForCurrentState()` call `LayoutPresetRepository.getGeometry(effectivePreset)` without passing `options.geometryProfile` (defaults to `G1_BALANCED_DENSE` instead of preserving `G0`/`G2` until config collector emits).
   - `LayoutOptions.kt` defaults (`showNumberRow = false`, `showEmojiKey = false`, `showLanguageSwitchKey = true`) differ from `RuntimeKeyboardConfig` defaults (`showNumberRow = true`, `showEmojiKey = true`, `showLanguageSwitchKey = false`).
   - `AerisInputMethodService.kt:211-215 & 298-300` persists `RuntimeKeyboardConfig` to `SharedPreferences("aeris_runtime_config")`, contradicting stale docstrings in `RuntimeKeyboardConfigStore.kt` saying Stage 1 config is RAM-only.
   - **Dirty Working Tree:** Dozens of modified/untracked `.kt`, `.md`, `.csv`, `.json`, and `.png` files sit uncommitted on top of `c62654b`.

---

## 5. Build, Run & Test Steps

> **Warning:** None of the commands below were executed in this handoff step. Also check/fix line 8 of `gradle/wrapper/gradle-wrapper.properties` before running `./gradlew`.

### Prerequisites (`docs/BUILD.md`, `gradle.properties`, `local.properties`)
- **JDK 21** (`gradle.properties` sets `org.gradle.java.home=C:/Program Files/Android/Android Studio/jbr`; CI uses Temurin JDK 21; `org.gradle.jvmargs=-Xmx2048m`).
- **Android SDK:** `compileSdk = 35`, `minSdk = 26`, `targetSdk = 35`, `arm64-v8a`. Set `ANDROID_HOME` or `local.properties` (`sdk.dir=...`).

### Unit Tests (CI-Verified Command Set in `.github/workflows/ci.yml`)
```powershell
.\gradlew.bat :touch-engine:test :gesture-engine:test :layout-engine:test :core-model:test :ime:testBaseAppDebugUnitTest --console=plain --no-daemon
```
*(Other modules with tests not in that CI one-liner: `:app:testBaseAppDebugUnitTest`, `:input-engine:test`, `:prediction-engine:test`, `:language-pack-tools:test`, `:training-tools:test`, `:transliteration-model-core:test`, `:transliteration-runtime-android:testBaseAppDebugUnitTest` — **unverified in this session**).*

### Build APKs / Bundles (`docs/BUILD.md`, `app/build.gradle.kts`)
```powershell
# Lightweight debug build (used in F2.18A physical testing):
.\gradlew.bat :app:assembleBaseAppDebug --console=plain --no-daemon

# Full INT8 ONNX transliteration debug APK:
.\gradlew.bat :app:assembleInt8ProductionDebug --console=plain --no-daemon

# Release bundle (note: currently uses debug signingConfig in app/build.gradle.kts):
.\gradlew.bat :app:bundleBaseAppRelease
```

### Install & Run on Android Device (Nothing Phone 3 / `A024`)
```powershell
adb install -r app\build\outputs\apk\baseApp\debug\app-baseApp-debug.apk
adb shell ime enable com.aeris.keyboard/com.aeris.ime.service.AerisInputMethodService
adb shell ime set com.aeris.keyboard/com.aeris.ime.service.AerisInputMethodService

# Optional F2.18A debug hit-map overlay & runtime geometry/profile broadcasts (AerisInputMethodService.kt):
adb shell setprop debug.aeris.hitmap 1
adb shell am broadcast -a com.aeris.keyboard.action.SET_GEOMETRY_PROFILE --es profile G2
adb shell am broadcast -a com.aeris.keyboard.action.SET_CORE_VISUAL_MODE --es mode CONTACT_ACK_V2
```

---

## 6. Key Requirements & Architectural Design Decisions

Grounded in `AGENTS.md`, `docs/agent/ARCHITECTURE_CONTRACTS.md`, and `docs/agent/DECISIONS.md`:

1. **Zero-Network Air-Gapped Privacy (Non-Negotiable):**
   - `INTERNET` and `ACCESS_NETWORK_STATE` permissions are forbidden (`tools:node="remove"`).
   - No keystroke/clipboard disk persistence; `InMemoryPersonalVocabularyStore` is RAM-only LRU (excluded in indic & sensitive fields).
2. **Single Unified `AerisKeyboardSurface` Canvas:**
   - Never replace Canvas key rendering with per-key Compose Material `Button`s or Views.
   - Maintain `KeyboardBaseBitmapCache` + `ContactVisualHotState` low/zero-allocation draw path.
3. **Touch & Geometry Invariants:**
   - `visualBounds != touchBounds` (visual gaps exist, touch hit-cells tile locally with strict `NO_HIT` outside keybed/row bounds).
   - **DOWN-based key ownership:** `ACTION_DOWN` locks primary key; release drift never retargets key; centroid override is permanently banned.
   - `Top-K` spatial probabilities (`TouchLikelihoodProvider`) are decoder-only evidence and must never mutate the visually pressed key.
   - **Gboard on Nothing Phone 3 (`A024`)** is the primary physical geometry baseline; never average Gboard + SwiftKey.
4. **Editor Precedence & Safety Fallback (Frozen):**
   - `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE` (`PHONE`, `NUMBER`, `NUMERIC_PASSWORD` keypads locked; suggestion rail 0dp; `EditorSpecificLayoutPrecedenceTest.kt` must stay 100% green).
   - `EmergencyLayout` must remain zero-disk-I/O and dependency-free.
5. **Visual & Motion Discipline:**
   - Pixel-calm aesthetic, Enter as sole accent, zero iOS/Liquid Glass styling, zero keycap press scaling/bouncing (`1.00x` scale), zero `#E1E0D9` white strobe flash.
   - Tools surface uses `P2 Premium Cards` inside the IME (not companion-app-only) and remains completely uncomposed/dormant when closed.
6. **Human Authority & Evidence Discipline:**
   - Physical human typing feel on target hardware overrides automated benchmarks.
   - Do not fabricate metrics or invent Indic mapping/corpus data (Indic layouts must trace to BIS IS 16350:2016 / TDIL / audited standards; AI4Bharat IndicCorp v1 NC is barred).
7. **Strict Scope Stop Rules (`CURRENT_STATE.md` / `ARCHITECTURE_CONTRACTS.md`):**
   - Do **not** start Phase 4D, Step 10 (Competitive Typing Benchmark), Step 11 (Confidence Abstention), or retrain `hi-IN.onnx` without explicit user sign-off.
   - Keep `hi-IN.onnx` / Ranker V3 / `BetaSafeCommitPolicy` (`MS183_KM20`) frozen while fixing keybed touch/feel.

---

## 7. Recommended Next Task

Execute in this strict order to keep workspace integrity and respect the F2.18A/F2.18B continuity sequence:

1. **Workspace Hygiene & Baseline Verification (First Action for Codex):**
   - Inspect `git diff gradle/wrapper/gradle-wrapper.properties` and remove the stray `w333...` line 8 corruption (without discarding valid work).
   - Run the CI test & build commands (`:touch-engine:test :gesture-engine:test :layout-engine:test :core-model:test :ime:testBaseAppDebugUnitTest` and `:app:assembleBaseAppDebug`) to verify the actual current working tree compiles and passes all unit tests cleanly.
   - Consider committing or stashing/checkpointing the verified F2.16–F2.18A working tree changes cleanly once green.
2. **Complete F2.18A Human Physical Gate (Requires User on `A024`):**
   - Obtain user physical verdict comparing `G1_BALANCED_DENSE` vs `G2_ERGO_DENSE` on Nothing Phone 3 (containment `NO_HIT`, `Q`/`P`/`A`/`L` edge false-rejects, bottom-row Comma/Period/Language comfort).
   - If bottom-row misses occur, finalize bottom-row width reallocation from Spacebar before locking geometry.
3. **Execute F2.18B (Keybed Visual Reset + Restrained Instant Contact Ack):**
   - On the approved F2.18A geometry, apply the neutral bed / tonal keycap visual polish and switch default contact acknowledgement from `VISUAL_OFF` to a calibrated `0ms` instant subtle luminance delta (`ContactVisualHotState` / `CONTACT_ACK_V2` or `V3`, zero white flash, zero animation/scale).
4. **Fix Remaining Verified Touch/Runtime Bugs:**
   - Fix `InputSessionController.kt` `getGeometry(effectivePreset, options.geometryProfile)` propagation in `startSession()` / `updateLayoutForCurrentState()` and `InKeyboardToolsPanel.kt` `onBackspace` wiring for `InKeyboardEmojiPanel`.
   - Address **Overlap Order Inversion** (`DOWN_ORDER` vs `UP_ORDER` arbiter) and remove remaining `InputSessionController` scalar field contamination in favor of `PointerSessionTrack`.
   - Evaluate isolating `AerisInputMethodService` (`android:process=":ime"` or SharedPreferences IPC considerations) / pre-warming Tools panel to close the F2.17.5 120Hz `P95` MainThread frame-delivery gap.
