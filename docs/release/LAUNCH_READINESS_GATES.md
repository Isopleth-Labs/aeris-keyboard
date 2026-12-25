# Aeris Keyboard — Launch Readiness Gates & Lifecycle Authority

**Repository:** `Isopleth-Labs/aeris-keyboard`  
**Current Visibility:** `PUBLIC`
**Authority:** Technical Architecture & Release Engineering  
**Last Updated:** 2026-12-21

---

## 1. Locked Status Declaration

```ini
PRODUCT_STATUS              = ACTIVE_DEVELOPMENT
REPOSITORY_VISIBILITY        = PUBLIC
PRODUCT_RELEASE_STATUS      = HOLD_UNTIL_LAUNCH_READY

PLAY_INTERNAL               = NOT_READY
PLAY_CLOSED_TEST            = NOT_READY
PLAY_PRODUCTION             = BLOCKED

GITHUB_PUBLIC_RELEASE       = BLOCKED
MAIN_BRANCH_PROTECTION      = ACTIVE_RULESET_30127582

MIGRATION_STATUS            = COMPLETE
PRODUCT_LAUNCH_STATUS       = NOT_READY
```

The repository ownership migration to `Isopleth-Labs` is complete, clean, and backed by encrypted local disaster-recovery archives. However, **Aeris is not yet launch-ready**. Source visibility was authorized separately. Release artifacts and Google Play production remain blocked. See the [publication audit](../security/PUBLICATION_REVIEW.md) for outstanding issues.

---

## 2. Authoritative Project Lifecycle

```text
PUBLIC DEVELOPMENT WITH PROTECTED MAIN
        ↓
FLAGSHIP EXPERIENCE CLOSURE
        ↓
RELEASE CANDIDATE (RC Freeze)
        ↓
PLAY INTERNAL TEST (Track 1)
        ↓
CLOSED / BETA TEST (Track 2)
        ↓
FINAL SECURITY + LICENSE AUDIT
        ↓
MAINTAINER RELEASE SIGN-OFF
        ↓
PLAY STORE PRODUCTION LAUNCH
```

---

## 3. The 10 Mandatory Launch Gates

All 10 gates must achieve `CLOSED_PASS` before any public release or production store rollout is approved:

### Gate 1: Core Typing Feel & Physical Dynamics
- [ ] Instant contact response without perceived lag or unacknowledged dwell.
- [ ] Natural two-thumb alternating flow without collision or sticking.
- [ ] Multi-pointer rollover tracking with zero swallowed taps.
- [ ] Overlap order inversion resolved on hardware.
- [ ] Restrained, crisp tactile haptic dispatch synchronized with contact.
- [ ] Zero white flashes or glaring OLED strobes (`#E1E0D9` permanently eliminated).

### Gate 2: UI, Geometry & Visual Hierarchy
- [ ] Calibrated resting geometry anchored to natural thumb reach on target hardware.
- [ ] Keycaps, visual gutters (4dp), and touch target hitboxes (`visualBounds != touchBounds`) verified.
- [ ] Modern, legible typography scale adhering to Aeris design tokens.
- [ ] Tools rail collapsing behind clean toggle (`[::]`) during active text input.
- [ ] Pixel-calm Light (`#F7F5F0`), Dark (`#202220`), and Sage accent (`#748C70`) themes.
- [ ] Full accessibility target area compliance (48x48dp effective).

### Gate 3: Language Intelligence & Correction Quality
- [ ] High-accuracy English, Hindi (InScript & Phonetic), Marathi, Gujarati, and Punjabi input flows.
- [ ] Sub-microsecond local trie candidate retrieval.
- [ ] Tailored Hinglish mixed-vocabulary suggestions.
- [ ] Low wrong-correction burden: autocorrect does not override intended uncommon or domain words.
- [ ] Zero deceptive or hallucinated suggestions.

### Gate 4: Runtime Stability & Platform Compatibility
- [ ] Zero crash sessions across continuous extended typing runs.
- [ ] Leak-free memory profile and bounded in-memory LRU cache (`max 5000 items`).
- [ ] Draw CPU under $\le 0.05\text{ms}$ per contact frame via `KeyboardBaseBitmapCache`.
- [ ] Smooth screen rotation and configuration changes without losing IME state.
- [ ] Seamless host-app compatibility across Chrome, WhatsApp, Messages, Termux, and search fields.

### Gate 5: Privacy, Security & Provenance Closure
- [ ] Zero network access: `android.permission.INTERNET` strictly absent in shipping manifest.
- [ ] Zero keystroke, clipboard, or message persistence to disk.
- [ ] Sensitive field shield: rail collapsed to 0dp for `PHONE`, `NUMBER`, and `NUMERIC_PASSWORD`.
- [ ] Clean secret & PII history scan via official TruffleHog v3 and automated AST audit.
- [ ] Authoritative mapping provenance: all layouts traced to BIS IS 16350 / TDIL standards.
- [ ] Samanantar and non-commercial assets strictly excluded from distributable binaries.

### Gate 6: Release Engineering & Artifact Signing
- [ ] Reproducible release build pipeline via `./gradlew :app:bundleBaseAppRelease`.
- [ ] Play App Signing and production upload keystores properly separated and air-gapped.
- [ ] SemVer consistency enforced between `build.gradle.kts`, `CHANGELOG.md`, and Git release tags.
- [ ] Automated CI (`Build & Verify Core Engines`) green on every merge.
- [ ] Validated Google Play Internal Testing track pipeline via Fastlane Supply.

### Gate 7: Store Marketing & Metadata Assets
- [ ] Factual, honest product copy: zero unmeasured buzzwords (*revolutionary, seamless, AI-powered*).
- [ ] Clean 1280x640 Open Graph social preview without debug/calibration artifacts.
- [ ] Native high-resolution store screenshots for light and dark themes using fictional demo copy.
- [ ] Accurate Play Store Data Safety form matching air-gapped zero-collection architecture.
- [ ] Hosted public privacy policy and verified support/contact email channels.

### Gate 8: Repository Hygiene & Staging Cleanliness
- [ ] Stale or superseded Dependabot pull requests closed.
- [ ] Ephemeral experimental branches (`bisect-*`) safely archived and pruned from primary remote.
- [ ] Working tree clean with strict `.gitattributes` line ending normalization.
- [ ] All CI third-party GitHub Actions pinned to immutable commit SHAs.

### Gate 9: Human Typist Physical Acceptance
- [ ] Real human physical thumb typing validation on Nothing Phone 3 (`A024`).
- [ ] Side-by-side competitive evaluation against Gboard and SwiftKey baselines.
- [ ] Zero "metrics pass but feel bad" exceptions: human physical acceptance overrides automated metrics.

### Gate 10: Release Candidate Freeze
- [ ] One frozen Release Candidate build (`v0.1.0-rc1`) built and verified end-to-end.
- [ ] Complete smoke test on physical test devices running Android 14/15/17.
- [ ] Full sign-off by repository maintainer before publishing release artifacts.

---

## 4. Operational Invariant

> **Rule:** No keyboard feature development may bypass physical touch feel and contact response evaluation. Engineering must prioritize human typing quality over artificial release velocity.
