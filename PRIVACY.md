# Aeris Keyboard — Privacy Policy

*Last updated: October 7, 2026*  
*Status: Initial Release Draft*

---

## The Core Commitment

**Aeris is designed so typing stays on your phone.**

Most modern keyboards treat what you write as training data for cloud services. Aeris takes the opposite approach: the keyboard operates **100% locally on your device** and does not possess the technical capability to send your text over the internet.

---

## 1. Network Access

Aeris does **not** request or declare the `android.permission.INTERNET` permission in its Android application manifest.

Because the operating system does not grant network access to Aeris:
- It cannot connect to external servers.
- It cannot upload what you type.
- It cannot download tracking scripts or ads.
- It cannot transmit background diagnostic telemetry.

---

## 2. What Happens to What You Type

- **Keystrokes**: When you tap a key, the character is passed directly to the active app via Android’s standard `InputConnection` system API. Your keystrokes are never logged to a hidden file, recorded in a database, or transmitted anywhere.
- **Transliteration & Predictions**: When you type Indic languages phonetically (e.g. typing *namaste* to get *नमस्ते*), the conversion is performed in real time by an on-device dictionary and a local machine learning runtime. No cloud lookups occur.
- **Passwords & Sensitive Fields**: When you enter a password, credit card number, or PIN, Aeris detects the secure input type and completely suspends all prediction engines, dictionary lookups, and suggestion rails.

---

## 3. Clipboard Handling

Aeris includes an optional in-keyboard clipboard tool for user convenience:
- Clipboard contents are inspected **only when you explicitly open the clipboard panel or tap Paste**.
- Copied text is never permanently logged or saved to disk.
- Cleared items are removed immediately from temporary memory.

---

## 4. Telemetry & Analytics

Aeris does not include third-party analytics SDKs, advertising libraries, or crash reporting services (such as Firebase, Sentry, or Google Analytics).

- Internal performance counters (such as key tap latency and memory usage) exist purely in transient device RAM to help keep typing responsive.
- These counters are erased as soon as the keyboard process closes and cannot be exported off the device.

---

## 5. Device Permissions

Aeris requests only the minimum permissions necessary for keyboard functionality:
- **Vibrate (`VIBRATE`)**: Used solely to provide tactile haptic feedback when you press a key.
- **No Location, No Contacts, No Camera, No Microphone, No Storage**: Aeris does not ask for or access your contacts, files, camera, or microphone.

---

## 6. Open Verification

Because Aeris is engineered for verifiable privacy, you can audit its behavior:
- Verify that `android.permission.INTERNET` is absent in our Android manifest.
- Check that outgoing network traffic while typing is zero using any on-device network monitor (such as NetGuard, PCAPdroid, or Android Studio Network Profiler).

---

## 7. Contact & Questions

If you have questions about Aeris privacy practices or wish to review our source code:
- **Repository**: [https://github.com/Isopleth-Labs/aeris-keyboard](https://github.com/Isopleth-Labs/aeris-keyboard)
- **Security & Privacy Issues**: Open an issue on GitHub or email `privacy@aeriskeyboard.org`.

> *Legal Notice: This privacy policy describes the actual technical behavior of Aeris Keyboard. While written to meet Google Play and regulatory transparency requirements, formal legal counsel review may be conducted prior to commercial distribution.*
