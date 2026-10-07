# Aeris Keyboard — Store Screenshot & Creative Asset System

This directory maintains the visual identity, brand guidelines, and screenshot production system for Google Play and other Android app stores.

---

## 1. Directory Structure

```text
screenshots/store/
├── source/         # High-resolution raw device screen captures (1080x2400)
├── generated/      # Post-processed store cards with framed devices and copy
├── reference/      # Brand color palettes, typography specs, and layout templates
└── README.md       # Creative specifications and production workflow
```

---

## 2. Brand Visual DNA

Aeris follows a **Pixel-calm, industrial minimalism** visual philosophy:
- **Tone**: Quiet, precise, modern, trustworthy.
- **Backgrounds**: Soft warm neutrals in Light (`#F7F5F0`) and deep charcoal in Dark (`#202220`).
- **Primary Accent**: Muted Sage Green (`#748C70`) applied sparingly (action buttons and active indicators only; 90-8-2 balance rule).
- **Typography**: Clean sans-serif hierarchy (Inter / Roboto), regular weights (~21sp for keycaps, never bolded).
- **Prohibitions**: No gaming RGB lighting, no glossy glassmorphism, no artificial 3D device tilts, no fake notifications.

---

## 3. Creative Asset Specifications

| Asset | Dimensions | Format | Max Size | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| **App Icon** | 512 × 512 px | PNG (32-bit, no alpha) | 1 MB | Google Play store icon |
| **Feature Graphic** | 1024 × 500 px | PNG / JPEG (24-bit) | 15 MB | Play Store header banner |
| **Phone Screenshots** | 1080 × 2400 px (9:16) | PNG | 8 MB / img | Main store listing gallery (minimum 4, maximum 8) |
| **Social Preview** | 1200 × 630 px | PNG / JPEG | 2 MB | GitHub OpenGraph card & media kits |

---

## 4. Screenshot Sequence & Copy Specification

Every screenshot uses **100% fictional, realistic demo text**. Personal chats, real phone numbers, and competitor logos are strictly forbidden.

### Scene 01: Fast & Responsive Typing
- **Headline**: Fast, fluid typing on every tap
- **Subtitle**: Instant touch response with zero key lag
- **Visual**: English layout active in a clean note-taking app with realistic phrasing:
  `"Let's finalize the meeting agenda for tomorrow morning."`

### Scene 02: Private & 100% Offline
- **Headline**: Stays on your phone. Completely offline.
- **Subtitle**: No internet permission. Zero cloud logging.
- **Visual**: Keyboard active with Android permission info overlay or privacy badge showing no network access.

### Scene 03: Conversational Hinglish
- **Headline**: Natural bilingual texting
- **Subtitle**: Type mixed Hindi-English without fighting autocorrect
- **Visual**: Input field showing:
  `"Kal subah 10 baje milte hain, coffee ready rakhna."`

### Scene 04: Native Indic Transliteration
- **Headline**: Type phonetically. Read in native script.
- **Subtitle**: Instant on-device Roman-to-Devanagari conversion
- **Visual**: User types `namaste`, spacebar commits `नमस्ते` with candidate rail showing alternatives.

### Scene 05: One-Tap Multilingual Switching
- **Headline**: Five languages, one keyboard
- **Subtitle**: English, Hindi, Marathi, Gujarati, and Punjabi
- **Visual**: Language switch key pressed showing quick picker dialog highlighting supported Indian languages.

### Scene 06: Clean, Calm Interface
- **Headline**: Quiet design that respects your focus
- **Subtitle**: Soft tonal surfaces, clean keycaps, zero distractions
- **Visual**: Full portrait keyboard surface in Warm Sage light theme and Charcoal dark theme side-by-side.

### Scene 07: Tactile Personalization
- **Headline**: Tuned to your typing rhythm
- **Subtitle**: Height presets, key popups, and refined haptic profiles
- **Visual**: Aeris In-Keyboard Quick Settings sheet open with height sliders and haptic feedback selector.

### Scene 08: Security in Sensitive Fields
- **Headline**: Automatic safety in passwords & PINs
- **Subtitle**: Prediction engine immediately suspends during secure input
- **Visual**: Numeric password PIN keypad showing zero suggestion rail (collapsed at 0dp) and secure keypad layout.

---

## 5. Automated Generation via Fastlane Screengrab

Deterministic screenshot testing is executed using `screengrab`:
```bash
cd fastlane
bundle exec fastlane screenshots
```
Generated frames are written to `screenshots/store/generated/` and synced to `fastlane/metadata/android/` for store deployment.
