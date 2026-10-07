# Changelog

All notable changes to Aeris Keyboard are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [0.1.0] - 2026-10-07

### Added
- **Multilingual Typing**: Full typing support for English and Indian languages including Hindi, Marathi, Gujarati, and Punjabi.
- **Natural Script Input**: Standard InScript layouts alongside phonetic Roman-to-native script typing.
- **Hinglish Mixed Typing**: Seamless suggestions and prediction for conversational mixed Hindi-English phrasing.
- **Pixel-Calm Interface**: Warm-neutral Material 3 visual theme designed for visual comfort and high legibility.
- **Customizable Layouts**: Clean layout switching and quick settings access directly from the keyboard surface.
- **Tactile Haptic Feedback**: Subtle vibration profiles synchronized with key actuation.

### Improved
- **Two-Thumb Rapid Typing**: Coherent key registration during fast alternation between left and right thumbs.
- **Touch Accuracy**: Dynamic touch likelihood calculation that accommodates natural finger landing variation without expanding visual key bounds.
- **Keypad Responsiveness**: Smooth single-pass hardware canvas rendering with consistent low-latency keystroke delivery.
- **Number & Phone Entry**: Instant zero-delay keypad transitions when focusing on phone number, PIN, or numeric fields.

### Fixed
- Resolved edge-tap boundary ambiguity between adjacent vowel keys.
- Prevented unintended double space insertion during rapid sentence endings.
- Fixed key release latency during fast consecutive keystrokes.

### Privacy / Security
- **Air-Gapped Operation**: Build verified with zero network permissions (`android.permission.INTERNET` absent).
- **Sensitive Field Shielding**: Suggestion rail automatically collapses to 0dp and personal learning completely disengages when typing passwords, PINs, or card numbers.
- **Transient Memory Only**: Ephemeral user vocabulary cache operates strictly in RAM and is discarded when the keyboard process ends.
