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

## GitHub APK release procedure

A version tag triggers tests and stages an **unsigned** BaseApp release candidate for seven days. It does not publish an installable file. Keep the master key in the offline vault. Never add it to Actions. The Play upload key signs only Play bundles.

1. Restrict version tags and workflow dispatch to trusted release maintainers. Confirm the reviewed tag commit and its version name. Obtain the SHA-256 certificate fingerprint of the app-signing identity from an independent trusted record. Configure the public fingerprint in the repository variable `AERIS_APP_SIGNING_CERT_SHA256` as 64 hexadecimal characters without colons. Do not use the Play upload certificate or a debug certificate.
2. Review the exact candidate from that tag on the signing workstation before signing. Verify package, version, version code, permissions and build provenance. Sign the APK offline using the master key. Record the signed file SHA-256 **on that workstation** and verify the signing certificate. No private key or signing password is an input to the GitHub workflow.
3. Upload only the signed APK to a separate, unpublished staging draft in this repository. Use a staging draft name distinct from the release tag. Record its numeric asset ID. Never publish the staging draft. Run GitHub Release manually, selecting the exact release tag under **Use workflow from** and entering the same tag, asset ID and offline digest. The publish job has no checkout and checks the file hash, certificate, package, version, debuggability and network permissions. It creates the release on an existing tag with the verified APK and SHA256SUMS.txt. No AAB is published to GitHub.
4. Verify the public download and certificate independently. If the asset cannot be fetched or a check fails, investigate before retrying. Do not use a weaker signing path.

### Existing installations

On 27 December 2026 the repository API returned zero releases and zero runs of the prior GitHub release workflow. This cannot exclude private sideloads or deleted releases. Check the deployed signer and version code before distributing a new build. An installation with a different, incompatible certificate cannot take an in-place update. Preserve those installs and their data. Do not recommend uninstalling or clearing data as an update procedure. Keep such users on the original channel until an independently reviewed migration or opt-in backup and restore path exists. Never upload keyboard data to support migration.
