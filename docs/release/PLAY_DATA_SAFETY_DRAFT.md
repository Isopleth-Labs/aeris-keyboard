# Google Play Data Safety Declaration Draft

This document provides the authoritative, evidence-backed answers for the **Google Play Console Data Safety Questionnaire** for Aeris Keyboard (`com.aeris.keyboard`).

---

## 1. Summary Declaration

| Section | Declaration | Codebase Evidence |
| :--- | :--- | :--- |
| **Does your app collect or share any user data?** | **NO** | `app/src/main/AndroidManifest.xml` does not request `android.permission.INTERNET`. The app has zero network capability. |
| **Is all user data encrypted in transit?** | **NOT APPLICABLE** | No data is transmitted off the device. |
| **Do you provide a way for users to request data deletion?** | **NOT APPLICABLE** | No user accounts, identifiers, or remote data exist. |

---

## 2. Detailed Category-by-Category Responses

### Category 1: Location
- **Data Collected**: None.
- **Data Shared**: None.
- **Evidence**: No location permissions (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`) are declared.

### Category 2: Personal Info (Name, Email, Address, Phone Number)
- **Data Collected**: None.
- **Data Shared**: None.
- **Evidence**: No login screens, user accounts, or contact sync providers exist.

### Category 3: Financial Info (Credit card, bank account)
- **Data Collected**: None.
- **Data Shared**: None.
- **Evidence**: In sensitive / credit card fields (`InputType.TYPE_TEXT_VARIATION_PASSWORD` / numeric credit card), prediction and suggestion rails are completely suppressed at 0dp (`InputSessionController.kt`).

### Category 4: Health & Fitness
- **Data Collected**: None.
- **Data Shared**: None.

### Category 5: Messages & Communications (SMS, Emails, In-app messages)
- **Data Collected**: None.
- **Data Shared**: None.
- **Evidence**: Keystrokes are delivered directly via Android's local IPC `InputConnection.commitText()`. No text logs or message buffers are persisted to disk or sent to any server.

### Category 6: Photos and Videos
- **Data Collected**: None.
- **Data Shared**: None.

### Category 7: Audio Files
- **Data Collected**: None.
- **Data Shared**: None.
- **Evidence**: `RECORD_AUDIO` is not declared. Aeris has no voice-typing microphone component.

### Category 8: Files and Docs
- **Data Collected**: None.
- **Data Shared**: None.

### Category 9: App Activity (App interactions, In-app search, Installed apps)
- **Data Collected**: None.
- **Data Shared**: None.
- **Evidence**: Rolling session counters (`ContinuousTelemetryManager.kt`) are held strictly in transient process memory (RAM-only) and are never written to disk or exported.

### Category 10: App Info and Performance (Crash logs, Diagnostics)
- **Data Collected**: None.
- **Data Shared**: None.
- **Evidence**: No third-party crash reporting SDKs (Firebase Crashlytics, Sentry, Datadog) are included in `build.gradle.kts` dependencies.

### Category 11: Device or Other Identifiers (IMEI, MAC, Advertising ID)
- **Data Collected**: None.
- **Data Shared**: None.
- **Evidence**: No Google Play Services Advertising ID (`com.google.android.gms.permission.AD_ID`) is declared.

---

## 3. Play Console Form Checklist

When filling out the Google Play Data Safety form in Play Console:
1. Under **Data collection and security**:
   - "Does your app collect or share any of the required user data types?" ➔ Select **No**.
2. Click **Next**, review the clean summary table, and click **Submit**.
