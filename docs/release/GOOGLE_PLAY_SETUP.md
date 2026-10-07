# Google Play Console Setup & Initial Release Guide

This document defines the exact step-by-step procedure required to configure Google Play Console for **Aeris Keyboard** (`com.aeris.keyboard`) from scratch.

---

## 1. Prerequisites

- Active **Google Play Developer Account** ($25 one-time registration).
- Package Name confirmed: `com.aeris.keyboard`.
- Public Privacy Policy URL hosted (e.g. `https://github.com/amitkumar-bit/aeris-keyboard/blob/main/PRIVACY.md` or dedicated site).

---

## 2. Step 1: Create Application in Google Play Console

1. Navigate to **Google Play Console** (`play.google.com/console`).
2. Click **Create app**:
   - **App name**: `Aeris Keyboard`
   - **Default language**: `English (United States) - en-US`
   - **App or game**: `App`
   - **Free or paid**: `Free`
3. Accept the **Developer Program Policies** and **US export laws** checkboxes.
4. Click **Create app**.

---

## 3. Step 2: Configure Play App Signing

Google Play requires **Play App Signing** for Android App Bundles (AAB).

1. In the Play Console side menu, navigate to **Release > Setup > App signing**.
2. Under **App signing key**:
   - Select **Use Google-generated key** (recommended for pure Play Store distribution) OR
   - Select **Export and upload a key from Java keystore** if maintaining a common signing identity for Amazon/Samsung/F-Droid (see [SIGNING_STRATEGY.md](file:///docs/release/SIGNING_STRATEGY.md)).
3. Under **Upload key**:
   - Generate an **Upload Keystore** locally:
     ```bash
     keytool -genkeypair -v \
       -keystore aeris-upload-keystore.jks \
       -alias aeris-upload \
       -keyalg RSA \
       -keysize 4096 \
       -validity 10000 \
       -storetype PKCS12
     ```
   - Export the upload certificate:
     ```bash
     keytool -export -rfc \
       -keystore aeris-upload-keystore.jks \
       -alias aeris-upload \
       -file upload_certificate.pem
     ```
   - Upload `upload_certificate.pem` to Google Play Console.
4. **CRITICAL SECURITY RULE**:
   - Save `aeris-upload-keystore.jks` in an offline password manager / encrypted vault.
   - **NEVER** commit `*.jks` or `*.keystore` to Git.

---

## 4. Step 3: Google Play Developer API & Workload Identity Federation

To enable automated deployments via Fastlane Supply and GitHub Actions:

### Option A: Workload Identity Federation (Recommended — Zero Long-Lived Keys)
1. In Google Cloud Console, enable **Google Play Android Developer API**.
2. Configure **Workload Identity Pool** and provider linked to `github.com/amitkumar-bit/aeris-keyboard`.
3. Create a dedicated Service Account: `aeris-play-deployer@<project-id>.iam.gserviceaccount.com`.
4. Grant the Service Account the `Workload Identity User` role.
5. In Google Play Console under **Users and permissions**, invite the Service Account with permissions:
   - *Edit and delete draft releases*
   - *Release apps to testing tracks*
   - *Manage store listing metadata*

### Option B: Service Account JSON Key (Standard Fallback)
1. If WIF is not supported by the local environment, create a Service Account key in Google Cloud Console.
2. Store the JSON key strictly in GitHub Actions Secrets as `PLAY_SERVICE_ACCOUNT_JSON`.
3. **NEVER** commit the JSON key to Git.

---

## 5. Step 4: First Manual AAB Upload (Internal Testing Track)

Before automated Fastlane pipelines can publish, Google Play requires the very first artifact to be uploaded manually to initialize the package name:

1. Build the release App Bundle:
   ```bash
   ./gradlew :app:bundleBaseAppRelease
   ```
2. In Google Play Console, go to **Testing > Internal testing**.
3. Click **Create new release**.
4. Drag and drop `app/build/outputs/bundle/baseAppRelease/app-baseApp-release.aab`.
5. Enter Release Name: `0.1.0 (1)`.
6. Enter Release Notes from [fastlane/metadata/android/en-US/changelogs/1.txt](file:///fastlane/metadata/android/en-US/changelogs/1.txt).
7. Click **Save** and **Review release**.
8. Click **Start rollout to Internal testing**.

---

## 6. Step 5: App Content Declarations & Policy Questionnaire

Complete all items under **Policy and programs > App content**:

1. **Privacy Policy**:
   - Submit the public URL to `PRIVACY.md`.
2. **App Access**:
   - Select: *All functionality is available without special access restrictions*.
3. **Ads**:
   - Select: *No, my app does not contain ads*.
4. **Content Rating**:
   - Complete the IARC questionnaire:
     - Category: Utility / Productivity.
     - Violence / Sexual Content / Offensive Language: *No*.
     - Sharing User Location: *No*.
     - Digital Purchases: *No*.
   - Result: Typically rated **Everyone (PEGI 3 / USK 0)**.
5. **Target Audience & Content**:
   - Target age group: 13 and older (or All ages).
6. **Data Safety**:
   - Complete the form strictly following [PLAY_DATA_SAFETY_DRAFT.md](file:///docs/release/PLAY_DATA_SAFETY_DRAFT.md).
   - Core answer: **No user data is collected or shared**.
7. **Government Apps**:
   - Select: *No*.
8. **Financial Features**:
   - Select: *My app doesn't provide any financial features*.

---

## 7. Step 6: Store Listing Assets

Under **Grow > Store presence > Main store listing**:
- **App name**: `Aeris Keyboard` (from `fastlane/metadata/android/en-US/title.txt`)
- **Short description**: (from `fastlane/metadata/android/en-US/short_description.txt`)
- **Full description**: (from `fastlane/metadata/android/en-US/full_description.txt`)
- **App icon**: 512 × 512 px PNG
- **Feature graphic**: 1024 × 500 px PNG
- **Phone screenshots**: Minimum 4 screenshots from `screenshots/store/generated/`
