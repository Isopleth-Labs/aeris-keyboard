# 08 — API & Interface Specification

> **Aeris Keyboard — API & Interface Specification**
> Version 0.1 · 2026-08-31

---

## 1. Purpose

This document defines every public and internal interface in Aeris Keyboard. These interfaces form the contract between modules and ensure components can be developed, tested, and replaced independently.

---

## 2. Core Engine Interface

The fundamental contract that all typing intelligence engines implement:

```kotlin
/**
 * Base interface for all Aeris typing engines.
 * 
 * Contract:
 * - [process] MUST be called from a coroutine (never the UI thread)
 * - [process] MUST complete within [timeoutMs] or return null
 * - [process] MUST be cancellable via coroutine cancellation
 * - If [isReady] is false, [process] returns null immediately
 */
interface TypingEngine<I, O> {
    
    /** Process input asynchronously. Returns null on timeout or if not ready. */
    suspend fun process(input: I): O?
    
    /** Cancel any in-progress operation. */
    fun cancel()
    
    /** Maximum processing time in milliseconds. */
    val timeoutMs: Long
    
    /** Whether the engine is initialized and ready to process. */
    val isReady: Boolean
    
    /** Initialize the engine with a language pack. */
    suspend fun initialize(languagePack: LanguagePack)
    
    /** Release all resources. Call when engine is no longer needed. */
    fun shutdown()
    
    /** Human-readable engine name for diagnostics. */
    val engineName: String
}
```

---

## 3. Engine-Specific Interfaces

### 3.1 SpellEngine

```kotlin
interface SpellEngine : TypingEngine<SpellInput, SpellResult> {
    override val timeoutMs: Long get() = 30L
}

data class SpellInput(
    val word: String,
    val context: String,          // Surrounding text for context
    val locale: Locale,
    val cursorPosition: Int
)

data class SpellResult(
    val isCorrect: Boolean,
    val suggestions: List<SpellSuggestion>,
    val confidence: Float         // 0.0 - 1.0
)

data class SpellSuggestion(
    val word: String,
    val score: Float,
    val source: SuggestionSource  // DICTIONARY, PHONETIC, CONTEXT
)
```

### 3.2 AutocorrectEngine

```kotlin
interface AutocorrectEngine : TypingEngine<AutocorrectInput, AutocorrectResult> {
    override val timeoutMs: Long get() = 20L
    
    /** Record that the user undid an autocorrection. */
    suspend fun recordUndo(original: String, correction: String, locale: Locale)
}

data class AutocorrectInput(
    val word: String,
    val spellResult: SpellResult?,
    val context: String,
    val locale: Locale
)

data class AutocorrectResult(
    val shouldCorrect: Boolean,
    val correctedWord: String?,
    val confidence: Float,
    val undoAvailable: Boolean
)
```

### 3.3 PredictionEngine

```kotlin
interface PredictionEngine : TypingEngine<PredictionInput, PredictionResult> {
    override val timeoutMs: Long get() = 50L
}

data class PredictionInput(
    val currentWord: String,       // Partially typed word (may be empty)
    val precedingContext: String,  // Up to 64 preceding tokens
    val locale: Locale,
    val maxCandidates: Int = 5
)

data class PredictionResult(
    val predictions: List<Prediction>,
    val source: PredictionSource   // MODEL, NGRAM, HYBRID, PERSONAL
)

data class Prediction(
    val text: String,
    val confidence: Float,
    val isCompletion: Boolean,     // true if completing current word
    val isPersonal: Boolean        // true if from personal model
)
```

### 3.4 GrammarEngine

```kotlin
interface GrammarEngine : TypingEngine<GrammarInput, GrammarResult> {
    override val timeoutMs: Long get() = 100L
}

data class GrammarInput(
    val text: String,              // Full sentence or phrase
    val locale: Locale
)

data class GrammarResult(
    val errors: List<GrammarError>
)

data class GrammarError(
    val range: IntRange,           // Character range in input text
    val type: GrammarErrorType,    // AGREEMENT, ARTICLE, DOUBLE_WORD, etc.
    val message: String,
    val suggestion: String?,
    val confidence: Float
)

enum class GrammarErrorType {
    SUBJECT_VERB_AGREEMENT,
    ARTICLE_USAGE,
    DOUBLE_WORD,
    CAPITALIZATION,
    CONFUSION_PAIR,              // their/there/they're
    PUNCTUATION,
    OTHER
}
```

### 3.5 LanguageDetector

```kotlin
interface LanguageDetector : TypingEngine<DetectionInput, DetectionResult> {
    override val timeoutMs: Long get() = 10L
}

data class DetectionInput(
    val text: String,              // Recent text window (20-50 chars)
    val availableLocales: List<Locale>
)

data class DetectionResult(
    val detectedLocale: Locale,
    val confidence: Float,
    val shouldSwitch: Boolean      // true if confidence > threshold
)
```

### 3.6 TransliterationEngine

```kotlin
interface TransliterationEngine : TypingEngine<TranslitInput, TranslitResult> {
    override val timeoutMs: Long get() = 5L
}

data class TranslitInput(
    val latinText: String,
    val targetScript: UnicodeScript,
    val mode: TransliterationMode  // PHONETIC, INSCRIPT, CUSTOM
)

data class TranslitResult(
    val candidates: List<TranslitCandidate>,
    val composingText: String      // What to show as composing
)

data class TranslitCandidate(
    val text: String,
    val confidence: Float
)
```

### 3.7 PersonalizationEngine

```kotlin
interface PersonalizationEngine : TypingEngine<PersonalizationInput, PersonalizationResult> {
    override val timeoutMs: Long get() = 50L
    
    /** Persist all buffered learning data to disk. */
    suspend fun flush()
    
    /** Clear all learned data. */
    suspend fun clearAll()
    
    /** Get all learned words for user inspection. */
    suspend fun getLearnedWords(locale: Locale): List<LearnedWord>
    
    /** Remove a specific learned word. */
    suspend fun removeWord(word: String, locale: Locale)
}

data class PersonalizationInput(
    val committedWord: String,
    val precedingWord: String?,
    val locale: Locale,
    val wasAutocorrected: Boolean,
    val wasUndone: Boolean
)

data class PersonalizationResult(
    val wordLearned: Boolean,
    val bigramRecorded: Boolean,
    val modelUpdated: Boolean
)
```

---

## 4. Input Method Interface

```kotlin
/**
 * Interface for all keyboard input methods.
 * 
 * Each input method handles user input in its own way
 * (tap, glide, handwriting, voice) but produces the same
 * output: text to commit via InputConnection.
 */
interface InputMethod {
    
    /** Unique identifier. */
    val id: String
    
    /** Human-readable display name. */
    val displayName: String
    
    /** Icon resource for input method picker. */
    val iconRes: Int
    
    /** Whether this method requires a keyboard layout. */
    val requiresLayout: Boolean
    
    /** Whether this method requires its own custom view. */
    val hasCustomView: Boolean
    
    /** Whether this method needs network access. */
    val requiresNetwork: Boolean
    
    /** Check compatibility with a layout. */
    fun isCompatible(layout: LayoutSchema): Boolean
    
    /** Called when this input method becomes active. */
    fun onActivate(session: InputSession, layout: LayoutSchema?)
    
    /** Called when this input method is deactivated. */
    fun onDeactivate()
    
    /** Process a key event. Return true if consumed. */
    fun onKeyEvent(event: AerisKeyEvent): InputResult
    
    /** Process a gesture event. Return true if consumed. */
    fun onGestureEvent(event: GestureEvent): InputResult
    
    /** Get custom view (for handwriting canvas, voice UI, etc.). */
    fun getInputView(): View? = null
    
    /** Called when configuration changes (rotation, etc.). */
    fun onConfigurationChanged(config: Configuration)
}

sealed class InputResult {
    data class CommitText(val text: String) : InputResult()
    data class SetComposing(val text: String, val cursor: Int) : InputResult()
    data class ShowCandidates(val candidates: List<String>) : InputResult()
    object Consumed : InputResult()
    object NotConsumed : InputResult()
}
```

---

## 5. Layout Engine Interfaces

### 5.1 Layout Schema

```kotlin
/**
 * Immutable, validated representation of a keyboard layout.
 * Parsed from JSON, used by KeyRenderer, TouchEngine, and InputMethods.
 */
data class LayoutSchema(
    val id: String,
    val name: String,
    val version: Int,
    val type: LayoutType,
    val locale: Locale?,
    val author: String,
    val dimensions: LayoutDimensions,
    val rows: List<KeyRow>,
    val layers: Map<LayerType, List<KeyRow>>,
    val numberRow: NumberRowConfig?,
    val specialKeys: SpecialKeyConfig,
    val metadata: LayoutMetadata
)

data class LayoutDimensions(
    val keyWidthUnit: Float,       // Relative width unit
    val keyHeightDp: Int,
    val keySpacingDp: Int,
    val rowSpacingDp: Int,
    val padding: Padding
)

data class KeyRow(
    val id: String,
    val keys: List<KeyDefinition>,
    val offsetPercent: Float = 0f  // Row horizontal offset (e.g., 5% for ASDF row)
)

data class KeyDefinition(
    val id: String,
    val primary: String,           // Primary character/action
    val label: String,             // Display label
    val longPress: List<String>,   // Long-press characters
    val width: Float,              // Relative width (1.0 = standard)
    val style: KeyStyle,           // NORMAL, ACCENT, SPECIAL, SPACEBAR
    val repeatable: Boolean,       // Hold to repeat (backspace, arrows)
    val action: KeyAction?         // Special action (SHIFT, BACKSPACE, etc.)
)

enum class KeyStyle { NORMAL, ACCENT, SPECIAL, SPACEBAR, ENTER }
enum class LayoutType { ALPHABETIC, NUMERIC, SYMBOL, CUSTOM }
enum class LayerType { DEFAULT, SHIFT, SYMBOLS_1, SYMBOLS_2 }
```

### 5.2 Layout Parser

```kotlin
interface LayoutParser {
    
    /** Parse a layout JSON string into a validated LayoutSchema. */
    fun parse(json: String): Result<LayoutSchema>
    
    /** Validate a layout schema against the spec. */
    fun validate(schema: LayoutSchema): List<ValidationError>
    
    /** Serialize a layout schema back to JSON. */
    fun serialize(schema: LayoutSchema): String
}
```

---

## 6. Language Pack Interface

```kotlin
/**
 * A language pack provides all language-specific resources
 * needed by the typing engines.
 * 
 * Adding a new language = implementing this interface.
 * No core engine changes required.
 */
interface LanguagePack {
    
    /** Locale this pack serves. */
    val locale: Locale
    
    /** Human-readable language name. */
    val displayName: String
    
    /** Dictionary provider for this language. */
    val dictionary: DictionaryProvider
    
    /** Spell check provider. */
    val spellChecker: SpellProvider
    
    /** Prediction provider. */
    val predictor: PredictionProvider
    
    /** Autocorrect rules for this language. */
    val autocorrectRules: AutocorrectRules
    
    /** Transliteration provider (null if not applicable). */
    val transliterator: TransliterationProvider?
    
    /** Layout overrides for this language (null if standard). */
    val layoutOverrides: LayoutOverrides?
    
    /** Pack metadata (version, size, etc.). */
    val metadata: LanguagePackMetadata
    
    /** Initialize all providers. */
    suspend fun initialize(context: Context)
    
    /** Release all resources. */
    fun shutdown()
}

interface DictionaryProvider {
    suspend fun lookup(word: String): DictionaryEntry?
    suspend fun search(prefix: String, limit: Int = 10): List<DictionaryEntry>
    suspend fun contains(word: String): Boolean
    suspend fun getFrequency(word: String): Int
}

interface SpellProvider {
    suspend fun check(word: String): Boolean
    suspend fun suggest(word: String, limit: Int = 5): List<String>
}

interface PredictionProvider {
    suspend fun predict(context: String, limit: Int = 5): List<Prediction>
    suspend fun complete(prefix: String, context: String, limit: Int = 5): List<Prediction>
    val isModelLoaded: Boolean
}
```

---

## 7. Privacy Layer Interfaces

### 7.1 Secure Typing Mode

```kotlin
interface SecureTypingController {
    
    /** Current secure typing state. */
    val state: StateFlow<SecureTypingState>
    
    /** Analyze an input field for sensitivity. */
    fun analyzeField(editorInfo: EditorInfo): SensitivityResult
    
    /** Manually toggle secure typing mode. */
    fun setManualOverride(enabled: Boolean)
    
    /** Check if secure mode is currently active. */
    val isSecure: Boolean
}

enum class SecureTypingState {
    NORMAL,           // Full intelligence active
    SECURE_AUTO,      // Automatically activated
    SECURE_MANUAL     // Manually activated by user
}

data class SensitivityResult(
    val isSensitive: Boolean,
    val reason: SensitivityReason,
    val confidence: Float
)
```

### 7.2 Telemetry Sanitizer

```kotlin
interface TelemetrySanitizer {
    
    /** Sanitize a raw diagnostic event, removing all PII. */
    fun sanitize(event: RawDiagnosticEvent): SanitizedReport
    
    /** Verify that a sanitized report contains no PII. */
    fun verify(report: SanitizedReport): VerificationResult
}

data class SanitizedReport(
    val id: String,
    val timestamp: String,          // Relative offset, not absolute
    val deviceModel: String,
    val androidVersion: String,
    val aerisVersion: String,
    val stackTrace: String?,        // Sanitized stack trace
    val appCategory: String?,       // Category, not package name
    val performanceMetrics: Map<String, Number>,
    val featureUsageCounts: Map<String, Int>
)
```

### 7.3 Local Data Vault

```kotlin
interface LocalDataVault {
    
    /** Get the database encryption key. */
    fun getDatabaseKey(): ByteArray
    
    /** Encrypt a file. */
    suspend fun encryptFile(source: File, destination: File)
    
    /** Decrypt a file to an input stream. */
    suspend fun decryptFile(source: File): InputStream
    
    /** Verify integrity of an encrypted file. */
    suspend fun verifyIntegrity(file: File): Boolean
    
    /** Wipe all encrypted data (for "Clear All Data"). */
    suspend fun wipeAll()
}
```

---

## 8. Tool Provider Interface

```kotlin
/**
 * Interface for keyboard toolbar tools.
 */
interface ToolProvider {
    
    /** Tool identifier. */
    val id: String
    
    /** Display name for the tool. */
    val displayName: String
    
    /** Icon resource. */
    val iconRes: Int
    
    /** Whether this tool requires network access. */
    val requiresNetwork: Boolean
    
    /** Whether this tool is currently available. */
    val isAvailable: Boolean
    
    /** Get the tool's view. */
    fun getToolView(context: Context): View
    
    /** Called when the tool is opened. */
    fun onOpen()
    
    /** Called when the tool is closed. */
    fun onClose()
    
    /** Handle a result from the tool (e.g., selected emoji, translated text). */
    fun onResult(callback: (ToolResult) -> Unit)
}

sealed class ToolResult {
    data class InsertText(val text: String) : ToolResult()
    data class InsertMedia(val uri: Uri, val mimeType: String) : ToolResult()
    object Dismissed : ToolResult()
}
```

---

## 9. Theme Interface

```kotlin
interface ThemeProvider {
    
    /** Get the current theme. */
    fun getCurrentTheme(): KeyboardTheme
    
    /** Observe theme changes. */
    val themeFlow: StateFlow<KeyboardTheme>
    
    /** Apply a new theme. */
    fun applyTheme(theme: KeyboardTheme)
}

data class KeyboardTheme(
    val id: String,
    val name: String,
    val isDark: Boolean,
    val colors: ThemeColors,
    val keyShape: KeyShape,
    val keyDimensions: KeyDimensions
)

data class ThemeColors(
    val background: Int,
    val keySurface: Int,
    val keySurfaceAlt: Int,
    val keyText: Int,
    val accent: Int,
    val accentSurface: Int,
    val suggestionText: Int,
    val divider: Int,
    val secureIndicator: Int
)
```

---

## 10. IPC Interfaces (IME ↔ Settings)

### 10.1 Settings ContentProvider

```kotlin
/**
 * ContentProvider for IPC between IME and Settings processes.
 * 
 * RULE: No raw text content ever passes through this provider.
 * Only settings values, layout schemas, and configuration data.
 */
class AerisSettingsProvider : ContentProvider() {
    
    companion object {
        const val AUTHORITY = "com.aeris.keyboard.settings"
        
        val URI_SETTINGS = Uri.parse("content://$AUTHORITY/settings")
        val URI_LAYOUTS = Uri.parse("content://$AUTHORITY/layouts")
        val URI_LANGUAGES = Uri.parse("content://$AUTHORITY/languages")
        val URI_DIAGNOSTICS = Uri.parse("content://$AUTHORITY/diagnostics")
    }
    
    // Standard ContentProvider CRUD operations
    // All queries validated against allowed URIs
    // No URI that could return typed content
}
```

### 10.2 Allowed IPC Data

| Direction          | Data Type                | Allowed?  |
|--------------------|--------------------------|-----------|
| Settings → IME     | Settings values          | ✅        |
| Settings → IME     | Layout schemas (JSON)    | ✅        |
| Settings → IME     | Language pack manifests  | ✅        |
| Settings → IME     | Theme definitions        | ✅        |
| IME → Settings     | Sanitized diagnostics    | ✅        |
| IME → Settings     | Feature usage counts     | ✅        |
| IME → Settings     | **Raw typed text**       | ❌ NEVER  |
| IME → Settings     | **Clipboard content**    | ❌ NEVER  |
| IME → Settings     | **Dictionary entries**   | ❌ NEVER  |

---

## 11. Interface Versioning

All interfaces follow semantic versioning:
- **Major** version: Breaking change (existing implementations must update)
- **Minor** version: New method with default implementation (backward compatible)
- **Patch** version: Documentation or annotation changes only

```kotlin
@InterfaceVersion(major = 1, minor = 0, patch = 0)
interface TypingEngine<I, O> { ... }
```

---

## Document References

| Document                        | Relationship                                        |
|----------------------------------|-----------------------------------------------------|
| Architecture Specification       | Component structure that implements these interfaces |
| Data & Storage Specification     | Data types used by these interfaces                  |
| Test & QA Specification          | Interface contract tests                             |
| Feature Specification            | Features that use these interfaces                    |

---

*This document defines the internal API contracts for Aeris Keyboard. All module boundaries must communicate through these defined interfaces.*
