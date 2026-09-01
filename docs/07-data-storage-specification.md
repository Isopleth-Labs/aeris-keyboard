# 07 — Data & Storage Specification

> **Aeris Keyboard — Data & Storage Specification**
> Version 0.1 · 2026-08-31

---

## 1. Purpose

This document defines all data entities, storage mechanisms, encryption policies, retention rules, and data lifecycle management for Aeris Keyboard. Every piece of data that Aeris creates, stores, or processes is documented here with its classification and protection level.

---

## 2. Storage Architecture Overview

```
/data/data/com.aeris.keyboard/
│
├── databases/                         ← Room + SQLCipher
│   ├── aeris_dictionary.db            ← Encrypted (AES-256-GCM)
│   └── aeris_clipboard.db            ← Encrypted (AES-256-GCM)
│
├── datastore/                         ← Proto DataStore
│   └── aeris_settings.pb             ← Not encrypted (no sensitive content)
│
├── files/
│   ├── models/                        ← ML model files
│   │   ├── prediction_[locale].onnx  ← AES encrypted
│   │   ├── glide_[locale].onnx       ← AES encrypted
│   │   └── handwriting.tflite        ← AES encrypted
│   │
│   ├── layouts/                       ← Layout definitions
│   │   ├── preset_*.json             ← Bundled presets (not encrypted)
│   │   └── custom_*.json             ← User-created (not encrypted*)
│   │
│   └── personalization/              ← Learning data
│       ├── frequency_model.bin       ← AES encrypted
│       ├── bigram_model.bin          ← AES encrypted
│       ├── typing_patterns.bin       ← AES encrypted
│       └── correction_history.bin    ← AES encrypted
│
├── shared_prefs/                      ← Legacy preferences (if needed)
│   └── aeris_compat.xml             ← Migration only
│
└── cache/
    ├── key_render_cache/             ← Pre-rendered key bitmaps
    ├── emoji_recent/                 ← Recent emoji list
    └── gif_cache/                    ← Downloaded GIFs (auto-cleared)

* Layout JSON files contain no sensitive content (only key definitions).
```

---

## 3. Database Schema

### 3.1 Dictionary Database (aeris_dictionary.db)

**Encryption**: SQLCipher with AES-256-GCM, key from Android Keystore.

#### Table: system_dictionary

```sql
CREATE TABLE system_dictionary (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    word        TEXT NOT NULL,
    locale      TEXT NOT NULL,              -- e.g., "en_US", "hi_IN"
    frequency   INTEGER NOT NULL DEFAULT 0, -- Base frequency score
    flags       INTEGER NOT NULL DEFAULT 0, -- Bitfield: profanity, offensive, etc.
    UNIQUE(word, locale)
);

CREATE INDEX idx_sys_dict_locale ON system_dictionary(locale);
CREATE INDEX idx_sys_dict_word ON system_dictionary(word);
```

#### Table: user_dictionary

```sql
CREATE TABLE user_dictionary (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    word        TEXT NOT NULL,
    locale      TEXT NOT NULL,
    added_at    INTEGER NOT NULL,           -- Unix timestamp
    source      TEXT NOT NULL DEFAULT 'manual', -- 'manual', 'learned', 'imported'
    frequency   INTEGER NOT NULL DEFAULT 100,
    UNIQUE(word, locale)
);
```

#### Table: learned_words

```sql
CREATE TABLE learned_words (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    word        TEXT NOT NULL,
    locale      TEXT NOT NULL,
    frequency   INTEGER NOT NULL DEFAULT 1,
    last_used   INTEGER NOT NULL,           -- Unix timestamp
    use_count   INTEGER NOT NULL DEFAULT 1,
    context_hash TEXT,                       -- Hashed context (not raw text)
    UNIQUE(word, locale)
);

CREATE INDEX idx_learned_locale ON learned_words(locale);
CREATE INDEX idx_learned_freq ON learned_words(frequency DESC);
```

#### Table: bigrams

```sql
CREATE TABLE bigrams (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    word1       TEXT NOT NULL,
    word2       TEXT NOT NULL,
    locale      TEXT NOT NULL,
    frequency   INTEGER NOT NULL DEFAULT 1,
    last_used   INTEGER NOT NULL,
    UNIQUE(word1, word2, locale)
);

CREATE INDEX idx_bigrams_w1 ON bigrams(word1, locale);
```

#### Table: autocorrect_overrides

```sql
CREATE TABLE autocorrect_overrides (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    original    TEXT NOT NULL,               -- What the user typed
    correction  TEXT NOT NULL,               -- What autocorrect changed it to
    locale      TEXT NOT NULL,
    undone      INTEGER NOT NULL DEFAULT 0,  -- Times user undid this correction
    accepted    INTEGER NOT NULL DEFAULT 0,  -- Times user accepted this correction
    UNIQUE(original, correction, locale)
);
```

### 3.2 Clipboard Database (aeris_clipboard.db)

**Encryption**: SQLCipher with AES-256-GCM, key from Android Keystore.

#### Table: clips

```sql
CREATE TABLE clips (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    content     TEXT NOT NULL,
    content_type TEXT NOT NULL DEFAULT 'text', -- 'text', 'uri', 'html'
    created_at  INTEGER NOT NULL,
    pinned      INTEGER NOT NULL DEFAULT 0,
    source_app  TEXT,                         -- Package name (for user reference only)
    char_count  INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX idx_clips_created ON clips(created_at DESC);
CREATE INDEX idx_clips_pinned ON clips(pinned DESC, created_at DESC);
```

**Retention Rules**:
- Unpinned clips: auto-deleted after configurable period (default: 7 days)
- Pinned clips: retained until manually deleted or data clear
- Maximum clips: 50 unpinned + unlimited pinned
- Clipboard capture disabled in Secure Typing Mode

---

## 4. Proto DataStore Schema

### 4.1 Settings (aeris_settings.pb)

```protobuf
syntax = "proto3";

message AerisSettings {
  // Typing
  AutocorrectLevel autocorrect_level = 1;  // OFF, CONSERVATIVE, MODERATE, AGGRESSIVE
  bool predictions_enabled = 2;
  bool spell_check_enabled = 3;
  bool grammar_check_enabled = 4;
  bool auto_capitalization = 5;
  bool double_space_period = 6;
  int32 prediction_count = 7;  // 3-5
  
  // Layout
  string active_layout_id = 10;
  KeyShape key_shape = 11;  // SQUARE, ROUNDED, SQUIRCLE, PILL
  int32 key_height_dp = 12;
  int32 key_spacing_dp = 13;
  int32 keyboard_height_dp = 14;
  int32 bottom_padding_dp = 15;
  bool number_row_enabled = 16;
  
  // Appearance
  ThemeMode theme_mode = 20;  // LIGHT, DARK, SYSTEM
  bool dynamic_color = 21;
  string accent_color_hex = 22;
  int32 font_size_sp = 23;
  
  // Languages
  repeated LanguageSetting languages = 30;
  bool auto_language_detection = 31;
  
  // Privacy
  SecureTypingPolicy secure_typing_policy = 40;  // AUTO, MANUAL, OFF
  bool clipboard_history_enabled = 41;
  bool learning_enabled = 42;
  int32 clipboard_retention_days = 43;
  
  // Feedback
  int32 haptic_intensity = 50;  // 0-100
  bool sound_feedback = 51;
  
  // Diagnostics
  bool crash_reporting = 60;
  bool usage_analytics = 61;
  
  // Input method
  string default_input_method = 70;
  bool glide_typing_enabled = 71;
  
  // One-handed / Floating
  OneHandedSide one_handed_side = 80;  // OFF, LEFT, RIGHT
  bool floating_mode = 81;
  float floating_opacity = 82;
}

message LanguageSetting {
  string locale = 1;
  string layout_id = 2;
  string input_method = 3;
  int32 priority = 4;
}

enum AutocorrectLevel {
  AUTOCORRECT_OFF = 0;
  AUTOCORRECT_CONSERVATIVE = 1;
  AUTOCORRECT_MODERATE = 2;
  AUTOCORRECT_AGGRESSIVE = 3;
}

enum KeyShape {
  KEY_SQUARE = 0;
  KEY_ROUNDED = 1;
  KEY_SQUIRCLE = 2;
  KEY_PILL = 3;
}

enum ThemeMode {
  THEME_LIGHT = 0;
  THEME_DARK = 1;
  THEME_SYSTEM = 2;
}

enum SecureTypingPolicy {
  SECURE_AUTO = 0;
  SECURE_MANUAL = 1;
  SECURE_OFF = 2;
}

enum OneHandedSide {
  ONE_HANDED_OFF = 0;
  ONE_HANDED_LEFT = 1;
  ONE_HANDED_RIGHT = 2;
}
```

---

## 5. ML Model Files

### 5.1 Model Inventory

| Model                    | Format  | Size (max) | Encrypted? | Source                |
|--------------------------|---------|------------|------------|-----------------------|
| Prediction (per locale)  | ONNX    | 5MB        | Yes (AES)  | Bundled + downloadable |
| Glide typing (per locale)| ONNX    | 3MB        | Yes (AES)  | Bundled + downloadable |
| Handwriting recognition  | TFLite  | 8MB        | Yes (AES)  | Bundled                |
| Language detection       | TFLite  | 1MB        | Yes (AES)  | Bundled                |
| Grammar (per locale)     | ONNX    | 4MB        | Yes (AES)  | Downloadable           |

### 5.2 Model Integrity

```
Model Loading Pipeline:
  1. Read encrypted model file
  2. Decrypt with File Encryption Key
  3. Verify SHA-256 hash against manifest
  4. Load into ML runtime
  5. If hash mismatch → reject model, use fallback (n-gram)
```

### 5.3 Language Pack Structure

```json
{
  "locale": "hi_IN",
  "name": "Hindi",
  "version": 1,
  "files": {
    "dictionary": "dict_hi.db",
    "prediction_model": "prediction_hi.onnx",
    "glide_model": "glide_hi.onnx",
    "grammar_model": null,
    "transliteration_rules": "translit_hi.json"
  },
  "size_bytes": 8500000,
  "hash": "sha256:abcdef1234567890...",
  "min_aeris_version": "1.0.0"
}
```

---

## 6. Data Retention Policy

| Data                       | Default Retention | Configurable? | Auto-Cleanup Trigger         |
|----------------------------|-------------------|---------------|------------------------------|
| System dictionary          | Permanent         | No            | Language pack uninstall       |
| User dictionary            | Permanent         | Yes (clear)   | Manual clear or uninstall     |
| Learned words              | Permanent         | Yes (clear)   | Manual clear or uninstall     |
| Bigrams                    | Permanent         | Yes (clear)   | Manual clear or uninstall     |
| Autocorrect overrides      | Permanent         | Yes (clear)   | Manual clear or uninstall     |
| Clipboard (unpinned)       | 7 days (default)  | Yes (1-30d)   | Background cleanup job        |
| Clipboard (pinned)         | Permanent         | Yes (clear)   | Manual clear only             |
| Key render cache           | Session           | No            | Cleared on configuration change |
| Emoji recents              | Permanent         | Yes (clear)   | Manual clear only             |
| GIF cache                  | 24 hours          | No            | Background cleanup job        |
| Personalization files      | Permanent         | Yes (clear)   | Manual clear or uninstall     |
| Settings                   | Permanent         | Yes (reset)   | Manual reset or uninstall     |
| Diagnostic reports         | 7 days            | No            | Auto-deleted after 7 days     |

---

## 7. Backup Strategy

### 7.1 What Gets Backed Up

| Data                  | Auto Backup (Google) | User Export | Device Transfer |
|-----------------------|----------------------|-------------|-----------------|
| Settings              | ✅                   | ✅          | ✅              |
| Custom layouts        | ✅                   | ✅          | ✅              |
| User dictionary       | ❌                   | ✅ (encrypted) | ❌           |
| Learned words         | ❌                   | ✅ (encrypted) | ❌           |
| Typing model          | ❌                   | ✅ (encrypted) | ❌           |
| Clipboard             | ❌                   | ❌          | ❌              |
| System dictionary     | ❌ (re-downloadable) | ❌          | ❌              |
| ML models             | ❌ (re-downloadable) | ❌          | ❌              |
| Cache                 | ❌                   | ❌          | ❌              |

### 7.2 User Export Format

```
aeris_backup_20260831.aeb  (encrypted ZIP)
├── manifest.json           ← Backup metadata, version, date
├── settings.pb            ← Settings proto
├── layouts/               ← Custom layout JSON files
│   └── custom_*.json
├── dictionary/            ← Encrypted user dictionary
│   └── user_dict.enc
├── personalization/       ← Encrypted learning data
│   ├── frequency.enc
│   ├── bigrams.enc
│   └── patterns.enc
└── checksum.sha256        ← Integrity verification
```

**Encryption**: AES-256-GCM with user-provided passphrase (PBKDF2 key derivation, 100,000 iterations).

---

## 8. Database Migration Strategy

```kotlin
@Database(
    entities = [SystemWord::class, UserWord::class, LearnedWord::class, 
                Bigram::class, AutocorrectOverride::class],
    version = 1,
    exportSchema = true
)
abstract class AerisDictionaryDatabase : RoomDatabase() {
    // Migrations defined for every version increment
    // No destructive migrations allowed (user data must be preserved)
    // Schema export enabled for migration testing
}
```

### Migration Rules

1. **Never** use `fallbackToDestructiveMigration()` — user data is precious
2. Every schema change requires a numbered migration
3. All migrations tested with `MigrationTestHelper`
4. Complex migrations logged for diagnostics

---

## 9. Data Access Patterns

### 9.1 Read Patterns

| Operation                  | Frequency     | Thread      | Expected Latency |
|---------------------------|---------------|-------------|-------------------|
| Dictionary lookup          | Per keystroke | IO          | ≤ 5ms            |
| Bigram lookup              | Per word      | IO          | ≤ 3ms            |
| User dictionary check      | Per word      | IO          | ≤ 2ms            |
| Settings read              | Session start | IO          | ≤ 10ms           |
| Layout schema load         | Layout switch | IO          | ≤ 15ms           |
| Model file load            | Session start | ML thread   | ≤ 200ms          |
| Clipboard history          | On tool open  | IO          | ≤ 20ms           |

### 9.2 Write Patterns

| Operation                  | Frequency       | Thread | Can Defer? |
|---------------------------|-----------------|--------|------------|
| Learn new word             | Per new word    | IO     | Yes        |
| Update word frequency      | Per word commit | IO     | Yes (batch)|
| Update bigram              | Per word pair   | IO     | Yes (batch)|
| Save clipboard clip        | On copy event   | IO     | No         |
| Save autocorrect override  | On undo         | IO     | Yes        |
| Save settings              | On change       | IO     | No         |
| Persist personalization    | Periodic (60s)  | IO     | Yes        |

### 9.3 Batch Write Strategy

To minimize IO overhead during typing:
- Word frequency and bigram updates are batched in memory
- Batch persisted every 60 seconds or on session end
- If app is killed before persist, at most 60 seconds of learning data is lost (acceptable)

---

## 10. Storage Size Estimates

| Component                 | Size Estimate | Notes                           |
|---------------------------|---------------|---------------------------------|
| APK (core)                | ~12MB         | Without language packs          |
| System dictionary (en_US) | ~3MB          | Compressed in DB                |
| System dictionary (hi_IN) | ~2MB          | Compressed in DB                |
| Prediction model (en)     | ~5MB          | ONNX format, encrypted          |
| Prediction model (hi)     | ~4MB          | ONNX format, encrypted          |
| Glide model (en)          | ~3MB          | ONNX format, encrypted          |
| Handwriting model          | ~8MB          | TFLite format, encrypted        |
| User data (typical)       | ~1MB          | Dictionary + learning + prefs   |
| Clipboard cache (max)     | ~5MB          | 50 clips, text only             |
| **Total (2 languages)**   | **~45MB**     | Installed + active data         |

---

## Document References

| Document                        | Relationship                                         |
|----------------------------------|------------------------------------------------------|
| Architecture Specification       | Storage component architecture                        |
| Security & Privacy Specification | Encryption keys, data classification                  |
| API & Interface Specification    | Data access interfaces                                |
| Test & QA Specification          | Data integrity and migration tests                    |

---

*This document defines all data entities and storage for Aeris Keyboard. All implementations must conform to the encryption, retention, and access rules defined here.*
