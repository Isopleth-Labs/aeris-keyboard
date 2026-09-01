# 01 — Product Requirements Document

> **Aeris Keyboard — Product Requirements Document (PRD)**
> Version 0.1 · 2026-08-31

---

## 1. Product Vision

**Aeris Keyboard** is a privacy-first Android keyboard that blends industrial precision with calm fluidity. It delivers a focused, expressive, and completely private typing experience.

### Tagline
```
Calm. Precise. Private.
```

### Elevator Pitch
A keyboard that helps you think, express, and stay in control. Aeris never connects to the internet, never tracks you, and learns from you — privately, on your device. Every key responds with accuracy and intention. Every detail is designed for clarity, speed, and complete privacy.

---

## 2. Problem Statement

### What's Wrong with Current Keyboards

| Problem                          | Impact                                                        |
|----------------------------------|---------------------------------------------------------------|
| **Privacy erosion**              | Keyboards transmit keystrokes, learned data, and clipboard to cloud servers |
| **Bloated features**             | Social features, stickers, games distract from core typing    |
| **Poor offline experience**      | Many keyboards degrade significantly without internet          |
| **One-size-fits-all layouts**    | No support for users who want compact, dense, or custom layouts |
| **Aggressive data collection**   | Analytics SDKs, ad tracking, and usage profiling               |
| **No transparency**              | Users can't see what data the keyboard collects or sends       |

### Why Aeris Exists
Users who care about privacy, typing quality, and customization have no premium option that truly respects their data. Aeris fills this gap with a keyboard that is architecturally incapable of leaking typed content.

---

## 3. Target Users

### Primary Personas

| Persona                  | Description                                                    | Key Need                           |
|--------------------------|----------------------------------------------------------------|-------------------------------------|
| **Privacy-Conscious User** | Professionals, journalists, activists who handle sensitive information | Absolute certainty that typed content stays on-device |
| **Typing Enthusiast**     | Users who care deeply about keyboard feel, layout, and responsiveness | Customizable layouts, precision, speed |
| **Multilingual User**     | Users who type in 2+ languages daily, including Indic scripts  | Smooth language switching, transliteration |
| **Power User**           | Users who want clipboard management, text tools, and deep customization | Tools, macros, text editing features |

### Secondary Personas

| Persona                  | Description                                                    | Key Need                           |
|--------------------------|----------------------------------------------------------------|-------------------------------------|
| **Minimalist**           | Users who want a clean, simple, distraction-free keyboard       | No bloat, calm design               |
| **Accessibility User**   | Users with motor or visual needs                                | Large keys, high contrast, voice input |
| **Developer**            | Technical users who want symbol access and custom layouts       | Symbol layers, custom key maps      |

---

## 4. Product Principles

1. **Privacy is architecture, not a setting.** The keyboard is structurally designed to prevent data leakage.
2. **Typing comes first.** Every feature must enhance, not distract from, the typing experience.
3. **Calm, not noisy.** Subtle animations, muted colors, intentional feedback — no visual clutter.
4. **Works everywhere.** Full functionality offline, on any device, in any app.
5. **Your keyboard, your way.** Deep customization without complexity.
6. **Transparent.** Users can see exactly what data exists and where it goes.

---

## 5. Product Scope & Release Phasing

### 5.1 V1 Scope Freeze (Target for Initial Release)

The V1 release is strictly focused on creating an impeccably fast, responsive, and private typing experience.

```
V1 FROZEN SCOPE
│
├── Core IME & Typing
│   ├── Tap key input with instant character commit (≤ 20ms latency)
│   ├── Autocorrect with instant backspace-undo
│   ├── Next-word suggestions & word completion
│   ├── Basic on-device learning (word & bigram frequency)
│   └── Compiled EmergencyLayout fail-safe
│
├── Layouts & Scripts
│   ├── Standard QWERTY & Precision QWERTY
│   ├── Xperia Compact (decoupled visual vs touch geometry)
│   ├── Classic Typewriter & Soft Typewriter
│   ├── One-Handed Mode (Left / Right pinned)
│   ├── 12-Key Phonepad (Predictive & Multi-tap)
│   ├── Hindi Layouts (InScript, Remington, KrutiDev Familiar, Phonetic)
│   ├── Gujarati Layouts (Standard, Phonetic, Compact)
│   ├── Punjabi Layouts (Gurmukhi Standard, Phonetic, Compact)
│   └── Basic Custom Layout Editing (save, duplicate, rename, export/import JSON)
│
├── Interactions & Gestures
│   ├── Haptic feedback (5 distinct haptic profiles & intensity slider)
│   ├── Key popups & character previews
│   ├── Long-press character variants & symbols
│   ├── Downward symbol flick input
│   ├── Spacebar swipe cursor navigation
│   └── Backspace swipe-left word deletion
│
├── Privacy & Security
│   ├── 100% Offline IME Process (`:ime` with no INTERNET permission)
│   ├── Automatic Secure Typing Mode on sensitive & password fields
│   ├── Encrypted local clipboard history (with auto-expiry & password exclusion)
│   ├── Hardware-backed encrypted dictionary (SQLCipher AES-256)
│   ├── Private / Incognito Mode toggle
│   └── Diagnostics sanitizer with mandatory user preview & consent gate
│
└── Settings Application (`:app-settings`)
    ├── Languages & per-language layout bindings
    ├── Keyboard & Feel (haptics, sound, gestures)
    ├── Appearance (Light, Dark, Dynamic Color, surface styles)
    ├── Smart Typing (toggle predictions, autocorrect, suggestions)
    ├── Privacy Vault controls & One-Tap "Clear All Personal Data"
    └── Layout Editor (geometry sliders, bottom row profiles, JSON share)
```

### 5.2 Post-V1 Roadmap (Explicitly Deferred)

To preserve focus on core IME speed and reliability, the following features are **explicitly deferred** to subsequent releases:

| Deferred Feature | Target Milestone | Rationale |
|---|---|---|
| **Glide / Trace Typing** | V1.5 | Requires extensive touch path gesture modeling |
| **Split Tablet Layout** | V1.5 | Tablet-specific responsive UI optimization |
| **Dense Productivity Layout (BlackBerry)** | V1.5 | Advanced symbol layer mapping |
| **Visual Touch Calibration Tool** | V1.5 | Advanced diagnostic UI |
| **Handwriting Recognition** | V2.0 | High ML model footprint and canvas complexity |
| **Cloud-Assisted Voice & Translation** | V2.0 | Network service dependencies |
| **Emoji Mix / Sticker Tools** | V2.0 | Non-essential expression features |
| **Community Layout Marketplace** | V2.0 | Cloud repository and user moderation required |
| **Custom Automation Macros & Shortcut Bar** | V2.0 | Power-user feature requiring mature editor |

---

## 6. Non-Functional Requirements

| Requirement               | Target                                                          |
|----------------------------|-----------------------------------------------------------------|
| Key-to-screen latency      | ≤ 20ms                                                          |
| Keyboard cold open          | ≤ 200ms                                                         |
| Memory (idle)              | ≤ 40MB                                                          |
| Memory (active)            | ≤ 80MB                                                          |
| APK size (core)            | ≤ 15MB                                                          |
| Battery impact             | ≤ 3% per hour of active typing                                  |
| Minimum Android version    | Android 8.0 (API 26)                                            |
| Offline capability         | 100% core functionality                                         |
| Accessibility              | WCAG 2.1 AA compliance                                          |

---

## 7. Out of Scope (v1)

- Cloud sync of user data
- Social features (stickers, avatars, profiles)
- In-keyboard games
- Ad-supported features
- User accounts or login
- Desktop/iOS/web versions
- Third-party keyboard plugin API

---

## 8. Success Metrics

| Metric                            | Target (6 months)    | Measurement                |
|-----------------------------------|----------------------|----------------------------|
| Play Store rating                 | ≥ 4.5 stars          | Play Console               |
| Daily active users                | 50,000               | Anonymous install count    |
| Crash-free rate                   | ≥ 99.5%              | Diagnostic reports         |
| Typing speed (user average)       | ≥ 45 WPM             | Local statistics           |
| User retention (30-day)           | ≥ 60%                | Anonymous retention        |
| Permission audit                  | Zero unauthorized     | Automated manifest check   |

---

## 9. Competitive Landscape

| Keyboard         | Privacy      | Customization | Offline    | Open Source |
|------------------|--------------|---------------|------------|-------------|
| Gboard           | ⚠️ Cloud      | Medium        | Partial    | No          |
| SwiftKey         | ⚠️ Cloud      | Medium        | Partial    | No          |
| Samsung Keyboard | ⚠️ Some cloud | Low           | Mostly     | No          |
| FlorisBoard      | ✅ Local      | High          | Yes        | Yes         |
| AnySoftKeyboard  | ✅ Local      | Medium        | Yes        | Yes         |
| **Aeris**        | ✅ Local      | Very High     | Yes        | TBD         |

### Aeris Differentiators
1. **Privacy as architecture** — not just a policy, but structural enforcement
2. **Xperia Compact layout** — precision layout no other keyboard offers
3. **Calm design language** — industrial, muted, intentional
4. **Deep layout customization** — import/export, visual editor, per-language
5. **Indic language excellence** — first-class support for Hindi, Gujarati, Punjabi, Marathi

---

## Document References

| Document                         | Relationship                                              |
|----------------------------------|-----------------------------------------------------------|
| Reference Design Architecture    | Translates these requirements into architectural rules     |
| Feature Specification            | Breaks down each capability into detailed behavior         |
| UI/UX Specification              | Defines the visual and interaction design                  |
| Test & QA Specification          | Validates all requirements are met                         |

---

*This PRD defines what Aeris Keyboard must do and why. It is the foundation for all other specification documents.*
