## Summary
<!-- Explain what this PR changes, why it is needed, and link to the relevant issue. -->

Fixes #

## Type of Change
- [ ] Bug fix (non-breaking fix for typing, touch, or render defect)
- [ ] New feature (non-breaking functionality addition)
- [ ] Performance optimization (latency reduction, alloc-free render path)
- [ ] Language pack / layout update (provenance verified)
- [ ] Release engineering / CI / documentation

## Invariant Verification Checklist
Every contributor and reviewer must verify these locked Aeris architectural invariants:

- [ ] **Zero Network Access**: `android.permission.INTERNET` is NOT requested or referenced anywhere.
- [ ] **Editor Layout Precedence**: `EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_PREFERENCE`. Phone and numeric keypads remain frozen.
- [ ] **Single Canvas Surface**: Keyboard keys are rendered strictly via `AerisKeyboardSurface` on Canvas, never individual Compose Buttons.
- [ ] **Dual Touch Bounds**: `visualBounds != touchBounds` is strictly maintained. Zero dead zones between keys.
- [ ] **Emergency Fallback**: `EmergencyLayout` remains operational as zero-disk-I/O safety fallback.
- [ ] **Secret Hygiene**: Zero API tokens, keystores, personal machine paths, or credentials committed.

## Testing & Validation
- [ ] Unit tests pass: `./gradlew :touch-engine:test :gesture-engine:test :layout-engine:test :core-model:test :ime:testBaseAppDebugUnitTest`
- [ ] Clean build: `./gradlew assembleBaseAppDebug`
- [ ] Tested on target device / emulator: (Specify device model and Android version)
