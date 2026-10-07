# Aeris Keyboard — Release Signing & Multi-Store Strategy

This document establishes the cryptographic signing architecture for Aeris releases across Google Play, GitHub Releases, Amazon Appstore, Samsung Galaxy Store, and direct APK distribution.

---

## 1. The Core Decision: App Signing Key Ownership

Before publishing the first release to Google Play Production, the team must decide between two architectural signing models:

```text
┌────────────────────────────────────────────────────────────────────────┐
│                        ARCHITECTURAL TRADE-OFF                         │
├───────────────────────────────────┬────────────────────────────────────┤
│ MODEL A: Google-Managed Key       │ MODEL B: Developer-Managed Common  │
│ (Standard Play App Signing)       │ (Self-Generated App Signing Key)   │
├───────────────────────────────────┼────────────────────────────────────┤
│ • Google generates & holds the    │ • Developer generates master key   │
│   master app signing key.         │   and uploads it to Google Play.   │
│ • Developer holds Upload Key only.│ • The exact SAME key signs APKs    │
│ • Loss of upload key is recoverable│   for Amazon, Samsung, and GitHub. │
│   via Google Play Console support.│ • Users can seamlessly update APKs │
│ • APKs from GitHub/Amazon have a   │   installed across different stores│
│   DIFFERENT signature than Play   │   without Android signature errors.│
│   Store installs (no cross-store  │ • LOSS OF KEY IS PERMANENT &       │
│   seamless APK upgrades).         │   UNRECOVERABLE.                   │
└───────────────────────────────────┴────────────────────────────────────┘
```

---

## 2. Recommendation for Aeris

### Preferred Model: **Model B (Developer-Owned Master Key with Play App Signing)**
Because Aeris is an open-source / privacy-conscious keyboard distributed both on **Google Play** and directly via **GitHub Releases / F-Droid / Amazon Appstore**:
1. Generating a developer-owned RSA 4096-bit master signing key ensures that an APK downloaded from GitHub or an alternative store shares the identical cryptographic signature as Google Play.
2. A user who installed Aeris from GitHub can later update seamlessly from Google Play or vice-versa without seeing Android's `INSTALL_FAILED_UPDATE_INCOMPATIBLE` error.
3. When enabling Play App Signing, select **"Export and upload a key from Java keystore"** using PEPK (Play Encrypted Private Key tool). Google Play manages ongoing distribution keys while matching your offline master key.

---

## 3. Key Hierarchy & Separation

Aeris maintains strict two-tier key separation:

```text
1. Master App Signing Key (Offline Vault)
   ├── Used to sign GitHub Releases, Amazon, and Samsung builds
   ├── Uploaded encrypted via PEPK to Google Play App Signing
   └── Kept strictly in offline hardware/vault storage (NEVER on CI)

2. Play Upload Key (CI Secret Storage)
   ├── Used by GitHub Actions to sign release AABs uploaded to Play Console
   ├── Google Play verifies the upload key, strips it, and re-signs with App Key
   ├── Stored as base64 secret: PLAY_UPLOAD_KEYSTORE_BASE64 in GitHub Secrets
   └── If compromised, can be reset in Play Console without affecting users
```

---

## 4. Keystore Generation Procedure

### Generating Master App Signing Key
```bash
keytool -genkeypair -v \
  -keystore aeris-master-release.jks \
  -alias aeris-master \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -storetype PKCS12
```

### Generating CI Upload Key
```bash
keytool -genkeypair -v \
  -keystore aeris-upload-release.jks \
  -alias aeris-upload \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -storetype PKCS12
```

---

## 5. Security Invariants (Never Break)

- **NEVER** commit `.jks`, `.keystore`, `.p12`, or `.pem` files to Git.
- **NEVER** print keystore passwords, aliases, or base64 strings in logs or pull requests.
- **NEVER** share the master app signing key with CI runners; CI only needs the upload key.
- Verify that `.gitignore` contains explicit rules blocking all keystore extensions (`*.jks`, `*.keystore`).
