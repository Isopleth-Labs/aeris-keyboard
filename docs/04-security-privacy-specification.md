# 04 — Security & Privacy Specification

> **Aeris Keyboard — Security & Privacy Specification**
> Version 0.1 · 2026-08-31
>
> *Derived from [Reference Design Architecture (02)](./02-reference-design-architecture.md) Principles 3, 4, 9, and 10.*

---

## 1. Purpose & Security Promise

Aeris Keyboard is built on an absolute, non-negotiable security promise: **your keystrokes, personal dictionary, and typing habits never leave your physical device.**

Privacy in Aeris is not a feature toggle or an optional setting — it is an **architectural property** enforced by the Android OS permission model, hardware-backed cryptography, process sandboxing, and deterministic security resolution rules.

---

## 2. Core Security Principles

1. **Zero Trust for Typed Content** — Raw keystrokes and composing text are ephemeral in-memory entities. They are never written to disk unencrypted, never logged, and never transmitted over any network interface.
2. **OS-Enforced Network Isolation** — The core IME process (`:ime`) holds no `android.permission.INTERNET`. Network isolation is enforced by the operating system kernel, making exfiltration architecturally impossible.
3. **Defense in Depth** — Protection is established across multiple independent barriers: process boundaries, permission omission, hardware-backed encryption (TEE/StrongBox), SQLCipher database encryption, telemetry sanitization, and explicit user consent gates.
4. **Security Unconditionally Overrides Preference** — When security rules and user layout/customization preferences collide, the highest security constraint always wins.
5. **Radical Transparency & User Data Sovereignty** — Users can inspect, export with encryption, or permanently wipe 100% of their personal typing data in a single tap.

---

## 3. Threat Model

### 3.1 Assets Under Protection

| Asset | Classification | Storage Location | Protection Mechanism |
|---|---|---|---|
| **Live Keystrokes** | Critical | Transient RAM only (< 1 frame) | Never persisted; zeroed on commit |
| **Composing Text** | Critical | Transient RAM only | Isolated to `CompositionEngine` |
| **Sensitive Field Inputs** | Critical | Transient RAM only | Secure Typing Mode (no AI, no clipboard, no memory) |
| **Learned Words** | High | `/data/data/.../databases/` | SQLCipher (AES-256), Keystore-backed key |
| **Personal Dictionary** | High | `/data/data/.../databases/` | SQLCipher (AES-256), Keystore-backed key |
| **Bigram / Typing Patterns** | High | `/data/data/.../files/models/` | AES-256-GCM encrypted local binary files |
| **Clipboard History** | High | Encrypted local database | SQLCipher, auto-expiry (1–30d), no password capture |
| **Layout Files (Custom)** | Low / Public | App-private JSON files | 4-stage validation, import sandboxing |
| **Diagnostic Reports** | Medium | Ephemeral cache | Sanitizer (PII stripped) + User Consent Gate |

### 3.2 Threat Actors & Attack Vectors

| Threat Actor | Motivation | Attack Vector | Aeris Mitigation |
|---|---|---|---|
| **Malicious Co-located App** | Steal keystrokes or dictionary | IPC sniffing, ContentProvider abuse | Custom signature permissions; no raw text in IPC; SQLCipher encryption |
| **Network Attacker (MitM)** | Intercept communication | Traffic sniffing, rogue Wi-Fi | Core IME has no INTERNET permission; Settings network module enforces TLS 1.3 + Cert Pinning |
| **Physical Attacker** | Extract data from device | ADB extraction, NAND dump | Android Keystore hardware-backed keys; AES-256 SQLCipher; encrypted exports |
| **Malicious Layout / Extension** | Code execution, path traversal | Malicious `.aeris-layout` file | Strict JSON parsing (max depth 10); no executable fields; 4-stage validation |
| **Malicious Language Pack** | Backdoor dictionary or model | Corrupt language pack download | SHA-256 signature verification; sandboxed asset extraction |
| **Analytics Exfiltration** | Collect profiling data | Crash logs, telemetry leaks | Custom `TelemetrySanitizer` removing all text/PII; mandatory user preview gate |

---

## 4. Process Architecture & Permission Boundaries

### 4.1 Process Isolation

Aeris operates across two strictly isolated Android processes:

```
┌─────────────────────────────────────────────────────────────┐
│                         ANDROID OS                          │
│                                                             │
│  ┌───────────────────────────────────────────────────────┐  │
│  │               AERIS IME PROCESS (:ime)                │  │
│  │           (NO android.permission.INTERNET)            │  │
│  │                                                       │  │
│  │  InputMethodService                                   │  │
│  │  ├── LayoutEngine (JSON parsing, rendering)           │  │
│  │  ├── TouchEngine & GestureEngine                      │  │
│  │  ├── CompositionEngine & InputConnectionAdapter       │  │
│  │  ├── PredictionEngine & PersonalizationEngine (local) │  │
│  │  ├── PrivacyEngine & SensitiveFieldDetector           │  │
│  │  └── Storage (SQLCipher + LocalDataVault)             │  │
│  └───────────────────────────────────────────────────────┘  │
│                             │                               │
│                             │ Sanitized IPC                 │
│                             │ (ContentProvider / AIDL)      │
│                             │ [NO RAW TEXT, SIGNATURE ONLY] │
│                             ▼                               │
│  ┌───────────────────────────────────────────────────────┐  │
│  │          AERIS SETTINGS PROCESS (:settings)           │  │
│  │          (Optional Network & Management Module)       │  │
│  │                                                       │  │
│  │  SettingsActivity & Management UI                     │  │
│  │  ├── Language Pack Downloader (TLS 1.3)               │  │
│  │  ├── Layout Editor & Exporter                         │  │
│  │  ├── Optional Translation & GIF Search (User-gated)   │  │
│  │  └── Diagnostic Preview & Dispatch (Consent-gated)    │  │
│  └───────────────────────────────────────────────────────┘  │
└─────────────────────────────────────────────────────────────┘
```

### 4.2 Permission Manifest Definition

```xml
<!-- AndroidManifest.xml -->
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <!-- IME Core Permissions (NO INTERNET PERMISSION) -->
    <uses-permission android:name="android.permission.VIBRATE" />

    <!-- Settings & Optional Services (Sandboxed to :settings process) -->
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.RECORD_AUDIO" />

    <!-- Custom Signature Permission for IPC -->
    <permission
        android:name="com.aeris.keyboard.permission.ACCESS_SETTINGS_IPC"
        android:protectionLevel="signature" />

    <application
        android:allowBackup="true"
        android:dataExtractionRules="@xml/backup_rules"
        android:fullBackupContent="@xml/backup_rules"
        android:networkSecurityConfig="@xml/network_security_config">

        <!-- Offline IME Service -->
        <service
            android:name=".ime.AerisInputMethodService"
            android:permission="android.permission.BIND_INPUT_METHOD"
            android:process=":ime"
            android:exported="true">
            <intent-filter>
                <action android:name="android.view.InputMethod" />
            </intent-filter>
            <meta-data
                android:name="android.view.im"
                android:resource="@xml/method" />
        </service>

        <!-- Settings App & Network Features -->
        <activity
            android:name=".settings.SettingsActivity"
            android:process=":settings"
            android:exported="true" />

        <!-- Inter-Process Settings ContentProvider -->
        <provider
            android:name=".settings.ipc.SettingsProvider"
            android:authorities="com.aeris.keyboard.settings"
            android:process=":settings"
            android:readPermission="com.aeris.keyboard.permission.ACCESS_SETTINGS_IPC"
            android:writePermission="com.aeris.keyboard.permission.ACCESS_SETTINGS_IPC"
            android:exported="false" />
    </application>
</manifest>
```

### 4.3 Package-Level Network Isolation Architecture

Because Android permissions apply at the application/package level, Aeris architecturally bifurcates its distribution to guarantee verifiable offline trust:

```text
AERIS KEYBOARD (Main APK)
├── Android Package: com.aeris.keyboard
├── INTERNET Permission: STRICTLY NONE (0 network sockets allowed by OS)
├── Components:
│   ├── AerisInputMethodService (:ime)
│   ├── Single-Surface KeyRenderer & TouchTargetEngine
│   ├── Offline Language Engines (Devanagari, Gurmukhi, English)
│   ├── Local ML Models & Trie Dictionaries
│   ├── Encrypted LocalDataVault (SQLCipher)
│   └── Local Settings App (Jetpack Compose)
│
└── Optional Companion: AERIS CONNECT (Separate APK)
    ├── Android Package: com.aeris.keyboard.connect
    ├── INTERNET Permission: GRANTED (TLS 1.3 only)
    ├── Components:
    │   ├── Optional Language/Model Pack Downloader
    │   ├── GIF Search Provider
    │   └── User-consented Diagnostics Dispatcher
    └── IPC: Signature-protected ContentProvider / AIDL (Zero raw keystroke transfer)
```

### 4.4 Build Flavors & Privacy Verification

| Build Flavor | `INTERNET` Permission | Network Code Linked | Intended Target |
|---|---|---|---|
| `aeris-offline` | ❌ NONE | ❌ Zero network dependencies | Highest privacy tier / F-Droid release |
| `aeris-release` | ❌ NONE in IME | Optional `:settings` helper | Standard production Play Store build |
| `aeris-beta` | ❌ NONE in IME | Included for staged testers | Internal dogfooding & QA |
| `aeris-dev` | ❌ NONE in IME | Included + debug tools | Local developer iteration |

### 4.5 Forbidden Permissions

The following permissions are **permanently prohibited** from the Aeris codebase:
- `android.permission.READ_CONTACTS`
- `android.permission.READ_CALL_LOG`
- `android.permission.ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`
- `android.permission.CAMERA`
- `android.permission.READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` (Scoped storage used exclusively)
- `android.permission.READ_PHONE_STATE`

---

## 5. Secure Typing Mode & Sensitive Field Detection

### 5.1 Sensitive Field Detection Matrix

The `SensitiveFieldDetector` runs on every `onStartInputView` and `onUpdateSelection` event:

| Input Signal | Detection Rule | Confidence | Action |
|---|---|---|---|
| `InputType.TYPE_TEXT_VARIATION_PASSWORD` | Explicit flag | 100% | Activate Secure Typing Mode |
| `InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD` | Explicit flag | 100% | Activate Secure Typing Mode |
| `InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD` | Explicit flag | 100% | Activate Secure Typing Mode |
| `InputType.TYPE_NUMBER_VARIATION_PASSWORD` | Explicit flag | 100% | Activate Secure Typing Mode |
| `EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING` | Explicit privacy flag | 100% | Activate Secure Typing Mode |
| App Package in Banking / Financial Whitelist | Package identifier | 95% | Activate Secure Typing Mode |
| App Package in Password Manager Whitelist | Package identifier | 95% | Activate Secure Typing Mode |
| `EditorInfo.hintText` matches sensitive keywords | Regex ("cvv", "card number", "ssn", "pin") | 85% | Activate Secure Typing Mode |
| User Manual Privacy Toggle | User toggle in Quick Tools | 100% | Activate Secure Typing Mode |

### 5.2 Secure Typing Behavior Matrix

When Secure Typing Mode is active, all intelligence, persistence, and external exposure subsystems are disabled:

```
┌─────────────────────────────────────────────────────────────┐
│                 SECURE TYPING MODE ENFORCEMENT              │
│                                                             │
│  [Sensitive Field Detected / Privacy Mode Active]           │
│                         │                                   │
│                         ▼                                   │
│  ┌───────────────────────────────────────────────────────┐  │
│  │ 1. Next-Word Prediction:        DISABLED              │  │
│  │ 2. Autocorrect Engine:          DISABLED              │  │
│  │ 3. Spell Checking Underlines:   DISABLED              │  │
│  │ 4. Personalization / Learning:  SUSPENDED (NO DB WRITE)│  │
│  │ 5. Clipboard History Capture:   DISABLED (NO LOGGING) │  │
│  │ 6. Suggestion Bar UI:           HIDDEN (0dp COLLAPSED)│  │
│  │ 7. Visual Security Indicator:   LOCK ICON VISIBLE     │  │
│  │ 8. Diagnostic Crash Logging:    FIELD CONTENT EXCLUDED│  │
│  └───────────────────────────────────────────────────────┘  │
└─────────────────────────────────────────────────────────────┘
```

### 5.2.1 Keypad Intelligence Lockdown Matrix (Permanent Invariant)

To guarantee that prediction pipelines never leak into sensitive numerical/telephonic inputs or consume unnecessary cycles:

| Feature / Policy | `PHONE` Keypad | `NUMBER` Keypad | `NUMERIC PASSWORD` (PIN) |
|---|---|---|---|
| **Prediction Engine** | ❌ **NEVER** | ❌ **NEVER** | ❌ **NEVER** |
| **Autocorrect Engine** | ❌ **NEVER** | ❌ **NEVER** | ❌ **NEVER** |
| **Personal Learning** | ❌ **NEVER** | ❌ **NEVER** | ❌ **NEVER** |
| **Grammar / Spellcheck** | ❌ **NEVER** | ❌ **NEVER** | ❌ **NEVER** |
| **Suggestion Rail UI** | **COLLAPSED (0dp)** | **COLLAPSED (0dp)** | **COLLAPSED (0dp)** |
| **Secure Typing State** | Standard Telephony | Standard Numeric | **SECURE ACTIVE** |


### 5.3 Effective Settings Resolution Hierarchy

To prevent user customization or custom layouts from bypassing privacy constraints, settings are resolved through a deterministic 7-level hierarchy:

```
EFFECTIVE SETTINGS RESOLVER

Level 1: Built-in safe defaults
           │
           ▼
Level 2: Global user settings
           │
           ▼
Level 3: Language profile
           │
           ▼
Level 4: Layout profile (e.g., Work Layout enables prediction)
           │
           ▼
Level 5: App / session overrides (e.g., Incognito Mode)
           │
           ▼
Level 6: Input-field constraints (e.g., TYPE_TEXT_VARIATION_PASSWORD)
           │
           ▼
Level 7: Secure Typing policy (SensitiveFieldDetector)
           │
           ▼
FINAL EFFECTIVE CONFIGURATION
(Highest security constraint unconditionally wins)
```

---

## 6. Cryptography & Storage Encryption

### 6.1 Key Hierarchy & Hardware Security

All persistent sensitive data is encrypted using keys derived from the **Android Keystore System** backed by a Hardware Security Module (TEE or StrongBox Keymaster):

```
Android Keystore (Hardware TEE / StrongBox)
│
├── Master Key: "aeris_master_key" (AES-256-GCM)
│   │
│   ├──► Database Encryption Key (PBKDF2 with 100,000 iterations + Salt)
│   │    └── Encrypts SQLCipher databases (dictionary, clipboard, learned words)
│   │
│   ├──► Model File Encryption Key (AES-256-GCM)
│   │    └── Encrypts local personalization n-gram weights & user profile files
│   │
│   └──► Backup Key Derivation (User Passphrase + PBKDF2 + AES-256-GCM)
│        └── Encrypts user-initiated export archives
```

### 6.2 Database Encryption (SQLCipher)

All relational tables containing user data (`learned_words`, `personal_dictionary`, `clipboard_history`) are managed via Room with SQLCipher using AES-256 encryption.

```kotlin
class EncryptedDatabaseFactory(private val keyManager: KeystoreKeyManager) {
    fun createDatabase(context: Context): AerisDatabase {
        val passphrase = keyManager.getDatabasePassphrase()
        val openHelperFactory = SupportFactory(passphrase)
        
        return Room.databaseBuilder(context, AerisDatabase::class.java, "aeris_vault.db")
            .openHelperFactory(openHelperFactory)
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()
    }
}
```

---

## 7. Clipboard Security

The clipboard engine is local-only and features active data leak prevention:

1. **Password Omission**: The clipboard listener ignores copy events originating from password fields (`FLAG_SECURE` or `TYPE_TEXT_VARIATION_PASSWORD`).
2. **Configurable Auto-Expiry**: Entries are automatically deleted after a user-defined retention period (default: 24 hours; options: 1 hour, 24 hours, 7 days, never).
3. **Encrypted Storage**: Clipboard snippets are stored in an encrypted SQLCipher table.
4. **Sensitive Pattern Scrubbing**: High-entropy strings matching credit card Luhn patterns, private keys, or PIN formats are flagged with an expiration timer of 5 minutes.
5. **No Cross-Device Sync**: Clipboard data is never synchronized to cloud servers.

---

## 8. Local AI & Model Privacy

1. **100% On-Device Inference**: Predictions, n-gram updates, and transliteration use on-device runtimes (ONNX Runtime / TFLite). No keystroke is ever sent to a cloud ML service.
2. **Differential Privacy in Local Learning**: Personal word frequencies are bounded by frequency clipping to prevent overfitting on sensitive or one-off strings.
3. **Model Encryption**: Personalization model files on disk are encrypted using AES-256-GCM.
4. **Instant Model Flushing**: Switching to Private Mode or Secure Typing Mode suspends all local model weight updates.

---

## 9. Diagnostics & Telemetry Sanitization

### 9.1 The TelemetrySanitizer Pipeline

For optional crash reporting and performance metrics, Aeris enforces a mandatory sanitization pipeline:

```
Diagnostic / Crash Event Triggered
                │
                ▼
      Diagnostic Collector
                │
                ▼
┌───────────────────────────────────────────────┐
│              TelemetrySanitizer               │
│                                               │
│ 1. Text Content:       STRIPPED ([REDACTED])  │
│ 2. Clipboard Buffers:  STRIPPED ([REDACTED])  │
│ 3. Dictionary Terms:   STRIPPED ([REDACTED])  │
│ 4. App Package Names:  CATEGORIZED ("banking")│
│ 5. Device Identifiers: ONE-WAY HASH (SHA-256) │
│ 6. Timestamps:         CONVERTED TO OFFSETS   │
│ 7. Stack Traces:       SCRUBBED OF USER DATA  │
└───────────────────────┬───────────────────────┘
                        │
                        ▼
            Previewable Report Formatted
                        │
                        ▼
┌───────────────────────────────────────────────┐
│              User Consent Gate                │
│                                               │
│ • User inspects exact JSON payload            │
│ • [ALLOW]: Sent over TLS 1.3 with Pinning     │
│ • [DENY]:  Payload permanently deleted        │
└───────────────────────────────────────────────┘
```

### 9.2 Network Security & Certificate Pinning

All outgoing network communication from the `:settings` process enforces:
- **TLS 1.3 exclusively** (TLS 1.2 and below are rejected)
- **Certificate Pinning** on all official Aeris endpoints
- **Zero Cleartext HTTP** (`android:usesCleartextTraffic="false"`)
- **No User Identity Headers**: Requests use generic User-Agents without IMEI, MAC address, or Android Advertising ID.

---

## 10. Backup, Import & Export Security

### 10.1 Android Auto Backup Rules

To protect against cloud leakage, `res/xml/backup_rules.xml` excludes all sensitive user data from Google Drive Auto Backup:

```xml
<data-extraction-rules>
    <cloud-backup>
        <!-- INCLUDED: Non-sensitive preferences & built-in layout IDs -->
        <include domain="sharedpref" path="aeris_general_settings.xml" />
        <include domain="file" path="layouts/presets/" />
        
        <!-- EXCLUDED: All personal data and databases -->
        <exclude domain="database" path="." />
        <exclude domain="file" path="models/" />
        <exclude domain="file" path="personalization/" />
        <exclude domain="file" path="layouts/custom/" />
        <exclude domain="root" path="cache/" />
    </cloud-backup>
</data-extraction-rules>
```

### 10.2 User-Initiated Encrypted Export

When a user exports personal data (dictionary, custom layouts, settings):
1. User provides an export passphrase.
2. An encryption key is derived using **PBKDF2WithHmacSHA256** (100,000 iterations + 16-byte random salt).
3. Payload is zipped and encrypted via **AES-256-GCM**.
4. Output file carries the `.aeris-vault` extension.

### 10.3 Untrusted Layout Import Security

Layout files (`.aeris-layout`) are treated as untrusted data and validated through the 4-stage pipeline:
- **Structural**: JSON syntax, max file size 256 KB, max nesting depth 10.
- **Semantic**: Unique key IDs, valid BCP 47 locale codes.
- **Constraint**: Touch target bounds (floor 40dp), key counts ≤ 120.
- **Security**: Rejection of `<script>`, `file://`, `javascript:`, path traversal sequences (`../`), or control characters.

---

## 11. Data Deletion & Privacy Mode

### 11.1 "Clear All Personal Data" Atomic Flow

In Settings → Privacy, users can execute a complete data purge:

```
User taps "Clear All Personal Data"
                │
                ▼
1. Acquire storage lock across all threads
2. Wipe SQLCipher Database files (.db, .db-wal, .db-shm)
3. Delete local model weight files (/models/*)
4. Flush clipboard cache and history table
5. Reset Android Keystore keys (generating fresh keys)
6. Reset Language Layout Bindings to default presets
7. Re-initialize empty encrypted vault
                │
                ▼
All user typing history permanently destroyed
```

### 11.2 Private / Incognito Mode

Users can toggle **Private Mode** at any time from the Quick Tools bar:
- Lock icon displays on the keyboard
- Learning and personal word recording are paused
- Clipboard captures are halted
- Prediction operates strictly on static system dictionaries

---

## 12. Security Compliance & Quality Gates

Every pull request and release build must pass these verification checks:

| Gate | Test Identifier | Verification Standard |
|---|---|---|
| **Manifest Audit** | `SEC-T020` | Core IME manifest contains only `BIND_INPUT_METHOD` and `VIBRATE` |
| **Network Traffic Capture** | `SEC-T001` | 30-min active typing session shows 0 packets from `:ime` process |
| **SQLCipher Encryption** | `SEC-T010` | Database files unreadable without Keystore key |
| **Sanitizer Verification** | `SEC-T030` | Injected PII in crash payloads is 100% removed |
| **Sensitive Field Guard** | `PRV-T001` | Password field immediately triggers Secure Mode |
| **Layout Import Fuzzing** | `V-030..034` | Malicious JSON inputs rejected without crash |
| **Emergency Fallback** | `IME-T011` | Corrupted storage triggers `EmergencyLayout` in ≤ 1 frame |

---

## Document Status

> **Status: LOCKED & FINALIZED FOR V1**  
> **Security Baseline: NON-BYPASSABLE**  
> All implementations must adhere strictly to these security contracts.
