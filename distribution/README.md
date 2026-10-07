# Aeris Keyboard — Distribution Architecture

This directory defines the multi-channel artifact distribution architecture for Aeris Keyboard (`com.aeris.keyboard`).

---

## 1. Directory Structure

```text
distribution/
├── play/           # Google Play specific packaging notes, track configurations
├── github/         # Direct APK release packaging, SHA256 checksums, release notes
├── other-stores/   # Staging specifications for Amazon Appstore, Samsung Galaxy Store, F-Droid
├── output/         # Local staging directory for generated release binaries (gitignored)
└── README.md       # Distribution architecture guide
```

---

## 2. Release Channels

| Channel | Format | Signing Key | Distribution Method | Status |
| :--- | :--- | :--- | :--- | :--- |
| **Google Play** | AAB | Play App Signing (via Upload Key) | Fastlane Supply / Play Console | Configured |
| **GitHub Releases** | Universal APK + AAB | Master App Signing Key | GitHub Release Workflow | Configured |
| **Amazon Appstore** | Universal APK | Master App Signing Key | Developer Console Upload | Pending Credentials |
| **Samsung Galaxy Store**| Universal APK | Master App Signing Key | Seller Portal Upload | Pending Credentials |
| **F-Droid / Open Repos**| Source / APK | F-Droid Key or Master Key | F-Droid Metadata Recipe | Future Track |

> **Transparency Note**: Amazon Appstore and Samsung Galaxy Store pipelines are specified as architectural targets. They are not marked as active until developer credentials and API access are established.

---

## 3. Standard Distribution Package Output

Every release candidate generates a standardized asset bundle in `distribution/output/`:

```text
distribution/output/
├── aeris-keyboard-v<VERSION>.apk           # Signed standalone universal APK
├── aeris-keyboard-v<VERSION>-bundle.aab    # Signed Android App Bundle
├── SHA256SUMS.txt                          # Cryptographic verification hashes
├── release_metadata.json                   # Machine-readable version & build info
└── RELEASE_NOTES.md                        # User-facing change summary
```

### Format of `release_metadata.json`
```json
{
  "versionName": "0.1.0",
  "versionCode": 1,
  "packageName": "com.aeris.keyboard",
  "minSdkVersion": 26,
  "targetSdkVersion": 35,
  "internetPermission": false,
  "privacyPolicyUrl": "https://github.com/amitkumar-bit/aeris-keyboard/blob/main/PRIVACY.md",
  "license": "Apache-2.0"
}
```
